package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Optional;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.EditResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramUpdate;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBMenuTypes;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class ComputerProgramMenu extends AbstractContainerMenu {
	private final ComputerBlockEntity computer;
	private final ServerPlayer viewer;
	private ProgramState programState;
	@Nullable
	private ProgramUpdate editResponse;
	private Snapshot snapshot = Snapshot.EMPTY;
	private long sentVersion = -1;
	@Nullable private ComputerNetwork sentNetwork;
	private int updateCooldown;

	public ComputerProgramMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
		super(CBMenuTypes.COMPUTER_PROGRAM.get(), id);
		computer = null;
		viewer = null;
		programState = new ProgramState(buffer);
		addInventorySamples(inventory);
	}

	private ComputerProgramMenu(int id, Inventory inventory, ServerPlayer viewer, ComputerBlockEntity computer, ProgramState programState) {
		super(CBMenuTypes.COMPUTER_PROGRAM.get(), id);
		this.viewer = viewer;
		this.computer = computer;
		this.programState = programState;
		addInventorySamples(inventory);
	}

	static void open(ServerPlayer player, ComputerBlockEntity computer) {
		ProgramState state = programsOf(computer);
		var menu = new SimpleMenuProvider((id, inventory, owner) -> new ComputerProgramMenu(id, inventory, player, computer, state),
			computer.getBlockState().getBlock().getName());
		if (player.openMenu(menu, state::write).isPresent())
			computer.network().acknowledgeLeverResult();
	}

	private void addInventorySamples(Inventory inventory) {
		// Sync the player's inventory while this menu is open. The screen renders the slots in its inventory tab.
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			addSlot(new Slot(inventory, i, 0, 0) {
				@Override public boolean isActive() { return false; }
			});
		}
	}

	private static ProgramState programsOf(ComputerBlockEntity computer) {
		ComputerNetwork network = computer.network();
		return new ProgramState(computer.programRevision(), ComputerCatalog.server().revision(), computer.program(),
			network.executionProgram(), network.libraries(), network.computerCount(), computer.networkIndex(), network.differentPrograms(),
			computer.mergeEnabled());
	}

	public ProgramState programState() { return programState; }
	public Snapshot snapshot() { return snapshot; }

	void receive(Snapshot snapshot) { this.snapshot = snapshot; }

	void receive(ProgramUpdate update) {
		programState = update.state();
		if (update.result() != EditResult.SYNC)
			editResponse = update;
	}

	@Nullable
	public ProgramUpdate takeEditResponse() {
		ProgramUpdate response = editResponse;
		editResponse = null;
		return response;
	}

	void apply(ServerPlayer player, Action action, long expectedRevision, long catalogRevision, Optional<ComputerProgram> program) {
		if (player != viewer || !stillValid(player))
			return;
		if (action.changesMerge()) {
			boolean accepted = computer.setMergeEnabled(player, action == Action.ENABLE_MERGE);
			sendPrograms(programsOf(computer), accepted ? EditResult.ACCEPTED : EditResult.REJECTED);
			updateCooldown = 0;
			return;
		}
		ComputerNetwork network = computer.network();
		if (action == Action.STOP) {
			network.stop();
			updateCooldown = 0;
			return;
		}
		if (program.isEmpty()) {
			sendPrograms(programsOf(computer), EditResult.REJECTED);
			return;
		}
		var catalog = ComputerCatalog.server();
		if (expectedRevision != computer.programRevision() || catalogRevision != catalog.revision()) {
			sendPrograms(programsOf(computer), EditResult.CONFLICT);
			return;
		}
		ComputerProgram submitted = program.orElseThrow().rebind(catalog);
		if (!submitted.fits(network.blockLimit())) {
			sendPrograms(programsOf(computer), EditResult.BLOCK_LIMIT);
			return;
		}
		if (submitted.firstUnavailableBlock(network.libraries(), action == Action.SAVE) != null) {
			sendPrograms(programsOf(computer), EditResult.LIBRARY_LOCKED);
			return;
		}
		if (action == Action.RUN && submitted.hasEmptyInputs()) {
			sendPrograms(programsOf(computer), EditResult.INCOMPLETE);
			return;
		}
		if (!hasStockLinks(submitted)) {
			sendPrograms(programsOf(computer), EditResult.STOCK_LINK_REQUIRED);
			return;
		}
		if (action == Action.SAVE)
			network.save(submitted);
		else
			network.run(computer, submitted, player.getUUID());
		sendPrograms(programsOf(computer), EditResult.ACCEPTED);
		updateCooldown = 0;
	}

	private boolean hasStockLinks(ComputerProgram submitted) {
		Set<UUID> needed = submitted.stockFrequencies();
		if (needed.isEmpty())
			return true;
		// Samples already saved on this computer remain usable after the player puts the links away.
		needed.removeAll(computer.program().stockFrequencies());
		for (int i = 0; !needed.isEmpty() && i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = getSlot(i).getItem();
			if (AllBlocks.STOCK_LINK.isIn(stack))
				needed.remove(LogisticallyLinkedBlockItem.networkFromStack(stack));
		}
		return needed.isEmpty();
	}

	private void sendPrograms(ProgramState state, EditResult result) {
		programState = state;
		CBPackets.sendToPlayer(new ProgramUpdate(containerId, result, state), viewer);
	}

	@Override
	public void broadcastChanges() {
		super.broadcastChanges();
		if (computer == null || !stillValid(viewer))
			return;
		if (updateCooldown > 0) {
			updateCooldown--;
			return;
		}
		ProgramState programs = programsOf(computer);
		if (!programs.equals(programState))
			sendPrograms(programs, EditResult.SYNC);
		ComputerNetwork network = computer.network();
		long version = network.syncVersion();
		if (sentNetwork != network || sentVersion != version) {
			sentNetwork = network;
			sentVersion = version;
			updateCooldown = 3;
			CBPackets.sendToPlayer(new ComputerProgramPacket.StatusUpdate(containerId, network.snapshot()), viewer);
		}
	}

	@Override
	public boolean stillValid(Player player) {
		if (computer == null)
			return true;
		Level level = player.level();
		BlockPos pos = computer.getBlockPos();
		return !player.isSpectator() && player == viewer && !computer.isRemoved() && computer.getLevel() == level
			&& level.isLoaded(pos) && player.canInteractWithBlock(pos, 1)
			&& level.getBlockEntity(pos) == computer && ComputerBlock.hasPair(level, pos, computer.getBlockState())
			&& computer.mayEdit(player);
	}

	@Override
	public ItemStack quickMoveStack(Player player, int index) { return ItemStack.EMPTY; }

	@Override
	public void clicked(int slotId, int button, ClickType clickType, Player player) {
		// The inventory slots only provide samples for the editor.
	}
}
