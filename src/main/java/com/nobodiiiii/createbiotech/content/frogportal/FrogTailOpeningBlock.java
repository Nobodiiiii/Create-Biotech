package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;

/** Invisible controller in the lower corner of the future portal field. */
public class FrogTailOpeningBlock extends BaseEntityBlock {

	public static final MapCodec<FrogTailOpeningBlock> CODEC = simpleCodec(FrogTailOpeningBlock::new);

	public FrogTailOpeningBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<FrogTailOpeningBlock> codec() {
		return CODEC;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FrogTailOpeningBlockEntity(pos, state);
	}

	@Override
	public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
		return false;
	}

	@Nullable
	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, CBBlockEntityTypes.FROG_TAIL_OPENING.get(),
			FrogTailOpeningBlockEntity::tick);
	}
}
