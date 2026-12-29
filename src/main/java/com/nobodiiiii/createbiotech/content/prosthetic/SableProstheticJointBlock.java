package com.nobodiiiii.createbiotech.content.prosthetic;

import dev.ryanhcode.sable.api.block.BlockSubLevelAssemblyListener;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;

/** Only loaded when Sable is installed. During a split both blocks still exist at
 * afterMove, and the destination already contains the original block entity data. */
final class SableProstheticJointBlock extends ProstheticJointBlock implements BlockSubLevelAssemblyListener {
	private SableProstheticJointBlock(Properties properties) {
		super(properties);
	}

	static ProstheticJointBlock forSable(Properties properties) {
		return new SableProstheticJointBlock(properties);
	}

	@Override
	public void afterMove(ServerLevel origin, ServerLevel destination, BlockState state, BlockPos oldPos, BlockPos newPos) {
		if (origin == destination && destination.getBlockEntity(newPos) instanceof ProstheticJointBlockEntity moved)
			ProstheticLinks.afterMove(destination, oldPos, moved);
	}
}
