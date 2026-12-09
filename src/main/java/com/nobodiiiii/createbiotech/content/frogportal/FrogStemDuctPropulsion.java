package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.joml.Vector3d;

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
				List<FrogStemDuctOutlet> shipOutlets = new ArrayList<>(outlets.size());
				for (FrogStemDuctOutlet outlet : outlets) {
					if (outlet.getAirCurrent().maxDistance > 0
						&& Sable.HELPER.getContaining(level, outlet.getAirCurrentPos()) == ship)
						shipOutlets.add(outlet);
				}
				if (!shipOutlets.isEmpty()) {
					Propulsion propulsion = new Propulsion(duct, ship, actor.getPropeller(), shipOutlets, fan.getMaxDistance());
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

	private record Propulsion(FrogStemDuctBehaviour duct, ServerSubLevel ship, BlockEntityPropeller fan,
		List<FrogStemDuctOutlet> outlets, float fanRange) {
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

			for (FrogStemDuctOutlet outlet : outlets) {
				// Range is already divided among the outlets and includes the pipe losses and the outlet obstruction.
				double impulse = Math.abs(fanImpulse) * (outlet.getAirCurrent().maxDistance / fanRange);
				Direction reaction = outlet.getAirFlowDirection().getOpposite();
				Vector3d normal = JOMLConversion.atLowerCornerOf(reaction.getNormal());
				Vector3d point = JOMLConversion.atCenterOf(outlet.getAirCurrentPos());
				point.fma(-0.5, normal);
				forces.applyAndRecordPointForce(point, normal.mul(impulse));
			}
		}
	}
}
