package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.api.event.BlockEntityBehaviourEvent;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/** Relays a fan's airflow through connected fungus stems without storing anything in the stems. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStemDuctBehaviour extends BlockEntityBehaviour {

	private static final BehaviourType<FrogStemDuctBehaviour> TYPE = new BehaviourType<>();
	private static final int MAX_STEMS = 32;
	private static final int MAX_OUTLETS = 4;
	private static final int INLET_CHECK_INTERVAL = 6;
	private static final int DUCT_RECHECK_INTERVAL = 10;
	private static final int ENTITY_SEARCH_INTERVAL = 6;
	private static final float MIN_FLOW_DISTANCE = 0.25f;
	private static final float LOSS_PER_STEM = 0.125f;
	private static final float LOSS_PER_TURN = 0.25f;
	private static boolean propulsionEnabled;

	private final EncasedFanBlockEntity fan;
	private final int checkPhase;
	private Map<BlockPos, BlockState> watchedBlocks = Map.of();
	private Map<Port, FrogStemDuctOutlet> outlets = Map.of();
	@Nullable
	private Direction lastFacing;
	private float lastSpeed;
	private float lastRange;

	private FrogStemDuctBehaviour(EncasedFanBlockEntity fan) {
		super(fan);
		this.fan = fan;
		checkPhase = Long.hashCode(fan.getBlockPos().asLong());
	}

	public static void registerPropulsion() {
		if (ModList.get().isLoaded("sable"))
			propulsionEnabled = FrogStemDuctPropulsion.register();
	}

	@SubscribeEvent
	public static void attachToFan(BlockEntityBehaviourEvent event) {
		event.forType(AllBlockEntityTypes.ENCASED_FAN.get(), fan -> event.attach(new FrogStemDuctBehaviour(fan)));
	}

	@Override
	public BehaviourType<?> getType() {
		return TYPE;
	}

	@Override
	public void tick() {
		Level level = getWorld();
		float speed = fan.getSpeed();
		if (level == null || fan.isVirtual() || speed == 0) {
			if (lastFacing != null)
				unload();
			return;
		}

		Direction facing = fan.getAirflowOriginSide();
		float range = fan.getMaxDistance();
		long tick = level.getGameTime() + checkPhase;
		int interval = watchedBlocks.isEmpty() ? INLET_CHECK_INTERVAL : DUCT_RECHECK_INTERVAL;
		if (facing != lastFacing || speed != lastSpeed || range != lastRange || tick % interval == 0
			|| watchedBlocksChanged(level)) {
			rebuild(level, facing, range);
			lastFacing = facing;
			lastSpeed = speed;
			lastRange = range;
		}

		for (FrogStemDuctOutlet outlet : outlets.values())
			outlet.tick(level, tick % ENTITY_SEARCH_INTERVAL == 0);
	}

	@Override
	public void unload() {
		outlets.values().forEach(FrogStemDuctOutlet::close);
		outlets = Map.of();
		watchedBlocks = Map.of();
		lastFacing = null;
		updatePropulsionTracking(getWorld());
	}

	EncasedFanBlockEntity getFan() {
		return fan;
	}

	boolean matchesFanState() {
		return lastFacing != null && !fan.isRemoved() && fan.getSpeed() == lastSpeed
			&& fan.getAirflowOriginSide() == lastFacing && fan.getMaxDistance() == lastRange;
	}

	Collection<FrogStemDuctOutlet> getCurrentOutlets(ServerLevel level) {
		if (outlets.isEmpty() || !matchesFanState() || watchedBlocksChanged(level))
			return List.of();
		return outlets.values();
	}

	private void updatePropulsionTracking(@Nullable Level level) {
		if (propulsionEnabled && level instanceof ServerLevel serverLevel)
			FrogStemDuctPropulsion.track(serverLevel, this, !outlets.isEmpty());
	}

	@Nullable
	public static IAirCurrentSource getOutlet(Level level, BlockPos fanPos, BlockPos stemPos, Direction side) {
		if (!level.isLoaded(fanPos))
			return null;
		FrogStemDuctBehaviour behaviour = BlockEntityBehaviour.get(level, fanPos, TYPE);
		return behaviour == null ? null : behaviour.outlets.get(new Port(stemPos, side));
	}

	private void rebuild(Level level, Direction facing, float range) {
		BlockPos fanPos = getPos();
		float straightRange = AirCurrent.getFlowLimit(level, fanPos, range, facing);
		int gap = (int) straightRange;
		float remaining = range - gap;
		if (straightRange != gap || remaining < MIN_FLOW_DISTANCE) {
			unload();
			return;
		}

		BlockPos inlet = fanPos.relative(facing, gap + 1);
		BlockState inletState = loadedState(level, inlet);
		if (FrogStomachFungusStemBlock.stemAxis(inletState) != facing.getAxis()) {
			unload();
			return;
		}

		boolean pushing = fan.getAirFlowDirection() == facing;
		Map<BlockPos, BlockState> watched = new HashMap<>();
		watched.put(inlet, inletState);
		FanProcessingType inheritedType = null;
		// Walk the gap in Create's processing order so the last catalyst in the flow wins.
		for (int distance = 1; distance <= gap; distance++) {
			int offset = pushing ? distance : gap + 1 - distance;
			BlockPos pos = fanPos.relative(facing, offset);
			watched.put(pos, level.getBlockState(pos));
			FanProcessingType type = FanProcessingType.getAt(level, pos);
			if (type != null)
				inheritedType = type;
		}

		List<Exit> exits = findExits(new Port(inlet, facing), remaining, watched, pos -> loadedState(level, pos),
			port -> AirCurrent.getFlowLimit(level, port.pos(), 1, port.direction()) >= MIN_FLOW_DISTANCE);
		Map<Port, FrogStemDuctOutlet> nextOutlets = new LinkedHashMap<>();
		for (Exit exit : exits) {
			float distance = exit.range() / exits.size();
			Port port = exit.port();
			FrogStemDuctOutlet outlet = outlets.get(port);
			if (outlet == null)
				outlet = new FrogStemDuctOutlet(fan, port.pos(), port.direction());
			outlet.rebuild(distance, exits.size(), pushing, inheritedType);
			nextOutlets.put(port, outlet);
			// Include the first obstruction or unloaded position so a newly open ray refreshes immediately.
			int watchLimit = Math.min(Mth.ceil(distance), Mth.floor(outlet.getAirCurrent().maxDistance) + 1);
			watchOutletRay(level, port, watchLimit, watched);
		}
		outlets.forEach((port, outlet) -> {
			if (!nextOutlets.containsKey(port))
				outlet.close();
		});
		outlets = nextOutlets;
		watchedBlocks = watched;
		updatePropulsionTracking(level);
	}

	private static List<Exit> findExits(Port inlet, float remaining, Map<BlockPos, BlockState> watched,
		Function<BlockPos, BlockState> stateAt, Predicate<Port> canVent) {
		List<Exit> exits = new ArrayList<>(MAX_OUTLETS);
		ArrayDeque<Path> queue = new ArrayDeque<>();
		Set<Port> visited = new HashSet<>();
		Set<BlockPos> stems = new HashSet<>();
		// The face receiving air from the fan cannot also act as an outlet through a loop.
		visited.add(new Port(inlet.pos(), inlet.direction().getOpposite()));
		enqueueStem(queue, visited, inlet.pos(), inlet.direction().getAxis(), inlet.direction(), 1, 0);
		stems.add(inlet.pos());
		float weakestExitRange = Float.POSITIVE_INFINITY;

		while (!queue.isEmpty() && exits.size() < MAX_OUTLETS) {
			Path path = queue.removeFirst();
			float range = remaining - path.stems() * LOSS_PER_STEM - path.turns() * LOSS_PER_TURN;
			if (range < MIN_FLOW_DISTANCE)
				continue;
			Port port = path.port();
			BlockPos nextPos = port.pos().relative(port.direction());
			BlockState nextState = stateAt.apply(nextPos);
			watched.put(nextPos, nextState);
			if (nextState == null)
				continue;

			Direction.Axis nextAxis = FrogStomachFungusStemBlock.stemAxis(nextState);
			Direction.Axis travelAxis = port.direction().getAxis();
			// A side opening needs the end of another stem. It cannot vent directly into the room.
			if (travelAxis != path.axis() && travelAxis != nextAxis)
				continue;
			if (nextAxis == null) {
				float sharedRange = Math.min(weakestExitRange, range) / (exits.size() + 1);
				if (sharedRange >= MIN_FLOW_DISTANCE && canVent.test(port)) {
					exits.add(new Exit(port, range));
					weakestExitRange = Math.min(weakestExitRange, range);
				}
				continue;
			}

			if (path.stems() == MAX_STEMS || (stems.size() == MAX_STEMS && !stems.contains(nextPos)))
				continue;
			stems.add(nextPos);
			enqueueStem(queue, visited, nextPos, nextAxis, port.direction(), path.stems() + 1, path.turns());
		}
		return exits;
	}

	private static void enqueueStem(ArrayDeque<Path> queue, Set<Port> visited, BlockPos pos, Direction.Axis axis,
		Direction incoming, int stems, int turns) {
		// Prefer the axial path when several outlets compete for the limit.
		if (incoming.getAxis() == axis) {
			enqueue(queue, visited, new Port(pos, incoming), axis, stems, turns);
		} else {
			Direction axial = Direction.fromAxisAndDirection(axis, Direction.AxisDirection.POSITIVE);
			enqueue(queue, visited, new Port(pos, axial), axis, stems, turns + 1);
			enqueue(queue, visited, new Port(pos, axial.getOpposite()), axis, stems, turns + 1);
		}
		Direction back = incoming.getOpposite();
		for (Direction side : Direction.values()) {
			if (side.getAxis() != axis && side != back)
				enqueue(queue, visited, new Port(pos, side), axis, stems, turns + (side == incoming ? 0 : 1));
		}
	}

	private static void enqueue(ArrayDeque<Path> queue, Set<Port> visited, Port port, Direction.Axis axis,
		int stems, int turns) {
		if (visited.add(port))
			queue.addLast(new Path(port, axis, stems, turns));
	}

	private static void watchOutletRay(Level level, Port port, int limit, Map<BlockPos, BlockState> watched) {
		for (int offset = 1; offset <= limit; offset++) {
			BlockPos pos = port.pos().relative(port.direction(), offset);
			watched.put(pos, loadedState(level, pos));
			if (port.direction().getAxis().isHorizontal()) {
				BlockPos below = pos.below();
				watched.put(below, loadedState(level, below));
			}
		}
	}

	private boolean watchedBlocksChanged(Level level) {
		for (var entry : watchedBlocks.entrySet()) {
			if (loadedState(level, entry.getKey()) != entry.getValue())
				return true;
		}
		return false;
	}

	@Nullable
	private static BlockState loadedState(Level level, BlockPos pos) {
		return level.isLoaded(pos) ? level.getBlockState(pos) : null;
	}

	private record Port(BlockPos pos, Direction direction) {}
	private record Path(Port port, Direction.Axis axis, int stems, int turns) {}
	private record Exit(Port port, float range) {}
}
