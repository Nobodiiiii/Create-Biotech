package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.IdentityHashMap;
import java.util.Map;

import org.joml.Quaterniond;
import org.joml.Quaterniondc;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.api.physics.handle.RigidBodyHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
import dev.ryanhcode.sable.physics.config.dimension_physics.DimensionPhysicsData;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Optional server-thread bridge. Only joints renewed by a living host participate in physics. */
public final class SableProstheticPhysics {
	private static final Map<ServerLevel, Map<ServerSubLevel, Drive>> LEVELS = new IdentityHashMap<>();
	private static final double MAX_GAP = 16;
	static final double MAX_REACH = 8;

	private SableProstheticPhysics() {}

	static void register() {
		SableEventPlatform.INSTANCE.onPhysicsTick(SableProstheticPhysics::step);
		SableEventPlatform.INSTANCE.onPostPhysicsTick(SableProstheticPhysics::afterSolve);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::endTick);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::unload);
	}

	static boolean drive(ServerLevel level, SlimeBionicEntity host, ProstheticJointBlockEntity joint,
		Vec3 anchor, SurgicalCubeRotation rotation, double power) {
		// Only an actual seat on this body can create a carrier/drive loop. A stale
		// contact from standing on the machine before attachment must not block startup.
		if (!(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel body)
			|| body.isRemoved() || (host.isPassenger() && SableCompanion.INSTANCE.getVehicleSubLevel(host) == body)) {
			stop(level, joint);
			return false;
		}
		Vec3 gap = SubLevelCompat.toWorld(body, joint.localAnchor()).subtract(anchor);
		double distanceSquared = gap.lengthSqr();
		if (!(distanceSquared <= MAX_GAP * MAX_GAP)) {
			stop(level, joint);
			return false;
		}
		var active = LEVELS.computeIfAbsent(level, ignored -> new IdentityHashMap<>());
		Drive drive = active.get(body);
		if (drive == null || drive.host != host || drive.joint != joint) {
			drive = new Drive(host, joint, body);
			active.put(body, drive);
		}
		drive.target(level.getGameTime(), anchor, rotation, power);
		// During pickup, a machine scraping the ground metres away cannot drag the host.
		// Tolerate longer excursions once seated so a collision can actually displace it.
		// A tall planted leg must also be able to raise a newly unboxed torso up to
		// its pad. Requiring a small vertical gap first would deadlock that pickup.
		double radius = drive.seated ? 2 : 0.75;
		drive.seated = power > 0 && (distanceSquared <= radius * radius
			|| gap.y > 0 && gap.y <= MAX_REACH && gap.horizontalDistanceSqr() <= radius * radius);
		return drive.seated;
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
		for (Drive drive : active.values()) {
			drive.sampling = null;
			if (system.getPartialPhysicsTick() <= dt * 20 + 1e-7) drive.startStep();
			if (drive.valid(level)) drive.apply(system, dt);
		}
	}

	/** Rapier entry, after all queued motors, propellers and lift forces have been applied. */
	public static void beforeSolve(ServerLevel level, double dt) {
		var active = LEVELS.get(level);
		if (active == null) return;
		for (Drive drive : active.values()) {
			if (drive.sampling == null || !drive.sampling.isValid()) continue;
			drive.sampling.getLinearVelocity(drive.freeVelocity);
			drive.freeVelocity.fma(dt, DimensionPhysicsData.getGravity(level, drive.body.logicalPose().position(), drive.scratch));
			drive.sampled = true;
		}
	}

	private static void afterSolve(SubLevelPhysicsSystem system, double dt) {
		ServerLevel level = system.getLevel();
		var active = LEVELS.get(level);
		if (active == null) return;
		double damping = 1 + dt * DimensionPhysicsData.getUniversalDrag(level);
		for (Drive drive : active.values()) {
			if (!drive.sampled) continue;
			drive.sampled = false;
			if (drive.sampling == null || !drive.sampling.isValid() || !drive.valid(level)) continue;
			drive.sampling.getLinearVelocity(drive.scratch).mul(damping).sub(drive.freeVelocity);
			if (drive.scratch.isFinite()) drive.collisionVelocity.add(drive.scratch);
		}
	}

	/** The native report repeats the pair force at every manifold point. Use it only to
	 * identify external contacts and their normals, never as a list of additive forces. */
	public static void contacts(ServerLevel level, Int2ObjectMap<ServerSubLevel> bodies, double[] collisions) {
		var active = LEVELS.get(level);
		if (active == null) return;
		for (int i = 0; i + 14 < collisions.length; i += 15) {
			if (!(collisions[i + 2] > 0)) continue;
			Drive a = active.get(bodies.get((int) collisions[i]));
			Drive b = active.get(bodies.get((int) collisions[i + 1]));
			if (a != null && b != null && a.host == b.host) continue;
			if (a != null) a.contactNormal(collisions, i + 3);
			if (b != null) b.contactNormal(collisions, i + 6);
		}
	}

	static void collectReaction(ServerLevel level, SlimeBionicEntity host, ProstheticJointBlockEntity joint,
		ProstheticReaction result) {
		var active = LEVELS.get(level);
		Drive drive = active == null ? null : active.get(SubLevelCompat.getContaining(level, joint.getBlockPos()));
		if (drive == null || drive.host != host || drive.joint != joint || !drive.external || !drive.valid(level)) return;
		drive.external = false;
		if (!drive.seated || !drive.collisionVelocity.isFinite() || drive.collisionVelocity.lengthSquared() < 1e-6) return;
		double rise = drive.body.logicalPose().transformPosition(drive.contact, drive.scratch).y - drive.goal.y;
		result.add(drive.collisionVelocity, drive.mass, drive.size, drive.ground, rise);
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

		private static final double MAX_LINEAR_SPEED = 42; // blocks/s at the centre of mass
		private static final double MAX_ANGULAR_SPEED = 17; // radians/s
		private static final double APPROACH_SPEED = 10;
		private final Vector3d goal = new Vector3d(), goalVelocity = new Vector3d(), goalSpin = new Vector3d();
		private final Vector3d lastVelocity = new Vector3d(), lastSpin = new Vector3d(), contact = new Vector3d();
		private final Quaterniond goalRotation = new Quaterniond();
		// Reused exclusively by this controller on the server physics thread.
		private final Vector3d linear = new Vector3d(), angular = new Vector3d(), lever = new Vector3d();
		private final Vector3d linearImpulse = new Vector3d(), angularImpulse = new Vector3d();
		private final Vector3d scratch = new Vector3d(), lastHostPosition = new Vector3d();
		private final Quaterniond q = new Quaterniond();
		private long updated = Long.MIN_VALUE;
		private double power, size, response, mass;
		private final Vector3d freeVelocity = new Vector3d(), collisionVelocity = new Vector3d();
		private RigidBodyHandle sampling;
		private boolean sampled, external, ground, seated;

		void startStep() {
			collisionVelocity.zero();
			external = ground = sampled = false;
		}

		void contactNormal(double[] records, int start) {
			if (body.isRemoved()) return;
			external = true;
			// Outward in body-local coordinates. A plantar surface points down.
			scratch.set(records[start], records[start + 1], records[start + 2]);
			ground |= body.logicalPose().orientation().transform(scratch).y < -0.5;
		}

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
			// Sable steps at the head of ServerLevel.tick. The host has already completed
			// its last move, so start at that solved pose instead of replaying the last tick.
			q.set(rotation.x(), rotation.y(), rotation.z(), rotation.w());
			if (updated == now - 1 && this.power > 0 && power > 0) {
				// Translation is measured, not an animation to be smoothed. Predict only the
				// socket's motion relative to the torso. A start or stop therefore takes effect
				// on the next physical substep, even when a joint is simultaneously swinging.
				linear.set(host.getX(), host.getY(), host.getZ()).sub(lastHostPosition);
				scratch.set(anchor.x, anchor.y, anchor.z).sub(goal).sub(linear).mul(20);
				predict(scratch, lastVelocity, goalVelocity, 18);
				if (linear.lengthSquared() <= 1.5 * 1.5) {
					if (host.onGround() || host.hasProstheticSupport()) linear.y = 0;
					goalVelocity.fma(20, linear);
					limit(goalVelocity, MAX_LINEAR_SPEED);
				}
				goalRotation.difference(q, q);
				goalRotation.transform(rotationVector(q, scratch)).mul(20);
				predict(scratch, lastSpin, goalSpin, 14);
			} else {
				lastVelocity.zero();
				lastSpin.zero();
				goalVelocity.zero();
				goalSpin.zero();
			}
			lastHostPosition.set(host.getX(), host.getY(), host.getZ());
			goal.set(anchor.x, anchor.y, anchor.z);
			goalRotation.set(rotation.x(), rotation.y(), rotation.z(), rotation.w());
			Vec3 local = joint.localAnchor();
			contact.set(local.x, local.y, local.z);
			this.power = power;
			response = Math.sqrt(power);
			var assembly = host.getAssembly();
			size = assembly == null ? 1 : Math.clamp(assembly.equivalentSlimeSize(), 0.5, 4.0);
			updated = now;
		}

		/** Lead a smooth gait or swing by at most one tick. On an abrupt command change
		 * keep only motion supported by both samples, never extrapolate a single jump. */
		private static void predict(Vector3d measured, Vector3d previous, Vector3d result, double cap) {
			double speedSquared = measured.lengthSquared();
			if (previous.lengthSquared() > 1e-6 && speedSquared <= cap * cap
				&& measured.distanceSquared(previous) <= 0.16 * cap * cap) {
				result.set(measured).sub(previous);
				limit(result, 2 * Math.sqrt(Math.min(speedSquared, previous.lengthSquared())));
				result.mul(0.85).add(measured);
			} else {
				result.set(measured).mul(Math.clamp(measured.dot(previous) / Math.max(speedSquared, 1e-9), 0.0, 1.0));
			}
			limit(result, cap);
			previous.set(measured);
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

			double ahead = Math.clamp(system.getPartialPhysicsTick(), 0.0, 1.0) / 20;
			Quaterniondc frame = pose.orientation();
			pose.transformPosition(contact, lever);
			linearImpulse.set(goal).fma(ahead, goalVelocity).sub(lever);
			double gapSquared = linearImpulse.lengthSquared();
			if (gapSquared > MAX_GAP * MAX_GAP) return;
			lever.sub(pose.position());
			handle.getLinearVelocity(linear);
			handle.getAngularVelocity(angular);
			frame.transformInverse(angular);

			// Budget for both tangential and centripetal acceleration. A long heavy arm
			// should turn more slowly rather than spin its connector away from the socket.
			double acceleration = power * Math.min(900, 12800 * size / mass.getMass());
			double torque = 10240 * power * size;
			double radius = Math.max(0.125, lever.length());
			double speed = gapSquared > 1.2 * 1.2 ? APPROACH_SPEED + goalVelocity.length() : MAX_LINEAR_SPEED;
			double spin = Math.min(MAX_ANGULAR_SPEED, Math.min(0.85 * speed / radius, Math.sqrt(0.64 * acceleration / radius)));
			double angularAcceleration = Math.min(500 * power, 0.72 * acceleration / radius);

			goalRotation.integrate(ahead, goalSpin.x, goalSpin.y, goalSpin.z, q);
			frame.difference(q, q);
			rotationVector(q, angularImpulse);
			double inertia = mass.getInertiaTensor().transform(angularImpulse, scratch).length();
			if (inertia > 1e-9)
				angularAcceleration = Math.min(angularAcceleration, torque * angularImpulse.length() / inertia);
			nextVelocity(angularImpulse, angular, frame.transformInverse(goalSpin, scratch), 90 * response,
				angularAcceleration, spin, dt);
			limit(angularImpulse.sub(angular), angularAcceleration * dt);
			mass.getInertiaTensor().transform(angularImpulse, scratch);
			double scale = limit(scratch, torque * dt);
			angular.fma(scale, angularImpulse);
			angularImpulse.set(scratch);

			// Close the translational constraint at this substep's endpoint. Subtract
			// the chord swept by the actual angular command before limiting COM impulse.
			// A free joint within budget lands on the pad without a second spring delay.
			padVelocity(linearImpulse, goalVelocity, acceleration, speed, dt);
			frame.transform(angular);
			q.identity().integrate(dt, angular.x, angular.y, angular.z).transform(lever, scratch);
			linearImpulse.fma(-1 / dt, scratch.sub(lever));
			limit(linearImpulse, speed);
			linearImpulse.sub(linear).fma(-dt, DimensionPhysicsData.getGravity(system.getLevel(), pose.position(), scratch));
			limit(linearImpulse, acceleration * dt);
			linearImpulse.mul(mass.getMass());
			if (!linearImpulse.isFinite() || !angularImpulse.isFinite()) return;

			// Never mirror the actuator itself. Only the solver's subsequent change in
			// momentum can reach the host, and only with a confirmed external contact.
			if (seated) sampling = handle;
			this.mass = mass.getMass();
			frame.transformInverse(linearImpulse);
			handle.applyLinearAndAngularImpulse(linearImpulse, angularImpulse);
		}

		private static void padVelocity(Vector3d error, Vector3d desired, double acceleration, double speed, double dt) {
			// Allow the feed-forward displacement unconditionally. Limit catch-up by
			// braking distance, so a newly mounted distant machine approaches safely.
			error.fma(-dt, desired);
			double halfStep = 0.5 * acceleration * dt;
			double braking = Math.sqrt(2 * acceleration * error.length() + halfStep * halfStep) - halfStep;
			limit(error.mul(1 / dt), braking);
			limit(error.add(desired), speed);
		}

		/** Implicit critically damped spring, additionally limited by the speed we can
		 * brake over the remaining distance when the actuator saturates. */
		private static void nextVelocity(Vector3d error, Vector3d velocity, Vector3d desired, double frequency,
			double acceleration, double speed, double dt) {
			double halfStep = 0.5 * acceleration * dt;
			double braking = Math.sqrt(2 * acceleration * error.length() + halfStep * halfStep) - halfStep;
			double f = frequency * dt;
			error.mul(frequency * f).add(velocity).fma(2 * f, desired).div((1 + f) * (1 + f));
			limit(error, Math.min(speed, desired.length() + braking));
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
