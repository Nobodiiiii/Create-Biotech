package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.foundation.item.DeferredExtractionPreviewProvider;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.NonNullList;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/** One stack of empty boxes in, one requested package out. All ports share this handler. */
final class ChamberInventory implements IItemHandler, DeferredExtractionPreviewProvider {
	static final int INPUT = 0;
	private static final int OUTPUT = 1;

	private final LargeCultureChamberBlockEntity owner;
	private final ItemStackHandler boxes = new ItemStackHandler(1);
	private ItemStack output = ItemStack.EMPTY;
	private ItemStack preview = ItemStack.EMPTY;
	private boolean requested;

	ChamberInventory(LargeCultureChamberBlockEntity owner) {
		this.owner = owner;
	}

	@Override
	public int getSlots() {
		return 2;
	}

	@Override
	public int getSlotLimit(int slot) {
		return slot == INPUT ? CBItems.EMPTY_CARDBOARD_BOX.get().getDefaultMaxStackSize() : 1;
	}

	@Override
	public boolean isItemValid(int slot, ItemStack stack) {
		return slot == INPUT && CapturedEntityBoxHelper.isEmptyBox(stack);
	}

	@Override
	public ItemStack getStackInSlot(int slot) {
		if (slot == INPUT)
			return boxes.getStackInSlot(INPUT);
		return slot == OUTPUT && !owner.releasing() && !owner.ruptured() ? output : ItemStack.EMPTY;
	}

	@Override
	public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
		if (!owner.itemsAvailable() || !isItemValid(slot, stack))
			return stack;
		// The handler may retain its argument. Never let a player's held stack alias our inventory.
		ItemStack remainder = boxes.insertItem(INPUT, simulate ? stack : stack.copy(), simulate);
		if (!simulate && remainder.getCount() != stack.getCount())
			owner.itemsChanged();
		return remainder;
	}

	ItemStack takeBoxes() {
		resetPreview();
		return boxes.extractItem(INPUT, Integer.MAX_VALUE, false);
	}

	boolean hasPackage() {
		return !output.isEmpty();
	}

	void resetPreview() {
		preview = ItemStack.EMPTY;
		requested = false;
	}

	private ItemStack preview() {
		ItemStack input = boxes.getStackInSlot(INPUT);
		if (!owner.readyToRelease() || input.isEmpty() || hasPackage() || !owner.itemsAvailable())
			return ItemStack.EMPTY;
		if (preview.isEmpty())
			preview = owner.boxMimic(input);
		return preview;
	}

	@Override
	public ItemStack getDeferredExtractionPreview(int slot) {
		return slot == OUTPUT ? preview().copy() : ItemStack.EMPTY;
	}

	@Override
	public ItemStack extractItem(int slot, int amount, boolean simulate) {
		if (slot != OUTPUT || amount <= 0 || !owner.itemsAvailable() || owner.releasing() || owner.ruptured())
			return ItemStack.EMPTY;
		if (!hasPackage()) {
			// Create filters the deferred preview before simulating an extraction. Only that
			// attempt signals demand. Never debit a box or return an item during this probe.
			if (!preview().isEmpty())
				requested = true;
			return ItemStack.EMPTY;
		}
		if (simulate)
			return output.copy();
		ItemStack result = output;
		output = ItemStack.EMPTY;
		owner.itemsChanged();
		return result;
	}

	boolean beginRequestedRelease() {
		if (!requested)
			return false;
		requested = false;
		ItemStack result = preview();
		if (result.isEmpty())
			return false;
		// Commit input and payload together. The package stays inaccessible until the hatch shuts.
		boxes.extractItem(INPUT, 1, false);
		output = result;
		preview = ItemStack.EMPTY;
		return true;
	}

	// The output belongs to the core even while the hatch is moving. A pending preview does not.
	ItemContainerContents coreContents() {
		return ItemContainerContents.fromItems(List.of(owner.greenprint(), boxes.getStackInSlot(INPUT), output));
	}

	static ItemContainerContents contents(BlockEntity core) {
		return core.components().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
	}

	static void store(BlockEntity core, ItemContainerContents contents) {
		DataComponentMap.Builder builder = DataComponentMap.builder().addAll(core.components());
		builder.set(DataComponents.CONTAINER, contents.equals(ItemContainerContents.EMPTY) ? null : contents);
		core.setComponents(builder.build());
		core.setChanged();
	}

	static NonNullList<ItemStack> unpack(ItemContainerContents contents) {
		NonNullList<ItemStack> slots = NonNullList.withSize(3, ItemStack.EMPTY);
		contents.copyInto(slots);
		return slots;
	}

	ItemStack restoreContents(ItemContainerContents contents) {
		NonNullList<ItemStack> slots = unpack(contents);
		resetPreview();
		boxes.setStackInSlot(INPUT, slots.get(1));
		output = slots.get(2);
		return slots.get(0);
	}
}
