package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.foundation.item.DeferredExtractionPreviewProvider;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.neoforged.neoforge.items.IItemHandler;

/** One stack of empty boxes in, one requested package out. All ports share this handler. */
final class ChamberInventory implements IItemHandler, DeferredExtractionPreviewProvider {
	static final int INPUT = 0;
	private static final int OUTPUT = 1;

	private final CultureChamberCoreBlockEntity owner;
	private ItemStack preview = ItemStack.EMPTY;
	private boolean requested;

	ChamberInventory(CultureChamberCoreBlockEntity owner) {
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
			return stored(1);
		return slot == OUTPUT && !owner.releasing() && !owner.ruptured() ? stored(2) : ItemStack.EMPTY;
	}

	@Override
	public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
		if (!owner.itemsAvailable() || !isItemValid(slot, stack))
			return stack;
		ItemStack boxes = stored(1);
		if (!boxes.isEmpty() && !ItemStack.isSameItemSameComponents(boxes, stack))
			return stack;
		int inserted = Math.min(stack.getCount(), Math.min(stack.getMaxStackSize(), getSlotLimit(slot)) - boxes.getCount());
		if (inserted <= 0)
			return stack;
		if (!simulate) {
			store(greenprint(), stack.copyWithCount(boxes.getCount() + inserted), stored(2));
			owner.notifyUpdate();
		}
		return inserted == stack.getCount() ? ItemStack.EMPTY : stack.copyWithCount(stack.getCount() - inserted);
	}

	ItemStack takeBoxes() {
		ItemStack boxes = stored(1);
		if (!boxes.isEmpty()) {
			resetPreview();
			store(greenprint(), ItemStack.EMPTY, stored(2));
			owner.notifyUpdate();
		}
		return boxes;
	}

	boolean hasPackage() {
		// ItemContainerContents.fromItems trims trailing empty slots.
		return contents().getSlots() > 2;
	}

	void resetPreview() {
		preview = ItemStack.EMPTY;
		requested = false;
	}

	private ItemStack preview() {
		ItemStack input = stored(1);
		if (input.isEmpty() || hasPackage() || !owner.readyToRelease())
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
		ItemStack result = stored(2);
		if (!simulate) {
			store(greenprint(), stored(1), ItemStack.EMPTY);
			owner.notifyUpdate();
		}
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
		ItemStack boxes = stored(1);
		boxes.shrink(1);
		store(greenprint(), boxes, result);
		preview = ItemStack.EMPTY;
		return true;
	}

	// Both capabilities and vanilla loot read the same three slots on the stand.
	private ItemContainerContents contents() {
		return owner.components().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
	}

	private ItemStack stored(int slot) {
		ItemContainerContents contents = contents();
		return slot < contents.getSlots() ? contents.getStackInSlot(slot) : ItemStack.EMPTY;
	}

	ItemStack greenprint() {
		return contents().copyOne();
	}

	void setGreenprint(ItemStack stack) {
		resetPreview();
		store(stack.copyWithCount(1), stored(1), stored(2));
	}

	private void store(ItemStack greenprint, ItemStack boxes, ItemStack output) {
		ItemContainerContents contents = ItemContainerContents.fromItems(List.of(greenprint, boxes, output));
		DataComponentMap.Builder builder = DataComponentMap.builder().addAll(owner.components());
		builder.set(DataComponents.CONTAINER, contents == ItemContainerContents.EMPTY ? null : contents);
		owner.setComponents(builder.build());
	}
}
