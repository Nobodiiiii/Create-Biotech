package com.nobodiiiii.createbiotech.content.prosthetic;

import static com.nobodiiiii.createbiotech.content.prosthetic.SkeletonJoint.*;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Load-aware postural control. Only external support, swimming or wings can supply a
 * righting moment. Foot traction itself is always solved by Rapier. */
final class SkeletonBalance {
	private static final Vec3 UP = new Vec3(0, 1, 0);
	SurgicalCubeRotation torso = SurgicalCubeRotation.IDENTITY;
	Vec3 intent = Vec3.ZERO;
	boolean flying, swimming, supported, fallen;
	double pitch, roll;
	double groundY = Double.NaN;
	private double footing, platformX, platformZ;
	private boolean walking;
	private Vec3 supportError = Vec3.ZERO;
	private Vec3 supportCenter = Vec3.ZERO;
	private double supportWeight, leanX, leanZ, stanceSide, totalMass, organicMass;
	private int proneTicks;
	private final Vector3d motion = new Vector3d(), angular = new Vector3d(), torque = new Vector3d();
	private final Vector3d force = new Vector3d(), tmp = new Vector3d();
	private final Quaterniond desired = new Quaterniond();

	void observe(SableSkeleton skeleton, SkeletonPose pose) {
		var host = skeleton.host;
		float yaw = host.yBodyRot * Mth.DEG_TO_RAD;
		var up = pose.root().rotation().rotate(UP).yRot(yaw);
		pitch = Math.toDegrees(Math.atan2(up.z, up.y));
		roll = Math.toDegrees(Math.atan2(-up.x, up.y));
		// Hysteresis avoids continually re-entering get-up during a stagger.
		if (up.y < 0.42) fallen = true;
		else if (up.y > 0.85) fallen = false;
		proneTicks = fallen ? Math.min(100, proneTicks + 1) : 0;
		supportWeight = totalMass = organicMass = stanceSide = 0;
		supportCenter = Vec3.ZERO;
		groundY = Double.NaN;
		footing = platformX = platformZ = 0;
		int hips = 0;
		double midline = skeleton.plan.bodies().getFirst().bounds().getCenter().x;
		var center = new Vector3d();
		for (var part : skeleton.plan.bodies()) {
			var box = skeleton.bodies[part.id()];
			center.fma(part.mass(), box.getPose().position());
			totalMass += part.mass();
			organicMass += part.mass();
			var point = OrganicGround.contact(host, part, pose.bone(part.limbIndex() + 1));
			if (point != null) support(point, part.mass());
		}
		for (var edge : skeleton.edges) {
			if (edge.link != null && edge.attached) {
				double mass = edge.child.getMassTracker().getMass();
				totalMass += mass;
				center.fma(mass, edge.pose().position());
				if (edge.support != null) {
					support(edge.support, Math.max(0.1, mass * (0.25 + edge.stance)));
					// Select an actual loaded surface, not an average between two stair treads.
					double weight = edge.pressure * (0.25 + edge.stance);
					if (edge.foot && weight > footing) {
						footing = weight;
						groundY = edge.support.y;
						platformX = edge.platformX;
						platformZ = edge.platformZ;
					}
				}
			}
			if (edge.type == SurgicalLimbType.HIP && edge.attached) {
				// Measure unloading relative to rest so an odd leg count does not
				// command a permanent lean, and extra pairs do not amplify it.
				stanceSide += Math.signum(edge.pivot.x - midline) * (edge.stance - 1);
				hips++;
			}
		}
		stanceSide *= Math.min(1, host.walkAnimation.speed() * 10) / Math.max(1, hips * 0.5);
		walking = hips > 0 && host.usesProstheticStride();
		Vec3 com = vec(center.div(totalMass));
		supported = supportWeight > 0;
		if (supported) {
			supportError = com.subtract(supportCenter.scale(1 / supportWeight));
			var error = supportError.yRot(yaw);
			leanX = Math.clamp(error.x, -0.45, 0.45);
			leanZ = Math.clamp(error.z, -0.45, 0.45);
		} else leanX = leanZ = 0;
	}

	private void support(Vec3 point, double weight) {
		supportWeight += weight;
		supportCenter = supportCenter.add(point.scale(weight));
	}

	void apply(SableSkeleton skeleton, double dt) {
		var host = skeleton.host;
		var box = skeleton.bodies[0];
		var pose = box.getPose();
		var orientation = pose.orientation();
		var pipeline = skeleton.pipeline;
		pipeline.getLinearVelocity(box, motion);
		pipeline.getAngularVelocity(box, angular);
		// The first step may precede observation. Use only known body mass until the
		// attached links, measured ground contacts and combined COM are available.
		double mass = Math.max(skeleton.plan.bodies().getFirst().mass(), organicMass);
		double carried = Math.max(mass, totalMass);
		var gravity = DimensionPhysicsData.getGravity(host.level(), pose.position(), tmp);
		force.zero();
		torque.zero();
		boolean submerged = host.isInWaterOrBubble() || host.isInLava();
		boolean aquatic = swimming && submerged;
		boolean enabled = !host.isNoAi() || host.hasControllingPassenger();
		if (submerged) {
			// Buoyancy acts on organic volume. The machines retain their own lift and drag.
			double immersion = Math.clamp(host.getFluidTypeHeight(net.minecraft.world.level.material.Fluids.WATER.getFluidType())
				/ Math.max(0.1, host.getBbHeight()), 0.0, 1.0);
			if (host.isInLava()) immersion = 0.65;
			force.fma(-mass * immersion * (aquatic ? 1.08 : 0.78), gravity);
			force.fma(-mass * immersion * 2.2, motion);
		}
		if (enabled && (flying || aquatic)) {
			if (flying) force.fma(-mass, gravity);
			var thrust = new Vector3d(intent.x, intent.y, intent.z).mul(20).sub(motion).mul(mass * 5);
			clamp(thrust, mass * (flying ? 32 : 22));
			force.add(thrust);
		} else if (supported && enabled && !fallen && host.usesHopLocomotion()) {
			// A limbless organic core still has its native push-off. Fully mechanical
			// walkers get no horizontal drive here, even while the torso touches ground.
			force.add((intent.x * 20 - motion.x) * mass * 9, 0, (intent.z * 20 - motion.z) * mass * 9);
			clamp(force, 32 * mass);
		}
		if (enabled && (supported || flying || aquatic) && (!fallen || proneTicks >= 8)) {
			// Bias weight towards the planted side so a straight opposite leg can clear
			// the ground without displacing either joint pivot or shortening a bone.
			float yaw = host.yBodyRot * Mth.DEG_TO_RAD;
			var local = intent.yRot(yaw);
			boolean stepping = walking && supported && !flying && !submerged;
			// Following each corner of a rolling sole at full gain reverses the
			// weight transfer before the swing foot can clear the ground.
			double lean = stepping ? 0.10 : 0.38;
			double weightShift = Math.clamp(stanceSide, -1, 1) * (stepping ? 0.09 : 0.14);
			double forward = Math.clamp(local.z * (stepping ? 0.14 : 0.42), -0.16, 0.16);
			double side = lean * leanX - weightShift;
			if (stepping && footing > 0) {
				double lateral = (motion.x - platformX) * Mth.cos(yaw) + (motion.z - platformZ) * Mth.sin(yaw);
				// Correct sideways drift by banking, never by overwriting momentum.
				double straight = Math.abs(local.z) / Math.max(0.01, local.horizontalDistance());
				side += straight * Math.clamp(lateral * 0.055, -0.08, 0.08);
			}
			desired.rotationY(-yaw).rotateX(fallen ? 0 : forward - lean * leanZ).rotateZ(fallen ? 0 : side);
			if (!fallen) desired.mul(torso.x(), torso.y(), torso.z(), torso.w());
			// Quaternion error in world axes, using the short arc even when inverted.
			desired.mul(new Quaterniond(orientation).conjugate());
			double sin = torque.set(desired.x, desired.y, desired.z).length();
			if (sin > 1e-9)
				torque.mul(Math.copySign(2 * Math.atan2(sin, Math.abs(desired.w)) / sin, desired.w));
			var bounds = skeleton.plan.bodies().getFirst().bounds();
			double inertia = Math.max(0.065, box.getMass() * (bounds.getXsize() * bounds.getXsize()
				+ bounds.getYsize() * bounds.getYsize() + bounds.getZsize() * bounds.getZsize()) / 15);
			// Keep the discrete damping term stable at lower physics substep counts.
			double gain = Math.min(fallen ? 90 : 390, 0.25 / (dt * dt));
			torque.mul(inertia * gain).fma(-1.95 * Math.sqrt(gain) * inertia, angular);
			// A heavy or asymmetric structure can overpower muscle and topple the host.
			double limit = (fallen ? 18 : 26) * mass;
			if (stepping) {
				// On a steep lean, weight acting through the offset COM can exceed the
				// normal righting moment. Counter it only while there is external support.
				double upY = 1 - 2 * (orientation.x() * orientation.x() + orientation.z() * orientation.z());
				double recovery = Math.clamp((0.94 - upY) / 0.4, 0, 1);
				double restoring = recovery * Math.max(0, -gravity.y) * carried;
				torque.add(-supportError.z * restoring, 0, supportError.x * restoring);
				limit += Math.min(40 * mass, supportError.horizontalDistance() * restoring);
			}
			clamp(torque, limit * Math.min(1, 3 * mass / carried));
		}
		if (!force.isFinite() || !torque.isFinite()) return;
		orientation.transformInverse(force.mul(dt));
		orientation.transformInverse(torque.mul(dt));
		// setMotor alone doesn't wake a sleeping Rapier island. A fresh movement or
		// attack command must be able to start a stroke from complete rest.
		if (force.lengthSquared() + torque.lengthSquared() > 1e-10)
			pipeline.applyLinearAndAngularImpulse(box, force, torque, true);
		else if (intent.lengthSqr() > 1e-6 || host.getAttackActionTick() > 0)
			pipeline.wakeUp(box);
	}

	private static void clamp(Vector3d v, double max) {
		if (v.lengthSquared() > max * max) v.normalize(max);
	}
}
