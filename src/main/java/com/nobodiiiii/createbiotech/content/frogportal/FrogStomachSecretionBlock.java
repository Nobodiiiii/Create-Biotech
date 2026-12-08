package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.registry.CBParticleTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Uses honey-block movement and sliding behaviour without its piston adhesion. Landing remains
 * completely safe, while the block renders as a translucent, occasionally bubbling shell.
 */
public class FrogStomachSecretionBlock extends HoneyBlock {

	public FrogStomachSecretionBlock(Properties properties) {
		super(properties);
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		if (random.nextInt(12) != 0)
			return;

		Direction face = Direction.getRandom(random);
		if (!level.isEmptyBlock(pos.relative(face)))
			return;

		int normalX = face.getStepX();
		int normalY = face.getStepY();
		int normalZ = face.getStepZ();
		double x = pos.getX() + bubbleCoordinate(random, normalX);
		double y = pos.getY() + bubbleCoordinate(random, normalY);
		double z = pos.getZ() + bubbleCoordinate(random, normalZ);
		level.addParticle(CBParticleTypes.FROG_SECRETION_BUBBLE.get(), x, y, z, normalX, normalY, normalZ);
	}

	private static double bubbleCoordinate(RandomSource random, int normal) {
		// A 4x4 bubble is centered on the 16x16 face grid and sits just above the shell.
		return normal == 0 ? Mth.nextInt(random, 2, 14) / 16.0 : 0.5 + normal * 0.502;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.playSound(SoundEvents.HONEY_BLOCK_SLIDE, 1.0f, 1.0f);
		if (!level.isClientSide)
			level.broadcastEntityEvent(entity, (byte) 54);
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}
}
