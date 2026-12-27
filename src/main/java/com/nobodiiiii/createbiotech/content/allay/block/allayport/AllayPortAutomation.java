package com.nobodiiiii.createbiotech.content.allay.block.allayport;

import com.simibubi.create.content.logistics.box.PackageItem;
import com.nobodiiiii.createbiotech.content.allay.logistics.address.AllayAddressRules;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import org.jetbrains.annotations.Nullable;

final class AllayPortAutomation {

	private final AllayPortBlockEntity port;
	private final AllayPortInventory inventory;

	AllayPortAutomation(AllayPortBlockEntity port, AllayPortInventory inventory) {
		this.port = port;
		this.inventory = inventory;
	}

	void tick() {
		tryPushingToBelow();
		tryPullingFromBelow();
	}

	private void tryPushingToBelow() {
		IItemHandler source = port.getAutomationItemHandler();
		if (source == null) {
			return;
		}

		IItemHandler destination = getAdjacentInventory(Direction.DOWN);
		if (destination == null) {
			return;
		}

		for (int slot = 0; slot < source.getSlots(); slot++) {
			ItemStack packageInSlot = source.extractItem(slot, 1, true);
			if (packageInSlot.isEmpty()) {
				continue;
			}

			ItemStack simulatedRemainder = ItemHandlerHelper.insertItemStacked(destination, packageInSlot, true);
			if (!simulatedRemainder.isEmpty()) {
				continue;
			}

			ItemStack extracted = source.extractItem(slot, 1, false);
			if (extracted.isEmpty()) {
				continue;
			}

			ItemStack remainder = ItemHandlerHelper.insertItemStacked(destination, extracted, false);
			if (!remainder.isEmpty()) {
				ItemStack rollbackRemainder = port.inventory.insertItem(slot, remainder, false);
				if (!rollbackRemainder.isEmpty()) {
					port.drop(rollbackRemainder);
				}
			}
			port.markPortContentsChanged();
		}
	}

	boolean tryPullingFromBelow() {
		IItemHandler handler = getAdjacentInventory(Direction.DOWN);
		return handler != null && tryPullingFrom(handler);
	}

	private boolean tryPullingFrom(IItemHandler handler) {
		if (port.isBackedUp()) {
			return false;
		}
		String filter = port.getFilterString();
		for (int slot = 0; slot < handler.getSlots(); slot++) {
			ItemStack preview = handler.extractItem(slot, 1, true);
			if (!PackageItem.isPackage(preview) || filter != null && AllayAddressRules.matchesPackage(preview, filter)) {
				continue;
			}
			if (!inventory.canReceivePackage(preview)) {
				continue;
			}

			ItemStack extracted = handler.extractItem(slot, 1, false);
			if (extracted.isEmpty()) {
				continue;
			}
			if (ItemStack.matches(preview, extracted) && inventory.addPackage(extracted, false)) {
				return true;
			}

			// Extraction may have changed either inventory since the simulation.
			ItemStack remainder = handler.insertItem(slot, extracted, false);
			if (!remainder.isEmpty()) {
				port.drop(remainder);
			}
			return false;
		}
		return false;
	}

	private @Nullable IItemHandler getAdjacentInventory(Direction side) {
		if (port.getLevel() == null) {
			return null;
		}
		BlockEntity blockEntity = port.getLevel().getBlockEntity(port.getBlockPos().relative(side));
		if (blockEntity == null || blockEntity instanceof AllayPortBlockEntity) {
			return null;
		}
		return blockEntity.getLevel().getCapability(Capabilities.ItemHandler.BLOCK,
			blockEntity.getBlockPos(), side.getOpposite());
	}
}
