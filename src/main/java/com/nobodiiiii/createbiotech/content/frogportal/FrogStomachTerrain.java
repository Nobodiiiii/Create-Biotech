package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace.PortalType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.synth.SimplexNoise;

/** Room-local terrain. The shape is sampled in the proportions of the 48 × 48 × 32 reference. */
final class FrogStomachTerrain {

	enum Cell {
		AIR, MUCOSA, FOLD_Y, FOLD_X, WATER, SPRING_WATER;

		boolean isLining() {
			return this == MUCOSA || this == FOLD_Y || this == FOLD_X;
		}
	}

	private static final Cell[] CELL_TYPES = Cell.values();
	private static final Direction[] FACES = Direction.values();
	private static final double WALKWAY_CLEARANCE_THRESHOLD = 0.8d;

	final int edge;
	final int top;
	final double centerX;
	final int waterY;

	private final double scale;
	private final double verticalScale;
	private final BlockPos mouth;
	private final BlockPos tail;
	private final int portalProtectionDepth;
	private final boolean waterfallOnWest;
	private final int fallStart;
	private final int fallEnd;
	private final int springY;
	private final int springZ;
	private final int springOutlets;
	private final int springJoinHeight;
	private final double fallRadius;
	private final double fallPhase;
	private final double fallBedExponent;
	private final SimplexNoise terrainNoise;
	private final SimplexNoise shoreNoise;
	private final SimplexNoise liningNoise;
	private final FrogStomachFoldGeometry.Arch springArch;
	private final Column[][] columns;
	private final double[] domeHeight;
	private final double[] ribStrength;
	private final byte[] wallProfile;

	FrogStomachTerrain(int width, int height, RandomSource random) {
		edge = width - 1;
		top = height - 1;
		scale = edge / 47.0d;
		verticalScale = top / 31.0d;
		mouth = FrogStomachSpace.portalPos(BlockPos.ZERO, width, height, PortalType.MOUTH);
		tail = FrogStomachSpace.portalPos(BlockPos.ZERO, width, height, PortalType.TAIL);
		portalProtectionDepth = Math.max(FrogStomachSpace.PORTAL_CLEARANCE_DEPTH + 1, Mth.ceil(horizontal(7.5d)));
		centerX = mouth.getX() + (FrogStomachSpace.PORTAL_SIZE - 1) / 2.0d;
		waterY = waterLevel(width, height);
		int exitFloor = tail.getY() - 2;
		int approachStart = tail.getZ() - FrogStomachSpace.PORTAL_CLEARANCE_DEPTH;
		int dryRun = 2 + 2 * Math.max(0, waterY - exitFloor);
		int southBank = approachStart - dryRun;

		waterfallOnWest = random.nextBoolean();
		fallStart = Math.max(3, z(Mth.lerp(random.nextDouble(), 4.6d, 6.1d)));
		springY = width >= 24 && height >= 21
			? Math.clamp(y(Mth.lerp(random.nextDouble(), 16.3d, 18.2d)), waterY + 5,
				Math.min(top - 5, waterY + Math.max(7, z(18))))
			: 0;
		fallRadius = Math.max(3.0d, horizontal(Mth.lerp(random.nextDouble(), 6.1d, 7.4d)));
		fallPhase = random.nextDouble() * 2.0d * Math.PI;
		fallBedExponent = Mth.lerp(random.nextDouble(), 1.35d, 1.65d);

		double poolX = Mth.lerp(random.nextDouble(), 18.0d, 20.0d);
		double poolZ = Mth.lerp(random.nextDouble(), 17.3d, 19.1d);
		double poolRadiusX = Mth.lerp(random.nextDouble(), 10.7d, 12.1d);
		double poolRadiusZ = Mth.lerp(random.nextDouble(), 10.0d, 11.7d);
		int islandX = x(Mth.lerp(random.nextDouble(), 20.7d, 22.2d));
		int islandZ = Math.max(mouth.getZ() + FrogStomachSpace.PORTAL_CLEARANCE_DEPTH + 1,
			z(Mth.lerp(random.nextDouble(), 19.4d, 21.2d)));
		double isletRadius = Mth.lerp(random.nextDouble(), 2.6d, 3.4d);
		terrainNoise = new SimplexNoise(random);
		shoreNoise = new SimplexNoise(random);
		liningNoise = new SimplexNoise(random);
		FrogStomachFoldGeometry.Arch[] arches = FrogStomachFoldGeometry.arches(
			mouth.getZ() + portalProtectionDepth + 1, tail.getZ() - portalProtectionDepth);
		ribStrength = new double[width];
		for (FrogStomachFoldGeometry.Arch arch : arches)
			for (int z = arch.startZ(); z < arch.endZ(); z++)
				ribStrength[z] = arch.strength(z);
		springArch = arches.length == 0 ? null : arches[(arches.length - 1) / 2];
		springZ = springArch == null ? (mouth.getZ() + tail.getZ()) / 2 : Mth.floor(springArch.centerZ());
		springOutlets = springY == 0 ? 0 : random.nextInt(1, 4);
		springJoinHeight = Math.max(3, y(4));
		fallEnd = springY == 0 ? fallStart
			: fallStart + Math.min(Math.max(3, z(8)), (springY - waterY) * 3 / 2);

		domeHeight = new double[height];
		for (int y = 1; y < top; y++) {
			double referenceY = y / verticalScale;
			domeHeight[y] = Math.pow(Math.max(0.0d, (referenceY - 14.5d) / 15.6d), 2.3d);
		}

		columns = new Column[width][width];
		for (int x = 1; x < edge; x++)
			for (int z = 1; z < edge; z++) {
				double sx = fromWaterSide(x) / scale;
				double sz = z / scale;
				double shore = shoreNoise.getValue(sx / 10.5d, sz / 10.5d);
				double warp = shoreNoise.getValue(sx / 10.5d + 4.2d, sz / 10.5d - 3.7d);
				double lagoon = Math.hypot((sx - poolX) / poolRadiusX + shore * 0.16d,
					(sz - poolZ) / poolRadiusZ + warp * 0.16d);
				double innerBend = 2.0d - ellipse(sx, sz, poolX + 12.5d, poolZ + 5.8d, 6.1d, 8.3d);
				double fallBay = ellipse(sx, sz, fallEnd / scale + 1.4d, springZ / scale, 5.1d, 5.5d);
				double pool = Math.max(lagoon, innerBend);
				if (springY > 0)
					pool = Math.min(pool, fallBay + shore * 0.07d);
				pool = Math.min(pool, ellipse(x / scale, sz, islandX / scale, islandZ / scale,
					isletRadius + 2.8d, isletRadius + 2.3d));
				// A dry transverse bank holds the pool above the fixed-height exit threshold.
				if (waterY > exitFloor)
					pool = Math.max(pool, 1.0d + (z - southBank - 0.5d) / Math.max(1.0d, horizontal(3)));
				double island = ellipse(x / scale, sz, islandX / scale, islandZ / scale, isletRadius,
					isletRadius * 0.85d) + shore * 0.09d;
				columns[x][z] = createColumn(x, z, sx, sz, pool, island, width, height);
			}
		wallProfile = new byte[width * width * height];
		for (int x = 1; x < edge; x++)
			for (int z = 1; z < edge; z++) {
				Column column = columns[x][z];
				int floor = column.wet() ? waterY : column.floor();
				for (int y = floor + 1; y < top; y++)
					if (!inWatercourse(column, y) && !protectedAir(x, y, z))
						wallProfile[profileIndex(x, y, z)] = (byte) liningCell(x, y, z).ordinal();
			}
	}

	static int maximumFloorY(int width, int height) {
		return Math.min(height - 5, waterLevel(width, height) + Mth.ceil(5.0d * reliefScale(width, height)));
	}

	private static int waterLevel(int width, int height) {
		return Math.clamp(Math.round(5.0f * (height - 1) / 31.0f), 3, Math.max(3, width / 5));
	}

	private static double reliefScale(int width, int height) {
		return Math.clamp(Math.min((height - 1) / 31.0d, width / 34.0d), 0.48d, 3.0d);
	}

	private Column createColumn(int x, int z, double sx, double sz, double pool, double island,
		int width, int height) {
		double relief = reliefScale(width, height);
		double border = Math.min(Math.min(x, edge - x), Math.min(z, edge - z)) / scale;
		double ground = 1.0d + 2.0d * (1.0d - smoothstep(1, 10.5d, border))
			+ 1.6d * smoothstep(27, 42, sx) + 0.8d * smoothstep(30, 43, sz)
			+ 1.15d * terrainNoise.getValue(sx / 12.5d, sz / 12.5d)
			+ 0.35d * terrainNoise.getValue(sx / 5.8d, sz / 5.8d);
		// Vary the width of the water-level shelf along the shore in room-local coordinates.
		double shoreBuffer = 0.14d + 0.12d * shoreNoise.getValue(sx / 7.5d + 8.2d, sz / 7.5d - 6.1d);
		double bankHeight = Mth.lerp(smoothstep(1.0d, 1.32d, pool), 0.5d, ground);
		double bankRise = smoothstep(1.0d, 1.0d + shoreBuffer, pool);
		int maximum = maximumFloorY(width, height);
		int floor = Math.clamp(waterY + round(relief * bankHeight * bankRise), waterY, maximum);
		boolean wet = pool < 1.0d;
		boolean islet = wet && island < 1.0d;
		if (wet) {
			int depth = Math.clamp(round(1.0d + (1.0d - pool * pool) * 2.9d * relief
				+ terrainNoise.getValue(sx / 7.5d + 12, sz / 7.5d) * 0.35d), 1, waterY - 1);
			floor = waterY - depth;
			if (islet) {
				int islandHeight = width >= 24 && island < 0.48d ? 2
					: round(smoothstep(0.0d, shoreBuffer * 2.0d, 1.0d - island));
				floor = waterY + islandHeight;
				wet = false;
			}
		}

		double walkway = walkwayWeight(x, z);
		if (walkway > 0.0d) {
			int threshold = tail.getY() - 2;
			int portalFloor = Math.min(waterY + 1,
				threshold + Math.max(0, tail.getZ() - FrogStomachSpace.PORTAL_CLEARANCE_DEPTH - z + 1) / 2);
			floor = round(Mth.lerp(walkway, floor, portalFloor));
			wet = wet && floor < waterY && walkway < 0.8d;
		}
		if (z >= tail.getZ() - FrogStomachSpace.PORTAL_CLEARANCE_DEPTH && insidePortalWidth(x, tail)) {
			floor = tail.getY() - 2;
			wet = false;
		}
		FallColumn fall = waterfallColumn(x, z, floor);
		if (fall != null)
			floor = fall.floor();
		if (fall != null && fall.channel() && floor < waterY)
			wet = true;
		double nx = Math.abs((x - edge / 2.0d) / horizontal(22.4d));
		double nz = Math.abs((z - edge / 2.0d) / horizontal(22.4d));
		double domeBase = Math.pow(Math.pow(nx, 3.4d) + Math.pow(nz, 3.4d), 2.6d / 3.4d);
		wet = wet && floor < waterY;
		return new Column(floor, wet, islet && !wet, fall, domeBase, nx);
	}

	private FallColumn waterfallColumn(int x, int z, int floor) {
		if (springY == 0)
			return null;
		int inward = fromWaterSide(x);
		boolean outlet = inOutletRow(z);
		if (inward == fallStart && outlet)
			return new FallColumn(springY - 1, true);
		if (inward == fallStart - 1 && outlet)
			return new FallColumn(Math.max(floor, springY + 1), false);
		if (inward == fallStart && (inOutletRow(z - 1) || inOutletRow(z + 1)))
			return new FallColumn(Math.max(floor, springY), false);

		double progress = Math.clamp((inward - fallStart) / (double) (fallEnd - fallStart), 0.0d, 1.0d);
		double center = springZ + Math.min(1.35d, 0.95d * scale)
			* (Math.sin(progress * Math.PI * 2.1d + fallPhase) - Math.sin(fallPhase)) * 0.5d;
		double side = Math.abs(z - center);
		if (side > fallRadius + 1 || inward > fallEnd + Math.max(1, z(2)))
			return null;

		double bell = Math.pow(Math.max(0.0d, 1.0d - (side / fallRadius) * (side / fallRadius)), 1.65d);
		double valleyWidth = Math.max(0.9d, horizontal(1.15d + 1.0d * progress));
		int bed = waterY - 1 + Mth.floor((springY - waterY) * Math.pow(1.0d - progress, fallBedExponent));
		if (inward > fallStart && (side <= valleyWidth || inward == fallStart + 1 && outlet)) {
			// Every successive cross-section overlaps its neighbour and leads downhill into the bay.
			return new FallColumn(bed < waterY ? Math.min(floor, bed) : bed, true);
		}

		double fade = 1.0d - smoothstep(fallEnd - 1, fallEnd + Math.max(1, z(2)), inward);
		double shoulder = (2.5d + Math.min(2.0d, scale)) * fade;
		int slope = round(Mth.lerp(bell, floor, bed + shoulder));
		if (side <= valleyWidth + 1 && inward < fallEnd && bed >= waterY)
			slope = Math.max(slope, bed + 1);
		return new FallColumn(Math.max(floor, slope), false);
	}

	private boolean inOutletRow(int z) {
		int first = springZ - springOutlets / 2;
		return z >= first && z < first + springOutlets;
	}

	private boolean inWatercourse(Column column, int y) {
		return column.fall() != null && column.fall().channel() && y <= springY + 1;
	}

	private Cell waterfallFill(int y, int z) {
		if (ribStrength[z] == 0.0d)
			return Cell.MUCOSA;
		double height = (y - waterY) / (double) (springY - waterY);
		double edge = smoothstep(0.0d, fallRadius, Math.abs(z - springZ));
		double transition = 0.30d + 0.47d * edge
			+ 0.10d * liningNoise.getValue(z / horizontal(3.0d), y / (verticalScale * 4.0d));
		return height >= transition ? Cell.FOLD_Y : Cell.MUCOSA;
	}

	private boolean alongSpringJoin(int x, int y, int z) {
		int rise = y - springY;
		if (springY == 0 || springArch == null || !springArch.contains(z) || rise < 1 || rise > springJoinHeight
			|| fromWaterSide(x) > fallStart + z(4))
			return false;
		double progress = (rise - 1.0d) / (springJoinHeight - 1.0d);
		double outletCenter = springOutlets == 2 ? springZ - 0.5d : springZ;
		double center = Mth.lerp(progress, outletCenter, springArch.centerZ());
		double width = Math.max(1.15d, horizontal(Mth.lerp(progress, 2.1d, 1.35d)));
		return Math.abs(z - center) <= width;
	}

	Cell cell(int x, int y, int z) {
		Column column = columns[x][z];
		if (protectedAir(x, y, z))
			return Cell.AIR;
		if (x == 1 || x == edge - 1 || z == 1 || z == edge - 1 || y == top - 1)
			return Cell.MUCOSA;
		if (y <= column.floor())
			return column.fall() != null && y > waterY ? waterfallFill(y, z) : Cell.MUCOSA;
		if (y <= waterY && column.wet())
			return Cell.WATER;
		// Taper the blocks over the outlets within the middle fold.
		boolean springJoin = alongSpringJoin(x, y, z);
		if (springJoin && fromWaterSide(x) <= fallStart)
			return Cell.FOLD_Y;
		if (inWatercourse(column, y)) {
			if (y == springY && fromWaterSide(x) == fallStart && inOutletRow(z))
				return Cell.SPRING_WATER;
			return Cell.AIR;
		}

		// Back the original wall and fold profile with mucosa. Move its exposed surface one block
		// into the cavity, using the fold material where a crest reaches the new surface.
		if (wallProfile[profileIndex(x, y, z)] != Cell.AIR.ordinal())
			return springJoin ? Cell.FOLD_Y : Cell.MUCOSA;
		// Keep axial gaps clear when the exposed lining is expanded by one block.
		boolean canReceiveFold = ribStrength[z] > 0.0d || z - mouth.getZ() <= portalProtectionDepth
			|| tail.getZ() - z <= portalProtectionDepth;
		Cell lining = Cell.AIR;
		for (Direction face : FACES) {
			Cell neighbour = CELL_TYPES[wallProfile[profileIndex(x + face.getStepX(), y + face.getStepY(),
				z + face.getStepZ())]];
			if (canReceiveFold && (neighbour == Cell.FOLD_X || neighbour == Cell.FOLD_Y))
				return neighbour;
			if (neighbour.isLining())
				lining = Cell.MUCOSA;
		}
		return springJoin && lining == Cell.MUCOSA ? Cell.FOLD_Y : lining;
	}

	boolean isCeilingLayer(int y) {
		// Include the backing cap and its expanded inner surface, scaled with the room height.
		return y >= Math.min(top - 2, y(30) - 1);
	}

	private int profileIndex(int x, int y, int z) {
		return (x * (edge + 1) + z) * (top + 1) + y;
	}

	private Cell liningCell(int x, int y, int z) {
		if (y >= y(30))
			return Cell.MUCOSA;
		Column column = columns[x][z];
		double base = column.domeBase() + domeHeight[y];
		if (base < 0.52d)
			return Cell.AIR;
		if (base > 1.39d)
			return Cell.MUCOSA;
		double sx = x / scale;
		double sy = y / verticalScale;
		double sz = z / scale;
		double field = Math.pow(base, 0.4d) + liningNoise.getValue(sx / 10.5d, sy / 9.5d, sz / 10.5d) * 0.054d
			+ liningNoise.getValue(sx / 5.2d + 7.1d, sy / 5.2d - 3.3d, sz / 5.2d + 5.9d) * 0.019d;
		double ribs = ribStrength[z] * (0.070d + 0.075d * smoothstep(0.20d, 0.82d, column.sideRadius()));
		double throat = portalArch(x, y, z - mouth.getZ(), mouth, 0.17d);
		double pylorus = portalArch(x, y, tail.getZ() - z, tail, 0.20d);
		double crest = Math.max(ribs, Math.max(throat, pylorus));
		field += crest;
		if (field < 0.972d)
			return Cell.AIR;
		if (crest < 0.044d || field >= 1.12d)
			return Cell.MUCOSA;
		int mouthY = y - mouth.getY();
		boolean acrossPortal = Math.abs(x - centerX) <= Math.max(3, z(4))
			&& (throat > ribs && (mouthY < 0 || mouthY >= FrogStomachSpace.PORTAL_SIZE)
				|| pylorus > ribs && y >= tail.getY() + FrogStomachSpace.PORTAL_SIZE);
		boolean across = sy >= 23.0d && column.sideRadius() < 0.76d || acrossPortal;
		return across ? Cell.FOLD_X : Cell.FOLD_Y;
	}

	private double portalArch(int x, int y, int depth, BlockPos portal, double strength) {
		if (depth < 0 || depth > portalProtectionDepth)
			return 0.0d;
		double radius = Math.clamp(horizontal(5.7d), 4.0d, 10.0d);
		double portalCy = portal.getY() + (FrogStomachSpace.PORTAL_SIZE - 1) / 2.0d;
		double ring = Math.hypot((x - centerX) / radius,
			(y - portalCy) / Math.clamp(4.9d * verticalScale, 3.4d, 8.0d));
		double main = Math.max(0.0d, 1.0d - Math.abs(ring - 1.10d) / 0.45d)
			* (1.0d - smoothstep(0.5d, portalProtectionDepth, depth));
		double outer = Math.max(0.0d, 1.0d - Math.abs(ring - 1.43d) / 0.24d)
			* (1.0d - smoothstep(0.0d, portalProtectionDepth * 0.65d, depth)) * 0.82d;
		return Math.max(main, outer) * strength;
	}

	private boolean protectedAir(int x, int y, int z) {
		return framedSection(x, y, mouth, z - mouth.getZ())
			|| framedSection(x, y, tail, tail.getZ() - z)
			|| z < tail.getZ() && walkwayWeight(x, z) >= WALKWAY_CLEARANCE_THRESHOLD
				&& y > floorY(x, z) && y <= floorY(x, z) + 4;
	}

	private static boolean framedSection(int x, int y, BlockPos portal, int depth) {
		return depth >= 0 && depth <= FrogStomachSpace.PORTAL_CLEARANCE_DEPTH
			&& insidePortalWidth(x, portal)
			&& y >= portal.getY() - 1 && y <= portal.getY() + FrogStomachSpace.PORTAL_SIZE;
	}

	private static boolean insidePortalWidth(int x, BlockPos portal) {
		return x >= portal.getX() - 1 && x <= portal.getX() + FrogStomachSpace.PORTAL_SIZE;
	}

	private boolean nearWaterfall(int x, int y, int z) {
		return columns[x][z].fall() != null && y <= springY + 4;
	}

	boolean canDecorate(int x, int y, int z) {
		return inside(x, y, z) && !protectedAir(x, y, z) && !nearWaterfall(x, y, z);
	}

	boolean inside(int x, int y, int z) {
		return x > 0 && x < edge && z > 0 && z < edge && y > 0 && y < top;
	}

	double walkwayWeight(int x, int z) {
		double start = horizontal(26.5d);
		double longitudinal = smoothstep(start - 1, Math.min(edge - 7, start + Math.max(1.0d, horizontal(4))),
			z);
		return walkwayLateralWeight(x - centerX, scale) * longitudinal;
	}

	/** At the tail wall the old walkway had reached its full width. */
	static boolean isTailWalkwayColumn(int portalXOffset, int roomWidth) {
		double distance = portalXOffset - (FrogStomachSpace.PORTAL_SIZE - 1) / 2.0d;
		return walkwayLateralWeight(distance, (roomWidth - 1) / 47.0d) >= WALKWAY_CLEARANCE_THRESHOLD;
	}

	private static double walkwayLateralWeight(double distance, double scale) {
		double width = Math.max(2.5d, 2.6d * scale);
		return 1.0d - smoothstep(width, width + Math.max(1.1d, 3.4d * scale), Math.abs(distance));
	}

	int floorY(int x, int z) {
		return columns[x][z].floor();
	}

	boolean isLakeOrIsland(int x, int z) {
		if (!inside(x, 1, z))
			return false;
		Column column = columns[x][z];
		return column.wet() || column.island();
	}

	boolean isIsland(int x, int z) {
		return inside(x, 1, z) && columns[x][z].island();
	}

	private int x(double referenceX) {
		return fromWaterSide(z(referenceX));
	}

	int z(double referenceZ) {
		return round(horizontal(referenceZ));
	}

	int y(double referenceY) {
		return round(referenceY * verticalScale);
	}

	double horizontal(double reference) {
		return reference * scale;
	}

	private int fromWaterSide(int x) {
		return waterfallOnWest ? x : edge - x;
	}

	private static double ellipse(double x, double z, double cx, double cz, double rx, double rz) {
		return Math.hypot((x - cx) / rx, (z - cz) / rz);
	}

	private static double smoothstep(double start, double end, double value) {
		double t = Math.clamp((value - start) / (end - start), 0.0d, 1.0d);
		return t * t * (3.0d - 2.0d * t);
	}

	private static int round(double value) {
		return (int) Math.round(value);
	}

	private record FallColumn(int floor, boolean channel) {}

	private record Column(int floor, boolean wet, boolean island, FallColumn fall, double domeBase, double sideRadius) {}
}
