package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerLevel;

public record FrogStomachLightingPacket(long index, FrogStomachRoom room) {
	public FrogStomachLightingPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarLong(), new FrogStomachRoom(buffer.readBlockPos(), buffer.readVarInt(), buffer.readVarInt(),
			buffer.readBoolean(), buffer.readVarInt()));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarLong(index);
		buffer.writeBlockPos(room.origin());
		buffer.writeVarInt(room.width());
		buffer.writeVarInt(room.height());
		buffer.writeBoolean(room.factory());
		buffer.writeVarInt(room.lightingVersion());
	}

	static void broadcast(ServerLevel level, long index, FrogStomachRoom room) {
		FrogStomachLightingPacket packet = new FrogStomachLightingPacket(index, room);
		level.players().forEach(player -> CBPackets.sendToPlayer(packet, player));
	}
}
