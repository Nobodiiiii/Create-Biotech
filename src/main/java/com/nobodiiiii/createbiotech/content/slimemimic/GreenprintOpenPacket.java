package com.nobodiiiii.createbiotech.content.slimemimic;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;

/** A zero ticket opens a read-only preview. Otherwise the server is offering a capture for naming. */
public record GreenprintOpenPacket(int ticket, Component name, byte[] data) {
	public GreenprintOpenPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarInt(), ComponentSerialization.STREAM_CODEC.decode(buffer),
			buffer.readByteArray(GreenprintFiles.MAX_TRANSFER));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(ticket);
		ComponentSerialization.STREAM_CODEC.encode(buffer, name);
		buffer.writeByteArray(data);
	}
}
