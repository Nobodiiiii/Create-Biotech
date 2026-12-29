package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket.Result;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Compare the entire bounded original to avoid overwriting another player's edits. */
public record JointProgramSavePacket(ResourceLocation dimension, BlockPos pos, @Nullable UUID spaceId,
	UUID jointId, JointProgram original, JointProgram updated) {

	public JointProgramSavePacket(JointProgramOpenPacket opened, JointProgram updated) {
		this(opened.dimension(), opened.pos(), opened.spaceId(), opened.jointId(), opened.program(), updated);
	}

	public JointProgramSavePacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readNullable(b -> b.readUUID()),
			buffer.readUUID(), JointProgram.read(buffer), JointProgram.read(buffer));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeResourceLocation(dimension);
		buffer.writeBlockPos(pos);
		buffer.writeNullable(spaceId, (b, id) -> b.writeUUID(id));
		buffer.writeUUID(jointId);
		original.write(buffer);
		updated.write(buffer);
	}

	public void handle(ServerPlayer player) {
		if (!dimension.equals(player.level().dimension().location())
			|| !(SubLevelCompat.resolveBlockEntityFast(player.level(), pos, spaceId) instanceof ProstheticJointBlockEntity joint)
			|| !jointId.equals(joint.jointId()) || !joint.canEdit(player)) {
			CBPackets.sendToPlayer(new JointProgramOpenPacket(dimension, pos, spaceId, jointId,
				Result.UNAVAILABLE, JointProgram.EMPTY, 0, 0, JointProgramOpenPacket.LinkState.SUSPENDED), player);
			return;
		}
		boolean accepted = original.equals(joint.program()) || updated.equals(joint.program());
		if (accepted && !updated.equals(joint.program())) joint.setProgram(updated);
		CBPackets.sendToPlayer(new JointProgramOpenPacket(dimension, pos, spaceId, jointId,
			accepted ? Result.SAVED : Result.CONFLICT, joint.program(), joint.inputSignal(), joint.outputSignal(), joint.linkState()), player);
	}
}
