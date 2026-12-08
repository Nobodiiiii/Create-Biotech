package com.nobodiiiii.createbiotech.content.frogportal;

import static com.nobodiiiii.createbiotech.content.frogportal.FrogStomachWallBlock.SKYLIGHT_PASS;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock.Part;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSealedMucosaBlock.Mode;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

/**
 * Pure geometry + builder for the private rooms in the Frog Stomach dimension. Each space index maps
 * to a fixed, non-overlapping room laid out on a grid so coordinates stay bounded. A room is a hollow
 * rectangular prism walled with the indestructible {@link CBBlocks#FROG_STOMACH_WALL} and lined
 * with generated living terrain. Its north wall contains a high, pre-activated mouth portal and its
 * south wall contains a low tail portal, pre-activated in factories and opened with slimeballs in other rooms.
 */
public final class FrogStomachSpace {

	// Existing room indices keep their original coordinates on the positive X side.
	static final long FIRST_SPACED_INDEX = 1L << 32;
	private static final int LEGACY_GAP = 16;
	private static final int ROOM_SPACING = 1024;
	// Leave a grid cell empty between the new layout and X = 0.
	private static final int SPACED_COLUMN_OFFSET = 2;
	/** Rooms per grid row before wrapping to the next row of the layout. */
	private static final int ROW = 4096;
	/** Y of the room's floor shell. */
	private static final int BASE_Y = 0;
	private static final int PORTAL_SECTION_SIZE = 16;
	// The mouth, open tail, and terrain envelope all use the same four-block span.
	static final int PORTAL_SIZE = FrogTailOpeningLayout.OPEN_SIZE;
	private static final int PORTAL_SECTION_PADDING = (PORTAL_SECTION_SIZE - PORTAL_SIZE) / 2;
	static final int PORTAL_CLEARANCE_DEPTH = 5;
	private static final int MIN_INITIAL_SLIMES = 3;
	private static final int INITIAL_SLIME_VARIATION = 3;
	private static final double MOUTH_ENTRY_Y_OFFSET = 0.125d;
	// Players and items have different air drag. Both impulses send them south into the room.
	private static final Vec3 PLAYER_MOUTH_ENTRY_VELOCITY = new Vec3(0.0d, 0.04d, 0.31d);
	private static final Vec3 ITEM_MOUTH_ENTRY_VELOCITY = new Vec3(0.0d, 0.0d, 0.125d);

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
		return origin(index, width());
	}

	static BlockPos origin(long index, int width) {
		boolean spaced = index >= FIRST_SPACED_INDEX;
		long slot = spaced ? index - FIRST_SPACED_INDEX : index;
		int spacing = spacing(spaced, width);
		int col = Math.floorMod(slot, ROW);
		int row = (int) Math.floorDiv(slot, ROW);
		int x = spaced ? -(col + SPACED_COLUMN_OFFSET) * spacing : col * spacing;
		return new BlockPos(x, BASE_Y, row * spacing);
	}

	/** Minimum X/Y of the 4x4 open tail, shared with the original 4x4 exit. */
	public static BlockPos tailPortalPos(long index) {
		return portalPos(origin(index), width(), height(), PortalType.TAIL);
	}

	/** Bottom-left block of the 4x4 mouth entrance, centred in the upper 16x16 wall section. */
	public static BlockPos mouthPortalPos(long index) {
		return portalPos(origin(index), width(), height(), PortalType.MOUTH);
	}

	/** Original terrain envelope, including the existing floor and walkway datum. */
	static BlockPos portalPos(BlockPos origin, int width, int height, PortalType type) {
		int x = portalSectionX(origin, width);
		return type == PortalType.MOUTH
			? new BlockPos(x, origin.getY() + height - PORTAL_SECTION_SIZE + PORTAL_SECTION_PADDING,
				origin.getZ() + 1)
			: new BlockPos(x, origin.getY() + PORTAL_SECTION_PADDING, origin.getZ() + width - 2);
	}

	/** Arrival point slightly above the centre of the mouth portal. */
	public static Vec3 mouthEntryPos(ServerLevel level, long index) {
		BlockPos portal = savedPortalPos(level, index, PortalType.MOUTH);
		return new Vec3(portal.getX() + PORTAL_SIZE / 2.0d,
			portal.getY() + PORTAL_SIZE / 2.0d + MOUTH_ENTRY_Y_OFFSET, portal.getZ() + 0.5d);
	}

	private static BlockPos savedPortalPos(ServerLevel level, long index, PortalType type) {
		FrogStomachRoom room = FrogStomachSavedData.get(level.getServer()).getRoom(index);
		return room == null ? portalPos(origin(index), width(), height(), type)
			: portalPos(room.origin(), room.width(), room.height(), type);
	}

	private static int portalSectionX(BlockPos origin, int width) {
		return origin.getX() + (width - PORTAL_SECTION_SIZE) / 2 + PORTAL_SECTION_PADDING;
	}

	public static Vec3 playerMouthEntryVelocity() {
		// The lift lets the first move bypass the crouching ledge check.
		return PLAYER_MOUTH_ENTRY_VELOCITY;
	}

	public static Vec3 itemMouthEntryVelocity() {
		return ITEM_MOUTH_ENTRY_VELOCITY;
	}

	public static long spaceIndexFromDigestiveTractPos(BlockPos pos) {
		long index = spaceIndexAt(pos);
		return index >= 0 && portalTypeFromDigestiveTractPos(index, pos) != null ? index : -1L;
	}

	/** Returns the room containing {@code pos}, or {@code -1} when it lies in a grid gap. */
	static long spaceIndexAt(BlockPos pos) {
		return spaceIndexAt(pos, width());
	}

	static long spaceIndexAt(ServerLevel level, BlockPos pos) {
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		long index = data.roomInChunk(new ChunkPos(pos));
		FrogStomachRoom room = data.getRoom(index);
		return room == null ? spaceIndexAt(pos) : room.contains(pos.getX(), pos.getY(), pos.getZ()) ? index : -1L;
	}

	public static long spaceIndexAt(BlockPos pos, int width) {
		boolean spaced = pos.getX() < 0;
		int spacing = spacing(spaced, width);
		int col = Math.floorDiv(pos.getX(), spacing);
		if (spaced)
			col = -col - SPACED_COLUMN_OFFSET;
		int row = Math.floorDiv(pos.getZ(), spacing);
		if (col < 0 || col >= ROW || row < 0
			|| Math.floorMod(pos.getX(), spacing) >= width || Math.floorMod(pos.getZ(), spacing) >= width)
			return -1L;
		return (spaced ? FIRST_SPACED_INDEX : 0L) + (long) row * ROW + col;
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

	private static int spacing(boolean spaced, int width) {
		return spaced ? ROOM_SPACING : width + LEGACY_GAP;
	}

	/** Returns local coordinates within the outer room bounds, including the shell. */
	@Nullable
	public static BlockPos localPos(BlockPos pos, int width, int height) {
		int localY = pos.getY() - BASE_Y;
		if (localY < 0 || localY >= height || spaceIndexAt(pos, width) < 0)
			return null;
		int spacing = spacing(pos.getX() < 0, width);
		return new BlockPos(Math.floorMod(pos.getX(), spacing), localY, Math.floorMod(pos.getZ(), spacing));
	}

	@Nullable
	public static PortalType portalTypeFromDigestiveTractPos(long index, BlockPos pos) {
		if (mouthLayout(index).contains(pos))
			return PortalType.MOUTH;
		// The large layout contains both versions of the small exit as well.
		if (openTailLayout(tailPortalPos(index)).contains(pos))
			return PortalType.TAIL;
		return null;
	}

	/** Checks the shell, both wall rings, and the permanently active mouth portal. */
	public static boolean isBuilt(ServerLevel level, long index) {
		FrogStomachRoom room = FrogStomachSavedData.get(level.getServer()).getRoom(index);
		if (!level.getBlockState(room == null ? origin(index) : room.origin()).is(CBBlocks.FROG_STOMACH_WALL.get()))
			return false;
		PortalLayout mouth = new PortalLayout(savedPortalPos(level, index, PortalType.MOUTH), PORTAL_SIZE, Direction.SOUTH);
		PortalLayout tail = openTailLayout(savedPortalPos(level, index, PortalType.TAIL));
		return hasOpenPortal(level, mouth) && hasTail(level, tail, room != null && room.factory());
	}

	/**
	 * Build (or repair) the room for {@code index}: force-loads the covered chunks, places the six
	 * indestructible wall faces, optionally generates the mucosa ecology for a newly allocated room,
	 * and places the high mouth portal and the low tail portal. Repairing an
	 * existing room deliberately leaves player changes to its interior untouched.
	 */
	public static void repairRoom(ServerLevel level, long index, FrogStomachRoom room) {
		buildRoom(level, index, room, false, false);
	}

	private static void buildRoom(ServerLevel level, long index, FrogStomachRoom room, boolean newRoom,
		boolean generateEcology) {
		int width = room.width();
		int height = room.height();
		BlockPos o = room.origin();
		int minX = o.getX(), minY = o.getY(), minZ = o.getZ();
		int maxX = minX + width - 1, maxY = minY + height - 1, maxZ = minZ + width - 1;

		for (int cx = minX >> 4; cx <= (maxX >> 4); cx++)
			for (int cz = minZ >> 4; cz <= (maxZ >> 4); cz++)
				level.getChunk(cx, cz);

		BlockState wall = CBBlocks.FROG_STOMACH_WALL.get().defaultBlockState();
		BlockState ceiling = wall.setValue(SKYLIGHT_PASS, true);
		BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
		for (int x = minX; x <= maxX; x++)
			for (int y = minY; y <= maxY; y++)
				for (int z = minZ; z <= maxZ; z++) {
					boolean shell = x == minX || x == maxX || y == minY || y == maxY || z == minZ || z == maxZ;
					if (shell) {
						p.set(x, y, z);
						BlockState existing = level.getBlockState(p);
						if (newRoom || existing.isAir() || existing.is(wall.getBlock()))
							level.setBlock(p, y == maxY ? ceiling : wall, Block.UPDATE_CLIENTS);
					}
				}

		BlockPos tailAnchor = portalPos(o, width, height, PortalType.TAIL);
		PortalLayout tail = openTailLayout(tailAnchor);
		PortalLayout mouth = new PortalLayout(portalPos(o, width, height, PortalType.MOUTH), PORTAL_SIZE, Direction.SOUTH);
		if (!newRoom && !room.factory())
			restoreTailLining(level, tailAnchor, width);
		if (newRoom || (!hasTail(level, tail, room.factory()) && canRepairPortal(level, tail))) {
			if (newRoom)
				clearPortalAccess(level, tail);
			if (room.factory() || !newRoom && (isPortalOpen(level, tail) || hasOpenFrame(level, tail)))
				placeOpenPortal(level, index, PortalType.TAIL, tail, false);
			else
				placeClosedTail(level, tailAnchor);
		}
		if (newRoom || (!hasOpenPortal(level, mouth) && canRepairPortal(level, mouth))) {
			if (newRoom)
				clearPortalAccess(level, mouth);
			placeOpenPortal(level, index, PortalType.MOUTH, mouth, false);
		}

		// Remove the old, single floor portal when an existing room is migrated to the walled exit.
		BlockPos legacyPortal = o.offset(2, 1, 2);
		if (isPortalOpen(level, mouth) && hasTail(level, tail, room.factory())
			&& level.getBlockState(legacyPortal).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
			level.setBlock(legacyPortal, Blocks.AIR.defaultBlockState(), Block.UPDATE_CLIENTS);

		if (generateEcology) {
			FrogStomachEcology.generate(level, index, o, width, height);
			spawnInitialSlimes(level, o, width, height);
		}
	}

	private static boolean canRepairPortal(ServerLevel level, PortalLayout layout) {
		for (BlockPos pos : layout.footprint()) {
			BlockState state = level.getBlockState(pos);
			if (!state.isAir() && !state.is(CBBlocks.FROG_DIGESTIVE_TRACT.get())
				&& !state.is(CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get())
				&& !state.is(CBBlocks.FROG_PORTAL_FRAME.get())
				&& !state.is(CBBlocks.FROG_DIGESTIVE_TRACT_VALVE.get())
				&& !state.is(CBBlocks.FROG_STOMACH_SEALED_MUCOSA.get()))
				return false;
		}
		return true;
	}

	public static void createRoom(ServerLevel level, long index, boolean factory) {
		FrogStomachRoom room = new FrogStomachRoom(origin(index), width(), height(), factory, FrogStomachRoom.LIGHTING_VERSION);
		buildRoom(level, index, room, true, !factory);
		FrogStomachSavedData.get(level.getServer()).setRoom(index, room);
		FrogStomachLightingPacket.broadcast(level, index, room);
	}

	public static boolean updateLighting(ServerLevel level, long index, boolean factory) {
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		FrogStomachRoom room = data.getRoom(index);
		if (room == null)
			room = FrogStomachRoomMigration.find(level, index, factory);
		if (room == null)
			return false;
		if (room.lightingVersion() >= FrogStomachRoom.LIGHTING_VERSION)
			return true;
		FrogStomachRoomMigration.upgrade(level, index, room);
		FrogStomachRoom updated = room.withCurrentLighting();
		data.setRoom(index, updated);
		FrogStomachLightingPacket.broadcast(level, index, updated);
		var casing = data.getCasing(index);
		if (casing != null)
			FrogStomachCasingPacket.broadcast(level.getServer(), index, casing);
		return true;
	}

	private static void spawnInitialSlimes(ServerLevel level, BlockPos origin, int width, int height) {
		RandomSource random = level.getRandom();
		int targetCount = MIN_INITIAL_SLIMES + random.nextInt(INITIAL_SLIME_VARIATION);
		List<BlockPos> spawnPositions = findSlimeSpawnPositions(level, origin, width, height);

		int spawned = 0;
		while (spawned < targetCount && !spawnPositions.isEmpty()) {
			BlockPos spawnPos = spawnPositions.remove(random.nextInt(spawnPositions.size()));
			if (EntityType.SLIME.spawn(level, spawnPos, MobSpawnType.STRUCTURE) != null)
				spawned++;
		}
	}

	private static List<BlockPos> findSlimeSpawnPositions(ServerLevel level, BlockPos origin, int width, int height) {
		List<BlockPos> positions = new ArrayList<>();
		BlockPos.MutableBlockPos spawnPos = new BlockPos.MutableBlockPos();
		int maxSpawnY = origin.getY() + Math.min(height - 2,
			FrogStomachTerrain.maximumFloorY(width, height) + FrogStomachEcology.MAX_MOUND_HEIGHT + 1);
		for (int x = origin.getX() + 1; x < origin.getX() + width - 1; x++)
			for (int z = origin.getZ() + 1; z < origin.getZ() + width - 1; z++)
				for (int y = origin.getY() + 1; y <= maxSpawnY; y++) {
					spawnPos.set(x, y, z);
					BlockState support = level.getBlockState(spawnPos.below());
					if (FrogStomachSlimeSpawning.isSlimeSpawnSurface(support)
						&& level.getBlockState(spawnPos).isAir()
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

	/** Repairs the gaps where the old walkway reached through the lining beside the exit. */
	private static void restoreTailLining(ServerLevel level, BlockPos anchor, int roomWidth) {
		BlockState mucosa = CBBlocks.FROG_STOMACH_MUCOSA.get().defaultBlockState();
		for (int x = -2; FrogStomachTerrain.isTailWalkwayColumn(x, roomWidth); x--) {
			int oppositeX = PORTAL_SIZE - 1 - x;
			for (int y = 0; y < PORTAL_SIZE; y++) {
				restoreTailLiningBlock(level, anchor.offset(x, y, 0), mucosa);
				restoreTailLiningBlock(level, anchor.offset(oppositeX, y, 0), mucosa);
			}
		}
	}

	private static void restoreTailLiningBlock(ServerLevel level, BlockPos pos, BlockState mucosa) {
		if (level.getBlockState(pos).isAir() && level.getBlockState(pos.south()).is(CBBlocks.FROG_STOMACH_WALL.get()))
			level.setBlock(pos, mucosa, Block.UPDATE_CLIENTS);
	}

	/** Prevents generated folds and fungi from intruding into either portal's framed approach. */
	static boolean isPortalApproachProtected(ServerLevel level, long index, BlockPos pos) {
		return new PortalLayout(savedPortalPos(level, index, PortalType.MOUTH), PORTAL_SIZE, Direction.SOUTH).protectsApproach(pos)
			|| openTailLayout(savedPortalPos(level, index, PortalType.TAIL)).protectsApproach(pos);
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
		long index = spaceIndexAt(level, filledWallPos);
		if (index < 0)
			return false;

		BlockPos anchor = savedPortalPos(level, index, PortalType.TAIL);
		PortalLayout closed = closedTailLayout(anchor);
		if (isSocketAt(closed, filledWallPos) && hasFrame(level, closed, true, true)
			&& hasPanels(level, closed, false) && hasSealedRing(level, anchor))
			return startTailOpening(level, index, anchor);

		PortalLayout small = previousTailLayout(anchor);
		if (isSocketAt(small, filledWallPos) && hasFrame(level, small, true, true)
			&& hasPanels(level, small, true) && !isPortalOpen(level, small)) {
			activatePortal(level, index, PortalType.TAIL, small, true);
			syncCasedPortals(level, index);
			return true;
		}

		PortalLayout large = openTailLayout(anchor);
		if (!isSocketAt(large, filledWallPos) || !hasFrame(level, large, false, true) || isPortalOpen(level, large))
			return false;

		if (canRepairPortal(level, large))
			placeOpenPortal(level, index, PortalType.TAIL, large, true);
		else {
			activatePortal(level, index, PortalType.TAIL, large, true);
			syncCasedPortals(level, index);
		}
		return true;
	}

	private static boolean isSocketAt(PortalLayout layout, BlockPos pos) {
		Part part = layout.partAt(pos);
		return part != null && part.hasSocket();
	}

	private static boolean hasTail(ServerLevel level, PortalLayout open, boolean factory) {
		BlockPos anchor = open.anchor();
		if (level.getBlockState(anchor).is(CBBlocks.FROG_TAIL_OPENING.get()))
			return true;
		if (factory)
			return hasOpenPortal(level, open);
		if (isPortalOpen(level, open))
			return hasOpenFrame(level, open);
		PortalLayout closed = closedTailLayout(anchor);
		PortalLayout previous = previousTailLayout(anchor);
		return (hasFrame(level, closed, true, false) && hasPanels(level, closed, false))
			|| (hasFrame(level, previous, true, false) && hasPanels(level, previous, true))
			|| (isPortalOpen(level, previous) && hasFrameBlock(level, previous, CBBlocks.FROG_PORTAL_FRAME.get()))
			|| hasFrame(level, open, false, false);
	}

	private static boolean hasPanels(ServerLevel level, PortalLayout tail, boolean allowPortal) {
		for (BlockPos pos : tail.interior()) {
			BlockState state = level.getBlockState(pos);
			if (!state.is(CBBlocks.FROG_DIGESTIVE_TRACT_VALVE.get())
				&& !(allowPortal && state.is(CBBlocks.FROG_DIGESTIVE_TRACT.get())))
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
			if (actualPart.hasSocket() != part.hasSocket() || requireCorners && actualPart != part
				|| filled && part.hasSocket() && !state.getValue(FrogDigestiveTractWallBlock.HAS_SLIME))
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

	private static boolean hasSealedRing(ServerLevel level, BlockPos anchor) {
		BlockState sealed = CBBlocks.FROG_STOMACH_SEALED_MUCOSA.get().defaultBlockState();
		for (BlockPos pos : FrogTailOpeningLayout.footprint(anchor))
			if (FrogTailOpeningLayout.isOuterRing(pos.getX() - anchor.getX(), pos.getY() - anchor.getY())
				&& level.getBlockState(pos) != sealed)
				return false;
		return true;
	}

	private static boolean hasOpenPortal(ServerLevel level, PortalLayout layout) {
		return isPortalOpen(level, layout) && hasOpenFrame(level, layout);
	}

	private static boolean hasOpenFrame(ServerLevel level, PortalLayout layout) {
		// Even a partially installed frame stays installed when other blocks occupy its slots.
		if (hasFrameBlock(level, layout, CBBlocks.FROG_PORTAL_FRAME.get()))
			return true;
		for (var piece : FrogTailOpeningLayout.MOVING_FRAME)
			if (level.getBlockState(piece.destination(layout.anchor()))
				!= FrogTailOpeningLayout.openFrameState(piece.part(), layout.facing()))
				return false;
		for (var piece : FrogTailOpeningLayout.PLAIN_FRAME)
			if (level.getBlockState(piece.destination(layout.anchor()))
				!= FrogTailOpeningLayout.openFrameState(piece.part(), layout.facing()))
				return false;
		return true;
	}

	private static boolean hasFrameBlock(ServerLevel level, PortalLayout layout, Block block) {
		for (BlockPos pos : layout.footprint())
			if (layout.partAt(pos) != null && level.getBlockState(pos).is(block))
				return true;
		return false;
	}

	static boolean hasUncasedPortal(LevelChunk chunk, FrogStomachRoom room) {
		for (PortalType type : PortalType.values()) {
			BlockPos anchor = portalPos(room.origin(), room.width(), room.height(), type);
			if (!chunk.getPos().equals(new ChunkPos(anchor)))
				continue;
			if (chunk.getBlockState(anchor).is(CBBlocks.FROG_DIGESTIVE_TRACT.get())
				&& chunk.getBlockState(anchor.above(PORTAL_SIZE)).is(CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get()))
				return true;
		}
		return false;
	}

	public static void syncCasedPortals(ServerLevel level, long index) {
		syncCasedPortals(level, index, false);
	}

	public static void syncCasedPortals(ServerLevel level, long index, boolean newCasing) {
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		FrogStomachRoom room = data.getRoom(index);
		if (room == null)
			return;
		boolean cased = data.getCasing(index) != null;
		BlockPos mouth = portalPos(room.origin(), room.width(), room.height(), PortalType.MOUTH);
		BlockPos tail = portalPos(room.origin(), room.width(), room.height(), PortalType.TAIL);
		syncCasedPortal(level, index, PortalType.MOUTH, new PortalLayout(mouth, PORTAL_SIZE, Direction.SOUTH),
			cased, newCasing);
		syncCasedPortal(level, index, PortalType.TAIL, openTailLayout(tail), cased, newCasing);
	}

	private static void syncCasedPortal(ServerLevel level, long index, PortalType type, PortalLayout layout,
		boolean cased, boolean newCasing) {
		boolean tail = type == PortalType.TAIL;
		BlockPos anchor = layout.anchor();
		boolean open = isPortalOpen(level, layout);
		PortalLayout frame = layout;
		boolean legacyOpen = tail && !open && isPortalOpen(level, previousTailLayout(anchor));
		if (legacyOpen)
			frame = previousTailLayout(anchor);

		if (!cased) {
			FrogPortalDecoration.remove(level, anchor, layout.facing(), tail);
			restoreOrganicFrame(level, frame);
			return;
		}
		if ((!open && !legacyOpen) || hasFrameBlock(level, frame, CBBlocks.FROG_PORTAL_FRAME.get())
			|| !newCasing && !hasFrameBlock(level, frame, CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get()))
			return;

		// Keep the older 2x2 opening if expanding its field would replace an occupied block.
		if (legacyOpen && canExpandCasedTail(level, layout)) {
			activatePortal(level, index, type, layout, false);
			frame = layout;
		}
		BlockState casing = CBBlocks.FROG_PORTAL_FRAME.get().defaultBlockState();
		for (BlockPos pos : frame.footprint())
			if (frame.partAt(pos) != null && canPlaceCasedFrame(level.getBlockState(pos)))
				level.setBlock(pos, casing, Block.UPDATE_ALL);
		FrogPortalDecoration.install(level, anchor, layout.facing(), tail);
	}

	private static boolean canExpandCasedTail(ServerLevel level, PortalLayout layout) {
		BlockState portal = FrogTailOpeningLayout.portalState();
		for (BlockPos pos : layout.interior()) {
			BlockState state = level.getBlockState(pos);
			if (state != portal && !canPlaceCasedFrame(state))
				return false;
		}
		return true;
	}

	private static boolean canPlaceCasedFrame(BlockState state) {
		return state.isAir() || state.is(CBBlocks.FROG_DIGESTIVE_TRACT_WALL.get())
			|| state.is(CBBlocks.FROG_PORTAL_FRAME.get()) || FrogPortalDecoration.isDecoration(state);
	}

	private static boolean startTailOpening(ServerLevel level, long index, BlockPos anchor) {
		BlockState controller = CBBlocks.FROG_TAIL_OPENING.get().defaultBlockState();
		level.setBlock(anchor, controller, Block.UPDATE_CLIENTS);
		if (!(level.getBlockEntity(anchor) instanceof FrogTailOpeningBlockEntity opening))
			return false;
		prepareTailOpening(level, anchor);
		opening.start(level, index);
		level.playSound(null, anchor.offset(2, 2, 0), SoundEvents.SLIME_SQUISH, SoundSource.BLOCKS, 1.0f, 0.55f);
		return true;
	}

	static void prepareTailOpening(ServerLevel level, BlockPos anchor) {
		PortalLayout closed = closedTailLayout(anchor);
		BlockState placeholder = CBBlocks.FROG_STOMACH_SEALED_MUCOSA.get().defaultBlockState();
		for (BlockPos pos : FrogTailOpeningLayout.footprint(anchor)) {
			if (pos.equals(anchor))
				continue;
			// Keep the thin collision of the original leaves while filling the rest of the footprint.
			Mode mode = closed.contains(pos) && closed.partAt(pos) == null ? Mode.OPENING_VALVE : Mode.OPENING;
			BlockState old = level.getBlockState(pos);
			BlockState moving = placeholder.setValue(FrogStomachSealedMucosaBlock.MODE, mode);
			if (old != moving)
				level.setBlock(pos, Block.pushEntitiesUp(old, moving, level, pos), Block.UPDATE_CLIENTS);
		}
	}

	static void finishTailOpening(ServerLevel level, long index, BlockPos anchor) {
		placeOpenPortal(level, index, PortalType.TAIL, openTailLayout(anchor), true);
	}

	private static void placeOpenPortal(ServerLevel level, long index, PortalType type, PortalLayout layout,
		boolean playEffect) {
		placeOrganicFrame(level, layout, false);
		activatePortal(level, index, type, layout, playEffect);
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		if (data.getRoom(index) != null && data.getCasing(index) != null)
			syncCasedPortal(level, index, type, layout, true, true);
	}

	private static void restoreOrganicFrame(ServerLevel level, PortalLayout layout) {
		if (layout.size() == PORTAL_SIZE) {
			placeOrganicFrame(level, layout, true);
			return;
		}
		for (BlockPos pos : layout.footprint()) {
			Part part = layout.partAt(pos);
			if (part != null && level.getBlockState(pos).is(CBBlocks.FROG_PORTAL_FRAME.get()))
				level.setBlock(pos, FrogTailOpeningLayout.frameState(part, layout.facing(), true), Block.UPDATE_CLIENTS);
		}
	}

	private static void placeOrganicFrame(ServerLevel level, PortalLayout layout, boolean onlyCasedFrame) {
		for (var piece : FrogTailOpeningLayout.MOVING_FRAME)
			placeOrganicFramePiece(level, layout, piece.destination(layout.anchor()), piece.part(), onlyCasedFrame);
		for (var piece : FrogTailOpeningLayout.PLAIN_FRAME)
			placeOrganicFramePiece(level, layout, piece.destination(layout.anchor()), piece.part(), onlyCasedFrame);
	}

	private static void placeOrganicFramePiece(ServerLevel level, PortalLayout layout, BlockPos pos, Part part,
		boolean onlyCasedFrame) {
		if (!onlyCasedFrame || level.getBlockState(pos).is(CBBlocks.FROG_PORTAL_FRAME.get()))
			level.setBlock(pos, FrogTailOpeningLayout.openFrameState(part, layout.facing()), Block.UPDATE_CLIENTS);
	}

	private static void placeClosedTail(ServerLevel level, BlockPos anchor) {
		PortalLayout closed = closedTailLayout(anchor);
		for (BlockPos pos : closed.footprint()) {
			Part part = closed.partAt(pos);
			if (part != null)
				level.setBlock(pos, FrogTailOpeningLayout.frameState(part, closed.facing(), false), Block.UPDATE_CLIENTS);
		}
		placeTailValve(level, closed);
		BlockState sealed = CBBlocks.FROG_STOMACH_SEALED_MUCOSA.get().defaultBlockState();
		for (BlockPos pos : FrogTailOpeningLayout.footprint(anchor))
			if (FrogTailOpeningLayout.isOuterRing(pos.getX() - anchor.getX(), pos.getY() - anchor.getY()))
				level.setBlock(pos, sealed, Block.UPDATE_CLIENTS);
	}

	private static void placeTailValve(ServerLevel level, PortalLayout tail) {
		for (BlockPos pos : tail.interior()) {
			// From north, world east is screen left.
			level.setBlock(pos, FrogTailOpeningLayout.valveState(pos.getX() > tail.anchor().getX(),
				pos.getY() > tail.anchor().getY()), Block.UPDATE_CLIENTS);
		}
	}

	private static void activatePortal(ServerLevel level, long index, PortalType type, PortalLayout layout,
		boolean playEffect) {
		BlockState portal = FrogTailOpeningLayout.portalState();
		for (BlockPos portalPos : layout.interior())
			if (!portalPos.equals(layout.anchor()))
				placeBoundPortal(level, index, type, portalPos, portal);
		// The opening controller occupies this last cell until the entire ring and field are installed.
		placeBoundPortal(level, index, type, layout.anchor(), portal);
		if (playEffect) {
			BlockPos anchor = layout.anchor();
			double halfSize = layout.size() / 2.0;
			level.playSound(null, anchor.getX() + halfSize, anchor.getY() + halfSize, anchor.getZ() + 0.5,
				SoundEvents.END_PORTAL_SPAWN, SoundSource.BLOCKS, 1.0f, 1.0f);
		}
	}

	private static void placeBoundPortal(ServerLevel level, long index, PortalType type, BlockPos pos, BlockState portal) {
		level.setBlock(pos, portal, Block.UPDATE_CLIENTS);
		if (level.getBlockEntity(pos) instanceof FrogDigestiveTractBlockEntity digestiveTract)
			digestiveTract.setBinding(index, type);
	}

	private static PortalLayout mouthLayout(long index) {
		return new PortalLayout(mouthPortalPos(index), PORTAL_SIZE, Direction.SOUTH);
	}

	private static PortalLayout openTailLayout(BlockPos anchor) {
		return new PortalLayout(anchor, FrogTailOpeningLayout.OPEN_SIZE, Direction.NORTH);
	}

	private static PortalLayout closedTailLayout(BlockPos anchor) {
		int inset = FrogTailOpeningLayout.CLOSED_INSET;
		return new PortalLayout(anchor.offset(inset, inset, 0), FrogTailOpeningLayout.CLOSED_SIZE, Direction.NORTH);
	}

	private static PortalLayout previousTailLayout(BlockPos anchor) {
		// The first 2x2 exit was centered horizontally, leaving its sill at the old height.
		return new PortalLayout(anchor.east(FrogTailOpeningLayout.CLOSED_INSET), FrogTailOpeningLayout.CLOSED_SIZE,
			Direction.NORTH);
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
