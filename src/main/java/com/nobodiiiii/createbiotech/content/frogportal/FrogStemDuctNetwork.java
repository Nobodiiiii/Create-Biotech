package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;

import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Resolves each connected group of ducts once after its fans have updated their intakes. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStemDuctNetwork {
	private static final Map<Level, FrogStemDuctNetwork> LEVELS = new ConcurrentHashMap<>();
	private static final Direction[] DIRECTIONS = Direction.values();
	private static final int RECHECK_INTERVAL = 10;
	private static final int ENTITY_SEARCH_INTERVAL = 6;
	private static final float MIN_FLOW_DISTANCE = 0.25f;
	private static final float LOSS_PER_STEM = 0.125f;
	private static final float LOSS_PER_TURN = 0.25f;

	private final Map<FrogStemDuctBehaviour, Intake> intakes = new HashMap<>();
	private Map<Port, FrogStemDuctOutlet> outlets = Map.of();
	private List<Flow> flows = List.of();
	private boolean dirty = true;

	static void update(Level level, FrogStemDuctBehaviour fan, @Nullable Intake intake) {
		if (intake != null) {
			FrogStemDuctNetwork network = LEVELS.computeIfAbsent(level, ignored -> new FrogStemDuctNetwork());
			network.intakes.put(fan, intake);
			network.dirty = true;
		} else {
			FrogStemDuctNetwork network = LEVELS.get(level);
			if (network != null && network.intakes.remove(fan) != null)
				network.dirty = true;
			fan.setFlow(null);
		}
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Post event) {
		Level level = event.getLevel();
		FrogStemDuctNetwork network = LEVELS.get(level);
		if (network == null)
			return;
		if (network.intakes.isEmpty()) {
			LEVELS.remove(level, network);
			network.outlets.values().forEach(FrogStemDuctOutlet::close);
			return;
		}
		network.tick(level);
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		FrogStemDuctNetwork network = LEVELS.remove(event.getLevel());
		if (network != null)
			network.outlets.values().forEach(FrogStemDuctOutlet::close);
	}

	private void tick(Level level) {
		long tick = level.getGameTime();
		if (dirty || tick % RECHECK_INTERVAL == 0 || flows.stream().anyMatch(flow -> !flow.isCurrent(level)))
			rebuild(level);

		for (FrogStemDuctOutlet outlet : outlets.values()) {
			long phase = Long.hashCode(outlet.getAirCurrentPos().asLong());
			outlet.tick(level, (tick + phase) % ENTITY_SEARCH_INTERVAL == 0);
		}
	}

	private void rebuild(Level level) {
		List<Intake> active = intakes.values().stream()
			.filter(intake -> intake.owner().hasIntake(level, intake))
			.sorted(Comparator.comparingLong(intake -> intake.owner().getPos().asLong()))
			.toList();
		Map<BlockPos, List<Intake>> byStem = new HashMap<>();
		for (Intake intake : active)
			byStem.computeIfAbsent(intake.port().pos(), ignored -> new ArrayList<>()).add(intake);

		Set<BlockPos> grouped = new HashSet<>();
		Map<Port, FrogStemDuctOutlet> nextOutlets = new LinkedHashMap<>();
		List<Flow> nextFlows = new ArrayList<>();
		for (Intake first : active) {
			BlockPos start = first.port().pos();
			if (!byStem.containsKey(start))
				continue;
			Map<BlockPos, BlockState> watched = new HashMap<>();
			Function<BlockPos, BlockState> stateAt = pos -> watch(level, pos, watched);
			List<Intake> group;
			if (byStem.size() == 1) {
				group = byStem.remove(start);
			} else {
				grouped.add(start);
				group = collectIntakes(start, grouped, byStem, stateAt);
			}
			Flow flow = buildFlow(level, group, watched, stateAt);
			nextFlows.add(flow);
			nextOutlets.putAll(flow.outlets());
		}

		outlets.forEach((port, outlet) -> {
			if (nextOutlets.get(port) != outlet)
				outlet.close();
		});
		outlets = nextOutlets;
		flows = nextFlows;
		dirty = false;

		Set<FrogStemDuctBehaviour> assigned = new HashSet<>();
		for (Flow flow : flows) {
			for (Intake intake : flow.intakes()) {
				intake.owner().setFlow(flow);
				assigned.add(intake.owner());
			}
		}
		for (FrogStemDuctBehaviour fan : intakes.keySet()) {
			if (!assigned.contains(fan))
				fan.setFlow(null);
		}
	}

	private static List<Intake> collectIntakes(BlockPos first, Set<BlockPos> grouped, Map<BlockPos, List<Intake>> byStem,
		Function<BlockPos, BlockState> stateAt) {
		List<Intake> group = new ArrayList<>();
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		queue.add(first);
		while (!queue.isEmpty()) {
			BlockPos pos = queue.removeFirst();
			List<Intake> found = byStem.remove(pos);
			if (found != null) {
				group.addAll(found);
				if (byStem.isEmpty())
					break;
			}
			BlockState state = stateAt.apply(pos);
			Direction.Axis axis = state.getValue(FrogStomachFungusStemBlock.AXIS);
			for (Direction side : DIRECTIONS) {
				if (FrogStomachFungusStemBlock.isCapped(state, side))
					continue;
				BlockPos nextPos = pos.relative(side);
				if (connects(axis, stateAt.apply(nextPos), side) && grouped.add(nextPos))
					queue.addLast(nextPos);
			}
		}
		return group;
	}

	private Flow buildFlow(Level level, List<Intake> intakes, Map<BlockPos, BlockState> watched,
		Function<BlockPos, BlockState> stateAt) {
		Supply supply = combine(intakes);
		if (supply.speed() == 0)
			return new Flow(intakes, Map.of(), watched, 0, supply.pushing());

		Intake anchor = supply.sources().getFirst();
		var fan = anchor.owner().getFan();
		SubLevelAccess subLevel = SubLevelCompat.getContaining(level, anchor.port().pos());
		List<Exit> exits = findExits(intakes, supply, stateAt, port -> canVent(level, port, subLevel));
		Map<Port, FrogStemDuctOutlet> nextOutlets = new LinkedHashMap<>();
		for (Exit exit : exits) {
			Port port = exit.port();
			float distance = exit.range() / exits.size();
			FrogStemDuctOutlet outlet = outlets.get(port);
			if (outlet == null || !outlet.isOwnedBy(fan))
				outlet = new FrogStemDuctOutlet(fan, port.pos(), port.side());
			outlet.rebuild(distance, (float) (supply.speed() / exits.size()), supply.pushing(), exit.processing());
			nextOutlets.put(port, outlet);
			int watchLimit = Math.min(Mth.ceil(distance), Mth.floor(outlet.getAirCurrent().maxDistance) + 1);
			watchOutletRay(level, port, watchLimit, watched);
		}
		return new Flow(intakes, nextOutlets, watched, supply.fanRange(), supply.pushing());
	}

	private static Supply combine(List<Intake> intakes) {
		double pushingSpeed = 0;
		double pullingSpeed = 0;
		for (Intake intake : intakes) {
			if (intake.pushing())
				pushingSpeed += intake.speed();
			else
				pullingSpeed += intake.speed();
		}
		boolean pushing = pushingSpeed >= pullingSpeed;
		double speed = Math.abs(pushingSpeed - pullingSpeed);
		if (speed == 0)
			return new Supply(pushing, 0, 0, 0, List.of());

		List<Intake> sources = intakes.stream().filter(intake -> intake.pushing() == pushing).toList();
		double range = sources.stream().mapToDouble(Intake::remainingRange).sum();
		double fanRange = sources.stream().mapToDouble(Intake::fanRange).sum();
		double strength = speed / (pushing ? pushingSpeed : pullingSpeed);
		return new Supply(pushing, speed, range * strength, fanRange, sources);
	}

	private static List<Exit> findExits(List<Intake> intakes, Supply supply, Function<BlockPos, BlockState> stateAt,
		Predicate<Port> canVent) {
		List<Exit> exits = new ArrayList<>();
		PriorityQueue<Path> queue = new PriorityQueue<>(Comparator.comparingDouble(Path::loss));
		Set<Port> visited = new HashSet<>();
		for (Intake intake : intakes)
			visited.add(intake.port());
		for (Intake intake : supply.sources()) {
			Port port = intake.port();
			enqueueStem(queue, visited, port.pos(), stateAt.apply(port.pos()), port.side().getOpposite(),
				LOSS_PER_STEM, intake.processing());
		}

		while (!queue.isEmpty()) {
			Path path = queue.remove();
			double range = supply.range() - path.loss();
			if (range / (exits.size() + 1) < MIN_FLOW_DISTANCE)
				break;
			Port port = path.port();
			if (!visited.add(port))
				continue;
			BlockPos nextPos = port.pos().relative(port.side());
			BlockState next = stateAt.apply(nextPos);
			if (FrogStomachFungusStemBlock.stemAxis(next) == null) {
				if (port.side().getAxis() == path.axis() && canVent.test(port))
					exits.add(new Exit(port, (float) range, path.processing()));
			} else if (connects(path.axis(), next, port.side())) {
				enqueueStem(queue, visited, nextPos, next, port.side(), path.loss() + LOSS_PER_STEM, path.processing());
			}
		}
		return exits;
	}

	private static boolean connects(Direction.Axis axis, @Nullable BlockState next, Direction side) {
		Direction.Axis nextAxis = FrogStomachFungusStemBlock.stemAxis(next);
		return nextAxis != null && (side.getAxis() == axis || side.getAxis() == nextAxis)
			&& !FrogStomachFungusStemBlock.isCapped(next, side.getOpposite());
	}

	private static void enqueueStem(PriorityQueue<Path> queue, Set<Port> visited, BlockPos pos, BlockState state,
		Direction incoming, double loss, @Nullable FanProcessingType processing) {
		Direction.Axis axis = state.getValue(FrogStomachFungusStemBlock.AXIS);
		Direction back = incoming.getOpposite();
		for (Direction direction : DIRECTIONS) {
			if (direction == back || FrogStomachFungusStemBlock.isCapped(state, direction))
				continue;
			Port port = new Port(pos, direction);
			if (!visited.contains(port))
				queue.add(new Path(port, axis, loss + (direction == incoming ? 0 : LOSS_PER_TURN), processing));
		}
	}

	private static boolean canVent(Level level, Port port, @Nullable SubLevelAccess subLevel) {
		BlockPos front = port.pos().relative(port.side());
		if (subLevel != null && !level.isOutsideBuildHeight(front) && !level.isLoaded(front)
			&& SubLevelCompat.getContaining(level, front) == subLevel)
			return true;
		return AirCurrent.getFlowLimit(level, port.pos(), 1, port.side()) >= MIN_FLOW_DISTANCE;
	}

	private static void watchOutletRay(Level level, Port port, int limit, Map<BlockPos, BlockState> watched) {
		for (int offset = 1; offset <= limit; offset++) {
			BlockPos pos = port.pos().relative(port.side(), offset);
			watch(level, pos, watched);
			if (port.side().getAxis().isHorizontal())
				watch(level, pos.below(), watched);
		}
	}

	@Nullable
	private static BlockState watch(Level level, BlockPos pos, Map<BlockPos, BlockState> watched) {
		if (watched.containsKey(pos))
			return watched.get(pos);
		BlockState state = loadedState(level, pos);
		watched.put(pos, state);
		return state;
	}

	@Nullable
	static BlockState loadedState(Level level, BlockPos pos) {
		return level.isLoaded(pos) ? level.getBlockState(pos) : null;
	}

	record Port(BlockPos pos, Direction side) {}

	record Intake(FrogStemDuctBehaviour owner, Port port, float fanRange, float remainingRange, float speed,
		boolean pushing, @Nullable FanProcessingType processing) {}

	record Flow(List<Intake> intakes, Map<Port, FrogStemDuctOutlet> outlets, Map<BlockPos, BlockState> watched,
		double fanRange, boolean pushing) {
		boolean isCurrent(Level level) {
			for (Intake intake : intakes) {
				if (!intake.owner().hasIntake(level, intake))
					return false;
			}
			for (var entry : watched.entrySet()) {
				if (loadedState(level, entry.getKey()) != entry.getValue())
					return false;
			}
			return true;
		}
	}

	private record Supply(boolean pushing, double speed, double range, double fanRange, List<Intake> sources) {}
	private record Path(Port port, Direction.Axis axis, double loss, @Nullable FanProcessingType processing) {}
	private record Exit(Port port, float range, @Nullable FanProcessingType processing) {}
}
