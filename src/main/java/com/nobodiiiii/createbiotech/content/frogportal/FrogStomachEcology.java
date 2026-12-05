package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CaveVines;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.material.Fluids;

/** Builds the terrain and ecology of a newly allocated Frog Stomach room. */
final class FrogStomachEcology {

	static final int MAX_MOUND_HEIGHT = 4;
	private static final long ROOM_SEED_SALT = 0x6A09E667F3BCC909L;
	private static final int EMBEDDED_CONTENT_CHANCE = 40;
	private static final Direction[] WALL_NORMALS = {Direction.EAST, Direction.WEST, Direction.SOUTH, Direction.NORTH};
	private static final BlockState[] FROGLIGHTS = {
		Blocks.OCHRE_FROGLIGHT.defaultBlockState(),
		Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState(),
		Blocks.VERDANT_FROGLIGHT.defaultBlockState()
	};

	private final ServerLevel level;
	private final BlockPos origin;
	private final FrogStomachTerrain terrain;
	private final BlockState mucosa = CBBlocks.FROG_STOMACH_MUCOSA.get().defaultBlockState();
	private final BlockState fold = CBBlocks.FROG_STOMACH_FOLD.get().defaultBlockState();
	private final BlockState stem = CBBlocks.FROG_STOMACH_FUNGUS_STEM.get().defaultBlockState();
	private final BlockState cap = CBBlocks.FROG_STOMACH_FUNGUS_CAP.get().defaultBlockState();
	private final BlockState gills = CBBlocks.FROG_STOMACH_FUNGUS_GILLS.get().defaultBlockState();
	private final BlockState secretion = CBBlocks.FROG_STOMACH_SECRETION.get().defaultBlockState();
	private final BlockState fungus = CBBlocks.FROG_STOMACH_FUNGUS.get().defaultBlockState();
	private final List<BlockPos> mushroomRoots = new ArrayList<>();
	private final List<BlockPos> shore = new ArrayList<>();

	private FrogStomachEcology(ServerLevel level, BlockPos origin, FrogStomachTerrain terrain) {
		this.level = level;
		this.origin = origin;
		this.terrain = terrain;
	}

	static void generate(ServerLevel level, long index, BlockPos origin, int width, int height) {
		long seed = level.getSeed()
			^ Long.rotateLeft(index * 0x9E3779B97F4A7C15L, 17)
			^ ROOM_SEED_SALT;
		RandomSource random = RandomSource.create(seed);
		FrogStomachTerrain terrain = new FrogStomachTerrain(width, height, RandomSource.create(random.nextLong()));
		FrogStomachEcology room = new FrogStomachEcology(level, origin, terrain);
		room.generateTerrain();
		RandomSource fungiRandom = RandomSource.create(random.nextLong());
		RandomSource secretionRandom = RandomSource.create(random.nextLong());
		room.placePyloricLamps(secretionRandom);
		room.generateFungi(fungiRandom);
		room.generateSecretion(secretionRandom);
		room.generateVines(RandomSource.create(random.nextLong()));
		room.generateSprouts(RandomSource.create(random.nextLong()));
		room.startWaterfall();
	}

	private void generateTerrain() {
		BlockState transverseFold = fold.setValue(BlockStateProperties.AXIS, Direction.Axis.X);
		BlockState water = Blocks.WATER.defaultBlockState();
		BlockPos.MutableBlockPos target = new BlockPos.MutableBlockPos();
		for (int x = 1; x < terrain.edge; x++)
			for (int z = 1; z < terrain.edge; z++) {
				if (!terrain.wet(x, z) && !terrain.isLanding(x, z)
					&& (terrain.wet(x - 1, z) || terrain.wet(x + 1, z)
						|| terrain.wet(x, z - 1) || terrain.wet(x, z + 1)))
					shore.add(new BlockPos(x, terrain.floorY(x, z), z));
				for (int y = 1; y < terrain.top; y++) {
					BlockState state = switch (terrain.cell(x, y, z)) {
						case AIR -> null;
						case MUCOSA -> mucosa;
						case FOLD_Y -> fold;
						case FOLD_X -> transverseFold;
						case WATER -> water;
					};
					if (state != null)
						level.setBlock(target.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z),
							state, Block.UPDATE_CLIENTS);
				}
			}
	}

	private void startWaterfall() {
		if (terrain.springY == 0)
			return;
		BlockPos spring = origin.offset(terrain.springX, terrain.springY, terrain.springZ);
		// The pool is filled before the spring is activated. Vanilla fluid ticks extend the stream
		// through the open, descending channel and into the pool.
		level.setBlock(spring, Blocks.WATER.defaultBlockState(), Block.UPDATE_ALL);
		level.scheduleTick(spring, Fluids.WATER, 0);
	}

	private void generateFungi(RandomSource random) {
		if (terrain.edge >= 27 && terrain.top >= 21) {
			placeBankFungus(35, 25, 11, 6.0d, true, 1 + random.nextInt(2), random);
			placeBankFungus(39, 16, 7, 3.8d, false, 1, random);
			placeBankFungus(13, 33, 9, 4.6d, true, 1, random);
			if (random.nextBoolean())
				placeBankFungus(11, 40, 5, 2.9d, false, 1, random);
		}
		if (terrain.edge < 21 || terrain.top < 19)
			return;

		int target = terrain.edge < 34 || terrain.top < 23 ? 2 : 3 + random.nextInt(3);
		int startWall = random.nextInt(WALL_NORMALS.length);
		int groups = 0;
		for (int i = 0; i < target + WALL_NORMALS.length && groups < target; i++)
			if (placeShelfGroup(WALL_NORMALS[(i + startWall) % WALL_NORMALS.length], random))
				groups++;
	}

	private void placeBankFungus(double refX, double refZ, int refHeight, double refRadius, boolean buttress,
		int lights, RandomSource random) {
		double scale = Math.min(2.35d, Math.min(terrain.scale, terrain.verticalScale * 1.35d));
		int jitter = Math.max(2, terrain.z(4));
		for (int attempt = 0; attempt < 54; attempt++) {
			int x = terrain.x(refX) + random.nextInt(-jitter, jitter + 1);
			int z = terrain.z(refZ) + random.nextInt(-jitter, jitter + 1);
			BlockPos base = floorAnchor(x, z);
			if (base == null || terrain.wet(x, z) || !free(base.above()))
				continue;

			double size = scale * (attempt < 30 ? 1.0d : 0.78d);
			int height = Math.max(3, round(refHeight * size * Mth.lerp(random.nextDouble(), 0.85d, 1.16d)));
			double rx = Math.max(2.2d, refRadius * size * Mth.lerp(random.nextDouble(), 0.90d, 1.10d));
			double rz = rx * Mth.lerp(random.nextDouble(), 0.83d, 1.05d);
			double leanX = Math.copySign(Mth.lerp(random.nextDouble(), 0.65d, 1.65d) * size, terrain.centerX - x);
			double leanZ = Mth.lerp(random.nextDouble(), -1.3d, 1.3d) * size;
			List<FrogStomachFungusGeometry.Cell> shape = FrogStomachFungusGeometry.createWild(
				random.nextLong(), height, rx, rz, leanX, leanZ, buttress, lights);
			if (placeBankFungus(base.above(), shape, random)) {
				mushroomRoots.add(base);
				return;
			}
		}
	}

	private boolean placeBankFungus(BlockPos base, List<FrogStomachFungusGeometry.Cell> shape, RandomSource random) {
		Map<BlockPos, BlockState> blocks = new LinkedHashMap<>();
		for (FrogStomachFungusGeometry.Cell cell : shape) {
			BlockPos pos = base.offset(cell.first(), cell.forward(), cell.second());
			if (inSightline(pos) || !canDecorate(pos))
				return false;
			BlockState current = get(pos);
			if (cell.part() == FrogStomachFungusGeometry.Part.STEM && cell.forward() <= 1 && isLining(current))
				continue; // The buttresses can meet an uphill bank.
			if (!current.isAir())
				return false;
			if (cell.part() == FrogStomachFungusGeometry.Part.STEM && cell.forward() == 0) {
				BlockPos support = floorAnchor(pos.getX(), pos.getZ());
				if (support == null || terrain.wet(pos.getX(), pos.getZ()) || pos.getY() - support.getY() > 3)
					return false;
				for (int y = pos.getY() - 1; y > support.getY(); y--) {
					BlockPos root = pos.atY(y);
					if (!free(root))
						return false;
					blocks.put(root, stem);
				}
			}
			blocks.put(pos, switch (cell.part()) {
				case STEM -> stem;
				case CAP -> cap;
				case GILLS -> gills;
				case FROGLIGHT -> froglight(random);
			});
		}
		blocks.forEach(this::set);
		return true;
	}

	private boolean placeShelfGroup(Direction normal, RandomSource random) {
		double scale = Math.min(1.8d, Math.min(terrain.scale, terrain.verticalScale * 1.4d));
		int firstRadius = Math.max(2, round(Mth.lerp(random.nextDouble(), 3.3d, 4.7d) * scale));
		int tiers = terrain.top >= 28 ? 2 + random.nextInt(2) : 2;
		int margin = Math.max(firstRadius + 2, terrain.z(7));
		if (margin * 2 >= terrain.edge)
			return false;
		for (int attempt = 0; attempt < 32; attempt++) {
			int along = random.nextInt(margin, terrain.edge - margin + 1);
			int y = Math.max(terrain.waterY + 4, terrain.y(Mth.lerp(random.nextDouble(), 12.0d, 19.0d)));
			Map<BlockPos, BlockState> group = new LinkedHashMap<>();
			for (int tier = 0; tier < tiers; tier++) {
				int radius = Math.max(2, firstRadius - tier);
				int reach = Math.max(2, radius - random.nextInt(2));
				int shift = tier > 0 ? random.nextInt(-2, 3) : 0;
				if (!addShelfTier(group, normal, along + shift, y, radius, reach))
					break;
				y += Math.max(3, terrain.y(Mth.lerp(random.nextDouble(), 2.6d, 3.8d)));
				if (tier == tiers - 1) {
					group.forEach(this::set);
					return true;
				}
			}
		}
		return false;
	}

	private boolean addShelfTier(Map<BlockPos, BlockState> group, Direction normal, int along, int y,
		int radius, int reach) {
		BlockPos wall = wallAnchor(normal, along, y);
		if (wall == null)
			return false;
		BlockPos center = wall.relative(normal);
		Direction tangent = normal.getClockWise();
		Map<BlockPos, BlockState> tier = new LinkedHashMap<>();
		for (FrogStomachShelfFungusGeometry.Cell cell :
			FrogStomachShelfFungusGeometry.create(radius, reach, radius >= 4).cells()) {
			BlockPos pos = center.relative(normal, cell.outward()).relative(tangent, cell.alongWall())
				.above(cell.vertical());
			if (!canDecorate(pos) || inSightline(pos) || group.containsKey(pos))
				return false;
			BlockState current = get(pos);
			if (isLining(current))
				continue;
			if (!current.isAir())
				return false;
			if (cell.part() == FrogStomachShelfFungusGeometry.Part.CAP)
				tier.put(pos, cap);
			else if (tier.get(pos.above()) == cap)
				tier.put(pos, gills);
		}

		// Retain only the portion joined to the anchored cap when the wall clips the ellipse.
		ArrayDeque<BlockPos> frontier = new ArrayDeque<>();
		frontier.add(center);
		Map<BlockPos, BlockState> attached = new LinkedHashMap<>();
		while (!frontier.isEmpty()) {
			BlockPos pos = frontier.removeFirst();
			BlockState state = tier.remove(pos);
			if (state == null)
				continue;
			attached.put(pos, state);
			for (Direction direction : Direction.values())
				frontier.add(pos.relative(direction));
		}
		if (attached.size() < radius * reach || !attached.containsKey(center.relative(normal, reach - 1)))
			return false;
		group.putAll(attached);
		return true;
	}

	private void generateSecretion(RandomSource random) {
		int mounds = 2 + random.nextInt(3);
		for (int attempt = 0; attempt < 80 && mounds > 0 && !shore.isEmpty(); attempt++) {
			BlockPos center = shore.get(random.nextInt(shore.size()));
			if (!free(center.above()))
				continue;
			List<BlockPos> mound = gelShape(center.getX(), center.getZ(), Direction.UP,
				Math.clamp(terrain.horizontal(Mth.lerp(random.nextDouble(), 1.7d, 2.7d)), 1.45d, 3.6d),
				Math.clamp(terrain.y(Mth.lerp(random.nextDouble(), 2.0d, 3.1d)), 2, MAX_MOUND_HEIGHT), random);
			if (mound.size() < 5)
				continue;
			placeGel(mound, random.nextInt(3) != 0, random);
			mounds--;
		}

		int sacs = terrain.edge >= 34 && terrain.top >= 24 ? 3 + random.nextInt(4) : 2;
		int side = Math.max(2, terrain.z(9));
		int first = Math.max(7, terrain.z(11));
		int last = terrain.edge - Math.max(3, terrain.z(8));
		for (int attempt = 0; attempt < 112 && sacs > 0 && first <= last; attempt++) {
			int x = random.nextInt(side, terrain.edge - side + 1);
			int z = random.nextInt(first, last + 1);
			BlockPos anchor = ceilingAnchor(x, z);
			if (anchor == null || !free(anchor.below()) || (attempt < 65 && !get(anchor).is(fold.getBlock())))
				continue;
			List<BlockPos> sac = gelShape(x, z, Direction.DOWN,
				Math.clamp(terrain.horizontal(Mth.lerp(random.nextDouble(), 1.7d, 2.6d)), 1.3d, 3.8d),
				Math.clamp(terrain.y(Mth.lerp(random.nextDouble(), 3.3d, 5.4d)), 2, 8), random);
			if (sac.size() < 6)
				continue;
			placeGel(sac, random.nextInt(4) != 0, random);
			sacs--;
		}
	}

	private void placePyloricLamps(RandomSource random) {
		double spread = Math.max(4.5d, terrain.horizontal(5.7d));
		double radius = Math.clamp(terrain.horizontal(2.25d), 1.45d, 3.4d);
		int depth = Math.clamp(terrain.y(3), 2, MAX_MOUND_HEIGHT);
		int left = round(terrain.centerX - spread);
		int right = round(terrain.centerX + spread);
		for (int offset = 0; offset <= Math.max(2, terrain.z(7)); offset++) {
			int z = terrain.z(42) - offset;
			List<BlockPos> west = gelShape(left, z, Direction.UP, radius, depth, random);
			List<BlockPos> east = gelShape(right, z, Direction.UP, radius, depth, random);
			BlockPos westCore = closePyloricCore(west, left, z);
			BlockPos eastCore = closePyloricCore(east, right, z);
			if (westCore == null || eastCore == null)
				continue;
			west.forEach(pos -> set(pos, secretion));
			east.forEach(pos -> set(pos, secretion));
			set(westCore, froglight(random));
			set(eastCore, froglight(random));
			return;
		}
	}

	@Nullable
	private BlockPos closePyloricCore(List<BlockPos> mound, int x, int z) {
		BlockPos ground = floorAnchor(x, z);
		if (ground == null || !free(ground.above()))
			return null;
		BlockPos core = ground.above();
		if (!mound.contains(core))
			mound.add(core);
		// A stepped bank can leave a gap in the cone. Close the lamp pocket on that side.
		for (Direction face : Direction.values()) {
			BlockPos side = core.relative(face);
			if (mound.contains(side) || (face != Direction.UP && isLining(get(side))))
				continue;
			if (!free(side) || terrain.walkwayWeight(side.getX(), side.getZ()) >= 0.65d)
				return null;
			mound.add(side);
		}
		return core;
	}

	private List<BlockPos> gelShape(int x, int z, Direction normal, double radius, int length, RandomSource random) {
		List<BlockPos> cells = new ArrayList<>();
		double phase = Mth.lerp(random.nextDouble(), 0.0d, Math.PI * 2.0d);
		int extent = (int) Math.ceil(radius + 0.2d);
		for (int dx = -extent; dx <= extent; dx++)
			for (int dz = -extent; dz <= extent; dz++) {
				double distance = Math.hypot(dx, dz);
				double wobble = Math.sin(3 * Math.atan2(dz, dx) + phase) * 0.17d;
				if (distance > radius + wobble)
					continue;
				int px = x + dx;
				int pz = z + dz;
				BlockPos anchor = normal == Direction.UP ? floorAnchor(px, pz) : ceilingAnchor(px, pz);
				if (anchor == null || normal == Direction.UP && terrain.wet(px, pz))
					continue;
				for (int step = 1; step <= length; step++) {
					BlockPos pos = anchor.relative(normal, step);
					double taper = (step - 1.0d) / length * (normal == Direction.UP ? 0.57d : 0.83d);
					if (distance > radius * (1.0d - taper) + wobble || !free(pos)
						|| normal == Direction.UP && terrain.walkwayWeight(px, pz) >= 0.65d)
						break;
					cells.add(pos);
				}
			}
		return cells;
	}

	private void placeGel(List<BlockPos> cells, boolean embedCore, RandomSource random) {
		List<BlockPos> enclosed = enclosedCells(cells);
		cells.forEach(pos -> set(pos, secretion));
		if (embedCore && !enclosed.isEmpty()) {
			BlockPos core = enclosed.remove(random.nextInt(enclosed.size()));
			set(core, random.nextInt(4) != 0 ? froglight(random) : Blocks.SLIME_BLOCK.defaultBlockState());
		}
		for (BlockPos pos : enclosed) {
			int roll = random.nextInt(EMBEDDED_CONTENT_CHANCE);
			if (roll == 0)
				set(pos, froglight(random));
			else if (roll == 1)
				set(pos, Blocks.SLIME_BLOCK.defaultBlockState());
		}
	}

	private List<BlockPos> enclosedCells(List<BlockPos> cells) {
		Set<BlockPos> gel = new HashSet<>(cells);
		List<BlockPos> enclosed = new ArrayList<>();
		for (BlockPos pos : cells) {
			boolean surrounded = true;
			for (Direction direction : Direction.values()) {
				BlockPos neighbour = pos.relative(direction);
				if (gel.contains(neighbour))
					continue;
				BlockState state = get(neighbour);
				if (!isLining(state) && state != secretion) {
					surrounded = false;
					break;
				}
			}
			if (surrounded)
				enclosed.add(pos);
		}
		return enclosed;
	}

	private void generateVines(RandomSource random) {
		int count = terrain.edge >= 34 && terrain.top >= 24
			? 18 + random.nextInt(11)
			: Math.max(4, Math.min(17, terrain.edge / 2));
		int first = Math.max(7, terrain.z(10));
		int last = terrain.edge - Math.max(2, terrain.z(4));
		int margin = Math.max(2, terrain.z(7));
		List<BlockPos> anchors = new ArrayList<>();
		for (int attempt = 0; attempt < count * 16 && anchors.size() < count; attempt++) {
			int x = random.nextInt(margin, terrain.edge - margin + 1);
			int z = random.nextInt(first, last + 1);
			BlockPos anchor = ceilingAnchor(x, z);
			int spacing = Math.max(1, terrain.z(2.4d));
			if (anchor == null || anchors.stream().anyMatch(other ->
				Math.abs(x - other.getX()) < spacing && Math.abs(z - other.getZ()) < spacing))
				continue;
			int length = Math.clamp(terrain.y(Mth.lerp(random.nextDouble(), 3.0d, 8.8d)), 2, 15);
			int space = 0;
			while (space <= length) {
				BlockPos next = anchor.below(space + 1);
				if (next.getY() <= Math.max(terrain.waterY, terrain.floorY(x, z)) + 3
					|| (inSightline(next) && z <= terrain.z(14)) || !free(next))
					break;
				space++;
			}
			if (space < 2)
				continue;
			boolean lamp = space >= 3 && random.nextFloat() < 0.25f;
			int actualLength = Math.min(length, space - (lamp ? 1 : 0));
			float berries = 0.34f + random.nextFloat() * 0.30f;
			for (int i = 1; i <= actualLength; i++) {
				boolean tip = i == actualLength;
				set(anchor.below(i), (tip ? Blocks.CAVE_VINES : Blocks.CAVE_VINES_PLANT).defaultBlockState()
					.setValue(CaveVines.BERRIES, random.nextFloat() < berries + (tip ? 0.23f : 0.0f)));
			}
			if (lamp)
				set(anchor.below(actualLength + 1), froglight(random));
			anchors.add(anchor);
		}
	}

	private void generateSprouts(RandomSource random) {
		for (BlockPos root : mushroomRoots)
			sproutCluster(root, Math.max(2, terrain.z(4)), 4 + random.nextInt(4), random);
		if (terrain.edge >= 23)
			sproutCluster(new BlockPos(terrain.isletX, 0, terrain.isletZ), Math.max(1, terrain.z(2)), 3, random);
		for (int group = 0; group < 5 && !shore.isEmpty(); group++)
			sproutCluster(shore.get(random.nextInt(shore.size())), Math.max(1, terrain.z(2)), 2 + random.nextInt(3), random);
		for (int side : new int[] {-1, 1}) {
			int x = round(terrain.centerX + side * Math.max(4, terrain.horizontal(5.7d)));
			sproutCluster(new BlockPos(x, 0, terrain.z(36)), Math.max(1, terrain.z(3)), 3, random);
		}

		for (Direction normal : WALL_NORMALS)
			for (int group = 0; group < 2; group++) {
				int along = random.nextInt(3, terrain.edge - 2);
				int y = Math.max(terrain.waterY + 2, terrain.y(Mth.lerp(random.nextDouble(), 9.0d, 19.0d)));
				for (int i = -1; i <= 1; i++)
					placeSprout(wallAnchor(normal, along + i, y + random.nextInt(-1, 2)), normal);
			}
		for (int i = 0; i < Math.max(4, terrain.z(10)); i++)
			placeSprout(ceilingAnchor(random.nextInt(3, terrain.edge - 2),
				random.nextInt(Math.max(7, terrain.z(9)), terrain.edge - 1)), Direction.DOWN);
	}

	private void sproutCluster(BlockPos center, int radius, int count, RandomSource random) {
		int attempts = count * 7;
		while (attempts-- > 0 && count > 0) {
			int x = center.getX() + random.nextInt(-radius, radius + 1);
			int z = center.getZ() + random.nextInt(-radius, radius + 1);
			if ((x != center.getX() || z != center.getZ()) && !terrain.wet(x, z)
				&& placeSprout(floorAnchor(x, z), Direction.UP))
				count--;
		}
	}

	private boolean placeSprout(@Nullable BlockPos anchor, Direction normal) {
		if (anchor == null)
			return false;
		BlockPos pos = anchor.relative(normal);
		BlockState state = fungus.setValue(FrogStomachFungusBlock.FACING, normal);
		if (!free(pos) || !state.canSurvive(level, origin.offset(pos)))
			return false;
		set(pos, state);
		return true;
	}

	@Nullable
	private BlockPos floorAnchor(int x, int z) {
		if (!terrain.inside(x, 1, z))
			return null;
		BlockPos floor = new BlockPos(x, terrain.floorY(x, z), z);
		return isLining(get(floor)) ? floor : null;
	}

	@Nullable
	private BlockPos ceilingAnchor(int x, int z) {
		return liningAnchor(new BlockPos(x, terrain.top, z), Direction.DOWN, terrain.top / 2);
	}

	@Nullable
	private BlockPos wallAnchor(Direction normal, int along, int y) {
		if (along <= 0 || along >= terrain.edge || y <= 0 || y >= terrain.top)
			return null;
		BlockPos start = switch (normal) {
			case EAST -> new BlockPos(0, y, along);
			case WEST -> new BlockPos(terrain.edge, y, along);
			case SOUTH -> new BlockPos(along, y, 0);
			case NORTH -> new BlockPos(along, y, terrain.edge);
			default -> throw new IllegalArgumentException("Wall growth must be horizontal");
		};
		return liningAnchor(start, normal, terrain.edge / 2);
	}

	@Nullable
	private BlockPos liningAnchor(BlockPos start, Direction normal, int limit) {
		BlockPos anchor = start;
		for (int i = 0; i < limit; i++) {
			BlockPos next = anchor.relative(normal);
			BlockState state = get(next);
			if (!isLining(state))
				return state.isAir() ? anchor : null;
			anchor = next;
		}
		return null;
	}

	private boolean inSightline(BlockPos pos) {
		return Math.abs(pos.getX() - terrain.centerX) <= Math.max(2.5d, terrain.horizontal(3.3d));
	}

	private boolean canDecorate(BlockPos pos) {
		return terrain.canDecorate(pos.getX(), pos.getY(), pos.getZ());
	}

	private boolean free(BlockPos pos) {
		return canDecorate(pos) && get(pos).isAir();
	}

	private BlockState get(BlockPos pos) {
		return level.getBlockState(origin.offset(pos));
	}

	private void set(BlockPos pos, BlockState state) {
		level.setBlock(origin.offset(pos), state, Block.UPDATE_CLIENTS);
	}

	private boolean isLining(BlockState state) {
		return state == mucosa || state.is(fold.getBlock()) || state.is(CBBlocks.FROG_STOMACH_WALL.get());
	}

	private static BlockState froglight(RandomSource random) {
		return FROGLIGHTS[random.nextInt(FROGLIGHTS.length)];
	}

	private static int round(double value) {
		return (int) Math.round(value);
	}
}
