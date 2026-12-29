package com.nobodiiiii.createbiotech.entity;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.nobodiiiii.createbiotech.api.bionic.BionicStat;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts.Mount;
import com.nobodiiiii.createbiotech.content.surgery.stats.BionicStats;
import org.jetbrains.annotations.Nullable;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalGait;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.entity.ai.SlimeBionicMoveControl;
import com.nobodiiiii.createbiotech.entity.trait.BionicTrait;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;

/** BionicLocomotionPolicy algorithms over the canonical SlimeBionicEntity state. */
final class BionicLocomotionPolicy {
	private BionicLocomotionPolicy() {}

	static boolean hasFlightLocomotion(SlimeBionicEntity operationOwner) {
		return !operationOwner.devourGroundAttack && !operationOwner.isSwimming() && (operationOwner.getBionicTraits().has(BionicTrait.WINGLESS_FLIGHT) || operationOwner.getBionicTraits().has(BionicTrait.WING_FLIGHT));
	}

	static boolean prefersLowFlight(SlimeBionicEntity bionic) {
		return getLocomotionLegCount(bionic) == 0 && hasFlightLocomotion(bionic);
	}

	/** Aquatic speed has its own baseline; land movement retains the anatomical gait calibration. */
	static void refreshMovementSpeed(SlimeBionicEntity operationOwner) {
		if (operationOwner.level().isClientSide)
			return;
		double speed = operationOwner.organSwimEnabled ? BionicStats.evaluate(
			BionicStat.SWIMMING_SPEED, operationOwner.level(), java.util.Map.of())
			: operationOwner.baseGroundSpeed();
		var movement = operationOwner.getAttribute(Attributes.MOVEMENT_SPEED);
		if (movement != null && movement.getBaseValue() != speed)
			movement.setBaseValue(speed);
	}

	static void refreshFlyingSpeed(SlimeBionicEntity operationOwner, @Nullable SurgicalAssembly assembly, BionicTraitSet traits) {
		if (operationOwner.level().isClientSide)
			return;
		double speed = assembly == null ? 0.0d : SurgicalGait.flyingSpeed(traits.flightVolumeRatio(assembly), operationOwner.level());
		var flying = operationOwner.getAttribute(Attributes.FLYING_SPEED);
		if (flying != null && flying.getBaseValue() != speed)
			flying.setBaseValue(speed);
	}

	/**
	 * Water touching the outer hitbox is not a stable medium for a large assembled body. Keep the
	 * controller selected by the path's next node while crossing the shoreline, and require a
	 * meaningful water depth before returning to land locomotion.
	 */
	static boolean shouldUseSwimmingLocomotion(SlimeBionicEntity operationOwner, boolean aquatic) {
		if (!aquatic || !operationOwner.isAlive() || operationOwner.isPassenger())
			return false;
		if (!operationOwner.isInWaterOrBubble())
			return false;
		return BionicLocomotionPolicy.isInStableWater(operationOwner) || BionicLocomotionPolicy.pathLeadsThroughWater(operationOwner);
	}

	static @SuppressWarnings("deprecation")
	boolean isInStableWater(SlimeBionicEntity operationOwner) {
		double minimumDepth = operationOwner.organSwimEnabled ? 0.05d : 0.25d;
		return operationOwner.getFluidHeight(FluidTags.WATER) >= minimumDepth
			|| operationOwner.level().getBlockState(operationOwner.blockPosition()).is(Blocks.BUBBLE_COLUMN);
	}

	static boolean pathLeadsThroughWater(SlimeBionicEntity operationOwner) {
		Path currentPath = operationOwner.getNavigation() == null ? null : operationOwner.getNavigation().getPath();
		if (currentPath == null || currentPath.isDone())
			return false;
		PathType nextType = currentPath.getNextNode().type;
		if (nextType == PathType.WATER || nextType == PathType.WATER_BORDER)
			return true;
		BlockPos target = currentPath.getTarget();
		return target != null && operationOwner.level().getFluidState(target).is(FluidTags.WATER);
	}

	static void updateSwimming(SlimeBionicEntity operationOwner) {
		// Axolotl activity is water-based, not dependent on sprinting or submerged eyes.
		// Entity.baseTick calls this after updating fluids and before ticking the AI.
		if (!operationOwner.level().isClientSide)
			operationOwner.refreshLocomotion(operationOwner.getBionicTraits());
	}

	/** Only physical hips create new legs. A physical knee can extend one native hip,
	 * but does not grant a second foot or change any other tissue joint's role. */
	record MountedLegs(@Nullable SurgicalAssembly assembly, Map<UUID, Mount> snapshot,
		Set<CombinationMember> hips, Set<CombinationMember> nativeHips, int organicFeet,
		double length, int knees) {
		static final MountedLegs NONE = new MountedLegs(null, Map.of(), Set.of(), Set.of(), 0, 0, 0);

		static MountedLegs resolve(SurgicalAssembly body, Map<UUID, Mount> mounts) {
			var lengths = new HashMap<CombinationMember, Double>();
			var nativeHips = new HashSet<CombinationMember>();
			var knees = new HashSet<CombinationMember>();
			for (var mount : mounts.values()) {
				if (!mount.powered() || mount.type() != SurgicalLimbType.HIP) continue;
				lengths.put(new CombinationMember(mount.source(), 0), mount.direction().length());
			}
			for (var mount : mounts.values()) {
				if (!mount.powered() || mount.type() != SurgicalLimbType.KNEE) continue;
				CombinationMember hip;
				if (mount.parentSource() >= 0) {
					hip = new CombinationMember(mount.parentSource(), 0);
					if (!lengths.containsKey(hip)) continue;
				} else {
					var root = body.primaryLimbOf(mount.source(), 0);
					if (root == null || root.type() != SurgicalLimbType.HIP) continue;
					hip = new CombinationMember(root.childSource(), root.childCube());
					nativeHips.add(hip);
					lengths.putIfAbsent(hip, body.bodyBounds() == null ? 0d : (double) body.bodyBounds().legLength());
				}
				if (knees.add(hip)) lengths.merge(hip, mount.direction().length(), Double::sum);
			}
			// Old packed bounds may count socket-only legs. Count actual tissue owners
			// at the floor and subtract only the hip replaced by its own mechanical knee.
			var grounded = new HashSet<CombinationMember>();
			if (body.attackGeometry() != null) {
				var cubes = body.attackGeometry().carrierCubes();
				double floor = Double.POSITIVE_INFINITY;
				for (var entry : cubes.entrySet()) {
					if (body.sources().get(entry.getKey().source()).profile().isProsthetic()) continue;
					for (var point : entry.getValue()) floor = Math.min(floor, point.y);
				}
				for (var entry : cubes.entrySet()) {
					var key = entry.getKey();
					if (body.sources().get(key.source()).profile().isProsthetic()) continue;
					for (var point : entry.getValue()) {
						if (point.y - floor >= SurgicalGait.GROUND_CONTACT_TOLERANCE) continue;
						var root = body.primaryLimbOf(key.source(), key.cube());
						if (root != null && root.type() == SurgicalLimbType.HIP)
							grounded.add(new CombinationMember(root.childSource(), root.childCube()));
						break;
					}
				}
			}
			grounded.removeAll(nativeHips);
			double length = lengths.values().stream().mapToDouble(Double::doubleValue).average().orElse(0);
			return new MountedLegs(body, mounts, Set.copyOf(lengths.keySet()), Set.copyOf(nativeHips),
				grounded.size(), length, knees.size());
		}

		double speed(SlimeBionicEntity host) {
			var bounds = assembly.bodyBounds();
			int count = organicFeet + hips.size();
			double average = (length * hips.size() + (bounds == null ? 0 : bounds.legLength()) * organicFeet) / count;
			// Both angular amplitude and cadence scale with the request. Limit their
			// product times shaft length to keep long feet from outrunning the support shift.
			double limit = SurgicalGait.ZOMBIE_WALK_SPEED
				* Math.sqrt(SurgicalGait.ENDERMAN_LEG_LENGTH / Math.max(length, SurgicalGait.ENDERMAN_LEG_LENGTH));
			return Math.min(limit, SurgicalGait.movementSpeed(average, count,
				knees + (bounds == null ? 0 : Math.min(organicFeet, bounds.groundedKneeCount())),
				bounds == null ? 0 : bounds.legVolumeRatio(), host.level()));
		}
	}

	static int getLocomotionLegCount(SlimeBionicEntity operationOwner) {
		var legs = operationOwner.mountedLegs();
		if (legs != MountedLegs.NONE) return legs.organicFeet() + legs.hips().size();
		SurgicalAssembly assembly = operationOwner.getAssembly();
		SurgicalAssembly.BodyBounds bounds = assembly == null ? null : assembly.bodyBounds();
		return bounds == null ? 0 : bounds.groundedLegCount();
	}

	/** Whether the currently installed movement controller makes this body travel by hopping. */
	static boolean usesHopLocomotion(SlimeBionicEntity operationOwner) {
		return operationOwner.getMoveControl() instanceof SlimeBionicMoveControl
			&& operationOwner.prostheticHips().isEmpty() && getLocomotionLegCount(operationOwner) < 2;
	}
}
