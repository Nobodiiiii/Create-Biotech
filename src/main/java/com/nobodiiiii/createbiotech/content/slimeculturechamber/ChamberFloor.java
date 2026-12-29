package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import static com.nobodiiiii.createbiotech.content.slimeculturechamber.BiotechCasingBlock.BASE;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.ChamberDimensions.MAX;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.ChamberWatch;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The core owns the rectangle until the glass shell is ready. Casings keep their ID and drops. */
record ChamberFloor(BlockPos core, Direction facing, ChamberDimensions size) {
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	@Nullable
	static ChamberFloor largest(ServerLevel level, BlockPos core, Direction facing, @Nullable ChamberFloor previous) {
		int left = MAX - 2, right = MAX - 2;
		ChamberDimensions best = null;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int row = 0; row < MAX; row++) {
			BlockPos middle = core.relative(facing.getOpposite(), row);
			if (row != 0 && !available(level, middle, previous))
				break;
			// Intersect the uninterrupted span of every row so far. A hole can only shrink it.
			left = span(level, cursor.set(middle), facing.getClockWise(), left, previous);
			right = span(level, cursor.set(middle), facing.getCounterClockWise(), right, previous);
			// At least one casing on each side keeps the core off both corners.
			if (left == 0 || right == 0)
				break;
			int width = Math.min(MAX, left + 1 + right);
			int depth = row + 1;
			// Width never increases, so keeping the first equal area prefers the wider base.
			if (!ChamberDimensions.validFootprint(width, depth) || best != null && width * depth <= best.layer())
				continue;
			// If more than 32 columns fit, choose the nearest middle without crossing either end.
			int frontX = Math.clamp(width / 2, Math.max(1, width - 1 - right), Math.min(left, width - 2));
			best = ChamberDimensions.fromCore(width, SlimeCultureChamberBlock.HEIGHT, depth, frontX);
		}
		return best == null ? null : new ChamberFloor(core, facing, best);
	}

	private static int span(ServerLevel level, BlockPos.MutableBlockPos cursor, Direction side, int limit,
		@Nullable ChamberFloor previous) {
		int length = 0;
		while (length < limit && available(level, cursor.move(side), previous))
			length++;
		return length;
	}

	private static boolean available(ServerLevel level, BlockPos pos, @Nullable ChamberFloor previous) {
		return level.isLoaded(pos) && accepts(level.getBlockState(pos), pos, previous);
	}

	static boolean accepts(BlockState state, BlockPos pos, @Nullable ChamberFloor previous) {
		return state.is(CBBlocks.BIOTECH_CASING.get()) && (BiotechCasingBlock.plain(state)
			|| previous != null && previous.owns(pos, state));
	}

	private int tileAt(BlockPos pos) {
		int dx = pos.getX() - core.getX(), dz = pos.getZ() - core.getZ();
		int x = size.frontX() + facing.getStepZ() * dx - facing.getStepX() * dz;
		int z = size.depth() - 1 + facing.getStepX() * dx + facing.getStepZ() * dz;
		if (core.getY() != pos.getY() || x < 0 || x >= size.width() || z < 0 || z >= size.depth())
			return -1;
		return size.tile(x, z);
	}

	private boolean owns(BlockPos pos, BlockState state) {
		return state.getValue(FACING) == facing && state.getValue(BASE) == tileAt(pos);
	}

	boolean loaded(ServerLevel level) {
		return size.loaded(level, size.anchorFromCore(core, facing), facing);
	}

	void release(ServerLevel level, @Nullable ChamberFloor next) {
		BlockPos anchor = size.anchorFromCore(core, facing);
		for (int i = 0; i < size.layer(); i++) {
			BlockPos pos = size.position(anchor, facing, i);
			if (pos.equals(core) || next != null && next.tileAt(pos) >= 0)
				continue;
			BlockState state = level.getBlockState(pos);
			if (state.is(CBBlocks.BIOTECH_CASING.get()) && owns(pos, state)) {
				level.setBlock(pos, state.getBlock().defaultBlockState(), FLAGS);
				ChamberWatch.connectivityChanged(level, pos);
			}
		}
	}

	void apply(ServerLevel level, @Nullable ChamberFloor previous) {
		BlockPos anchor = size.anchorFromCore(core, facing);
		BlockState casing = CBBlocks.BIOTECH_CASING.get().defaultBlockState().setValue(FACING, facing);
		for (int i = 0; i < size.layer(); i++) {
			BlockPos pos = size.position(anchor, facing, i);
			if (pos.equals(core))
				continue;
			BlockState state = level.getBlockState(pos);
			BlockState tile = casing.setValue(BASE, size.tile(i % size.width(), i / size.width()));
			if (state != tile && accepts(state, pos, previous))
				level.setBlock(pos, tile, FLAGS);
		}
	}
}
