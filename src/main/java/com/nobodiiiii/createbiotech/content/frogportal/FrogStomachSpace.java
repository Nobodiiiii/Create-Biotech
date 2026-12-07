package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractValveBlock.Quadrant;
import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock.Part;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/**
 * Pure geometry + builder for the private rooms in the Frog Stomach dimension. Each space index maps
 * to a fixed, non-overlapping room laid out on a grid so coordinates stay bounded. A room is a hollow
 * rectangular prism walled with the indestructible {@link CBBlocks#FROG_STOMACH_WALL} and lined
 * with generated living terrain. Its north wall contains a high, pre-activated mouth portal and its
 * south wall contains a low, slimeball-activated tail portal.
 */
public final class FrogStomachSpace {

	/** Empty blocks left between adjacent rooms. */
	private static final int GAP = 16;
	/** Rooms per grid row before wrapping to the next row of the layout. */
	private static final int ROW = 4096;
	/** Y of the room's floor shell. */
	private static final int BASE_Y = 0;
	private static final int PORTAL_SECTION_SIZE = 16;
	// The mouth, legacy tail, and the terrain envelope all use the original four-block span.
	static final int PORTAL_SIZE = 4;
	private static final int TAIL_PORTAL_SIZE = 2;
	private static final int PORTAL_SECTION_PADDING = (PORTAL_SECTION_SIZE - PORTAL_SIZE) / 2;
	static final int PORTAL_CLEARANCE_DEPTH = 5;
	private static final int MIN_INITIAL_SLIMES = 3;
	private static final int INITIAL_SLIME_VARIATION = 3;
	private static final double MOUTH_ENTRY_SPEED = 0.5d;

	private FrogStomachSpace() {}

	public enum PortalType {
		MOUTH,
		TAIL
	}

	/** Horizontal edge length of a room in blocks, from server config (default 48 = 3x3 chunks). */
	public static int width() {
		return Math.max(PORTAL_SECTION_SIZE, CBConfigs.SERVER.frogStomach.width.get());
	}

	/** Vertical height of a room in blocks, from server config (default 32). */
	public static int height() {
		return Math.max(PORTAL_SECTION_SIZE, CBConfigs.SERVER.frogStomach.height.get());
	}

	/** Lowest-corner (min x/y/z) block position of the room for {@code index}. */
	public static BlockPos origin(long index) {
		int spacing = width() + GAP;
		int col = (int) Math.floorMod(index, (long) ROW);
		int row = (int) Math.floorDiv(index, (long) ROW);
		return new BlockPos(col * spacing, BASE_Y, row * spacing);
	}

	/** Minimum X/Y of the 2x2 tail exit, at the original walkway height. */
	public static BlockPos tailPortalPos(long index) {
		return legacyTailPortalPos(index).east((PORTAL_SIZE - TAIL_PORTAL_SIZE) / 2);
	}

	/** Bottom-left block of the 4x4 mouth entrance, centred in the upper 16x16 wall section. */
	public static BlockPos mouthPortalPos(long index) {
		return portalPos(origin(index), width(), height(), PortalType.MOUTH);
	}

	private static BlockPos legacyTailPortalPos(long index) {
		return portalPos(origin(index), width(), height(), PortalType.TAIL);
	}

	/** Original terrain envelope, including the existing floor and walkway datum. */
	static BlockPos portalPos(BlockPos origin, int width, int height, PortalType type) {
		int x = portalSectionX(origin, width);
		return type == PortalType.MOUTH
			? new BlockPos(x, origin.getY() + height - PORTAL_SECTION_SIZE + PORTAL_SECTION_PADDING,
				origin.getZ() + 1)
			: new BlockPos(x, origin.getY() + PORTAL_SECTION_PADDING, origin.getZ() + width - 2);
	}

	/** Exact centre of the mouth portal, used by everything entering through the Giant Frog's mouth. */
	public static Vec3 mouthPortalCenter(long index) {
		BlockPos portal = mouthPortalPos(index);
		return new Vec3(portal.getX() + PORTAL_SIZE / 2.0d,
			portal.getY() + PORTAL_SIZE / 2.0d, portal.getZ() + 0.5d);
	}

	private static int portalSectionX(BlockPos origin, int width) {
		return origin.getX() + (width - PORTAL_SECTION_SIZE) / 2 + PORTAL_SECTION_PADDING;
	}

	/** The southward impulse applied after an entity or item arrives through the mouth. */
	public static Vec3 mouthEntryVelocity() {
		return Vec3.atLowerCornerOf(Direction.SOUTH.getNormal())
			.scale(MOUTH_ENTRY_SPEED);
	}

	public static long spaceIndexFromDigestiveTractPos(BlockPos pos) {
		long index = spaceIndexAt(pos);
		return index >= 0 && portalTypeFromDigestiveTractPos(index, pos) != null ? index : -1L;
	}

	/** Returns the room containing {@code pos}, or {@code -1} when it lies in a grid gap. */
	static long spaceIndexAt(BlockPos pos) {
		return spaceIndexAt(pos, width());
	}

	public static long spaceIndexAt(BlockPos pos, int width) {
		return spaceIndexAt(pos, width, width + GAP);
	}

	static long spaceIndexInChunk(ChunkPos chunk) {
		// Every room and every gap is at least one chunk wide. If a room overlaps
		// this chunk, one of the chunk's corners is in that room and only that room.
		int width = width();
		BlockPos.MutableBlockPos corner = new BlockPos.MutableBlockPos();
		for (int x : new int[] { chunk.getMinBlockX(), chunk.getMaxBlockX() }) {
			for (int z : new int[] { chunk.getMinBlockZ(), chunk.getMaxBlockZ() }) {
				long index = spaceIndexAt(corner.set(x, BASE_Y, z), width);
				if (index >= 0)
					return index;
			}
		}
		return -1;
	}

	private static long spaceIndexAt(BlockPos pos, int width, int spacing) {
		long col = Math.floorDiv(pos.getX(), spacing);
		long row = Math.floorDiv(pos.getZ(), spacing);
		if (col < 0 || col >= ROW || row < 0)
			return -1L;
		int localX = Math.floorMod(pos.getX(), spacing);
		int localZ = Math.floorMod(pos.getZ(), spacing);
		return localX < width && localZ < width ? row * ROW + col : -1L;
	}

	/** Returns local coordinates within the outer room bounds, including the shell. */
	@Nullable
	public static BlockPos localPos(BlockPos pos, int width, int height) {
		int spacing = width + GAP;
		int localY = pos.getY() - BASE_Y;
		if (localY < 0 || localY >= height || spaceIndexAt(pos, width, spacing) < 0)
			return null;
		return new BlockPos(Math.floorMod(pos.getX(), spacing), localY, Math.floorMod(pos.getZ(), spacing));
	}

	@Nullable
	public static PortalType portalTypeFromDigestiveTractPos(long index, BlockPos pos) {
		if (portalLayout(index, PortalType.MOUTH).contains(pos))
			return PortalType.MOUTH;
		if (portalLayout(index, PortalType.TAIL).contains(pos) || legacyTailLayout(index).contains(pos))
			return PortalType.TAIL;
		return null;
	}

	/** Checks the shell, both wall rings, and the permanently active mouth portal. */
	public static boolean isBuilt(ServerLevel level, long index) {
		if (!level.getBlockState(origin(index)).is(CBBlocks.FROG_STOMACH_WALL.get()))
			return false;
		PortalLayout mouth = portalLayout(index, PortalType.MOUTH);
		return hasFrame(level, mouth, false, true) && isPortalOpen(level, mouth)
			&& hasTail(level, index, portalLayout(index, PortalType.TAIL));
	}

	/**
	 * Build (or repair) the room for {@code index}: force-loads the covered chunks, places the six
	 * indestructible wall faces, optionally generates the mucosa ecology for a newly allocated room,
	 * and places a pre-activated high mouth portal plus an inactive low tail portal. Repairing an
	 * existing room deliberately leaves player changes to its interior untouched.
	 */
	public static void buildRoom(ServerLevel level, long index, boolean generateEcology) {
		int width = width();
		int height = height();
		BlockPos o = origin(index);
		int minX = o.getX(), minY = o.getY(), minZ = o.getZ();
		int maxX = minX + width - 1, maxY = minY + height - 1, maxZ = minZ + width - 1;

		for (int cx = minX >> 4; cx <= (maxX >> 4); cx++)
			for (int cz = minZ >> 4; cz <= (maxZ >> 4); cz++)
				level.getChunk(cx, cz);

		BlockState wall = CBBlocks.FROG_STOMACH_WALL.get().defaultBlockState();
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; x++)
			for (int y = minY; y <= maxY; y++)
				for (int z = minZ; z <= maxZ; z++) {
					boolean shell = x == minX || x == maxX || y == minY || y == maxY || z == minZ || z == maxZ;
					if (shell) {
						p.set(x, y, z);
						level.setBlock(p, wall, Block.UPDATE_CLIENTS);
					}
				}

		PortalLayout tail = portalLayout(index, PortalType.TAIL);
		PortalLayout mouth = portalLayout(index, PortalType.MOUTH);
		// Repairing another part of the room must not reset either generation of tail exit.
		if (generateEcology || !hasTail(level, index, tail)) {
			clearPortalAccess(level, tail);
			placeWallRing(level, tail, false);
			placeTailValve(level, tail);
		}
		clearPortalAccess(level, mouth);
		placeWallRing(level, mouth, true);
		activatePortal(level, index, PortalType.MOUTH, mouth, false);

		// Remove the old, single floor portal when an existing room is migrated to the walled exit.
		BlockPos legacyPortal = o.offset(2, 1, 2);
		if (level.getBlockState(legacyPortal).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
			level.setBlock(legacyPortal, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);

		if (generateEcology) {
			FrogStomachEcology.generate(level, index, o, width, height);
			spawnInitialSlimes(level, o, width, height);
		}
	}

	private static void spawnInitialSlimes(ServerLevel level, BlockPos origin, int width, int height) {
		RandomSource random = level.getRandom();
		int targetCount = MIN_INITIAL_SLIMES + random.nextInt(INITIAL_SLIME_VARIATION);
		List<BlockPos> spawnPositions = findSlimeSpawnPositions(level, origin, width, height, true);
		if (spawnPositions.size() < targetCount)
			spawnPositions.addAll(findSlimeSpawnPositions(level, origin, width, height, false));

		int spawned = 0;
		while (spawned < targetCount && !spawnPositions.isEmpty()) {
			BlockPos spawnPos = spawnPositions.remove(random.nextInt(spawnPositions.size()));
			if (EntityType.SLIME.spawn(level, spawnPos, MobSpawnType.STRUCTURE) != null)
				spawned++;
		}
	}

	private static List<BlockPos> findSlimeSpawnPositions(ServerLevel level, BlockPos origin, int width,
		int height, boolean ecologySurfaceOnly) {
		List<BlockPos> positions = new ArrayList<>();
		BlockPos.MutableBlockPos spawnPos = new BlockPos.MutableBlockPos();
		int maxSpawnY = origin.getY() + Math.min(height - 2,
			FrogStomachTerrain.maximumFloorY(width, height) + FrogStomachEcology.MAX_MOUND_HEIGHT + 1);
		for (int x = origin.getX() + 1; x < origin.getX() + width - 1; x++)
			for (int z = origin.getZ() + 1; z < origin.getZ() + width - 1; z++)
				for (int y = origin.getY() + 1; y <= maxSpawnY; y++) {
					spawnPos.set(x, y, z);
					BlockState support = level.getBlockState(spawnPos.below());
					boolean validSupport = ecologySurfaceOnly
						? support.is(CBBlocks.FROG_STOMACH_SECRETION.get())
						: support.is(CBBlocks.FROG_STOMACH_WALL.get())
							|| support.is(CBBlocks.FROG_STOMACH_MUCOSA.get())
							|| support.is(CBBlocks.FROG_STOMACH_FOLD.get());
					if (validSupport && level.getBlockState(spawnPos).isAir()
						&& level.getBlockState(spawnPos.above()).isAir())
						positions.add(spawnPos.immutable());
				}
		return positions;
	}

	private static void clearPortalAccess(ServerLevel level, PortalLayout layout) {
		BlockState air = Blocks.AIR.defaultBlockState();
		for (int depth = 1; depth <= PORTAL_CLEARANCE_DEPTH; depth++)
			for (BlockPos framePos : layout.footprint()) {
				BlockPos accessPos = framePos.relative(layout.facing(), depth);
				if (!isVine(level.getBlockState(accessPos)))
					level.setBlock(accessPos, air, Block.UPDATE_CLIENTS);
			}
	}

	/** Prevents generated folds and fungi from intruding into either portal's framed approach. */
	static boolean isPortalApproachProtected(long index, BlockPos pos) {
		// The legacy approach contains the new tail approach and still needs protection in old saves.
		return portalLayout(index, PortalType.MOUTH).protectsApproach(pos)
			|| legacyTailLayout(index).protectsApproach(pos);
	}

	private static boolean isVine(BlockState state) {
		return state.is(Blocks.VINE)
			|| state.is(Blocks.CAVE_VINES)
			|| state.is(Blocks.CAVE_VINES_PLANT)
			|| state.is(Blocks.WEEPING_VINES)
			|| state.is(Blocks.WEEPING_VINES_PLANT)
			|| state.is(Blocks.TWISTING_VINES)
			|| state.is(Blocks.TWISTING_VINES_PLANT);
	}

	/**
	 * Activates the generated room exit containing {@code filledWallPos}, if every digestive-tract
	 * wall block has received a slimeball.
	 */
	public static boolean tryActivatePortal(ServerLevel level, BlockPos filledWallPos) {
		if (!level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return false;
		long index = spaceIndexAt(filledWallPos);
		if (index < 0)
			return false;

		PortalLayout tail = portalLayout(index, PortalType.TAIL);
		PortalLayout exit = legacyTailLayout(index);
		if (hasFrame(level, tail, true, false)) {
			if (!hasTailPanels(level, tail) || !hasFrame(level, tail, true, true))
				return false;
			exit = tail;
		} else if (!hasFrame(level, exit, false, true)) {
			return false;
		}
		Part part = exit.partAt(filledWallPos);
		if (part == null || part.isCorner() || isPortalOpen(level, exit))
			return false;

		activatePortal(level, index, PortalType.TAIL, exit, true);
		return true;
	}

	private static boolean hasTail(ServerLevel level, long index, PortalLayout tail) {
		return (hasFrame(level, tail, true, false) && hasTailPanels(level, tail))
			|| hasFrame(level, legacyTailLayout(index), false, false);
	}

	private static boolean hasTailPanels(ServerLevel level, PortalLayout tail) {
		for (BlockPos pos : tail.interior()) {
			BlockState state = level.getBlockState(pos);
			if (!state.is(CBBlocks.FROG_DIGESTIVE_TRACT_VALVE.get()) && !state.is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
				return false;
		}
		return true;
	}

	private static boolean hasFrame(ServerLevel level, PortalLayout layout, boolean requireCorners, boolean filled) {
		for (BlockPos pos : layout.footprint()) {
			Part part = layout.partAt(pos);
			if (part == null || part.isCorner() && !requireCorners)
				continue;
			BlockState state = level.getBlockState(pos);
			if (!state.is(CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get()))
				return false;
			Part actualPart = state.getValue(FrogDigestiveTractWallBlock.PART);
			if (actualPart.isCorner() != part.isCorner() || requireCorners && actualPart != part
				|| filled && !part.isCorner() && !state.getValue(FrogDigestiveTractWallBlock.HAS_SLIME))
				return false;
		}
		return true;
	}

	private static boolean isPortalOpen(ServerLevel level, PortalLayout layout) {
		for (BlockPos pos : layout.interior())
			if (!level.getBlockState(pos).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
				return false;
		return true;
	}

	private static void placeWallRing(ServerLevel level, PortalLayout layout, boolean activated) {
		BlockState wall = CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get()
			.defaultBlockState()
			.setValue(FrogDigestiveTractWallBlock.FACING, layout.facing());
		for (BlockPos pos : layout.footprint()) {
			Part part = layout.partAt(pos);
			if (part != null)
				level.setBlock(pos, wall.setValue(FrogDigestiveTractWallBlock.PART, part)
					.setValue(FrogDigestiveTractWallBlock.HAS_SLIME, activated && !part.isCorner()), Block.UPDATE_CLIENTS);
		}
	}

	private static void placeTailValve(ServerLevel level, PortalLayout tail) {
		BlockState valve = CBBlocks.FROG_DIGESTIVE_TRACT_VALVE.get().defaultBlockState()
			.setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X);
		for (BlockPos pos : tail.interior()) {
			// From north, world east is screen left.
			Quadrant quadrant = Quadrant.at(pos.getX() > tail.anchor().getX(), pos.getY() > tail.anchor().getY());
			level.setBlock(pos, valve.setValue(FrogDigestiveTractValveBlock.QUADRANT, quadrant), Block.UPDATE_CLIENTS);
		}
	}

	private static void activatePortal(ServerLevel level, long index, PortalType type, PortalLayout layout,
		boolean playEffect) {
		BlockState portal = CBBlocks.FROG_DIGESTIVE_TRACT.get()
			.defaultBlockState()
			.setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X);
		for (BlockPos portalPos : layout.interior()) {
			level.setBlock(portalPos, portal, Block.UPDATE_CLIENTS);
			if (level.getBlockEntity(portalPos) instanceof FrogDigestiveTractBlockEntity digestiveTract)
				digestiveTract.setBinding(index, type);
		}
		if (playEffect)
			level.globalLevelEvent(1038,
				layout.anchor().offset(layout.size() / 2, layout.size() / 2, 0), 0);
	}

	private static PortalLayout portalLayout(long index, PortalType type) {
		return type == PortalType.MOUTH
			? new PortalLayout(mouthPortalPos(index), PORTAL_SIZE, Direction.SOUTH)
			: new PortalLayout(tailPortalPos(index), TAIL_PORTAL_SIZE, Direction.NORTH);
	}

	private static PortalLayout legacyTailLayout(long index) {
		return new PortalLayout(legacyTailPortalPos(index), PORTAL_SIZE, Direction.NORTH);
	}

	private record PortalLayout(BlockPos anchor, int size, Direction facing) {

		Iterable<BlockPos> interior() {
			return BlockPos.betweenClosed(anchor, anchor.offset(size - 1, size - 1, 0));
		}

		Iterable<BlockPos> footprint() {
			return BlockPos.betweenClosed(anchor.offset(-1, -1, 0), anchor.offset(size, size, 0));
		}

		boolean contains(BlockPos pos) {
			return pos.getZ() == anchor.getZ() && containsInPlane(pos);
		}

		boolean protectsApproach(BlockPos pos) {
			int depth = (pos.getZ() - anchor.getZ()) * facing.getStepZ();
			return depth >= 1 && depth <= PORTAL_CLEARANCE_DEPTH && containsInPlane(pos);
		}

		private boolean containsInPlane(BlockPos pos) {
			int x = pos.getX() - anchor.getX();
			int y = pos.getY() - anchor.getY();
			return x >= -1 && x <= size && y >= -1 && y <= size;
		}

		@Nullable
		Part partAt(BlockPos pos) {
			if (!contains(pos))
				return null;
			int x = pos.getX() - anchor.getX();
			int y = pos.getY() - anchor.getY();
			boolean side = x == -1 || x == size;
			boolean left = facing == Direction.NORTH ? x == size : x == -1;
			if (y == -1)
				return side ? (left ? Part.CORNER_BL : Part.CORNER_BR) : Part.BOTTOM;
			if (y == size)
				return side ? (left ? Part.CORNER_TL : Part.CORNER_TR) : Part.TOP;
			return side ? (left ? Part.LEFT : Part.RIGHT) : null;
		}
	}
}
