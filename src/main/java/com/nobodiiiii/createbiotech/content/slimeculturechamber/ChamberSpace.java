package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;

/** Dimensions in blocks, relative to the center of the closed hatch. */
final class ChamberSpace {
	// The rendered panes sit at ±17 pixels, and the deck and lid are at Y=16 and Y=54.
	// Their visible faces are independent of the thicker glass collision shapes.
	private static final float SPAN = 34 / 16f;
	private static final float HEIGHT = 38 / 16f;
	private static final float BURST_RATIO = 1.25f;
	private static final float CLEARANCE = 1 / 512f;
	static final float FLOOR = 1 + CLEARANCE;
	static final float WALL = SPAN * .5f - CLEARANCE;
	static final float MAX_HEIGHT = HEIGHT - 2 * CLEARANCE;

	private ChamberSpace() {}

	/** Use the resting mesh recorded by the quill, independent of this frame's growth pulse. */
	static boolean oversized(GreenprintModelSize size) {
		return Math.max(size.width(), size.depth()) > SPAN * BURST_RATIO || size.height() > HEIGHT * BURST_RATIO;
	}

	/** Solve d / sqrt(1 + k*d²) at the outermost point of the current pose, once per axis. */
	static float pressure(float extent, float limit) {
		if (extent <= limit)
			return 0;
		return (float) (1 / ((double) limit * limit) - 1 / ((double) extent * extent));
	}

	/** Every layer shares the same curve. Its slope decreases with distance from the center or floor. */
	static float press(float coordinate, float pressure, float extension) {
		if (pressure == 0 || extension >= 1)
			return coordinate;
		double d = coordinate;
		double pressed = d / Math.sqrt(1 + pressure * d * d);
		return (float) (pressed + (d - pressed) * extension);
	}
}
