package com.nobodiiiii.createbiotech.content.biocomputing;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;

/** Finishes the vanilla block interaction without accepting a program or an operator from the client. */
public record ComputerLeverPacket(BlockPos pos, Action action) {
	public enum Action { CANCEL, START, STOP }

	public ComputerLeverPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readBlockPos(), buffer.readEnum(Action.class));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeBlockPos(pos);
		buffer.writeEnum(action);
	}

	public void handle(ServerPlayer player) {
		var level = player.serverLevel();
		if (level.isLoaded(pos) && level.getBlockEntity(pos) instanceof ComputerBlockEntity computer)
			computer.finishLeverPull(player, action);
	}
}
