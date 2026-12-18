package com.nobodiiiii.createbiotech.content.itemapplication;

import java.util.Optional;
import java.util.function.Predicate;

import com.nobodiiiii.createbiotech.content.capturenet.CaptureNetItem;
import com.nobodiiiii.createbiotech.content.capturenet.CapturedEntityNetIngredient;
import com.simibubi.create.AllRecipeTypes;
import com.simibubi.create.content.kinetics.deployer.ManualApplicationRecipe;

import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.items.wrapper.RecipeWrapper;

/** Shared runtime access for manual item-application recipes with custom world migration logic. */
public final class RecipeBackedItemApplication {

	private RecipeBackedItemApplication() {}

	/** Claim a matched recipe even on denial so Create cannot apply it without transferring the creature. */
	public static boolean claimInteraction(PlayerInteractEvent.RightClickBlock event) {
		// Canceling resets both use flags, so read them first.
		boolean allowed = event.getUseItem() != TriState.FALSE && event.getUseBlock() != TriState.FALSE
			&& event.getEntity().mayBuild() && !event.getEntity().isSpectator();
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.FAIL);
		return allowed;
	}

	public static Optional<ManualApplicationRecipe> find(Level level, ResourceLocation recipeId,
		BlockState processedState, ItemStack processedItem, ItemStack heldItem) {
		return findMatching(level, recipeId::equals, processedState, processedItem, heldItem);
	}

	static Optional<ManualApplicationRecipe> findMatching(Level level, Predicate<ResourceLocation> recipeFilter,
		BlockState processedState, ItemStack processedItem, ItemStack heldItem) {
		RecipeType<Recipe<RecipeWrapper>> type = AllRecipeTypes.ITEM_APPLICATION.getType();
		// Match Create's block item directly. Mixed Casing's testBlock hook needs Create's own click event.
		ItemStack blockItem = new ItemStack(processedState.getBlock().asItem());
		for (var holder : level.getRecipeManager().getAllRecipesFor(type)) {
			if (!recipeFilter.test(holder.id()) || !(holder.value() instanceof ManualApplicationRecipe recipe))
				continue;

			Ingredient input = recipe.getProcessedItem();
			if ((input.test(blockItem) || input.test(processedItem)) && recipe.getRequiredHeldItem().test(heldItem))
				return Optional.of(recipe);
		}
		return Optional.empty();
	}

	public static Optional<Block> resultBlock(ManualApplicationRecipe recipe) {
		if (recipe.getRollableResults().isEmpty())
			return Optional.empty();
		ItemStack declaredResult = recipe.getRollableResults().getFirst().getStack();
		return declaredResult.getItem() instanceof BlockItem blockItem
			? Optional.of(blockItem.getBlock()) : Optional.empty();
	}

	public static void consumeHeldItem(ManualApplicationRecipe recipe, Player player, InteractionHand hand,
		ItemStack heldItem) {
		// The net is kept, but its occupant has moved into the block and must no longer escape.
		if (recipe.getRequiredHeldItem().getCustomIngredient() instanceof CapturedEntityNetIngredient) {
			CaptureNetItem.clearCapture(heldItem);
			return;
		}
		if (recipe.shouldKeepHeldItem() || player.isCreative() || heldItem.has(DataComponents.UNBREAKABLE))
			return;

		if (heldItem.getMaxDamage() > 0) {
			heldItem.hurtAndBreak(1, player, hand == InteractionHand.OFF_HAND ? EquipmentSlot.OFFHAND
				: EquipmentSlot.MAINHAND);
			return;
		}

		ItemStack leftover = heldItem.getCraftingRemainingItem();
		heldItem.shrink(1);
		if (leftover.isEmpty())
			return;
		if (heldItem.isEmpty()) {
			player.setItemInHand(hand, leftover);
			return;
		}
		if (!player.getInventory().add(leftover))
			player.drop(leftover, false);
	}
}
