package com.nobodiiiii.createbiotech.foundation.block;

import com.simibubi.create.content.equipment.wrench.IWrenchable;

import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

/** A chamber core becomes part of the surrounding casing when its structure is complete. */
public abstract class ChamberCoreBlock extends BaseEntityBlock implements IWrenchable {
	public static final BooleanProperty FORMED = BooleanProperty.create("formed");
	public static final int RECHECK_INTERVAL_TICKS = 20;

	protected ChamberCoreBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FORMED, false));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FORMED);
	}

	@Override
	public RenderShape getRenderShape(BlockState state) {
		return RenderShape.MODEL;
	}

	public static void syncFormed(BlockEntity controller, boolean formed) {
		Level level = controller.getLevel();
		if (level == null || level.isClientSide)
			return;
		BlockState state = controller.getBlockState();
		if (state.hasProperty(FORMED) && state.getValue(FORMED) != formed)
			level.setBlock(controller.getBlockPos(), state.setValue(FORMED, formed), Block.UPDATE_ALL);
	}
}
