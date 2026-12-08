package com.nobodiiiii.createbiotech.content.frogportal;

import static com.nobodiiiii.createbiotech.content.frogportal.FrogStomachWallBlock.SKYLIGHT_PASS;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;

/** Pink living terrain that cushions anything landing inside a Frog Stomach room. */
public class FrogStomachMucosaBlock extends Block {

	public static final MapCodec<FrogStomachMucosaBlock> CODEC = simpleCodec(FrogStomachMucosaBlock::new);

	public FrogStomachMucosaBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().trySetValue(SKYLIGHT_PASS, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SKYLIGHT_PASS);
	}

	@Override
	protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getOptionalValue(SKYLIGHT_PASS).orElse(false) ? 0 : super.getLightBlock(state, level, pos);
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getOptionalValue(SKYLIGHT_PASS).orElse(false) || super.propagatesSkylightDown(state, level, pos);
	}

	@Override
	protected MapCodec<? extends FrogStomachMucosaBlock> codec() {
		return CODEC;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}
}
