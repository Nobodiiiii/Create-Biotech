package com.nobodiiiii.createbiotech.content.slimemimic;

import java.util.Map;
import java.util.WeakHashMap;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.item.ItemStack;

/** The server resolves the file from a visible slot. The client never supplies a path. */
public record GreenprintTooltipRequest(int containerId, int slot) {
	private static final Map<ServerPlayer, Integer> LAST_REQUEST = new WeakHashMap<>();

	public GreenprintTooltipRequest(FriendlyByteBuf buffer) {
		this(buffer.readVarInt(), buffer.readVarInt());
	}

	public void write(FriendlyByteBuf buffer) {
		buffer.writeVarInt(containerId);
		buffer.writeVarInt(slot);
	}

	public void handle(ServerPlayer player) {
		AbstractContainerMenu menu = player.containerMenu;
		if (menu.containerId != containerId || slot < 0 || slot >= menu.slots.size()
			|| !menu.stillValid(player) || !menu.getSlot(slot).isActive())
			return;
		ItemStack stack = menu.getSlot(slot).getItem();
		if (!GreenprintItem.isBound(stack) || LAST_REQUEST.getOrDefault(player, -1) == player.tickCount)
			return;
		LAST_REQUEST.put(player, player.tickCount);
		GreenprintTableMenu.SlotPreview.send(player, GreenprintTableMenu.SlotPreview.TOOLTIP, stack);
	}
}
