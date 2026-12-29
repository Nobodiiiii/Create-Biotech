package com.nobodiiiii.createbiotech.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPose;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.animation.ProstheticRig;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Frame;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.companion.ClientSubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.Vec3;

/** Projects the actual rigid transforms into the existing per-cube render format. */
final class SkeletonFrames {
	private SkeletonFrames() {}

	static List<Frame> resolve(SlimeBionicEntity host, SkeletonPose pose, List<SourceState> sources,
		Vec3 modelOffset, float pt) {
		var layout = host.skeletonHistory.layout();
		var assembly = host.getAssembly();
		var origins = assembly.attackGeometry().carrierOrigins();
		Vec3 renderOrigin = renderOrigin(host, pt);
		var transforms = pose.bones().toArray(SkeletonPose.Bone[]::new);
		for (var socket : layout.plan().sockets())
			if (socket.articulated()) sampleMachine(host, socket, transforms, pt);

		List<Frame> frames = new ArrayList<>(sources.size());
		for (int source = 0; source < sources.size(); source++) {
			var state = sources.get(source);
			var offsets = new HashMap<Integer, Vec3>();
			var rotations = new HashMap<Integer, SurgicalCubeRotation>();
			for (var entry : state.boxes().entrySet()) {
				int cube = entry.getKey();
				var member = new CombinationMember(source, cube);
				int index = layout.boneIndex(member);
				var bone = transforms[index < transforms.length ? index : 0];
				// The draw plan rotates about the measured cube centre and applies offsets
				// after the pose stack. Keep its static rotation and its baked offset once.
				Vec3 center = entry.getValue().center().add(modelOffset);
				Vec3 point = bone.apply(origins.getOrDefault(member, center));
				offsets.put(cube, point.subtract(renderOrigin).subtract(center)
					.add(state.offsets().getOrDefault(cube, Vec3.ZERO)));
				rotations.put(cube, state.rotations().getOrDefault(cube, SurgicalCubeRotation.IDENTITY)
					.then(bone.rotation()));
			}
			frames.add(new Frame(offsets, rotations));
		}
		return frames;
	}

	/**
	 * When the entire distal bone is a machine, Sable already has its exact display pose,
	 * including the arc of a pad away from its centre of mass. Read it without moving it.
	 * If tracking the plot has not begun yet, keep the measured network pose.
	 */
	private static void sampleMachine(SlimeBionicEntity host, SkeletonPlan.Socket socket,
		SkeletonPose.Bone[] transforms, float pt) {
		int index = socket.limbIndex() + 1;
		if (index <= 0 || index >= transforms.length) return;
		var mount = host.mountedSocket(socket.donor());
		if (mount == null || !mount.powered() || mount.source() != socket.source()) return;
		BlockPos pos = BlockPos.containing(mount.plotPoint());
		if (!(SubLevelCompat.getContaining(host.level(), pos) instanceof ClientSubLevelAccess body)
			|| host.prostheticMount(body.getUniqueId()) != mount) return;
		var frame = body.renderPose(pt);
		var q = frame.orientation();
		Vec3 contact = frame.transformPosition(mount.plotPoint());
		if (!q.isFinite() || !Double.isFinite(contact.lengthSqr())) return;
		Vec3 normal = mount.plotPoint().subtract(Vec3.atCenterOf(pos));
		var facing = Direction.getNearest(normal.x, normal.y, normal.z);
		var rest = ProstheticRig.align(facing, Direction.UP).then(socket.basis());
		var rotation = BionicRiding.inverse(rest).then(new SurgicalCubeRotation(q.x(), q.y(), q.z(), q.w()));
		transforms[index] = new SkeletonPose.Bone(rotation, contact.subtract(rotation.rotate(socket.contact())));
	}

	/** Match the draw origin that Sable uses for an entity standing on an unrelated carrier. */
	private static Vec3 renderOrigin(SlimeBionicEntity host, float pt) {
		Vec3 previous = new Vec3(host.xOld, host.yOld, host.zOld);
		var carrier = SubLevelCompat.getTrackingOrVehicleSubLevel(host);
		if (carrier == null || host.isPassenger() || host.ownsProstheticSpace(carrier.getUniqueId()))
			return previous.lerp(host.position(), pt);
		Vec3 start = SubLevelCompat.toPreviousLocal(carrier, previous);
		Vec3 end = SubLevelCompat.toLocal(carrier, host.position());
		return SubLevelCompat.toRenderWorld(carrier, start.lerp(end, pt), pt);
	}
}
