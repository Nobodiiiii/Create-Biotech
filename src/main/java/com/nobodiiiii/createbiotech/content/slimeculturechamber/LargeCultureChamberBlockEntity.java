package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Non-ticking registration for the front panel, including cores saved with the old CoreOffset hint. */
public final class LargeCultureChamberBlockEntity extends ChamberCoreBlockEntity {
	public LargeCultureChamberBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.LARGE_CULTURE_CHAMBER.get(), pos, state);
	}

	@Override
	protected BoundingBox watchBounds() {
		int radius = ChamberDimensions.MAX - 1;
		return BoundingBox.fromCorners(worldPosition.offset(-radius, 0, -radius),
			worldPosition.offset(radius, radius, radius));
	}

	@Override
	protected boolean shouldCheckChange(BlockPos pos, BlockState state) {
		// The core sits on a central cell of one of the four possible front edges.
		int half = ChamberDimensions.MAX / 2;
		return Math.abs(pos.getX() - worldPosition.getX()) <= half || Math.abs(pos.getZ() - worldPosition.getZ()) <= half;
	}

	@Override
	protected boolean checkStructure(ServerLevel level) {
		return ChamberAssembly.tryForm(level, worldPosition);
	}
}
