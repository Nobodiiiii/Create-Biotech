package com.nobodiiiii.createbiotech.foundation.block;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.stream.LongStream;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;

import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.BlockEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Index candidate and formed chamber volumes by section. Only read the world once edits have settled. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class ChamberWatch {
	private static final Map<ServerLevel, ChamberWatch> LEVELS = new IdentityHashMap<>();
	private final Map<ChamberCoreBlockEntity, BoundingBox> bounds = new IdentityHashMap<>();
	private final Long2ObjectOpenHashMap<List<ChamberCoreBlockEntity>> sections = new Long2ObjectOpenHashMap<>();
	private final Set<ChamberCoreBlockEntity> pending = new LinkedHashSet<>();
	private final Int2ObjectOpenHashMap<Set<ChamberCoreBlockEntity>> fallback = new Int2ObjectOpenHashMap<>();
	private int nextSlot;

	private ChamberWatch() {}

	static void watch(ServerLevel level, ChamberCoreBlockEntity core) {
		ChamberWatch index = LEVELS.computeIfAbsent(level, ignored -> new ChamberWatch());
		BoundingBox box = core.watchBounds();
		BoundingBox previous = index.bounds.get(core);
		if (box.equals(previous))
			return;
		if (previous == null)
			index.fallback.computeIfAbsent(slot(core), ignored -> new LinkedHashSet<>()).add(core);
		else
			index.removeFromSections(core, previous);
		index.bounds.put(core, box);
		sectionsOf(box).forEach(key -> index.sections.computeIfAbsent(key, ignored -> new ArrayList<>()).add(core));
	}

	/** Resolve a nearby core by exact structure membership or occupant identity. */
	@Nullable
	public static <T extends ChamberCoreBlockEntity> T find(ServerLevel level, BlockPos pos, Class<T> type,
		Predicate<T> matches) {
		ChamberWatch index = LEVELS.get(level);
		var entries = index == null ? null : index.sections.get(SectionPos.asLong(pos));
		if (entries != null)
			for (var core : entries)
				if (type.isInstance(core) && !core.isRemoved() && index.bounds.get(core).isInside(pos)
					&& matches.test(type.cast(core)))
					return type.cast(core);
		return null;
	}

	static void unwatch(ChamberCoreBlockEntity core) {
		if (!(core.getLevel() instanceof ServerLevel level))
			return;
		ChamberWatch index = LEVELS.get(level);
		if (index == null)
			return;
		index.pending.remove(core);
		BoundingBox box = index.bounds.remove(core);
		if (box != null) {
			index.removeFromSections(core, box);
			int slot = slot(core);
			Set<ChamberCoreBlockEntity> bucket = index.fallback.get(slot);
			bucket.remove(core);
			if (bucket.isEmpty())
				index.fallback.remove(slot);
		}
		if (index.bounds.isEmpty() && index.pending.isEmpty())
			LEVELS.remove(level);
	}

	private static int slot(ChamberCoreBlockEntity core) {
		return Math.floorMod(core.getBlockPos().hashCode(), ChamberLayout.RECHECK_INTERVAL_TICKS);
	}

	private void removeFromSections(ChamberCoreBlockEntity core, BoundingBox box) {
		sectionsOf(box).forEach(key -> {
			List<ChamberCoreBlockEntity> entries = sections.get(key);
			entries.remove(core);
			if (entries.isEmpty())
				sections.remove(key);
		});
	}

	private static LongStream sectionsOf(BoundingBox box) {
		return SectionPos.betweenClosedStream(box.minX() >> 4, box.minY() >> 4, box.minZ() >> 4,
			box.maxX() >> 4, box.maxY() >> 4, box.maxZ() >> 4).mapToLong(SectionPos::asLong);
	}

	static void queue(ServerLevel level, ChamberCoreBlockEntity core) {
		LEVELS.computeIfAbsent(level, ignored -> new ChamberWatch()).pending.add(core);
	}

	static void consume(ServerLevel level, ChamberCoreBlockEntity core) {
		ChamberWatch index = LEVELS.get(level);
		if (index != null)
			index.pending.remove(core);
	}

	@SubscribeEvent
	public static void onNeighborNotify(BlockEvent.NeighborNotifyEvent event) {
		if (event.getLevel() instanceof ServerLevel level)
			changed(level, event.getPos(), event.getState());
	}

	@SubscribeEvent
	public static void onPlace(BlockEvent.EntityPlaceEvent event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !LEVELS.containsKey(level))
			return;
		// Some blocks change their state during placement and skip the normal neighbour notification.
		// Only enqueue positions here. The final states are read after the placement transaction.
		if (event instanceof BlockEvent.EntityMultiPlaceEvent multi) {
			for (var snapshot : multi.getReplacedBlockSnapshots())
				changed(level, snapshot.getPos(), null);
		} else {
			changed(level, event.getPos(), null);
		}
	}

	/** Vault membership can change without changing the block state or notifying neighbours. */
	public static void connectivityChanged(Level level, BlockPos pos) {
		if (level instanceof ServerLevel server)
			changed(server, pos, null);
	}

	private static void changed(ServerLevel level, BlockPos pos, @Nullable BlockState state) {
		ChamberWatch index = LEVELS.get(level);
		if (index == null)
			return;
		List<ChamberCoreBlockEntity> entries = index.sections.get(SectionPos.asLong(pos));
		if (entries == null)
			return;
		for (ChamberCoreBlockEntity core : entries) {
			if (core.structureCheckPending() || !index.bounds.get(core).isInside(pos))
				continue;
			if (state == null || core.shouldCheckChange(pos, state))
				core.requestStructureCheck();
		}
	}

	@SubscribeEvent
	public static void onChunkLoad(ChunkEvent.Load event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;
		ChamberWatch index = LEVELS.get(level);
		if (index == null)
			return;
		// This chunk may not be FULL yet. Wake neighbours without reading any blocks here.
		var chunk = event.getChunk().getPos();
		for (int y = level.getMinSection(); y < level.getMaxSection(); y++) {
			var entries = index.sections.get(SectionPos.asLong(chunk.x, y, chunk.z));
			if (entries != null)
				for (ChamberCoreBlockEntity core : entries)
					core.requestStructureCheck();
		}
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !level.tickRateManager().runsNormally())
			return;
		ChamberWatch index = LEVELS.get(level);
		if (index == null)
			return;
		// Stagger the safety checks. A periodic check by itself does not pause a working chamber.
		Set<ChamberCoreBlockEntity> due = index.fallback.get(index.nextSlot);
		index.nextSlot = (index.nextSlot + 1) % ChamberLayout.RECHECK_INTERVAL_TICKS;
		if (due != null)
			index.pending.addAll(due);
		if (index.pending.isEmpty())
			return;
		// A completed chamber may remove itself, change its bounds or wake another chamber.
		// Snapshot once and consume before calling out, so new requests survive for the next tick.
		for (ChamberCoreBlockEntity core : List.copyOf(index.pending)) {
			if (!index.pending.remove(core) || core.isRemoved())
				continue;
			BlockPos pos = core.getBlockPos();
			if (!level.isLoaded(pos))
				continue;
			if (!level.shouldTickBlocksAt(pos)) {
				CBMultiBlockLifecycle.scheduleValidation(level, pos, core.getBlockState().getBlock());
				continue;
			}
			core.forceStructureCheck();
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level)
			LEVELS.remove(level);
	}
}
