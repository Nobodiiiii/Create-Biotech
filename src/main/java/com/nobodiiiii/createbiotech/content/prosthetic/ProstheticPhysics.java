package com.nobodiiiii.createbiotech.content.prosthetic;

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

	/** Target of the connector's contact face and orientation of the plot in world coordinates. */
	public static boolean drive(SlimeBionicEntity host, ProstheticJointBlockEntity joint, Vec3 worldAnchor,
		SurgicalCubeRotation worldRotation, double power) {
		if (!enabled || !(joint.getLevel() instanceof ServerLevel level)) return false;
		if (host.level() != level || !host.isAlive() || joint.isRemoved() || !Double.isFinite(power)
			|| !Double.isFinite(worldAnchor.lengthSqr())) {
			stop(joint);
			return false;
		}
		return SableProstheticPhysics.drive(level, host, joint, worldAnchor, worldRotation, Math.clamp(power, 0.0, 2.0));
	}

	public static void collectReaction(SlimeBionicEntity host, ProstheticJointBlockEntity joint, ProstheticReaction result) {
		if (enabled && joint.getLevel() instanceof ServerLevel level)
			SableProstheticPhysics.collectReaction(level, host, joint, result);
	}

	public static void stop(ProstheticJointBlockEntity joint) {
		if (enabled && joint.getLevel() instanceof ServerLevel level)
			SableProstheticPhysics.stop(level, joint);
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
