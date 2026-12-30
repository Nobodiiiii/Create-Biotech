package com.nobodiiiii.createbiotech.content.largeculturechamber;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.common.util.BlockSnapshot;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.ANCHOR_PART;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.FACING;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlock.PART;

public class LargeCultureChamberItem extends BlockItem {

	public LargeCultureChamberItem(LargeCultureChamberBlock block, Properties properties) {
		super(block, properties);
	}

	@Override
	protected boolean placeBlock(BlockPlaceContext context, BlockState state) {
		Level level = context.getLevel();
		Player player = context.getPlayer();
		BlockPos anchor = context.getClickedPos();
		Direction facing = state.getValue(FACING);
		// Place the finished state of a minimum-size shell made with ordinary glass panes.
		ChamberDimensions size = ChamberDimensions.STANDARD;
		BlockPos[] positions = new BlockPos[size.volume()];
		for (int i = 0; i < positions.length; i++) {
			int part = size.part(i);
			BlockPos pos = size.position(anchor, facing, i);
			if (level.isOutsideBuildHeight(pos) || !level.getWorldBorder().isWithinBounds(pos)
				|| !level.isLoaded(pos) || (player != null && !level.mayInteract(player, pos)))
				return false;
			positions[i] = pos;
			if (part == ANCHOR_PART)
				continue;
			BlockPlaceContext partContext = BlockPlaceContext.at(context, pos, context.getClickedFace());
			if (!partContext.replacingClickedOnBlock() || !canPlace(partContext, partState(state, part)))
				return false;
		}

		// Place the clicked hatch last. No block entity is exchanged at the stand.
		int flags = Block.UPDATE_ALL | Block.UPDATE_IMMEDIATE;
		BlockSnapshot[] previous = new BlockSnapshot[positions.length];
		for (int i = 0; i < positions.length; i++) {
			int part = size.part(i);
			if (part == ANCHOR_PART)
				continue;
			BlockPos pos = positions[i];
			BlockSnapshot snapshot = BlockSnapshot.create(level.dimension(), level, pos, flags);
			if (!level.setBlock(pos, partState(state, part), flags)) {
				restoreParts(previous);
				return false;
			}
			previous[i] = snapshot;
		}
		if (super.placeBlock(context, state)) {
			if (level instanceof ServerLevel server
				&& level.getBlockEntity(size.coreFromAnchor(anchor, facing)) instanceof CultureChamberCoreBlockEntity core)
				core.assembled(server, size);
			return true;
		}
		restoreParts(previous);
		return false;
	}

	private static BlockState partState(BlockState state, int part) {
		return part == ChamberAssembly.FRONT ? ChamberAssembly.formedCore(state.getValue(FACING)) : state.setValue(PART, part);
	}

	private static void restoreParts(BlockSnapshot[] previous) {
		for (int part = previous.length - 1; part >= 0; part--) {
			if (previous[part] != null)
				previous[part].restore();
		}
	}
}
