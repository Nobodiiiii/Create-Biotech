package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** The unassembled front panel. Once assembled, the floor controller owns all machine state. */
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
	public LargeCultureChamberBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LargeCultureChamberBlockEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
		BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty())
			return InteractionResult.PASS;
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity core) {
			boolean formed = core.forceStructureCheck();
			player.displayClientMessage(Component.translatable(getDescriptionId() +
				(formed ? ".status.formed" : ".status.not_formed")), true);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
