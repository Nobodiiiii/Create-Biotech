package com.nobodiiiii.createbiotech.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;

import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticJointBlock;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticJointBlockEntity;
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
		List<Frame> frames = new ArrayList<>(sources.size());
		for (int source = 0; source < sources.size(); source++) {
			var state = sources.get(source);
			var socket = layout.socket(source);
			var offsets = new HashMap<Integer, Vec3>();
			var rotations = new HashMap<Integer, SurgicalCubeRotation>();
			for (var entry : state.boxes().entrySet()) {
				int cube = entry.getKey();
				var member = new CombinationMember(source, cube);
				var bone = pose.carrier(host, member);
				if (socket != null && socket.parentSource() >= 0 && cube == 0) {
					var parent = layout.socket(socket.parentSource());
					if (parent != null) bone = sampleParent(host, socket, parent, bone, pt);
				}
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
	 * A child socket sits on its immediate parent's tip, including a passive extension.
	 * Use only that parent's verified display pose. During a split the measured pose
	 * remains authoritative until the parent identity and plot agree again.
	 */
	private static SkeletonPose.Bone sampleParent(SlimeBionicEntity host, SkeletonPlan.Socket socket,
		SkeletonPlan.Socket parent, SkeletonPose.Bone fallback, float pt) {
		var mount = host.mountedSocket(parent.donor());
		if (mount == null || !mount.powered() || mount.source() != parent.source()
			|| !parent.donor().equals(mount.donor())) return fallback;
		BlockPos pos = BlockPos.containing(mount.plotPoint());
		if (!(SubLevelCompat.getContaining(host.level(), pos) instanceof ClientSubLevelAccess body)
			|| host.prostheticMount(body.getUniqueId()) != mount
			|| !(SubLevelCompat.getLoadedBlockEntity(host.level(), pos) instanceof ProstheticJointBlockEntity joint)
			|| joint.isRemoved() || !mount.jointId().equals(joint.knownJointId())
			|| !joint.localAnchor().equals(mount.plotPoint())) return fallback;
		var frame = body.renderPose(pt);
		var q = frame.orientation();
		if (!q.isFinite() || q.lengthSquared() < 1e-12) return fallback;
		var facing = joint.getBlockState().getValue(ProstheticJointBlock.FACING);
		var rest = ProstheticRig.linkRest(facing, parent);
		var rotation = BionicRiding.inverse(rest).then(new SurgicalCubeRotation(q.x(), q.y(), q.z(), q.w()));
		Vec3 tip = frame.transformPosition(mount.plotPoint()).add(rotation.rotate(mount.direction()));
		return Double.isFinite(tip.lengthSqr()) ? SkeletonPose.Bone.atContact(socket, rotation, tip) : fallback;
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
