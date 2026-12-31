package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.capturenet.CaptureNetItem;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxItem;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.nobodiiiii.createbiotech.registry.CBMenuTypes;
import com.simibubi.create.AllDataComponents;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

public class GreenprintTableMenu extends AbstractContainerMenu {

	final GreenprintTableBlockEntity table;
	private final Player viewer;
	private ItemStack lastSent = ItemStack.EMPTY;
	@Nullable private SlotPreview preview;

	public GreenprintTableMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
		this(id, inventory, inventory.player.level().getBlockEntity(buffer.readBlockPos())
			instanceof GreenprintTableBlockEntity table ? table : null);
	}

	GreenprintTableMenu(int id, Inventory inventory, GreenprintTableBlockEntity table) {
		super(CBMenuTypes.GREENPRINT_TABLE.get(), id);
		this.table = table;
		viewer = inventory.player;
		SimpleContainer workspace = table == null ? new SimpleContainer(2) : table.inventory;
		addSlot(new Slot(workspace, 0, 21, 59) {
			@Override public boolean mayPlace(ItemStack stack) { return !busy() && accepts(stack); }
			@Override public boolean mayPickup(Player player) { return !busy(); }
		});
		addSlot(new Slot(workspace, 1, 166, 59) {
			@Override public boolean mayPlace(ItemStack stack) { return false; }
		});
		for (int row = 0; row < 3; row++)
			for (int column = 0; column < 9; column++)
				addSlot(new Slot(inventory, 9 + row * 9 + column, 38 + column * 18, 107 + row * 18));
		for (int column = 0; column < 9; column++)
			addSlot(new Slot(inventory, column, 38 + column * 18, 165));
	}

	static boolean accepts(ItemStack stack) {
		return stack.is(CBItems.EMPTY_GREENPRINT.get()) || stack.is(CBItems.GREENPRINT_AND_QUILL.get())
			|| stack.is(CBItems.GREENPRINT.get());
	}

	boolean busy() {
		return table != null && table.busy();
	}

	boolean canWrite() {
		return allowsImport(viewer) && table != null && !busy() && accepts(getSlot(0).getItem()) && !getSlot(1).hasItem();
	}

	static boolean allowsImport(Player player) {
		return player.isCreative() || CBConfigs.SERVER.greenprint.allowSurvivalImport.get();
	}

	static boolean requiresDonors(Player player) {
		return !player.isCreative() && CBConfigs.SERVER.greenprint.requireDonors.get();
	}

	static boolean consumesDonors(Player player) {
		return requiresDonors(player) && CBConfigs.SERVER.greenprint.consumeDonors.get();
	}

	// If a net empties while the upload is in flight, don't silently charge a different creature.
	static Map<Integer, CustomData> donorSnapshot(Inventory inventory) {
		if (!consumesDonors(inventory.player))
			return Map.of();
		var result = new HashMap<Integer, CustomData>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if ((CapturedEntityBoxItem.isBox(stack) || stack.getItem() instanceof CaptureNetItem)
				&& CapturedEntityBoxHelper.hasCapturedEntity(stack))
				result.put(slot, CBItemData.getReadOnlyComponent(stack));
		}
		return result;
	}

	record Donors(Set<EntityType<?>> missing, List<Integer> slots) {
		void consume(Inventory inventory) {
			for (int slot : slots) {
				ItemStack source = inventory.getItem(slot);
				if (source.getItem() instanceof CaptureNetItem)
					CaptureNetItem.clearCapture(source);
				else
					inventory.setItem(slot, CapturedEntityBoxHelper.createEmptyBox(source));
			}
			if (!slots.isEmpty())
				inventory.setChanged();
		}
	}

	/** Shared selection for the table preview and the final server-side inventory check. */
	static Donors findDonors(Inventory inventory, List<EntityType<?>> required) {
		if (!requiresDonors(inventory.player))
			return new Donors(Set.of(), List.of());
		var missing = new HashSet<>(required);
		boolean consume = consumesDonors(inventory.player);
		record Candidate(int slot, Set<EntityType<?>> species) {}
		var candidates = new ArrayList<Candidate>();
		for (int slot = 0; slot < inventory.getContainerSize(); slot++) {
			ItemStack stack = inventory.getItem(slot);
			if (stack.getCount() != 1 || !(CapturedEntityBoxItem.isBox(stack) || stack.getItem() instanceof CaptureNetItem))
				continue;
			var carried = new HashSet<EntityType<?>>();
			CapturedEntityBoxHelper.collectCapturedDonors(stack, carried);
			if (carried.isEmpty())
				continue;
			if (consume)
				candidates.add(new Candidate(slot, carried));
			else {
				missing.removeAll(carried);
				if (missing.isEmpty())
					break;
			}
		}
		// A single bionic creature may supply several missing species. Break ties by inventory order.
		var slots = new ArrayList<Integer>();
		while (consume && !missing.isEmpty()) {
			Candidate best = null;
			int most = 0;
			for (Candidate candidate : candidates) {
				int matches = 0;
				for (var type : candidate.species())
					if (missing.contains(type))
						matches++;
				if (matches > most) {
					most = matches;
					best = candidate;
				}
			}
			if (best == null)
				break;
			slots.add(best.slot());
			missing.removeAll(best.species());
		}
		return new Donors(missing, slots);
	}

	private ItemStack previewStack() {
		ItemStack stack = getSlot(1).hasItem() ? getSlot(1).getItem() : getSlot(0).getItem();
		return GreenprintItem.isBound(stack) ? stack : ItemStack.EMPTY;
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (!(viewer instanceof ServerPlayer player) || player.containerMenu != this)
			return;
		ItemStack stack = previewStack();
		// Send once per inserted stack, only to this viewer.
		if (stack == lastSent)
			return;
		lastSent = stack;
		if (!stack.isEmpty())
			SlotPreview.send(player, containerId, stack);
	}

	@Nullable
	SlotPreview slotPreview() {
		ItemStack stack = previewStack();
		if (preview == null || !preview.owner.equals(stack.get(AllDataComponents.SCHEMATIC_OWNER))
			|| !preview.file.equals(stack.get(AllDataComponents.SCHEMATIC_FILE)))
			return null;
		return preview;
	}

	public record SlotPreview(int containerId, String owner, String file, byte[] data) {
		// Tooltip requests can also target the player's inventory. Never replace the table's preview with one.
		static final int TOOLTIP = -1;

		static void send(ServerPlayer player, int containerId, ItemStack stack) {
			String owner = stack.get(AllDataComponents.SCHEMATIC_OWNER);
			String file = stack.get(AllDataComponents.SCHEMATIC_FILE);
			if (owner.length() > GreenprintFiles.MAX_NAME || file.length() > GreenprintFiles.MAX_NAME)
				return;
			byte[] data;
			try {
				data = GreenprintFiles.readUploaded(stack);
			} catch (IOException | RuntimeException ignored) {
				data = new byte[0];
			}
			CBPackets.sendToPlayer(new SlotPreview(containerId, owner, file, data), player);
		}

		public SlotPreview(FriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readUtf(GreenprintFiles.MAX_NAME), buffer.readUtf(GreenprintFiles.MAX_NAME),
				buffer.readByteArray(GreenprintFiles.MAX_TRANSFER));
		}

		public void write(FriendlyByteBuf buffer) {
			buffer.writeVarInt(containerId);
			buffer.writeUtf(owner, GreenprintFiles.MAX_NAME);
			buffer.writeUtf(file, GreenprintFiles.MAX_NAME);
			buffer.writeByteArray(data);
		}

		public void handle(Player player) {
			if (player.containerMenu instanceof GreenprintTableMenu menu && menu.containerId == containerId)
				menu.preview = data.length == 0 ? null : this;
		}
	}

	@Override
	public boolean stillValid(Player player) {
		return table != null && !table.isRemoved() && table.getLevel() == player.level()
			&& player.level().getBlockEntity(table.getBlockPos()) == table
			&& player.distanceToSqr(table.getBlockPos().getCenter()) <= 64;
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) {
		if (index < 0 || index >= slots.size())
			return ItemStack.EMPTY;
		Slot slot = getSlot(index);
		ItemStack stack = slot.getItem();
		if (stack.isEmpty() || !slot.mayPickup(player))
			return ItemStack.EMPTY;
		ItemStack original = stack.copy();
		boolean moved = index < 2 ? moveItemStackTo(stack, 2, slots.size(), true)
			: moveItemStackTo(stack, 0, 1, false);
		if (!moved)
			return ItemStack.EMPTY;
		if (stack.isEmpty())
			slot.setByPlayer(ItemStack.EMPTY);
		else
			slot.setChanged();
		slot.onTake(player, stack);
		return original;
	}
}
