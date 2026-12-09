package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class FrogStomachFungusCapBlock extends RotatedPillarBlock {

	public static final MapCodec<FrogStomachFungusCapBlock> CODEC = simpleCodec(FrogStomachFungusCapBlock::new);

	public FrogStomachFungusCapBlock(Properties properties) {
		super(properties);
	}

	@Override
	public MapCodec<FrogStomachFungusCapBlock> codec() {
		return CODEC;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}

	@Override
	public void updateEntityAfterFallOn(BlockGetter level, Entity entity) {
		if (entity.isSuppressingBounce()) {
			super.updateEntityAfterFallOn(level, entity);
			return;
		}

		Vec3 movement = entity.getDeltaMovement();
		if (movement.y < 0) {
			// Half of a vanilla slime block's rebound for each entity type.
			double bounceFactor = entity instanceof LivingEntity ? 0.5 : 0.4;
			entity.setDeltaMovement(movement.x, -movement.y * bounceFactor, movement.z);
		}
	}
}
