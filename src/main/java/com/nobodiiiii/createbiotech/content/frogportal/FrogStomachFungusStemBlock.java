package com.nobodiiiii.createbiotech.content.frogportal;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FrogStomachFungusStemBlock extends RotatedPillarBlock {

	public static final MapCodec<FrogStomachFungusStemBlock> CODEC = simpleCodec(FrogStomachFungusStemBlock::new);
	private static final Direction[] SIDES = Direction.values();

	public FrogStomachFungusStemBlock(Properties properties) {
		// Side holes are computed from neighbors. Collision still fills the block.
		super(properties.dynamicShape().forceSolidOn());
	}

	@Override
	public MapCodec<FrogStomachFungusStemBlock> codec() {
		return CODEC;
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return FrogStemDuctShape.forConnections(state.getValue(AXIS), sideConnections(level, pos, state));
	}

	@Override
	protected boolean useShapeForLightOcclusion(BlockState state) {
		return true;
	}

	@Nullable
	static Axis stemAxis(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof FrogStomachFungusStemBlock ? state.getValue(AXIS) : null;
	}

	public static int sideConnections(BlockGetter level, BlockPos pos, BlockState state) {
		Axis axis = state.getValue(AXIS);
		int sides = 0;
		for (Direction side : SIDES) {
			Axis sideAxis = side.getAxis();
			if (sideAxis == axis)
				continue;
			BlockPos neighbor = pos.relative(side);
			if (level instanceof Level world && !world.isLoaded(neighbor))
				continue;
			if (stemAxis(level.getBlockState(neighbor)) == sideAxis)
				sides |= FrogStemDuctShape.sideBit(side);
		}
		return sides;
	}
}
