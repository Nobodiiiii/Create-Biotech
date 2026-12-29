package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;

/** Interior dimensions in blocks, measured from the rendered glass, deck and lid. */
final class ChamberSpace {
	// Each pane is seven pixels in from the footprint. The lid starts ten pixels below the top.
	private static final float PANE_INSET = 7 / 16f;
	private static final float LID_INSET = 10 / 16f;
	private static final float DECK_HEIGHT = 1;
	private static final float BURST_RATIO = 1.25f;
	private static final float CLEARANCE = 1 / 512f;
	static final float FLOOR = DECK_HEIGHT + CLEARANCE;

	private ChamberSpace() {}

	/** Use the resting mesh recorded by the quill, independent of this frame's growth pulse. */
	static boolean oversized(GreenprintModelSize size, ChamberDimensions chamber) {
		return size.width() > (chamber.width() - 2 * PANE_INSET) * BURST_RATIO
			|| size.depth() > (chamber.depth() - 2 * PANE_INSET) * BURST_RATIO
			|| size.height() > (chamber.height() - DECK_HEIGHT - LID_INSET) * BURST_RATIO;
	}

	/** While packing, measure to the nearer pane as the body slides toward the hatch. */
	static float wall(int blocks, float shift) {
		return blocks * .5f - PANE_INSET - CLEARANCE - Math.abs(shift);
	}

	static float maxHeight(ChamberDimensions chamber) {
		return chamber.height() - DECK_HEIGHT - LID_INSET - 2 * CLEARANCE;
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
