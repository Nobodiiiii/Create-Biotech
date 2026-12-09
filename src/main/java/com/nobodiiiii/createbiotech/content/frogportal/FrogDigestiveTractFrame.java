package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** Finds enclosed air in a player-built frame whose wall sockets are filled with slimeballs. */
final class FrogDigestiveTractFrame {

	private static final int MAX_INTERIOR = 4096;
	private static final Direction[] X_PLANE = {Direction.UP, Direction.DOWN, Direction.EAST, Direction.WEST};
	private static final Direction[] Z_PLANE = {Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH};

	private FrogDigestiveTractFrame() {}

	static void tryFill(ServerLevel level, BlockPos filledPos, BlockState filledState) {
		Direction.Axis preferred = filledState.getValue(FrogDigestiveTractWallBlock.FACING).getClockWise().getAxis();
		Direction.Axis other = preferred == Direction.Axis.X ? Direction.Axis.Z : Direction.Axis.X;
		// Check both planes before writing. If their interiors overlap, prefer the one matching the socket.
		Set<BlockPos> preferredInterior = findInteriors(level, filledPos, preferred, Set.of());
		Set<BlockPos> otherInterior = findInteriors(level, filledPos, other, preferredInterior);
		boolean filled = placeField(level, preferredInterior, preferred);
		filled |= placeField(level, otherInterior, other);
		if (filled)
			level.playSound(null, filledPos, SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.0f, 1.0f);
	}

	private static Set<BlockPos> findInteriors(ServerLevel level, BlockPos filledPos, Direction.Axis axis,
		Set<BlockPos> reserved) {
		Direction[] plane = axis == Direction.Axis.X ? X_PLANE : Z_PLANE;
		Set<BlockPos> interior = new HashSet<>();
		for (Direction direction : plane) {
			BlockPos start = filledPos.relative(direction);
			if (!interior.contains(start) && hasOppositeEdge(level, start, direction))
				interior.addAll(enclosedAir(level, start, plane, reserved));
		}
		return interior;
	}

	private static boolean placeField(ServerLevel level, Set<BlockPos> interior, Direction.Axis axis) {
		if (interior.isEmpty())
			return false;
		BlockState portal = CBBlocks.FROG_DIGESTIVE_TRACT.get().defaultBlockState()
			.setValue(FrogDigestiveTractBehaviour.AXIS, axis);
		boolean filled = false;
		for (BlockPos pos : interior)
			filled |= level.setBlock(pos, portal, Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		return filled;
	}

	private static boolean hasOppositeEdge(ServerLevel level, BlockPos start, Direction direction) {
		// An open side usually fails this straight-line check before there is any area to search.
		BlockPos.MutableBlockPos cursor = start.mutable();
		for (int distance = 0; distance <= MAX_INTERIOR; distance++, cursor.move(direction)) {
			BlockState state = loadedState(level, cursor);
			if (state == null)
				return false;
			if (!state.isAir())
				return distance > 0 && isFilledWall(state);
		}
		return false;
	}

	private static List<BlockPos> enclosedAir(ServerLevel level, BlockPos start, Direction[] plane, Set<BlockPos> reserved) {
		Set<BlockPos> visited = new HashSet<>();
		ArrayDeque<BlockPos> pending = new ArrayDeque<>();
		List<BlockPos> interior = new ArrayList<>();
		visited.add(start);
		pending.add(start);
		while (!pending.isEmpty()) {
			BlockPos pos = pending.removeFirst();
			BlockState state = loadedState(level, pos);
			if (state == null)
				return List.of();
			if (isFilledWall(state))
				continue;
			if (!state.isAir() || reserved.contains(pos) || interior.size() == MAX_INTERIOR)
				return List.of();
			interior.add(pos);
			for (Direction direction : plane) {
				BlockPos next = pos.relative(direction);
				if (visited.add(next))
					pending.addLast(next);
			}
		}
		return interior;
	}

	private static boolean isFilledWall(BlockState state) {
		return state.is(CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get())
			&& state.getValue(FrogDigestiveTractWallBlock.PART).hasSocket()
			&& state.getValue(FrogDigestiveTractWallBlock.HAS_SLIME);
	}

	@Nullable
	private static BlockState loadedState(ServerLevel level, BlockPos pos) {
		return level.isInWorldBounds(pos) && level.getWorldBorder().isWithinBounds(pos) && level.isLoaded(pos)
			? level.getBlockState(pos) : null;
	}
}
