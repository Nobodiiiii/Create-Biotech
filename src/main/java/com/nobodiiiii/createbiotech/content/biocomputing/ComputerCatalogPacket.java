package com.nobodiiiii.createbiotech.content.biocomputing;

import com.google.gson.JsonParser;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.server.ServerAboutToStartEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** One bounded, validated snapshot for login and /reload. Includes generated KubeJS resources. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public record ComputerCatalogPacket(long revision, String json) {
	public ComputerCatalogPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarLong(), buffer.readUtf(ComputerCatalogLoader.MAX_PAYLOAD));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarLong(revision);
		buffer.writeUtf(json, ComputerCatalogLoader.MAX_PAYLOAD);
	}

	public void handle() {
		ComputerCatalog.publishClient(ComputerCatalogLoader.compileClient(JsonParser.parseString(json).getAsJsonObject(), revision));
	}

	@SubscribeEvent
	public static void start(ServerAboutToStartEvent event) {
		ComputerCatalogLoader.INSTANCE.activate(event.getServer().getResourceManager());
	}

	@SubscribeEvent
	public static void sync(OnDatapackSyncEvent event) {
		ComputerCatalogLoader.INSTANCE.activate(event.getPlayerList().getServer().getResourceManager());
		var catalog = ComputerCatalog.server();
		if (catalog != ComputerCatalog.EMPTY) {
			var packet = new ComputerCatalogPacket(catalog.revision(), catalog.payload);
			event.getRelevantPlayers().forEach(player -> CBPackets.sendToPlayer(packet, player));
		}
	}

	@SubscribeEvent
	public static void stop(ServerStoppedEvent event) { ComputerCatalog.publishServer(ComputerCatalog.EMPTY); }

	public static void logout() { ComputerCatalog.publishClient(ComputerCatalog.EMPTY); }
}
