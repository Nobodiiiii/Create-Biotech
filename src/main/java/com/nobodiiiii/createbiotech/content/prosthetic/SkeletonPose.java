package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;
import org.joml.Quaterniond;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.BionicRiding;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.animation.ProstheticRig;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/**
 * One measured physics frame. Each bone maps points from the assembly's upright zero-yaw
 * rest space straight to world space. Index zero is the torso, limb i uses i + 1.
 */
public record SkeletonPose(List<Bone> bones) {
	public SkeletonPose {
		bones = List.copyOf(bones);
		if (bones.isEmpty() || bones.size() > SkeletonPlan.MAX_BODIES)
			throw new IllegalArgumentException("Invalid physical skeleton size");
	}

	public record Bone(SurgicalCubeRotation rotation, Vec3 translation) {
		public Bone {
			Objects.requireNonNull(rotation);
			if (!Double.isFinite(translation.lengthSqr()))
				throw new IllegalArgumentException("Invalid skeleton translation");
		}

		public Vec3 apply(Vec3 rest) { return rotation.rotate(rest).add(translation); }
		public Vec3 inverse(Vec3 world) { return BionicRiding.inverse(rotation).rotate(world.subtract(translation)); }

		/** Keep the installed socket frame, placing its pad on the parent's anchor. */
		public static Bone atContact(SkeletonPlan.Socket socket, SurgicalCubeRotation parentRotation, Vec3 anchor) {
			return new Bone(parentRotation, anchor.subtract(parentRotation.rotate(socket.contact())));
		}

		/** The simulated centre follows a straight segment. Interpolating the translation
		 * of a remote rest origin directly would make a long limb orbit the wrong point. */
		private Bone interpolate(Bone next, Vec3 center, double fraction, boolean render) {
			var q = new Quaterniond(rotation.x(), rotation.y(), rotation.z(), rotation.w());
			var b = next.rotation;
			var target = new Quaterniond(b.x(), b.y(), b.z(), b.w());
			if (render) q.slerp(target, fraction);
			else q.nlerp(target, fraction);
			var result = new SurgicalCubeRotation(q.x, q.y, q.z, q.w);
			return new Bone(result, apply(center).lerp(next.apply(center), fraction).subtract(result.rotate(center)));
		}
	}

	public Bone root() { return bones.getFirst(); }
	public Bone bone(int index) { return bones.get(index); }
	public Bone carrier(SlimeBionicEntity host, CombinationMember member) {
		int index = host.skeletonHistory.layout().boneIndex(member);
		return index >= 0 && index < bones.size() ? bone(index) : root();
	}

	/** Called once in the final post-solve callback, before Sable publishes this tick. */
	public void publish(SlimeBionicEntity host) {
		if (!(host.level() instanceof ServerLevel level) || !host.isAddedToLevel() || !host.isAlive()) return;
		var history = host.skeletonHistory;
		var plan = host.skeletonPlan();
		if (plan == null || host.getAssembly() == null) return;
		if (history.layout == null || history.layout.plan != plan)
			history.layout = new Layout(host.getAssembly(), plan);
		history.current = this;
		var watching = level.getChunkSource().chunkMap.getPlayersWatching(host);
		if (watching.isEmpty()) return;
		int tick = SkeletonClock.track(level, watching);
		var packet = new SkeletonPosePacket(host.getId(), host.getUUID(), tick, this);
		for (var player : watching) CBPackets.sendToPlayer(packet, player);
	}

	/** Removal, disassembly and replacement never carry the old rigid transforms forward. */
	public static void clear(SlimeBionicEntity host) {
		var history = host.skeletonHistory;
		boolean active = history.current != null;
		history.current = null;
		history.layout = null;
		history.client = null;
		if (active && host.level() instanceof ServerLevel && host.isAddedToLevel())
			CBPackets.sendToTrackingEntity(new SkeletonPosePacket(host.getId(), host.getUUID(), 0, null), host);
	}

	public static @Nullable SkeletonPose current(SlimeBionicEntity host) {
		var history = host.skeletonHistory;
		return history != null && history.current != null && history.layout != null && history.layout.assembly == host.getAssembly()
			? history.current : null;
	}

	public static @Nullable SkeletonPose sample(SlimeBionicEntity host, float partialTick) {
		var history = host.skeletonHistory;
		var current = current(host);
		return current == null || history.client == null ? current
			: history.client.render(current, partialTick, history.layout());
	}

	/** Retain vanilla packet tracking, but sample the actual physical position for display,
	 * passenger placement and picking after the normal client entity tick has run. */
	public static void followClient(SlimeBionicEntity host) {
		var history = host.skeletonHistory;
		var client = history.client;
		if (client == null || !host.level().isClientSide) return;
		if (host.tickCount - client.received > 10 || !host.isAlive() || history.layout == null
			|| history.layout.assembly != host.getAssembly()) {
			clear(host);
			return;
		}
		history.current = client.advance(host, history.layout);
		Vec3 previous = client.previous.root().translation();
		host.xOld = host.xo = previous.x;
		host.yOld = host.yo = previous.y;
		host.zOld = host.zo = previous.z;
		host.setPos(history.current.root().translation());
	}

	static void receive(SlimeBionicEntity host, int tick, @Nullable SkeletonPose pose) {
		if (pose == null) {
			clear(host);
			return;
		}
		if (!ModList.get().isLoaded("sable") || host.getAssembly() == null) return;
		var history = host.skeletonHistory;
		if (history.layout == null || history.layout.assembly != host.getAssembly()
			|| history.client == null || history.client.latest().bones.size() != pose.bones.size()) {
			clear(host);
			var rig = ProstheticRig.create(host.getAssembly());
			if (rig == null) return;
			history.layout = new Layout(host.getAssembly(), rig.plan());
			history.client = new Timeline();
		}
		history.client.accept(host.tickCount, tick, pose);
	}

	/** Empty on ordinary creatures. The plan and membership map are frozen per assembly. */
	public static final class History {
		@Nullable private SkeletonPose current;
		@Nullable private Layout layout;
		@Nullable private Timeline client;

		/** Available for the lifetime of a published pose. */
		public Layout layout() { return Objects.requireNonNull(layout); }
	}

	public static final class Layout {
		private final SurgicalAssembly assembly;
		private final SkeletonPlan plan;
		private final Map<CombinationMember, Integer> indices;
		private final Map<Integer, SkeletonPlan.Socket> socketsBySource = new HashMap<>();
		private final int[] fixedTo = new int[SkeletonPlan.MAX_BODIES];
		private final Vec3[] centers = new Vec3[SkeletonPlan.MAX_BODIES];
		private final AABB[] bounds = new AABB[SkeletonPlan.MAX_BODIES];
		private final int[] chains = new int[SkeletonPlan.MAX_BODIES];
		private final AABB[] parts = new AABB[SurgicalAssembly.MAX_HITBOX_LIMBS + 1];
		@Nullable private SkeletonPose measured;
		private AABB overall;

		private Layout(SurgicalAssembly assembly, SkeletonPlan plan) {
			this.assembly = assembly;
			this.plan = plan;
			indices = plan.limbIndices();
			java.util.Arrays.fill(fixedTo, -1);
			java.util.Arrays.fill(centers, Vec3.ZERO);
			// Multipart slots use primary-chain order, while the measured transforms have
			// separate indices for upper/lower bones. Fold a child into its parent's slot.
			int next = 1;
			for (var limb : assembly.effectiveLimbs()) {
				if (!limb.type().primary()) continue;
				int i = boneIndex(new CombinationMember(limb.childSource(), limb.childCube()));
				if (i > 0 && next < parts.length) chains[i] = next;
				next++;
			}
			for (var body : plan.bodies()) {
				int i = body.limbIndex() + 1;
				centers[i] = body.bounds().getCenter();
				bounds[i] = body.bounds();
				if (body.parent() > 0)
					chains[i] = chains[plan.bodies().get(body.parent()).limbIndex() + 1];
			}
			for (var socket : plan.sockets()) {
				socketsBySource.put(socket.source(), socket);
				int i = socket.limbIndex() + 1;
				int carrier = plan.bodies().get(socket.parent()).limbIndex() + 1;
				chains[i] = chains[carrier];
				if (socket.parentSource() < 0) fixedTo[i] = carrier;
				else centers[i] = socket.contact();
				// Keep separate picking bounds even when the socket shares its carrier's pose.
				var cube = assembly.attackGeometry().carrierCubes().get(new CombinationMember(socket.source(), 0));
				if (cube == null) continue;
				for (var point : cube)
					bounds[i] = bounds[i] == null ? new AABB(point, point) : bounds[i].minmax(new AABB(point, point));
			}
		}

		public SkeletonPlan plan() { return plan; }
		public @Nullable SkeletonPlan.Socket socket(int source) { return socketsBySource.get(source); }
		public int boneIndex(CombinationMember member) { return indices.getOrDefault(member, -1) + 1; }

		/** Negative index requests the entire visual envelope. Remeasure only once per
		 * physics snapshot, even when culling and multipart picking both need it. */
		public @Nullable AABB worldBounds(SkeletonPose pose, int part) {
			if (measured != pose) {
				measured = pose;
				java.util.Arrays.fill(parts, null);
				overall = null;
				for (int i = 0; i < pose.bones.size(); i++) {
					if (bounds[i] == null) continue;
					var bone = pose.bone(i);
					var world = BionicRiding.rotateBounds(bounds[i], Vec3.ZERO, bone.rotation()).move(bone.translation());
					int slot = chains[i];
					parts[slot] = parts[slot] == null ? world : parts[slot].minmax(world);
					overall = overall == null ? world : overall.minmax(world);
				}
			}
			return part < 0 ? overall : part < parts.length ? parts[part] : null;
		}

		private SkeletonPose interpolate(SkeletonPose a, SkeletonPose b, double fraction, boolean render) {
			if (fraction == 0 || a == b) return a;
			if (fraction == 1) return b;
			List<Bone> result = new ArrayList<>(a.bones.size());
			// Socket slots follow all native bones. Reuse the already interpolated
			// carrier so that an off-centre pad traces its arc instead of a chord.
			for (int i = 0; i < a.bones.size(); i++)
				result.add(fixedTo[i] >= 0 ? result.get(fixedTo[i])
					: a.bone(i).interpolate(b.bone(i), centers[i], fraction, render));
			return new SkeletonPose(result);
		}
	}

	private record Snapshot(int tick, SkeletonPose pose) {}

	/** Mirrors SubLevelSnapshotInterpolator at game ticks, then ClientSubLevel.renderPose at
	 * frame time. Both network and render interpolation happen around the body's centre. */
	private static final class Timeline {
		private final ArrayDeque<Snapshot> frames = new ArrayDeque<>();
		private int received;
		private SkeletonPose previous;
		@Nullable private SkeletonPose rendered;
		private float partial;

		private SkeletonPose latest() { return frames.getLast().pose; }

		void accept(int age, int tick, SkeletonPose pose) {
			if (!frames.isEmpty() && tick <= frames.getLast().tick) return;
			received = age;
			frames.addLast(new Snapshot(tick, pose));
			// Sable's configurable interpolation delay is at most 100 ticks.
			if (frames.size() > 108) frames.removeFirst();
		}

		SkeletonPose advance(SlimeBionicEntity host, Layout layout) {
			double pointer = SkeletonClock.Client.pointer(host.level(), frames.getLast().tick);
			while (frames.size() > 2 && frames.getFirst().tick < pointer - 6)
				frames.removeFirst();
			rendered = null;
			var current = host.skeletonHistory.current;
			previous = current == null ? at(pointer - 1, layout) : current;
			return at(pointer, layout);
		}

		private SkeletonPose at(double tick, Layout layout) {
			Snapshot before = null, earlier = null;
			for (var frame : frames) {
				if (frame.tick >= tick) {
					if (before == null) return frame.pose;
					return layout.interpolate(before.pose, frame.pose, (tick - before.tick) / (frame.tick - before.tick), false);
				}
				earlier = before;
				before = frame;
			}
			if (earlier == null) return latest();
			// When packets arrive late Sable extrapolates at most one tick.
			double fraction = Math.min(1.0, tick - before.tick) / (before.tick - earlier.tick);
			return layout.interpolate(earlier.pose, before.pose, 1 + fraction, false);
		}

		SkeletonPose render(SkeletonPose current, float pt, Layout layout) {
			if (rendered == null || pt != partial) {
				partial = pt;
				rendered = layout.interpolate(previous, current, pt, true);
			}
			return rendered;
		}
	}
}
