package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import com.simibubi.create.content.decoration.encasing.CasingBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A loose casing or one of the nine closed floor tiles. Neither needs a block entity. */
public final class BiotechCasingBlock extends CasingBlock {
	private static final int PLAIN = 9;
	static final IntegerProperty BASE = IntegerProperty.create("base", 0, PLAIN);

	public BiotechCasingBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(BASE, PLAIN).setValue(FACING, Direction.SOUTH));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(BASE, FACING);
	}

	public static boolean plain(BlockState state) {
		return state.getValue(BASE) == PLAIN;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState old, boolean moving) {
		super.onPlace(state, level, pos, old, moving);
		if (level.isClientSide || old.is(this) || plain(state))
			return;
		// An intact floor passes directly to the core. Pasted or moved tiles still need a new claim.
		if (!moving && old.getBlock() instanceof LargeCultureChamberBlock
			&& ChamberDimensions.floor(old.getValue(LargeCultureChamberBlock.PART))
			&& state == ChamberAssembly.closedFloorPart(old))
			return;
		level.setBlock(pos, defaultBlockState(), Block.UPDATE_ALL);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return plain(state) ? super.getShape(state, level, pos, context)
			: LargeCultureChamberBlock.partShape(ChamberDimensions.FLOOR_FILL + state.getValue(BASE), state.getValue(FACING));
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return plain(state) ? state : state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE || plain(state))
			return state;
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
			.setValue(BASE, ChamberDimensions.mirror(state.getValue(BASE)));
	}
}
