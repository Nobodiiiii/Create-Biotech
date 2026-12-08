package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.function.BiConsumer;

import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.PipeBlock;
import net.minecraft.world.level.block.state.BlockState;

/** Portal-relative geometry of the entrance platform and descending exit stairs. */
final class FrogPortalDecoration {
	private static final int ENTRANCE_DEPTH = 3;
	private static final int EXIT_STEPS = 5;
	private static final int RING_EDGE = FrogTailOpeningLayout.OPEN_SIZE;
	// Preserve the designed end caps and the rail arms that overhang a step.
	private static final int PLACE_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private FrogPortalDecoration() {}

	static void install(ServerLevel level, BlockPos anchor, Direction inward, boolean tail) {
		if (tail)
			clearStairs(level, anchor, inward);
		visitApproach(anchor, inward, tail, (pos, state) -> {
			BlockState existing = level.getBlockState(pos);
			if (existing.isAir() || isLining(existing))
				level.setBlock(pos, state, PLACE_FLAGS);
		});
	}

	static void remove(ServerLevel level, BlockPos anchor, Direction inward, boolean tail, boolean factory) {
		visitApproach(anchor, inward, tail, (pos, state) -> {
			if (level.getBlockState(pos).is(state.getBlock()))
				level.removeBlock(pos, false);
		});
		if (tail && !factory)
			restoreOrganicSill(level, anchor, inward);
	}

	private static void visitApproach(BlockPos anchor, Direction inward, boolean tail,
		BiConsumer<BlockPos, BlockState> place) {
		BlockState casing = CBBlocks.FROG_PORTAL_CASING.get().defaultBlockState();
		if (!tail) {
			for (int depth = 1; depth <= ENTRANCE_DEPTH; depth++) {
				BlockPos row = anchor.relative(inward, depth);
				for (int x = -1; x <= RING_EDGE; x++) {
					place.accept(row.offset(x, -1, 0), casing);
					if (depth == ENTRANCE_DEPTH) {
						BlockState rail = x == -1 ? bars(inward.getOpposite(), Direction.EAST)
							: x == RING_EDGE ? bars(inward.getOpposite(), Direction.WEST)
							: bars(Direction.EAST, Direction.WEST);
						place.accept(row.east(x), rail);
					} else if (x == -1 || x == RING_EDGE) {
						place.accept(row.east(x), bars(inward, inward.getOpposite()));
					}
				}
			}
			return;
		}

		for (int depth = 1; depth <= EXIT_STEPS; depth++) {
			BlockPos step = anchor.relative(inward, depth).below(depth);
			for (int x = 0; x < RING_EDGE; x++) {
				place.accept(step.east(x), casing);
				if (depth < EXIT_STEPS)
					place.accept(step.east(x).below(), casing);
			}
			visitStepRail(step.west(), inward, Direction.EAST, depth < EXIT_STEPS, place);
			visitStepRail(step.east(RING_EDGE), inward, Direction.WEST, depth < EXIT_STEPS, place);
		}
		BlockPos bottom = anchor.relative(inward, EXIT_STEPS + 1).below(EXIT_STEPS);
		place.accept(bottom.west(), bars(inward.getOpposite()));
		place.accept(bottom.east(RING_EDGE), bars(inward.getOpposite()));
	}

	private static void visitStepRail(BlockPos pos, Direction inward, Direction cross, boolean lowerRow,
		BiConsumer<BlockPos, BlockState> place) {
		place.accept(pos.above(), bars(inward.getOpposite()));
		place.accept(pos, bars(inward, inward.getOpposite(), cross));
		if (lowerRow)
			place.accept(pos.below(), bars(inward, cross));
	}

	private static BlockState bars(Direction... arms) {
		BlockState state = CBBlocks.FROG_PORTAL_BARS.get().defaultBlockState();
		for (Direction arm : arms)
			state = state.setValue(PipeBlock.PROPERTY_BY_DIRECTION.get(arm), true);
		return state;
	}

	private static void clearStairs(ServerLevel level, BlockPos anchor, Direction inward) {
		for (int depth = 1; depth <= EXIT_STEPS; depth++) {
			BlockPos step = anchor.relative(inward, depth).below(depth);
			for (BlockPos pos : BlockPos.betweenClosed(step.above(), step.east(RING_EDGE - 1).above(4)))
				if (isLining(level.getBlockState(pos)))
					level.setBlock(pos, Blocks.AIR.defaultBlockState(), PLACE_FLAGS);
		}
	}

	private static void restoreOrganicSill(ServerLevel level, BlockPos anchor, Direction inward) {
		BlockState mucosa = CBBlocks.FROG_STOMACH_MUCOSA.get().defaultBlockState();
		for (int depth = 1; depth <= EXIT_STEPS; depth++) {
			BlockPos row = anchor.relative(inward, depth);
			int bottom = Math.min(EXIT_STEPS, depth + 1);
			for (BlockPos pos : BlockPos.betweenClosed(row.west().below(bottom), row.east(RING_EDGE).below(2)))
				if (level.getBlockState(pos).isAir())
					level.setBlock(pos, mucosa, Block.UPDATE_ALL);
		}
	}

	private static boolean isLining(BlockState state) {
		return state.is(CBBlocks.FROG_STOMACH_MUCOSA.get())
			|| state.is(CBBlocks.FROG_STOMACH_FOLD.get())
			|| state.is(CBBlocks.FROG_STOMACH_SECRETION.get());
	}
}
