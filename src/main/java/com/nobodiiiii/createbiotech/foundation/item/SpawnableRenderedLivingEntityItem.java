package com.nobodiiiii.createbiotech.foundation.item;

import java.util.function.Consumer;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

/**
 * An entity-rendered item that can place its represented mob like a spawn egg.
 */
public class SpawnableRenderedLivingEntityItem<T extends Mob> extends RenderedLivingEntityItem<T> {

	public SpawnableRenderedLivingEntityItem(Properties properties, EntityType<T> entityType) {
		super(properties, entityType);
	}

	public SpawnableRenderedLivingEntityItem(Properties properties, EntityType<T> entityType,
		Consumer<T> renderedEntityConfigurer) {
		super(properties, entityType, renderedEntityConfigurer);
	}

	public SpawnableRenderedLivingEntityItem(Properties properties, EntityType<T> entityType,
		Consumer<T> renderedEntityConfigurer, float scaleMultiplier) {
		super(properties, entityType, renderedEntityConfigurer, scaleMultiplier);
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		return SpawnEggPlacement.onBlock(context, this::spawn);
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		return SpawnEggPlacement.inFluid(player, hand, this::spawn);
	}

	@Nullable
	private T spawn(SpawnEggPlacement placement) {
		UseOnContext context = placement.context();
		ItemStack stack = context.getItemInHand();
		Consumer<T> config = EntityType.createDefaultStackConfig(placement.level(), stack, context.getPlayer());
		T spawned = placement.spawn(getRenderedEntityType(), config.andThen(this::configureSpawnedEntity));
		if (spawned != null)
			stack.consume(1, context.getPlayer());
		return spawned;
	}

	protected void configureSpawnedEntity(T entity) {
		configureRenderedEntity(entity);
	}
}
