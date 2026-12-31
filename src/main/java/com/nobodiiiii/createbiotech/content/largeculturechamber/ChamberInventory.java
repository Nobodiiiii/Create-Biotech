package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxItem;
import com.nobodiiiii.createbiotech.foundation.item.DeferredExtractionPreviewProvider;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.items.IItemHandler;

/** One stack of empty boxes in, one requested package out. All ports share this handler. */
final class ChamberInventory implements IItemHandler, DeferredExtractionPreviewProvider {
	static final int INPUT = 0;
	static final int OUTPUT = 1;

	private final CultureChamberCoreBlockEntity owner;
	private ItemStack preview = ItemStack.EMPTY;
	@Nullable
	private UUID previewMimic;
	private long previewTick;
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
		return slot == OUTPUT && !owner.releasing() && !owner.ruptured() ? packedBox() : ItemStack.EMPTY;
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
		if (!CapturedEntityBoxHelper.isEmptyBox(boxes))
			return ItemStack.EMPTY;
		resetPreview();
		store(greenprint(), ItemStack.EMPTY, stored(2));
		owner.notifyUpdate();
		return boxes;
	}

	boolean hasPackage() {
		// ItemContainerContents.fromItems trims trailing empty slots.
		return contents().getSlots() > 2;
	}

	ItemStack packedBox() {
		ItemStack output = stored(2);
		return output.getItem() instanceof CapturedEntityBoxItem && CapturedEntityBoxHelper.hasCapturedEntity(output)
			? output : ItemStack.EMPTY;
	}

	void resetPreview() {
		preview = ItemStack.EMPTY;
		previewMimic = null;
		requested = false;
	}

	private ItemStack preview() {
		ItemStack input = stored(1);
		if (input.isEmpty() || hasPackage())
			return ItemStack.EMPTY;
		if (owner.occupants.mimic != null) {
			LivingEntity target = owner.occupyingMimic();
			if (target == null)
				return ItemStack.EMPTY;
			// All filters probing this tick share a snapshot. Only an actual capture fires pack hooks.
			long now = target.level().getGameTime();
			if (!target.getUUID().equals(previewMimic) || previewTick != now) {
				previewMimic = target.getUUID();
				previewTick = now;
				preview = CapturedEntityBoxHelper.previewCapture(input, target);
			}
			return preview;
		}
		if (!owner.readyToRelease())
			return ItemStack.EMPTY;
		if (previewMimic != null)
			resetPreview();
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
		ItemStack result = packedBox();
		if (!simulate && !result.isEmpty()) {
			store(greenprint(), stored(1), ItemStack.EMPTY);
			owner.notifyUpdate();
		}
		return result;
	}

	boolean takeRequest() {
		boolean pending = requested;
		requested = false;
		return pending;
	}

	boolean pack(@Nullable LivingEntity target) {
		ItemStack boxes = stored(1);
		if (boxes.isEmpty() || hasPackage() || preview.isEmpty())
			return false;
		ItemStack result = preview;
		if (target == null) {
			if (previewMimic != null || !owner.readyToRelease())
				return false;
		} else {
			if (!target.getUUID().equals(previewMimic))
				return false;
			result = CapturedEntityBoxHelper.createCaptureBox(boxes);
			if (result.isEmpty() || !CapturedEntityBoxHelper.captureEntity(result, target))
				return false;
			// A capture event can move the target, dismantle the chamber or change its inventory.
			ItemStack current = stored(1);
			if (owner.occupyingMimic() != target || hasPackage() || current.isEmpty()
				|| !ItemStack.isSameItemSameComponents(current, boxes))
				return false;
			boxes = current;
		}
		// Commit input and payload together. The package stays inaccessible until the hatch shuts.
		boxes.shrink(1);
		store(greenprint(), boxes, result);
		resetPreview();
		return true;
	}

	void dropContents(ServerLevel level) {
		resetPreview();
		// Include the Greenprint and any committed box still hidden behind the moving hatch.
		ItemContainerContents stored = contents();
		if (stored.getSlots() == 0)
			return;
		store(ItemStack.EMPTY, ItemStack.EMPTY, ItemStack.EMPTY);
		for (ItemStack stack : stored.nonEmptyItemsCopy())
			Block.popResource(level, owner.getBlockPos(), stack);
	}

	// Keep the existing block entity storage so placed cores and old filled items retain their slots.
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
