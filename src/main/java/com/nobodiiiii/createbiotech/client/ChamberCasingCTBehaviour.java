package com.nobodiiiii.createbiotech.client;

import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import java.util.List;

import com.nobodiiiii.createbiotech.content.largeculturechamber.BiotechCasingBlock;
import com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlock;
import com.simibubi.create.content.decoration.encasing.EncasedCTBehaviour;
import com.simibubi.create.foundation.block.connected.CTModel;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.simibubi.create.foundation.block.connected.CTType;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;

/** The core and ordinary casings connect to each other but use separate sprite sheets. */
final class ChamberCasingCTBehaviour extends EncasedCTBehaviour {
	ChamberCasingCTBehaviour(CTSpriteShiftEntry shift) {
		super(shift);
	}

	static BakedModel coreModel(BakedModel model) {
		return new CTModel(model, new ChamberCasingCTBehaviour(CBSpriteShifts.CULTURE_CHAMBER_CORE)) {
			@Override
			public List<BakedQuad> getQuads(BlockState state, Direction side, RandomSource random, ModelData data,
				RenderType renderType) {
				// Only exterior panels have a cull face. The inner lining shares the lid's UVs.
				return side == null ? model.getQuads(state, null, random, data, renderType)
					: super.getQuads(state, side, random, data, renderType);
			}
		};
	}

	@Override
	protected boolean reverseUVsHorizontally(BlockState state, Direction face) {
		// The local east panel reuses the west panel with reversed U coordinates.
		return state.getBlock() instanceof CultureChamberCoreBlock && face == state.getValue(FACING).getCounterClockWise();
	}

	static boolean usesCasing(BlockState state, Direction face) {
		if (state.getBlock() instanceof CultureChamberCoreBlock)
			return !state.getValue(CultureChamberCoreBlock.JOINED)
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
		return face == Direction.UP && state.getBlock() instanceof CultureChamberCoreBlock
			? state.getValue(FACING).getOpposite() : super.getUpDirection(world, pos, state, face);
	}

	@Override
	protected Direction getRightDirection(BlockAndTintGetter world, BlockPos pos, BlockState state, Direction face) {
		return face == Direction.UP && state.getBlock() instanceof CultureChamberCoreBlock
			? state.getValue(FACING).getClockWise() : super.getRightDirection(world, pos, state, face);
	}

	@Override
	public boolean connectsTo(BlockState state, BlockState other, BlockAndTintGetter world, BlockPos pos,
		BlockPos otherPos, Direction face) {
		// Test the same step from both sides of a seam so the casing keeps its exposed rim too.
		if (state.getBlock() instanceof CultureChamberCoreBlock) {
			if (other.is(state.getBlock()) || acrossStep(state, pos, otherPos, face))
				return false;
		} else if (other.getBlock() instanceof CultureChamberCoreBlock && acrossStep(other, otherPos, pos, face))
			return false;
		return super.connectsTo(state, other, world, pos, otherPos, face);
	}

	private static boolean acrossStep(BlockState core, BlockPos pos, BlockPos neighbor, Direction face) {
		Direction front = core.getValue(FACING);
		return face == Direction.UP && front.getStepX() * (neighbor.getX() - pos.getX())
			+ front.getStepZ() * (neighbor.getZ() - pos.getZ()) > 0;
	}
}
