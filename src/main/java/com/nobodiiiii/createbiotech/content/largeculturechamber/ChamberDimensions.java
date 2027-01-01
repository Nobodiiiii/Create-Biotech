package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.function.BiConsumer;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Local +Z faces the greenprint, +X runs along the front. The packager anchors the structure independently of the hatch. */
record ChamberDimensions(int width, int height, int depth, int packagerX, int packagerZ, int frontX) {
	static final int MIN_SPAN = 3;
	static final ChamberDimensions STANDARD = new ChamberDimensions(MIN_SPAN, 4, MIN_SPAN, 1, 1, 1);
	static final int MAX = 32;

	// The first 36 roles form the 3×4×3 model. Larger chambers repeat and extend these tiles.
	static final int FLOOR_FILL = 36;
	static final int WALL_FILL = 45;
	static final int CAP = 54;
	static final int LAST_PART = CAP + 14;

	static boolean validFootprint(int width, int depth) {
		return width >= MIN_SPAN && width <= MAX && depth >= MIN_SPAN && depth <= MAX;
	}

	static boolean interior(int index, int span) {
		return index > 0 && index < span - 1;
	}

	static ChamberDimensions read(CompoundTag tag) {
		int[] size = tag.getIntArray("ChamberSize");
		if (size.length != 4 || !validFootprint(size[0], size[2]) || size[1] < 4 || size[1] > MAX
			|| !interior(size[3], size[0]))
			return STANDARD;
		// Older chambers always had the stand in the packager column.
		int front = tag.contains("FrontX") ? tag.getInt("FrontX") : size[3];
		// Saves without CenterZ always used depth / 2.
		int row = tag.getInt("CenterZ");
		return new ChamberDimensions(size[0], size[1], size[2], size[3], interior(row, size[2]) ? row : size[2] / 2,
			interior(front, size[0]) ? front : size[3]);
	}

	void write(CompoundTag tag) {
		tag.putIntArray("ChamberSize", new int[] { width, height, depth, packagerX });
		tag.putInt("CenterZ", packagerZ);
		tag.putInt("FrontX", frontX);
	}

	ChamberDimensions mirrored() {
		return new ChamberDimensions(width, height, depth, width - 1 - packagerX, packagerZ, width - 1 - frontX);
	}

	float centerOffsetX() {
		return (width - 1) * .5f - packagerX;
	}

	float centerOffsetZ() {
		return (depth - 1) * .5f - packagerZ;
	}

	/** Bottom center of the base. Even spans put the one-block opening across a tile boundary. */
	Vec3 hatchCenter(BlockPos anchor, Direction facing) {
		return Vec3.atBottomCenterOf(anchor).relative(facing.getCounterClockWise(), centerOffsetX())
			.relative(facing, centerOffsetZ());
	}

	int layer() {
		return width * depth;
	}

	int volume() {
		return layer() * height;
	}

	int frontDistance() {
		return depth - 1 - packagerZ;
	}

	int frontOffset() {
		return frontX - packagerX;
	}

	BlockPos anchorFromCore(BlockPos core, Direction facing) {
		return core.relative(facing.getOpposite(), frontDistance()).relative(facing.getClockWise(), frontOffset());
	}

	BlockPos coreFromAnchor(BlockPos anchor, Direction facing) {
		return anchor.relative(facing, frontDistance()).relative(facing.getCounterClockWise(), frontOffset());
	}

	// Keep the original part 3 aligned with the packager as a landmark for mirrored templates.
	BlockPos mirrorMarker(BlockPos anchor, Direction facing) {
		return frontOffset() == 0 ? anchor.relative(facing.getClockWise(), packagerX) : anchor;
	}

	void forEachSidePort(BlockPos anchor, Direction facing, BiConsumer<BlockPos, Direction> visit) {
		for (int x = 1; x < width - 1; x++) {
			visit.accept(position(anchor, facing, x), facing.getOpposite());
			if (x != frontX) // The stand remains dedicated to Greenprints.
				visit.accept(position(anchor, facing, (depth - 1) * width + x), facing);
		}
		for (int z = 1; z < depth - 1; z++) {
			visit.accept(position(anchor, facing, z * width), facing.getClockWise());
			visit.accept(position(anchor, facing, z * width + width - 1), facing.getCounterClockWise());
		}
	}

	BlockPos position(BlockPos anchor, Direction facing, int index) {
		int x = index % width - packagerX;
		int z = index / width % depth - packagerZ;
		return anchor.offset(facing.getStepZ() * x + facing.getStepX() * z, index / layer(),
			-facing.getStepX() * x + facing.getStepZ() * z);
	}

	AABB bounds(BlockPos anchor, Direction facing) {
		return AABB.encapsulatingFullBlocks(position(anchor, facing, 0), position(anchor, facing, volume() - 1));
	}

	boolean loaded(Level level, BlockPos anchor, Direction facing) {
		return loaded(level, anchor, facing, false);
	}

	boolean entitiesLoaded(ServerLevel level, BlockPos anchor, Direction facing) {
		return loaded(level, anchor, facing, true);
	}

	private boolean loaded(Level level, BlockPos anchor, Direction facing, boolean entities) {
		BlockPos a = position(anchor, facing, 0);
		BlockPos b = position(anchor, facing, volume() - 1);
		int maxChunkX = Math.max(a.getX(), b.getX()) >> 4;
		int maxChunkZ = Math.max(a.getZ(), b.getZ()) >> 4;
		for (int x = Math.min(a.getX(), b.getX()) >> 4; x <= maxChunkX; x++)
			for (int z = Math.min(a.getZ(), b.getZ()) >> 4; z <= maxChunkZ; z++)
				if (!level.getChunkSource().hasChunk(x, z)
					|| entities && level instanceof ServerLevel server && !server.areEntitiesLoaded(ChunkPos.asLong(x, z)))
					return false;
		return true;
	}

	boolean matches(BlockPos anchor, Direction facing, BlockPos pos, int part) {
		int dx = pos.getX() - anchor.getX(), dz = pos.getZ() - anchor.getZ();
		int x = packagerX + facing.getStepZ() * dx - facing.getStepX() * dz;
		int z = packagerZ + facing.getStepX() * dx + facing.getStepZ() * dz;
		int y = pos.getY() - anchor.getY();
		return x >= 0 && x < width && z >= 0 && z < depth && y >= 0 && y < height && part(x, y, z) == part;
	}

	int part(int index) {
		return part(index % width, index / layer(), index / width % depth);
	}

	int tile(int x, int z) {
		int column = x == 0 ? 0 : x == width - 1 ? 2 : 1;
		int row = z == 0 ? 0 : z == depth - 1 ? 2 : 1;
		return row * 3 + column;
	}

	private int part(int x, int y, int z) {
		int tile = tile(x, z);
		if (y == 0) {
			if (tile == ChamberAssembly.FRONT)
				return x == frontX ? tile : FLOOR_FILL + tile;
			boolean plain = tile % 3 == 1 && x != packagerX || tile / 3 == 1 && z != packagerZ;
			return plain ? FLOOR_FILL + tile : tile;
		}
		if (y == height - 1) {
			if (tile != 4)
				return 27 + tile;
			// The raised cap has a rim only at the outer edges of the roof infill.
			int edges = (x == 1 ? 1 : 0) | (x == width - 2 ? 2 : 0)
				| (z == 1 ? 4 : 0) | (z == depth - 2 ? 8 : 0);
			return edges == 15 ? 31 : CAP + edges;
		}
		return (y == 1 ? 9 : y == height - 2 ? 18 : WALL_FILL) + tile;
	}

	static boolean floor(int part) {
		return part < 9 || part >= FLOOR_FILL && part < WALL_FILL;
	}

	static boolean roof(int part) {
		return part >= 27 && part < FLOOR_FILL || part >= CAP;
	}

	static boolean cap(int part) {
		return part == 31 || part >= CAP;
	}

	static boolean casing(int part) {
		return cap(part) || floor(part) && part != LargeCultureChamberBlock.ANCHOR_PART && part != ChamberAssembly.FRONT;
	}

	static boolean hollow(int part) {
		return part == 13 || part == 22 || part == WALL_FILL + 4;
	}

	static int mirror(int part) {
		if (part < CAP)
			return part + 2 - 2 * (part % 3);
		int mask = part - CAP;
		return CAP + ((mask & 12) | (mask & 1) << 1 | (mask & 2) >> 1);
	}

	static boolean boundary(int part, Direction facing, Direction side) {
		if (side == Direction.UP)
			return roof(part);
		if (side == Direction.DOWN)
			return floor(part);
		if (part >= CAP)
			return false;
		if (side.getAxis() == facing.getAxis())
			return part / 3 % 3 == (side == facing ? 2 : 0);
		return part % 3 == (side == facing.getCounterClockWise() ? 2 : 0);
	}
}
