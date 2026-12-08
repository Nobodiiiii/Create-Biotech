package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/**
 * Indestructible shell enclosing each generated Frog Stomach room.
 */
public class FrogStomachWallBlock extends Block {

	public static final MapCodec<FrogStomachWallBlock> CODEC = simpleCodec(FrogStomachWallBlock::new);
	public static final BooleanProperty SKYLIGHT_PASS = BooleanProperty.create("skylight_pass");

	public FrogStomachWallBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(SKYLIGHT_PASS, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(SKYLIGHT_PASS);
	}

	// Keep full collision and model occlusion. The default light engine face-shape flag is false.
	@Override
	protected int getLightBlock(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getValue(SKYLIGHT_PASS) ? 0 : super.getLightBlock(state, level, pos);
	}

	@Override
	protected boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getValue(SKYLIGHT_PASS) || super.propagatesSkylightDown(state, level, pos);
	}

	@Override
	protected MapCodec<? extends FrogStomachWallBlock> codec() {
		return CODEC;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}
}
