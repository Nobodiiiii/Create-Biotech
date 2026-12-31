package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.foundation.item.CBItemData;
import com.nobodiiiii.createbiotech.foundation.item.SpawnEggPlacement;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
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
	private static final String USES = "GreenprintCultivations";

	private static int uses(ItemStack stack) {
		var data = CBItemData.getReadOnly(stack);
		return data == null ? 0 : Math.max(0, data.getInt(USES));
	}

	public static boolean exhausted(ItemStack stack) {
		int limit = CBConfigs.SERVER.greenprint.greenprintUses.get();
		return limit > 0 && uses(stack) >= limit;
	}

	/** The file can be shared. Only the physical sheet that finished growing a body pays a use. */
	public static void recordCultivation(ItemStack stack) {
		int used = uses(stack);
		if (used < CBConfigs.SERVER.greenprint.greenprintUses.get())
			CBItemData.edit(stack, data -> data.putInt(USES, used + 1));
	}

	static void preserveUses(ItemStack input, ItemStack result) {
		int used = uses(input);
		if (used > 0)
			CBItemData.edit(result, data -> data.putInt(USES, used));
	}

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
		if (!isBound(stack)) {
			lines.add(Component.translatable("message.create_biotech.greenprint.invalid").withStyle(ChatFormatting.RED));
			return;
		}
		lines.add(Component.literal(stack.get(AllDataComponents.SCHEMATIC_FILE)).withStyle(ChatFormatting.GOLD));
		int limit = CBConfigs.SERVER_SPEC.isLoaded() ? CBConfigs.SERVER.greenprint.greenprintUses.get() : 0;
		if (limit > 0) {
			int left = Math.max(0, limit - uses(stack));
			lines.add(Component.translatable("create_biotech.tooltip.greenprint.uses", left, limit)
				.withStyle(left == 0 ? ChatFormatting.RED : ChatFormatting.GRAY));
		}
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
		return player != null && hand == InteractionHand.MAIN_HAND && player.isCreative() && player.isShiftKeyDown()
			&& CBConfigs.SERVER.greenprint.allowCreativeRelease.get();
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
