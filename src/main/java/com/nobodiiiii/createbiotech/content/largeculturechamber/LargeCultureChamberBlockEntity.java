package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

/** Ports forward capabilities to the core. The hatch remembers the packager it replaced. */
public final class LargeCultureChamberBlockEntity extends BlockEntity {
	static final ModelProperty<Boolean> HATCH_ACTIVE = new ModelProperty<>();
	private static final ModelData ACTIVE_DECK = ModelData.builder().with(HATCH_ACTIVE, true).build();
	private boolean activeDeck;
	private Direction packagerFacing = Direction.UP;

	public LargeCultureChamberBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.LARGE_CULTURE_CHAMBER.get(), pos, state);
	}

	private boolean hatch() {
		return getBlockState().getValue(LargeCultureChamberBlock.PART) == LargeCultureChamberBlock.ANCHOR_PART;
	}

	void rememberPackager(Direction facing) {
		packagerFacing = facing;
		setChanged();
	}

	Direction packagerFacing() {
		return packagerFacing;
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (hatch())
			tag.putByte("PackagerFacing", (byte) packagerFacing.get3DDataValue());
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		packagerFacing = tag.contains("PackagerFacing") ? Direction.from3DDataValue(tag.getByte("PackagerFacing")) : Direction.UP;
	}

	@Nullable
	private CultureChamberCoreBlockEntity connectedCore(@Nullable Direction side) {
		if (level == null || isRemoved() || side == null || side != ChamberPort.outward(getBlockState()))
			return null;
		return LargeCultureChamberBlock.controller(level, worldPosition, getBlockState());
	}

	@Nullable
	public IItemHandler items(@Nullable Direction side) {
		// Create's Item Hatch queries the attached inventory without a side.
		if (side == null && level != null) {
			side = ChamberPort.outward(getBlockState());
			if (side == null)
				return null;
			BlockPos adjacent = worldPosition.relative(side);
			if (!level.isLoaded(adjacent) || !ChamberPort.hatchFacesPort(level.getBlockState(adjacent), side))
				return null;
		}
		var core = connectedCore(side);
		return core == null ? null : core.items();
	}

	@Nullable
	public IFluidHandler fluids(@Nullable Direction side) {
		var core = connectedCore(side);
		return core == null ? null : core.fluids();
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level == null)
			return;
		if (!hatch())
			CBMultiBlockLifecycle.scheduleValidation(level, worldPosition, getBlockState().getBlock());
		else if (level.isClientSide) {
			var core = LargeCultureChamberBlock.controller(level, worldPosition, getBlockState());
			setActiveDeck(core != null && core.releasing());
		}
	}

	@Override
	public ModelData getModelData() {
		return activeDeck ? ACTIVE_DECK : ModelData.EMPTY;
	}

	void setActiveDeck(boolean active) {
		if (activeDeck == active || level == null || !level.isClientSide || !hatch())
			return;
		activeDeck = active;
		requestModelDataUpdate();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
	}
}
