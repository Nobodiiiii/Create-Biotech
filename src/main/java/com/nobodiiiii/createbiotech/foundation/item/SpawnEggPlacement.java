package com.nobodiiiii.createbiotech.foundation.item;

import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.stats.Stats;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** SpawnEggItem targeting for direct item placement. Each item commits its own cost on success. */
public record SpawnEggPlacement(ServerLevel level, UseOnContext context, BlockPos pos,
	boolean alignToSurface, boolean includeBlockBelow) {

	public static InteractionResult onBlock(UseOnContext context, Function<SpawnEggPlacement, @Nullable Entity> place) {
		if (!(context.getLevel() instanceof ServerLevel level))
			return InteractionResult.SUCCESS;

		BlockPos clicked = context.getClickedPos();
		Direction face = context.getClickedFace();
		boolean adjacent = !level.getBlockState(clicked).getCollisionShape(level, clicked).isEmpty();
		BlockPos pos = adjacent ? clicked.relative(face) : clicked;
		Player player = context.getPlayer();
		if (!level.isLoaded(pos) || player != null && !level.mayInteract(player, pos))
			return InteractionResult.FAIL;

		SpawnEggPlacement target = new SpawnEggPlacement(level, context, pos, true, adjacent && face == Direction.UP);
		if (place.apply(target) != null)
			level.gameEvent(player, GameEvent.ENTITY_PLACE, clicked);
		return InteractionResult.CONSUME;
	}

	public static InteractionResultHolder<ItemStack> inFluid(Player player, InteractionHand hand,
		Function<SpawnEggPlacement, @Nullable Entity> place) {
		ItemStack stack = player.getItemInHand(hand);
		BlockHitResult hit = Item.getPlayerPOVHitResult(player.level(), player, ClipContext.Fluid.SOURCE_ONLY);
		if (hit.getType() != HitResult.Type.BLOCK)
			return InteractionResultHolder.pass(stack);
		if (!(player.level() instanceof ServerLevel level))
			return InteractionResultHolder.success(stack);

		BlockPos pos = hit.getBlockPos();
		if (!(level.getBlockState(pos).getBlock() instanceof LiquidBlock))
			return InteractionResultHolder.pass(stack);
		if (!level.mayInteract(player, pos) || !player.mayUseItemAt(pos, hit.getDirection(), stack))
			return InteractionResultHolder.fail(stack);

		Item item = stack.getItem();
		UseOnContext context = new UseOnContext(player, hand, hit);
		Entity entity = place.apply(new SpawnEggPlacement(level, context, pos, false, false));
		if (entity == null)
			return InteractionResultHolder.pass(stack);
		player.awardStat(Stats.ITEM_USED.get(item));
		level.gameEvent(player, GameEvent.ENTITY_PLACE, entity.position());
		// Releasing a boxed creature replaces the item in hand with its empty box.
		return InteractionResultHolder.consume(player.getItemInHand(hand));
	}

	@Nullable
	public <T extends Entity> T spawn(EntityType<T> type, Consumer<T> configure) {
		T entity = type.spawn(level, configure, pos, MobSpawnType.SPAWN_EGG, alignToSurface, includeBlockBelow);
		return entity != null && entity.isAddedToLevel() ? entity : null;
	}

	/** Mirror EntityType.create's positioning only. finalizeSpawn would reroll a captured mob's state. */
	public void positionCaptured(Entity entity) {
		Vec3 origin = Vec3.atBottomCenterOf(pos);
		if (alignToSurface) {
			entity.setPos(origin.add(0, 1, 0));
			origin = origin.add(0, EntityType.getYOffset(level, pos, includeBlockBelow, entity.getBoundingBox()), 0);
		}
		float yaw = Mth.wrapDegrees(level.random.nextFloat() * 360);
		entity.moveTo(origin, yaw, 0);
		if (entity instanceof LivingEntity living) {
			living.setYHeadRot(yaw);
			living.setYBodyRot(yaw);
			living.yHeadRotO = living.yBodyRotO = yaw;
		}
		entity.setDeltaMovement(Vec3.ZERO);
		entity.fallDistance = 0;
	}
}
