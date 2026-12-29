package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.EditResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramUpdate;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBMenuTypes;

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
	private static final int INVENTORY_COLUMNS = 9;
	private static final int HOTBAR_GAP = 4;
	public static final int SLOT_SIZE = 18;
	public static final int GRID_LEFT = 7;
	public static final int GRID_TOP = 17;

	private final ComputerBlockEntity computer;
	private final ServerPlayer viewer;
	private ProgramState programState;
	// Local to the open menu. Keep all slots registered for inventory sync while collapsed.
	private boolean inventoryVisible = true;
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

	private ComputerProgramMenu(int id, Inventory inventory, @Nullable ServerPlayer viewer, @Nullable ComputerBlockEntity computer, ProgramState programState) {
		super(CBMenuTypes.COMPUTER_PROGRAM.get(), id);
		this.viewer = viewer;
		this.computer = computer;
		this.programState = programState;
		if (computer != null) addInventorySamples(inventory);
	}

	/** A local editor model. It is never registered as a server container or given inventory access. */
	public static ComputerProgramMenu preview(Inventory inventory, ProgramState state) {
		var menu = new ComputerProgramMenu(-1, inventory, null, null, state);
		menu.inventoryVisible = false;
		return menu;
	}

	public void receivePreview(ProgramUpdate update) {
		if (containerId == -1 && computer == null)
			receive(update);
	}

	static void open(ServerPlayer player, ComputerBlockEntity computer) {
		ProgramState state = programsOf(computer);
		var menu = new SimpleMenuProvider((id, inventory, owner) -> new ComputerProgramMenu(id, inventory, player, computer, state),
			computer.getBlockState().getBlock().getName());
		if (player.openMenu(menu, state::write).isPresent())
			computer.network().acknowledgeLeverResult();
	}

	private void addInventorySamples(Inventory inventory) {
		// Standard container order: three inventory rows, then the hotbar.
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			int playerSlot = (i + INVENTORY_COLUMNS) % Inventory.INVENTORY_SIZE;
			addSlot(new Slot(inventory, playerSlot, slotX(i), slotY(i)) {
				@Override
				public boolean isActive() {
					return inventoryVisible;
				}
			});
		}
	}

	public boolean inventoryVisible() { return inventoryVisible; }

	public void toggleInventory() { inventoryVisible = !inventoryVisible; }

	public static int slotX(int index) {
		return GRID_LEFT + 1 + index % INVENTORY_COLUMNS * SLOT_SIZE;
	}

	public static int slotY(int index) {
		int row = index / INVENTORY_COLUMNS;
		return GRID_TOP + 1 + row * SLOT_SIZE + (row == 3 ? HOTBAR_GAP : 0);
	}

	/** Menu slot under a point relative to the unscaled inventory texture. */
	public static int inventoryIndexAt(double x, double y) {
		x -= GRID_LEFT;
		y -= GRID_TOP;
		if (x < 0 || x >= INVENTORY_COLUMNS * SLOT_SIZE || y < 0)
			return -1;
		if (y >= 3 * SLOT_SIZE) {
			y -= HOTBAR_GAP;
			if (y < 3 * SLOT_SIZE || y >= 4 * SLOT_SIZE)
				return -1;
		}
		return (int) y / SLOT_SIZE * INVENTORY_COLUMNS + (int) x / SLOT_SIZE;
	}

	private static ProgramState programsOf(ComputerBlockEntity computer) {
		ComputerNetwork network = computer.network();
		return new ProgramState(computer.programRevision(), ComputerCatalog.server().revision(), computer.program(),
			network.executionProgram(), network.libraries(), network.computerCount(), computer.networkIndex(), network.differentPrograms(),
			computer.mergeEnabled(), network.units(), network.capacity());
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
		if (computer == null || player != viewer || !stillValid(player))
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
		EditResult result = network.submit(computer, player, submitted, action);
		sendPrograms(programsOf(computer), result);
		if (result == EditResult.ACCEPTED)
			updateCooldown = 0;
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
