package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonParseException;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLeverPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerLeverInteraction;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.api.schematic.nbt.PartialSafeNBT;
import com.simibubi.create.content.logistics.packagerLink.WiFiParticle;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.npc.VillagerType;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

public final class ComputerBlockEntity extends SyncedBlockEntity implements PartialSafeNBT {
	public enum LeverLight { OFF, GREEN, RED }

	public static final ModelProperty<VillagerAppearance> VILLAGER = new ModelProperty<>();
	public static final ModelProperty<LeverLight> LEVER_LIGHT = new ModelProperty<>();
	private static final int LEVER_TRAVEL_TICKS = 3;
	private static final int LEVER_ACK_TIMEOUT = 10;
	private static final int STOCK_REQUEST_EVENT = 1;
	private static final int DISPLAY_PULSE_EVENT = 2;
	private static final int RECEIVING = 1;
	private static final int TRANSMITTING = 2;

	private static final String KEY_PROGRAM = "Program";
	private static final String KEY_AUTO_RUN = "AutoRun";
	private static final String KEY_REDSTONE_POWERED = "RedstonePowered";
	private static final String KEY_FINISH_AT = "FinishAt";
	private static final String KEY_RUNNING_PROGRAM = "RunningProgram";
	private static final String KEY_COMPUTERS = "ComputerCount";
	private static final String KEY_NETWORK_INPUTS = "NetworkInputs";
	private static final String KEY_NETWORK_OUTPUTS = "NetworkOutputs";
	private static final String KEY_MERGE_ENABLED = "MergeEnabled";
	private static final String KEY_RUNNING = "Running";
	private static final String KEY_RUN_SEQUENCE = "RunSequence";
	private static final String KEY_LEVER_RESULT = "LeverResult";
	private static final String KEY_INPUT_PORTS = "InputPorts";
	private static final String KEY_OUTPUT_COMPONENTS = "OutputComponents";
	private static final String KEY_LAST_OUTPUT = "LastOutputComponents";
	private static final String KEY_OUTPUT_ERROR = "OutputError";
	private static final String KEY_DIAGNOSTIC = "Diagnostic";
	private static final String KEY_WIRELESS = "WirelessChannels";
	private static final String KEY_WIRELESS_LIGHTS = "WirelessLights";
	private static final String KEY_LOGISTICS = "Logistics";
	private static final String KEY_VILLAGER = "Villager";
	private static final String KEY_VILLAGER_DATA = "VillagerData";
	private static final String KEY_VILLAGER_APPEARANCE = "VillagerAppearance";

	private ComputerCatalog catalog = ComputerCatalog.server();
	private ComputerProgram program = catalog.initialProgram();
	private long programRevision;
	private String profession = "";
	@Nullable
	private ComputerProgram restartProgram;
	final ComputerRuntime runtime = new ComputerRuntime();
	final ComputerCapacity capacity;
	final ComputerWireless wireless;
	final ComputerLogistics logistics;
	@Nullable
	private CompoundTag villager;
	private ComputerLibrary.LibrarySet villagerLibraries = ComputerLibrary.LibrarySet.CORE_ONLY;
	@Nullable
	private VillagerAppearance villagerAppearance;
	final List<ComputerInputPort> inputPorts;
	final List<OutputLine> outputLines = new ArrayList<>();
	private List<OutputLine> lastOutputLines = List.of();
	private boolean showingOutputError;
	private boolean pendingAutoStart;
	private boolean pendingVillagerMigrationSave;
	private boolean redstonePowered;
	private boolean checkRedstoneOnLoad;
	private boolean displayDirty;
	private long displayPulseTick = -1;
	private byte wirelessLights;
	@Nullable
	private UUID leverUser;
	private boolean leverResult;
	private boolean networkRunning;
	private int runSequence;
	private boolean receivedRunState;
	private float leverFrom;
	private double leverMotionStart;
	private boolean leverTap;
	final ComputerChannelNames.Bank wirelessNames;
	final ComputerChannelNames.Bank stockNames;
	private int networkInputs;
	private int networkOutputs;
	@Nullable private ComputerNetwork network;
	private boolean mergeEnabled;
	private int computerCount = 1;
	private int networkIndex;
	private long lastExecutionTick = Long.MIN_VALUE;

	public ComputerBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.COMPUTER.get(), pos, state);
		capacity = ComputerConfig.capacity(isCreative());
		networkInputs = capacity.inputPorts();
		networkOutputs = capacity.outputLines();
		inputPorts = new ArrayList<>(Collections.nCopies(capacity.inputPorts(), ComputerInputPort.EMPTY));
		wireless = new ComputerWireless(this, capacity.wirelessChannels());
		logistics = new ComputerLogistics(capacity.stockNetworkSlots());
		wirelessNames = new ComputerChannelNames.Bank(capacity.wirelessChannels(), this::markIoChanged);
		stockNames = new ComputerChannelNames.Bank(capacity.stockNetworkSlots(), this::markIoChanged);
	}

	ComputerProgram program() { return program; }
	long programRevision() { return programRevision; }
	@Nullable ComputerProgram executionProgram() {
		return restartProgram != null ? restartProgram : runtime.executionProgram();
	}

	boolean mergeEnabled() { return mergeEnabled; }

	boolean setMergeEnabled(ServerPlayer player, boolean enabled) {
		if (mergeEnabled == enabled)
			return true;
		if (enabled && !ComputerNetwork.mayJoin(this, player))
			return false;
		leverUser = null;
		invalidateNetwork();
		mergeEnabled = enabled;
		setChanged();
		// Rebuild immediately so neighbours see the new membership before their next action.
		network();
		return true;
	}

	ComputerNetwork network() {
		if (network == null)
			return ComputerNetwork.connect(this);
		network.refreshCatalog();
		return network;
	}

	void invalidateNetwork() {
		if (network != null)
			network.invalidate();
	}

	void detachNetwork() {
		network = null;
		if (!hasExecution())
			logistics.setOperator(null);
	}

	boolean attachNetwork(ComputerNetwork network, int index) {
		this.network = network;
		networkIndex = index;
		ComputerCapacity total = network.capacity();
		if (computerCount != network.computerCount() || networkInputs != total.inputPorts() || networkOutputs != total.outputLines()) {
			networkInputs = total.inputPorts();
			networkOutputs = total.outputLines();
			computerCount = network.computerCount();
			sendData();
			return true;
		}
		return false;
	}

	int networkIndex() { return networkIndex; }
	int inputPortCount() {
		return level != null && level.isClientSide ? networkInputs : network().capacity().inputPorts();
	}

	public int outputLineCount() {
		return level != null && level.isClientSide ? networkOutputs : network().capacity().outputLines();
	}

	public List<Component> outputLinesSnapshot() {
		return outputLines.stream().map(OutputLine::text).toList();
	}

	public List<Component> networkOutputLinesSnapshot() {
		return level != null && !level.isClientSide ? network().outputLinesSnapshot() : outputLinesSnapshot();
	}

	List<OutputLine> lastOutputLines() { return lastOutputLines; }

	void rememberOutput() {
		if (outputLines.isEmpty() && lastOutputLines.isEmpty())
			return;
		lastOutputLines = List.copyOf(outputLines);
		setChanged();
	}

	void clearLastOutput() {
		if (!lastOutputLines.isEmpty()) {
			lastOutputLines = List.of();
			markIoChanged();
		}
	}

	ComputerLibrary.LibrarySet localLibraries(ComputerCatalog next) {
		if (catalog != next)
			villagerLibraries = next.forProfession(profession);
		return isCreative() ? ComputerLibrary.LibrarySet.ALL : villagerLibraries;
	}

	boolean isCreative() {
		return getBlockState().getBlock() instanceof ComputerBlock block && block.isCreative();
	}

	String profession() { return profession; }

	boolean mayEdit(Player player) {
		return network().mayEdit(player);
	}

	boolean hasVillager() {
		return villager != null || villagerAppearance != null;
	}

	@Override
	public ModelData getModelData() {
		var data = ModelData.builder().with(LEVER_LIGHT, leverLight());
		if (villagerAppearance != null)
			data.with(VILLAGER, villagerAppearance);
		return data.build();
	}

	void installVillager(CompoundTag entityData) {
		setVillager(entityData);
		invalidateNetwork();
		markIoChanged();
		sendData();
	}

	void showInstalledMessage(Player player) {
		player.displayClientMessage(Component.translatable("create_biotech.biocomputing.villager_installed",
			villagerLibraries.label(catalog)), true);
	}

	static boolean isBabyVillager(@Nullable CompoundTag villager) {
		return villager != null && villager.getInt("Age") < 0;
	}

	private static boolean promoteBabyVillager(@Nullable CompoundTag villager) {
		if (!isBabyVillager(villager))
			return false;
		villager.putInt("Age", 0);
		if (villager.getInt("ForcedAge") < 0)
			villager.putInt("ForcedAge", 0);
		return true;
	}

	private boolean setVillager(@Nullable CompoundTag data) {
		villager = data == null ? null : data.copy();
		boolean migrated = promoteBabyVillager(villager);
		profession = villager == null ? "" : villager.getCompound(KEY_VILLAGER_DATA).getString("profession");
		villagerLibraries = catalog.forProfession(profession);
		return migrated;
	}

	public static ItemStack createItemWithProfession(VillagerProfession profession) {
		VillagerData job = new VillagerData(VillagerType.PLAINS, profession, VillagerData.MIN_VILLAGER_LEVEL);
		CompoundTag villager = new CompoundTag();
		villager.putString("id", EntityType.getKey(EntityType.VILLAGER).toString());
		villager.put(KEY_VILLAGER_DATA, VillagerData.CODEC.encodeStart(NbtOps.INSTANCE, job).getOrThrow());
		ItemStack stack = CBItems.COMPUTER.get().getDefaultInstance();
		saveVillagerToItem(stack, villager);
		return stack;
	}

	void saveVillagerToItem(ItemStack stack) {
		if (villager != null)
			saveVillagerToItem(stack, villager);
	}

	private static void saveVillagerToItem(ItemStack stack, CompoundTag villager) {
		// Carry only the villager. Programs and private network bindings belong to the placed machine.
		CompoundTag data = new CompoundTag();
		data.put(KEY_VILLAGER, villager);
		BlockItem.setBlockEntityData(stack, CBBlockEntityTypes.COMPUTER.get(), data);
	}

	void showInteractionMessage(Player player, String key) {
		player.displayClientMessage(Component.translatable("create_biotech.biocomputing." + key), true);
	}

	boolean receiveInputPort(int portIndex, ComputerInputPort incoming) {
		ComputerInputPort previous = inputPorts.get(portIndex);
		boolean contentChanged = !previous.lines().equals(incoming.lines());
		if (contentChanged || !Objects.equals(incoming.source(), previous.source())) {
			inputPorts.set(portIndex, incoming);
			markIoChanged();
		}
		return contentChanged;
	}

	// Keep the deadline with the text when a full display scrolls across machines.
	record OutputLine(Component text, long holdUntil) {
		static final OutputLine EMPTY = new OutputLine(CommonComponents.EMPTY, 0);

		static OutputLine written(Component text, long now) {
			return text.equals(CommonComponents.EMPTY) ? EMPTY : new OutputLine(text, now + ComputerConfig.outputHoldTicks());
		}
	}

	long outputDeadline() {
		long deadline = wireless.outputDeadline();
		for (OutputLine line : outputLines)
			deadline = Math.max(deadline, line.holdUntil());
		return deadline;
	}

	boolean setOutputLine(int lineIndex, Component text) {
		if (showingOutputError || lineIndex < 0 || lineIndex >= capacity.outputLines())
			return false;
		boolean added = lineIndex >= outputLines.size();
		while (outputLines.size() <= lineIndex)
			outputLines.add(OutputLine.EMPTY);
		OutputLine previous = outputLines.set(lineIndex, OutputLine.written(text, currentGameTick()));
		if (added || !text.equals(previous.text())) {
			markOutputChanged();
			return true;
		}
		return false;
	}

	OutputLine scrollOutput(OutputLine line) {
		while (outputLines.size() < capacity.outputLines())
			outputLines.add(OutputLine.EMPTY);
		OutputLine displaced = outputLines.removeFirst();
		outputLines.add(line);
		markOutputChanged();
		return displaced;
	}

	void showError() {
		if (!showingOutputError) {
			fillErrorOutput();
			markOutputChanged();
		}
		// An event script can report an error while its other handlers keep running.
		leverResult = true;
		sendData();
	}

	boolean showingOutputError() { return showingOutputError; }
	void requestDisplayUpdate() { displayDirty = true; }
	void pulseStockRequest() { sendLinkEvent(STOCK_REQUEST_EVENT); }

	void saveProgram(ComputerProgram newProgram) {
		if (!this.program.equals(newProgram)) {
			leverUser = null;
			this.program = newProgram;
			programRevision++;
			setChanged();
		}
	}

	void beginLeverPull(ServerPlayer player) {
		leverUser = player.getUUID();
	}

	void acknowledgeLeverResult() {
		if (!leverResult)
			return;
		// Only acknowledge the light. Keep the failing block and output available in the editor.
		leverResult = false;
		setChanged();
		sendData();
	}

	void finishLeverPull(ServerPlayer player, Action action) {
		// A release can only complete a real use of this machine's lever base.
		if (!player.getUUID().equals(leverUser))
			return;
		leverUser = null;
		if (action == Action.CANCEL || player.isSpectator() || !player.isAlive()
			|| !player.canInteractWithBlock(worldPosition.above(), 0)
			|| !level.mayInteract(player, worldPosition) || !level.mayInteract(player, worldPosition.above())
			|| !ComputerBlock.hasPair(level, worldPosition, getBlockState()))
			return;

		ComputerNetwork group = network();
		// A delayed release must never turn a stop into a start, or vice versa.
		if (group.running() != (action == Action.STOP))
			return;
		if (!group.mayEdit(player)) {
			showInteractionMessage(player, "stock_protected");
			sendData();
			return;
		}
		if (action == Action.STOP) {
			group.stop();
			return;
		}
		Component error = savedProgramError(group);
		if (error != null) {
			player.displayClientMessage(error, true);
			sendData();
			return;
		}
		group.run(this, program, player.getUUID());
	}

	@Nullable
	private Component savedProgramError(ComputerNetwork group) {
		if (!program.hasCommands())
			return Component.translatable("create_biotech.biocomputing.no_program");
		if (!program.fits(group.blockLimit()))
			return Component.translatable("create_biotech.biocomputing.scratch.block_limit");
		var unavailable = program.firstUnavailableBlock(group.libraries());
		if (unavailable != null)
			return Component.translatable("create_biotech.biocomputing.scratch.status."
				+ (unavailable.definition().missing() ? "missing_block" : "library_locked"));
		var issues = program.runIssues(group.capacity());
		return issues.isEmpty() ? null : issues.getFirst().problem().message(group.capacity());
	}

	boolean redstonePowered() { return redstonePowered; }

	void updateRedstoneInput(ServerLevel server) {
		if (!ComputerBlock.hasPair(server, worldPosition, getBlockState()))
			return;
		boolean powered = server.hasNeighborSignal(worldPosition) || server.hasNeighborSignal(worldPosition.above());
		if (powered == redstonePowered)
			return;
		// Consume the edge even if the network is busy or the saved script cannot run.
		redstonePowered = powered;
		setChanged();
		if (!powered)
			return;
		ComputerNetwork group = network();
		if (!group.running() && !group.poweredByOther(this) && savedProgramError(group) == null)
			group.run(this, program, null);
	}

	boolean hasExecution() { return restartProgram != null; }

	void syncRunning(boolean running) {
		if (networkRunning != running) {
			networkRunning = running;
			if (running)
				runSequence++;
			sendData();
		}
	}

	void startExecution(ComputerProgram submitted, ComputerNetwork io) {
		restartProgram = submitted.hasCommands() ? submitted : null;
		pendingAutoStart = false;
		runtime.start(submitted, io);
		setChanged();
	}

	void finishExecution() {
		leverUser = null;
		restartProgram = null;
		pendingAutoStart = false;
		releaseOutputs();
		logistics.setOperator(null);
		setChanged();
		sendData();
	}

	void releaseOutputs() {
		// Keep the diagnostic and red lever light available after clearing the physical outputs.
		clearOutputLines();
		if (wireless.resetOutputs())
			markIoChanged();
	}

	void serverTick() {
		if (!(level instanceof ServerLevel serverLevel))
			return;
		if (checkRedstoneOnLoad) {
			checkRedstoneOnLoad = false;
			updateRedstoneInput(serverLevel);
		}
		network().tick(serverLevel);
	}

	void refreshProgram(ComputerCatalog next, ComputerNetwork io) {
		boolean rebind = catalog != next;
		boolean runningSavedProgram = restartProgram == program;
		if (rebind) {
			catalog = next;
			program = program.rebind(next);
		}
		if (restartProgram == null)
			return;
		ComputerProgram previous = restartProgram;
		ComputerProgram rebound = previous;
		if (rebind)
			rebound = runningSavedProgram ? program : previous.rebind(next);
		var unavailable = rebound.firstUnavailableBlock(io.libraries());
		if (!rebound.fits(io.blockLimit())) {
			io.abort();
		} else if (unavailable != null) {
			io.abort();
			runtime.showUnavailable(rebound, unavailable, io);
		} else if (rebind && (rebound.hasEmptyInputs() || previous.indexBlocks().keySet().stream()
			.anyMatch(block -> !next.sameExecution(block.definition())))) {
			// Replaying startup commands could repeat an order, pulse or addon side effect.
			io.abort();
			runtime.showDefinitionChanged(rebound, io);
		} else {
			restartProgram = rebound;
		}
	}

	void tickProgram(ComputerNetwork io, long now) {
		// The component can be rebuilt between two block entity ticks.
		if (lastExecutionTick == now)
			return;
		lastExecutionTick = now;
		if (pendingAutoStart) {
			pendingAutoStart = false;
			if (showingOutputError)
				io.resetDisplay();
			runtime.start(restartProgram, io);
		}
		long previousDeadline = runtime.finishAt();
		runtime.tick(io);
		if (previousDeadline != runtime.finishAt())
			setChanged();
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level instanceof ServerLevel serverLevel) {
			checkRedstoneOnLoad = true;
			if (pendingVillagerMigrationSave) {
				pendingVillagerMigrationSave = false;
				notifyUpdate();
			}
			invalidateNetwork();
			if (mergeEnabled)
				ComputerNetwork.invalidateAround(serverLevel, worldPosition);
		}
	}

	@Override
	public void onChunkUnloaded() {
		invalidateNetwork();
		wireless.disconnect();
		super.onChunkUnloaded();
	}

	@Override
	public void setRemoved() {
		invalidateNetwork();
		wireless.disconnect();
		super.setRemoved();
	}

	void flushDisplayOutput() {
		if (displayDirty && level instanceof ServerLevel) {
			displayDirty = false;
			publishDisplayOutput(worldPosition);
			publishDisplayOutput(worldPosition.above());
		}
	}

	private void publishDisplayOutput(BlockPos sourcePos) {
		DisplayLinkBlock.sendToGatherers(level, sourcePos, (link, source) -> link.tickSource(), ComputerDisplaySource.class);
	}

	void updateWirelessLights(boolean receiving, boolean transmitting) {
		byte next = (byte) ((receiving ? RECEIVING : 0) | (transmitting ? TRANSMITTING : 0));
		if (wirelessLights == next)
			return;
		wirelessLights = next;
		sendData();
	}

	public boolean receivingRedstone() { return (wirelessLights & RECEIVING) != 0; }
	public boolean transmittingRedstone() { return (wirelessLights & TRANSMITTING) != 0; }

	public boolean clientRunning() { return networkRunning; }
	public int clientComputerCount() { return computerCount; }

	private LeverLight leverLight() {
		if (leverResult && showingOutputError)
			return LeverLight.RED;
		return networkRunning ? LeverLight.GREEN : LeverLight.OFF;
	}

	public void releaseLever(float from, boolean submitted) {
		leverFrom = from;
		leverTap = false;
		// Keep the handle seated while waiting for the server, with a fallback for rejected uses.
		leverMotionStart = leverTime() + (submitted ? LEVER_ACK_TIMEOUT : 0);
	}

	private double leverTime() {
		double partialTick = level != null && level.isClientSide ? ComputerLeverInteraction.partialTick() : 0;
		return currentGameTick() + partialTick;
	}

	private void receiveRunState(boolean running, int sequence) {
		// The initial chunk snapshot describes an existing pose, not a new start.
		if (!receivedRunState) {
			receivedRunState = true;
			runSequence = sequence;
			networkRunning = running;
			leverFrom = running ? 1 : 0;
			return;
		}
		// A start and stop can share one block update.
		boolean tap = sequence != runSequence && !networkRunning && !running;
		runSequence = sequence;
		double now = leverTime();
		boolean waitingForServer = leverMotionStart > now;
		// An unrelated light update while running must not pull a submitted stop back to the right.
		if (running == networkRunning && !tap && (running || !waitingForServer))
			return;
		// Sample before changing the target so a reversal never snaps to an end stop.
		leverFrom = leverPositionAt(now);
		leverMotionStart = now;
		// A manually stopped handle is already at rest. Only replay an unseen automatic stroke.
		leverTap = (tap && leverFrom < 1) || (networkRunning && !running && leverFrom == 0 && !waitingForServer);
		networkRunning = running;
	}

	public float leverPosition(float partialTick) {
		return leverPositionAt(currentGameTick() + (double) partialTick);
	}

	private float leverPositionAt(double time) {
		double progress = (time - leverMotionStart) / LEVER_TRAVEL_TICKS;
		if (progress <= 0)
			return leverFrom;
		if (progress >= 1)
			return networkRunning ? 1 : 0;
		if (leverTap) {
			// Fit the whole stroke into one travel interval for a script that already finished.
			progress *= 2;
			if (progress > 1)
				return (float) Mth.smoothstep(2 - progress);
		}
		return Mth.lerp((float) Mth.smoothstep(progress), leverFrom, networkRunning || leverTap ? 1 : 0);
	}

	void pulseDisplayLink() {
		sendLinkEvent(DISPLAY_PULSE_EVENT);
	}

	private void sendLinkEvent(int id) {
		// Identical block events coalesce, including the two reads for a flap display.
		if (level instanceof ServerLevel server)
			server.blockEvent(worldPosition, getBlockState().getBlock(), id, 0);
	}

	@Override
	public boolean triggerEvent(int id, int param) {
		if (id != STOCK_REQUEST_EVENT && id != DISPLAY_PULSE_EVENT)
			return super.triggerEvent(id, param);
		if (level == null || !level.isClientSide)
			return true;
		if (id == DISPLAY_PULSE_EVENT) {
			displayPulseTick = level.getGameTime();
			return true;
		}

		BlockPos upper = worldPosition.above();
		// The antenna is at (14, 16.5, 8) facing north. WiFiParticle adds a block of height.
		Vec3 origin = Vec3.atCenterOf(upper)
			.relative(getBlockState().getValue(ComputerBlock.FACING).getClockWise(), 6 / 16d)
			.add(0, 1 / 16d, 0);
		level.addParticle(new WiFiParticle.Data(), origin.x, origin.y, origin.z, 1, 1, 1);
		AllSoundEvents.STOCK_LINK.playAt(level, upper, .75f, 1.25f, false);
		return true;
	}

	public float displayGlow(float partialTick) {
		if (displayPulseTick < 0)
			return 0;
		// LinkWithBulbBlockEntity starts at 2 and halves each tick, interpolating between ticks.
		long age = currentGameTick() - displayPulseTick;
		if (age < 0 || age > 4)
			return 0;
		return Math.scalb(2f - partialTick, -(int) age);
	}

	private void fillErrorOutput() {
		showingOutputError = true;
		outputLines.clear();
		outputLines.addAll(Collections.nCopies(capacity.outputLines(),
			new OutputLine(Component.translatable("create_biotech.biocomputing.scratch.output_error"), 0)));
	}

	void clearOutputInternal() {
		if (showingOutputError)
			leverResult = false;
		showingOutputError = false;
		clearOutputLines();
	}

	private void clearOutputLines() {
		if (!outputLines.isEmpty()) {
			outputLines.clear();
			markOutputChanged();
		}
	}

	void markOutputChanged() {
		displayDirty = true;
		markIoChanged();
	}

	void markIoChanged() {
		if (network != null)
			network.ioChanged();
		setChanged();
	}

	long currentGameTick() {
		return level == null ? 0L : level.getGameTime();
	}

	private static ListTag saveOutput(List<OutputLine> lines, HolderLookup.Provider registries) {
		ListTag saved = new ListTag();
		for (OutputLine line : lines)
			saved.add(StringTag.valueOf(Component.Serializer.toJson(line.text(), registries)));
		return saved;
	}

	private List<OutputLine> loadOutput(ListTag saved, HolderLookup.Provider registries) {
		if (saved.isEmpty())
			return List.of();
		List<OutputLine> lines = new ArrayList<>();
		for (int i = 0; i < Math.min(saved.size(), capacity.outputLines()); i++)
			lines.add(new OutputLine(readOutputComponent(saved.getString(i), registries), 0));
		return lines;
	}

	private static Component readOutputComponent(String json, HolderLookup.Provider registries) {
		try {
			Component component = Component.Serializer.fromJson(json, registries);
			return component == null ? CommonComponents.EMPTY : component;
		} catch (JsonParseException ignored) {
			return CommonComponents.EMPTY;
		}
	}

	@Override
	public CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putBoolean(KEY_RUNNING, networkRunning);
		tag.putInt(KEY_RUN_SEQUENCE, runSequence);
		tag.putInt(KEY_COMPUTERS, computerCount);
		tag.putInt(KEY_NETWORK_INPUTS, networkInputs);
		tag.putInt(KEY_NETWORK_OUTPUTS, networkOutputs);
		tag.putBoolean(KEY_LEVER_RESULT, leverResult);
		tag.putBoolean(KEY_OUTPUT_ERROR, showingOutputError);
		tag.putByte(KEY_WIRELESS_LIGHTS, wirelessLights);
		if (villager != null) {
			CompoundTag data = villager.getCompound(KEY_VILLAGER_DATA);
			CompoundTag appearance = new CompoundTag();
			appearance.putString("type", data.getString("type"));
			appearance.putString("profession", data.getString("profession"));
			appearance.putInt("level", data.getInt("level"));
			tag.put(KEY_VILLAGER_APPEARANCE, appearance);
		}
		return tag;
	}

	@Override
	public void readClient(CompoundTag tag, HolderLookup.Provider registries) {
		LeverLight previousLight = leverLight();
		computerCount = Math.max(1, tag.getInt(KEY_COMPUTERS));
		networkInputs = tag.contains(KEY_NETWORK_INPUTS) ? tag.getInt(KEY_NETWORK_INPUTS) : capacity.inputPorts();
		networkOutputs = tag.contains(KEY_NETWORK_OUTPUTS) ? tag.getInt(KEY_NETWORK_OUTPUTS) : capacity.outputLines();
		receiveRunState(tag.getBoolean(KEY_RUNNING), tag.getInt(KEY_RUN_SEQUENCE));
		leverResult = tag.getBoolean(KEY_LEVER_RESULT);
		showingOutputError = tag.getBoolean(KEY_OUTPUT_ERROR);
		wirelessLights = tag.getByte(KEY_WIRELESS_LIGHTS);
		CompoundTag appearance = tag.getCompound(KEY_VILLAGER_APPEARANCE);
		VillagerAppearance next = appearance.isEmpty() ? null : VillagerAppearance.read(appearance);
		boolean appearanceChanged = !Objects.equals(villagerAppearance, next);
		if (!appearanceChanged && previousLight == leverLight())
			return;
		villagerAppearance = next;
		if (level == null || !level.isClientSide)
			return;
		requestModelDataUpdate();
		if (appearanceChanged)
			level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		// The upper half reads the lower half's model data, even across a render-section boundary.
		BlockPos above = worldPosition.above();
		BlockState upper = level.getBlockState(above);
		if (upper.is(getBlockState().getBlock()))
			level.sendBlockUpdated(above, upper, upper, Block.UPDATE_CLIENTS);
	}

	// Create filters schematic data at print time. Never copy running state, a villager, or private stock links.
	@Override
	public void writeSafe(CompoundTag tag, HolderLookup.Provider registries) {
		if (isCreative() && program.stockFrequencies().isEmpty())
			tag.put(KEY_PROGRAM, ComputerProgramNbt.write(program));
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putBoolean(KEY_MERGE_ENABLED, mergeEnabled);
		tag.put(KEY_PROGRAM, ComputerProgramNbt.write(program));
		tag.putBoolean(KEY_AUTO_RUN, restartProgram != null);
		tag.putBoolean(KEY_REDSTONE_POWERED, redstonePowered);
		if (runtime.finishAt() != 0)
			tag.putLong(KEY_FINISH_AT, runtime.finishAt());
		ComputerProgram execution = executionProgram();
		if (execution != null && !execution.commands().equals(program.commands()))
			tag.put(KEY_RUNNING_PROGRAM, ComputerProgramNbt.write(execution));

		ListTag ports = new ListTag();
		for (int slot = 0; slot < inputPorts.size(); slot++) {
			ComputerInputPort port = inputPorts.get(slot);
			if (port.source() == null)
				continue;
			while (ports.size() < slot)
				ports.add(new CompoundTag());
			ports.add(port.save());
		}
		tag.put(KEY_INPUT_PORTS, ports);

		tag.put(KEY_OUTPUT_COMPONENTS, saveOutput(outputLines, registries));
		if (!lastOutputLines.isEmpty())
			tag.put(KEY_LAST_OUTPUT, saveOutput(lastOutputLines, registries));
		tag.putBoolean(KEY_OUTPUT_ERROR, showingOutputError);
		tag.putBoolean(KEY_LEVER_RESULT, leverResult);
		CompoundTag diagnostic = runtime.saveError();
		if (diagnostic != null)
			tag.put(KEY_DIAGNOSTIC, diagnostic);

		tag.put(KEY_WIRELESS, wireless.save());
		tag.put(KEY_LOGISTICS, logistics.save(hasExecution()));
		tag.put("WirelessNames", wirelessNames.save());
		tag.put("StockNames", stockNames.save());
		if (villager != null)
			tag.put(KEY_VILLAGER, villager.copy());
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		invalidateNetwork();
		mergeEnabled = tag.getBoolean(KEY_MERGE_ENABLED);
		redstonePowered = tag.getBoolean(KEY_REDSTONE_POWERED);
		catalog = ComputerCatalog.server();
		ComputerProgram savedProgram = tag.contains(KEY_PROGRAM, Tag.TAG_COMPOUND)
			? ComputerProgramNbt.read(tag.getCompound(KEY_PROGRAM))
			: catalog.initialProgram();
		if (!program.equals(savedProgram)) {
			program = savedProgram;
			programRevision++;
		}
		ComputerProgram savedRunningProgram = tag.contains(KEY_RUNNING_PROGRAM, Tag.TAG_COMPOUND)
			? ComputerProgramNbt.read(tag.getCompound(KEY_RUNNING_PROGRAM))
			: program;
		restartProgram = tag.getBoolean(KEY_AUTO_RUN) && savedRunningProgram.hasCommands() && !savedRunningProgram.hasEmptyInputs()
			? savedRunningProgram : null;
		pendingAutoStart = restartProgram != null;
		runtime.loadError(savedRunningProgram, tag.getCompound(KEY_DIAGNOSTIC));
		// A program in its final display interval must never replay its startup side effects.
		if (restartProgram != null && tag.getLong(KEY_FINISH_AT) > 0) {
			pendingAutoStart = false;
			runtime.resumeFinishing(restartProgram, tag.getLong(KEY_FINISH_AT));
		}

		ListTag ports = tag.getList(KEY_INPUT_PORTS, Tag.TAG_COMPOUND);
		for (int i = 0; i < inputPorts.size(); i++)
			inputPorts.set(i, i < ports.size() ? ComputerInputPort.load(ports.getCompound(i)) : ComputerInputPort.EMPTY);

		outputLines.clear();
		showingOutputError = tag.getBoolean(KEY_OUTPUT_ERROR);
		leverResult = showingOutputError && !pendingAutoStart && tag.getBoolean(KEY_LEVER_RESULT);
		ListTag outputList = tag.getList(KEY_OUTPUT_COMPONENTS, Tag.TAG_STRING);
		if (showingOutputError && !outputList.isEmpty())
			fillErrorOutput();
		else
			outputLines.addAll(loadOutput(outputList, registries));
		lastOutputLines = loadOutput(tag.getList(KEY_LAST_OUTPUT, Tag.TAG_STRING), registries);

		wirelessNames.load(tag.getList("WirelessNames", Tag.TAG_STRING));
		stockNames.load(tag.getList("StockNames", Tag.TAG_STRING));
		wireless.load(tag.getList(KEY_WIRELESS, Tag.TAG_COMPOUND), wirelessNames::hasName);
		logistics.load(tag.getCompound(KEY_LOGISTICS), stockNames::hasName);
		wirelessNames.retainBound(wireless::isBound);
		stockNames.retainBound(logistics::isBound);
		boolean villagerMigrated = setVillager(tag.contains(KEY_VILLAGER, Tag.TAG_COMPOUND)
			? tag.getCompound(KEY_VILLAGER) : null);
		if (villagerMigrated) {
			if (level instanceof ServerLevel)
				notifyUpdate();
			else
				pendingVillagerMigrationSave = true;
		}

		displayDirty = true;
	}

	/** Immutable model data. Ignore clothing and badge variants that vanilla never displays. */
	public record VillagerAppearance(ResourceLocation type, @Nullable ResourceLocation profession, int level) {
		public static VillagerAppearance fromItemTag(CompoundTag tag) {
			return read(tag.getCompound(KEY_VILLAGER).getCompound(KEY_VILLAGER_DATA));
		}

		private static VillagerAppearance read(CompoundTag tag) {
			VillagerData data = VillagerData.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
			if (data == null)
				return new VillagerAppearance(ResourceLocation.withDefaultNamespace("plains"), null, 0);
			VillagerProfession job = data.getProfession();
			ResourceLocation profession = job == VillagerProfession.NONE ? null
				: BuiltInRegistries.VILLAGER_PROFESSION.getKey(job);
			int level = profession == null || job == VillagerProfession.NITWIT ? 0
				: Math.min(data.getLevel(), VillagerData.MAX_VILLAGER_LEVEL);
			return new VillagerAppearance(BuiltInRegistries.VILLAGER_TYPE.getKey(data.getType()), profession, level);
		}
	}
}
