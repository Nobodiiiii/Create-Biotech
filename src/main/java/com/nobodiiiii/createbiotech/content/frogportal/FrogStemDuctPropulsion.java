package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3d;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;

import dev.ryanhcode.sable.Sable;
import dev.ryanhcode.sable.api.block.BlockEntitySubLevelActor;
import dev.ryanhcode.sable.api.block.propeller.BlockEntityPropeller;
import dev.ryanhcode.sable.api.block.propeller.BlockEntitySubLevelPropellerActor;
import dev.ryanhcode.sable.api.physics.force.ForceGroup;
import dev.ryanhcode.sable.api.physics.force.ForceGroups;
import dev.ryanhcode.sable.api.physics.force.QueuedForceGroup;
import dev.ryanhcode.sable.companion.math.JOMLConversion;
import dev.ryanhcode.sable.platform.SableEventPlatform;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import dev.ryanhcode.sable.sublevel.system.SubLevelPhysicsSystem;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Optional Sable integration. All tracking and propulsion run on the server thread. */
final class FrogStemDuctPropulsion {
	private static final Map<ServerLevel, LevelDucts> LEVELS = new IdentityHashMap<>();

	private FrogStemDuctPropulsion() {}

	static boolean register() {
		ForceGroup propulsionGroup = ForceGroups.REGISTRY.get(Sable.sablePath("propulsion"));
		if (propulsionGroup == null)
			return false;
		SableEventPlatform.INSTANCE.onPhysicsTick((system, timeStep) -> onPhysicsTick(system, timeStep, propulsionGroup));
		NeoForge.EVENT_BUS.addListener(FrogStemDuctPropulsion::onLevelUnload);
		return true;
	}

	static void track(ServerLevel level, FrogStemDuctBehaviour duct, boolean hasOutlets) {
		if (hasOutlets && Sable.HELPER.getContaining(level, duct.getPos()) instanceof ServerSubLevel) {
			LEVELS.computeIfAbsent(level, ignored -> new LevelDucts()).active.add(duct);
			return;
		}

		LevelDucts ducts = LEVELS.get(level);
		if (ducts == null)
			return;
		ducts.active.remove(duct);
		if (ducts.active.isEmpty())
			LEVELS.remove(level);
	}

	private static void onLevelUnload(LevelEvent.Unload event) {
		LEVELS.remove(event.getLevel());
	}

	private static void onPhysicsTick(SubLevelPhysicsSystem physicsSystem, double timeStep, ForceGroup propulsionGroup) {
		ServerLevel level = physicsSystem.getLevel();
		LevelDucts ducts = LEVELS.get(level);
		if (ducts == null)
			return;

		// Check block states and actor registration once per game tick, then reuse them for its physics substeps.
		if (ducts.checkedAt != level.getGameTime()) {
			ducts.checkedAt = level.getGameTime();
			ducts.prepare(level);
		}
		for (Propulsion propulsion : ducts.prepared) {
			if (ducts.active.contains(propulsion.duct()) && !propulsion.ship().isRemoved()
				&& propulsion.duct().matchesFanState())
				propulsion.apply(timeStep, propulsionGroup);
		}
	}

	private static final class LevelDucts {
		private final Set<FrogStemDuctBehaviour> active = Collections.newSetFromMap(new IdentityHashMap<>());
		private final List<Propulsion> prepared = new ArrayList<>();
		private long checkedAt = Long.MIN_VALUE;

		private void prepare(ServerLevel level) {
			prepared.clear();
			Map<ServerSubLevel, Map<BlockEntitySubLevelActor, Propulsion>> candidates = new IdentityHashMap<>();
			for (FrogStemDuctBehaviour duct : active) {
				EncasedFanBlockEntity fan = duct.getFan();
				if (!(fan instanceof BlockEntitySubLevelPropellerActor actor)
					|| !(Sable.HELPER.getContaining(level, fan.getBlockPos()) instanceof ServerSubLevel ship)
					|| ship.isRemoved())
					continue;

				Collection<FrogStemDuctOutlet> outlets = duct.getCurrentOutlets(level);
				if (outlets.isEmpty())
					continue;
				List<ThrustOutlet> shipOutlets = new ArrayList<>(outlets.size());
				for (FrogStemDuctOutlet outlet : outlets) {
					BlockPos pos = outlet.getAirCurrentPos();
					if (Sable.HELPER.getContaining(level, pos) != ship)
						continue;
					float range = thrustRange(level, ship, outlet);
					if (range > 0)
						shipOutlets.add(new ThrustOutlet(pos, outlet.getAirFlowDirection().getOpposite(), range));
				}
				if (!shipOutlets.isEmpty()) {
					Propulsion propulsion = new Propulsion(duct, ship, actor.getPropeller(), shipOutlets,
						duct.getDuctFanRange(), duct.contributesToFlow());
					candidates.computeIfAbsent(ship, ignored -> new IdentityHashMap<>()).put(actor, propulsion);
				}
			}

			// Only cancel thrust for fans that Sable actually ticks as actors on this ship.
			candidates.forEach((ship, byActor) -> {
				for (BlockEntitySubLevelActor actor : ship.getPlot().getBlockEntityActors()) {
					Propulsion propulsion = byActor.remove(actor);
					if (propulsion != null)
						prepared.add(propulsion);
					if (byActor.isEmpty())
						break;
				}
			});
		}
	}

	private static float thrustRange(ServerLevel level, ServerSubLevel ship, FrogStemDuctOutlet outlet) {
		float nominalRange = outlet.getMaxDistance();
		float airRange = outlet.getAirCurrent().maxDistance;
		int clearBlocks = (int) airRange;
		if (airRange >= nominalRange || airRange != clearBlocks)
			return airRange;

		BlockPos origin = outlet.getAirCurrentPos();
		Direction side = outlet.getAirflowOriginSide();
		BlockPos stop = origin.relative(side, clearBlocks + 1);
		if (level.isOutsideBuildHeight(stop) || level.isLoaded(stop))
			return airRange;

		// AirCurrent stops at missing plot chunks. For thrust those chunks are open space, but real
		// obstructions farther along the ray may still belong to this ship.
		for (int distance = clearBlocks + 1; distance < nominalRange; distance++) {
			BlockPos pos = origin.relative(side, distance + 1);
			if (Sable.HELPER.getContaining(level, pos) != ship)
				break;
			if (!level.isLoaded(pos))
				continue;
			float step = Math.min(1, nominalRange - distance);
			float clear = AirCurrent.getFlowLimit(level, origin.relative(side, distance), step, side);
			if (clear < step)
				return distance + clear;
		}
		return nominalRange;
	}

	private record ThrustOutlet(BlockPos pos, Direction reaction, float range) {}

	private record Propulsion(FrogStemDuctBehaviour duct, ServerSubLevel ship, BlockEntityPropeller fan,
		List<ThrustOutlet> outlets, double fanRange, boolean contributes) {
		private void apply(double timeStep, ForceGroup propulsionGroup) {
			double fanImpulse = fan.getScaledThrust() * timeStep;
			if (fanImpulse == 0 || !Double.isFinite(fanImpulse))
				return;

			QueuedForceGroup forces = ship.getOrCreateQueuedForceGroup(propulsionGroup);
			if (fan.isActive()) {
				// The propeller actor has already queued this impulse. Undo it at the same point before it is applied.
				Vector3d point = JOMLConversion.atCenterOf(fan.getBlockPos());
				Vector3d direct = JOMLConversion.atLowerCornerOf(fan.getBlockDirection().getNormal()).mul(fanImpulse);
				if (ship.isTrackingIndividualQueuedForces())
					forces.getRecordedPointForces().remove(new QueuedForceGroup.PointForce(point, direct));
				forces.getForceTotal().applyImpulseAtPoint(ship, point, direct.negate());
			}

			if (!contributes)
				return;
			for (ThrustOutlet outlet : outlets) {
				double impulse = Math.abs(fanImpulse) * (outlet.range() / fanRange);
				Vector3d normal = JOMLConversion.atLowerCornerOf(outlet.reaction().getNormal());
				Vector3d point = JOMLConversion.atCenterOf(outlet.pos());
				point.fma(-0.5, normal);
				forces.applyAndRecordPointForce(point, normal.mul(impulse));
			}
		}
	}
}
