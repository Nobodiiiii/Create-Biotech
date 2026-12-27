package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import java.util.List;
import java.util.UUID;

import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.content.logistics.stockTicker.StockTickerBlockEntity;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Preview and final confirmation are separate server-validated actions. */
public record GaugeCraftRequestPacket(boolean confirm, UUID token, ItemStack stack, int count, String address) {
	private static final int PREVIEW_LIFETIME = 20 * 60;
	record Preview(UUID token, int createdTick, UUID network, ItemStack stack, int count, String address, String signature) {}

	public GaugeCraftRequestPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readBoolean(), buffer.readUUID(), ItemStack.OPTIONAL_STREAM_CODEC.decode(buffer),
			buffer.readVarInt(), buffer.readUtf(64));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeBoolean(confirm);
		buffer.writeUUID(token);
		ItemStack.OPTIONAL_STREAM_CODEC.encode(buffer, stack);
		buffer.writeVarInt(count);
		buffer.writeUtf(address, 64);
	}

	public void handle(ServerPlayer player) {
		if (!(player.containerMenu instanceof EndermanStockKeeperRequestMenu menu))
			return;
		if (!menu.stillValid(player) || !menu.supportsGaugeCrafting()
			|| !(menu.contentHolder instanceof StockTickerBlockEntity ticker)
			|| !ticker.behaviour.mayInteract(player) || ticker.behaviour.freqId == null) {
			menu.pendingPreview = null;
			CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, "unavailable", List.of()), player);
			return;
		}
		UUID network = ticker.behaviour.freqId;
		if (GaugeCraftJobs.get(player.server).isFull(network)) {
			menu.pendingPreview = null;
			CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, "busy", List.of()), player);
			return;
		}
		if (confirm) {
			Preview session = menu.pendingPreview;
			if (session == null || !session.token.equals(token) || !session.network.equals(network)) {
				CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, "expired", List.of()), player);
				return;
			}
			menu.pendingPreview = null;
			GaugeCraftPlan fresh = GaugeCraftPlan.build(ticker.getLevel(), network, session.stack, session.count);
			// Refresh an expired preview even if the plan happens to be unchanged.
			// Only a second, explicit confirmation can submit the fresh order.
			if (player.server.getTickCount() - session.createdTick > PREVIEW_LIFETIME
				|| !fresh.ready() || !signature(fresh).equals(session.signature)) {
				preview(player, menu, network, session.stack, session.count, session.address, fresh, true);
				return;
			}
			boolean accepted = GaugeCraftJobs.get(player.server)
				.submit(player, ticker, network, session.stack, session.count, session.address, fresh);
			if (accepted)
				player.displayClientMessage(
					net.minecraft.network.chat.Component.translatable("create_biotech.gauge_craft.queued"), false);
			CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, accepted ? "accepted" : "busy",
				accepted ? List.of() : fresh.previewLines()), player);
			return;
		}
		if (count <= 0 || count > GaugeCraftPlan.MAX_REQUEST || stack.isEmpty()
			|| address.length() > 25
			|| menu.getGaugeOutputs().stream()
				.noneMatch(output -> ItemStack.isSameItemSameComponents(output, stack))) {
			CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, "unavailable", List.of()), player);
			return;
		}
		GaugeCraftPlan plan = GaugeCraftPlan.build(ticker.getLevel(), network, stack, count);
		preview(player, menu, network, stack.copyWithCount(1), count, address, plan, false);
	}

	private static void preview(ServerPlayer player, EndermanStockKeeperRequestMenu menu, UUID network, ItemStack stack,
		int count, String address, GaugeCraftPlan plan, boolean refreshed) {
		UUID token = UUID.randomUUID();
		menu.pendingPreview = plan.ready()
			? new Preview(token, player.server.getTickCount(), network, stack, count, address, signature(plan)) : null;
		String status = !plan.error().isEmpty() ? plan.error() : plan.missing() > 0 ? "missing"
			: refreshed ? "refreshed" : "ready";
		CBPackets.sendToPlayer(new GaugeCraftPreviewPacket(token, status,
			plan.previewLines()), player);
	}

	private static String signature(GaugeCraftPlan plan) {
		return plan.error() + ":" + plan.missing() + ":" + plan.lines() + ":" + plan.steps() + ":" + plan.stock();
	}
}
