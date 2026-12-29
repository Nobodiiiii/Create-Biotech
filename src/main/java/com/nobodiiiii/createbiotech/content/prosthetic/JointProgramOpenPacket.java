package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramWire;
import com.nobodiiiii.createbiotech.content.biocomputing.JointPrograms;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Open the editor or acknowledge an edit. The client never needs live access to the sublevel's plot. */
public record JointProgramOpenPacket(ResourceLocation dimension, BlockPos pos, @Nullable UUID spaceId,
	UUID jointId, Result result, ComputerProgram program, int input, int output, LinkState link,
	ProstheticRole role, int allowedRoles, long revision, long catalogRevision, Status status) {
	public enum LinkState { STATIONARY, AVAILABLE, RESERVED, SUSPENDED, FIXED, NECK, SHOULDER, ELBOW, HIP, KNEE }
	public enum Result { OPEN, SAVED, CONFLICT, UNAVAILABLE, INVALID, CATALOG_CHANGED, SAMPLE, OUT_OF_RANGE, ROLE_RESTRICTED }

	public record Status(JointTelemetry physical, double energy, double wear, double effort,
		boolean exhausted, JointProgram.Mode mode) {
		static final Status EMPTY = new Status(JointTelemetry.EMPTY, 100, 0, 0, false, JointProgram.Mode.RELAX);

		Status(FriendlyByteBuf in) {
			this(JointTelemetry.read(in), in.readFloat(), in.readFloat(), in.readFloat(),
				in.readBoolean(), in.readEnum(JointProgram.Mode.class));
		}

		void write(FriendlyByteBuf out) {
			physical.write(out);
			out.writeFloat((float) energy).writeFloat((float) wear).writeFloat((float) effort);
			out.writeBoolean(exhausted);
			out.writeEnum(mode);
		}
	}

	public static void open(ServerPlayer player, ProstheticJointBlockEntity joint) {
		if (joint.canEdit(player)) send(player, joint, Result.OPEN);
	}

	static void send(ServerPlayer player, ProstheticJointBlockEntity joint, Result result) {
		send(player, joint, result, joint.allowedRoles());
	}

	static void send(ServerPlayer player, ProstheticJointBlockEntity joint, Result result, int choices) {
		BlockPos pos = joint.getBlockPos();
		CBPackets.sendToPlayer(new JointProgramOpenPacket(player.level().dimension().location(), pos,
			SubLevelCompat.getSpaceId(player.level(), pos), joint.jointId(), result,
			result == Result.SAMPLE ? ComputerProgram.EMPTY : joint.program(),
			joint.inputSignal(), joint.outputSignal(), joint.linkState(), joint.role(), choices,
			joint.revision(), ComputerCatalog.server().revision(), joint.status()), player);
	}

	public JointProgramOpenPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readNullable(b -> b.readUUID()),
			buffer.readUUID(), buffer.readEnum(Result.class), ComputerProgramWire.read(buffer, JointPrograms.catalog(ComputerCatalog.client()), JointPrograms.MAX_NODES),
			buffer.readUnsignedByte(), buffer.readUnsignedByte(), buffer.readEnum(LinkState.class),
			buffer.readEnum(ProstheticRole.class), buffer.readVarInt(), buffer.readLong(), buffer.readLong(), new Status(buffer));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeResourceLocation(dimension);
		buffer.writeBlockPos(pos);
		buffer.writeNullable(spaceId, (b, id) -> b.writeUUID(id));
		buffer.writeUUID(jointId);
		buffer.writeEnum(result);
		ComputerProgramWire.write(buffer, program);
		buffer.writeByte(input);
		buffer.writeByte(output);
		buffer.writeEnum(link);
		buffer.writeEnum(role);
		buffer.writeVarInt(allowedRoles);
		buffer.writeLong(revision);
		buffer.writeLong(catalogRevision);
		status.write(buffer);
	}
}
