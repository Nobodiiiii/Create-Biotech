package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberDimensions.MAX;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.ANCHOR_PART;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.FACING;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.PART;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.SOURCE;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.WIDTH;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.content.decoration.palettes.AllPaletteBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Builds a chamber from a shell and restores the individual materials when it comes apart. */
final class ChamberAssembly {
	static final int FRONT = ANCHOR_PART + WIDTH;
	private static final int SWAP_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private ChamberAssembly() {}

	// Keep the source on each part so mining still resolves its loot after the controller is gone.
	enum Source implements StringRepresentable {
		BUILT, FRAMED, WET_GLASS, WET_FRAMED;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		boolean wet() {
			return this == WET_GLASS || this == WET_FRAMED;
		}
	}

	static boolean tryForm(ServerLevel level, BlockPos core, Direction facing, @Nullable ChamberFloor floor) {
		if (!isPane(level.getBlockState(core.above())))
			return false;
		ChamberDimensions size = measure(level, core, facing);
		if (size == null)
			return false;
		BlockPos anchor = size.anchorFromCore(core, facing);
		return size.loaded(level, anchor, facing) && checkMaterials(level, anchor, facing, size, floor)
			&& form(level, core, anchor, facing, size);
	}

	/** A front edge has air immediately behind its pane. A corner has a side pane there. */
	@Nullable
	private static ChamberDimensions measure(Level level, BlockPos core, Direction facing) {
		BlockPos inside = core.above().relative(facing.getOpposite());
		if (!level.isLoaded(inside) || !level.getBlockState(inside).isAir())
			return null;
		int left = distance(level, inside, facing.getClockWise());
		int right = distance(level, inside, facing.getCounterClockWise());
		int width = left + 1 + right;
		if (left < 1 || right < 1)
			return null;
		int depth = distance(level, inside, facing.getOpposite()) + 2;
		if (!ChamberDimensions.validFootprint(width, depth))
			return null;
		int height = distance(level, inside, Direction.UP) + 2;
		if (height < LargeCultureChamberBlock.HEIGHT || height > MAX)
			return null;
		return ChamberDimensions.fromCore(width, height, depth, left);
	}

	private static int distance(Level level, BlockPos inside, Direction direction) {
		BlockPos.MutableBlockPos cursor = inside.mutable();
		for (int i = 1; i <= MAX - 2; i++) {
			cursor.move(direction);
			if (level.isOutsideBuildHeight(cursor) || !level.isLoaded(cursor))
				return -1;
			BlockState state = level.getBlockState(cursor);
			if (!state.isAir()) {
				boolean valid = direction == Direction.UP ? state.is(CBBlocks.BIOTECH_CASING.get()) : isPane(state);
				return valid ? i : -1;
			}
		}
		return -1;
	}

	private static boolean checkMaterials(Level level, BlockPos anchor, Direction facing, ChamberDimensions size,
		@Nullable ChamberFloor floor) {
		for (int i = 0; i < size.volume(); i++) {
			BlockPos pos = size.position(anchor, facing, i);
			BlockState state = level.getBlockState(pos);
			if (state.is(CBBlocks.BIOTECH_CASING.get()) && !ChamberFloor.accepts(state, pos, floor))
				return false;
			if (sourceOf(state, size.part(i)) == null)
				return false;
		}
		return true;
	}

	private static boolean form(ServerLevel level, BlockPos core, BlockPos anchor, Direction facing, ChamberDimensions size) {
		BlockState base = CBBlocks.LARGE_CULTURE_CHAMBER.get().defaultBlockState().setValue(FACING, facing);
		// The anchor owns the bounds before any other swaps, including a possible rollback.
		if (!install(level, anchor, base, ANCHOR_PART))
			return false;
		if (!(level.getBlockEntity(anchor) instanceof LargeCultureChamberBlockEntity controller)) {
			restore(level, anchor, base);
			return false;
		}
		controller.setDimensions(size);
		for (int i = 0; i < size.volume(); i++) {
			int part = size.part(i);
			if (part == ANCHOR_PART || part == FRONT)
				continue;
			if (controller.isRemoved())
				return false;
			if (!install(level, size.position(anchor, facing, i), base, part)) {
				restore(level, anchor, base);
				return false;
			}
		}
		// The core is the last swap. Until it succeeds, a rollback leaves its items in place.
		if (controller.isRemoved() || !(level.getBlockEntity(core) instanceof CultureChamberCoreBlockEntity panel)
			|| !install(level, core, base, FRONT)) {
			restore(level, anchor, base);
			return false;
		}
		if (!(level.getBlockEntity(core) instanceof LargeCultureChamberBlockEntity front)) {
			restore(level, anchor, base);
			if (level.getBlockEntity(core) instanceof CultureChamberCoreBlockEntity restored) {
				restored.setComponents(panel.components());
				restored.setChanged();
			}
			return false;
		}
		front.setComponents(panel.components());
		front.setChanged();
		controller.attachCore(level, front);
		for (int i = 0; i < size.volume(); i++)
			if (!ChamberDimensions.hollow(size.part(i)))
				notifyNeighbors(level, size.position(anchor, facing, i));
		return !controller.isRemoved();
	}

	private static boolean isPane(BlockState state) {
		return state.is(Blocks.GLASS_PANE) || AllPaletteBlocks.FRAMED_GLASS_PANE.has(state);
	}

	@Nullable
	private static Block fixedMaterial(int part) {
		if (part == FRONT)
			return CBBlocks.CULTURE_CHAMBER_CORE.get();
		if (ChamberDimensions.casing(part))
			return CBBlocks.BIOTECH_CASING.get();
		return ChamberDimensions.hollow(part) ? Blocks.AIR : null;
	}

	@Nullable
	private static Source sourceOf(BlockState state, int part) {
		Block fixed = fixedMaterial(part);
		if (fixed != null) {
			boolean matches = fixed == Blocks.AIR ? state.isAir() : state.is(fixed);
			return matches ? Source.BUILT : null;
		}
		if (!isPane(state))
			return null;
		boolean wet = state.getValue(BlockStateProperties.WATERLOGGED);
		if (state.is(Blocks.GLASS_PANE))
			return wet ? Source.WET_GLASS : Source.BUILT;
		return wet ? Source.WET_FRAMED : Source.FRAMED;
	}

	private static boolean install(ServerLevel level, BlockPos pos, BlockState base, int part) {
		// A callback during a preceding swap may have changed this position since the initial scan.
		BlockState state = level.getBlockState(pos);
		Source source = sourceOf(state, part);
		if (source != null && part == FRONT && state.getValue(FACING) != base.getValue(FACING))
			return false;
		return source != null && level.setBlock(pos, base.setValue(PART, part).setValue(SOURCE, source), SWAP_FLAGS);
	}

	static boolean canChangeShell(ServerLevel level, BlockPos anchor, BlockState base, ChamberDimensions size) {
		return !level.isDebug() && !level.restoringBlockSnapshots && !level.captureBlockSnapshots
			&& size.loaded(level, anchor, base.getValue(FACING));
	}

	/** The controller has already marked the floor as independent of the shell. */
	static void burst(ServerLevel level, BlockPos anchor, BlockState base, ChamberDimensions size) {
		Direction facing = base.getValue(FACING);
		List<BlockPos> changed = new ArrayList<>();
		// Limit particle packets even on the largest shell. The roof includes its perimeter.
		int perimeter = 2 * (size.width() + size.depth() - 2);
		int stride = Math.ceilDiv(size.layer() + perimeter * (size.height() - 2), 256);
		for (int i = size.layer(); i < size.volume(); i++) {
			int part = size.part(i);
			BlockPos pos = size.position(anchor, facing, i);
			BlockState state = level.getBlockState(pos);
			if (!belongs(state, base, part))
				continue;
			if (!level.setBlock(pos, state.getFluidState().createLegacyBlock(), SWAP_FLAGS | Block.UPDATE_SUPPRESS_DROPS))
				continue;
			if (ChamberDimensions.hollow(part))
				continue;
			changed.add(pos);
			if (changed.size() % stride != 0)
				continue;
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, state),
				pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 5, .25, .25, .25, .08);
		}
		for (BlockPos pos : changed)
			notifyNeighbors(level, pos);
		level.playSound(null, anchor.above(2), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.2f, .8f);
	}

	static boolean compatible(BlockState actual, BlockState reference) {
		return actual.is(reference.getBlock()) && actual.getValue(FACING) == reference.getValue(FACING);
	}

	static boolean belongs(BlockState actual, BlockState reference, int part) {
		return compatible(actual, reference) && actual.getValue(PART) == part;
	}

	/**
	 * Repeated cells don't need their own block entity or an absolute offset in the block state.
	 * Descend to the floor, follow its rear edge to the port, then walk straight to the hatch.
	 * The starting state is supplied because onRemove has already replaced that cell.
	 */
	@Nullable
	static BlockPos findAnchor(Level level, BlockPos pos, BlockState state, boolean removing) {
		Direction facing = state.getValue(FACING);
		BlockPos.MutableBlockPos cursor = pos.mutable();
		int part = state.getValue(PART);
		for (int steps = 0; !ChamberDimensions.floor(part); steps++) {
			part = readPart(level, cursor.move(Direction.DOWN), state, removing);
			if (part < 0 || steps >= MAX - 1 || ChamberDimensions.roof(part))
				return null;
		}
		if (part == ANCHOR_PART)
			return cursor.immutable();
		// Only the three ports are guaranteed to line up with the hatch.
		Direction outward = ChamberPort.outward(part, facing);
		if (outward == null) {
			BlockPos floor = cursor.immutable();
			outward = facing.getOpposite();
			for (int steps = 0; !ChamberDimensions.boundary(part, facing, outward); steps++) {
				part = readPart(level, cursor.move(outward), state, removing);
				if (part < 0 || steps >= MAX - 1 || !ChamberDimensions.floor(part))
					return null;
				if (part == ANCHOR_PART)
					return cursor.immutable();
			}
			// Already on the hatch column. Never retrace the cell onRemove just cleared.
			if (part == 1)
				cursor.set(floor);
			else if (!findRearPort(level, cursor, part, state, removing))
				return null;
		}
		for (int i = 0; i < MAX / 2; i++) {
			part = readPart(level, cursor.move(outward.getOpposite()), state, removing);
			if (part == ANCHOR_PART)
				return cursor.immutable();
			if (part != ChamberDimensions.FLOOR_FILL + ANCHOR_PART)
				break;
		}
		return null;
	}

	private static boolean findRearPort(Level level, BlockPos.MutableBlockPos cursor, int startPart, BlockState state,
		boolean removing) {
		BlockPos start = cursor.immutable();
		Direction side = state.getValue(FACING).getClockWise();
		for (int pass = 0; pass < 2; pass++, side = side.getOpposite()) {
			if (ChamberDimensions.boundary(startPart, state.getValue(FACING), side))
				continue;
			cursor.set(start);
			for (int i = 0; i < MAX / 2; i++) {
				int part = readPart(level, cursor.move(side), state, removing);
				if (part == 1)
					return true;
				if (part != ChamberDimensions.FLOOR_FILL + 1)
					break;
			}
		}
		return false;
	}

	private static int readPart(Level level, BlockPos pos, BlockState reference, boolean removing) {
		if (!removing && !level.isLoaded(pos))
			return -1;
		BlockState state = level.getBlockState(pos);
		return compatible(state, reference) ? state.getValue(PART) : -1;
	}

	static BlockState original(BlockState state) {
		int part = state.getValue(PART);
		Block fixed = fixedMaterial(part);
		if (fixed != null) {
			BlockState material = fixed.defaultBlockState();
			return part == FRONT ? material.setValue(FACING, state.getValue(FACING)) : material;
		}
		Source source = state.getValue(SOURCE);
		Block pane = source == Source.FRAMED || source == Source.WET_FRAMED
			? AllPaletteBlocks.FRAMED_GLASS_PANE.get() : Blocks.GLASS_PANE;
		return pane.defaultBlockState().setValue(BlockStateProperties.WATERLOGGED, source.wet());
	}

	/** Restoring the anchor invokes its onRemove once. Subsequent removals find no anchor to split. */
	static void restore(Level level, BlockPos pos, BlockState state) {
		if (!belongs(level.getBlockState(pos), state, state.getValue(PART)))
			return;
		BlockState material = original(state);
		if (isPane(material))
			material = Block.updateFromNeighbourShapes(material, level, pos);
		level.setBlock(pos, material, Block.UPDATE_ALL);
	}

	// Check the entire floor before replacing the anchor. Its onRemove hands intact tiles
	// directly to the core, even when the remaining walls and roof still need restoring.
	static void dismantle(Level level, LargeCultureChamberBlockEntity controller) {
		BlockPos anchor = controller.getBlockPos();
		BlockState base = controller.getBlockState();
		if (level.getBlockState(anchor) != base)
			return;
		ChamberDimensions size = controller.dimensions();
		Direction facing = base.getValue(FACING);
		for (int i = 0; i < size.layer(); i++) {
			BlockPos pos = size.position(anchor, facing, i);
			int part = size.part(i);
			if (!belongs(level.getBlockState(pos), base, part)
				|| part == FRONT && !(level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity)) {
				restore(level, anchor, base);
				return;
			}
		}
		level.setBlock(anchor, closedFloorPart(base), Block.UPDATE_ALL);
	}

	static BlockState closedFloorPart(BlockState state) {
		int part = state.getValue(PART);
		if (part == FRONT)
			return original(state).setValue(CultureChamberCoreBlock.JOINED, true);
		int tile = part >= ChamberDimensions.FLOOR_FILL ? part - ChamberDimensions.FLOOR_FILL : part;
		return original(state).setValue(FACING, state.getValue(FACING)).setValue(BiotechCasingBlock.BASE, tile);
	}

	static void restoreShell(Level level, BlockPos anchor, BlockState reference, BlockState replacement,
		@Nullable LargeCultureChamberBlockEntity controller) {
		ChamberDimensions size = controller == null ? ChamberDimensions.STANDARD : controller.dimensions();
		List<BlockPos> changed = new ArrayList<>();
		boolean keepFloor = controller != null && replacement == closedFloorPart(reference);
		int count = controller != null && controller.ruptured() ? size.layer() : size.volume();
		for (int i = 0; i < count; i++) {
			int part = size.part(i);
			if (part == ANCHOR_PART)
				continue;
			BlockPos pos = size.position(anchor, reference.getValue(FACING), i);
			BlockState state = level.getBlockState(pos);
			if (!belongs(state, reference, part))
				continue;
			DataComponentMap contents = DataComponentMap.EMPTY;
			if (part == FRONT && level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity front)
				contents = front.components();
			BlockState restored = keepFloor && ChamberDimensions.floor(part) ? closedFloorPart(state) : original(state);
			if (!level.setBlock(pos, restored, SWAP_FLAGS))
				continue;
			if (part == FRONT && level.getBlockEntity(pos) instanceof CultureChamberCoreBlockEntity core) {
				core.setComponents(contents);
				if (keepFloor)
					core.adoptFloor(size);
				core.setChanged();
			}
			if (!ChamberDimensions.hollow(part))
				changed.add(pos);
		}
		// Pane arms depend on the final neighbours, including panes outside the chamber.
		for (BlockPos pos : changed) {
			BlockState state = level.getBlockState(pos);
			if (isPane(state))
				level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), SWAP_FLAGS);
		}
		for (BlockPos pos : changed)
			notifyNeighbors(level, pos);
	}

	private static void notifyNeighbors(Level level, BlockPos pos) {
		level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
		level.getBlockState(pos).updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
	}
}
