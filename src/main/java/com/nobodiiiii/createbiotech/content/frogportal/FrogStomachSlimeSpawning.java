package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.biome.MobSpawnSettings;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.MobSpawnEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/**
 * Allows slimes to spawn naturally on stomach mucosa and folds in the Frog Stomach dimension,
 * with the fixed 50% placement chance of a swamp surface spawn under a full moon.
 */
public final class FrogStomachSlimeSpawning {

	private static final float FULL_MOON_SWAMP_CHANCE = 0.5f;
	private static final MobSpawnSettings.SpawnerData SLIME_SPAWN =
		new MobSpawnSettings.SpawnerData(EntityType.SLIME, 1, 1, 1);

	private FrogStomachSlimeSpawning() {}

	public static void register() {
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, FrogStomachSlimeSpawning::onPotentialSpawns);
		NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, FrogStomachSlimeSpawning::onSpawnPlacementCheck);
	}

	private static void onPotentialSpawns(LevelEvent.PotentialSpawns event) {
		if (event.getMobCategory() != MobCategory.MONSTER
			|| !(event.getLevel() instanceof ServerLevel level)
			|| !level.dimension().equals(FrogStomachDimensions.FROG_STOMACH)
			|| !isSlimeSpawnSurface(level.getBlockState(event.getPos().below())))
			return;

		if (event.getSpawnerDataList().stream().noneMatch(spawn -> spawn.type == EntityType.SLIME))
			event.addSpawnerData(SLIME_SPAWN);
	}

	private static void onSpawnPlacementCheck(MobSpawnEvent.SpawnPlacementCheck event) {
		if (event.getSpawnType() != MobSpawnType.NATURAL
			|| event.getEntityType() != EntityType.SLIME
			|| !(event.getLevel() instanceof ServerLevel level)
			|| !level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return;

		boolean canSpawn = isSlimeSpawnSurface(level.getBlockState(event.getPos().below()))
			&& event.getRandom().nextFloat() < FULL_MOON_SWAMP_CHANCE;
		event.setResult(canSpawn
			? MobSpawnEvent.SpawnPlacementCheck.Result.SUCCEED
			: MobSpawnEvent.SpawnPlacementCheck.Result.FAIL);
	}

	static boolean isSlimeSpawnSurface(BlockState state) {
		return state.is(CBBlocks.FROG_STOMACH_MUCOSA.get()) || state.is(CBBlocks.FROG_STOMACH_FOLD.get());
	}
}
