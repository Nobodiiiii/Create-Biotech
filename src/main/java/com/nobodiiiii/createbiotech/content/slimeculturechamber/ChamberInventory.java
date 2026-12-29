package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.foundation.item.DeferredExtractionPreviewProvider;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemStackHandler;

/** One stack of empty boxes in, one requested package out. All ports share this handler. */
final class ChamberInventory implements IItemHandler, DeferredExtractionPreviewProvider {
	static final int INPUT = 0;
	private static final int OUTPUT = 1;

	private final SlimeCultureChamberBlockEntity owner;
	private final ItemStackHandler boxes = new ItemStackHandler(1);
	private ItemStack output = ItemStack.EMPTY;
	private ItemStack preview = ItemStack.EMPTY;
	private boolean requested;

	ChamberInventory(SlimeCultureChamberBlockEntity owner) {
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
		if (owner.isRemoved() || !isItemValid(slot, stack))
			return stack;
		// The handler may retain its argument. Never let a player's held stack alias our inventory.
		ItemStack remainder = boxes.insertItem(INPUT, simulate ? stack : stack.copy(), simulate);
		if (!simulate && remainder.getCount() != stack.getCount())
			owner.notifyUpdate();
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
		if (!owner.readyToRelease() || input.isEmpty() || hasPackage() || owner.isRemoved())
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
		if (slot != OUTPUT || amount <= 0 || owner.isRemoved() || owner.releasing() || owner.ruptured())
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
		owner.notifyUpdate();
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

	void save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.put("Boxes", boxes.getStackInSlot(INPUT).saveOptional(registries));
		tag.put("Output", output.saveOptional(registries));
	}

	void load(CompoundTag tag, HolderLookup.Provider registries) {
		resetPreview();
		boxes.setStackInSlot(INPUT, ItemStack.parseOptional(registries, tag.getCompound("Boxes")));
		output = ItemStack.parseOptional(registries, tag.getCompound("Output"));
	}

	void dropContents() {
		owner.drop(takeBoxes());
		owner.drop(output);
		output = ItemStack.EMPTY;
	}
}
