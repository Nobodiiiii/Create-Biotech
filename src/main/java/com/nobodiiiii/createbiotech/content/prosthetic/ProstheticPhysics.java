package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.List;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;

/** The block, its editor and existing saved creatures must also load without Sable. */
public final class ProstheticPhysics {
	private static boolean enabled;

	private ProstheticPhysics() {}

	public static void register() {
		if (!enabled && ModList.get().isLoaded("sable")) {
			SableProstheticPhysics.register();
			enabled = true;
		}
	}

	/** The server alone can acquire machines. An empty live set means completely vanilla movement. */
	public static void bind(SlimeBionicEntity host, SkeletonPlan plan, List<SkeletonPlan.Link> links) {
		if (enabled && host.level() instanceof ServerLevel level)
			SableProstheticPhysics.bind(level, host, plan, links);
	}

	public static void command(SlimeBionicEntity host, SurgicalCubeRotation torso,
		List<SkeletonPlan.Motor> motors, List<SkeletonPlan.Target> targets) {
		if (enabled && host.level() instanceof ServerLevel level)
			SableProstheticPhysics.command(level, host, torso, motors, targets);
	}

	public static void move(SlimeBionicEntity host, Vec3 intent, boolean flying, boolean swimming) {
		if (enabled && host.level() instanceof ServerLevel level)
			SableProstheticPhysics.move(level, host, intent, flying, swimming);
	}

	public static boolean paused(SlimeBionicEntity host) {
		return enabled && host.level() instanceof ServerLevel level && SableProstheticPhysics.paused(level);
	}

	public static JointTelemetry telemetry(ProstheticJointBlockEntity joint) {
		return enabled && joint.getLevel() instanceof ServerLevel level
			? SableProstheticPhysics.telemetry(level, joint) : JointTelemetry.EMPTY;
	}

	public static void stop(SlimeBionicEntity host) {
		if (enabled && host.level() instanceof ServerLevel level)
			SableProstheticPhysics.stop(level, host);
	}

	public static void stop(ProstheticJointBlockEntity joint) {
		if (enabled && joint.getLevel() instanceof ServerLevel level)
			SableProstheticPhysics.stop(level, joint);
	}

	/** Distal point of the actual machine, independent of its current world rotation. */
	public static Vec3 tip(ProstheticJointBlockEntity joint) {
		return enabled && joint.getLevel() instanceof ServerLevel level
			? SableProstheticPhysics.tip(level, joint) : joint.localAnchor();
	}

	/** Additional reach from the tissue contact point, in blocks. */
	public static double reach(ProstheticJointBlockEntity joint) {
		return enabled && joint.getLevel() instanceof ServerLevel level
			? SableProstheticPhysics.reach(level, joint) : 0;
	}

	public static boolean hits(ProstheticJointBlockEntity joint, AABB target) {
		return enabled && joint.getLevel() instanceof ServerLevel level
			&& SableProstheticPhysics.hits(level, joint, target);
	}

	/** Melee line-of-sight rays must still hit terrain and other creatures' machinery. */
	public static ClipContext attackRay(SlimeBionicEntity host, ClipContext ray) {
		if (enabled && host.level() instanceof ServerLevel level)
			SableProstheticPhysics.excludeOwnParts(level, host, ray);
		return ray;
	}
}
