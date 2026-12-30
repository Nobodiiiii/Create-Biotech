package com.nobodiiiii.createbiotech.content.largeculturechamber;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;

/** Request the chamber's posed cuboids before the block updates remove its client model. */
public record ChamberDeathPacket(BlockPos anchor, int entityId, float growth, float motion) {
	public ChamberDeathPacket(FriendlyByteBuf buffer) {
		this(buffer.readBlockPos(), buffer.readVarInt(), buffer.readFloat(), buffer.readFloat());
	}

	public void write(FriendlyByteBuf buffer) {
		buffer.writeBlockPos(anchor);
		buffer.writeVarInt(entityId);
		buffer.writeFloat(growth);
		buffer.writeFloat(motion);
	}
}
