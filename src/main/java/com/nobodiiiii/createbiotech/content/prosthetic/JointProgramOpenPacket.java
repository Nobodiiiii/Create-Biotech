package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Open the editor or acknowledge an edit. The client never needs live access to the sublevel's plot. */
public record JointProgramOpenPacket(ResourceLocation dimension, BlockPos pos, @Nullable UUID spaceId,
	UUID jointId, Result result, JointProgram program, int input, int output, LinkState link) {
	public enum LinkState { STATIONARY, AVAILABLE, RESERVED, SUSPENDED, FIXED, NECK, SHOULDER, ELBOW, HIP, KNEE }
	public enum Result { OPEN, SAVED, CONFLICT, UNAVAILABLE }

	public static void open(ServerPlayer player, ProstheticJointBlockEntity joint) {
		if (joint.canEdit(player)) {
			BlockPos pos = joint.getBlockPos();
			CBPackets.sendToPlayer(new JointProgramOpenPacket(player.level().dimension().location(), pos,
				SubLevelCompat.getSpaceId(player.level(), pos), joint.jointId(), Result.OPEN,
				joint.program(), joint.inputSignal(), joint.outputSignal(), joint.linkState()), player);
		}
	}

	public JointProgramOpenPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readNullable(b -> b.readUUID()),
			buffer.readUUID(), buffer.readEnum(Result.class), JointProgram.read(buffer),
			buffer.readUnsignedByte(), buffer.readUnsignedByte(), buffer.readEnum(LinkState.class));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeResourceLocation(dimension);
		buffer.writeBlockPos(pos);
		buffer.writeNullable(spaceId, (b, id) -> b.writeUUID(id));
		buffer.writeUUID(jointId);
		buffer.writeEnum(result);
		program.write(buffer);
		buffer.writeByte(input);
		buffer.writeByte(output);
		buffer.writeEnum(link);
	}
}
