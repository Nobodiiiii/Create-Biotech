package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.content.schematics.client.ClientSchematicLoader;
import com.simibubi.create.infrastructure.config.AllConfigs;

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
	private static final List<GreenprintUpload> ACTIVE = new ArrayList<>();
	private final ClientLevel level;
	private final BlockPos pos;
	private final int containerId;
	private final String file;
	private final byte[] data;
	private int offset;
	private int cooldown = ClientSchematicLoader.PACKET_DELAY;

	private GreenprintUpload(GreenprintTableMenu menu, Path path) throws IOException {
		level = Minecraft.getInstance().level;
		pos = menu.table.getBlockPos();
		containerId = menu.containerId;
		file = path.getFileName().toString();
		data = GreenprintFiles.read(path);
	}

	static void start(GreenprintTableMenu menu, Path path) throws IOException {
		if (!menu.canWrite() || !checkSize(Files.size(path)))
			return;
		if (!ClientSchematicLoader.isGZIPEncoded(path.toFile())) {
			Minecraft.getInstance().player.displayClientMessage(
				Component.translatable("message.create_biotech.greenprint_table.wrong_format"), false);
			return;
		}
		GreenprintUpload upload = new GreenprintUpload(menu, path);
		if (ACTIVE.stream().noneMatch(active -> active.pos.equals(upload.pos) || active.file.equals(upload.file))
			&& !upload.send())
			ACTIVE.add(upload);
	}

	static boolean checkSize(long size) {
		int limit = GreenprintFiles.uploadLimit();
		if (size <= limit)
			return true;
		Minecraft.getInstance().player.displayClientMessage(
			Component.translatable("message.create_biotech.greenprint_table.too_large", limit / 1000), false);
		return false;
	}

	private boolean send() {
		int chunk = Math.min(GreenprintImportPacket.MAX_CHUNK, AllConfigs.server().schematics.maxSchematicPacketSize.get());
		int end = Math.min(data.length, offset + chunk);
		CBPackets.sendToServer(new GreenprintImportPacket(pos, containerId, file, data.length,
			offset, Arrays.copyOfRange(data, offset, end)));
		offset = end;
		return end == data.length;
	}

	private boolean tick() {
		if (Minecraft.getInstance().level != level)
			return true;
		if (cooldown-- > 0)
			return false;
		cooldown = ClientSchematicLoader.PACKET_DELAY;
		return send();
	}

	@SubscribeEvent
	public static void onTick(ClientTickEvent.Post event) {
		ACTIVE.removeIf(GreenprintUpload::tick);
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		ACTIVE.clear();
	}
}
