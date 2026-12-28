package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

public final class GreenprintAndQuillItem extends Item {
	private record Capture(int ticket, ItemStack quill, byte[] bytes) {}

	private static final Map<ServerPlayer, Capture> PENDING = new WeakHashMap<>();
	private static int nextTicket;

	public GreenprintAndQuillItem(Properties properties) {
		super(properties);
	}

	@Override
	public InteractionResult interactLivingEntity(ItemStack stack, Player player, LivingEntity target,
		InteractionHand hand) {
		if (hand != InteractionHand.MAIN_HAND || player.isSpectator() || !GreenprintData.canRecord(target))
			return InteractionResult.PASS;
		if (player instanceof ServerPlayer server) {
			try {
				byte[] bytes = GreenprintFiles.encode(GreenprintData.capture(target));
				Component name = target instanceof SlimeBionicEntity bionic && bionic.wildSlimeSize() == 0
					&& SlimeMimicHandler.isSlimeMimic(bionic) ? Component.empty() : target.getName();
				int ticket = ++nextTicket;
				PENDING.put(server, new Capture(ticket, server.getMainHandItem(), bytes));
				CBPackets.sendToPlayer(new GreenprintOpenPacket(ticket, name, bytes), server);
			} catch (IOException | RuntimeException e) {
				server.displayClientMessage(Component.translatable("message.create_biotech.greenprint.failed"), true);
			}
		}
		return InteractionResult.sidedSuccess(player.level().isClientSide);
	}

	/** The client only chooses the filename. The specimen always comes from the original server interaction. */
	public record Finish(int ticket, String file) {
		public Finish(FriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readUtf(GreenprintFiles.MAX_NAME));
		}

		public void write(FriendlyByteBuf buffer) {
			buffer.writeVarInt(ticket);
			buffer.writeUtf(file, GreenprintFiles.MAX_NAME);
		}

		public void handle(ServerPlayer player) {
			Capture capture = PENDING.get(player);
			if (capture == null || capture.ticket() != ticket)
				return;
			PENDING.remove(player);
			if (file.isEmpty())
				return;
			if (!player.isSpectator() && player.getMainHandItem() == capture.quill()
				&& capture.quill().is(CBItems.GREENPRINT_AND_QUILL.get())
				&& (player.getServer().isSingleplayerOwner(player.getGameProfile())
					|| capture.bytes().length <= GreenprintFiles.uploadLimit())) {
				try {
					ItemStack result = GreenprintFiles.store(player, file, capture.bytes());
					player.setItemInHand(InteractionHand.MAIN_HAND, result);
					return;
				} catch (IOException | RuntimeException ignored) {
					// Keep the quill and the local file if the server copy could not be written.
				}
			}
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.convert_failed"), true);
		}
	}
}
