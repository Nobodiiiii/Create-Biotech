package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.EnumSet;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;
import org.joml.Vector3d;

import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Body;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Link;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.BionicRiding;

import dev.ryanhcode.sable.api.physics.PhysicsPipeline;
import dev.ryanhcode.sable.api.physics.PhysicsPipelineBody;
import dev.ryanhcode.sable.api.physics.constraint.ConstraintJointAxis;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintConfiguration;
import dev.ryanhcode.sable.api.physics.constraint.GenericConstraintHandle;
import dev.ryanhcode.sable.api.physics.mass.MassData;
import dev.ryanhcode.sable.api.physics.object.box.BoxPhysicsObject;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import net.minecraft.world.phys.Vec3;

/** One physical edge. The local frames always refer to the same anatomical pivot.
 * Plot anchors are absolute plot coordinates, while box anchors are COM-relative. */
final class SkeletonJoint {
	final PhysicsPipeline pipeline;
	final PhysicsPipelineBody parent;
	private final Quaterniond parentRest;
	final PhysicsPipelineBody child;
	final int runtimeId;
	final @Nullable Link link;
	final @Nullable SurgicalLimbType type;
	final boolean hinge;
	private final boolean leg;
	final boolean foot;
	private static final double LATCH_DISTANCE = 0.012;
	private final GenericConstraintConfiguration seatedFrame;
	GenericConstraintHandle handle;
	boolean rigidMount, weldRequested;
	final Vector3d localPivot, pad;
	final Vec3 pivot, center;
	final SurgicalCubeRotation inverseRest, hingeFrame;
	final ProstheticSweep sweep;
	private final double capacity;
	private double torqueLimit;
	private final Vector3d scratch = new Vector3d(), angles = new Vector3d(), rates = new Vector3d();
	private final Vector3d localAngles = new Vector3d(), demand = new Vector3d();
	private final Quaterniond q = new Quaterniond();
	private final double[] max = new double[3];
	private final double[] min = new double[3];
	private final Vector3d zero = new Vector3d();
	private double effort;
	private int lastContact;
	boolean attached;
	double stance;
	double pressure, platformX, platformZ;
	private double slip, load;
	Vec3 support;
	SurgicalCubeRotation target = SurgicalCubeRotation.IDENTITY;
	JointProgram.Output output = JointProgram.NATIVE;

	SkeletonJoint(PhysicsPipeline pipeline, PhysicsPipelineBody parent, Body parentBody, PhysicsPipelineBody child,
		@Nullable Body segment, @Nullable Link link) {
		this.pipeline = pipeline;
		this.parent = parent;
		this.child = child;
		this.runtimeId = child.getRuntimeId();
		this.link = link;
		var socket = link == null ? null : link.socket();
		sweep = link == null ? null : new ProstheticSweep();
		type = socket == null ? segment.type() : link.role().type();
		hinge = type != null && type.secondary();
		leg = type == SurgicalLimbType.HIP || type == SurgicalLimbType.KNEE;
		hingeFrame = !hinge ? SurgicalCubeRotation.IDENTITY : socket == null ? segment.hingeFrame() : link.hingeFrame();
		inverseRest = link == null ? SurgicalCubeRotation.IDENTITY : BionicRiding.inverse(link.rest());
		var carrier = link == null ? null : link.parent();
		// Passive extensions below a hip or knee can be the only touching sole.
		var owner = carrier;
		while (owner != null && owner.role() == ProstheticRole.ATTACH) owner = owner.parent();
		var carriedBy = owner == null ? parentBody.type() : owner.role().type();
		foot = leg || type == null && (carriedBy == SurgicalLimbType.HIP || carriedBy == SurgicalLimbType.KNEE);
		parentRest = carrier == null ? new Quaterniond() : quaternion(carrier.rest());
		pivot = socket == null ? segment.pivot() : socket.contact();
		center = carrier == null ? parentBody.bounds().getCenter() : pivot.subtract(carrier.direction());
		Vec3 anchor = carrier == null ? pivot.subtract(center) : carrier.tip();
		pad = vector(link == null ? Vec3.ZERO : link.joint().localAnchor());
		localPivot = link == null ? vector(pivot.subtract(segment.bounds().getCenter())) : new Vector3d(pad);
		var locks = EnumSet.noneOf(ConstraintJointAxis.class);
		locks.addAll(java.util.List.of(ConstraintJointAxis.LINEAR));
		if (hinge) {
			locks.add(ConstraintJointAxis.ANGULAR_Y);
			locks.add(ConstraintJointAxis.ANGULAR_Z);
		}
		capacity = (type == SurgicalLimbType.NECK ? 36 : hinge ? 110 : 165)
			* Math.clamp(Math.sqrt(carrier == null ? parentBody.mass() : parent.getMassTracker().getMass()), 0.6, 4);
		torqueLimit = capacity;
		// Convert the common flexion axis into each plot's own installed frame.
		// Tissue already lives in rest coordinates, so its parentRest is identity.
		seatedFrame = new GenericConstraintConfiguration(vector(anchor), localPivot,
			parentRest.conjugate(new Quaterniond()).mul(quaternion(hingeFrame)),
			quaternion(hingeFrame.then(inverseRest)), java.util.Set.copyOf(locks));
		// Measure the same two anchors used by the constraint. Until they meet, use
		// force-limited motors instead of applying a sudden positional correction.
		attached = link == null || parentPose().transformPosition(anchor)
			.distanceTo(pose().transformPosition(vec(localPivot))) < LATCH_DISTANCE;
		if (!attached) locks.removeAll(java.util.List.of(ConstraintJointAxis.LINEAR));
		handle = pipeline.addConstraint(parent, child, attached ? seatedFrame : new GenericConstraintConfiguration(
			seatedFrame.pos1(), localPivot, seatedFrame.orientation1(), seatedFrame.orientation2(), locks));
		if (handle == null) throw new IllegalStateException("Physics engine rejected skeleton constraint");
		try {
			handle.setContactsEnabled(false);
			sampleAngles();
			if (hinge) limit(0, -6, 148);
			else if (type == SurgicalLimbType.NECK) {
				limit(0, -65, 65);
				limit(1, -85, 85);
				limit(2, -50, 50);
			} else if (type == SurgicalLimbType.HIP) {
				limit(0, -110, 110);
				limit(1, -85, 85);
				limit(2, -88, 88);
			} else {
				for (int i = 0; i < 3; i++) {
					min[i] = -Math.PI;
					max[i] = Math.PI;
				}
			}
		} catch (RuntimeException exception) {
			handle.remove();
			throw exception;
		}
	}

	private void limit(int axis, double low, double high) {
		min[axis] = Math.toRadians(low);
		max[axis] = Math.toRadians(high);
		handle.setLimit(ConstraintJointAxis.ANGULAR[axis], min[axis], max[axis]);
	}

	static Vector3d vector(Vec3 v) { return new Vector3d(v.x, v.y, v.z); }
	static Vec3 vec(Vector3d v) { return new Vec3(v.x, v.y, v.z); }
	static Quaterniond quaternion(SurgicalCubeRotation r) { return new Quaterniond(r.x(), r.y(), r.z(), r.w()); }
	static SurgicalCubeRotation rotation(Pose3dc pose) {
		var r = pose.orientation();
		return new SurgicalCubeRotation(r.x(), r.y(), r.z(), r.w());
	}

	Pose3dc pose() {
		return child instanceof ServerSubLevel plot ? plot.logicalPose() : ((BoxPhysicsObject) child).getPose();
	}

	private Pose3dc parentPose() {
		return parent instanceof ServerSubLevel plot ? plot.logicalPose() : ((BoxPhysicsObject) parent).getPose();
	}

	/** A downstream socket is bolted to this machine's distal anchor. Its own
	 * actuator has no influence on the socket's orientation or translation. */
	SkeletonPose.Bone socketAtTip(SkeletonPlan.Socket socket) {
		var rotation = inverseRest.then(rotation(pose()));
		return SkeletonPose.Bone.atContact(socket, rotation, pose().transformPosition(link.tip()));
	}

	private void sampleAngles() {
		// Output and telemetry are rest-relative in the parent's axes. Only the
		// actual hinge controller converts to its canonical positive flexion axis.
		var body = parentPose().orientation();
		body.difference(pose().orientation(), q).mul(inverseRest.x(), inverseRest.y(), inverseRest.z(), inverseRest.w());
		q.premul(parentRest);
		q.getEulerAnglesZYX(angles);
		if (hinge) {
			var frame = quaternion(hingeFrame);
			frame.conjugate(new Quaterniond()).mul(q).mul(frame).getEulerAnglesZYX(localAngles);
		} else localAngles.set(angles);
		pipeline.getAngularVelocity(child, rates).sub(pipeline.getAngularVelocity(parent, scratch));
		body.transformInverse(rates);
		parentRest.transform(rates);
	}

	/** Limit closing speed even when picking up several metres away. A weak spring
	 * stalls well short of the stop when the machine is already bearing the torso. */
	private boolean approach() {
		var frame = parentPose();
		pose().transformPosition(localPivot, scratch);
		frame.transformPosition(seatedFrame.pos1(), demand);
		scratch.sub(demand);
		double distance = scratch.length();
		if (distance < LATCH_DISTANCE) {
			for (var axis : ConstraintJointAxis.LINEAR) handle.setMotor(axis, 0, 0, 0, true, 0);
			handle.lockAxes(seatedFrame.lockedAxes().toArray(ConstraintJointAxis[]::new));
			return true;
		}
		frame.orientation().transformInverse(scratch);
		seatedFrame.orientation1().transformInverse(scratch);
		// Max target lead .25 blocks at k/d = 8/s gives a 2 block/s approach.
		scratch.mul(Math.max(0, 1 - 0.25 / distance));
		for (int i = 0; i < 3; i++)
			handle.setMotor(ConstraintJointAxis.LINEAR[i], scratch.get(i), 16000, 2000, true, capacity * 0.85);
		pipeline.wakeUp(parent);
		return false;
	}

	/** Average moment about the pad from the parallel-axis theorem. Reserve enough
	 * torque to support the shaft and accelerate it. The host sets a finite ceiling,
	 * so adding mass cannot turn an obstructed limb into an unlimited motor. */
	private double automaticTorque(MassData mass) {
		var centerOfMass = mass.getCenterOfMass();
		if (centerOfMass == null) return capacity;
		var inertia = mass.getInertiaTensor();
		double radius = localPivot.distance(centerOfMass);
		double moment = (inertia.m00() + inertia.m11() + inertia.m22()
			+ 2 * mass.getMass() * radius * radius) / 3;
		double required = 11 * mass.getMass() * radius + (leg ? 120 : 75) * moment;
		return Double.isFinite(required) ? Math.clamp(required, capacity * 0.5, capacity * 2) : capacity;
	}

	boolean drive(double dt) {
		boolean latched = !attached && approach();
		if (latched) attached = true;
		sampleAngles();
		// A passive mount stays rigid even when a program only reads sensors
		// or sends redstone. An actual motion command releases its rotation.
		if (rigidMount && !weldRequested) {
			var replacement = pipeline.addConstraint(parent, child, seatedFrame);
			if (replacement == null) return latched;
			replacement.setContactsEnabled(false);
			handle.remove();
			handle = replacement;
			rigidMount = false;
			pipeline.wakeUp(parent);
		}
		if (!rigidMount && attached && weldRequested && angles.lengthSquared() < 0.0025 && rates.lengthSquared() < 1) {
			handle.lockAxes(ConstraintJointAxis.ALL);
			rigidMount = true;
			effort = 0;
		}
		if (rigidMount) return latched;
		var mode = output.mode();
		// Re-read live mass properties after a load change or a split. Native tissue
		// keeps its original response. Lock and foot support need faster settling.
		double supportGain = 1 + 0.32 * stance;
		torqueLimit = (link == null ? capacity : automaticTorque(child.getMassTracker())) * supportGain;
		if (mode == JointProgram.Mode.VELOCITY || mode == JointProgram.Mode.RELAX) {
			for (int i = 0; i < (hinge ? 1 : 3); i++)
				handle.setMotor(ConstraintJointAxis.ANGULAR[i], 0, 0, 0, true, 0);
			effort = 0;
			if (mode == JointProgram.Mode.VELOCITY) driveRate(dt);
			return latched;
		}
		double k = (mode == JointProgram.Mode.LOCK ? 2400 : leg ? 1800 : 680) * supportGain;
		double damping = 1.85 * Math.sqrt(k);
		q.set(target.x(), target.y(), target.z(), target.w());
		if (hinge) {
			var frame = quaternion(hingeFrame);
			frame.conjugate(new Quaterniond()).mul(q).mul(frame).getEulerAnglesZYX(demand);
		} else q.getEulerAnglesZYX(demand);
		effort = 0;
		for (int i = 0; i < (hinge ? 1 : 3); i++) {
			double angle = Math.clamp(wrap(demand.get(i)), min[i], max[i]);
			double error = Math.abs(wrap(angle - localAngles.get(i)));
			effort = Math.max(effort, error);
			handle.setMotor(ConstraintJointAxis.ANGULAR[i], angle, k, damping, true, torqueLimit);
		}
		if (effort > 0.01) pipeline.wakeUp(parent);
		return latched;
	}

	/** Position motors cannot represent continuous rotation about Y across Euler poles.
	 * Regulate relative spin directly, with equal and opposite angular impulses. */
	private void driveRate(double dt) {
		demand.set(output.pitchRate(), output.yawRate(), output.rollRate()).mul(Math.PI / 180).sub(rates);
		parentRest.transformInverse(demand);
		if (hinge) {
			seatedFrame.orientation1().transformInverse(demand);
			demand.y = demand.z = 0;
			seatedFrame.orientation1().transform(demand);
		}
		double error = demand.length();
		if (error < 1e-5) return;
		demand.div(error);
		double inverseInertia;
		if (parent instanceof BoxPhysicsObject box) {
			var half = box.getHalfExtents();
			double xx = half.x() * half.x(), yy = half.y() * half.y(), zz = half.z() * half.z();
			inverseInertia = 3 / box.getMass() * (demand.x * demand.x / (yy + zz)
				+ demand.y * demand.y / (xx + zz) + demand.z * demand.z / (xx + yy));
		} else inverseInertia = demand.dot(parent.getMassTracker().getInverseInertiaTensor().transform(demand, localAngles));
		parentPose().orientation().transform(demand, scratch);
		pose().orientation().transformInverse(scratch);
		inverseInertia += scratch.dot(child.getMassTracker().getInverseInertiaTensor().transform(scratch, localAngles));
		if (!(inverseInertia > 0) || !Double.isFinite(inverseInertia)) return;
		double response = 1 - Math.exp(-42 * dt);
		double requested = error * response / inverseInertia;
		double impulse = Math.min(torqueLimit * dt, requested);
		effort = Math.min(3, requested / (torqueLimit * dt));
		pipeline.applyLinearAndAngularImpulse(child, zero, scratch.mul(impulse), true);
		pipeline.applyLinearAndAngularImpulse(parent, zero, demand.mul(-impulse), true);
	}

	private static double wrap(double radians) { return Math.IEEEremainder(radians, Math.PI * 2); }

	void measure(double dt) {
		sampleAngles();
		handle.getJointImpulses(scratch, demand);
		double force = scratch.length() / dt;
		double bending = demand.length() / dt;
		double lever = Math.max(0.12, pivot.distanceTo(center));
		// A motor can stall with little speed. Use measured constraint effort plus
		// tracking error as a saturation indicator. Linear impulse includes carried weight.
		load = !attached ? 0 : Math.max(Math.max(force * lever, bending) / torqueLimit, effort * 0.75);
	}

	void contact(@Nullable ServerSubLevel other, double[] records, int index, double magnitude, int tick) {
		var pose = pose();
		scratch.set(records[index], records[index + 1], records[index + 2]);
		double up = -pose.orientation().transform(scratch).y;
		if (!(up > 0.45) || !attached) return;
		if (lastContact == tick && pressure >= up * magnitude) return;
		lastContact = tick;
		pressure = up * magnitude;
		// Slip is relative to the supporting surface, even on a rotating deck.
		localAngles.set(scratch);
		scratch.set(records[index + 6], records[index + 7], records[index + 8]);
		pose.orientation().transform(scratch);
		support = vec(scratch.add(pose.position(), demand));
		pipeline.getAngularVelocity(child, demand).cross(scratch).add(pipeline.getLinearVelocity(child, scratch));
		platformX = platformZ = 0;
		if (other != null && SableSkeleton.usable(other)) {
			var lever = vector(support).sub(other.logicalPose().position());
			pipeline.getAngularVelocity(other, scratch).cross(lever).add(pipeline.getLinearVelocity(other, lever));
			platformX = scratch.x;
			platformZ = scratch.z;
			demand.sub(scratch);
		}
		slip = demand.fma(-demand.dot(localAngles), localAngles).length();
	}

	void expireContacts(int tick) {
		if (lastContact != tick) {
			pressure = slip = 0;
			support = null;
		}
	}

	JointTelemetry read(SkeletonBalance balance) {
		final double deg = 180 / Math.PI;
		return new JointTelemetry(angles.x * deg, angles.y * deg, angles.z * deg,
			load, support != null, slip, balance.pitch, balance.roll, balance.fallen);
	}
}
