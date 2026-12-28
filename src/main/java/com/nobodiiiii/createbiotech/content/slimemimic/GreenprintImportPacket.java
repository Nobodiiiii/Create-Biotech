package com.nobodiiiii.createbiotech.content.slimemimic;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** The first chunk requires the open menu. Remaining chunks belong to that player's table upload. */
public record GreenprintImportPacket(BlockPos pos, int containerId, String name, int total, int offset, byte[] data) {
	static final int MAX_CHUNK = 30 * 1024;

	public GreenprintImportPacket(FriendlyByteBuf buffer) {
		this(buffer.readBlockPos(), buffer.readVarInt(), buffer.readUtf(GreenprintFiles.MAX_NAME),
			buffer.readVarInt(), buffer.readVarInt(), buffer.readByteArray(MAX_CHUNK));
	}

	public void write(FriendlyByteBuf buffer) {
		buffer.writeBlockPos(pos);
		buffer.writeVarInt(containerId);
		buffer.writeUtf(name, GreenprintFiles.MAX_NAME);
		buffer.writeVarInt(total);
		buffer.writeVarInt(offset);
		buffer.writeByteArray(data);
	}

	public void handle(ServerPlayer player) {
		if (!player.isSpectator() && player.level().isLoaded(pos)
			&& player.level().getBlockEntity(pos) instanceof GreenprintTableBlockEntity table)
			table.receive(player, this);
	}
}
