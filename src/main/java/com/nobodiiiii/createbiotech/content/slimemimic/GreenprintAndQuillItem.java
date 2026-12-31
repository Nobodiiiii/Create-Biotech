package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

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
			if (!GreenprintData.recordingAllowed(target)) {
				server.displayClientMessage(Component.translatable("message.create_biotech.greenprint.recording_disabled"), true);
				return InteractionResult.CONSUME;
			}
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

	/** The client supplies the filename and mesh dimensions. The server keeps the original specimen. */
	public record Finish(int ticket, String file, @Nullable GreenprintModelSize size) {
		public Finish(FriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readUtf(GreenprintFiles.MAX_NAME),
				buffer.readNullable(buf -> new GreenprintModelSize(buf.readFloat(), buf.readFloat(), buf.readFloat())));
		}

		public void write(FriendlyByteBuf buffer) {
			buffer.writeVarInt(ticket);
			buffer.writeUtf(file, GreenprintFiles.MAX_NAME);
			buffer.writeNullable(size, (buf, model) -> {
				buf.writeFloat(model.width());
				buf.writeFloat(model.height());
				buf.writeFloat(model.depth());
			});
		}

		public void handle(ServerPlayer player) {
			Capture capture = PENDING.get(player);
			if (capture == null || capture.ticket() != ticket)
				return;
			PENDING.remove(player);
			if (file.isEmpty())
				return;
			if (size != null && size.valid() && !player.isSpectator() && player.getMainHandItem() == capture.quill()
				&& capture.quill().is(CBItems.GREENPRINT_AND_QUILL.get())) {
				try {
					var specimen = GreenprintFiles.decode(capture.bytes());
					size.writeTo(specimen);
					byte[] data = GreenprintFiles.encode(specimen);
					ItemStack result = GreenprintFiles.store(player, file, data);
					player.setItemInHand(InteractionHand.MAIN_HAND, result);
					return;
				} catch (GreenprintFiles.UploadLimitException e) {
					player.displayClientMessage(e.message, true);
					return;
				} catch (IOException | RuntimeException ignored) {
					// Keep the quill and the local file if the server copy could not be written.
				}
			}
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.convert_failed"), true);
		}
	}
}
