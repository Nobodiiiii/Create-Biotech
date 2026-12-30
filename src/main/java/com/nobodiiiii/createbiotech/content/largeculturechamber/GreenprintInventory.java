package com.nobodiiiii.createbiotech.content.largeculturechamber;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;

/** Only the core exposes this slot. A funnel on a box port must never pull out the Greenprint. */
final class GreenprintInventory implements IItemHandler {
	private final BlockEntity core;

	GreenprintInventory(BlockEntity core) {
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
		return slot == 0 && !core.isRemoved() ? ChamberInventory.contents(core).copyOne() : ItemStack.EMPTY;
	}

	@Override
	public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
		if (!isItemValid(slot, stack) || !getStackInSlot(slot).isEmpty() || !change(stack, simulate))
			return stack;
		return stack.getCount() == 1 ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - 1);
	}

	@Override
	public ItemStack extractItem(int slot, int amount, boolean simulate) {
		if (amount <= 0)
			return ItemStack.EMPTY;
		ItemStack current = getStackInSlot(slot);
		return !current.isEmpty() && change(ItemStack.EMPTY, simulate) ? current : ItemStack.EMPTY;
	}

	private boolean change(ItemStack stack, boolean simulate) {
		if (core.isRemoved() || !(core.getLevel() instanceof ServerLevel))
			return false;
		if (core instanceof LargeCultureChamberBlockEntity front) {
			var chamber = front.attachedController();
			return chamber != null && chamber.changeGreenprint(stack, simulate, null);
		}
		// Before assembly there is no chamber size yet. Preserve both box slots until the core attaches.
		if (!stack.isEmpty() && GreenprintData.readForChamber(stack) == null)
			return false;
		if (!simulate) {
			var slots = ChamberInventory.unpack(ChamberInventory.contents(core));
			slots.set(0, stack.copyWithCount(1));
			ChamberInventory.store(core, ItemContainerContents.fromItems(slots));
		}
		return true;
	}
}
