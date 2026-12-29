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
	final Map<Link, ServerSubLevel> machines = new IdentityHashMap<>();
	List<Link> requested = List.of();
	final PhysicsPipeline pipeline;
	final BoxPhysicsObject[] bodies;
	final SkeletonJoint[] organic;
	final List<SkeletonJoint> edges = new ArrayList<>();
	final SkeletonBalance balance = new SkeletonBalance();
	private final SubLevelPhysicsSystem system;
	private final Map<ProstheticJointBlockEntity, SkeletonJoint> endpoints = new IdentityHashMap<>();
	private final Map<ServerSubLevel, SkeletonJoint> plots = new IdentityHashMap<>();
	private final Map<Integer, SkeletonJoint> bySource = new HashMap<>();
	private final List<PhysicsConstraintHandle> exclusions = new ArrayList<>();
	private final Map<Link, List<PhysicsConstraintHandle>> machineExclusions = new IdentityHashMap<>();
	private final int boneCount;
	private int frame;
	private long renewed;
	private boolean closed, mountsChanged = true, invalid;
	private Vec3 lastFeet, lastVelocity;
	private SkeletonPose solved;

	SableSkeleton(SubLevelPhysicsSystem system, SlimeBionicEntity host, SkeletonPlan plan) {
		this.host = host;
		this.system = system;
		this.plan = plan;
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
					exclusions.add(exclude(bodies[i], box, Vec3.ZERO));
		}
		renewed = system.getLevel().getGameTime();
		return true;
	}

	/** A split replaces a single machine. Keep the torso, every organic body and all
	 * unaffected motors alive with their current velocities and constraint handles. */
	void attach(Link link, ServerSubLevel plot) {
		var socket = link.socket();
		PhysicsPipelineBody parent = link.parent() == null ? bodies[socket.parent()] : machines.get(link.parent());
		if (parent == null || parent == plot) throw new IllegalStateException("Missing physical parent");
		var edge = new SkeletonJoint(pipeline, parent, plan.bodies().get(socket.parent()), plot, null, link);
		var filters = new ArrayList<PhysicsConstraintHandle>();
		try {
			for (int i = 0; i < bodies.length; i++)
				if (bodies[i] != parent) filters.add(exclude(bodies[i], plot, link.joint().localAnchor()));
		} catch (RuntimeException failure) {
			filters.forEach(PhysicsConstraintHandle::remove);
			edge.handle.remove();
			throw failure;
		}
		machineExclusions.put(link, filters);
		machines.put(link, plot);
		edges.add(edge);
		endpoints.put(link.joint(), edge);
		plots.put(plot, edge);
		bySource.put(socket.source(), edge);
		mountsChanged = true;
	}

	void detach(Link link) {
		var plot = machines.remove(link);
		if (plot == null) return;
		var edge = endpoints.remove(link.joint());
		plots.remove(plot);
		bySource.remove(link.socket().source(), edge);
		edges.remove(edge);
		machineExclusions.remove(link).forEach(PhysicsConstraintHandle::remove);
		edge.handle.remove();
		mountsChanged = true;
	}

	private PhysicsConstraintHandle exclude(PhysicsPipelineBody a, PhysicsPipelineBody b, Vec3 point) {
		var handle = pipeline.addConstraint(a, b, new FreeConstraintConfiguration(new Vector3d(), vector(point), new Quaterniond()));
		if (handle == null) throw new IllegalStateException("Physics engine rejected collision exclusion");
		handle.setContactsEnabled(false);
		return handle;
	}

	Link linkOf(ProstheticJointBlockEntity joint) {
		var edge = endpoints.get(joint);
		return edge == null ? null : edge.link;
	}

	boolean intact(Link link) {
		var plot = machines.get(link);
		var edge = endpoints.get(link.joint());
		return plot != null && usable(plot) && link.matches(host) && edge != null && edge.link == link
			&& edge.child == plot && edge.runtimeId == plot.getRuntimeId() && edge.handle.isValid()
			&& SubLevelCompat.getContaining(host.level(), link.joint().getBlockPos()) == plot;
	}

	boolean valid() {
		if (closed || invalid || !host.isAddedToLevel() || !host.isAlive() || host.isPassenger() || host.isBlockAttached()
			|| host.level() != system.getLevel() || host.level().getGameTime() - renewed > 1
			|| host.position().distanceToSqr(lastFeet) > 0.01) return false;
		for (var body : bodies) if (!body.isActive()) return false;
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
			if (edge == null || edge.link != target.link() || !target.link().matches(host)) continue;
			edge.target = target.output().mode() == JointProgram.Mode.POSE && target.output().blend() > 0
				? steer(edge, target.rotation(), steering) : target.rotation();
			edge.output = target.output();
			edge.weldRequested = edge.type == null && target.power() > 0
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
		// The socket is the fixed half of the joint. Only its carrier can move it.
		// A physical parent can still carry the socket while the child is unloaded.
		for (var socket : plan.sockets()) {
			var carrier = socket.parentSource() < 0 ? null : bySource.get(socket.parentSource());
			bones[socket.limbIndex() + 1] = carrier != null && seated(carrier.link)
				? carrier.socketAtTip(socket)
				: bones[plan.bodies().get(socket.parent()).limbIndex() + 1];
		}
		solved = new SkeletonPose(Arrays.asList(bones));
		solved.publish(host);
	}

	void contact(ServerSubLevel plot, ServerSubLevel other, double[] records, int index, double magnitude) {
		var joint = plots.get(plot);
		if (joint != null && !plot.isRemoved()) joint.contact(other, records, index, magnitude, frame);
	}

	private static int drivenParent(Link link) {
		for (var parent = link.parent(); parent != null; parent = parent.parent())
			if (parent.role() != ProstheticRole.ATTACH) return parent.socket().source();
		return -1;
	}

	private boolean seated(Link link) {
		for (var cursor = link; cursor != null; cursor = cursor.parent()) {
			var edge = endpoints.get(cursor.joint());
			if (edge == null || !edge.attached) return false;
		}
		return true;
	}

	void follow() {
		renewed = host.level().getGameTime();
		if (mountsChanged) {
			Map<UUID, ProstheticMounts.Mount> mounts = new HashMap<>();
			machines.forEach((link, plot) -> {
				var s = link.socket();
				mounts.put(plot.getUniqueId(), new ProstheticMounts.Mount(s.source(), s.donor(), link.jointId(),
					link.joint().localAnchor(), seated(link), link.role().type(), drivenParent(link), link.direction()));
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
		for (var filters : machineExclusions.values()) filters.forEach(PhysicsConstraintHandle::remove);
		for (var handle : exclusions) handle.remove();
		for (var edge : edges) edge.handle.remove();
		for (var box : bodies) if (box != null && box.isActive()) system.removeObject(box);
		SkeletonPose.clear(host);
		host.setProstheticSpaces(Map.of());
	}
}
