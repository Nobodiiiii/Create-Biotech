package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashMap;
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
		var old = world.hosts.get(host);
		if (old != null && old.matches(plan, links)) {
			old.follow();
			return;
		}
		world.release(old);
		var machines = new HashMap<Link, ServerSubLevel>();
		for (Link link : links) {
			var joint = link.joint();
			if (joint.isRemoved() || joint.getLevel() != level || !host.getUUID().equals(joint.hostId())
				|| !link.socket().donor().equals(joint.bindingId())
				|| !(SubLevelCompat.getContaining(level, joint.getBlockPos()) instanceof ServerSubLevel plot)
				|| !SableSkeleton.usable(plot) || world.owners.containsKey(plot) || machines.containsValue(plot)
				|| SableCompanion.INSTANCE.getVehicleSubLevel(host) == plot) return;
			machines.put(link, plot);
		}
		if (machines.isEmpty()) return;
		var skeleton = new SableSkeleton(system, host, plan, machines);
		try {
			if (!skeleton.create()) {
				skeleton.close();
				return;
			}
		} catch (IllegalArgumentException | IllegalStateException ex) {
			skeleton.close();
			LogUtils.getLogger().warn("Could not attach physical skeleton for {}", host.getUUID(), ex);
			return;
		}
		world.hosts.put(host, skeleton);
		machines.forEach((link, plot) -> {
			world.owners.put(plot, skeleton);
			world.joints.put(link.joint(), skeleton);
		});
		skeleton.follow();
	}

	static void stop(ServerLevel level, SlimeBionicEntity host) {
		var world = LEVELS.get(level);
		if (world != null) world.release(world.hosts.get(host));
	}

	static void stop(ServerLevel level, ProstheticJointBlockEntity joint) {
		var world = LEVELS.get(level);
		if (world != null) world.release(world.joints.get(joint));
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
		for (var skeleton : world.hosts.values())
			if (skeleton.valid()) skeleton.before(dt);
	}

	private static void after(SubLevelPhysicsSystem system, double dt) {
		var world = LEVELS.get(system.getLevel());
		if (world == null || !(dt > 0 && dt <= 0.05)) return;
		for (var skeleton : world.hosts.values())
			if (skeleton.valid()) skeleton.after(dt);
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
