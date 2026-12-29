package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.IdentityHashMap;
import java.util.Map;

import org.joml.Matrix4d;
import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Optional server-thread bridge. Only joints renewed by a living host participate in physics. */
final class SableProstheticPhysics {
	private static final Map<ServerLevel, Map<ServerSubLevel, Drive>> LEVELS = new IdentityHashMap<>();
	private static final double MAX_GAP = 16;
	static final double MAX_REACH = 8;

	private SableProstheticPhysics() {}

	static void register() {
		SableEventPlatform.INSTANCE.onPhysicsTick(SableProstheticPhysics::step);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::endTick);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::unload);
	}

	static void drive(ServerLevel level, SlimeBionicEntity host, ProstheticJointBlockEntity joint,
		Vec3 anchor, SurgicalCubeRotation rotation, double power) {
		if (!(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel body)
			|| body.isRemoved() || SubLevelCompat.getTrackingOrVehicleSubLevel(host) == body
			|| SubLevelCompat.toWorld(body, joint.localAnchor()).distanceToSqr(anchor) > MAX_GAP * MAX_GAP) {
			stop(level, joint);
			return;
		}
		var active = LEVELS.computeIfAbsent(level, ignored -> new IdentityHashMap<>());
		Drive drive = active.get(body);
		if (drive == null || drive.host != host || drive.joint != joint) {
			drive = new Drive(host, joint, body);
			active.put(body, drive);
		}
		drive.target(level.getGameTime(), anchor, rotation, power);
	}

	static void stop(ServerLevel level, ProstheticJointBlockEntity joint) {
		var active = LEVELS.get(level);
		if (active == null) return;
		Drive drive = active.get(SubLevelCompat.getContaining(level, joint.getBlockPos()));
		if (drive != null && drive.joint == joint) active.remove(drive.body);
	}

	// Also expire stale targets when the Sable physics pipeline is paused.
	private static void endTick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		var active = LEVELS.get(level);
		if (active == null) return;
		active.values().removeIf(drive -> !drive.valid(level));
		if (active.isEmpty()) LEVELS.remove(level);
	}

	private static void unload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level) LEVELS.remove(level);
	}

	private static void step(SubLevelPhysicsSystem system, double dt) {
		ServerLevel level = system.getLevel();
		var active = LEVELS.get(level);
		if (active == null || !(dt > 0 && dt <= 0.05)) return;
		for (Drive drive : active.values())
			if (drive.valid(level)) drive.apply(system, dt);
	}

	static double reach(ServerLevel level, ProstheticJointBlockEntity joint) {
		if (joint.isRemoved() || !(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel body)
			|| body.isRemoved()) return 0;
		// Plot bounds are inclusive; measure in plot axes so turning the arm never changes AI range.
		BoundingBox3ic bounds = body.getPlot().getBoundingBox();
		Vec3 a = joint.localAnchor();
		double x = Math.max(a.x - bounds.minX(), bounds.maxX() + 1.0 - a.x);
		double y = Math.max(a.y - bounds.minY(), bounds.maxY() + 1.0 - a.y);
		double z = Math.max(a.z - bounds.minZ(), bounds.maxZ() + 1.0 - a.z);
		return Math.min(MAX_REACH, Math.sqrt(x * x + y * y + z * z));
	}

	static boolean hits(ServerLevel level, ProstheticJointBlockEntity joint, AABB target) {
		var active = LEVELS.get(level);
		Drive drive = active == null ? null : active.get(SubLevelCompat.getContaining(level, joint.getBlockPos()));
		return drive != null && drive.joint == joint && drive.valid(level)
			&& drive.sweep.intersects(drive.body, drive.host.getAttackActionSequence(), target, drive.contact);
	}

	static void excludeOwnParts(ServerLevel level, SlimeBionicEntity host, ClipContext ray) {
		var active = LEVELS.get(level);
		if (active == null || !(ray instanceof ClipContextExtension extension)) return;
		var previous = extension.sable$getSubLevelIgnoring();
		extension.sable$setSubLevelIgnoring(body -> {
			Drive drive = active.get(body);
			return drive != null && drive.host == host && drive.valid(level)
				|| previous != null && previous.test(body);
		});
	}

	private static final class Drive {
		final SlimeBionicEntity host;
		final ProstheticJointBlockEntity joint;
		final ServerSubLevel body;
		final ProstheticSweep sweep = new ProstheticSweep();

		private final Vector3d previous = new Vector3d(), goal = new Vector3d(), goalVelocity = new Vector3d();
		private final Quaterniond previousRotation = new Quaterniond(), goalRotation = new Quaterniond();
		private final Vector3d goalSpin = new Vector3d(), contact = new Vector3d(), drag = new Vector3d();
		// Reused exclusively by this controller on the server physics thread.
		private final Vector3d linear = new Vector3d(), angular = new Vector3d(), lever = new Vector3d();
		private final Vector3d linearImpulse = new Vector3d(), angularImpulse = new Vector3d();
		private final Vector3d scratch = new Vector3d(), anchorVelocity = new Vector3d();
		private final Quaterniond q = new Quaterniond();
		private final Matrix4d mountTransform = new Matrix4d();
		private final BoundingBox3d mountBounds = new BoundingBox3d();
		private long updated = Long.MIN_VALUE;
		private double power, size;

		Drive(SlimeBionicEntity host, ProstheticJointBlockEntity joint, ServerSubLevel body) {
			this.host = host;
			this.joint = joint;
			this.body = body;
		}

		boolean valid(ServerLevel level) {
			return !joint.isRemoved() && !body.isRemoved() && host.isAddedToLevel() && host.isAlive() && host.level() == level
				&& host.getUUID().equals(joint.hostId())
				&& joint.getLevel() == level && level.getGameTime() - updated <= 1;
		}

		void target(long now, Vec3 anchor, SurgicalCubeRotation rotation, double power) {
			boolean continuous = updated == now - 1;
			if (continuous && !host.isBlockAttached() && !host.isPassenger() && drag.lengthSquared() > 1e-10) {
				limit(drag, 0.035);
				Vec3 velocity = host.getDeltaMovement();
				if (velocity.x * drag.x + velocity.z * drag.z < 0.2 * drag.length())
					host.push(drag.x, 0, drag.z);
			}
			drag.zero();
			previous.set(goal);
			previousRotation.set(goalRotation);
			goal.set(anchor.x, anchor.y, anchor.z);
			goalRotation.set(rotation.x(), rotation.y(), rotation.z(), rotation.w());
			Vec3 local = joint.localAnchor();
			contact.set(local.x, local.y, local.z);
			clearMount(anchor);
			if (!continuous) {
				previous.set(goal);
				previousRotation.set(goalRotation);
			}
			limit(goal.sub(previous, goalVelocity).mul(20), 20);
			// World-space spin of the prescribed end frame over this game tick.
			goalRotation.mul(previousRotation.conjugate(q), q);
			limit(rotationVector(q, goalSpin).mul(20), 14);
			this.power = power;
			var assembly = host.getAssembly();
			size = assembly == null ? 1 : Math.clamp(assembly.equivalentSlimeSize(), 0.5, 4.0);
			updated = now;
		}

		// Minecraft uses a square, yaw-independent core even for a narrow torso. If a rotated
		// connector would be driven into that core, slide the target out along the mounting
		// radius. Leave at most half a block of extra travel, never teleport the structure.
		private void clearMount(Vec3 anchor) {
			AABB core = host.getBoundingBox();
			if (core.distanceToSqr(anchor) > 1.5) return;
			var pos = joint.getBlockPos();
			mountTransform.translation(goal).rotate(goalRotation)
				.translate(pos.getX() - contact.x, pos.getY() - contact.y, pos.getZ() - contact.z);
			var shape = joint.getBlockState().getCollisionShape(body.getLevel(), pos);
			if (shape.isEmpty()) return;
			AABB mount = mountBounds.set(shape.bounds()).transform(mountTransform).toMojang();
			core = core.inflate(1.0 / 32);
			if (!core.intersects(mount)) return;
			Vec3 outward = mount.getCenter().subtract(core.getCenter()).normalize();
			double x = exit(outward.x, core.minX - mount.maxX, core.maxX - mount.minX);
			double y = exit(outward.y, core.minY - mount.maxY, core.maxY - mount.minY);
			double z = exit(outward.z, core.minZ - mount.maxZ, core.maxZ - mount.minZ);
			goal.fma(Math.min(0.5, Math.min(x, Math.min(y, z))), scratch.set(outward.x, outward.y, outward.z));
		}

		private static double exit(double direction, double lower, double upper) {
			return direction == 0 ? Double.POSITIVE_INFINITY : (direction < 0 ? lower : upper) / direction;
		}

		void apply(SubLevelPhysicsSystem system, double dt) {
			Pose3dc pose = body.logicalPose();
			if (host.getAttackActionTick() > 0)
				sweep.record(system.getLevel().getGameTime(), host.getAttackActionSequence(), pose);
			if (power == 0) return;
			MassData mass = body.getMassTracker();
			if (mass == null || mass.isInvalid() || mass.getCenterOfMass() == null
				|| !Double.isFinite(mass.getMass())) return;
			RigidBodyHandle handle = system.getPhysicsHandle(body);
			if (handle == null || !handle.isValid()) return;

			double alpha = Math.clamp(system.getPartialPhysicsTick(), 0.0, 1.0);
			Quaterniondc frame = pose.orientation();
			pose.transformPosition(contact, lever);
			previous.lerp(goal, alpha, linearImpulse).sub(lever);
			double gapSquared = linearImpulse.lengthSquared();
			if (gapSquared > MAX_GAP * MAX_GAP) return;
			lever.sub(pose.position());
			handle.getLinearVelocity(linear);
			handle.getAngularVelocity(angular).cross(lever, anchorVelocity).add(linear);
			frame.transformInverse(angular);
			double response = Math.sqrt(power);

			// Solve orientation first in plot coordinates. Scale the whole impulse
			// when torque-limited to preserve the direction even for asymmetric inertia tensors.
			previousRotation.slerp(goalRotation, alpha, q);
			frame.difference(q, q);
			rotationVector(q, angularImpulse);
			nextVelocity(angularImpulse, angular, frame.transformInverse(goalSpin, scratch), 29 * response, dt);
			limit(angularImpulse, 14);
			limit(angularImpulse.sub(angular), 170 * power * dt);
			mass.getInertiaTensor().transform(angularImpulse, scratch);
			double scale = limit(scratch, 1550 * power * size * dt);
			angular.fma(scale, angularImpulse);
			angularImpulse.set(scratch);

			// A change of angular velocity moves the connector even if the COM is at rest.
			// Subtract that motion before solving for the linear impulse at the COM.
			nextVelocity(linearImpulse, anchorVelocity, goalVelocity, 40 * response, dt);
			frame.transform(angular);
			angular.cross(lever, scratch);
			linearImpulse.sub(scratch).fma(-0.5 * dt, angular.cross(scratch));
			// Approach a distant socket at walking-machine speeds, avoiding a full-power
			// launch toward the creature on the first tick after unpacking.
			limit(linearImpulse, gapSquared > 4 ? 8 : 24);
			linearImpulse.sub(linear).fma(-dt, DimensionPhysicsData.getGravity(system.getLevel(), pose.position(), scratch));
			limit(linearImpulse, 250 * power * dt);
			linearImpulse.mul(mass.getMass());
			limit(linearImpulse, 1400 * power * size * dt);
			if (!linearImpulse.isFinite() || !angularImpulse.isFinite()) return;

			// Return a small horizontal reaction only after the joint has actually stretched.
			// Gravity compensation never changes the creature's vertical velocity.
			if (gapSquared > 1) {
				drag.fma(-1.0 / (20 * 36 * size), linearImpulse);
				drag.y = 0;
			}
			frame.transformInverse(linearImpulse);
			handle.applyLinearAndAngularImpulse(linearImpulse, angularImpulse);
		}

		/** End-of-step velocity for an implicit critically damped spring. Error is measured
		 * from the current position to the interpolated goal at the end of this substep. */
		private static void nextVelocity(Vector3d error, Vector3d velocity, Vector3d desired, double frequency, double dt) {
			double f = frequency * dt;
			error.mul(frequency * f).add(velocity).fma(2 * f, desired).div((1 + f) * (1 + f));
		}

		private static Vector3d rotationVector(Quaterniond rotation, Vector3d result) {
			result.set(rotation.x, rotation.y, rotation.z);
			double length = result.length();
			if (length < 1e-9) return result.zero();
			return result.mul(Math.copySign(2 * Math.atan2(length, Math.abs(rotation.w)) / length, rotation.w));
		}

		private static double limit(Vector3d vector, double maximum) {
			if (vector.lengthSquared() <= maximum * maximum) return 1;
			double scale = maximum / vector.length();
			vector.mul(scale);
			return scale;
		}
	}
}
