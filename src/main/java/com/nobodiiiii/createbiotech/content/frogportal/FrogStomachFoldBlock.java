package com.nobodiiiii.createbiotech.content.frogportal;

import static com.nobodiiiii.createbiotech.content.frogportal.FrogStomachWallBlock.SKYLIGHT_PASS;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Cushioned, axis-aligned tissue forming the ridges of the stomach lining. */
public class FrogStomachFoldBlock extends RotatedPillarBlock {

	public static final MapCodec<FrogStomachFoldBlock> CODEC = simpleCodec(FrogStomachFoldBlock::new);

	public FrogStomachFoldBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(SKYLIGHT_PASS, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(SKYLIGHT_PASS);
	}

	@Override
	protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getValue(SKYLIGHT_PASS) ? 0 : super.getLightBlock(state, level, pos);
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getValue(SKYLIGHT_PASS) || super.propagatesSkylightDown(state, level, pos);
	}

	@Override
	public MapCodec<? extends FrogStomachFoldBlock> codec() {
		return CODEC;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}
}
