package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.ANCHOR_PART;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.FACING;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.PART;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.PART_COUNT;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.SOURCE;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.WIDTH;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlock.partPos;

import java.util.ArrayList;
import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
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

/** Converts a hand-built shell to the same parts, controller and ports used by the chamber item. */
final class ChamberAssembly {
	static final int FRONT = ANCHOR_PART + WIDTH;
	static final int LAYER = WIDTH * WIDTH;
	private static final int ROOF_START = PART_COUNT - LAYER;
	private static final int SWAP_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

	private ChamberAssembly() {}

	// Keep the source on each part so mining still resolves its loot after the controller is gone.
	enum Source implements StringRepresentable {
		PLACED, BUILT, FRAMED, WET_GLASS, WET_FRAMED;

		@Override
		public String getSerializedName() {
			return name().toLowerCase(java.util.Locale.ROOT);
		}

		boolean wet() {
			return this == WET_GLASS || this == WET_FRAMED;
		}
	}

	static boolean tryForm(ServerLevel level, BlockPos core) {
		if (level.restoringBlockSnapshots || level.captureBlockSnapshots || !isPane(level.getBlockState(core.above())))
			return false;
		Direction facing = ChamberLayout.find(level, core, WIDTH, ChamberLayout.CorePosition.EDGE_CENTER,
			origin -> checkShell(level, core, origin.offset(1, 0, 1)));
		if (facing == null)
			return false;
		BlockPos anchor = core.relative(facing.getOpposite());
		BlockState base = CBBlocks.SLIME_CULTURE_CHAMBER.get().defaultBlockState()
			.setValue(FACING, facing).setValue(SOURCE, Source.BUILT);
		// Install the anchor first so a failed conversion can use normal disassembly. Replace the core last.
		if (!install(level, anchor, base, ANCHOR_PART))
			return false;
		for (int part = 0; part < PART_COUNT; part++) {
			if (part == ANCHOR_PART || part == FRONT)
				continue;
			if (!belongs(level.getBlockState(anchor), base, ANCHOR_PART))
				return false;
			if (!install(level, partPos(anchor, facing, part), base, part)) {
				restore(level, anchor, base);
				return false;
			}
		}
		if (!belongs(level.getBlockState(anchor), base, ANCHOR_PART) || !install(level, core, base, FRONT)) {
			restore(level, anchor, base);
			return false;
		}
		for (int part = 0; part < PART_COUNT; part++)
			notifyNeighbors(level, partPos(anchor, facing, part));
		return belongs(level.getBlockState(anchor), base, ANCHOR_PART);
	}

	@Nullable
	private static Direction checkShell(Level level, BlockPos core, BlockPos anchor) {
		Direction facing = Direction.fromDelta(core.getX() - anchor.getX(), 0, core.getZ() - anchor.getZ());
		if (facing == null)
			return null;
		for (int part = 0; part < PART_COUNT; part++)
			if (sourceOf(level.getBlockState(partPos(anchor, facing, part)), part) == null)
				return null;
		return facing;
	}

	private static boolean isPane(BlockState state) {
		return state.is(Blocks.GLASS_PANE) || AllPaletteBlocks.FRAMED_GLASS_PANE.has(state);
	}

	@Nullable
	private static Block fixedMaterial(int part) {
		if (part == FRONT)
			return CBBlocks.LARGE_CULTURE_CHAMBER.get();
		if (part < LAYER || part == ROOF_START + ANCHOR_PART)
			return CBBlocks.BIOTECH_CASING.get();
		return part % LAYER == ANCHOR_PART ? Blocks.AIR : null;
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
		Source source = sourceOf(level.getBlockState(pos), part);
		return source != null && level.setBlock(pos, base.setValue(PART, part).setValue(SOURCE, source), SWAP_FLAGS);
	}

	static boolean canChangeShell(ServerLevel level, BlockPos anchor) {
		return !level.isDebug() && !level.restoringBlockSnapshots && !level.captureBlockSnapshots
			&& ChamberLayout.isLoaded(level, anchor.offset(-1, 0, -1), WIDTH);
	}

	/** The controller has already marked the floor as independent of the shell. */
	static void burst(ServerLevel level, BlockPos anchor, BlockState base) {
		Direction facing = base.getValue(FACING);
		List<BlockPos> changed = new ArrayList<>(PART_COUNT - LAYER);
		for (int part = LAYER; part < PART_COUNT; part++) {
			BlockPos pos = partPos(anchor, facing, part);
			BlockState state = level.getBlockState(pos);
			if (!belongs(state, base, part))
				continue;
			if (!level.setBlock(pos, state.getFluidState().createLegacyBlock(), SWAP_FLAGS | Block.UPDATE_SUPPRESS_DROPS))
				continue;
			changed.add(pos);
			BlockState material = original(state);
			if (!material.isAir())
				level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, material),
					pos.getX() + .5, pos.getY() + .5, pos.getZ() + .5, 5, .25, .25, .25, .08);
		}
		for (BlockPos pos : changed)
			notifyNeighbors(level, pos);
		level.playSound(null, anchor.above(2), SoundEvents.GLASS_BREAK, SoundSource.BLOCKS, 1.2f, .8f);
	}

	/** A rebuilt shell can be joined to the existing controller without replacing its inventory or ports. */
	static boolean tryRepair(ServerLevel level, BlockPos anchor, BlockState base) {
		if (!built(base) || !canChangeShell(level, anchor))
			return false;
		Direction facing = base.getValue(FACING);
		for (int part = LAYER; part < PART_COUNT; part++)
			if (sourceOf(level.getBlockState(partPos(anchor, facing, part)), part) == null)
				return false;
		for (int part = LAYER; part < PART_COUNT; part++) {
			if (!belongs(level.getBlockState(anchor), base, ANCHOR_PART)
				|| !install(level, partPos(anchor, facing, part), base, part)) {
				restoreShell(level, anchor, base, LAYER);
				return false;
			}
		}
		for (int part = LAYER; part < PART_COUNT; part++)
			notifyNeighbors(level, partPos(anchor, facing, part));
		return true;
	}

	static boolean built(BlockState state) {
		return state.getValue(SOURCE) != Source.PLACED;
	}

	static boolean belongs(BlockState actual, BlockState reference, int part) {
		return actual.is(reference.getBlock()) && actual.getValue(PART) == part
			&& actual.getValue(FACING) == reference.getValue(FACING) && built(actual) == built(reference);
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

	static void restoreShell(Level level, BlockPos anchor, BlockState reference) {
		restoreShell(level, anchor, reference, 0);
	}

	private static void restoreShell(Level level, BlockPos anchor, BlockState reference, int firstPart) {
		List<BlockPos> changed = new ArrayList<>(PART_COUNT);
		for (int part = firstPart; part < PART_COUNT; part++) {
			if (part == ANCHOR_PART)
				continue;
			BlockPos pos = partPos(anchor, reference.getValue(FACING), part);
			BlockState state = level.getBlockState(pos);
			if (belongs(state, reference, part) && level.setBlock(pos, original(state), SWAP_FLAGS))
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
