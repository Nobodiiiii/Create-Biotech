package com.nobodiiiii.createbiotech.content.biocomputing;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxItem;
import com.nobodiiiii.createbiotech.content.itemapplication.RecipeBackedItemApplication;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class ComputerConversionHandler {
	public static final ResourceLocation RECIPE_ID = CreateBiotech.asResource("item_application/computer_manual_only");

	private ComputerConversionHandler() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		ItemStack held = event.getItemStack();
		if (!CapturedEntityBoxItem.isBox(held) || event.getUseItem() == TriState.FALSE || event.getUseBlock() == TriState.FALSE)
			return;
		Level level = event.getLevel();
		BlockState state = level.getBlockState(event.getPos());
		ComputerBlock block = CBBlocks.COMPUTER.get();
		if (!state.is(block))
			return;
		var recipe = RecipeBackedItemApplication.find(level, RECIPE_ID, state,
			CBItems.EMPTY_COMPUTER.get().getDefaultInstance(), held);
		if (recipe.isEmpty() || !recipe.get().getResultItem(level.registryAccess()).is(CBItems.COMPUTER.get()))
			return;

		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.FAIL);
		Player player = event.getEntity();
		BlockPos anchor = block.getMultiBlockAnchor(event.getPos(), state);
		if (player.isSpectator() || !player.mayBuild() || !level.mayInteract(player, anchor)
			|| !ComputerBlock.hasPair(level, anchor, state.setValue(ComputerBlock.HALF, DoubleBlockHalf.LOWER))
			|| !(level.getBlockEntity(anchor) instanceof ComputerBlockEntity computer))
			return;

		if (!level.isClientSide) {
			if (!computer.mayEdit(player)) {
				computer.showInteractionMessage(player, "stock_protected");
				return;
			}
			if (computer.hasVillager()) {
				computer.showInteractionMessage(player, "villager_occupied");
				return;
			}
			CompoundTag villager = CapturedEntityBoxHelper.getCapturedEntityData(held, EntityType.VILLAGER);
			if (villager == null)
				return;
			// Apply in place so both halves, the running program and network bindings survive.
			computer.installVillager(villager);
			recipe.get().rollResults(level.random).forEach(stack -> Block.popResource(level, anchor, stack));
			RecipeBackedItemApplication.consumeHeldItem(recipe.get(), player, event.getHand(), held);
			level.playSound(null, anchor, SoundEvents.COPPER_BREAK, SoundSource.PLAYERS, 1, 1.45f);
			computer.showInstalledMessage(player);
		}
		event.setCancellationResult(InteractionResult.SUCCESS);
	}
}
