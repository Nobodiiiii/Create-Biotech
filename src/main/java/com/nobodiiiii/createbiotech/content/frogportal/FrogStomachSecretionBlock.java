package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.registry.CBParticleTypes;

import net.minecraft.advancements.CriteriaTriggers;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A translucent, bubbling block that slows sliding entities and cushions landings. */
public class FrogStomachSecretionBlock extends HalfTransparentBlock {

	public static final MapCodec<FrogStomachSecretionBlock> CODEC = simpleCodec(FrogStomachSecretionBlock::new);
	private static final VoxelShape SHAPE = box(1, 0, 1, 15, 15, 15);
	private static final double TOP = SHAPE.max(Direction.Axis.Y);
	private static final double HALF_WIDTH = SHAPE.max(Direction.Axis.X) - 0.5;
	private static final double SLIDE_TOLERANCE = 1.0e-7;
	private static final double SLIDE_SPEED = -0.05;

	public FrogStomachSecretionBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<FrogStomachSecretionBlock> codec() {
		return CODEC;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE;
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
		Vec3 velocity = entity.getDeltaMovement();
		if (entity.onGround() || entity.getY() > pos.getY() + TOP - SLIDE_TOLERANCE || velocity.y >= -0.08)
			return;

		double offsetX = Math.abs(pos.getX() + 0.5 - entity.getX());
		double offsetZ = Math.abs(pos.getZ() + 0.5 - entity.getZ());
		double side = HALF_WIDTH + entity.getBbWidth() / 2.0f;
		if (offsetX + SLIDE_TOLERANCE <= side && offsetZ + SLIDE_TOLERANCE <= side)
			return;

		if (entity instanceof ServerPlayer player && level.getGameTime() % 20L == 0L)
			CriteriaTriggers.HONEY_BLOCK_SLIDE.trigger(player, state);

		double horizontalScale = velocity.y < -0.13 ? SLIDE_SPEED / velocity.y : 1.0;
		entity.setDeltaMovement(velocity.x * horizontalScale, SLIDE_SPEED, velocity.z * horizontalScale);
		entity.resetFallDistance();
		playSlideEffects(state, level, entity);
	}

	private static void playSlideEffects(BlockState state, Level level, Entity entity) {
		if (!(entity instanceof LivingEntity || entity instanceof AbstractMinecart
			|| entity instanceof PrimedTnt || entity instanceof Boat))
			return;

		if (level.random.nextInt(5) == 0)
			entity.playSound(SoundEvents.HONEY_BLOCK_SLIDE, 1.0f, 1.0f);
		if (level instanceof ServerLevel serverLevel && level.random.nextInt(5) == 0)
			sendSecretionParticles(serverLevel, state, entity, 5);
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
		if (level instanceof ServerLevel serverLevel)
			sendSecretionParticles(serverLevel, state, entity, 10);
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}

	private static void sendSecretionParticles(ServerLevel level, BlockState state, Entity entity, int count) {
		level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
			entity.getX(), entity.getY(), entity.getZ(), count, 0.0, 0.0, 0.0, 0.0);
	}
}
