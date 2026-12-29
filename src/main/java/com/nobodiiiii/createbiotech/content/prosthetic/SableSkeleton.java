package com.nobodiiiii.createbiotech.content.prosthetic;

import static com.nobodiiiii.createbiotech.content.prosthetic.SkeletonJoint.*;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Link;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPose.Bone;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.BionicRiding;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.constraint.FreeConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.PhysicsConstraintHandle;
import dev.ryanhcode.sable.api.physics.object.box.BoxPhysicsObject;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A connected tree of real dynamic bodies. The game tick supplies intent, never a world-space joint target. */
final class SableSkeleton {
	final SlimeBionicEntity host;
	final SkeletonPlan plan;
	final Map<Link, ServerSubLevel> machines;
	final PhysicsPipeline pipeline;
	final BoxPhysicsObject[] bodies;
	final SkeletonJoint[] organic;
	final List<SkeletonJoint> edges = new ArrayList<>();
	final SkeletonBalance balance = new SkeletonBalance();
	private final SubLevelPhysicsSystem system;
	private final Map<ProstheticJointBlockEntity, SkeletonJoint> endpoints = new IdentityHashMap<>();
	private final Map<ServerSubLevel, SkeletonJoint> plots = new IdentityHashMap<>();
	private final List<PhysicsConstraintHandle> exclusions = new ArrayList<>();
	private final int boneCount;
	private int frame;
	private long renewed;
	private boolean closed, mountsChanged = true, invalid;
	private Vec3 lastFeet, lastVelocity;
	private SkeletonPose solved;

	SableSkeleton(SubLevelPhysicsSystem system, SlimeBionicEntity host, SkeletonPlan plan, Map<Link, ServerSubLevel> machines) {
		this.host = host;
		this.system = system;
		this.plan = plan;
		this.machines = machines;
		this.pipeline = system.getPipeline();
		bodies = new BoxPhysicsObject[plan.bodies().size()];
		organic = new SkeletonJoint[bodies.length];
		lastFeet = host.position();
		lastVelocity = host.getDeltaMovement();
		int last = -1;
		for (var body : plan.bodies()) last = Math.max(last, body.limbIndex());
		for (var socket : plan.sockets()) last = Math.max(last, socket.limbIndex());
		boneCount = last + 2;
	}

	static boolean usable(ServerSubLevel plot) {
		if (plot.isRemoved() || plot.getRuntimeId() == PhysicsPipelineBody.NULL_RUNTIME_ID) return false;
		var mass = plot.getMassTracker();
		return mass != null && !mass.isInvalid() && mass.getCenterOfMass() != null
			&& mass.getMass() > 0 && Double.isFinite(mass.getMass());
	}

	boolean create() {
		var heading = SurgicalCubeRotation.around(Direction.UP, -host.yBodyRot);
		var velocity = vector(lastVelocity).mul(20);
		if (!velocity.isFinite() || velocity.lengthSquared() > 10000) velocity.zero();
		for (var part : plan.bodies()) {
			var bounds = part.bounds();
			var pose = new Pose3d();
			pose.position().set(vector(lastFeet.add(heading.rotate(bounds.getCenter()))));
			pose.orientation().set(quaternion(heading));
			// Small collision skin keeps coincident seams out of the contact margin.
			var extents = new Vector3d(bounds.getXsize(), bounds.getYsize(), bounds.getZsize()).mul(0.5)
				.sub(0.008, 0.008, 0.008);
			var box = new BoxPhysicsObject(pose, extents, part.mass());
			if (!system.getTicketManager().wouldBeLoaded(system.getLevel(), box)) return false;
			system.addObject(box);
			bodies[part.id()] = box;
			if (!box.isActive() || box.getRuntimeId() == PhysicsPipelineBody.NULL_RUNTIME_ID) return false;
			pipeline.addLinearAndAngularVelocity(box, velocity, new Vector3d());
			if (part.parent() < 0) continue;
			var joint = new SkeletonJoint(pipeline, bodies[part.parent()], plan.bodies().get(part.parent()), box, part, null);
			organic[part.id()] = joint;
			edges.add(joint);
			// Allow overlapping rest shapes (e.g. folded wings) without suppressing
			// contacts against other creatures or the environment.
			for (int i = 0; i < part.id(); i++)
				if (i != part.parent() && plan.bodies().get(i).bounds().intersects(bounds))
					exclude(bodies[i], box, Vec3.ZERO);
		}
		for (var socket : plan.sockets()) {
			Link link = machines.keySet().stream().filter(l -> l.socket() == socket).findFirst().orElse(null);
			if (link == null) continue;
			var plot = machines.get(link);
			var joint = new SkeletonJoint(pipeline, bodies[socket.parent()], plan.bodies().get(socket.parent()),
				plot, null, link);
			edges.add(joint);
			endpoints.put(link.joint(), joint);
			plots.put(plot, joint);
			// Ignore this machine against all tissue belonging to this host, including
			// a sibling limb crossed by the swing. Outside bodies still exchange momentum.
			for (int i = 0; i < bodies.length; i++)
				if (i != socket.parent()) exclude(bodies[i], plot, link.joint().localAnchor());
		}
		renewed = system.getLevel().getGameTime();
		return !endpoints.isEmpty() && endpoints.size() == machines.size();
	}

	private void exclude(PhysicsPipelineBody a, PhysicsPipelineBody b, Vec3 point) {
		var handle = pipeline.addConstraint(a, b, new FreeConstraintConfiguration(new Vector3d(), vector(point), new Quaterniond()));
		if (handle == null) throw new IllegalStateException("Physics engine rejected collision exclusion");
		exclusions.add(handle);
		handle.setContactsEnabled(false);
	}

	boolean matches(SkeletonPlan next, List<Link> links) {
		if (plan != next || machines.size() != links.size() || !valid()) return false;
		for (Link link : links) {
			var plot = machines.get(link);
			if (plot == null || SubLevelCompat.getContaining(host.level(), link.joint().getBlockPos()) != plot) return false;
		}
		return true;
	}

	boolean valid() {
		if (closed || invalid || !host.isAddedToLevel() || !host.isAlive() || host.isPassenger() || host.isBlockAttached()
			|| host.level() != system.getLevel() || host.level().getGameTime() - renewed > 1
			|| host.position().distanceToSqr(lastFeet) > 0.01) return false;
		for (var body : bodies) if (!body.isActive()) return false;
		for (var entry : machines.entrySet()) {
			var joint = entry.getKey().joint();
			if (joint.isRemoved() || !usable(entry.getValue()) || !host.getUUID().equals(joint.hostId())
				|| !entry.getKey().socket().donor().equals(joint.bindingId())) return false;
		}
		return true;
	}

	void command(SurgicalCubeRotation torso, List<SkeletonPlan.Motor> motors, List<SkeletonPlan.Target> targets) {
		if (system.getPaused()) return;
		balance.torso = torso;
		var local = balance.intent.yRot(host.yBodyRot * net.minecraft.util.Mth.DEG_TO_RAD);
		// The phase clock already runs backwards for reverse input. Only turn the
		// swing plane for lateral steering, preserving the direction of a backstep.
		double turn = Math.atan2(local.z < 0 ? -local.x : local.x, Math.abs(local.z));
		var steering = Math.abs(local.x) > 1e-4 && host.hasControllingPassenger()
			? SurgicalCubeRotation.around(Direction.UP, Math.toDegrees(turn)) : SurgicalCubeRotation.IDENTITY;
		for (var motor : motors) {
			var edge = organic[motor.body()];
			edge.target = steer(edge, motor.rotation(), steering);
			edge.stance = motor.stance();
		}
		for (var target : targets) {
			var edge = endpoints.get(target.link().joint());
			if (edge == null) continue;
			edge.target = target.output().mode() == JointProgram.Mode.POSE && target.output().blend() > 0
				? steer(edge, target.rotation(), steering) : target.rotation();
			edge.output = target.output();
			edge.weldRequested = !target.link().socket().articulated() && target.power() > 0
				&& target.link().joint().program().commands().isEmpty();
			edge.stance = target.stance();
		}
	}

	private static SurgicalCubeRotation steer(SkeletonJoint edge, SurgicalCubeRotation target, SurgicalCubeRotation steering) {
		if (steering.isIdentity() || edge.type != SurgicalLimbType.HIP)
			return target;
		return BionicRiding.inverse(steering).then(target).then(steering);
	}

	void move(Vec3 intent, boolean flying, boolean swimming) {
		balance.intent = intent;
		balance.flying = flying;
		balance.swimming = swimming;
	}

	void before(double dt) {
		if (system.getPartialPhysicsTick() <= dt * 20 + 1e-7) {
			frame++;
			// External Minecraft effects (piston pushes, knockback, jumps) modify the
			// last reported velocity. Import only the delta, once, as physical momentum.
			var extra = vector(host.getDeltaMovement().subtract(lastVelocity)).mul(20);
			if (extra.isFinite() && extra.lengthSquared() > 1e-5) {
				if (extra.lengthSquared() > 625) extra.normalize(25);
				extra.mul(plan.bodies().getFirst().mass());
				bodies[0].getPose().orientation().transformInverse(extra);
				pipeline.applyLinearAndAngularImpulse(bodies[0], extra, new Vector3d(), true);
			}
			lastVelocity = host.getDeltaMovement();
		}
		for (var joint : edges) {
			if (!joint.handle.isValid()) { invalid = true; return; }
			if (joint.link != null && joint.attached && host.getAttackActionTick() > 0)
				joint.sweep.record(host.level().getGameTime(), host.getAttackActionSequence(), joint.pose());
			mountsChanged |= joint.drive(dt);
		}
		balance.apply(this, dt);
	}

	void after(double dt) {
		boolean end = system.getPartialPhysicsTick() >= 1 - 1e-7;
		for (var box : bodies) {
			box.updatePose();
			if (!box.getPose().position().isFinite() || !box.getPose().orientation().isFinite()) {
				invalid = true;
				return;
			}
		}
		for (var joint : edges) {
			if (!joint.handle.isValid()) { invalid = true; return; }
			joint.measure(dt);
		}
		if (!end) return;
		Bone[] bones = new Bone[boneCount];
		for (var part : plan.bodies()) {
			var pose = bodies[part.id()].getPose();
			var rotation = rotation(pose);
			var translation = vec(new Vector3d(pose.position())).subtract(rotation.rotate(part.bounds().getCenter()));
			bones[part.limbIndex() + 1] = new Bone(rotation, translation);
		}
		for (var socket : plan.sockets()) {
			if (!socket.articulated()) continue;
			var parent = plan.bodies().get(socket.parent());
			bones[socket.limbIndex() + 1] = bones[parent.limbIndex() + 1];
		}
		for (var joint : endpoints.values())
			if (joint.attached && joint.link.socket().articulated())
				bones[joint.link.socket().limbIndex() + 1] = joint.machineBone();
		solved = new SkeletonPose(Arrays.asList(bones));
		solved.publish(host);
	}

	void contact(ServerSubLevel plot, ServerSubLevel other, double[] records, int index, double magnitude) {
		var joint = plots.get(plot);
		if (joint != null && !plot.isRemoved()) joint.contact(other, records, index, magnitude, frame);
	}

	void follow() {
		renewed = host.level().getGameTime();
		if (mountsChanged) {
			Map<UUID, ProstheticMounts.Mount> mounts = new HashMap<>();
			machines.forEach((link, plot) -> {
				var s = link.socket();
				mounts.put(plot.getUniqueId(), new ProstheticMounts.Mount(s.source(), s.donor(),
					link.joint().localAnchor(), s.contact().subtract(s.center()), endpoints.get(link.joint()).attached));
			});
			host.setProstheticSpaces(mounts);
			mountsChanged = false;
		}
		if (solved == null || system.getPaused()) return;
		for (var joint : endpoints.values()) joint.expireContacts(frame);
		balance.observe(this, solved);
		lastFeet = solved.root().translation();
		lastVelocity = vec(pipeline.getLinearVelocity(bodies[0], new Vector3d())).scale(0.05);
		host.acceptPhysicalMotion(lastFeet, lastVelocity, balance.supported, balance.fallen);
	}

	JointTelemetry telemetry(ProstheticJointBlockEntity joint) {
		var edge = endpoints.get(joint);
		return edge == null ? JointTelemetry.EMPTY : edge.read(balance);
	}

	boolean hits(ProstheticJointBlockEntity joint, AABB target) {
		var edge = endpoints.get(joint);
		return edge != null && edge.attached && edge.sweep.intersects((ServerSubLevel) edge.child,
			host.getAttackActionSequence(), target, edge.pad);
	}

	void close() {
		if (closed) return;
		closed = true;
		// Native joints must disappear before the bodies. A chunk ticket can already
		// have removed a box; its handle must never be passed to native code again.
		for (var handle : exclusions) handle.remove();
		for (var edge : edges) edge.handle.remove();
		for (var box : bodies) if (box != null && box.isActive()) system.removeObject(box);
		SkeletonPose.clear(host);
		host.setProstheticSpaces(Map.of());
	}
}
