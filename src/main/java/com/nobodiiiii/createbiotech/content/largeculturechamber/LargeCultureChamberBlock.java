package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlock;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

public class LargeCultureChamberBlock extends ChamberCoreBlock {
	public static final MapCodec<LargeCultureChamberBlock> CODEC = simpleCodec(LargeCultureChamberBlock::new);

	public LargeCultureChamberBlock(Properties properties) {
		super(properties);
	}

	@Override
	protected MapCodec<LargeCultureChamberBlock> codec() {
		return CODEC;
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LargeCultureChamberBlockEntity(pos, state);
	}

	@Override
	@Nullable
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		return level.isClientSide ? null : createTickerHelper(type, CBBlockEntityTypes.LARGE_CULTURE_CHAMBER.get(),
			(world, pos, blockState, core) -> core.tick());
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
		BlockHitResult hit) {
		// Let players build directly against the core while holding a casing or pane.
		if (!player.getMainHandItem().isEmpty())
			return InteractionResult.PASS;
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity core) {
			core.forceStructureCheck();
			player.displayClientMessage(core.getStructureStatus(), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
