package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.BiotechCasingBlock.BASE;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberDimensions.MAX;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.ChamberWatch;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

/** The core joins the casings around the packager until the glass shell is ready. */
record ChamberFloor(BlockPos core, Direction facing, ChamberDimensions size) {
	private static final int FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	@Nullable
	static ChamberFloor largest(ServerLevel level, BlockPos core, Direction facing, @Nullable ChamberFloor previous) {
		int limit = CBConfigs.SERVER.largeCultureChamber.maxChamberSize.get();
		int left = limit - 2, right = limit - 2;
		ChamberDimensions best = null;
		Scan scan = new Scan(level, previous, new long[limit]);
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int row = 0; row < limit; row++) {
			BlockPos middle = core.relative(facing.getOpposite(), row);
			if (row != 0 && !scan.available(middle, row, 0))
				break;
			// Intersect the uninterrupted span of every row so far. A hole can only shrink it.
			left = scan.span(cursor.set(middle), facing.getClockWise(), left, row, -1);
			right = scan.span(cursor.set(middle), facing.getCounterClockWise(), right, row, 1);
			// At least one casing on each side keeps the core off both corners.
			if (left == 0 || right == 0)
				break;
			int width = Math.min(limit, left + 1 + right);
			int depth = row + 1;
			// Width never increases, so keeping the first equal area prefers the wider base.
			if (!ChamberDimensions.validFootprint(width, depth) || best != null && width * depth <= best.layer())
				continue;
			best = scan.widest(left, right, width, depth, best);
		}
		return best == null ? null : new ChamberFloor(core, facing, best);
	}

	// At most 30 columns on either side of the core fit in one mask per row.
	private record Scan(ServerLevel level, @Nullable ChamberFloor previous, long[] packagers) {
		private static final int CORE = MAX - 2;

		private int span(BlockPos.MutableBlockPos cursor, Direction side, int limit, int row, int step) {
			int length = 0;
			while (length < limit && available(cursor.move(side), row, step * (length + 1)))
				length++;
			return length;
		}

		private boolean available(BlockPos pos, int row, int column) {
			if (!level.isLoaded(pos))
				return false;
			BlockState state = level.getBlockState(pos);
			if (!state.is(CBBlocks.BIO_PACKAGER.get()))
				return accepts(state, pos, previous);
			packagers[row] |= 1L << (CORE + column);
			return true;
		}

		@Nullable
		private ChamberDimensions widest(int left, int right, int width, int depth, @Nullable ChamberDimensions best) {
			// Scan rows run from the core toward the back, opposite to local Z.
			int near = (depth - 1) / 2, far = depth / 2;
			long middle = packagers[near] | packagers[far];
			if (middle == 0)
				return best;
			// Two packagers in the same column would otherwise look like one after merging the rows.
			long disallowed = near == far ? 0 : packagers[near] & packagers[far];
			for (int i = 0; i < depth; i++)
				if (i != near && i != far)
					disallowed |= packagers[i];
			// Extra casings outside the footprint must not shift the hatch away from the packager.
			for (; width >= ChamberDimensions.MIN_SPAN && (best == null || width * depth > best.layer()); width--) {
				int min = Math.max(1, width - 1 - right), max = Math.min(left, width - 2);
				for (int frontX = min; frontX <= max; frontX++) {
					int start = CORE - frontX;
					long columns = ((1L << width) - 1) << start;
					long hatch = middle & columns;
					if ((disallowed & columns) != 0 || Long.bitCount(hatch) != 1)
						continue;
					int x = Long.numberOfTrailingZeros(hatch) - start;
					if (!ChamberDimensions.centered(x, width))
						continue;
					int row = (packagers[near] & hatch) != 0 ? near : far;
					return new ChamberDimensions(width, LargeCultureChamberBlock.HEIGHT, depth, x, depth - 1 - row, frontX);
				}
			}
			return best;
		}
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
			if (pos.equals(core) || pos.equals(anchor))
				continue;
			BlockState state = level.getBlockState(pos);
			BlockState tile = casing.setValue(BASE, size.tile(i % size.width(), i / size.width()));
			if (state != tile && accepts(state, pos, previous))
				level.setBlock(pos, tile, FLAGS);
		}
	}
}
