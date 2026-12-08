package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.List;

import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractValveBlock.Quadrant;
import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock.Part;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;

/** Coordinates measured in blocks from the lower, minimum-X corner of the eventual 4×4 opening. */
final class FrogTailOpeningLayout {

	static final int OPEN_SIZE = 4;
	static final int CLOSED_SIZE = 2;
	static final int CLOSED_INSET = 1;

	// From the room (north), increasing world X runs towards screen left.
	static final List<MovingFrame> MOVING_FRAME = List.of(
		new MovingFrame(0, 0, -1, -1, Part.CORNER_BR),
		new MovingFrame(3, 0, 1, -1, Part.CORNER_BL),
		new MovingFrame(0, 3, -1, 1, Part.CORNER_TR),
		new MovingFrame(3, 3, 1, 1, Part.CORNER_TL),
		new MovingFrame(1, 0, 0, -1, Part.BOTTOM),
		new MovingFrame(2, 0, 0, -1, Part.BOTTOM),
		new MovingFrame(1, 3, 0, 1, Part.TOP),
		new MovingFrame(2, 3, 0, 1, Part.TOP),
		new MovingFrame(0, 1, -1, 0, Part.RIGHT),
		new MovingFrame(0, 2, -1, 0, Part.RIGHT),
		new MovingFrame(3, 1, 1, 0, Part.LEFT),
		new MovingFrame(3, 2, 1, 0, Part.LEFT));

	static final List<PlainFrame> PLAIN_FRAME = List.of(
		new PlainFrame(0, -1, Part.PLAIN_BOTTOM), new PlainFrame(3, -1, Part.PLAIN_BOTTOM),
		new PlainFrame(0, 4, Part.PLAIN_TOP), new PlainFrame(3, 4, Part.PLAIN_TOP),
		new PlainFrame(-1, 0, Part.PLAIN_RIGHT), new PlainFrame(-1, 3, Part.PLAIN_RIGHT),
		new PlainFrame(4, 0, Part.PLAIN_LEFT), new PlainFrame(4, 3, Part.PLAIN_LEFT));

	private FrogTailOpeningLayout() {}

	static Iterable<BlockPos> footprint(BlockPos anchor) {
		return BlockPos.betweenClosed(anchor.offset(-1, -1, 0), anchor.offset(OPEN_SIZE, OPEN_SIZE, 0));
	}

	static boolean isOuterRing(int x, int y) {
		return x == -1 || x == OPEN_SIZE || y == -1 || y == OPEN_SIZE;
	}

	static float eased(float time) {
		// Smooth start and finish, with most of the motion in the middle of the second.
		return time * time * (3.0f - 2.0f * time);
	}

	static Rect aperture(float progress) {
		return new Rect(1 - progress, 1 - progress, 3 + progress, 3 + progress);
	}

	static Rect valveBounds(int x, int y, float progress) {
		float size = 1 - progress;
		float left = x == CLOSED_INSET ? 1 - progress : 2 + 2 * progress;
		float bottom = y == CLOSED_INSET ? 1 - progress : 2 + 2 * progress;
		return new Rect(left, bottom, left + size, bottom + size);
	}

	static BlockState frameState(Part part, Direction facing, boolean filled) {
		return CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get().defaultBlockState()
			.setValue(FrogDigestiveTractWallBlock.FACING, facing)
			.setValue(FrogDigestiveTractWallBlock.PART, part)
			.setValue(FrogDigestiveTractWallBlock.HAS_SLIME, filled && part.hasSocket());
	}

	static BlockState openFrameState(Part part, Direction facing) {
		return frameState(facing == Direction.SOUTH ? part.mirror() : part, facing, true);
	}

	static BlockState valveState(boolean positiveX, boolean upper) {
		return CBBlocks.FROG_DIGESTIVE_TRACT_VALVE.get().defaultBlockState()
			.setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X)
			.setValue(FrogDigestiveTractValveBlock.QUADRANT, Quadrant.at(positiveX, upper));
	}

	static BlockState portalState() {
		return CBBlocks.FROG_DIGESTIVE_TRACT.get().defaultBlockState()
			.setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X);
	}

	record MovingFrame(int x, int y, int dx, int dy, Part part) {
		BlockPos destination(BlockPos anchor) {
			return anchor.offset(x + dx, y + dy, 0);
		}

		Rect bounds(float progress) {
			float left = x + dx * progress;
			float bottom = y + dy * progress;
			return new Rect(left, bottom, left + 1, bottom + 1);
		}
	}

	record PlainFrame(int x, int y, Part part) {
		BlockPos destination(BlockPos anchor) {
			return anchor.offset(x, y, 0);
		}

		Rect bounds(float progress) {
			if (y == -1 || y == OPEN_SIZE) {
				float left = x == 0 ? 1 - progress : 3;
				float bottom = y == -1 ? -progress : 3 + progress;
				return new Rect(left, bottom, left + progress, bottom + 1);
			}
			float left = x == -1 ? -progress : 3 + progress;
			float bottom = y == 0 ? 1 - progress : 3;
			return new Rect(left, bottom, left + 1, bottom + progress);
		}
	}

	record Rect(float left, float bottom, float right, float top) {
		float width() {
			return right - left;
		}

		float height() {
			return top - bottom;
		}
	}
}
