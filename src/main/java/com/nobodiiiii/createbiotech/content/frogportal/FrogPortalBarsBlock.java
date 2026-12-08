package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.simibubi.create.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;

public final class FrogPortalBarsBlock extends IronBarsBlock {
	public FrogPortalBarsBlock(Properties properties) {
		super(properties);
	}

	@Override
	public String getDescriptionId() {
		return AllBlocks.ANDESITE_BARS.get().getDescriptionId();
	}

	@Override
	public BlockState getAppearance(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side,
		@Nullable BlockState queryState, @Nullable BlockPos queryPos) {
		return FrogStomachMaterials.barsState(state, level, pos);
	}

	@Override
	public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
		return FrogStomachMaterials.barsState(state, level, pos).getSoundType(level, pos, entity);
	}
}
