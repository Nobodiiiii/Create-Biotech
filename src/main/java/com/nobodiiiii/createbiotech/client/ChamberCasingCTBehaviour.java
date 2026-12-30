package com.nobodiiiii.createbiotech.client;

import com.nobodiiiii.createbiotech.content.largeculturechamber.BiotechCasingBlock;
import com.simibubi.create.content.decoration.encasing.EncasedCTBehaviour;
import com.simibubi.create.foundation.block.connected.CTType;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;

/** Only loose casings connect. Chamber floor tiles already have continuous UVs. */
final class ChamberCasingCTBehaviour extends EncasedCTBehaviour {
	ChamberCasingCTBehaviour() {
		super(CBSpriteShifts.BIOTECH_CASING);
	}

	static boolean usesCasing(BlockState state, Direction face) {
		return BiotechCasingBlock.plain(state);
	}

	@Override
	public CTType getDataType(BlockAndTintGetter world, BlockPos pos, BlockState state, Direction face) {
		return usesCasing(state, face) ? super.getDataType(world, pos, state, face) : null;
	}
}
