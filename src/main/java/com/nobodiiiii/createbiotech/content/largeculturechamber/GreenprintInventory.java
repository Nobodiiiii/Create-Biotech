package com.nobodiiiii.createbiotech.content.largeculturechamber;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;

import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;

/** Only the core exposes this slot. A funnel on a box port must never pull out the Greenprint. */
final class GreenprintInventory implements IItemHandler {
	private final CultureChamberCoreBlockEntity core;

	GreenprintInventory(CultureChamberCoreBlockEntity core) {
		this.core = core;
	}

	@Override
	public int getSlots() {
		return 1;
	}

	@Override
	public int getSlotLimit(int slot) {
		return 1;
	}

	@Override
	public boolean isItemValid(int slot, ItemStack stack) {
		return slot == 0 && GreenprintItem.isBound(stack);
	}

	@Override
	public ItemStack getStackInSlot(int slot) {
		if (slot != 0 || core.isRemoved())
			return ItemStack.EMPTY;
		ItemStack stack = core.greenprint();
		return isItemValid(slot, stack) ? stack : ItemStack.EMPTY;
	}

	@Override
	public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
		if (!isItemValid(slot, stack) || !core.greenprint().isEmpty() || !core.changeGreenprint(stack, simulate, null))
			return stack;
		return stack.getCount() == 1 ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - 1);
	}

	@Override
	public ItemStack extractItem(int slot, int amount, boolean simulate) {
		if (amount <= 0)
			return ItemStack.EMPTY;
		ItemStack current = getStackInSlot(slot);
		return !current.isEmpty() && core.changeGreenprint(ItemStack.EMPTY, simulate, null) ? current : ItemStack.EMPTY;
	}
}
