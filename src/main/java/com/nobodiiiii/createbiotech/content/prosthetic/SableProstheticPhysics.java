package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;

import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan.Link;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.companion.SableCompanion;
import dev.ryanhcode.sable.companion.math.BoundingBox3ic;
import dev.ryanhcode.sable.mixinterface.clip_overwrite.ClipContextExtension;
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

/** All live native handles are owned by one server level and one verified creature. */
public final class SableProstheticPhysics {
	static final double MAX_REACH = 8;
	private static final Map<ServerLevel, World> LEVELS = new IdentityHashMap<>();

	private static final class World {
		final Map<SlimeBionicEntity, SableSkeleton> hosts = new IdentityHashMap<>();
		final Map<ServerSubLevel, SableSkeleton> owners = new IdentityHashMap<>();
		final Map<ProstheticJointBlockEntity, SableSkeleton> joints = new IdentityHashMap<>();

		void detach(SableSkeleton skeleton, Link link) {
			if (link == null) return;
			if (!skeleton.machines.containsKey(link)) return;
			// Children hold a native constraint on this exact plot. Remove them first.
			for (var child : List.copyOf(skeleton.machines.keySet()))
				if (child.parent() == link) detach(skeleton, child);
			owners.remove(skeleton.machines.get(link), skeleton);
			joints.remove(link.joint(), skeleton);
			skeleton.detach(link);
		}

		// A native body may be replaced in the middle of a game tick. Never pass its
		// old handle to Rapier, even when the plot UUID itself has not changed.
		void prune(SableSkeleton skeleton) {
			List<Link> stale = null;
			for (var link : skeleton.machines.keySet()) {
				if (skeleton.intact(link)) continue;
				if (stale == null) stale = new ArrayList<>();
				stale.add(link);
			}
			if (stale != null)
				for (var link : stale) detach(skeleton, link);
		}

		void release(SableSkeleton skeleton) {
			if (skeleton == null || !hosts.remove(skeleton.host, skeleton)) return;
			skeleton.machines.forEach((link, plot) -> {
				owners.remove(plot, skeleton);
				joints.remove(link.joint(), skeleton);
			});
			skeleton.close();
		}
	}

	private SableProstheticPhysics() {}

	static void register() {
		SableEventPlatform.INSTANCE.onPhysicsTick(SableProstheticPhysics::before);
		SableEventPlatform.INSTANCE.onPostPhysicsTick(SableProstheticPhysics::after);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::endTick);
		NeoForge.EVENT_BUS.addListener(SableProstheticPhysics::unload);
	}

	static void bind(ServerLevel level, SlimeBionicEntity host, SkeletonPlan plan, List<Link> links) {
		if (links.isEmpty() || !host.isAlive() || host.isPassenger() || host.isBlockAttached() || !host.isAddedToLevel()) {
			stop(level, host);
			return;
		}
		var system = SubLevelPhysicsSystem.get(level);
		if (system == null || system.getPipeline() instanceof dev.ryanhcode.sable.physics.impl.none.StaticPhysicsPipeline) {
			stop(level, host);
			return;
		}
		var world = LEVELS.computeIfAbsent(level, ignored -> new World());
		var skeleton = world.hosts.get(host);
		if (skeleton != null && (skeleton.plan != plan || !skeleton.valid())) {
			world.release(skeleton);
			skeleton = null;
		}
		if (skeleton != null) {
			world.prune(skeleton);
			// Link instances are retained by their individual socket until its block
			// entity, ID or facing changes. A list index is never a joint identity.
			if (skeleton.requested != links) {
				for (var old : List.copyOf(skeleton.machines.keySet())) {
					if (links.stream().noneMatch(current -> current == old)) world.detach(skeleton, old);
				}
			}
		}
		for (Link link : links) {
			if (skeleton != null && skeleton.machines.containsKey(link)) continue;
			if (link.parent() != null && (skeleton == null || !skeleton.machines.containsKey(link.parent()))) continue;
			var joint = link.joint();
			if (!link.matches(host) || world.joints.containsKey(joint)
				|| !(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel plot)
				|| !SableSkeleton.usable(plot) || world.owners.containsKey(plot)
				|| SableCompanion.INSTANCE.getVehicleSubLevel(host) == plot) continue;
			if (skeleton == null) {
				skeleton = new SableSkeleton(system, host, plan);
				try {
					if (!skeleton.create()) {
						skeleton.close();
						return;
					}
				} catch (IllegalArgumentException | IllegalStateException ex) {
					skeleton.close();
					LogUtils.getLogger().warn("Could not create physical skeleton for {}", host.getUUID(), ex);
					return;
				}
				world.hosts.put(host, skeleton);
			}
			try {
				skeleton.attach(link, plot);
				world.owners.put(plot, skeleton);
				world.joints.put(joint, skeleton);
			} catch (IllegalArgumentException | IllegalStateException ex) {
				LogUtils.getLogger().warn("Could not attach prosthetic joint {} to {}", link.jointId(), host.getUUID(), ex);
			}
		}
		if (skeleton == null) return;
		skeleton.requested = links;
		if (skeleton.machines.isEmpty()) world.release(skeleton);
		else skeleton.follow();
	}

	static void stop(ServerLevel level, SlimeBionicEntity host) {
		var world = LEVELS.get(level);
		if (world != null) world.release(world.hosts.get(host));
	}

	static void stop(ServerLevel level, ProstheticJointBlockEntity joint) {
		var world = LEVELS.get(level);
		var skeleton = world == null ? null : world.joints.get(joint);
		if (skeleton != null) world.detach(skeleton, skeleton.linkOf(joint));
	}

	static void command(ServerLevel level, SlimeBionicEntity host, SurgicalCubeRotation torso,
		List<SkeletonPlan.Motor> motors, List<SkeletonPlan.Target> targets) {
		var world = LEVELS.get(level);
		var skeleton = world == null ? null : world.hosts.get(host);
		if (skeleton != null) skeleton.command(torso, motors, targets);
	}

	static void move(ServerLevel level, SlimeBionicEntity host, Vec3 intent, boolean flying, boolean swimming) {
		var world = LEVELS.get(level);
		var skeleton = world == null ? null : world.hosts.get(host);
		if (skeleton != null) skeleton.move(intent, flying, swimming);
	}

	static boolean paused(ServerLevel level) {
		var system = SubLevelPhysicsSystem.get(level);
		return system != null && system.getPaused();
	}

	static JointTelemetry telemetry(ServerLevel level, ProstheticJointBlockEntity joint) {
		var world = LEVELS.get(level);
		var skeleton = world == null ? null : world.joints.get(joint);
		return skeleton == null ? JointTelemetry.EMPTY : skeleton.telemetry(joint);
	}

	private static void before(SubLevelPhysicsSystem system, double dt) {
		var world = LEVELS.get(system.getLevel());
		if (world == null || !(dt > 0 && dt <= 0.05)) return;
		for (var skeleton : world.hosts.values()) {
			if (!skeleton.valid()) continue;
			world.prune(skeleton);
			if (!skeleton.machines.isEmpty()) skeleton.before(dt);
		}
	}

	private static void after(SubLevelPhysicsSystem system, double dt) {
		var world = LEVELS.get(system.getLevel());
		if (world == null || !(dt > 0 && dt <= 0.05)) return;
		for (var skeleton : world.hosts.values()) {
			if (!skeleton.valid()) continue;
			world.prune(skeleton);
			if (!skeleton.machines.isEmpty()) skeleton.after(dt);
		}
	}

	/** Each manifold repeats the pair force. Only the strongest sample is used for
	 * sensors. The native constraint already carries the entire reaction, including friction. */
	public static void contacts(ServerLevel level, Int2ObjectMap<ServerSubLevel> bodies, double[] collisions) {
		var world = LEVELS.get(level);
		if (world == null) return;
		for (int i = 0; i + 14 < collisions.length; i += 15) {
			if (!(collisions[i + 2] > 0)) continue;
			var first = bodies.get((int) collisions[i]);
			var second = bodies.get((int) collisions[i + 1]);
			var a = world.owners.get(first);
			var b = world.owners.get(second);
			if (a == b) continue;
			if (a != null) a.contact(first, second, collisions, i + 3, collisions[i + 2]);
			if (b != null) b.contact(second, first, collisions, i + 6, collisions[i + 2]);
		}
	}

	private static void endTick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		var world = LEVELS.get(level);
		if (world == null) return;
		// A moved block is replaced at the next prepare. Only release stale hosts here.
		for (var skeleton : List.copyOf(world.hosts.values()))
			if (!skeleton.valid()) world.release(skeleton);
		if (world.hosts.isEmpty()) LEVELS.remove(level);
	}

	private static void unload(LevelEvent.Unload event) {
		if (!(event.getLevel() instanceof ServerLevel level)) return;
		// ServerSubLevelContainer.close disposes the entire native scene. Unload
		// event ordering varies across loaders; never dereference a disposed handle.
		LEVELS.remove(level);
	}

	/** Project the anchor-to-mass direction to the far face of the plot. A vertical
	 * shaft therefore keeps its true length, even with a laterally offset table socket. */
	static Vec3 tip(ServerLevel level, ProstheticJointBlockEntity joint) {
		var pad = joint.localAnchor();
		if (!(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel plot)
			|| !SableSkeleton.usable(plot)) return pad;
		var center = plot.getMassTracker().getCenterOfMass();
		var delta = new Vec3(center.x(), center.y(), center.z()).subtract(pad);
		if (delta.lengthSqr() < 1e-8) delta = Vec3.atLowerCornerOf(joint.getBlockState()
			.getValue(ProstheticJointBlock.FACING).getOpposite().getNormal());
		BoundingBox3ic b = plot.getPlot().getBoundingBox();
		double scale = Math.min(extent(pad.x, delta.x, b.minX(), b.maxX()),
			Math.min(extent(pad.y, delta.y, b.minY(), b.maxY()), extent(pad.z, delta.z, b.minZ(), b.maxZ())));
		return Double.isFinite(scale) && scale > 0 ? pad.add(delta.scale(scale)) : pad;
	}

	private static double extent(double origin, double direction, int min, int max) {
		if (Math.abs(direction) < 1e-8) return Double.POSITIVE_INFINITY;
		return ((direction > 0 ? max + 1.0 : min) - origin) / direction;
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
		var world = LEVELS.get(level);
		var skeleton = world == null ? null : world.joints.get(joint);
		return skeleton != null && skeleton.valid() && skeleton.hits(joint, target);
	}

	static void excludeOwnParts(ServerLevel level, SlimeBionicEntity host, ClipContext ray) {
		var world = LEVELS.get(level);
		if (world == null || !(ray instanceof ClipContextExtension extension)) return;
		var skeleton = world.hosts.get(host);
		if (skeleton == null) return;
		var previous = extension.sable$getSubLevelIgnoring();
		extension.sable$setSubLevelIgnoring(body -> world.owners.get(body) == skeleton
			|| previous != null && previous.test(body));
	}
}
