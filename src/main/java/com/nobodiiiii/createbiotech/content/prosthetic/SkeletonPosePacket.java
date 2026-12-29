package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayList;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A full, independently decodable frame. The root retains world precision while each
 * additional bone uses 20 bytes (relative translation and normalized quaternion). */
public record SkeletonPosePacket(int entityId, UUID host, int tick, @Nullable SkeletonPose pose) {
	public SkeletonPosePacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarInt(), buffer.readUUID(), buffer.readVarInt(), readPose(buffer));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(entityId);
		buffer.writeUUID(host);
		buffer.writeVarInt(tick);
		buffer.writeByte(pose == null ? 0 : pose.bones().size());
		if (pose == null) return;
		Vec3 origin = pose.root().translation();
		buffer.writeVec3(origin);
		for (int i = 0; i < pose.bones().size(); i++) {
			var bone = pose.bone(i);
			if (i != 0) {
				var position = bone.translation();
				buffer.writeFloat((float) (position.x - origin.x));
				buffer.writeFloat((float) (position.y - origin.y));
				buffer.writeFloat((float) (position.z - origin.z));
			}
			var rotation = bone.rotation();
			buffer.writeShort((int) Math.round(rotation.x() * 32767));
			buffer.writeShort((int) Math.round(rotation.y() * 32767));
			buffer.writeShort((int) Math.round(rotation.z() * 32767));
			buffer.writeShort((int) Math.round(rotation.w() * 32767));
		}
	}

	private static @Nullable SkeletonPose readPose(RegistryFriendlyByteBuf buffer) {
		int count = buffer.readUnsignedByte();
		if (count == 0) return null;
		if (count > SkeletonPlan.MAX_BODIES)
			throw new IllegalArgumentException("Physical skeleton exceeds bone limit");
		var bones = new ArrayList<SkeletonPose.Bone>(count);
		Vec3 origin = buffer.readVec3();
		for (int i = 0; i < count; i++) {
			Vec3 position = i == 0 ? origin : origin.add(buffer.readFloat(), buffer.readFloat(), buffer.readFloat());
			// SurgicalCubeRotation normalizes its inputs.
			var rotation = new SurgicalCubeRotation(buffer.readShort(), buffer.readShort(),
				buffer.readShort(), buffer.readShort());
			bones.add(new SkeletonPose.Bone(rotation, position));
		}
		return new SkeletonPose(bones);
	}

	public void apply(Level level) {
		if (level.getEntity(entityId) instanceof SlimeBionicEntity entity && host.equals(entity.getUUID()))
			SkeletonPose.receive(entity, tick, pose);
	}
}
