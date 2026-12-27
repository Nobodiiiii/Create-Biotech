package com.nobodiiiii.createbiotech.foundation.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;

/** Native block ticks wake up a dormant core when its chunk returns to simulation range. */
public abstract class ChamberCoreBlock extends BaseEntityBlock implements IWrenchable {
	protected ChamberCoreBlock(Properties properties) {
		super(properties);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		// A pre-watch culture core may have only a saved block tick. Create and persist its BE once.
		boolean missing = level.getChunkAt(pos).getBlockEntity(pos) == null;
		if (level.getBlockEntity(pos) instanceof ChamberCoreBlockEntity core) {
			if (missing)
				core.setChanged();
			core.requestStructureCheck();
		}
	}
}
