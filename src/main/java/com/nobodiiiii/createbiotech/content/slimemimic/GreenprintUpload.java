package com.nobodiiiii.createbiotech.content.slimemimic;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;

/** Uploads keep running after the player closes the table, like Create's schematic sender. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class GreenprintUpload {
	private static final Deque<GreenprintUpload> ACTIVE = new ArrayDeque<>();
	private static boolean sentThisTick;
	private final ClientLevel level;
	private final BlockPos pos;
	private final int containerId;
	private final String file;
	private final byte[] data;
	private int offset;

	private GreenprintUpload(GreenprintTableMenu menu, String file, byte[] data) {
		level = Minecraft.getInstance().level;
		pos = menu.table.getBlockPos();
		containerId = menu.containerId;
		this.file = file;
		this.data = data;
	}

	/** Send exactly the compressed NBT that produced the displayed preview and donor list. */
	static void start(GreenprintTableMenu menu, String file, byte[] data) {
		if (!menu.canWrite() || !checkSize(data.length))
			return;
		GreenprintUpload upload = new GreenprintUpload(menu, file, data);
		if (ACTIVE.stream().anyMatch(active -> active.pos.equals(upload.pos) || active.file.equals(upload.file)))
			return;
		if (Minecraft.getInstance().isSingleplayer()) {
			while (upload.offset < upload.data.length)
				upload.sendChunk();
			return;
		}
		// The first packet needs the open menu. Give it priority over ongoing transfers.
		ACTIVE.addFirst(upload);
		sendNext();
	}

	static boolean checkSize(long size) {
		int limit = GreenprintFiles.uploadLimit();
		if (size <= limit)
			return true;
		Minecraft.getInstance().player.displayClientMessage(
			Component.translatable("message.create_biotech.greenprint_table.too_large", limit / 1000), false);
		return false;
	}

	private void sendChunk() {
		int end = Math.min(data.length, offset + GreenprintImportPacket.MAX_CHUNK);
		CBPackets.sendToServer(new GreenprintImportPacket(pos, containerId, file, data.length,
			offset, Arrays.copyOfRange(data, offset, end)));
		offset = end;
	}

	private static void sendNext() {
		if (sentThisTick || ACTIVE.isEmpty())
			return;
		sentThisTick = true;
		GreenprintUpload upload = ACTIVE.removeFirst();
		upload.sendChunk();
		if (upload.offset < upload.data.length)
			ACTIVE.addLast(upload);
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Pre event) {
		sentThisTick = false;
		if (ACTIVE.isEmpty())
			return;
		// Share one chunk per tick between uploads, even if the player switches tables.
		ClientLevel current = Minecraft.getInstance().level;
		ACTIVE.removeIf(upload -> upload.level != current);
		sendNext();
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		ACTIVE.clear();
		sentThisTick = false;
	}
}
