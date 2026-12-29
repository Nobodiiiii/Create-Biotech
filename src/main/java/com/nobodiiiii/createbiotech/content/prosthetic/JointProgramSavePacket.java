package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramWire;
import com.nobodiiiii.createbiotech.content.biocomputing.JointPrograms;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket.Result;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.network.CBPackets;

import io.netty.buffer.Unpooled;
import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** A null canvas requests only a live instrument reading. Empty programs are valid edits. */
public record JointProgramSavePacket(ResourceLocation dimension, BlockPos pos, @Nullable UUID spaceId,
	UUID jointId, long revision, long catalogRevision, ProstheticRole role, @Nullable ComputerProgram updated) {

	public JointProgramSavePacket(JointProgramOpenPacket opened, @Nullable ComputerProgram updated) {
		this(opened.dimension(), opened.pos(), opened.spaceId(), opened.jointId(), opened.revision(), opened.catalogRevision(),
			opened.role(), updated);
	}

	public JointProgramSavePacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readResourceLocation(), buffer.readBlockPos(), buffer.readNullable(b -> b.readUUID()),
			buffer.readUUID(), buffer.readLong(), buffer.readLong(), buffer.readEnum(ProstheticRole.class),
			buffer.readBoolean() ? ComputerProgramWire.read(buffer, JointPrograms.catalog(ComputerCatalog.server()), JointPrograms.MAX_NODES) : null);
	}

	/** Reserve space for endpoint metadata and the network envelope, including multibyte labels. */
	public static boolean fits(ComputerProgram program) {
		var buffer = new FriendlyByteBuf(Unpooled.buffer());
		try {
			ComputerProgramWire.write(buffer, program);
			return buffer.readableBytes() <= 30 * 1024;
		} finally {
			buffer.release();
		}
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeResourceLocation(dimension);
		buffer.writeBlockPos(pos);
		buffer.writeNullable(spaceId, (b, id) -> b.writeUUID(id));
		buffer.writeUUID(jointId);
		buffer.writeLong(revision);
		buffer.writeLong(catalogRevision);
		buffer.writeEnum(role);
		buffer.writeBoolean(updated != null);
		if (updated != null) ComputerProgramWire.write(buffer, updated);
	}

	public void handle(ServerPlayer player) {
		if (!dimension.equals(player.level().dimension().location())
			|| !(SubLevelCompat.resolveBlockEntityFast(player.level(), pos, spaceId) instanceof ProstheticJointBlockEntity joint)
			|| !jointId.equals(joint.jointId()) || !joint.canEdit(player)) {
			CBPackets.sendToPlayer(new JointProgramOpenPacket(dimension, pos, spaceId, jointId,
				updated == null ? Result.OUT_OF_RANGE : Result.UNAVAILABLE, ComputerProgram.EMPTY,
				0, 0, JointProgramOpenPacket.LinkState.SUSPENDED, ProstheticRole.ATTACH, 0,
				0, 0, JointProgramOpenPacket.Status.EMPTY), player);
			return;
		}
		if (updated == null) {
			JointProgramOpenPacket.send(player, joint, Result.SAMPLE);
			return;
		}
		ComputerCatalog catalog = ComputerCatalog.server();
		// Resolving the parent may import a legacy binding and advance the revision.
		int choices = joint.allowedRoles();
		Result result;
		if (catalogRevision != catalog.revision()) {
			result = Result.CATALOG_CHANGED;
		} else if (revision != joint.revision()) {
			result = Result.CONFLICT;
		} else if (role != joint.role() && (choices & role.bit()) == 0) {
			result = Result.ROLE_RESTRICTED;
		} else {
			ComputerProgram submitted = updated.rebind(JointPrograms.catalog(catalog));
			result = fits(submitted) && joint.setProgram(submitted, role) ? Result.SAVED : Result.INVALID;
		}
		JointProgramOpenPacket.send(player, joint, result, choices);
	}
}
