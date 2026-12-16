package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Map;

import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.block.Block;

public final class EmptyComputerItem extends BlockItem {
	public EmptyComputerItem(Block block, Properties properties) {
		super(block, properties);
	}

	@Override
	public void registerBlocks(Map<Block, Item> blockToItemMap, Item item) {
		// Keep computer as the block's canonical item. Only an unoccupied machine picks as empty.
	}

	@Override
	public String getDescriptionId() {
		return "item.create_biotech.empty_computer";
	}
}
