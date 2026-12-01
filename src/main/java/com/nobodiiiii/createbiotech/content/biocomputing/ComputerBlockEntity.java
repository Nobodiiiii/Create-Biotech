package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonParseException;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.Channel;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.RedstoneFrequency;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.ListValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerWireless.WriteResult;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxItem;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlock;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkBlockEntity;
import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

public final class ComputerBlockEntity extends SyncedBlockEntity {
	private static final int DISPLAY_NOTIFY_COOLDOWN = 5;
	private static final int DISPLAY_RETRY_INTERVAL = 20;

	private static final String KEY_PROGRAM = "Program";
	private static final String KEY_AUTO_RUN = "AutoRun";
	private static final String KEY_RUNNING_PROGRAM = "RunningProgram";
	private static final String KEY_INPUT_SLOTS = "InputSlots";
	private static final String KEY_INPUT_PORTS = "InputPorts";
	private static final String KEY_OUTPUT_LINES = "OutputLines";
	private static final String KEY_OUTPUT_COMPONENTS = "OutputComponents";
	private static final String KEY_OUTPUT_ERROR = "OutputError";
	private static final String KEY_DIAGNOSTIC = "Diagnostic";
	private static final String KEY_WIRELESS = "WirelessChannels";
	private static final String KEY_WIRELESS_TRANSMITTERS = "WirelessTransmitters";
	private static final String KEY_LOGISTICS = "Logistics";
	private static final String KEY_VILLAGER = "VillagerBox";
	private static final String KEY_VILLAGER_DATA = "VillagerData";
	private static final String KEY_VILLAGER_APPEARANCE = "VillagerAppearance";
	private static final String KEY_DISPLAY_PENDING = "DisplayPending";

	private ComputerProgram program = ComputerProgram.EMPTY;
	private long programRevision;
	@Nullable
	private ComputerProgram restartProgram;
	private final ComputerRuntime runtime = new ComputerRuntime();
	private final ComputerWireless wireless = new ComputerWireless(this);
	private final ComputerLogistics logistics = new ComputerLogistics();
	private ItemStack villagerBox = ItemStack.EMPTY;
	private ComputerLibrary villagerLibrary = ComputerLibrary.CORE;
	@Nullable
	private VillagerAppearance villagerAppearance;
	private final String[] inputSlots = createEmptySlots();
	private final List<ComputerInputPort> inputPorts = new ArrayList<>(Collections.nCopies(ComputerIO.INPUT_SLOTS, ComputerInputPort.EMPTY));
	private final List<Component> outputLines = new ArrayList<>();
	private boolean showingOutputError;
	private boolean pendingAutoStart;
	private final Set<BlockPos> pendingDisplayLinks = new HashSet<>();
	private boolean displayDirty;
	private int displayCooldown;
	private long nextDisplayRetry;
	private long ioVersion;

	private final ComputerIO io = new ComputerIO() {
		@Override
		public int readRedstone(RedstoneFrequency frequency) {
			return wireless.read(frequency);
		}

		@Override
		public boolean writeRedstone(RedstoneFrequency frequency, int power, int pulseTicks) {
			WriteResult result = wireless.write(frequency, power, pulseTicks, currentGameTick());
			if (result == WriteResult.CHANGED)
				markIoChanged();
			return result != WriteResult.FULL;
		}

		@Override
		public void tuneRedstone(Channel channel, FrequencyPair frequency) {
			if (wireless.tune(channel, frequency))
				markIoChanged();
		}

		@Override
		public String readInputSlot(int slotIndex) {
			return slotIndex >= 0 && slotIndex < inputSlots.length ? inputSlots[slotIndex] : "";
		}

		@Override
		public ListValue readInputPort(int portIndex) {
			return inputPorts.get(portIndex).lines();
		}

		@Override
		public void setOutputLine(int lineIndex, Component text) {
			if (showingOutputError || lineIndex < 0 || lineIndex >= ComputerIO.OUTPUT_LINES)
				return;
			boolean changed = false;
			while (outputLines.size() <= lineIndex) {
				outputLines.add(CommonComponents.EMPTY);
				changed = true;
			}
			if (!text.equals(outputLines.get(lineIndex))) {
				outputLines.set(lineIndex, text);
				changed = true;
			}
			if (changed)
				markOutputChanged();
		}

		@Override
		public void appendOutput(Component text) {
			if (showingOutputError)
				return;
			if (outputLines.size() == ComputerIO.OUTPUT_LINES)
				outputLines.removeFirst();
			outputLines.add(text);
			markOutputChanged();
		}

		@Override
		public void clearOutput() {
			if (!showingOutputError)
				clearOutputInternal();
		}

		@Override
		public void showError() {
			if (!showingOutputError) {
				fillErrorOutput();
				markOutputChanged();
			}
		}

		@Override
		public void updateDisplay() {
			if (!displayDirty) {
				displayDirty = true;
				setChanged();
			}
		}

		@Override
		public boolean setStockFrequency(int slot, @Nullable UUID network) {
			return library().includesLogistics() && logistics.bind(slot, network, ComputerBlockEntity.this::markIoChanged);
		}

		@Override
		public long stockCount(int slot, List<String> filters) {
			return library().includesLogistics() ? logistics.count(slot, filters) : 0;
		}

		@Override
		public long stockTotal(int slot) {
			return library().includesLogistics() ? logistics.total(slot) : 0;
		}

		@Override
		public int stockTypes(int slot) {
			return library().includesLogistics() ? logistics.types(slot) : 0;
		}

		@Override
		public boolean isItem(String reference, boolean allowColor) {
			return !ComputerItemReference.read(reference, allowColor).isEmpty();
		}

		@Override
		public boolean orderStock(int slot, String address, List<OrderEntry> items) {
			return library().includesLogistics()
				&& logistics.order(slot, address.strip(), items, currentGameTick(), ComputerBlockEntity.this::setChanged);
		}

		@Override
		public boolean matchesStockFrequency(int slot, UUID frequency) {
			return logistics.matches(slot, frequency);
		}

		@Override
		public boolean matchesWirelessFrequency(int slot, FrequencyPair frequency) {
			return wireless.matches(slot, frequency);
		}

		@Override
		public void bindingNamesChanged() {
			markIoChanged();
		}

		@Override
		public long gameTick() {
			return currentGameTick();
		}
	};

	public ComputerBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.COMPUTER.get(), pos, state);
	}

	private static String[] createEmptySlots() {
		String[] slots = new String[ComputerIO.INPUT_SLOTS];
		Arrays.fill(slots, "");
		return slots;
	}

	ComputerProgram program() { return program; }
	long programRevision() { return programRevision; }
	@Nullable ComputerProgram executionProgram() {
		return restartProgram != null ? restartProgram : runtime.executionProgram();
	}
	long syncVersion() { return runtime.version() + ioVersion; }

	ComputerRuntime.Snapshot snapshot() {
		List<InputPortInfo> ports = new ArrayList<>();
		for (int i = 0; i < inputPorts.size(); i++) {
			ComputerInputPort port = inputPorts.get(i);
			if (port.source() != null)
				ports.add(new InputPortInfo(i + 1, port.source(), port.lines().entries().size()));
		}
		return runtime.snapshot(outputLines, wireless.snapshot(), Arrays.asList(inputSlots), ports, logistics.boundSlots());
	}

	public List<Component> outputLinesSnapshot() {
		return List.copyOf(outputLines);
	}

	ComputerLibrary library() {
		return getBlockState().getBlock() instanceof ComputerBlock block && block.isCreative()
			? ComputerLibrary.ALL : villagerLibrary;
	}

	boolean mayEdit(Player player) {
		return logistics.mayEdit(player);
	}

	boolean hasVillagerBox() {
		return !villagerBox.isEmpty();
	}

	@Nullable
	public VillagerAppearance getVillagerAppearance() {
		return villagerAppearance;
	}

	void installVillager(Player player, ItemStack stack) {
		if (hasVillagerBox()) {
			showInteractionMessage(player, "villager_occupied");
			return;
		}
		if (!setVillagerBox(stack))
			return;
		stack.shrink(1);
		markIoChanged();
		sendData();
		player.displayClientMessage(Component.translatable("create_biotech.biocomputing.villager_installed",
			Component.translatable("create_biotech.biocomputing.scratch.library." + villagerLibrary.key())), true);
	}

	ItemStack ejectVillager() {
		ItemStack box = takeVillagerBox();
		stopProgram();
		markIoChanged();
		sendData();
		return box;
	}

	ItemStack takeVillagerBox() {
		ItemStack box = villagerBox;
		villagerBox = ItemStack.EMPTY;
		villagerLibrary = ComputerLibrary.CORE;
		return box;
	}

	private boolean setVillagerBox(ItemStack stack) {
		if (!CapturedEntityBoxItem.isBox(stack))
			return false;
		CompoundTag villager = CapturedEntityBoxHelper.getCapturedEntityData(stack, EntityType.VILLAGER);
		if (villager == null)
			return false;
		villagerBox = stack.copyWithCount(1);
		villagerLibrary = ComputerLibrary.forProfession(villager.getCompound(KEY_VILLAGER_DATA).getString("profession"));
		return true;
	}

	void showInteractionMessage(Player player, String key) {
		player.displayClientMessage(Component.translatable("create_biotech.biocomputing." + key), true);
	}

	void receiveInputPort(int portIndex, ComputerInputPort incoming) {
		ComputerInputPort previous = inputPorts.get(portIndex);
		boolean contentChanged = !previous.lines().equals(incoming.lines());
		if (!contentChanged && Objects.equals(incoming.source(), previous.source()))
			return;
		inputPorts.set(portIndex, incoming);
		if (contentChanged)
			runtime.inputPortChanged(portIndex);
		markIoChanged();
	}

	public void setInputSlot(int slotIndex, String text) {
		if (slotIndex < 0 || slotIndex >= inputSlots.length)
			return;
		String sanitized = ComputerRuntime.clampValue(sanitizeDisplayText(text));
		if (!sanitized.equals(inputSlots[slotIndex])) {
			inputSlots[slotIndex] = sanitized;
			markIoChanged();
		}
	}

	void saveProgram(ComputerProgram newProgram) {
		if (!this.program.equals(newProgram)) {
			this.program = newProgram;
			programRevision++;
			setChanged();
		}
	}

	void run(ComputerProgram newProgram, UUID operator) {
		saveProgram(newProgram);
		this.restartProgram = newProgram.commands().isEmpty() ? null : newProgram;
		this.pendingAutoStart = false;
		clearOutputInternal();
		if (wireless.resetOutputs())
			markIoChanged();
		logistics.setOperator(operator);
		runtime.start(newProgram, io);
		setChanged();
	}

	void stopProgram() {
		this.restartProgram = null;
		this.pendingAutoStart = false;
		runtime.stop();
		if (wireless.resetOutputs())
			markIoChanged();
		logistics.setOperator(null);
		setChanged();
	}

	void serverTick() {
		if (!(level instanceof ServerLevel serverLevel))
			return;
		if (wireless.tickInputs(serverLevel, serverLevel.getGameTime()))
			ioVersion++;
		tickProgram();
		wireless.flushOutputs();
		tickDisplayOutput();
	}

	private void tickProgram() {
		if (pendingAutoStart) {
			pendingAutoStart = false;
			if (restartProgram != null) {
				ComputerProgram running = restartProgram;
				ComputerProgram.Block unavailable = running.firstUnavailableBlock(library());
				if (unavailable == null) {
					if (showingOutputError)
						clearOutputInternal();
					runtime.start(restartProgram, io);
				} else {
					stopProgram();
					runtime.showLockedLibrary(running, unavailable, io);
				}
			}
		}
		runtime.tick(io);
		if (restartProgram != null && !runtime.isRunning()) {
			restartProgram = null;
			setChanged();
		}
	}

	@Override
	public void onChunkUnloaded() {
		wireless.disconnect();
		super.onChunkUnloaded();
	}

	@Override
	public void setRemoved() {
		wireless.disconnect();
		super.setRemoved();
	}

	private void tickDisplayOutput() {
		if (displayCooldown > 0)
			displayCooldown--;
		if (displayDirty && displayCooldown == 0) {
			displayDirty = false;
			displayCooldown = DISPLAY_NOTIFY_COOLDOWN;
			publishDisplayOutput(worldPosition);
			publishDisplayOutput(worldPosition.above());
			nextDisplayRetry = currentGameTick() + DISPLAY_RETRY_INTERVAL;
			if (pendingDisplayLinks.isEmpty())
				setChanged();
		} else if (!pendingDisplayLinks.isEmpty() && currentGameTick() >= nextDisplayRetry) {
			nextDisplayRetry = currentGameTick() + DISPLAY_RETRY_INTERVAL;
			pendingDisplayLinks.removeIf(this::retryDisplayLink);
			if (pendingDisplayLinks.isEmpty() && !displayDirty)
				setChanged();
		}
	}

	private void publishDisplayOutput(BlockPos sourcePos) {
		DisplayLinkBlock.sendToGatherers(level, sourcePos, (link, source) -> {
			if (trySendDisplayOutput(link))
				pendingDisplayLinks.remove(link.getBlockPos());
			else
				pendingDisplayLinks.add(link.getBlockPos());
		}, ComputerDisplaySource.class);
	}

	private boolean retryDisplayLink(BlockPos linkPos) {
		if (!level.isLoaded(linkPos))
			return false;
		if (!(level.getBlockEntity(linkPos) instanceof DisplayLinkBlockEntity link)
			|| !(link.activeSource instanceof ComputerDisplaySource))
			return true;
		return trySendDisplayOutput(link);
	}

	private boolean trySendDisplayOutput(DisplayLinkBlockEntity link) {
		BlockPos sourcePos = link.getSourcePosition();
		if (!sourcePos.equals(worldPosition) && !sourcePos.equals(worldPosition.above()))
			return true;
		if (!level.isLoaded(link.getTargetPosition()) || link.getBlockState().getValue(DisplayLinkBlock.POWERED))
			return false;
		link.tickSource();
		return true;
	}

	private void fillErrorOutput() {
		showingOutputError = true;
		outputLines.clear();
		outputLines.addAll(Collections.nCopies(ComputerIO.OUTPUT_LINES,
			Component.translatable("create_biotech.biocomputing.scratch.output_error")));
	}

	private void clearOutputInternal() {
		showingOutputError = false;
		if (!outputLines.isEmpty()) {
			outputLines.clear();
			markOutputChanged();
		}
	}

	private void markOutputChanged() {
		displayDirty = true;
		markIoChanged();
	}

	private void markIoChanged() {
		ioVersion++;
		setChanged();
	}

	private long currentGameTick() {
		return level == null ? 0L : level.getGameTime();
	}

	private static String sanitizeDisplayText(String raw) {
		if (raw == null)
			return "";
		return raw.replace('\r', ' ').replace('\n', ' ').strip();
	}

	private static Component readOutputComponent(String json, HolderLookup.Provider registries) {
		try {
			Component component = Component.Serializer.fromJson(json, registries);
			return component == null ? CommonComponents.EMPTY : component;
		} catch (JsonParseException ignored) {
			return CommonComponents.EMPTY;
		}
	}

	private static CompoundTag readSavedDiagnostic(CompoundTag tag, HolderLookup.Provider registries) {
		if (tag.contains(KEY_DIAGNOSTIC, Tag.TAG_COMPOUND) || !tag.getBoolean(KEY_OUTPUT_ERROR))
			return tag.getCompound(KEY_DIAGNOSTIC);
		ListTag lines = tag.getList(KEY_OUTPUT_COMPONENTS, Tag.TAG_STRING);
		return lines.isEmpty() ? new CompoundTag() : legacyDiagnostic(readOutputComponent(lines.getString(0), registries));
	}

	// Earlier saves put the reason and the enclosing command number inside the output text.
	private static CompoundTag legacyDiagnostic(Component message) {
		CompoundTag saved = new CompoundTag();
		String prefix = "create_biotech.biocomputing.scratch.";
		if (!(message.getContents() instanceof TranslatableContents output)
			|| !output.getKey().equals(prefix + "output_error") || output.getArgs().length != 1
			|| !(output.getArgs()[0] instanceof Component reason))
			return saved;
		if (reason.getContents() instanceof TranslatableContents location && location.getKey().equals(prefix + "problem_at")
			&& location.getArgs().length == 2 && location.getArgs()[1] instanceof Component detail)
			reason = detail;
		if (reason.getContents() instanceof TranslatableContents detail) {
			String key = detail.getKey();
			if (key.startsWith(prefix + "problem.")) {
				saved.putString("Status", ComputerRuntime.Status.STOPPED.name());
				saved.putString("Problem", key.substring((prefix + "problem.").length()).toUpperCase(Locale.ROOT));
			} else if (key.startsWith(prefix + "status.")) {
				saved.putString("Status", key.substring((prefix + "status.").length()).toUpperCase(Locale.ROOT));
			}
		}
		return saved;
	}

	@Override
	public CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag villager = CapturedEntityBoxHelper.getCapturedEntityData(villagerBox, EntityType.VILLAGER);
		if (villager != null) {
			CompoundTag data = villager.getCompound(KEY_VILLAGER_DATA);
			CompoundTag appearance = new CompoundTag();
			appearance.putString("type", data.getString("type"));
			appearance.putString("profession", data.getString("profession"));
			appearance.putInt("level", data.getInt("level"));
			appearance.putBoolean("baby", villager.getInt("Age") < 0);
			tag.put(KEY_VILLAGER_APPEARANCE, appearance);
		}
		return tag;
	}

	@Override
	public void readClient(CompoundTag tag, HolderLookup.Provider registries) {
		CompoundTag appearance = tag.getCompound(KEY_VILLAGER_APPEARANCE);
		villagerAppearance = appearance.isEmpty() ? null : VillagerData.CODEC.parse(NbtOps.INSTANCE, appearance)
			.result()
			.map(data -> new VillagerAppearance(data, appearance.getBoolean("baby")))
			.orElse(null);
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.put(KEY_PROGRAM, ComputerProgramNbt.write(program));
		tag.putBoolean(KEY_AUTO_RUN, restartProgram != null);
		ComputerProgram execution = executionProgram();
		if (execution != null && !execution.commands().equals(program.commands()))
			tag.put(KEY_RUNNING_PROGRAM, ComputerProgramNbt.write(execution));
		tag.putBoolean(KEY_DISPLAY_PENDING, displayDirty || !pendingDisplayLinks.isEmpty());

		ListTag inputList = new ListTag();
		for (String slot : inputSlots)
			inputList.add(StringTag.valueOf(slot));
		tag.put(KEY_INPUT_SLOTS, inputList);
		ListTag ports = new ListTag();
		for (ComputerInputPort port : inputPorts)
			ports.add(port.save());
		tag.put(KEY_INPUT_PORTS, ports);

		ListTag outputList = new ListTag();
		for (Component line : outputLines)
			outputList.add(StringTag.valueOf(Component.Serializer.toJson(line, registries)));
		tag.put(KEY_OUTPUT_COMPONENTS, outputList);
		tag.putBoolean(KEY_OUTPUT_ERROR, showingOutputError);
		CompoundTag diagnostic = runtime.saveError();
		if (diagnostic != null)
			tag.put(KEY_DIAGNOSTIC, diagnostic);

		tag.put(KEY_WIRELESS, wireless.save());
		tag.put(KEY_WIRELESS_TRANSMITTERS, wireless.saveTransmitters());
		tag.put(KEY_LOGISTICS, logistics.save());
		runtime.saveBindingNames(tag);
		if (!villagerBox.isEmpty())
			tag.put(KEY_VILLAGER, villagerBox.save(registries));
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		ComputerProgram savedProgram = tag.contains(KEY_PROGRAM, Tag.TAG_COMPOUND)
			? ComputerProgramNbt.read(tag.getCompound(KEY_PROGRAM))
			: ComputerProgram.EMPTY;
		if (!program.equals(savedProgram)) {
			program = savedProgram;
			programRevision++;
		}
		ComputerProgram savedRunningProgram = tag.contains(KEY_RUNNING_PROGRAM, Tag.TAG_COMPOUND)
			? ComputerProgramNbt.read(tag.getCompound(KEY_RUNNING_PROGRAM))
			: program;
		restartProgram = tag.getBoolean(KEY_AUTO_RUN) && !savedRunningProgram.commands().isEmpty() && !savedRunningProgram.hasEmptyInputs()
			? savedRunningProgram : null;
		pendingAutoStart = restartProgram != null;
		runtime.loadError(savedRunningProgram, readSavedDiagnostic(tag, registries));

		Arrays.fill(inputSlots, "");
		ListTag ports = tag.getList(KEY_INPUT_PORTS, Tag.TAG_COMPOUND);
		for (int i = 0; i < inputPorts.size(); i++)
			inputPorts.set(i, i < ports.size() ? ComputerInputPort.load(ports.getCompound(i)) : ComputerInputPort.EMPTY);
		if (tag.contains(KEY_INPUT_SLOTS, Tag.TAG_LIST)) {
			ListTag inputList = tag.getList(KEY_INPUT_SLOTS, Tag.TAG_STRING);
			for (int i = 0; i < Math.min(inputList.size(), inputSlots.length); i++)
				inputSlots[i] = ComputerRuntime.clampValue(sanitizeDisplayText(inputList.getString(i)));
		}

		outputLines.clear();
		showingOutputError = tag.getBoolean(KEY_OUTPUT_ERROR);
		if (showingOutputError) {
			fillErrorOutput();
		} else if (tag.contains(KEY_OUTPUT_COMPONENTS, Tag.TAG_LIST)) {
			ListTag outputList = tag.getList(KEY_OUTPUT_COMPONENTS, Tag.TAG_STRING);
			for (int i = 0; i < Math.min(outputList.size(), ComputerIO.OUTPUT_LINES); i++)
				outputLines.add(readOutputComponent(outputList.getString(i), registries));
		} else if (tag.contains(KEY_OUTPUT_LINES, Tag.TAG_LIST)) {
			ListTag outputList = tag.getList(KEY_OUTPUT_LINES, Tag.TAG_STRING);
			for (int i = 0; i < Math.min(outputList.size(), ComputerIO.OUTPUT_LINES); i++)
				outputLines.add(Component.literal(ComputerRuntime.clampValue(outputList.getString(i))));
		}

		wireless.load(tag.getList(KEY_WIRELESS, Tag.TAG_COMPOUND),
			tag.getList(KEY_WIRELESS_TRANSMITTERS, Tag.TAG_COMPOUND));
		logistics.load(tag.getCompound(KEY_LOGISTICS));
		runtime.loadBindingNames(tag, wireless.boundSlots(), logistics.boundSlots());
		takeVillagerBox();
		setVillagerBox(ItemStack.parseOptional(registries, tag.getCompound(KEY_VILLAGER)));

		pendingDisplayLinks.clear();
		displayDirty = showingOutputError || tag.getBoolean(KEY_DISPLAY_PENDING);
		displayCooldown = 0;
		nextDisplayRetry = 0;
		ioVersion++;
	}

	public record VillagerAppearance(VillagerData data, boolean baby) {}
}
