package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.OutputLine;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.EditResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.UnitInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.ChannelState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.StockStatus;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.ListValue;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** One interpreter over the hardware of a loaded horizontal component. Only the machines persist data. */
final class ComputerNetwork implements ComputerIO {
	private final List<ComputerBlockEntity> members;
	private final ComputerCapacity capacity;
	private final ComputerSlotLayout inputs;
	private final ComputerSlotLayout outputs;
	private final ComputerSlotLayout radios;
	private final ComputerSlotLayout stocks;
	private final ComputerExecutionBudget executionBudget = new ComputerExecutionBudget();
	private final ComputerChannelNames wirelessNames;
	private final ComputerChannelNames stockNames;
	private ComputerBlockEntity host;
	private ComputerCatalog catalog;
	private LibrarySet libraries;
	private long lastTick = Long.MIN_VALUE;
	private long ioVersion;
	private boolean differentPrograms;
	private int outputSize;

	private ComputerNetwork(List<ComputerBlockEntity> members) {
		this.members = members;
		List<ComputerCapacity> capacities = members.stream().map(member -> member.capacity).toList();
		inputs = new ComputerSlotLayout(capacities, ComputerCapacity::inputPorts);
		outputs = new ComputerSlotLayout(capacities, ComputerCapacity::outputLines);
		radios = new ComputerSlotLayout(capacities, ComputerCapacity::wirelessChannels);
		stocks = new ComputerSlotLayout(capacities, ComputerCapacity::stockNetworkSlots);
		int steps = (int) Math.min(ComputerProgram.MAX_BLOCKS, capacities.stream().mapToLong(ComputerCapacity::stepBlocks).sum());
		capacity = new ComputerCapacity(steps, inputs.size(), outputs.size(), radios.size(), stocks.size());
		wirelessNames = new ComputerChannelNames(radios, members.stream().map(member -> member.wirelessNames).toList());
		stockNames = new ComputerChannelNames(stocks, members.stream().map(member -> member.stockNames).toList());
		host = members.getFirst();
	}

	@Nullable
	static ComputerBlockEntity at(Level level, BlockPos pos) {
		if (!level.isLoaded(pos) || !(level.getBlockState(pos).getBlock() instanceof ComputerBlock))
			return null;
		return level.getBlockEntity(pos) instanceof ComputerBlockEntity computer && !computer.isRemoved()
			&& ComputerBlock.hasPair(level, pos, computer.getBlockState()) ? computer : null;
	}

	static void invalidateAround(Level level, BlockPos pos) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			ComputerBlockEntity neighbour = at(level, pos.relative(direction));
			if (neighbour != null && neighbour.mergeEnabled())
				neighbour.invalidateNetwork();
		}
	}

	// Check every component we would join before attaching or touching an existing interpreter.
	static boolean mayJoin(ComputerBlockEntity origin, Player player) {
		for (Direction direction : Direction.Plane.HORIZONTAL) {
			ComputerBlockEntity neighbour = at(origin.getLevel(), origin.getBlockPos().relative(direction));
			if (neighbour != null && neighbour.mergeEnabled() && !neighbour.mayEdit(player))
				return false;
		}
		return true;
	}

	static ComputerNetwork connect(ComputerBlockEntity origin) {
		Level level = origin.getLevel();
		ComputerNetwork network = new ComputerNetwork(discover(origin, pos -> at(level, pos)));
		network.attach();
		return network;
	}

	private static List<ComputerBlockEntity> discover(ComputerBlockEntity origin, Function<BlockPos, ComputerBlockEntity> lookup) {
		if (!origin.mergeEnabled())
			return List.of(origin);
		List<ComputerBlockEntity> members = new ArrayList<>();
		Set<BlockPos> visited = new HashSet<>();
		visited.add(origin.getBlockPos());
		members.add(origin);
		for (int i = 0; i < members.size(); i++) {
			BlockPos pos = members.get(i).getBlockPos();
			for (Direction direction : Direction.Plane.HORIZONTAL) {
				BlockPos next = pos.relative(direction);
				if (!visited.add(next))
					continue;
				ComputerBlockEntity neighbour = lookup.apply(next);
				if (neighbour != null && neighbour.mergeEnabled())
					members.add(neighbour);
			}
		}
		// BlockPos order is Z then X on one level. Port numbers never depend on which editor was opened.
		members.sort(Comparator.comparing(ComputerBlockEntity::getBlockPos));
		return members;
	}

	private void attach() {
		int runningCount = 0;
		for (ComputerBlockEntity member : members) {
			member.invalidateNetwork();
			if (member.hasExecution()) {
				host = member;
				runningCount++;
			}
		}
		boolean countChanged = false;
		for (int i = 0; i < members.size(); i++)
			countChanged |= members.get(i).attachNetwork(this, i);
		// Never replay one machine's startup commands to resolve two independently running programs.
		if (runningCount > 1)
			abort();
		refreshCatalog();
		if (running()) {
			for (ComputerBlockEntity member : members)
				if (member.showingOutputError() && !host.showingOutputError())
					member.clearOutputInternal();
			host.runtime.connect(this);
			setOperator(host.logistics.operator());
		} else {
			// A detached member has no interpreter left to clear its display or transmitter.
			rememberOutput();
			for (ComputerBlockEntity member : members)
				member.releaseOutputs();
		}
		for (int i = 0; i < members.size(); i++) {
			int rows = members.get(i).outputLines.size();
			if (rows > 0)
				outputSize = outputs.start(i) + rows;
		}
		if (countChanged)
			updateDisplay();
		syncRunning();
	}

	void invalidate() {
		for (ComputerBlockEntity member : members)
			member.detachNetwork();
	}

	void refreshCatalog() {
		ComputerCatalog next = ComputerCatalog.server();
		if (catalog == next)
			return;
		catalog = next;
		libraries = LibrarySet.union(members.stream().map(member -> member.localLibraries(next)).toList());
		for (ComputerBlockEntity member : members)
			member.refreshProgram(next, this);
		updateProgramAgreement();
	}

	LibrarySet libraries() { return libraries; }
	int blockLimit() { return capacity.stepBlocks(); }
	boolean running() { return host.hasExecution(); }
	@Nullable ComputerProgram executionProgram() { return host.executionProgram(); }

	boolean poweredByOther(ComputerBlockEntity source) {
		for (ComputerBlockEntity member : members)
			if (member != source && member.redstonePowered())
				return true;
		return false;
	}

	boolean mayEdit(Player player) {
		for (ComputerBlockEntity member : members)
			if (!member.logistics.mayEdit(player) || !player.level().mayInteract(player, member.getBlockPos()))
				return false;
		return true;
	}

	boolean differentPrograms() { return differentPrograms; }

	private void updateProgramAgreement() {
		ComputerProgram first = members.getFirst().program();
		differentPrograms = members.stream().anyMatch(member -> !first.equals(member.program()));
	}

	EditResult submit(ComputerBlockEntity source, Player player, ComputerProgram submitted, Action action) {
		if (action != Action.SAVE && action != Action.RUN)
			return EditResult.REJECTED;
		if (!submitted.fits(blockLimit()))
			return EditResult.BLOCK_LIMIT;
		if (submitted.firstUnavailableBlock(libraries, action == Action.SAVE) != null)
			return EditResult.LIBRARY_LOCKED;
		if (action == Action.RUN && !submitted.placementIssues().isEmpty())
			return EditResult.INVALID_PLACEMENT;
		if (action == Action.RUN && submitted.hasEmptyInputs())
			return EditResult.INCOMPLETE;
		if (!hasStockLinks(player.getInventory(), source.program(), submitted))
			return EditResult.STOCK_LINK_REQUIRED;
		if (action == Action.RUN)
			run(source, submitted, player.getUUID());
		else
			save(submitted);
		return EditResult.ACCEPTED;
	}

	private static boolean hasStockLinks(Inventory inventory, ComputerProgram saved, ComputerProgram submitted) {
		Set<UUID> needed = submitted.stockFrequencies();
		if (needed.isEmpty())
			return true;
		// Samples already saved on this computer remain usable after the player puts the links away.
		needed.removeAll(saved.stockFrequencies());
		for (int i = 0; !needed.isEmpty() && i < Inventory.INVENTORY_SIZE; i++) {
			ItemStack stack = inventory.getItem(i);
			if (AllBlocks.STOCK_LINK.isIn(stack))
				needed.remove(LogisticallyLinkedBlockItem.networkFromStack(stack));
		}
		return needed.isEmpty();
	}

	private void save(ComputerProgram program) {
		// Always visit the peers, even if the editor resubmitted its own unchanged copy.
		for (ComputerBlockEntity member : members)
			member.saveProgram(program);
		differentPrograms = false;
	}

	void run(ComputerBlockEntity source, ComputerProgram program, @Nullable UUID operator) {
		// Only a player can authorize replacing other members' saved programs.
		if (operator != null)
			save(program);
		abort();
		// Preserve a monotonically increasing status version when moving execution to another member.
		ioVersion += host.runtime.version() - source.runtime.version();
		host = source;
		setOperator(operator);
		resetDisplay();
		clearLastOutput();
		host.startExecution(program, this);
		if (host.runtime.hasError())
			finish();
		else
			syncRunning();
	}

	private void setOperator(@Nullable UUID operator) {
		for (ComputerBlockEntity member : members)
			member.logistics.setOperator(operator);
	}

	void stop() {
		if (!running())
			return;
		host.runtime.stop();
		finish();
		// The editor can stop the group outside the block entity tick.
		for (ComputerBlockEntity member : members)
			member.flushDisplayOutput();
	}

	// Replacing a program or invalidating its hardware must immediately release the old outputs.
	void abort() {
		for (ComputerBlockEntity member : members)
			member.runtime.stop();
		finish();
	}

	private void finish() {
		boolean hadOutput = outputSize > 0;
		rememberOutput();
		for (ComputerBlockEntity member : members)
			member.finishExecution();
		outputSize = 0;
		if (hadOutput)
			updateDisplay();
		syncRunning();
	}

	void acknowledgeLeverResult() {
		for (ComputerBlockEntity member : members)
			member.acknowledgeLeverResult();
	}

	private void syncRunning() {
		for (ComputerBlockEntity member : members)
			member.syncRunning(running());
		ioVersion++;
	}

	void tick(ServerLevel level) {
		long now = level.getGameTime();
		if (lastTick == now)
			return;
		lastTick = now;
		for (ComputerBlockEntity member : members)
			if (member.wireless.tickInputs(level, now))
				ioVersion++;
		if (running()) {
			host.tickProgram(this, now);
			if (!host.runtime.isRunning())
				finish();
		}
		for (ComputerBlockEntity member : members) {
			member.wireless.flushOutputs();
			member.flushDisplayOutput();
		}
	}

	void ioChanged() { ioVersion++; }
	long syncVersion() { return host.runtime.version() + ioVersion; }

	List<UnitInfo> units() {
		BlockPos origin = members.getFirst().getBlockPos();
		List<UnitInfo> units = new ArrayList<>(members.size());
		for (ComputerBlockEntity member : members) {
			BlockPos pos = member.getBlockPos();
			units.add(new UnitInfo(pos.getX() - origin.getX(), pos.getZ() - origin.getZ(),
				member.isCreative(), member.profession()));
		}
		return units;
	}

	private boolean hasOutputText() {
		return hasOutputTextExcept(-1);
	}

	private boolean hasOutputTextExcept(int excludedLine) {
		for (int i = 0; i < members.size(); i++) {
			List<OutputLine> lines = members.get(i).outputLines;
			for (int row = 0; row < lines.size(); row++)
				if (outputs.start(i) + row != excludedLine && !CommonComponents.EMPTY.equals(lines.get(row).text()))
					return true;
		}
		return false;
	}

	private void clearLastOutput() {
		for (ComputerBlockEntity member : members)
			member.clearLastOutput();
	}

	// Capture the entire group together, including pages emptied by a shorter run.
	private void rememberOutput() {
		if (!hasOutputText())
			return;
		for (ComputerBlockEntity member : members)
			member.rememberOutput();
	}

	private void rememberBeforeBlanking(int index) {
		List<OutputLine> lines = owner(outputs, index).outputLines;
		int row = outputs.local(index);
		if (row < lines.size() && !CommonComponents.EMPTY.equals(lines.get(row).text()) && !hasOutputTextExcept(index))
			rememberOutput();
	}

	List<Component> outputLinesSnapshot() {
		return outputLinesSnapshot(false);
	}

	private List<Component> outputLinesSnapshot(boolean previous) {
		List<Component> output = new ArrayList<>(outputSize);
		for (int i = 0; i < members.size(); i++) {
			ComputerBlockEntity member = members.get(i);
			List<OutputLine> lines = previous ? member.lastOutputLines() : member.outputLines;
			if (!lines.isEmpty()) {
				while (output.size() < outputs.start(i))
					output.add(CommonComponents.EMPTY);
				for (OutputLine line : lines)
					output.add(line.text());
			}
		}
		return output;
	}

	ComputerRuntime.Snapshot snapshot() {
		List<InputPortInfo> ports = new ArrayList<>();
		List<ChannelState> channels = new ArrayList<>(wirelessNames.size());
		List<StockStatus> stockStatuses = new ArrayList<>(stockNames.size());
		boolean running = running();
		for (int i = 0; i < members.size(); i++) {
			ComputerBlockEntity member = members.get(i);
			Level level = member.getLevel();
			for (int slot = 0; slot < member.inputPorts.size(); slot++) {
				ComputerInputPort port = member.inputPorts.get(slot);
				if (port.source() != null) {
					Component sourceName = level != null && level.isLoaded(port.source())
						? level.getBlockState(port.source()).getBlock().getName()
						: Component.empty();
					List<String> portLines = port.lines().entries().stream().map(ComputerValue::asText).toList();
					ports.add(new InputPortInfo(inputs.start(i) + slot + 1, port.source(), sourceName, portLines));
				}
			}
			channels.addAll(member.wireless.snapshot());
			for (int slot = 0; slot < member.capacity.stockNetworkSlots(); slot++)
				stockStatuses.add(member.logistics.status(slot, running));
		}
		boolean liveOutput = hasOutputText();
		return host.runtime.snapshot(outputLinesSnapshot(!liveOutput), liveOutput, channels, ports, stockStatuses,
			host.logistics.operator() != null, this);
	}

	int computerCount() { return members.size(); }
	@Override public ComputerCapacity capacity() { return capacity; }
	@Override public ComputerExecutionBudget executionBudget() { return executionBudget; }
	@Override public ComputerChannelNames wirelessNames() { return wirelessNames; }
	@Override public ComputerChannelNames stockNames() { return stockNames; }

	void receiveInputPort(int index, ComputerInputPort incoming) {
		if (index < 0 || index >= inputs.size())
			return;
		ComputerBlockEntity member = owner(inputs, index);
		if (member.receiveInputPort(inputs.local(index), incoming))
			host.runtime.inputPortChanged(index);
	}

	@Override
	public ListValue readInputPort(int index) {
		return owner(inputs, index).inputPorts.get(inputs.local(index)).lines();
	}

	@Override
	public void setOutputLine(int index, Component text) {
		if (host.showingOutputError() || index < 0 || index >= outputs.size())
			return;
		if (CommonComponents.EMPTY.equals(text))
			rememberBeforeBlanking(index);
		boolean changed = owner(outputs, index).setOutputLine(outputs.local(index), text);
		outputSize = Math.max(outputSize, index + 1);
		if (changed)
			updateDisplay();
	}

	@Override
	public void appendOutput(Component text) {
		if (host.showingOutputError())
			return;
		if (outputSize < outputs.size()) {
			setOutputLine(outputSize, text);
			return;
		}
		// Scroll from the last page backwards, carrying each displaced row across the boundary.
		if (CommonComponents.EMPTY.equals(text))
			rememberBeforeBlanking(0);
		OutputLine line = OutputLine.written(text, gameTick());
		for (int i = members.size() - 1; i >= 0; i--)
			line = members.get(i).scrollOutput(line);
	}

	@Override
	public long outputDeadline() {
		long deadline = 0;
		for (ComputerBlockEntity member : members)
			deadline = Math.max(deadline, member.outputDeadline());
		return deadline;
	}

	void resetDisplay() {
		boolean hadOutput = outputSize > 0;
		rememberOutput();
		for (ComputerBlockEntity member : members)
			member.clearOutputInternal();
		outputSize = 0;
		if (hadOutput)
			updateDisplay();
	}

	@Override
	public void clearOutput() {
		if (!host.showingOutputError())
			resetDisplay();
	}

	@Override
	public void showError() {
		for (ComputerBlockEntity member : members)
			member.showError();
		outputSize = outputs.size();
	}

	@Override
	public void updateDisplay() {
		for (ComputerBlockEntity member : members)
			member.requestDisplayUpdate();
	}

	private ComputerBlockEntity owner(ComputerSlotLayout layout, int slot) { return members.get(layout.member(slot)); }

	@Override
	public int readRedstone(int slot) {
		return owner(radios, slot).wireless.read(radios.local(slot));
	}

	@Override
	public void writeRedstone(int slot, int power, int pulseTicks) {
		ComputerBlockEntity member = owner(radios, slot);
		if (member.wireless.write(radios.local(slot), power, pulseTicks, gameTick()))
			member.markIoChanged();
	}

	@Override
	public void tuneRedstone(int slot, FrequencyPair frequency) {
		ComputerBlockEntity member = owner(radios, slot);
		if (member.wireless.tune(radios.local(slot), frequency))
			member.markIoChanged();
	}

	@Override
	public boolean matchesWirelessFrequency(int slot, FrequencyPair frequency) {
		return owner(radios, slot).wireless.matches(radios.local(slot), frequency);
	}

	@Override
	public boolean setStockFrequency(int slot, @Nullable UUID network) {
		ComputerBlockEntity member = owner(stocks, slot);
		return libraries.includesLogistics() && member.logistics.bind(stocks.local(slot), network, member::markIoChanged);
	}

	@Override
	public long stockCount(int slot, List<String> filters) {
		return libraries.includesLogistics() ? owner(stocks, slot).logistics.count(stocks.local(slot), filters) : 0;
	}

	@Override
	public @Nullable Map<String, Long> stockDetails(int slot, List<String> items) {
		return libraries.includesLogistics() ? owner(stocks, slot).logistics.details(stocks.local(slot), items) : null;
	}

	@Override
	public long stockTotal(int slot) {
		return libraries.includesLogistics() ? owner(stocks, slot).logistics.total(stocks.local(slot)) : 0;
	}

	@Override
	public int stockTypes(int slot) {
		return libraries.includesLogistics() ? owner(stocks, slot).logistics.types(stocks.local(slot)) : 0;
	}

	@Override
	public boolean isItem(String reference, boolean allowColor) {
		return !ComputerItemReference.read(reference, allowColor).isEmpty();
	}

	@Override
	public OrderResult orderStock(int slot, String address, List<OrderEntry> items) {
		ComputerBlockEntity member = owner(stocks, slot);
		return libraries.includesLogistics()
			? member.logistics.order(stocks.local(slot), address.strip(), items, member::pulseStockRequest, executionBudget)
			: OrderResult.NETWORK_UNAVAILABLE;
	}

	@Override
	public boolean matchesStockFrequency(int slot, UUID frequency) {
		return owner(stocks, slot).logistics.matches(stocks.local(slot), frequency);
	}

	@Override
	public ComputerOperations.Context operationContext(List<ComputerOperations.Value> inputs, Map<String, String> parameters) {
		return new ComputerOperations.Context((ServerLevel) host.getLevel(), host.getBlockPos(), host.logistics.operator(), inputs, parameters);
	}

	@Override public long gameTick() { return host.currentGameTick(); }
}
