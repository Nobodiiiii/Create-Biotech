package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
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

/** A single interrupted growth cycle. The fragments themselves own the slimes until ejection. */
public final class ChamberSlimeBatch {
	static final int GATHER_TICKS = 12;
	private static final int MISSING_GRACE = 40;
	private final BlockPos anchor;
	private final Map<UUID, Integer> members = new LinkedHashMap<>();
	private boolean spawning = true;
	private int missingTicks;
	private int gatherTicks = -1;

	ChamberSlimeBatch(BlockPos anchor) {
		this.anchor = anchor.immutable();
	}

	public BlockPos anchor() {
		return anchor;
	}

	public void track(UUID id) {
		members.putIfAbsent(id, members.size());
	}

	public void finishSpawning(ServerLevel level) {
		spawning = false;
		if (level.isLoaded(anchor) && level.getBlockEntity(anchor) instanceof LargeCultureChamberBlockEntity chamber
			&& chamber.slimeBatch() == this)
			chamber.notifyUpdate();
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

	Step tick(ServerLevel level, LargeCultureChamberBlockEntity chamber) {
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
			&& anchor.equals(fragment.chamberAnchor()) ? fragment : null;
	}

	void eject(ServerLevel level, LargeCultureChamberBlockEntity chamber) {
		// Recheck at the end of the animation. Unclaimed cubes finish normally if the last funnel was removed.
		List<ChamberSlimeOutlet> outlets = ChamberSlimeOutlet.find(level, chamber);
		if (outlets.isEmpty())
			return;
		List<List<SlimeMimicCubeEntity>> groups = new ArrayList<>();
		for (int i = 0; i < outlets.size(); i++)
			groups.add(new ArrayList<>());
		// Draw without replacement each round so even a small group uses distinct available exits.
		List<Integer> remaining = new ArrayList<>();
		for (UUID id : members.keySet()) {
			var fragment = member(level, id);
			if (fragment == null || !fragment.fullyMorphed())
				continue;
			if (remaining.isEmpty())
				for (int i = 0; i < outlets.size(); i++)
					remaining.add(i);
			int outlet = remaining.remove(level.random.nextInt(remaining.size()));
			groups.get(outlet).add(fragment);
		}
		for (int i = 0; i < outlets.size(); i++)
			outlets.get(i).release(level, groups.get(i));
	}

	void write(CompoundTag tag) {
		if (members.isEmpty())
			return;
		ListTag ids = new ListTag();
		for (UUID id : members.keySet())
			ids.add(NbtUtils.createUUID(id));
		tag.put("ChamberSlimes", ids);
		tag.putInt("GatherTicks", gatherTicks);
	}

	@Nullable
	static ChamberSlimeBatch read(BlockPos anchor, CompoundTag tag) {
		if (!tag.contains("ChamberSlimes"))
			return null;
		ListTag ids = tag.getList("ChamberSlimes", Tag.TAG_INT_ARRAY);
		if (ids.isEmpty() || ids.size() > SurgicalAssembly.MAX_CUBES)
			return null;
		var batch = new ChamberSlimeBatch(anchor);
		for (int i = 0; i < ids.size(); i++)
			if (ids.getIntArray(i).length == 4)
				batch.track(NbtUtils.loadUUID(ids.get(i)));
		batch.spawning = false;
		batch.gatherTicks = Mth.clamp(tag.getInt("GatherTicks"), -1, GATHER_TICKS);
		return batch.members.isEmpty() ? null : batch;
	}
}
