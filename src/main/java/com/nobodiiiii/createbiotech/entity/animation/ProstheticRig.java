package com.nobodiiiii.createbiotech.entity.animation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticJointBlock;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticJointBlockEntity;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticLinks;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts.Mount;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticPhysics;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticReaction;
import com.nobodiiiii.createbiotech.content.surgery.ProstheticPlacement;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.ArmAttackGeometry;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.BionicRiding;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.entity.SlimeBionicCombat;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.CubeBox;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Transform;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Member;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.ResolvedLimb;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Rig;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One cached, server-side native skeleton per equipped host. Runtime poses are never saved in the assembly. */
public final class ProstheticRig {
	private final Rig rig;
	private final ProstheticReaction reaction = new ProstheticReaction();
	private final List<Socket> sockets;

	private ProstheticRig(Rig rig, List<Socket> sockets) {
		this.rig = rig;
		this.sockets = sockets;
	}

	@Nullable
	public static ProstheticRig create(SurgicalAssembly body) {
		var geometry = body.attackGeometry();
		if (geometry == null || body.sources().stream().noneMatch(source -> source.profile().isProsthetic()))
			return null;
		// Carrier corners already include all static placement offsets and tilts, in the body's zero-yaw frame.
		List<SourceState> sources = new ArrayList<>();
		for (int i = 0; i < body.sources().size(); i++)
			sources.add(new SourceState(new HashMap<>(), Map.of(), Map.of()));
		geometry.carrierCubes().forEach((key, corners) -> {
			if (key.source() >= 0 && key.source() < sources.size() && body.sources().get(key.source()).containsCube(key.cube()))
				sources.get(key.source()).boxes().put(key.cube(), CubeBox.of(corners, SlimeBionicAnimator.BODY_SPACE));
		});
		Rig rig = SlimeBionicAnimator.rig(body, sources);
		List<Socket> sockets = new ArrayList<>();
		for (int i = 0; i < sources.size(); i++) {
			var source = body.sources().get(i);
			if (!source.profile().isProsthetic()) continue;
			CubeBox box = sources.get(i).boxes().get(0);
			if (box == null) continue;
			Member member = new Member(i, 0);
			ResolvedLimb limb = null;
			for (var candidate : rig.limbs)
				if (candidate.members().contains(member)) {
					limb = candidate;
					break;
				}
			ArmAttackGeometry arm = limb == null || limb.arm() == null ? null
				: geometry.arm(limb.arm().left(), limb.arm().slot());
			Vec3 root = limb == null ? fixedRoot(body, i) : limb.pivot();
			Vec3 direction = box.center().subtract(root);
			if (direction.lengthSqr() < 1e-8) direction = new Vec3(0, 1, 0);
			// Pick the socket face opposite the attachment. Its stored cube frame also preserves
			// a wrench's twist about this axis, even when the donor was laid on its side.
			var rest = BionicRiding.restRotation(body, new CombinationMember(i, 0));
			Vec3 local = BionicRiding.inverse(rest).rotate(direction);
			Direction face = Direction.getNearest(local.x, local.y, local.z);
			var basis = align(Direction.DOWN, face).then(rest);
			sockets.add(new Socket(i, limb == null ? -1 : rig.limbs.indexOf(limb), source.donorId(), limb == null ? null : limb.type(), arm, box.center(), basis));
		}
		return sockets.isEmpty() ? null : new ProstheticRig(rig, sockets);
	}

	private static Vec3 fixedRoot(SurgicalAssembly body, int source) {
		for (var bond : body.joints()) {
			CombinationMember parent;
			if (bond.firstSource() == source) parent = new CombinationMember(bond.secondSource(), bond.secondCube());
			else if (bond.secondSource() == source) parent = new CombinationMember(bond.firstSource(), bond.firstCube());
			else continue;
			Vec3 origin = body.attackGeometry().carrierOrigins().get(parent);
			if (origin != null) return origin;
		}
		return Vec3.ZERO;
	}

	private static SurgicalCubeRotation align(Direction from, Direction to) {
		if (from == to) return SurgicalCubeRotation.IDENTITY;
		if (from == to.getOpposite())
			return SurgicalCubeRotation.around(from.getAxis().isVertical() ? Direction.EAST : Direction.UP, 180);
		return SurgicalCubeRotation.around(Vec3.atLowerCornerOf(from.getNormal()).cross(
			Vec3.atLowerCornerOf(to.getNormal())), 90);
	}

	/** Only currently claimed machines are ignored. Rebuild the synced set on endpoint transitions. */
	public void prepare(SlimeBionicEntity host) {
		boolean changed = false;
		for (Socket socket : sockets) {
			var next = ProstheticLinks.resolve(host, socket.donor);
			if (socket.joint == next) {
				if (next != null && socket.facing != next.getBlockState().getValue(ProstheticJointBlock.FACING))
					changed = true;
				continue;
			}
			socket.stop();
			socket.joint = next;
			changed = true;
		}
		if (changed) syncMounts(host);
		reaction.clear();
		for (Socket socket : sockets)
			if (socket.connected())
				ProstheticPhysics.collectReaction(host, socket.joint, reaction);
		host.applyProstheticReaction(reaction);
	}

	private void syncMounts(SlimeBionicEntity host) {
		var mounts = new HashMap<UUID, Mount>();
		for (Socket socket : sockets) {
			if (!socket.connected()) continue;
			socket.facing = socket.joint.getBlockState().getValue(ProstheticJointBlock.FACING);
			var id = SubLevelCompat.getSpaceId(host.level(), socket.joint.getBlockPos());
			if (id != null)
				mounts.put(id, new Mount(socket.source, socket.donor, socket.joint.localAnchor(),
					socket.contact.subtract(socket.center), socket.powered));
		}
		host.setProstheticSpaces(mounts);
	}

	public void tick(SlimeBionicEntity host) {
		boolean changed = false;
		BionicPoseSolver.JointPose pose = null;
		for (Socket socket : sockets) {
			if (!socket.connected()) continue;
			if (pose == null) pose = BionicPoseSolver.solve(host, rig, 1);
			boolean driving = socket.limbIndex >= 0 && pose.driven().get(socket.limbIndex);
			Transform nativePose = driving ? pose.limbs()[socket.limbIndex]
				: socket.type == SurgicalLimbType.HIP || socket.type == SurgicalLimbType.KNEE ? pose.swim() : pose.body();
			boolean wasPowered = socket.powered;
			socket.drive(host, nativePose, driving);
			changed |= wasPowered != socket.powered;
		}
		if (changed) syncMounts(host);
	}

	public void stop() {
		sockets.forEach(Socket::stop);
	}

	/** The targeting envelope includes metal. Attack cadence, attributes and traits still use the organic arm. */
	public ArmAttackGeometry range(ArmAttackGeometry arm) {
		double reach = arm.reach();
		for (Socket socket : sockets)
			if (socket.arm == arm && socket.connected())
				reach = Math.max(reach, arm.origin().distanceTo(socket.center) + ProstheticPhysics.reach(socket.joint));
		if (reach <= arm.reach()) return arm;
		return new ArmAttackGeometry(arm.origin(), (float) Math.min(SurgicalAssembly.MAX_BODY_SIZE * 2, reach),
			arm.minimumY(), arm.maximumY(), arm.radius(), arm.volume(), arm.restDirection(), arm.hasElbow(),
			arm.sourceId(), arm.cubeId());
	}

	public boolean contact(ArmAttackGeometry arm, AABB target, boolean nativeHit) {
		boolean physical = false;
		for (Socket socket : sockets) {
			if (socket.arm != arm || !socket.connected()) continue;
			physical = true;
			if (ProstheticPhysics.hits(socket.joint, target)) return true;
		}
		return !physical && nativeHit;
	}

	private static final class Socket {
		final int source, limbIndex;
		boolean powered;
		Direction facing = Direction.UP;
		final UUID donor;
		@Nullable final SurgicalLimbType type;
		@Nullable final ArmAttackGeometry arm;
		final Vec3 center, contact;
		final SurgicalCubeRotation basis;
		@Nullable ProstheticJointBlockEntity joint;

		Socket(int source, int limbIndex, UUID donor, @Nullable SurgicalLimbType type, @Nullable ArmAttackGeometry arm,
			Vec3 center, SurgicalCubeRotation basis) {
			this.source = source;
			this.limbIndex = limbIndex;
			this.donor = donor;
			this.type = type;
			this.arm = arm;
			this.center = center;
			this.basis = basis;
			this.contact = center.add(basis.rotate(new Vec3(0, -ProstheticPlacement.SIZE / 2 + 1.0 / 32, 0)));
		}

		boolean connected() {
			return joint != null && !joint.isRemoved() && donor.equals(joint.bindingId());
		}

		void stop() {
			if (connected()) {
				ProstheticPhysics.stop(joint);
				joint.setOutputSignal(0);
			}
			joint = null;
			powered = false;
		}

		JointProgram.Phase phase(SlimeBionicEntity host) {
			if (arm == null || host.getAttackActionTick() <= 0 || arm != host.getAssembly().attackGeometry()
				.arm(host.isAttackActionLeft(), host.getAttackActionArmSlot())) return JointProgram.Phase.NONE;
			int elapsed = host.getAttackActionDuration() - host.getAttackActionTick();
			int start = host.getAttackActionContactStartTick();
			if (elapsed < start) return JointProgram.Phase.WINDUP;
			return SlimeBionicCombat.isContactTick(elapsed, start) ? JointProgram.Phase.STRIKE : JointProgram.Phase.RECOVERY;
		}

		void drive(SlimeBionicEntity host, Transform nativePose, boolean driving) {
			var nativeRotation = nativePose.rotation();
			var angles = new Quaterniond(nativeRotation.x(), nativeRotation.y(), nativeRotation.z(), nativeRotation.w())
				.getEulerAnglesZYX(new Vector3d());
			var input = new JointProgram.Input(type, driving,
				host.walkAnimation.speed() > 0.03f || host.getDeltaMovement().horizontalDistanceSqr() > 0.0004,
				host.onGround() || host.hasProstheticSupport(), host.getTarget() != null, host.hurtTime > 0, phase(host), joint.inputSignal(),
				host.level().getGameTime(), Math.toDegrees(angles.x), Math.toDegrees(angles.y), Math.toDegrees(angles.z));
			var output = joint.evaluate(input);
			var animated = blend(nativeRotation, output.blend());
			var adjust = SurgicalCubeRotation.around(Direction.EAST, output.pitch())
				.then(SurgicalCubeRotation.around(Direction.UP, output.yaw()))
				.then(SurgicalCubeRotation.around(Direction.SOUTH, output.roll()));
			var orientation = adjust.then(basis).then(animated);
			// The pad hinges at the tissue surface. Turning the machine cannot orbit the contact point
			// around the socket. Seat it half a model pixel into the tissue to hide rounding cracks.
			Vec3 anchor = host.bodyToWorld(nativePose.apply(contact));
			float sittingScale = host.sittingHeightScale();
			if (sittingScale != 1)
				anchor = anchor.add(0, (anchor.y - host.getY()) * (sittingScale - 1), 0);
			var world = host.isBlockAttached() ? host.blockAttachmentRotation()
				: SurgicalCubeRotation.around(Direction.UP, -host.yBodyRot);
			var plotRotation = align(facing, Direction.UP).then(orientation).then(world);
			powered = ProstheticPhysics.drive(host, joint, anchor, plotRotation, output.power());
			joint.applyOutput(type, output.signal());
		}

		static SurgicalCubeRotation blend(SurgicalCubeRotation rotation, double weight) {
			if (weight >= 1 || rotation.isIdentity()) return rotation;
			if (weight <= 0) return SurgicalCubeRotation.IDENTITY;
			Quaterniond q = new Quaterniond().slerp(new Quaterniond(rotation.x(), rotation.y(), rotation.z(), rotation.w()), weight);
			return new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
		}
	}
}
