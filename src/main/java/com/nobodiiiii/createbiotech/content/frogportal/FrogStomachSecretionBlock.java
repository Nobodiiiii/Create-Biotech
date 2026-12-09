package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.CreateBiotech;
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
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.item.PrimedTnt;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.vehicle.AbstractMinecart;
import net.minecraft.world.entity.vehicle.Boat;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.EmptyBlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HalfTransparentBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.EntityCollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** A translucent, bubbling block that cushions landings and lets drops sink through it. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public class FrogStomachSecretionBlock extends HalfTransparentBlock {

	public static final MapCodec<FrogStomachSecretionBlock> CODEC = simpleCodec(FrogStomachSecretionBlock::new);
	private static final VoxelShape SHAPE = box(1, 0, 1, 15, 15, 15);
	private static final double TOP = SHAPE.max(Direction.Axis.Y);
	private static final double HALF_WIDTH = SHAPE.max(Direction.Axis.X) - 0.5;
	private static final double SLIDE_TOLERANCE = 1.0e-7;
	private static final double SLIDE_SPEED = -0.05;
	private static final double SINK_SPEED = SLIDE_SPEED / 2.0;
	private static final double DROP_VERTICAL_DRAG = 0.98;
	// With standard gravity, this keeps the player's unassisted descent near the drop sink speed.
	private static final Vec3 PLAYER_IMMERSION_MOVEMENT = new Vec3(0.32, 0.32, 0.32);
	private static final int IMMERSION_DAMAGE_INTERVAL = 40;

	public FrogStomachSecretionBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<FrogStomachSecretionBlock> codec() {
		return CODEC;
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		if (context instanceof EntityCollisionContext entityContext) {
			Entity entity = entityContext.getEntity();
			if (isDrop(entity) || entity instanceof Player player && (context.isDescending() || isImmersed(level, player)))
				return Shapes.empty();
			// Experience orbs check whether they are stuck without passing an entity. Keep the
			// solid shape in the block-state cache for support, pathfinding and block growth.
			if (entity == null && level != EmptyBlockGetter.INSTANCE)
				return Shapes.empty();
		}
		return SHAPE;
	}

	@Override
	protected VoxelShape getBlockSupportShape(BlockState state, BlockGetter level, BlockPos pos) {
		return SHAPE;
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
		Vec3 velocity = entity.getDeltaMovement();
		if (isDrop(entity)) {
			// Drops apply drag after moving, then gravity before their next move.
			if (!entity.onGround()) {
				double minimumVelocity = (SINK_SPEED + entity.getGravity()) / DROP_VERTICAL_DRAG;
				limitSinkSpeed(entity, velocity, minimumVelocity);
			}
			return;
		}

		if (entity instanceof Player player && pos.equals(player.blockPosition()) && isImmersed(level, player)) {
			if (!player.isSpectator())
				player.makeStuckInBlock(state, PLAYER_IMMERSION_MOVEMENT);
			return;
		}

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

	private static boolean isDrop(Entity entity) {
		return entity instanceof ItemEntity || entity instanceof ExperienceOrb;
	}

	private static void limitSinkSpeed(Entity entity, Vec3 velocity, double minimumVelocity) {
		if (velocity.y < minimumVelocity)
			entity.setDeltaMovement(velocity.x, minimumVelocity, velocity.z);
		entity.resetFallDistance();
	}

	private static boolean isImmersed(BlockGetter level, Player player) {
		BlockPos feet = player.blockPosition();
		return level.getBlockState(feet).getBlock() instanceof FrogStomachSecretionBlock
			&& (player.getY() < feet.getY() + TOP - SLIDE_TOLERANCE
				|| level.getBlockState(feet.above()).getBlock() instanceof FrogStomachSecretionBlock);
	}

	@SubscribeEvent
	public static void damageImmersedPlayer(PlayerTickEvent.Post event) {
		if (!(event.getEntity() instanceof ServerPlayer player) || player.isSpectator()
			|| player.tickCount % IMMERSION_DAMAGE_INTERVAL != 0)
			return;

		if (isImmersed(player.level(), player))
			player.hurt(player.damageSources().generic(), 1.0f);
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
