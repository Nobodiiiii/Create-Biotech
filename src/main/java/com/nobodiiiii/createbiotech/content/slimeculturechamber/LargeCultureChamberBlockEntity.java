package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout;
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
		return ChamberLayout.candidateBounds(worldPosition, SlimeCultureChamberBlock.WIDTH);
	}

	@Override
	protected boolean shouldCheckChange(BlockPos pos, BlockState state) {
		// The four 3x3 footprints share a 5x5 envelope but never occupy its four corners.
		return Math.abs(pos.getX() - worldPosition.getX()) < 2 || Math.abs(pos.getZ() - worldPosition.getZ()) < 2;
	}

	@Override
	protected boolean checkStructure(ServerLevel level) {
		return ChamberAssembly.tryForm(level, worldPosition);
	}
}
