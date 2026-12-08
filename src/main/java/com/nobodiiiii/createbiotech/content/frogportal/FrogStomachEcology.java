package com.nobodiiiii.createbiotech.content.frogportal;

import static com.nobodiiiii.createbiotech.content.frogportal.FrogStomachWallBlock.SKYLIGHT_PASS;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachTerrain.Cell;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.Util;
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
	private static final Direction[] FACES = Direction.values();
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
	private final BlockState secretion = CBBlocks.FROG_STOMACH_SECRETION.get().defaultBlockState();
	private final BlockState fungus = CBBlocks.FROG_STOMACH_FUNGUS.get().defaultBlockState();
	private final List<BlockPos> shore = new ArrayList<>();
	private final List<BlockPos> waterfallSources = new ArrayList<>();

	private FrogStomachEcology(ServerLevel level, BlockPos origin, FrogStomachTerrain terrain) {
		this.level = level;
		this.origin = origin;
		this.terrain = terrain;
	}

	static void generate(ServerLevel level, long index, BlockPos origin, int width, int height) {
		RandomSource random = roomRandom(level, index);
		FrogStomachTerrain terrain = new FrogStomachTerrain(width, height, RandomSource.create(random.nextLong()));
		FrogStomachEcology room = new FrogStomachEcology(level, origin, terrain);
		room.generateTerrain();
		RandomSource fungiRandom = RandomSource.create(random.nextLong());
		RandomSource secretionRandom = RandomSource.create(random.nextLong());
		// Fixed landmarks and mature fungi get their full footprints before smaller decorations.
		room.placePyloricLamps(secretionRandom.fork());
		room.generateFungi(fungiRandom);
		room.generateSecretion(secretionRandom);
		room.generateVines(RandomSource.create(random.nextLong()));
		room.generateSprouts(RandomSource.create(random.nextLong()));
		room.startWaterfall();
	}

	private static RandomSource roomRandom(ServerLevel level, long index) {
		return RandomSource.create(level.getSeed() ^ Long.rotateLeft(index * 0x9E3779B97F4A7C15L, 17) ^ ROOM_SEED_SALT);
	}

	static void upgradeCeiling(ServerLevel level, long index, FrogStomachRoom room) {
		RandomSource random = roomRandom(level, index);
		FrogStomachTerrain terrain = new FrogStomachTerrain(room.width(), room.height(), RandomSource.create(random.nextLong()));
		FrogStomachEcology ecology = new FrogStomachEcology(level, room.origin(), terrain);
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = 1; x < terrain.edge; x++)
			for (int z = 1; z < terrain.edge; z++)
				for (int y = terrain.top - 1; terrain.isCeilingLayer(y); y--) {
					BlockState expected = ecology.liningState(terrain.cell(x, y, z));
					if (expected != null && level.getBlockState(pos.setWithOffset(room.origin(), x, y, z)) == expected)
						level.setBlock(pos, expected.setValue(SKYLIGHT_PASS, true), Block.UPDATE_CLIENTS);
				}
	}

	@Nullable
	private BlockState liningState(Cell cell) {
		return switch (cell) {
			case MUCOSA -> mucosa;
			case FOLD_Y -> fold;
			case FOLD_X -> fold.setValue(BlockStateProperties.AXIS, Direction.Axis.X);
			default -> null;
		};
	}

	private void generateTerrain() {
		BlockState water = Blocks.WATER.defaultBlockState();
		BlockPos.MutableBlockPos target = new BlockPos.MutableBlockPos();
		for (int x = 1; x < terrain.edge; x++)
			for (int z = 1; z < terrain.edge; z++) {
				if (!terrain.wet(x, z) && (terrain.wet(x - 1, z) || terrain.wet(x + 1, z)
					|| terrain.wet(x, z - 1) || terrain.wet(x, z + 1)))
					shore.add(new BlockPos(x, terrain.floorY(x, z), z));
				for (int y = 1; y < terrain.top; y++) {
					Cell cell = terrain.cell(x, y, z);
					BlockState state = switch (cell) {
						case AIR -> null;
						case MUCOSA, FOLD_Y, FOLD_X -> liningState(cell);
						case WATER -> water;
						case SPRING_WATER -> {
							waterfallSources.add(origin.offset(x, y, z));
							yield water;
						}
					};
					if (state != null) {
						if (terrain.isCeilingLayer(y) && state.hasProperty(SKYLIGHT_PASS))
							state = state.setValue(SKYLIGHT_PASS, true);
						level.setBlock(target.set(origin.getX() + x, origin.getY() + y, origin.getZ() + z),
							state, Block.UPDATE_CLIENTS);
					}
				}
			}
	}

	private void startWaterfall() {
		// The spring and basins are part of the terrain. Start flow after the room is assembled.
		for (BlockPos source : waterfallSources)
			level.scheduleTick(source, Fluids.WATER, 0);
	}

	private void generateFungi(RandomSource random) {
		List<FungusSite> floorSites = new ArrayList<>();
		for (int x = 2; x < terrain.edge - 1; x++)
			for (int z = 2; z < terrain.edge - 1; z++)
				if (!terrain.wet(x, z))
					addFungusSite(floorSites, floorAnchor(x, z), Direction.UP);
		Util.shuffle(floorSites, random);

		List<FungusSite> alternateSites = null;
		int smallCount = 1 + random.nextInt(2);
		for (int i = 0; i <= smallCount; i++) {
			boolean large = i == 0;
			FrogStomachFungusGeometry.Structure shape = large ? FrogStomachFungusGeometry.createLarge(random.nextLong())
				: FrogStomachFungusGeometry.createSmall(random.nextLong());
			if (placeMatureFungus(floorSites, shape, random))
				continue;
			if (alternateSites == null)
				alternateSites = alternateFungusSites(random);
			if (placeMatureFungus(alternateSites, shape, random))
				continue;
			if (!placeCompactFungus(floorSites, alternateSites, large, random) && !large)
				break;
		}
	}

	private boolean placeCompactFungus(List<FungusSite> floorSites, List<FungusSite> alternateSites,
		boolean large, RandomSource random) {
		for (FrogStomachFungusGeometry.Structure shape : FrogStomachFungusGeometry.compactVariants(random.nextLong(), large))
			if (placeMatureFungus(floorSites, shape, random) || placeMatureFungus(alternateSites, shape, random))
				return true;
		return false;
	}

	private List<FungusSite> alternateFungusSites(RandomSource random) {
		List<FungusSite> sites = new ArrayList<>();
		for (int x = 2; x < terrain.edge - 1; x++)
			for (int z = 2; z < terrain.edge - 1; z++)
				addFungusSite(sites, ceilingAnchor(x, z), Direction.DOWN);
		for (Direction normal : WALL_NORMALS)
			for (int along = 2; along < terrain.edge - 1; along++)
				for (int y = terrain.waterY + 1; y < terrain.top - 1; y++)
					addFungusSite(sites, wallAnchor(normal, along, y), normal);
		Util.shuffle(sites, random);
		return sites;
	}

	private void addFungusSite(List<FungusSite> sites, @Nullable BlockPos support, Direction direction) {
		if (support == null || !hasRoomForFungusFoot(support, direction))
			return;
		// Every arm of the five-block base sits on the same terrain plane.
		for (Direction side : FACES)
			if (side.getAxis() != direction.getAxis() && !hasRoomForFungusFoot(support.relative(side), direction))
				return;
		sites.add(new FungusSite(support.relative(direction), direction));
	}

	private boolean hasRoomForFungusFoot(BlockPos support, Direction direction) {
		return terrain.inside(support.getX(), support.getY(), support.getZ()) && terrainCell(support).isLining()
			&& free(support.relative(direction));
	}

	private boolean placeMatureFungus(List<FungusSite> sites, FrogStomachFungusGeometry.Structure shape,
		RandomSource random) {
		for (FungusSite site : sites)
			if (free(site.root()) && FrogStomachFungusBlock.grow(level, random, origin.offset(site.root()),
				site.direction(), shape, pos -> canDecorate(pos.subtract(origin))))
				return true;
		return false;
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
		int lateralRange = Math.max(1, terrain.z(2));
		for (int offset = 0; offset <= Math.max(2, terrain.z(7)); offset++) {
			int z = terrain.z(42) - offset;
			for (int shift = 0; shift <= lateralRange; shift++)
				if (placePyloricLampPair(left - shift, right + shift, z, radius, depth, random))
					return;
		}
	}

	private boolean placePyloricLampPair(int left, int right, int z, double radius, int depth, RandomSource random) {
		List<BlockPos> west = gelShape(left, z, Direction.UP, radius, depth, random);
		List<BlockPos> east = gelShape(right, z, Direction.UP, radius, depth, random);
		if (west.isEmpty() || east.isEmpty())
			return false;
		BlockPos westCore = closePyloricCore(west, left, z);
		BlockPos eastCore = closePyloricCore(east, right, z);
		if (westCore == null || eastCore == null || !Collections.disjoint(west, east))
			return false;
		west.forEach(pos -> set(pos, secretion));
		east.forEach(pos -> set(pos, secretion));
		set(westCore, froglight(random));
		set(eastCore, froglight(random));
		return true;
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
		for (Direction face : FACES) {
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
				if (normal == Direction.UP && terrain.wet(px, pz))
					continue;
				if (anchor == null)
					return List.of();
				for (int step = 1; step <= length; step++) {
					BlockPos pos = anchor.relative(normal, step);
					double taper = (step - 1.0d) / length * (normal == Direction.UP ? 0.57d : 0.83d);
					if (distance > radius * (1.0d - taper) + wobble)
						break;
					if (!free(pos) || normal == Direction.UP && terrain.walkwayWeight(px, pz) >= 0.65d)
						return List.of();
					cells.add(pos);
				}
			}
		return connected(cells) ? cells : List.of();
	}

	private static boolean connected(List<BlockPos> cells) {
		if (cells.isEmpty())
			return false;
		Set<BlockPos> remaining = new HashSet<>(cells);
		ArrayDeque<BlockPos> queue = new ArrayDeque<>();
		BlockPos first = cells.getFirst();
		queue.add(first);
		remaining.remove(first);
		while (!queue.isEmpty()) {
			BlockPos pos = queue.removeFirst();
			for (Direction face : FACES) {
				BlockPos neighbour = pos.relative(face);
				if (remaining.remove(neighbour))
					queue.add(neighbour);
			}
		}
		return remaining.isEmpty();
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
			for (Direction direction : FACES) {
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
					|| (inSightline(next) && z <= terrain.z(14)) || !canDecorate(next) || terrainCell(next) != Cell.AIR)
					break;
				space++;
			}
			if (space < 2)
				continue;
			boolean lamp = space >= 3 && random.nextFloat() < 0.25f;
			int actualLength = Math.min(length, space - (lamp ? 1 : 0));
			if (!clearBelow(anchor, actualLength + (lamp ? 1 : 0)))
				continue;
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

	private boolean clearBelow(BlockPos anchor, int length) {
		for (int i = 1; i <= length; i++)
			if (!get(anchor.below(i)).isAir())
				return false;
		return true;
	}

	private void generateSprouts(RandomSource random) {
		int remaining = 4 + random.nextInt(4);
		for (int attempt = 0; attempt < 64 && remaining > 0; attempt++) {
			int x = random.nextInt(2, terrain.edge - 1);
			int z = random.nextInt(2, terrain.edge - 1);
			Direction normal = random.nextBoolean() ? Direction.UP : Direction.getRandom(random);
			BlockPos anchor = switch (normal) {
				case UP -> floorAnchor(x, z);
				case DOWN -> ceilingAnchor(x, z);
				default -> wallAnchor(normal, z, random.nextInt(terrain.waterY + 2, terrain.top - 1));
			};
			if (placeSprout(anchor, normal))
				remaining--;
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
		return terrainCell(floor).isLining() ? floor : null;
	}

	@Nullable
	private BlockPos ceilingAnchor(int x, int z) {
		if (!terrain.inside(x, 1, z))
			return null;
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
			Cell cell = terrainCell(next);
			if (!cell.isLining())
				return cell == Cell.AIR ? anchor : null;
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

	private Cell terrainCell(BlockPos pos) {
		return terrain.cell(pos.getX(), pos.getY(), pos.getZ());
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
		return state.is(mucosa.getBlock()) || state.is(fold.getBlock()) || state.is(CBBlocks.FROG_STOMACH_WALL.get());
	}

	private static BlockState froglight(RandomSource random) {
		return FROGLIGHTS[random.nextInt(FROGLIGHTS.length)];
	}

	private static int round(double value) {
		return (int) Math.round(value);
	}

	private record FungusSite(BlockPos root, Direction direction) {}
}
