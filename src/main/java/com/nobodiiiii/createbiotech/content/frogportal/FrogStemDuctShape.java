package com.nobodiiiii.createbiotech.content.frogportal;

import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.phys.shapes.ArrayVoxelShape;
import net.minecraft.world.phys.shapes.BitSetDiscreteVoxelShape;
import net.minecraft.world.phys.shapes.DiscreteVoxelShape;

/** Shares the same solid volume between face occlusion and the junction model. */
public final class FrogStemDuctShape extends ArrayVoxelShape {

	private static final double[] EDGES = { 0, 4 / 16d, 5 / 16d, 11 / 16d, 12 / 16d, 1 };
	public static final int GRID_SIZE = EDGES.length - 1;
	public static final int ALL_SIDES = (1 << Direction.values().length) - 1;
	private static final int CENTER = GRID_SIZE / 2;
	private static final FrogStemDuctShape[][] SHAPES = buildShapes();

	private FrogStemDuctShape(BitSetDiscreteVoxelShape cells) {
		super(cells, EDGES, EDGES, EDGES);
	}

	public static int sideBit(Direction side) {
		return 1 << side.get3DDataValue();
	}

	public static int lateralSides(Axis axis) {
		Direction positive = Direction.fromAxisAndDirection(axis, AxisDirection.POSITIVE);
		return ALL_SIDES & ~(sideBit(positive) | sideBit(positive.getOpposite()));
	}

	public static FrogStemDuctShape forOpenings(Axis axis, int openings) {
		return SHAPES[axis.ordinal()][openings];
	}

	public static float pixelEdge(int index) {
		return (float) (16 * EDGES[index]);
	}

	public void forAllFaces(DiscreteVoxelShape.IntFaceConsumer consumer) {
		shape.forAllFaces(consumer);
	}

	private static FrogStemDuctShape[][] buildShapes() {
		FrogStemDuctShape[][] shapes = new FrogStemDuctShape[Axis.values().length][ALL_SIDES + 1];
		for (Axis axis : Axis.values()) {
			for (int openings = 0; openings <= ALL_SIDES; openings++)
				shapes[axis.ordinal()][openings] = buildShape(axis, openings);
		}
		return shapes;
	}

	private static FrogStemDuctShape buildShape(Axis axis, int openings) {
		var cells = new BitSetDiscreteVoxelShape(GRID_SIZE, GRID_SIZE, GRID_SIZE);
		for (int x = 0; x < GRID_SIZE; x++) {
			for (int y = 0; y < GRID_SIZE; y++) {
				for (int z = 0; z < GRID_SIZE; z++) {
					if (!insideBore(axis, openings, Axis.X, x, y, z)
						&& !insideBore(axis, openings, Axis.Y, y, x, z)
						&& !insideBore(axis, openings, Axis.Z, z, x, y))
						cells.fill(x, y, z);
				}
			}
		}
		return new FrogStemDuctShape(cells);
	}

	private static boolean insideBore(Axis stemAxis, int openings, Axis boreAxis, int depth, int u, int v) {
		// Omit the four corner cells from the 8 by 8 opening.
		if (u == 0 || v == 0 || u == GRID_SIZE - 1 || v == GRID_SIZE - 1 || (u != CENTER && v != CENTER))
			return false;
		if (boreAxis == stemAxis && depth > 0 && depth < GRID_SIZE - 1)
			return true;
		// Side bores stop where they reach the permanent middle of the axial bore.
		if (boreAxis != stemAxis && depth == CENTER)
			return false;
		AxisDirection end = depth < CENTER ? AxisDirection.NEGATIVE : AxisDirection.POSITIVE;
		Direction side = Direction.fromAxisAndDirection(boreAxis, end);
		return (openings & sideBit(side)) != 0;
	}
}
