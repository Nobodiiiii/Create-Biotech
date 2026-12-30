package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlock.JOINED;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import java.util.Objects;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.neoforged.neoforge.items.IItemHandler;

/** Watches the surrounding blocks until the core can form a large culture chamber. */
public final class CultureChamberCoreBlockEntity extends ChamberCoreBlockEntity {
	private final GreenprintInventory greenprints = new GreenprintInventory(this);
	@Nullable
	private ChamberFloor floor;

	public CultureChamberCoreBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.CULTURE_CHAMBER_CORE.get(), pos, state);
	}

	public IItemHandler greenprints() {
		return greenprints;
	}

	@Override
	protected BoundingBox watchBounds() {
		int radius = ChamberDimensions.MAX - 1;
		Direction facing = getBlockState().getValue(FACING);
		return BoundingBox.fromCorners(worldPosition.relative(facing.getClockWise(), radius - 1),
			worldPosition.relative(facing.getCounterClockWise(), radius - 1).relative(facing.getOpposite(), radius).above(radius));
	}

	@Override
	protected boolean checkStructure(ServerLevel level) {
		if (level.isDebug() || level.restoringBlockSnapshots || level.captureBlockSnapshots
			|| floor != null && !floor.loaded(level))
			return false;
		BlockState state = getBlockState();
		Direction facing = state.getValue(FACING);
		// Glass walls may enclose a smaller chamber than the largest available floor.
		if (ChamberAssembly.tryForm(level, worldPosition, facing, floor))
			return true;
		if (isRemoved())
			return false;
		ChamberFloor next = ChamberFloor.largest(level, worldPosition, facing, floor);
		boolean changed = !Objects.equals(next, floor);
		if (changed && floor != null)
			floor.release(level, next);
		if (next != null)
			next.apply(level, floor);
		if (changed) {
			floor = next;
			setChanged();
		}
		boolean joined = next != null;
		if (state.getValue(JOINED) != joined)
			level.setBlock(worldPosition, state.setValue(JOINED, joined), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		return false;
	}

	void adoptFloor(ChamberDimensions size) {
		// The next structure check must recognize these shaped casings as this core's own tiles.
		floor = new ChamberFloor(worldPosition, getBlockState().getValue(FACING), size);
	}

	void releaseFloor(ServerLevel level) {
		if (floor != null) {
			floor.release(level, null);
			floor = null;
			setChanged();
		}
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (floor != null)
			floor.size().write(tag);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		floor = tag.contains("ChamberSize")
			? new ChamberFloor(worldPosition, getBlockState().getValue(FACING), ChamberDimensions.read(tag)) : null;
	}
}
