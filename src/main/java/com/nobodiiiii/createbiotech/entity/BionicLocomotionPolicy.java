package com.nobodiiiii.createbiotech.entity;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

import com.nobodiiiii.createbiotech.api.bionic.BionicStat;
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

	/** Computed only when the assembly or the live set of attached machines changes. */
	record MountedLegs(@Nullable SurgicalAssembly assembly, Set<UUID> donors, Set<CombinationMember> hips,
		int organicFeet) {
		static final MountedLegs NONE = new MountedLegs(null, Set.of(), Set.of(), 0);

		static MountedLegs resolve(SurgicalAssembly body, Set<UUID> donors) {
			Set<CombinationMember> hips = new HashSet<>();
			for (int i = 0; i < body.sources().size(); i++) {
				var source = body.sources().get(i);
				if (!source.profile().isProsthetic() || !donors.contains(source.donorId())) continue;
				// A knee and its hip share one leg, even if each carries a separate machine.
				var root = body.primaryLimbOf(i, 0);
				if (root != null && root.type() == SurgicalLimbType.HIP)
					hips.add(new CombinationMember(root.childSource(), root.childCube()));
			}
			int grounded = body.bodyBounds() == null ? 0 : body.bodyBounds().groundedLegCount();
			if (hips.isEmpty() || grounded == 0 || body.attackGeometry() == null)
				return new MountedLegs(body, donors, Set.copyOf(hips), grounded);
			// carrierCubes are already in the upright body frame. Use the original rest-pose
			// tolerance to avoid counting a replaced sole as a second, biological foot.
			var cubes = body.attackGeometry().carrierCubes();
			double floor = Double.POSITIVE_INFINITY;
			for (var corners : cubes.values())
				for (var point : corners)
					floor = Math.min(floor, point.y);
			Set<CombinationMember> replaced = new HashSet<>();
			for (var entry : cubes.entrySet()) {
				for (var point : entry.getValue()) {
					if (point.y - floor >= SurgicalGait.GROUND_CONTACT_TOLERANCE) continue;
					var root = body.primaryLimbOf(entry.getKey().source(), entry.getKey().cube());
					if (root != null) {
						var key = new CombinationMember(root.childSource(), root.childCube());
						if (hips.contains(key)) replaced.add(key);
					}
					break;
				}
			}
			return new MountedLegs(body, donors, Set.copyOf(hips), Math.max(0, grounded - replaced.size()));
		}
	}

	static int getLocomotionLegCount(SlimeBionicEntity operationOwner) {
		var legs = operationOwner.mountedLegs();
		if (!legs.hips().isEmpty()) return legs.organicFeet() + legs.hips().size();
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
