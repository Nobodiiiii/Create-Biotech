package com.nobodiiiii.createbiotech.content.biocomputing;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.capturenet.CaptureNetItem;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxItem;
import com.nobodiiiii.createbiotech.content.itemapplication.RecipeBackedItemApplication;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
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
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class ComputerConversionHandler {
	public static final ResourceLocation RECIPE_ID = CreateBiotech.asResource("item_application/computer_manual_only");
	public static final ResourceLocation NET_RECIPE_ID =
		CreateBiotech.asResource("item_application/computer_from_capture_net_manual_only");

	private ComputerConversionHandler() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onRightClickBlock(PlayerInteractEvent.RightClickBlock event) {
		ItemStack held = event.getItemStack();
		boolean net = held.getItem() instanceof CaptureNetItem;
		if (!net && !CapturedEntityBoxItem.isBox(held))
			return;
		Level level = event.getLevel();
		BlockState state = level.getBlockState(event.getPos());
		ComputerChamberBlock chamber = CBBlocks.EMPTY_COMPUTER.get();
		if (!state.is(chamber) && !state.is(CBBlocks.COMPUTER.get()))
			return;
		var recipe = RecipeBackedItemApplication.find(level, net ? NET_RECIPE_ID : RECIPE_ID, state,
			CBItems.EMPTY_COMPUTER.get().getDefaultInstance(), held);
		if (recipe.isEmpty() || !recipe.get().getResultItem(level.registryAccess()).is(CBItems.COMPUTER.get()))
			return;

		if (!RecipeBackedItemApplication.claimInteraction(event))
			return;
		Player player = event.getEntity();
		BlockPos anchor = chamber.getMultiBlockAnchor(event.getPos(), state);
		BlockState lower = state.setValue(ComputerChamberBlock.HALF, DoubleBlockHalf.LOWER);
		if (!level.mayInteract(player, anchor)
			|| !level.mayInteract(player, anchor.above()) || !ComputerChamberBlock.hasPair(level, anchor, lower))
			return;

		if (!state.is(chamber)) {
			if (!level.isClientSide && level.getBlockEntity(anchor) instanceof ComputerBlockEntity computer)
				computer.showInteractionMessage(player, "villager_occupied");
			return;
		}
		CompoundTag villager = CapturedEntityBoxHelper.getCapturedEntityData(held, EntityType.VILLAGER);
		if (villager == null)
			return;
		if (ComputerBlockEntity.isBabyVillager(villager)) {
			if (!level.isClientSide) {
				player.displayClientMessage(Component.translatable("create_biotech.biocomputing.baby_villager"), true);
				level.playSound(null, anchor, SoundEvents.VILLAGER_NO, SoundSource.PLAYERS, 0.8f, 1.45f);
			}
			return;
		}
		if (!level.isClientSide) {
			// Keep the same facing and defer neighbour notifications until the machine is complete.
			BlockState filled = CBBlocks.COMPUTER.get().withPropertiesOf(lower);
			int flags = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;
			if (!level.setBlock(anchor, filled, flags))
				return;
			if (!(level.getBlockEntity(anchor) instanceof ComputerBlockEntity computer)
				|| !level.setBlock(anchor.above(), filled.setValue(ComputerBlock.HALF, DoubleBlockHalf.UPPER), flags)) {
				level.setBlock(anchor, lower, Block.UPDATE_ALL);
				return;
			}
			computer.installVillager(villager);
			level.updateNeighborsAt(anchor, filled.getBlock());
			level.updateNeighborsAt(anchor.above(), filled.getBlock());
			recipe.get().rollResults(level.random).forEach(stack -> Block.popResource(level, anchor, stack));
			RecipeBackedItemApplication.consumeHeldItem(recipe.get(), player, event.getHand(), held);
			level.playSound(null, anchor, SoundEvents.COPPER_BREAK, SoundSource.PLAYERS, 1, 1.45f);
			computer.showInstalledMessage(player);
		}
		event.setCancellationResult(InteractionResult.SUCCESS);
	}
}
