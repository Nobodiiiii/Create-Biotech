package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.foundation.item.SpawnEggPlacement;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;

import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.Level;

public class GreenprintItem extends Item {
	public GreenprintItem(Properties properties) {
		super(properties);
	}

	public static ItemStack create(String owner, String file) {
		ItemStack result = new ItemStack(CBItems.GREENPRINT.get());
		result.set(AllDataComponents.SCHEMATIC_OWNER, owner);
		result.set(AllDataComponents.SCHEMATIC_FILE, file);
		return result;
	}

	public static boolean isBound(ItemStack stack) {
		return stack.is(CBItems.GREENPRINT.get()) && stack.has(AllDataComponents.SCHEMATIC_OWNER)
			&& stack.has(AllDataComponents.SCHEMATIC_FILE);
	}

	@Override
	public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
		lines.add(isBound(stack)
			? Component.literal(stack.get(AllDataComponents.SCHEMATIC_FILE)).withStyle(ChatFormatting.GOLD)
			: Component.translatable("message.create_biotech.greenprint.invalid").withStyle(ChatFormatting.RED));
	}

	@Override
	public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
		if (isReleasing(player, hand))
			return SpawnEggPlacement.inFluid(player, hand, GreenprintItem::release);
		return new InteractionResultHolder<>(preview(player, hand), player.getItemInHand(hand));
	}

	@Override
	public InteractionResult useOn(UseOnContext context) {
		// The table and culture chamber get their normal block interaction first.
		if (isReleasing(context.getPlayer(), context.getHand()))
			return SpawnEggPlacement.onBlock(context, GreenprintItem::release);
		return preview(context.getPlayer(), context.getHand());
	}

	private static boolean isReleasing(@Nullable Player player, InteractionHand hand) {
		return player != null && hand == InteractionHand.MAIN_HAND && player.isCreative() && player.isShiftKeyDown();
	}

	static InteractionResult preview(@Nullable Player player, InteractionHand hand) {
		if (player == null || player.isSpectator() || hand != InteractionHand.MAIN_HAND)
			return InteractionResult.PASS;
		// Clicking an entity in release mode has no placement target.
		if (isReleasing(player, hand))
			return InteractionResult.CONSUME;
		if (player instanceof ServerPlayer server) {
			ItemStack stack = player.getItemInHand(hand);
			try {
				byte[] data = GreenprintFiles.readUploaded(stack);
				CBPackets.sendToPlayer(new GreenprintOpenPacket(0,
					Component.literal(stack.get(AllDataComponents.SCHEMATIC_FILE)), data), server);
			} catch (IOException | RuntimeException e) {
				server.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid"), true);
			}
		}
		return InteractionResult.sidedSuccess(player.level().isClientSide);
	}

	@Nullable
	private static Entity release(SpawnEggPlacement placement) {
		if (!(placement.context().getPlayer() instanceof ServerPlayer player))
			return null;
		try {
			byte[] data = GreenprintFiles.readUploaded(placement.context().getItemInHand());
			Entity spawned = GreenprintData.spawn(GreenprintFiles.decode(data), placement);
			if (spawned == null)
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.release_failed"), true);
			return spawned;
		} catch (IOException | RuntimeException e) {
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid"), true);
			return null;
		}
	}
}
