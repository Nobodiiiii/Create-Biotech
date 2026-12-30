package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.monster.Slime;

/** A group sharing one hatch animation, either newly morphed fragments or living chamber residents. */
public final class ChamberSlimeBatch {
	static final int GATHER_TICKS = 12;
	private static final int MISSING_GRACE = 40;
	private final BlockPos corePos;
	private final Map<UUID, Integer> members = new LinkedHashMap<>();
	private boolean spawning = true;
	private boolean live;
	private int missingTicks;
	private int gatherTicks = -1;

	ChamberSlimeBatch(BlockPos corePos) {
		this.corePos = corePos.immutable();
	}

	public BlockPos corePos() {
		return corePos;
	}

	public void track(UUID id) {
		members.putIfAbsent(id, members.size());
	}

	public void finishSpawning(ServerLevel level) {
		spawning = false;
		if (level.isLoaded(corePos) && level.getBlockEntity(corePos) instanceof CultureChamberCoreBlockEntity chamber
			&& chamber.slimeBatch() == this)
			chamber.fragmentsReady(level);
	}

	static ChamberSlimeBatch gatherResidents(BlockPos corePos, Set<UUID> ids) {
		var batch = new ChamberSlimeBatch(corePos);
		batch.spawning = false;
		batch.live = true;
		for (UUID id : ids) {
			batch.track(id);
			if (batch.count() == SurgicalAssembly.MAX_CUBES)
				break;
		}
		batch.gatherTicks = GATHER_TICKS;
		return batch;
	}

	boolean live() {
		return live;
	}

	Set<UUID> ids() {
		return members.keySet();
	}

	int index(UUID id) {
		return members.getOrDefault(id, -1);
	}

	int count() {
		return members.size();
	}

	float gatherTime(float partialTick) {
		return gatherTicks < 0 ? 0 : Math.min(GATHER_TICKS, GATHER_TICKS - gatherTicks + partialTick);
	}

	void clientTick() {
		if (gatherTicks > 0)
			gatherTicks--;
	}

	enum Step { WAIT, CANCEL, GATHER, MOVING, OPEN }

	Step tick(ServerLevel level, CultureChamberCoreBlockEntity chamber) {
		if (spawning)
			return Step.WAIT;
		if (gatherTicks > 0 && --gatherTicks > 0)
			return Step.MOVING;
		if (gatherTicks == 0)
			return ChamberSlimeOutlet.find(level, chamber).isEmpty() ? Step.CANCEL : Step.OPEN;
		// Chunk entities can arrive after their block entities. Never count a nearby unrelated slime.
		boolean missing = false;
		for (var it = members.keySet().iterator(); it.hasNext();) {
			SlimeMimicCubeEntity fragment = member(level, it.next());
			if (fragment == null) {
				if (missingTicks < MISSING_GRACE)
					missing = true;
				else
					it.remove();
			} else if (fragment.finishedSlime() == null)
				return Step.WAIT;
		}
		if (missing) {
			missingTicks++;
			return Step.WAIT;
		}
		if (members.isEmpty() || ChamberSlimeOutlet.find(level, chamber).isEmpty())
			return Step.CANCEL;
		int index = 0;
		for (var entry : members.entrySet())
			entry.setValue(index++);
		gatherTicks = GATHER_TICKS;
		return Step.GATHER;
	}

	@Nullable
	private SlimeMimicCubeEntity member(ServerLevel level, UUID id) {
		return level.getEntity(id) instanceof SlimeMimicCubeEntity fragment && !fragment.isRemoved()
			&& corePos.equals(fragment.chamberCore()) ? fragment : null;
	}

	void eject(ServerLevel level, CultureChamberCoreBlockEntity chamber) {
		// Recheck at the end of the animation. Unclaimed cubes finish normally if the last funnel was removed.
		List<ChamberSlimeOutlet> outlets = ChamberSlimeOutlet.find(level, chamber);
		if (outlets.isEmpty())
			return;
		List<List<ChamberSlimeOutlet.Passenger>> groups = new ArrayList<>();
		for (int i = 0; i < outlets.size(); i++)
			groups.add(new ArrayList<>());
		// Draw without replacement each round so even a small group uses distinct available exits.
		List<Integer> remaining = new ArrayList<>();
		for (UUID id : members.keySet()) {
			var fragment = live ? null : member(level, id);
			Slime slime = live ? chamber.resident(level, id) : fragment == null ? null : fragment.finishedSlime();
			if (slime == null)
				continue;
			if (remaining.isEmpty())
				for (int i = 0; i < outlets.size(); i++)
					remaining.add(i);
			int outlet = remaining.remove(level.random.nextInt(remaining.size()));
			groups.get(outlet).add(new ChamberSlimeOutlet.Passenger(slime, fragment));
		}
		for (int i = 0; i < outlets.size(); i++)
			outlets.get(i).release(level, groups.get(i), members.keySet());
	}

	void write(CompoundTag tag) {
		if (members.isEmpty())
			return;
		ListTag ids = new ListTag();
		for (UUID id : members.keySet())
			ids.add(NbtUtils.createUUID(id));
		tag.put("ChamberSlimes", ids);
		if (live)
			tag.putBoolean("GatheringLiveSlimes", true);
		tag.putInt("GatherTicks", gatherTicks);
	}

	@Nullable
	static ChamberSlimeBatch read(BlockPos corePos, CompoundTag tag) {
		if (!tag.contains("ChamberSlimes"))
			return null;
		ListTag ids = tag.getList("ChamberSlimes", Tag.TAG_INT_ARRAY);
		if (ids.isEmpty() || ids.size() > SurgicalAssembly.MAX_CUBES)
			return null;
		var batch = new ChamberSlimeBatch(corePos);
		for (int i = 0; i < ids.size(); i++)
			if (ids.getIntArray(i).length == 4)
				batch.track(NbtUtils.loadUUID(ids.get(i)));
		batch.spawning = false;
		batch.live = tag.getBoolean("GatheringLiveSlimes");
		batch.gatherTicks = Mth.clamp(tag.getInt("GatherTicks"), -1, GATHER_TICKS);
		return batch.members.isEmpty() ? null : batch;
	}
}
