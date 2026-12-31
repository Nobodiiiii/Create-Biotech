package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicDeathHandler;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtUtils;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Owned by the stand across repairs. Never part of the dropped item. */
final class ChamberOccupants {
	// Includes the short wait for death geometry, before fragments have their own UUIDs.
	@Nullable
	UUID mimic;
	final Set<UUID> residents = new LinkedHashSet<>();
	long nextGrowthTick;

	int count() {
		return residents.size() + (mimic == null ? 0 : 1);
	}

	void delayNextGrowth(long now) {
		nextGrowthTick = now + CBConfigs.SERVER.largeCultureChamber.restartDelay.get();
	}

	boolean waitingToRestart(long now) {
		return now < nextGrowthTick;
	}

	void fragmentsReady(ServerLevel level, ChamberSlimeBatch batch) {
		mimic = null;
		// Some models have no cuboids large enough to become a slime.
		if (batch.count() == 0)
			delayNextGrowth(level.getGameTime());
	}

	void addChildren(List<Mob> children) {
		// MobSplitEvent precedes insertion. Retain the parent until the next tick verifies the children.
		// Never change the layout of a group already entering the hatch.
		for (Mob child : children)
			if (child instanceof Slime)
				residents.add(child.getUUID());
	}

	@Nullable
	static Slime resident(@Nullable Entity entity, AABB shell) {
		return entity instanceof Slime slime && slime.isAlive() && !slime.isPassenger() && !slime.isVehicle()
			&& ChamberSpace.contains(shell, slime.position()) ? slime : null;
	}

	// Slime.remove splits the parent at the end of its death animation, after health reaches zero.
	static boolean awaitingSplit(@Nullable Entity entity, AABB shell) {
		return entity instanceof Slime slime && slime.getSize() > 1 && !slime.isRemoved() && slime.isDeadOrDying()
			&& ChamberSpace.contains(shell, slime.position());
	}

	/** Only a complete group of live slimes can start gathering at a hatch. */
	boolean refresh(ServerLevel server, ChamberDimensions size, BlockPos anchor, Direction facing) {
		// A missing UUID is conclusive only after all chamber chunks have loaded their entities.
		if (count() == 0 || !size.entitiesLoaded(server, anchor, facing))
			return false;
		AABB shell = size.bounds(anchor, facing);
		if (mimic != null) {
			Entity body = server.getEntity(mimic);
			Vec3 position = body != null && body.isAlive() ? body.position()
				: SlimeMimicDeathHandler.pendingDeathPosition(server, mimic);
			if (position != null && ChamberSpace.contains(shell, position))
				return false;
			mimic = null;
		}
		boolean forming = false;
		for (var it = residents.iterator(); it.hasNext();) {
			Entity entity = server.getEntity(it.next());
			// The hatch may move during repairs. The stand keeps the original fragment UUID.
			if (awaitingSplit(entity, shell)
				|| entity instanceof SlimeMimicCubeEntity cube && cube.chamberCore() != null
					&& ChamberSpace.contains(shell, cube.position())) {
				forming = true;
			} else if (resident(entity, shell) == null) {
				it.remove();
			}
		}
		if (residents.isEmpty())
			delayNextGrowth(server.getGameTime());
		return !forming && !residents.isEmpty();
	}

	void write(CompoundTag tag, boolean client) {
		if (nextGrowthTick > 0)
			tag.putLong("NextGrowthTick", nextGrowthTick);
		if (mimic != null)
			tag.putUUID("ReleasedMimic", mimic);
		if (client || residents.isEmpty())
			return;
		ListTag ids = new ListTag();
		for (UUID id : residents)
			ids.add(NbtUtils.createUUID(id));
		tag.put("ResidentSlimes", ids);
	}

	void read(CompoundTag tag) {
		nextGrowthTick = tag.getLong("NextGrowthTick");
		mimic = tag.hasUUID("ReleasedMimic") ? tag.getUUID("ReleasedMimic") : null;
		residents.clear();
		ListTag ids = tag.getList("ResidentSlimes", Tag.TAG_INT_ARRAY);
		for (int i = 0; i < ids.size(); i++)
			if (ids.getIntArray(i).length == 4)
				residents.add(NbtUtils.loadUUID(ids.get(i)));
	}
}
