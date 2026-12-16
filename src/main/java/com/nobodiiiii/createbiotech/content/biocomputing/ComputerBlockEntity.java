package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.google.gson.JsonParseException;
import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.Channel;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.ListValue;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.npc.VillagerData;
import net.minecraft.world.entity.npc.VillagerProfession;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

public final class ComputerBlockEntity extends SyncedBlockEntity {
	public static final ModelProperty<VillagerAppearance> VILLAGER = new ModelProperty<>();
	private static final int DISPLAY_NOTIFY_COOLDOWN = 5;

	private static final String KEY_PROGRAM = "Program";
	private static final String KEY_AUTO_RUN = "AutoRun";
	private static final String KEY_RUNNING_PROGRAM = "RunningProgram";
	private static final String KEY_INPUT_PORTS = "InputPorts";
	private static final String KEY_OUTPUT_COMPONENTS = "OutputComponents";
	private static final String KEY_OUTPUT_ERROR = "OutputError";
	private static final String KEY_DIAGNOSTIC = "Diagnostic";
	private static final String KEY_WIRELESS = "WirelessChannels";
	private static final String KEY_LOGISTICS = "Logistics";
	private static final String LEGACY_VILLAGER_BOX = "VillagerBox";
	private static final String KEY_VILLAGER = "Villager";
	private static final String KEY_VILLAGER_DATA = "VillagerData";
	private static final String KEY_VILLAGER_APPEARANCE = "VillagerAppearance";

	private ComputerProgram program = ComputerProgram.EMPTY;
	private long programRevision;
	private ComputerCatalog catalog = ComputerCatalog.server();
	private String profession = "";
	@Nullable
	private ComputerProgram restartProgram;
	private final ComputerRuntime runtime = new ComputerRuntime();
	private final ComputerWireless wireless = new ComputerWireless(this);
	private final ComputerLogistics logistics = new ComputerLogistics();
	@Nullable
	private CompoundTag villager;
	private ComputerLibrary.LibrarySet villagerLibraries = ComputerLibrary.LibrarySet.CORE_ONLY;
	@Nullable
	private VillagerAppearance villagerAppearance;
	private final List<ComputerInputPort> inputPorts = new ArrayList<>(Collections.nCopies(ComputerIO.INPUT_PORTS, ComputerInputPort.EMPTY));
	private final List<Component> outputLines = new ArrayList<>();
	private boolean showingOutputError;
	private boolean pendingAutoStart;
	private boolean displayDirty;
	private int displayCooldown;
	private long ioVersion;

	private final ComputerIO io = new ComputerIO() {
		@Override
		public int readRedstone(Channel channel) {
			return wireless.read(channel);
		}

		@Override
		public void writeRedstone(Channel channel, int power, int pulseTicks) {
			if (wireless.write(channel, power, pulseTicks, currentGameTick()))
				markIoChanged();
		}

		@Override
		public void tuneRedstone(Channel channel, FrequencyPair frequency) {
			if (wireless.tune(channel, frequency))
				markIoChanged();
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
			displayDirty = true;
		}

		@Override
		public boolean setStockFrequency(int slot, @Nullable UUID network) {
			return libraries().includesLogistics() && logistics.bind(slot, network, ComputerBlockEntity.this::markIoChanged);
		}

		@Override
		public long stockCount(int slot, List<String> filters) {
			return libraries().includesLogistics() ? logistics.count(slot, filters) : 0;
		}

		@Override
		public @Nullable Map<String, Long> stockDetails(int slot, List<String> items) {
			return libraries().includesLogistics() ? logistics.details(slot, items) : null;
		}

		@Override
		public long stockTotal(int slot) {
			return libraries().includesLogistics() ? logistics.total(slot) : 0;
		}

		@Override
		public int stockTypes(int slot) {
			return libraries().includesLogistics() ? logistics.types(slot) : 0;
		}

		@Override
		public boolean isItem(String reference, boolean allowColor) {
			return !ComputerItemReference.read(reference, allowColor).isEmpty();
		}

		@Override
		public OrderResult orderStock(int slot, String address, List<OrderEntry> items) {
			return libraries().includesLogistics()
				? logistics.order(slot, address.strip(), items, currentGameTick(), ComputerBlockEntity.this::setChanged)
				: OrderResult.NETWORK_UNAVAILABLE;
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
		public ComputerOperations.Context operationContext(List<ComputerOperations.Value> inputs, Map<String, String> parameters) {
			return new ComputerOperations.Context((ServerLevel) level, worldPosition, logistics.operator(), inputs, parameters);
		}

		@Override
		public long gameTick() {
			return currentGameTick();
		}
	};

	public ComputerBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.COMPUTER.get(), pos, state);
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
		return runtime.snapshot(outputLines, wireless.snapshot(), ports, logistics.boundSlots());
	}

	public List<Component> outputLinesSnapshot() {
		return List.copyOf(outputLines);
	}

	ComputerLibrary.LibrarySet libraries() {
		return getBlockState().getBlock() instanceof ComputerBlock block && block.isCreative()
			? ComputerLibrary.LibrarySet.ALL : villagerLibraries;
	}

	boolean mayEdit(Player player) {
		return logistics.mayEdit(player);
	}

	boolean hasVillager() {
		return villager != null || villagerAppearance != null;
	}

	@Override
	public ModelData getModelData() {
		return villagerAppearance == null ? ModelData.EMPTY : ModelData.of(VILLAGER, villagerAppearance);
	}

	void installVillager(CompoundTag entityData) {
		setVillager(entityData);
		markIoChanged();
		sendData();
	}

	void showInstalledMessage(Player player) {
		player.displayClientMessage(Component.translatable("create_biotech.biocomputing.villager_installed",
			villagerLibraries.label(catalog)), true);
	}

	private void setVillager(@Nullable CompoundTag data) {
		villager = data == null ? null : data.copy();
		profession = villager == null ? "" : villager.getCompound(KEY_VILLAGER_DATA).getString("profession");
		villagerLibraries = catalog.forProfession(profession);
	}

	void saveVillagerToItem(ItemStack stack) {
		if (villager == null)
			return;
		// Carry only the villager. Programs and private network bindings belong to the placed machine.
		CompoundTag data = new CompoundTag();
		data.put(KEY_VILLAGER, villager.copy());
		BlockItem.setBlockEntityData(stack, getType(), data);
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
		refreshCatalog();
		if (wireless.tickInputs(serverLevel, serverLevel.getGameTime()))
			ioVersion++;
		tickProgram();
		wireless.flushOutputs();
		tickDisplayOutput();
	}

	void refreshCatalog() {
		ComputerCatalog next = ComputerCatalog.server();
		if (catalog == next)
			return;
		catalog = next;
		villagerLibraries = next.forProfession(profession);
		boolean runningSavedProgram = restartProgram == program;
		program = program.rebind(next);
		if (restartProgram == null)
			return;
		ComputerProgram previous = restartProgram;
		ComputerProgram rebound = runningSavedProgram ? program : previous.rebind(next);
		var unavailable = rebound.firstUnavailableBlock(libraries());
		if (unavailable != null) {
			stopProgram();
			runtime.showUnavailable(rebound, unavailable, io);
		} else if (rebound.hasEmptyInputs() || previous.indexBlocks().keySet().stream()
			.anyMatch(block -> !next.sameExecution(block.definition()))) {
			// Replaying startup commands could repeat an order, pulse or addon side effect.
			stopProgram();
			runtime.showDefinitionChanged(rebound, io);
		} else {
			restartProgram = rebound;
		}
	}

	private void tickProgram() {
		if (pendingAutoStart) {
			pendingAutoStart = false;
			if (restartProgram != null) {
				ComputerProgram running = restartProgram;
				ComputerProgram.Block unavailable = running.firstUnavailableBlock(libraries());
				if (unavailable == null) {
					if (showingOutputError)
						clearOutputInternal();
					runtime.start(restartProgram, io);
				} else {
					stopProgram();
					runtime.showUnavailable(running, unavailable, io);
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
		}
	}

	private void publishDisplayOutput(BlockPos sourcePos) {
		DisplayLinkBlock.sendToGatherers(level, sourcePos, (link, source) -> link.tickSource(), ComputerDisplaySource.class);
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
		VillagerAppearance next = appearance.isEmpty() ? null
			: VillagerAppearance.read(appearance, appearance.getBoolean("baby"));
		if (Objects.equals(villagerAppearance, next))
			return;
		villagerAppearance = next;
		if (level == null || !level.isClientSide)
			return;
		requestModelDataUpdate();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
		// The upper half reads the lower half's model data, even across a render-section boundary.
		BlockPos above = worldPosition.above();
		BlockState upper = level.getBlockState(above);
		if (upper.is(getBlockState().getBlock()))
			level.sendBlockUpdated(above, upper, upper, Block.UPDATE_CLIENTS);
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.put(KEY_PROGRAM, ComputerProgramNbt.write(program));
		tag.putBoolean(KEY_AUTO_RUN, restartProgram != null);
		ComputerProgram execution = executionProgram();
		if (execution != null && !execution.commands().equals(program.commands()))
			tag.put(KEY_RUNNING_PROGRAM, ComputerProgramNbt.write(execution));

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
		tag.put(KEY_LOGISTICS, logistics.save());
		runtime.saveBindingNames(tag);
		if (villager != null)
			tag.put(KEY_VILLAGER, villager.copy());
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		catalog = ComputerCatalog.server();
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
		runtime.loadError(savedRunningProgram, tag.getCompound(KEY_DIAGNOSTIC));

		ListTag ports = tag.getList(KEY_INPUT_PORTS, Tag.TAG_COMPOUND);
		for (int i = 0; i < inputPorts.size(); i++)
			inputPorts.set(i, i < ports.size() ? ComputerInputPort.load(ports.getCompound(i)) : ComputerInputPort.EMPTY);

		outputLines.clear();
		showingOutputError = tag.getBoolean(KEY_OUTPUT_ERROR);
		if (showingOutputError) {
			fillErrorOutput();
		} else {
			ListTag outputList = tag.getList(KEY_OUTPUT_COMPONENTS, Tag.TAG_STRING);
			for (int i = 0; i < Math.min(outputList.size(), ComputerIO.OUTPUT_LINES); i++)
				outputLines.add(readOutputComponent(outputList.getString(i), registries));
		}

		runtime.loadBindingNames(tag);
		wireless.load(tag.getList(KEY_WIRELESS, Tag.TAG_COMPOUND), runtime::hasWirelessName);
		logistics.load(tag.getCompound(KEY_LOGISTICS), runtime::hasStockName);
		runtime.retainBoundNames(wireless.boundSlots(), logistics.boundSlots());
		if (tag.contains(KEY_VILLAGER, Tag.TAG_COMPOUND)) {
			setVillager(tag.getCompound(KEY_VILLAGER));
		} else if (tag.contains(LEGACY_VILLAGER_BOX, Tag.TAG_COMPOUND)) {
			ItemStack oldBox = ItemStack.parseOptional(registries, tag.getCompound(LEGACY_VILLAGER_BOX));
			setVillager(CapturedEntityBoxHelper.getCapturedEntityData(oldBox, EntityType.VILLAGER));
		} else {
			setVillager(null);
		}

		displayDirty = true;
		displayCooldown = 0;
		ioVersion++;
	}

	/** Immutable model data. Ignore clothing and badge variants that vanilla never displays. */
	public record VillagerAppearance(ResourceLocation type, @Nullable ResourceLocation profession, int level, boolean baby) {
		public static VillagerAppearance fromItemTag(CompoundTag tag) {
			CompoundTag villager = tag.getCompound(KEY_VILLAGER);
			return read(villager.getCompound(KEY_VILLAGER_DATA), villager.getInt("Age") < 0);
		}

		private static VillagerAppearance read(CompoundTag tag, boolean baby) {
			VillagerData data = VillagerData.CODEC.parse(NbtOps.INSTANCE, tag).result().orElse(null);
			if (data == null)
				return new VillagerAppearance(ResourceLocation.withDefaultNamespace("plains"), null, 0, baby);
			VillagerProfession job = data.getProfession();
			ResourceLocation profession = baby || job == VillagerProfession.NONE ? null
				: BuiltInRegistries.VILLAGER_PROFESSION.getKey(job);
			int level = profession == null || job == VillagerProfession.NITWIT ? 0
				: Math.min(data.getLevel(), VillagerData.MAX_VILLAGER_LEVEL);
			return new VillagerAppearance(BuiltInRegistries.VILLAGER_TYPE.getKey(data.getType()), profession, level, baby);
		}
	}
}
