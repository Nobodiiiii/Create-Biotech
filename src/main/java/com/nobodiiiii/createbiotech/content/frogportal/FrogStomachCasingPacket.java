package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public record FrogStomachCasingPacket(long room, @Nullable ResourceLocation casing) {

	public FrogStomachCasingPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarLong(), buffer.readNullable(FriendlyByteBuf::readResourceLocation));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarLong(room);
		buffer.writeNullable(casing, FriendlyByteBuf::writeResourceLocation);
	}

	public static void broadcast(MinecraftServer server, long room, @Nullable ResourceLocation casing) {
		ServerLevel level = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (level == null)
			return;
		FrogStomachCasingPacket packet = new FrogStomachCasingPacket(room, casing);
		level.players().forEach(player -> CBPackets.sendToPlayer(packet, player));
	}

	@SubscribeEvent
	public static void onChunkSent(ChunkWatchEvent.Sent event) {
		ServerLevel level = event.getLevel();
		if (!level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return;
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		long index = data.roomInChunk(event.getPos());
		FrogStomachRoom room = data.getRoom(index);
		if (room == null)
			return;
		CBPackets.sendToPlayer(new FrogStomachLightingPacket(index, room), event.getPlayer());
		ResourceLocation casing = data.getCasing(index);
		if (casing == null) {
			if (room.factory() && !data.hasInitializedOrganicApproaches(index)
				&& FrogStomachSpace.hasUncasedPortal(event.getChunk(), room))
				level.getServer().tell(new TickTask(level.getServer().getTickCount(),
					() -> FrogStomachSpace.initializeOrganicFactoryApproaches(level, index)));
			return;
		}
		CBPackets.sendToPlayer(new FrogStomachCasingPacket(index, casing), event.getPlayer());
		if (FrogStomachSpace.hasUncasedPortal(event.getChunk(), room))
			level.getServer().tell(new TickTask(level.getServer().getTickCount(),
				() -> FrogStomachSpace.syncCasedPortals(level, index, false)));
	}
}
