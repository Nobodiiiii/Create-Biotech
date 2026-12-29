package com.nobodiiiii.createbiotech.entity.animation;

import java.util.ArrayList;
import java.util.Comparator;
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
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticRole;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticTree;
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
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Bone;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.LegStyle;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Rotation;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.GaitChannel;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.CubeBox;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.ResolvedLimb;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Rig;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;

import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Tissue owns the native rig. Physical sockets have a separate parent-first set of drive channels. */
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
		var bySource = new HashMap<Integer, Endpoint>();
		for (var socket : plan.sockets()) {
			var carrier = plan.bodies().get(socket.parent());
			bySource.put(socket.source(), new Endpoint(socket, bySource.get(socket.parentSource()),
				carrier, socketArm(rig, socket, carrier.limbIndex())));
		}
		endpoints = plan.sockets().stream().map(s -> bySource.get(s.source())).toList();
	}

	/** The attack baker keys an arm by its distal cube. A shoulder socket and its
	 * elbow tip must resolve to the same primary limb, independent of side ordering. */
	@Nullable
	private static ArmAttackGeometry socketArm(Rig rig, Socket socket, int carrier) {
		if (carrier < 0) return null;
		var assembly = rig.assembly;
		var owner = assembly.primaryLimbOf(socket.source(), 0);
		if (owner == null || owner.type() != SurgicalLimbType.SHOULDER) return null;
		var geometry = assembly.attackGeometry();
		for (var side : List.of(geometry.right(), geometry.left()))
			for (var arm : side)
				if (arm.sourceId() >= 0 && owner.equals(assembly.primaryLimbOf(arm.sourceId(), arm.cubeId())))
					return arm;

		// Older geometry lacks a donor cube. Only the original channel can identify it.
		var channel = rig.limbs.get(carrier).arm();
		if (channel == null) return null;
		var legacy = exactArm(assembly, channel.left(), channel.slot());
		return legacy != null && legacy.sourceId() < 0 ? legacy : null;
	}

	@Nullable
	private static ArmAttackGeometry exactArm(SurgicalAssembly assembly, boolean left, int slot) {
		var geometry = assembly.attackGeometry();
		var side = left ? geometry.left() : geometry.right();
		return slot >= 0 && slot < side.size() ? side.get(slot) : null;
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
		if (count + 1 + socketCount > SkeletonPlan.MAX_BODIES) return null;
		for (int index : rig.applyOrder) {
			var limb = rig.limbs.get(index);
			if (limb.parentIndex() < 0 && limb.type().secondary()) return null;
			for (var member : limb.members())
				owners.put(new CombinationMember(member.source(), member.cube()), index);
		}
		// The native solver owns tissue only. A socket never steals a limb's index or mass.
		List<List<CombinationMember>> groups = new ArrayList<>();
		for (int i = 0; i <= count; i++) groups.add(new ArrayList<>());
		for (var member : members)
			if (!rig.assembly.sources().get(member.source()).profile().isProsthetic())
				groups.get(owners.getOrDefault(member, -1) + 1).add(member);
		List<Body> bodies = new ArrayList<>();
		List<Socket> sockets = new ArrayList<>();
		int[] bodyIds = new int[count + 1];
		for (int n = -1; n < count; n++) {
			int index = n < 0 ? -1 : rig.applyOrder[n];
			var limb = index < 0 ? null : rig.limbs.get(index);
			var group = groups.get(index + 1);
			if (group.isEmpty()) return null;
			int parent = limb == null ? -1 : bodyIds[limb.parentIndex() + 1];
			var body = measure(rig, bodies.size(), parent, index, group, hingeFrame(limb));
			if (body == null) return null;
			bodyIds[index + 1] = body.id();
			bodies.add(body);
		}
		for (var node : ProstheticTree.build(rig.assembly)) {
			int parent = bodyIds[owners.getOrDefault(node.carrier(), -1) + 1];
			sockets.add(socket(rig, new CombinationMember(node.source(), 0), parent,
				count + sockets.size(), node.parentSource()));
		}
		if (sockets.isEmpty()) return null;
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

	private static Socket socket(Rig rig, CombinationMember key, int parent, int index, int parentSource) {
		SurgicalAssembly assembly = rig.assembly;
		Vec3 center = rig.sources.get(key.source()).boxes().get(key.cube()).center();
		// The table stores the socket's complete frame. The green pad on the model
		// faces local +Y, including when the socket is offset from the limb pivot.
		var rest = BionicRiding.restRotation(assembly, key);
		Vec3 contact = center.add(rest.rotate(new Vec3(0, ProstheticPlacement.SIZE / 2 - 1.0 / 32, 0)));
		var basis = align(Direction.DOWN, Direction.UP).then(rest);
		return new Socket(key.source(), assembly.sources().get(key.source()).donorId(), parent, index,
			parentSource, center, contact, basis);
	}

	/** Face the two pads towards one another without discarding the installed twist. */
	public static SurgicalCubeRotation linkRest(Direction facing, Socket socket) {
		return align(facing, Direction.UP).then(socket.basis());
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
			changed |= endpoint.resolve(host, plan.bodies().getFirst().bounds().getCenter().x);
		if (changed) assignPhysicalGaits();
		if (changed)
			links = endpoints.stream().map(endpoint -> endpoint.link).filter(java.util.Objects::nonNull).toList();
		ProstheticPhysics.bind(host, plan, links);
	}

	/** Plan by the footprint, independently of table source order and biological channels. */
	private void assignPhysicalGaits() {
		var knees = new HashSet<Endpoint>();
		var right = new ArrayList<Endpoint>();
		var left = new ArrayList<Endpoint>();
		for (var endpoint : endpoints) {
			endpoint.gait = null;
			if (endpoint.link == null) continue;
			if (endpoint.link.role() == ProstheticRole.KNEE) {
				var hip = endpoint.articulatedParent();
				if (hip != null) knees.add(hip);
			}
			if (endpoint.link.role() != ProstheticRole.HIP) continue;
			Vec3 direction = endpoint.link.direction();
			boolean lateral = direction.horizontalDistance() >= Math.abs(direction.y)
				* SlimeBionicAnimator.SPIDER_HORIZONTAL_TO_VERTICAL_RATIO;
			boolean side = lateral && Math.abs(direction.x) > 1e-5 ? direction.x > 0 : endpoint.left;
			endpoint.gait = new GaitChannel(lateral ? LegStyle.SPIDER : LegStyle.HUMANOID, side, 0, true);
			(side ? left : right).add(endpoint);
		}
		var order = Comparator.comparingDouble((Endpoint hip) -> hip.socket.contact().z)
			.thenComparingDouble(hip -> hip.socket.contact().x).thenComparingInt(hip -> hip.socket.source());
		right.sort(order);
		left.sort(order);
		int count = right.size() + left.size();
		for (var side : List.of(right, left)) {
			for (int row = 0; row < side.size(); row++) {
				var hip = side.get(row);
				var gait = hip.gait;
				float phase;
				if ((count & 1) != 0 && count > 1) {
					// Distribute odd footprints around the perimeter instead of lifting a majority together.
					int slot = gait.left() ? count - 1 - row : row;
					phase = Mth.TWO_PI * slot / count;
				} else {
					// A straight shaft cannot retract. Transfer weight to the opposite
					// side to lift it. Knees and lateral legs can clear the floor in pairs.
					boolean retracts = gait.style() == LegStyle.SPIDER || knees.contains(hip);
					int offset = retracts || left.isEmpty() || right.isEmpty() ? row : 0;
					phase = ((offset + (gait.left() ? 1 : 0)) & 1) * Mth.PI;
				}
				hip.gait = new GaitChannel(gait.style(), gait.left(), phase, true);
			}
		}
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
		var limbs = rig.walkingLimbs(host.extendedNativeHips());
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
			if (!endpoint.drivenBy(host)) continue;
			int index = endpoint.carrier.limbIndex();
			var tissue = index < 0 ? null : limbs.get(index);
			targets.add(endpoint.target(host, pose, tissue));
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
		return stance(host, limb.gait());
	}

	private double stance(SlimeBionicEntity host, @Nullable GaitChannel gait) {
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

	/** Use actual metal reach without changing the serialized attack geometry. */
	public ArmAttackGeometry range(ArmAttackGeometry arm) {
		if (!active) return arm;
		double reach = arm.reach();
		for (var endpoint : endpoints)
			if (endpoint.drivenBy(owner) && endpoint.arm(owner) == arm)
				reach = Math.max(reach, endpoint.reachFrom(arm.origin()));
		if (reach <= arm.reach()) return arm;
		return new ArmAttackGeometry(arm.origin(), (float) Math.min(SurgicalAssembly.MAX_BODY_SIZE * 2, reach),
			arm.minimumY(), arm.maximumY(), arm.radius(), arm.volume(), arm.restDirection(), arm.hasElbow(),
			arm.sourceId(), arm.cubeId());
	}

	public boolean contact(ArmAttackGeometry arm, AABB target, boolean nativeHit) {
		if (!active) return nativeHit;
		boolean physical = false;
		for (var endpoint : endpoints) {
			if (!endpoint.drivenBy(owner) || endpoint.arm(owner) != arm) continue;
			physical = true;
			if (ProstheticPhysics.hits(endpoint.link.joint(), target)) return true;
		}
		return !physical && nativeHit;
	}

	private final class Endpoint {
		final Socket socket;
		@Nullable final Endpoint parent;
		final Body carrier;
		@Nullable final ArmAttackGeometry organicArm;
		@Nullable Link link;
		@Nullable GaitChannel gait;
		private Direction facing;
		private int childChoices;
		private boolean left;
		private SurgicalCubeRotation alignment = SurgicalCubeRotation.IDENTITY;

		Endpoint(Socket socket, @Nullable Endpoint parent, Body carrier, @Nullable ArmAttackGeometry arm) {
			this.socket = socket;
			this.parent = parent;
			this.carrier = carrier;
			this.organicArm = arm;
		}

		@Nullable
		private Endpoint articulatedParent() {
			var cursor = parent;
			while (cursor != null && cursor.link != null && cursor.link.role() == ProstheticRole.ATTACH)
				cursor = cursor.parent;
			return cursor;
		}

		boolean resolve(SlimeBionicEntity host, double midline) {
			var upstream = parent == null ? null : parent.link;
			ProstheticJointBlockEntity joint = parent != null && upstream == null ? null
				: ProstheticLinks.resolve(host, socket.donor());
			if (joint == null) {
				if (link == null) return false;
				clear();
				return true;
			}
			int allowed = parent == null ? ProstheticTree.allowed(carrier.type()) : parent.childChoices;
			var role = ProstheticTree.effective(joint.role(), allowed);
			childChoices = role == ProstheticRole.ATTACH ? allowed : ProstheticTree.allowed(role.type());
			Direction next = joint.getBlockState().getValue(ProstheticJointBlock.FACING);
			Vec3 tip = null;
			if (link != null && joint == link.joint() && link.matches(host) && next == facing
				&& link.parent() == upstream && link.role() == role) {
				// Re-measure a modified machine, without rebuilding constraints for numerical noise.
				if ((host.tickCount + socket.source()) % 10 != 0) return false;
				tip = ProstheticPhysics.tip(joint);
				if (tip.distanceToSqr(link.tip()) < 1e-6) return false;
			}
			clear();
			facing = next;
			var rest = linkRest(facing, socket);
			if (tip == null) tip = ProstheticPhysics.tip(joint);
			Vec3 direction = rest.rotate(tip.subtract(joint.localAnchor()));
			if (direction.lengthSqr() < 1e-8) direction = socket.basis().rotate(new Vec3(0, -1, 0));
			left = socket.contact().x > midline;
			alignment = role.type() == null || role == ProstheticRole.NECK ? SurgicalCubeRotation.IDENTITY
				: SlimeBionicAnimator.BODY_SPACE.restAlignment(role.type(), direction);
			var hinge = SurgicalCubeRotation.IDENTITY;
			if (role == ProstheticRole.KNEE || role == ProstheticRole.ELBOW) {
				Vec3 axis = alignment.rotate(new Vec3(role == ProstheticRole.ELBOW ? -1 : 1, 0, 0));
				var local = SlimeBionicAnimator.BODY_SPACE.point(axis.x, axis.y, axis.z);
				var q = new Quaterniond().rotationTo(1, 0, 0, local.x, local.y, local.z);
				hinge = new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
			}
			link = new Link(socket, joint, joint.jointId(), rest, upstream, role, tip, hinge);
			return true;
		}

		@Nullable
		ArmAttackGeometry arm(SlimeBionicEntity host) {
			if (link.role() == ProstheticRole.SHOULDER) return host.physicalArm(socket.source());
			if (link.role() != ProstheticRole.ELBOW) return null;
			var upper = articulatedParent();
			return upper == null ? organicArm : host.physicalArm(upper.socket.source());
		}

		double reachFrom(Vec3 origin) {
			double reach = 0;
			var cursor = link;
			while (cursor.parent() != null) {
				cursor = cursor.parent();
				reach += cursor.direction().length();
			}
			return Math.min(8, reach + ProstheticPhysics.reach(link.joint())) + origin.distanceTo(cursor.socket().contact());
		}

		boolean connected() {
			return link != null && link.bound();
		}

		boolean drivenBy(@Nullable SlimeBionicEntity host) {
			if (host == null || link == null || !link.matches(host)) return false;
			var mount = host.mountedSocket(socket.donor());
			return mount != null && mount.source() == socket.source() && mount.jointId().equals(link.jointId());
		}

		void clear() {
			if (connected()) link.joint().setOutputSignal(0);
			link = null;
		}

		JointProgram.Phase phase(SlimeBionicEntity host) {
			if (host.getAttackActionTick() <= 0) return JointProgram.Phase.NONE;
			var selected = arm(host);
			if (selected == null || selected != host.selectedAttackArm())
				return JointProgram.Phase.NONE;
			int elapsed = host.getAttackActionDuration() - host.getAttackActionTick();
			int start = host.getAttackActionContactStartTick();
			if (elapsed < start) return JointProgram.Phase.WINDUP;
			return SlimeBionicCombat.isContactTick(elapsed, start) ? JointProgram.Phase.STRIKE : JointProgram.Phase.RECOVERY;
		}

		/** Sample the shared motion library with this machine's own axis, side and slot.
		 * No parent animation is composed here. The parent rigid body already carries it. */
		private SurgicalCubeRotation motion(SlimeBionicEntity host, JointPose pose, @Nullable ResolvedLimb tissue,
			@Nullable GaitChannel walk) {
			var role = link.role();
			if (role == ProstheticRole.ATTACH) return SurgicalCubeRotation.IDENTITY;
			var ctx = pose.context();
			Rotation delta;
			if (role == ProstheticRole.NECK) {
				delta = pose.sampled().rotation(Bone.HEAD);
			} else if (role == ProstheticRole.HIP || role == ProstheticRole.KNEE) {
				boolean knee = role == ProstheticRole.KNEE;
				var style = walk == null ? LegStyle.HUMANOID : walk.style();
				boolean side = walk == null ? left : walk.left();
				float offset = walk == null ? (side ? Mth.PI : 0) : walk.phase();
				delta = SlimeBionicAnimations.sampleLeg(ctx, knee, style, side, offset, true);
				if (style == LegStyle.SPIDER && ctx.swimAmount() <= 0) {
					if (!knee) return SlimeBionicAnimator.BODY_SPACE.spiderReframe(link.direction(), side, delta.z(), delta.y());
					// A one-axis knee bends only in its installed flexion plane.
					delta = new Rotation(Math.abs(delta.z()), 0, 0);
				}
			} else {
				boolean elbow = role == ProstheticRole.ELBOW;
				var shoulder = elbow ? articulatedParent() : this;
				var nativeChannel = shoulder == null && tissue != null ? tissue.arm() : null;
				boolean side = nativeChannel != null ? nativeChannel.left()
					: shoulder == null ? left : host.physicalArmLeft(shoulder.socket.source());
				int slot = nativeChannel != null ? nativeChannel.slot()
					: SlimeBionicEntity.physicalArmSlot(shoulder == null ? socket.source() : shoulder.socket.source());
				float phase = nativeChannel != null ? nativeChannel.phase() : side ? 0 : Mth.PI;
				var bone = elbow ? (side ? Bone.LEFT_ELBOW : Bone.RIGHT_ELBOW)
					: (side ? Bone.LEFT_SHOULDER : Bone.RIGHT_SHOULDER);
				delta = SlimeBionicAnimations.sampleArm(ctx, pose.sampled().rotation(bone),
					elbow, side, slot, phase, false);
			}
			return SlimeBionicAnimator.BODY_SPACE.reframe(alignment, delta.z(), delta.y(), delta.x());
		}

		Target target(SlimeBionicEntity host, JointPose pose, @Nullable ResolvedLimb tissue) {
			var walk = gait;
			if (link.role() == ProstheticRole.KNEE) {
				var upper = articulatedParent();
				walk = upper != null ? upper.gait : tissue == null ? null : tissue.gait();
			}
			var nativeRotation = motion(host, pose, tissue, walk);
			var type = link.role().type();
			var joint = link.joint();
			var telemetry = ProstheticPhysics.telemetry(joint);
			var output = joint.drive(type, telemetry, () -> {
				var angles = new Quaterniond(nativeRotation.x(), nativeRotation.y(), nativeRotation.z(), nativeRotation.w())
					.getEulerAnglesZYX(new Vector3d());
				return new JointProgram.Input(type,
					host.walkAnimation.speed() > 0.03f || host.getDeltaMovement().horizontalDistanceSqr() > 0.0004,
					host.onGround() || host.hasProstheticSupport(), host.getTarget() != null, host.hurtTime > 0,
					phase(host), joint.inputSignal(), host.level().getGameTime(),
					Math.toDegrees(angles.x), Math.toDegrees(angles.y), Math.toDegrees(angles.z), telemetry);
			});
			var target = output == JointProgram.NATIVE ? nativeRotation : desired(socket, nativeRotation, output);
			return new Target(link, target, output, stance(host, walk));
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
		var local = BionicPoseSolver.conjugate(socket.basis(), adjust);
		return local.then(blend(nativeRotation, output.blend()));
	}

	private static SurgicalCubeRotation blend(SurgicalCubeRotation rotation, double weight) {
		if (weight >= 1 || rotation.isIdentity()) return rotation;
		if (weight <= 0) return SurgicalCubeRotation.IDENTITY;
		Quaterniond q = new Quaterniond().slerp(new Quaterniond(rotation.x(), rotation.y(), rotation.z(), rotation.w()), weight);
		return new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
	}
}
