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

import com.nobodiiiii.createbiotech.content.biopackager.BioPackagerBlock;
import com.nobodiiiii.createbiotech.content.biopackager.BioPackagerBlockEntity;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.simibubi.create.content.decoration.palettes.AllPaletteBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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

	static boolean tryForm(ServerLevel level, CultureChamberCoreBlockEntity controller, @Nullable ChamberFloor floor) {
		BlockPos core = controller.getBlockPos();
		Direction facing = controller.facing();
		if (!isPane(level.getBlockState(core.above())))
			return false;
		ChamberDimensions size = measure(level, core, facing);
		if (size == null)
			return false;
		BlockPos anchor = size.anchorFromCore(core, facing);
		return size.loaded(level, anchor, facing) && checkMaterials(level, anchor, facing, size, floor)
			&& form(level, controller, anchor, facing, size);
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
		// Only restrict new builds. Restoration and dismantling still use the format ceiling.
		if (height < LargeCultureChamberBlock.HEIGHT
			|| Math.max(height, Math.max(width, depth)) > CBConfigs.SERVER.largeCultureChamber.maxChamberSize.get())
			return null;
		// The packager anchors the original materials. The full material check rejects any additional packagers.
		BlockPos.MutableBlockPos cursor = core.mutable();
		Direction across = facing.getCounterClockWise();
		for (int row = 1; row < depth - 1; row++) {
			cursor.set(core).move(facing.getOpposite(), row).move(facing.getClockWise(), left);
			for (int x = 1; x < width - 1; x++) {
				cursor.move(across);
				if (!level.isLoaded(cursor))
					return null;
				if (level.getBlockState(cursor).is(CBBlocks.BIO_PACKAGER.get()))
					return new ChamberDimensions(width, height, depth, x, depth - 1 - row, left);
			}
		}
		return null;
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
			if (sourceOf(level, pos, state, size.part(i)) == null)
				return false;
		}
		return true;
	}

	private static boolean form(ServerLevel level, CultureChamberCoreBlockEntity controller, BlockPos anchor,
		Direction facing, ChamberDimensions size) {
		BlockPos core = controller.getBlockPos();
		BlockState base = CBBlocks.LARGE_CULTURE_CHAMBER.get().defaultBlockState().setValue(FACING, facing);
		// The stand is never swapped. Publish the formed state only after all its parts are in place.
		int installed = 0;
		for (; installed < size.volume(); installed++) {
			int part = size.part(installed);
			if (part == FRONT)
				continue;
			if (controller.isRemoved() || !install(level, size.position(anchor, facing, installed), base, part))
				break;
		}
		if (installed != size.volume() || controller.isRemoved() || controller.facing() != facing
			|| level.getBlockEntity(core) != controller || !level.setBlock(core, formedCore(facing), SWAP_FLAGS)) {
			// Roll back only the positions actually installed by this attempt.
			for (int i = installed - 1; i >= 0; i--) {
				if (size.part(i) == FRONT)
					continue;
				BlockPos pos = size.position(anchor, facing, i);
				BlockState state = level.getBlockState(pos);
				if (belongs(state, base, size.part(i)))
					level.setBlock(pos, restoreMaterial(level, pos, state, false), SWAP_FLAGS);
			}
			return false;
		}
		controller.assembled(level, size);
		for (int i = 0; i < size.volume(); i++)
			if (!ChamberDimensions.hollow(size.part(i)))
				notifyNeighbors(level, size.position(anchor, facing, i));
		return controller.formed() && !controller.isRemoved();
	}

	static BlockState formedCore(Direction facing) {
		return CBBlocks.CULTURE_CHAMBER_CORE.get().defaultBlockState().setValue(FACING, facing)
			.setValue(CultureChamberCoreBlock.JOINED, true).setValue(CultureChamberCoreBlock.FORMED, true);
	}

	private static boolean isPane(BlockState state) {
		return state.is(Blocks.GLASS_PANE) || AllPaletteBlocks.FRAMED_GLASS_PANE.has(state);
	}

	@Nullable
	private static Block fixedMaterial(int part) {
		if (part == FRONT)
			return CBBlocks.CULTURE_CHAMBER_CORE.get();
		if (part == ANCHOR_PART)
			return CBBlocks.BIO_PACKAGER.get();
		if (ChamberDimensions.casing(part))
			return CBBlocks.BIOTECH_CASING.get();
		return ChamberDimensions.hollow(part) ? Blocks.AIR : null;
	}

	@Nullable
	private static Source sourceOf(Level level, BlockPos pos, BlockState state, int part) {
		Block fixed = fixedMaterial(part);
		if (fixed != null) {
			if (fixed == Blocks.AIR ? !state.isAir() : !state.is(fixed))
				return null;
			// Replacing a busy packager would eject its box or interrupt another machine's transfer.
			if (part == ANCHOR_PART && (!(level.getBlockEntity(pos) instanceof BioPackagerBlockEntity packager)
				|| !packager.canStartPacking()))
				return null;
			return Source.BUILT;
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
		Source source = sourceOf(level, pos, state, part);
		if (source == null || !level.setBlock(pos, base.setValue(PART, part).setValue(SOURCE, source), SWAP_FLAGS))
			return false;
		if (part == ANCHOR_PART && level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity anchor)
			anchor.rememberPackager(state.getValue(BioPackagerBlock.FACING));
		return true;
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
		return actual.getBlock() instanceof LargeCultureChamberBlock && actual.getValue(FACING) == reference.getValue(FACING);
	}

	static boolean belongs(BlockState actual, BlockState reference, int part) {
		if (part == FRONT)
			return actual == formedCore(reference.getValue(FACING));
		return compatible(actual, reference) && actual.getValue(PART) == part;
	}

	static boolean connects(int part, BlockState state, Direction direction, BlockState neighbour) {
		Direction facing = state.getValue(FACING);
		if (ChamberDimensions.boundary(part, facing, direction))
			return false;
		if (neighbour.getBlock() instanceof CultureChamberCoreBlock)
			return belongs(neighbour, state, FRONT) && !ChamberDimensions.boundary(FRONT, facing, direction.getOpposite());
		return compatible(neighbour, state)
			&& !ChamberDimensions.boundary(neighbour.getValue(PART), facing, direction.getOpposite());
	}

	/** Clients and removals before the core's first onLoad can resolve it from the floor alone. */
	@Nullable
	static BlockPos findCore(Level level, BlockPos start, BlockState state, boolean removing) {
		Direction facing = state.getValue(FACING);
		var cursor = start.mutable();
		int part = state.getValue(PART);
		for (int i = 0; !ChamberDimensions.floor(part); i++) {
			if (i >= MAX - 1)
				return null;
			part = readPart(level, cursor.move(Direction.DOWN), state, removing);
			if (part < 0 || ChamberDimensions.roof(part))
				return null;
		}
		for (int i = 0; !ChamberDimensions.boundary(part, facing, facing); i++) {
			if (i >= MAX - 1)
				return null;
			part = readPart(level, cursor.move(facing), state, removing);
			if (part < 0 || !ChamberDimensions.floor(part))
				return null;
		}
		if (part == FRONT)
			return cursor.immutable();
		BlockPos row = cursor.immutable();
		for (Direction side : List.of(facing.getClockWise(), facing.getCounterClockWise())) {
			cursor.set(row);
			int tile = part;
			for (int i = 0; i < MAX - 1 && !ChamberDimensions.boundary(tile, facing, side); i++) {
				tile = readPart(level, cursor.move(side), state, removing);
				if (tile == FRONT)
					return cursor.immutable();
				if (tile < 0 || !ChamberDimensions.floor(tile) || !ChamberDimensions.boundary(tile, facing, facing))
					break;
			}
		}
		return null;
	}

	private static int readPart(Level level, BlockPos pos, BlockState reference, boolean removing) {
		if (!removing && !level.isLoaded(pos))
			return -1;
		BlockState state = level.getBlockState(pos);
		if (state.getBlock() instanceof CultureChamberCoreBlock)
			return belongs(state, reference, FRONT) ? FRONT : -1;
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

	static boolean intact(Level level, BlockPos anchor, BlockState reference, ChamberDimensions size, int count) {
		Direction facing = reference.getValue(FACING);
		for (int i = 0; i < count; i++)
			if (!belongs(level.getBlockState(size.position(anchor, facing, i)), reference, size.part(i)))
				return false;
		return true;
	}

	static BlockState closedFloorPart(BlockState state) {
		int part = state.getValue(PART);
		if (!ChamberDimensions.casing(part))
			return original(state);
		int tile = part >= ChamberDimensions.FLOOR_FILL ? part - ChamberDimensions.FLOOR_FILL : part;
		return original(state).setValue(FACING, state.getValue(FACING)).setValue(BiotechCasingBlock.BASE, tile);
	}

	private static BlockState restoreMaterial(ServerLevel level, BlockPos pos, BlockState state, boolean keepFloor) {
		int part = state.getValue(PART);
		BlockState material = keepFloor && ChamberDimensions.floor(part) ? closedFloorPart(state) : original(state);
		if (part != ANCHOR_PART)
			return material;
		Direction facing = level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity anchor
			? anchor.packagerFacing() : Direction.UP;
		return material.setValue(BioPackagerBlock.FACING, facing)
			.setValue(BioPackagerBlock.POWERED, level.hasNeighborSignal(pos));
	}

	/** The missing block already has its replacement state when onRemove calls here. */
	@Nullable
	static ChamberFloor restoreShell(ServerLevel level, CultureChamberCoreBlockEntity core) {
		ChamberDimensions size = core.dimensions();
		BlockPos anchor = core.anchor();
		BlockState reference = core.getBlockState();
		Direction facing = core.facing();
		boolean keepFloor = intact(level, anchor, reference, size, size.layer());
		int count = core.ruptured() ? size.layer() : size.volume();
		List<BlockPos> changed = new ArrayList<>();
		for (int i = 0; i < count; i++) {
			int part = size.part(i);
			if (part == FRONT)
				continue;
			BlockPos pos = size.position(anchor, facing, i);
			BlockState state = level.getBlockState(pos);
			if (!belongs(state, reference, part))
				continue;
			BlockState restored = restoreMaterial(level, pos, state, keepFloor);
			if (level.setBlock(pos, restored, SWAP_FLAGS) && !ChamberDimensions.hollow(part))
				changed.add(pos);
		}
		BlockPos stand = core.getBlockPos();
		if (level.getBlockState(stand) == reference && level.getBlockEntity(stand) == core) {
			level.setBlock(stand, reference.setValue(CultureChamberCoreBlock.FORMED, false)
				.setValue(CultureChamberCoreBlock.JOINED, keepFloor), SWAP_FLAGS);
			changed.add(stand);
		}
		// Pane arms depend on the final neighbours, including panes outside the chamber.
		for (BlockPos pos : changed) {
			BlockState state = level.getBlockState(pos);
			if (isPane(state))
				level.setBlock(pos, Block.updateFromNeighbourShapes(state, level, pos), SWAP_FLAGS);
		}
		for (BlockPos pos : changed)
			notifyNeighbors(level, pos);
		return keepFloor ? new ChamberFloor(stand, facing, size) : null;
	}

	private static void notifyNeighbors(Level level, BlockPos pos) {
		level.updateNeighborsAt(pos, level.getBlockState(pos).getBlock());
		level.getBlockState(pos).updateNeighbourShapes(level, pos, Block.UPDATE_CLIENTS);
	}
}
