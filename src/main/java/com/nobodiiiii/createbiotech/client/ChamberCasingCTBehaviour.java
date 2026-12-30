package com.nobodiiiii.createbiotech.client;

import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import com.nobodiiiii.createbiotech.content.slimeculturechamber.BiotechCasingBlock;
import com.nobodiiiii.createbiotech.content.slimeculturechamber.LargeCultureChamberBlock;
import com.simibubi.create.content.decoration.encasing.EncasedCTBehaviour;
import com.simibubi.create.foundation.block.connected.CTType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/** The core's rim uses the same sheet as ordinary casings. Only the core rotates its UVs. */
final class ChamberCasingCTBehaviour extends EncasedCTBehaviour {
	ChamberCasingCTBehaviour() {
		super(CBSpriteShifts.BIOTECH_CASING);
	}

	static boolean usesCasing(BlockState state, Direction face) {
		if (state.getBlock() instanceof LargeCultureChamberBlock)
			return !state.getValue(LargeCultureChamberBlock.JOINED)
				&& face != Direction.DOWN && face != state.getValue(FACING);
		return BiotechCasingBlock.plain(state);
	}

	@Override
	public CTType getDataType(BlockAndTintGetter world, BlockPos pos, BlockState state, Direction face) {
		// Assembled floor tiles already have continuous UVs, so skip their neighbour scans.
		return usesCasing(state, face) ? super.getDataType(world, pos, state, face) : null;
	}

	@Override
	protected Direction getUpDirection(BlockAndTintGetter world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP && state.getBlock() instanceof LargeCultureChamberBlock
			? state.getValue(FACING).getOpposite() : super.getUpDirection(world, pos, state, face);
	}

	@Override
	protected Direction getRightDirection(BlockAndTintGetter world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP && state.getBlock() instanceof LargeCultureChamberBlock
			? state.getValue(FACING).getClockWise() : super.getRightDirection(world, pos, state, face);
	}

	@Override
	public boolean connectsTo(BlockState state, BlockState other, BlockAndTintGetter world, BlockPos pos,
		BlockPos otherPos, Direction face) {
		// Test the same step from both sides of a seam so the casing keeps its exposed rim too.
		if (state.getBlock() instanceof LargeCultureChamberBlock) {
			if (other.is(state.getBlock()) || acrossStep(state, pos, otherPos, face))
				return false;
		} else if (other.getBlock() instanceof LargeCultureChamberBlock && acrossStep(other, otherPos, pos, face))
			return false;
		return super.connectsTo(state, other, world, pos, otherPos, face);
	}

	private static boolean acrossStep(BlockState core, BlockPos pos, BlockPos neighbor, Direction face) {
		Direction front = core.getValue(FACING);
		return face == Direction.UP && front.getStepX() * (neighbor.getX() - pos.getX())
			+ front.getStepZ() * (neighbor.getZ() - pos.getZ()) > 0;
	}
}
