package com.nobodiiiii.createbiotech.entity.animation;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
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
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticPhysics;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Body;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Link;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Motor;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Socket;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Target;
import com.nobodiiiii.createbiotech.content.surgery.ProstheticPlacement;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.ArmAttackGeometry;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalVolumeSampler;
import com.nobodiiiii.createbiotech.entity.BionicRiding;
import com.nobodiiiii.createbiotech.entity.SlimeBionicCombat;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.animation.BionicPoseSolver.JointPose;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.LegStyle;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.CubeBox;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.ResolvedLimb;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Rig;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;

import net.minecraft.core.Direction;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** One cached native skeleton per equipped host. Only the endpoint bindings are mutable. */
public final class ProstheticRig {
	private final Rig rig;
	private final SkeletonPlan plan;
	private final List<Endpoint> endpoints;
	private List<Link> links = List.of();
	private boolean active;
	@Nullable private SlimeBionicEntity owner;

	private ProstheticRig(Rig rig, SkeletonPlan plan) {
		this.rig = rig;
		this.plan = plan;
		endpoints = plan.sockets().stream().map(socket -> {
			var arm = socket.limbIndex() < 0 ? null : rig.limbs.get(socket.limbIndex()).arm();
			return new Endpoint(socket, arm == null ? null : rig.assembly.attackGeometry().arm(arm.left(), arm.slot()));
		}).toList();
	}

	public SkeletonPlan plan() { return plan; }

	@Nullable
	public static ProstheticRig create(SurgicalAssembly assembly) {
		var geometry = assembly.attackGeometry();
		if (geometry == null || geometry.carrierCubes().isEmpty()
			|| geometry.carrierCubes().size() > SurgicalAssembly.MAX_CUBES) return null;
		var donors = new HashSet<UUID>();
		for (var source : assembly.sources())
			if (source.profile().isProsthetic() && !donors.add(source.donorId())) return null;
		if (donors.isEmpty() || donors.size() >= SkeletonPlan.MAX_BODIES) return null;

		// The baked corners already include all placement offsets and twists. Retain source
		// order so the server resolves exactly the same limb indices as the visual rig.
		List<SourceState> sources = new ArrayList<>();
		List<CombinationMember> members = new ArrayList<>();
		for (int i = 0; i < assembly.sources().size(); i++) {
			var source = assembly.sources().get(i);
			var present = source.presentCubes();
			Map<Integer, CubeBox> boxes = new HashMap<>();
			for (int cube = present.nextSetBit(0); cube >= 0; cube = present.nextSetBit(cube + 1)) {
				var key = new CombinationMember(i, cube);
				var corners = geometry.carrierCubes().get(key);
				if (corners == null) return null;
				boxes.put(cube, CubeBox.of(corners, SlimeBionicAnimator.BODY_SPACE));
				members.add(key);
			}
			sources.add(new SourceState(boxes, Map.of(), Map.of()));
		}
		if (members.size() != geometry.carrierCubes().size() || members.size() == donors.size()) return null;
		Rig rig = SlimeBionicAnimator.rig(assembly, sources);
		var plan = buildPlan(rig, members, donors.size());
		return plan == null ? null : new ProstheticRig(rig, plan);
	}

	/** Apply the animator's ownership order exactly once. A child wins over its upper limb. */
	@Nullable
	private static SkeletonPlan buildPlan(Rig rig, List<CombinationMember> members, int socketCount) {
		Map<CombinationMember, Integer> owners = new HashMap<>();
		int count = rig.limbs.size();
		boolean[] hasChild = new boolean[count];
		for (int index : rig.applyOrder) {
			var limb = rig.limbs.get(index);
			if (limb.parentIndex() >= 0) hasChild[limb.parentIndex()] = true;
			else if (limb.type().secondary()) return null;
			for (var member : limb.members())
				owners.put(new CombinationMember(member.source(), member.cube()), index);
		}
		// Slot zero holds every unassigned torso member. Slot i+1 belongs to native limb i.
		List<List<CombinationMember>> groups = new ArrayList<>();
		for (int i = 0; i <= count; i++) groups.add(new ArrayList<>());
		var mountedHips = new HashSet<CombinationMember>();
		for (var member : members) {
			groups.get(owners.getOrDefault(member, -1) + 1).add(member);
			if (!rig.assembly.sources().get(member.source()).profile().isProsthetic()) continue;
			var root = rig.assembly.primaryLimbOf(member.source(), member.cube());
			if (root != null && root.type() == SurgicalLimbType.HIP)
				mountedHips.add(new CombinationMember(root.childSource(), root.childCube()));
		}
		// Resolve the same side as the native gait. An inward-facing organic spider limb
		// retains its anatomical side, while a mounted one can face the opposite way.
		var walking = rig.walkingLimbs(mountedHips);
		List<Body> bodies = new ArrayList<>();
		List<Socket> sockets = new ArrayList<>();
		int[] bodyIds = new int[count + 1];
		for (int n = -1; n < count; n++) {
			int index = n < 0 ? -1 : rig.applyOrder[n];
			var limb = index < 0 ? null : walking.get(index);
			var group = groups.get(index + 1);
			if (group.isEmpty()) return null;
			int parent = limb == null ? -1 : bodyIds[limb.parentIndex() + 1];
			List<CombinationMember> tissue = group.stream()
				.filter(key -> !rig.assembly.sources().get(key.source()).profile().isProsthetic()).toList();
			// A lone terminal socket IS the moving body. Only a branched junction needs a
			// small carrier before its children, so no empty intermediate mass can dangle.
			boolean articulated = index >= 0 && tissue.isEmpty() && !hasChild[index] && group.size() == 1;
			var frame = hingeFrame(limb);
			if (!articulated) {
				if (bodies.size() + socketCount >= SkeletonPlan.MAX_BODIES) return null;
				var body = measure(rig, bodies.size(), parent, index, tissue.isEmpty() ? group : tissue, frame);
				if (body == null) return null;
				bodyIds[index + 1] = body.id();
				bodies.add(body);
				parent = body.id();
			}
			for (var member : group)
				if (rig.assembly.sources().get(member.source()).profile().isProsthetic())
					sockets.add(socket(rig, member, parent, index, articulated, frame));
		}
		return new SkeletonPlan(bodies, sockets);
	}

	@Nullable
	private static Body measure(Rig rig, int id, int parent, int index, List<CombinationMember> members,
		SurgicalCubeRotation frame) {
		var cuboids = members.stream().map(rig.assembly.attackGeometry().carrierCubes()::get).toList();
		Vec3 min = cuboids.getFirst().getFirst(), max = min;
		for (var cuboid : cuboids) {
			for (Vec3 point : cuboid) {
				min = new Vec3(Math.min(min.x, point.x), Math.min(min.y, point.y), Math.min(min.z, point.z));
				max = new Vec3(Math.max(max.x, point.x), Math.max(max.y, point.y), Math.max(max.z, point.z));
			}
		}
		// Planar wings and fins get the same minimum thickness as surgical volume sampling.
		var span = max.subtract(min);
		if (Math.max(span.x, Math.max(span.y, span.z)) > SurgicalAssembly.MAX_BODY_SIZE + 1e-5) return null;
		AABB bounds = AABB.ofSize(min.lerp(max, 0.5), Math.max(span.x, 1.0 / 16),
			Math.max(span.y, 1.0 / 16), Math.max(span.z, 1.0 / 16));
		double volume = SurgicalVolumeSampler.unionVolume(cuboids);
		if (!Double.isFinite(volume) || volume < 0) return null;
		var limb = index < 0 ? null : rig.limbs.get(index);
		return new Body(id, parent, index, limb == null ? null : limb.type(),
			limb == null ? rig.bodyPivot : limb.pivot(), bounds,
			Math.max(id == 0 ? 1.0 : 0.25, volume * 8), members, frame);
	}

	/** Reuse the native limb alignment. Elbows flex about negative model X, knees about
	 * positive X, and the lower chain of a sideways leg counter-rotates around model Z. */
	private static SurgicalCubeRotation hingeFrame(@Nullable ResolvedLimb limb) {
		if (limb == null || !limb.type().secondary()) return SurgicalCubeRotation.IDENTITY;
		Vec3 axis;
		if (limb.gait() != null && limb.gait().style() == LegStyle.SPIDER)
			axis = new Vec3(0, 0, limb.gait().left() ? 1 : -1);
		else axis = new Vec3(limb.type() == SurgicalLimbType.ELBOW ? -1 : 1, 0, 0);
		Vec3 model = limb.restAlignment().rotate(axis);
		Vec3 local = SlimeBionicAnimator.BODY_SPACE.point(model.x, model.y, model.z);
		var q = new Quaterniond().rotationTo(1, 0, 0, local.x, local.y, local.z);
		return new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
	}

	private static Socket socket(Rig rig, CombinationMember key, int parent, int index,
		boolean articulated, SurgicalCubeRotation frame) {
		SurgicalAssembly assembly = rig.assembly;
		var limb = index < 0 ? null : rig.limbs.get(index);
		Vec3 center = rig.sources.get(key.source()).boxes().get(key.cube()).center();
		Vec3 origin = articulated ? limb.pivot() : fixedRoot(assembly, key.source());
		Vec3 direction = center.subtract(origin);
		if (direction.lengthSqr() < 1e-8) direction = new Vec3(0, 1, 0);
		var rest = BionicRiding.restRotation(assembly, key);
		Vec3 local = BionicRiding.inverse(rest).rotate(direction);
		var basis = align(Direction.DOWN, Direction.getNearest(local.x, local.y, local.z)).then(rest);
		Vec3 contact = center.add(basis.rotate(new Vec3(0, -ProstheticPlacement.SIZE / 2 + 1.0 / 32, 0)));
		return new Socket(key.source(), assembly.sources().get(key.source()).donorId(), parent, index, articulated,
			limb == null ? null : limb.type(), center, contact, articulated ? limb.pivot() : contact, basis,
			articulated ? frame : SurgicalCubeRotation.IDENTITY);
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

	public static SurgicalCubeRotation align(Direction from, Direction to) {
		if (from == to) return SurgicalCubeRotation.IDENTITY;
		if (from == to.getOpposite())
			return SurgicalCubeRotation.around(from.getAxis().isVertical() ? Direction.EAST : Direction.UP, 180);
		return SurgicalCubeRotation.around(Vec3.atLowerCornerOf(from.getNormal()).cross(
			Vec3.atLowerCornerOf(to.getNormal())), 90);
	}

	/** Refresh bindings before travel, so collision filtering and contact queries see the
	 * assembled skeleton even on a freshly released creature. Reuse stable link identities. */
	public void prepare(SlimeBionicEntity host) {
		if (owner != null && owner != host) stop();
		owner = host;
		boolean changed = false;
		for (var endpoint : endpoints)
			changed |= endpoint.resolve(host);
		if (changed)
			links = endpoints.stream().map(endpoint -> endpoint.link).filter(java.util.Objects::nonNull).toList();
		ProstheticPhysics.bind(host, plan, links);
	}

	public void tick(SlimeBionicEntity host) {
		if (owner != host) return;
		if (links.isEmpty() || !host.hasPhysicalSkeleton() || ProstheticPhysics.paused(host)) {
			if (active)
				for (var endpoint : endpoints)
					if (endpoint.connected()) endpoint.link.joint().setOutputSignal(0);
			active = false;
			return;
		}
		active = true;
		var pose = BionicPoseSolver.solve(host, rig, 1);
		var limbs = rig.walkingLimbs(host.prostheticHips());
		var rotations = new SurgicalCubeRotation[limbs.size()];
		double[] stances = new double[limbs.size()];
		for (int index : rig.applyOrder) {
			var limb = limbs.get(index);
			var parent = rotation(pose, limb.parentIndex());
			// The solver has already composed the upper arm/leg into the lower. Remove that
			// rotation on the left so a physical child inherits its parent's actual motion once.
			rotations[index] = rotation(pose, index).then(BionicRiding.inverse(parent));
			stances[index] = stance(host, limb);
		}

		List<Motor> motors = new ArrayList<>(plan.bodies().size() - 1);
		for (var body : plan.bodies()) {
			int index = body.limbIndex();
			if (index >= 0) motors.add(new Motor(body.id(), rotations[index], stances[index]));
		}
		List<Target> targets = new ArrayList<>(links.size());
		for (var endpoint : endpoints) {
			if (!endpoint.connected()) continue;
			int index = endpoint.socket.limbIndex();
			targets.add(endpoint.target(host, index >= 0 && pose.driven().get(index),
				index < 0 ? SurgicalCubeRotation.IDENTITY : rotations[index], index < 0 ? 0 : stances[index]));
		}
		ProstheticPhysics.command(host, pose.body().rotation(), List.copyOf(motors), List.copyOf(targets));
	}

	private SurgicalCubeRotation rotation(JointPose pose, int index) {
		if (index < 0) return pose.body().rotation();
		if (pose.driven().get(index)) return pose.limbs()[index].rotation();
		return BionicPoseSolver.inheritsBodyRotation(rig.limbs.get(index))
			? pose.body().rotation() : pose.swim().rotation();
	}

	private double stance(SlimeBionicEntity host, ResolvedLimb limb) {
		var gait = limb.gait();
		if (gait == null || host.isSwimming() || host.isPassenger()) return 0;
		if (host.walkAnimation.speed() < 0.01f) return 1;
		float position = host.usesProstheticStride() ? host.prostheticStridePosition(1)
			: host.walkAnimation.position(1) * (gait.style() == LegStyle.SPIDER ? 1 : rig.animationFrequencyScale);
		double wave = Math.sin(position * Math.TAU / SlimeBionicAnimations.WALK_CYCLE + gait.phase());
		double recovery = gait.style() == LegStyle.SPIDER && !gait.mechanical() ? Math.abs(wave) : Math.max(0, wave);
		return Math.max(0, 1 - 2 * recovery);
	}

	public void stop() {
		if (owner != null) ProstheticPhysics.stop(owner);
		owner = null;
		active = false;
		endpoints.forEach(Endpoint::clear);
		links = List.of();
	}

	/** The targeting envelope includes metal. Attack cadence, attributes and traits still use the organic arm. */
	public ArmAttackGeometry range(ArmAttackGeometry arm) {
		if (!active) return arm;
		double reach = arm.reach();
		for (var endpoint : endpoints)
			if (endpoint.arm == arm && endpoint.connected())
				reach = Math.max(reach, arm.origin().distanceTo(endpoint.socket.contact())
					+ ProstheticPhysics.reach(endpoint.link.joint()));
		if (reach <= arm.reach()) return arm;
		return new ArmAttackGeometry(arm.origin(), (float) Math.min(SurgicalAssembly.MAX_BODY_SIZE * 2, reach),
			arm.minimumY(), arm.maximumY(), arm.radius(), arm.volume(), arm.restDirection(), arm.hasElbow(),
			arm.sourceId(), arm.cubeId());
	}

	public boolean contact(ArmAttackGeometry arm, AABB target, boolean nativeHit) {
		if (!active) return nativeHit;
		boolean physical = false;
		for (var endpoint : endpoints) {
			if (endpoint.arm != arm || !endpoint.connected()) continue;
			physical = true;
			if (ProstheticPhysics.hits(endpoint.link.joint(), target)) return true;
		}
		return !physical && nativeHit;
	}

	private static final class Endpoint {
		final Socket socket;
		@Nullable final ArmAttackGeometry arm;
		@Nullable Link link;
		private Direction facing;

		Endpoint(Socket socket, @Nullable ArmAttackGeometry arm) {
			this.socket = socket;
			this.arm = arm;
		}

		boolean resolve(SlimeBionicEntity host) {
			ProstheticJointBlockEntity joint = ProstheticLinks.resolve(host, socket.donor());
			if (joint == null) {
				if (link == null) return false;
				clear();
				return true;
			}
			Direction next = joint.getBlockState().getValue(ProstheticJointBlock.FACING);
			if (link != null && joint == link.joint() && next == facing) return false;
			clear();
			facing = next;
			link = new Link(socket, joint, align(facing, Direction.UP).then(socket.basis()));
			return true;
		}

		boolean connected() {
			return link != null && !link.joint().isRemoved() && socket.donor().equals(link.joint().bindingId());
		}

		void clear() {
			if (connected()) link.joint().setOutputSignal(0);
			link = null;
		}

		JointProgram.Phase phase(SlimeBionicEntity host) {
			if (arm == null || host.getAttackActionTick() <= 0 || arm != host.getAssembly().attackGeometry()
				.arm(host.isAttackActionLeft(), host.getAttackActionArmSlot())) return JointProgram.Phase.NONE;
			int elapsed = host.getAttackActionDuration() - host.getAttackActionTick();
			int start = host.getAttackActionContactStartTick();
			if (elapsed < start) return JointProgram.Phase.WINDUP;
			return SlimeBionicCombat.isContactTick(elapsed, start) ? JointProgram.Phase.STRIKE : JointProgram.Phase.RECOVERY;
		}

		Target target(SlimeBionicEntity host, boolean driving, SurgicalCubeRotation nativeRotation, double stance) {
			var joint = link.joint();
			var telemetry = ProstheticPhysics.telemetry(joint);
			var angles = new Quaterniond(nativeRotation.x(), nativeRotation.y(), nativeRotation.z(), nativeRotation.w())
				.getEulerAnglesZYX(new Vector3d());
			var input = new JointProgram.Input(socket.type(), driving,
				host.walkAnimation.speed() > 0.03f || host.getDeltaMovement().horizontalDistanceSqr() > 0.0004,
				host.onGround() || host.hasProstheticSupport(), host.getTarget() != null, host.hurtTime > 0,
				phase(host), joint.inputSignal(), host.level().getGameTime(),
				Math.toDegrees(angles.x), Math.toDegrees(angles.y), Math.toDegrees(angles.z));
			var output = joint.evaluate(input, telemetry);
			joint.applyOutput(socket.type(), output.signal());
			return new Target(link, desired(socket, nativeRotation, output), output, stance);
		}
	}

	private static SurgicalCubeRotation desired(Socket socket, SurgicalCubeRotation nativeRotation,
		JointProgram.Output output) {
		// Absolute and latched angles use the same parent axes reported by telemetry.
		if (output.mode() == JointProgram.Mode.RELAX || output.mode() == JointProgram.Mode.VELOCITY)
			return SurgicalCubeRotation.IDENTITY;
		var adjust = SurgicalCubeRotation.around(Direction.EAST, output.pitch())
			.then(SurgicalCubeRotation.around(Direction.UP, output.yaw()))
			.then(SurgicalCubeRotation.around(Direction.SOUTH, output.roll()));
		if (output.mode() != JointProgram.Mode.POSE) return adjust;
		// Legacy offsets are authored in socket space. A machine mounted on living tissue
		// already inherits that joint's motion, while a terminal machine drives it directly.
		var local = BionicPoseSolver.conjugate(socket.basis(), adjust);
		if (!socket.articulated() && output.blend() >= 1) return local;
		var animated = local.then(blend(nativeRotation, output.blend()));
		return socket.articulated() ? animated : animated.then(BionicRiding.inverse(nativeRotation));
	}

	private static SurgicalCubeRotation blend(SurgicalCubeRotation rotation, double weight) {
		if (weight >= 1 || rotation.isIdentity()) return rotation;
		if (weight <= 0) return SurgicalCubeRotation.IDENTITY;
		Quaterniond q = new Quaterniond().slerp(new Quaterniond(rotation.x(), rotation.y(), rotation.z(), rotation.w()), weight);
		return new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
	}
}
