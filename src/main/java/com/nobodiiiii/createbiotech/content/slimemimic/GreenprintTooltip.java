package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.concurrent.TimeUnit;

import com.google.common.base.Supplier;
import com.google.common.base.Suppliers;
import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxStatsTooltip;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberSpace;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.foundation.item.TooltipModifier;

import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.core.Vec3i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class GreenprintTooltip implements TooltipModifier {
	private static final String KEY = "create_biotech.tooltip.greenprint.";
	private record Binding(String owner, String file) {}
	private record Details(Component firstLine, ItemStack box) {}

	private static final Cache<Binding, Supplier<Details>> PREVIEWS = CacheBuilder.newBuilder()
		.maximumSize(8).expireAfterAccess(10, TimeUnit.SECONDS).build();
	private static final Cache<Binding, Boolean> REQUESTS = CacheBuilder.newBuilder()
		.maximumSize(16).expireAfterWrite(2, TimeUnit.SECONDS).build();

	@Override
	public void modify(ItemTooltipEvent context) {
		ItemStack stack = context.getItemStack();
		Player player = Minecraft.getInstance().player;
		if (player == null || !GreenprintItem.isBound(stack))
			return;
		Binding key = new Binding(stack.get(AllDataComponents.SCHEMATIC_OWNER),
			stack.get(AllDataComponents.SCHEMATIC_FILE));
		Supplier<Details> preview = PREVIEWS.getIfPresent(key);
		int slot = preview == null ? findSlot(player, stack) : -1;
		if (preview == null && slot < 0)
			return;
		var lines = context.getToolTip();
		boolean expanded = Screen.hasAltDown();
		CapturedEntityBoxStatsTooltip.appendHint(lines, expanded);
		if (!expanded)
			return;

		if (preview == null) {
			if (REQUESTS.getIfPresent(key) == null) {
				if (key.owner().length() > GreenprintFiles.MAX_NAME || !GreenprintFiles.validFilename(key.file())) {
					lines.add(invalid());
					return;
				}
				CBPackets.sendToServer(new GreenprintTooltipRequest(menu(player).containerId, slot));
				REQUESTS.put(key, Boolean.TRUE);
			}
			lines.add(Component.translatable(KEY + "loading").withStyle(ChatFormatting.DARK_GRAY));
			return;
		}
		Details details = preview.get();
		lines.add(details.firstLine());
		if (!details.box().isEmpty())
			CapturedEntityBoxStatsTooltip.appendExpanded(details.box(), player.level(), lines);
	}

	private static AbstractContainerMenu menu(Player player) {
		// The creative picker uses a different slot layout for the same inventory menu id.
		return player.containerMenu.containerId == player.inventoryMenu.containerId
			? player.inventoryMenu : player.containerMenu;
	}

	private static int findSlot(Player player, ItemStack stack) {
		AbstractContainerMenu menu = menu(player);
		for (int i = 0; i < menu.slots.size(); i++) {
			var slot = menu.getSlot(i);
			if (slot.isActive() && ItemStack.isSameItemSameComponents(stack, slot.getItem()))
				return i;
		}
		return -1;
	}

	/** A table write can replace a file under the same name. Use its fresh preview even for existing sheets. */
	public static void accept(GreenprintTableMenu.SlotPreview preview) {
		Binding key = new Binding(preview.owner(), preview.file());
		REQUESTS.invalidate(key);
		PREVIEWS.put(key, Suppliers.memoize(() -> decode(preview.data())));
	}

	private static Details decode(byte[] data) {
		try {
			if (data.length != 0) {
				CompoundTag file = GreenprintFiles.decode(data);
				CompoundTag entity = GreenprintData.cultivationEntity(file);
				ItemStack box = entity == null ? ItemStack.EMPTY : GreenprintPreview.previewBox(entity);
				if (!box.isEmpty())
					return new Details(sizeLine(file), box);
			}
		} catch (IOException | RuntimeException ignored) {
			// An unreadable upload must not leave the previous specimen in the tooltip.
		}
		return new Details(invalid(), ItemStack.EMPTY);
	}

	private static Component invalid() {
		return Component.translatable("message.create_biotech.greenprint.invalid").withStyle(ChatFormatting.RED);
	}

	private static Component sizeLine(CompoundTag file) {
		GreenprintModelSize size = GreenprintModelSize.read(file);
		if (size == null)
			return Component.translatable(KEY + "missing_size").withStyle(ChatFormatting.YELLOW);
		Vec3i min = ChamberSpace.minimumSafeSize(size);
		if (min == null)
			return Component.translatable(KEY + "no_safe_size").withStyle(ChatFormatting.RED);
		Component value = Component.literal(min.getX() + "×" + min.getY() + "×" + min.getZ()).withStyle(ChatFormatting.AQUA);
		return Component.translatable(KEY + "safe_size", value).withStyle(ChatFormatting.GRAY);
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		REQUESTS.invalidateAll();
		PREVIEWS.invalidateAll();
	}
}
