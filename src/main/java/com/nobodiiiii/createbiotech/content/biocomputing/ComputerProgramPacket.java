package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.ChannelState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Diagnostic;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Status;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.StockStatus;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Variable;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.VariableEntry;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.VariableKind;

import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

public record ComputerProgramPacket(int menuId, Action action, long expectedRevision, long catalogRevision, Optional<ComputerProgram> program) {
	public enum Action {
		SAVE, RUN, STOP, ENABLE_MERGE, DISABLE_MERGE;

		public boolean changesMerge() { return this == ENABLE_MERGE || this == DISABLE_MERGE; }
	}
	public enum EditResult { SYNC, ACCEPTED, CONFLICT, REJECTED, LIBRARY_LOCKED, INCOMPLETE, STOCK_LINK_REQUIRED, BLOCK_LIMIT, INVALID_PLACEMENT }

	public ComputerProgramPacket(RegistryFriendlyByteBuf buffer) {
		this(
			buffer.readVarInt(),
			buffer.readEnum(Action.class),
			buffer.readVarLong(),
			buffer.readVarLong(),
			buffer.readBoolean() ? Optional.of(ComputerProgramWire.read(buffer, ComputerCatalog.server())) : Optional.empty()
		);
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarInt(menuId);
		buffer.writeEnum(action);
		buffer.writeVarLong(expectedRevision);
		buffer.writeVarLong(catalogRevision);
		buffer.writeBoolean(program.isPresent());
		program.ifPresent(value -> ComputerProgramWire.write(buffer, value));
	}

	public void handle(ServerPlayer player) {
		if (player.containerMenu instanceof ComputerProgramMenu menu && menu.containerId == menuId)
			menu.apply(player, action, expectedRevision, catalogRevision, program);
	}

	public record UnitInfo(int dx, int dz, boolean creative, String profession) {}

	public record ProgramState(long revision, long catalogRevision, ComputerProgram saved,
		@Nullable ComputerProgram execution, ComputerLibrary.LibrarySet libraries, int computers, int index,
		boolean differentPrograms, boolean mergeEnabled, List<UnitInfo> units, ComputerCapacity capacity) {
		public ProgramState {
			units = List.copyOf(units);
		}

		public int blockLimit() { return capacity.stepBlocks(); }

		ProgramState(RegistryFriendlyByteBuf buffer) {
			this(buffer.readVarLong(), buffer.readVarLong(), ComputerProgramWire.read(buffer, ComputerCatalog.client()),
				buffer.readBoolean() ? ComputerProgramWire.read(buffer, ComputerCatalog.client()) : null, readLibraries(buffer),
				buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean(), readUnits(buffer),
				new ComputerCapacity(ComputerProgramWire.readCount(buffer, ComputerProgram.MAX_BLOCKS),
					buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt(), buffer.readVarInt()));
		}

		private static List<UnitInfo> readUnits(RegistryFriendlyByteBuf buffer) {
			// Each physical unit has at least two offsets, a flag and a string length.
			int count = ComputerProgramWire.readCount(buffer, buffer.readableBytes() / 4);
			List<UnitInfo> units = new ArrayList<>(count);
			for (int i = 0; i < count; i++)
				units.add(new UnitInfo(buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(),
					buffer.readUtf(ComputerBlockDefinition.MAX_ID)));
			return units;
		}

		private static ComputerLibrary.LibrarySet readLibraries(RegistryFriendlyByteBuf buffer) {
			boolean all = buffer.readBoolean();
			int size = ComputerProgramWire.readCount(buffer, ComputerCatalogLoader.MAX_LIBRARIES);
			var ids = new HashSet<ResourceLocation>();
			for (int i = 0; i < size; i++)
				ids.add(ComputerCatalogLoader.resource(buffer.readUtf(ComputerBlockDefinition.MAX_ID)));
			return new ComputerLibrary.LibrarySet(all, ids);
		}

		ProgramState rebind(ComputerCatalog catalog) {
			return new ProgramState(revision, catalogRevision, saved.rebind(catalog),
				execution == null ? null : execution.rebind(catalog), libraries, computers, index, differentPrograms, mergeEnabled, units, capacity);
		}

		void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeVarLong(revision);
			buffer.writeVarLong(catalogRevision);
			ComputerProgramWire.write(buffer, saved);
			buffer.writeBoolean(execution != null);
			if (execution != null)
				ComputerProgramWire.write(buffer, execution);
			buffer.writeBoolean(libraries.all());
			buffer.writeVarInt(libraries.ids().size());
			for (var id : libraries.ids())
				buffer.writeUtf(id.toString(), ComputerBlockDefinition.MAX_ID);
			buffer.writeVarInt(computers);
			buffer.writeVarInt(index);
			buffer.writeBoolean(differentPrograms);
			buffer.writeBoolean(mergeEnabled);
			buffer.writeVarInt(units.size());
			for (UnitInfo unit : units) {
				buffer.writeVarInt(unit.dx());
				buffer.writeVarInt(unit.dz());
				buffer.writeBoolean(unit.creative());
				buffer.writeUtf(unit.profession(), ComputerBlockDefinition.MAX_ID);
			}
			buffer.writeVarInt(capacity.stepBlocks());
			buffer.writeVarInt(capacity.inputPorts());
			buffer.writeVarInt(capacity.outputLines());
			buffer.writeVarInt(capacity.wirelessChannels());
			buffer.writeVarInt(capacity.stockNetworkSlots());
		}
	}

	public record ProgramUpdate(int menuId, EditResult result, ProgramState state) {
		public ProgramUpdate(RegistryFriendlyByteBuf buffer) {
			this(buffer.readVarInt(), buffer.readEnum(EditResult.class), new ProgramState(buffer));
		}

		public void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(menuId);
			buffer.writeEnum(result);
			state.write(buffer);
		}

		public void handle(Player player) {
			if (player.containerMenu instanceof ComputerProgramMenu menu && menu.containerId == menuId)
				menu.receive(new ProgramUpdate(menuId, result, state.rebind(ComputerCatalog.client())));
		}
	}

	public record StatusUpdate(int menuId, Snapshot snapshot) {
		public StatusUpdate(RegistryFriendlyByteBuf buffer) {
			this(buffer.readVarInt(), readSnapshot(buffer));
		}

		public void write(RegistryFriendlyByteBuf buffer) {
			buffer.writeVarInt(menuId);
			buffer.writeEnum(snapshot.status());
			buffer.writeVarInt(snapshot.activeBlockIndex());
			Diagnostic diagnostic = snapshot.diagnostic();
			buffer.writeBoolean(diagnostic != null);
			if (diagnostic != null) {
				buffer.writeEnum(diagnostic.problem());
				buffer.writeVarInt(diagnostic.blockIndex());
			}

			buffer.writeBoolean(snapshot.liveOutput());
			buffer.writeVarInt(snapshot.output().size());
			for (Component line : snapshot.output())
				ComponentSerialization.STREAM_CODEC.encode(buffer, line);

			buffer.writeVarInt(snapshot.variables().size());
			for (Variable variable : snapshot.variables()) {
				buffer.writeUtf(variable.name(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeEnum(variable.kind());
				ComponentSerialization.STREAM_CODEC.encode(buffer, variable.value());
				if (variable.kind() == VariableKind.ITEM)
					buffer.writeUtf(variable.itemReference(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeVarInt(variable.entries().size());
				for (VariableEntry entry : variable.entries()) {
					if (variable.kind() == VariableKind.MAP)
						ComponentSerialization.STREAM_CODEC.encode(buffer, entry.key());
					ComponentSerialization.STREAM_CODEC.encode(buffer, entry.value());
				}
			}

			buffer.writeVarInt(snapshot.channels().size());
			for (ChannelState channel : snapshot.channels()) {
				buffer.writeUtf(channel.first(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeUtf(channel.second(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeByte(channel.input());
				buffer.writeByte(channel.output());
			}
			for (String name : snapshot.wirelessNames())
				buffer.writeUtf(name, ComputerRuntime.MAX_VALUE_LENGTH);
			buffer.writeVarInt(snapshot.stockNames().size());
			for (String name : snapshot.stockNames())
				buffer.writeUtf(name, ComputerRuntime.MAX_VALUE_LENGTH);
			for (StockStatus stockStatus : snapshot.stockStatuses())
				buffer.writeEnum(stockStatus);

			buffer.writeVarInt(snapshot.inputPorts().size());
			for (InputPortInfo port : snapshot.inputPorts()) {
				buffer.writeVarInt(port.number() - 1);
				buffer.writeBlockPos(port.source());
				ComponentSerialization.STREAM_CODEC.encode(buffer, port.sourceName());
				buffer.writeVarInt(port.lines().size());
				for (String line : port.lines())
					buffer.writeUtf(line, ComputerRuntime.MAX_VALUE_LENGTH);
			}

			buffer.writeEnum(snapshot.lastOrder());
			buffer.writeVarInt(snapshot.activeScripts());
			buffer.writeVarInt(snapshot.eventListeners());
			buffer.writeBoolean(snapshot.holdingOutputs());
			buffer.writeBoolean(snapshot.hasOperator());
		}

		private static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
			Status status = buffer.readEnum(Status.class);
			int activeBlockIndex = Math.clamp(buffer.readVarInt(), -1, ComputerProgram.MAX_TREE_NODES - 1);
			Diagnostic diagnostic = buffer.readBoolean()
				? new Diagnostic(buffer.readEnum(Problem.class), Math.clamp(buffer.readVarInt(), -1, ComputerProgram.MAX_TREE_NODES - 1))
				: null;

			// Read each bank independently. A status packet can precede a menu update after a group changes.
			boolean liveOutput = buffer.readBoolean();
			int lineCount = ComputerProgramWire.readCount(buffer, buffer.readableBytes());
			List<Component> lines = new ArrayList<>(lineCount);
			for (int i = 0; i < lineCount; i++)
				lines.add(ComponentSerialization.STREAM_CODEC.decode(buffer));

			int variableCount = ComputerProgramWire.readCount(buffer, ComputerRuntime.MAX_VARIABLES);
			List<Variable> variables = new ArrayList<>(variableCount);
			for (int i = 0; i < variableCount; i++) {
				String name = buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH);
				VariableKind kind = buffer.readEnum(VariableKind.class);
				Component value = ComponentSerialization.STREAM_CODEC.decode(buffer);
				String itemRef = kind == VariableKind.ITEM ? buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH) : "";
				int entryCount = ComputerProgramWire.readCount(buffer, ComputerRuntime.MAX_ENTRIES);
				List<VariableEntry> entries = new ArrayList<>(entryCount);
				for (int j = 0; j < entryCount; j++) {
					Component key = kind == VariableKind.MAP ? ComponentSerialization.STREAM_CODEC.decode(buffer) : Component.empty();
					Component entryValue = ComponentSerialization.STREAM_CODEC.decode(buffer);
					entries.add(new VariableEntry(key, entryValue));
				}
				variables.add(new Variable(name, kind, value, itemRef, entries));
			}

			// Even an empty channel has three string lengths and two power bytes.
			int channelCount = ComputerProgramWire.readCount(buffer, buffer.readableBytes() / 5);
			List<ChannelState> channels = new ArrayList<>(channelCount);
			for (int i = 0; i < channelCount; i++)
				channels.add(new ChannelState(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH),
					buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH), Math.clamp(buffer.readByte(), 0, 15),
					Math.clamp(buffer.readByte(), 0, 15)));
			List<String> wirelessNames = new ArrayList<>(channelCount);
			for (int i = 0; i < channelCount; i++)
				wirelessNames.add(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH));
			int stockCount = ComputerProgramWire.readCount(buffer, buffer.readableBytes() / 2);
			List<String> stockNames = new ArrayList<>(stockCount);
			for (int i = 0; i < stockCount; i++)
				stockNames.add(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH));
			List<StockStatus> stockStatuses = new ArrayList<>(stockCount);
			for (int i = 0; i < stockCount; i++)
				stockStatuses.add(buffer.readEnum(StockStatus.class));

			int portCount = ComputerProgramWire.readCount(buffer, buffer.readableBytes() / 11);
			List<InputPortInfo> ports = new ArrayList<>(portCount);
			for (int i = 0; i < portCount; i++) {
				int number = 1 + ComputerProgramWire.readCount(buffer, Integer.MAX_VALUE - 1);
				BlockPos source = buffer.readBlockPos();
				Component sourceName = ComponentSerialization.STREAM_CODEC.decode(buffer);
				int rowCount = ComputerProgramWire.readCount(buffer, ComputerRuntime.MAX_ENTRIES);
				List<String> portLines = new ArrayList<>(rowCount);
				for (int j = 0; j < rowCount; j++)
					portLines.add(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH));
				ports.add(new InputPortInfo(number, source, sourceName, portLines));
			}

			OrderResult lastOrder = buffer.readEnum(OrderResult.class);
			int activeScripts = Math.max(0, buffer.readVarInt());
			int eventListeners = Math.max(0, buffer.readVarInt());
			boolean holdingOutputs = buffer.readBoolean();
			boolean hasOperator = buffer.readBoolean();
			return new Snapshot(status, activeBlockIndex, diagnostic, lines, liveOutput, variables, channels, ports,
				wirelessNames, stockNames, stockStatuses, lastOrder, activeScripts, eventListeners, holdingOutputs, hasOperator);
		}

		public void handle(Player player) {
			if (player.containerMenu instanceof ComputerProgramMenu menu && menu.containerId == menuId)
				menu.receive(snapshot);
		}
	}
}
