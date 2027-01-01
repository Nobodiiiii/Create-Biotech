package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.companion.SubLevelAccess;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStomachChunkTicket {

	private static final TicketType<UUID> TYPE = TicketType.create("create_biotech_frog_stomach", UUID::compareTo);
	private static final TicketType<ChunkPos> EXTERIOR_TYPE = TicketType.create("create_biotech_frog_exterior",
		Comparator.comparingLong(ChunkPos::toLong));
	// A level-31 ticket allows entity ticking in the target chunk itself.
	private static final int TICKING_DISTANCE = 2;
	private static final Map<ServerLevel, Integer> ACTIVE_TICKETS = new ConcurrentHashMap<>();
	private static final Map<MinecraftServer, Set<ExteriorChunk>> EXTERIOR_TICKETS = new HashMap<>();

	private final ServerLevel level;
	private final long spaceIndex;
	private final UUID owner = UUID.randomUUID();
	private final ChunkPos firstChunk;
	private final ChunkPos lastChunk;

	public FrogStomachChunkTicket(ServerLevel level, long spaceIndex, FrogStomachRoom room) {
		this.level = level;
		this.spaceIndex = spaceIndex;
		firstChunk = room.firstChunk();
		lastChunk = room.lastChunk();
		ServerChunkCache chunks = level.getChunkSource();
		ChunkPos.rangeClosed(firstChunk, lastChunk)
			.forEach(pos -> chunks.addRegionTicket(TYPE, pos, TICKING_DISTANCE, owner, true));
		ACTIVE_TICKETS.merge(level, 1, Integer::sum);
	}

	public boolean matches(long index) {
		return spaceIndex == index;
	}

	public void release() {
		ServerChunkCache chunks = level.getChunkSource();
		ChunkPos.rangeClosed(firstChunk, lastChunk)
			.forEach(pos -> chunks.removeRegionTicket(TYPE, pos, TICKING_DISTANCE, owner, true));
		stopTicking(level);
	}

	private static void stopTicking(ServerLevel level) {
		ACTIVE_TICKETS.computeIfPresent(level, (key, count) -> count == 1 ? null : count - 1);
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Pre event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;
		if (level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			updateExteriorTickets(level);
		// The vanilla empty-dimension timer only sees players and persisted forced chunks.
		if (ACTIVE_TICKETS.containsKey(level))
			level.resetEmptyTime();
	}

	private static void updateExteriorTickets(ServerLevel stomach) {
		MinecraftServer server = stomach.getServer();
		Set<ExteriorChunk> previous = EXTERIOR_TICKETS.getOrDefault(server, Set.of());
		if (previous.isEmpty() && stomach.players().isEmpty())
			return;
		// Occupants own the exterior tickets so the frog and its stomach cannot keep each other loaded.
		Set<ExteriorChunk> desired = findOccupiedExteriors(stomach);
		if (previous.equals(desired))
			return;
		for (ExteriorChunk chunk : desired)
			if (!previous.contains(chunk))
				chunk.acquire();
		for (ExteriorChunk chunk : previous)
			if (!desired.contains(chunk))
				chunk.release();
		if (desired.isEmpty())
			EXTERIOR_TICKETS.remove(server);
		else
			EXTERIOR_TICKETS.put(server, desired);
	}

	private static Set<ExteriorChunk> findOccupiedExteriors(ServerLevel stomach) {
		MinecraftServer server = stomach.getServer();
		FrogStomachSavedData data = FrogStomachSavedData.get(server);
		Set<Long> occupiedRooms = new HashSet<>();
		Set<ExteriorChunk> chunks = new HashSet<>();
		for (ServerPlayer player : stomach.players()) {
			if (!player.isAlive())
				continue;
			BlockPos pos = player.blockPosition();
			long index = FrogStomachSpace.spaceIndexAt(stomach, pos);
			if (index < 0 || !occupiedRooms.add(index))
				continue;
			FrogStomachSavedData.FrogLocation frog = data.getFrogLocation(index);
			if (frog == null)
				continue;
			ServerLevel exterior = frog.resolveExterior(server, index);
			if (exterior == null)
				continue;
			// Follow the vehicle in the outer world. A vanilla ticket in the plot grid can
			// generate and tick terrain alongside Sable's own block storage.
			SubLevelAccess space = SubLevelCompat.getContaining(exterior, frog.pos());
			BlockPos center = worldPos(space, frog.pos());
			GiantFrogBlock.getFootprintChunks(center).forEach(chunk -> addExterior(chunks, exterior, chunk));
			BlockPos mouth = GiantFrogBlock.getMouthExitPos(frog.pos(), frog.facing());
			BlockPos tail = GiantFrogBlock.getTailExitPos(frog.pos(), frog.facing());
			addExterior(chunks, exterior, new ChunkPos(worldPos(space, mouth)));
			addExterior(chunks, exterior, new ChunkPos(worldPos(space, tail)));
		}
		return chunks;
	}

	private static BlockPos worldPos(@Nullable SubLevelAccess space, BlockPos pos) {
		return space == null ? pos : BlockPos.containing(SubLevelCompat.toWorld(space, Vec3.atCenterOf(pos)));
	}

	private static void addExterior(Set<ExteriorChunk> chunks, ServerLevel level, ChunkPos chunk) {
		if (!SubLevelCompat.isInPlotGrid(level, chunk.getWorldPosition()))
			chunks.add(new ExteriorChunk(level, chunk));
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;
		MinecraftServer server = level.getServer();
		Set<ExteriorChunk> exterior = EXTERIOR_TICKETS.get(server);
		if (exterior != null) {
			boolean stomach = level.dimension().equals(FrogStomachDimensions.FROG_STOMACH);
			exterior.removeIf(chunk -> {
				if (!stomach && chunk.level() != level)
					return false;
				chunk.release();
				return true;
			});
			if (exterior.isEmpty())
				EXTERIOR_TICKETS.remove(server);
		}
		ACTIVE_TICKETS.remove(level);
	}

	private record ExteriorChunk(ServerLevel level, ChunkPos pos) {
		void acquire() {
			level.getChunkSource().addRegionTicket(EXTERIOR_TYPE, pos, TICKING_DISTANCE, pos, true);
			ACTIVE_TICKETS.merge(level, 1, Integer::sum);
		}

		void release() {
			level.getChunkSource().removeRegionTicket(EXTERIOR_TYPE, pos, TICKING_DISTANCE, pos, true);
			stopTicking(level);
		}
	}
}
