package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.CreateBiotech;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Block;

public final class FrogStomachSlimeSpawning {

	static final TagKey<Block> SLIMES_SPAWNABLE_ON =
		BlockTags.create(CreateBiotech.asResource("frog_stomach_slimes_spawnable_on"));

	private FrogStomachSlimeSpawning() {}

	public static boolean checkSpawnRules(EntityType<Slime> type, ServerLevelAccessor level,
		MobSpawnType reason, BlockPos pos, RandomSource random) {
		if (reason == MobSpawnType.NATURAL && level.getLevel().dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return level.getBlockState(pos.below()).is(SLIMES_SPAWNABLE_ON) && random.nextBoolean();
		return Slime.checkSlimeSpawnRules(type, level, reason, pos, random);
	}
}
