package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.Channel;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.ChannelState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Diagnostic;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Status;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Variable;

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
	public enum EditResult { SYNC, ACCEPTED, CONFLICT, REJECTED, LIBRARY_LOCKED, INCOMPLETE, STOCK_LINK_REQUIRED, BLOCK_LIMIT }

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

	public record ProgramState(long revision, long catalogRevision, ComputerProgram saved,
		@Nullable ComputerProgram execution, ComputerLibrary.LibrarySet libraries, int computers, int index,
		boolean differentPrograms, boolean mergeEnabled) {
		public int blockLimit() { return ComputerProgram.blockLimit(computers); }

		ProgramState(RegistryFriendlyByteBuf buffer) {
			this(buffer.readVarLong(), buffer.readVarLong(), ComputerProgramWire.read(buffer, ComputerCatalog.client()),
				buffer.readBoolean() ? ComputerProgramWire.read(buffer, ComputerCatalog.client()) : null, readLibraries(buffer),
				buffer.readVarInt(), buffer.readVarInt(), buffer.readBoolean(), buffer.readBoolean());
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
				execution == null ? null : execution.rebind(catalog), libraries, computers, index, differentPrograms, mergeEnabled);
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

			buffer.writeVarInt(snapshot.channels().size() / Channel.VALUES.length);
			buffer.writeVarInt(snapshot.output().size());
			for (Component line : snapshot.output())
				ComponentSerialization.STREAM_CODEC.encode(buffer, line);

			buffer.writeVarInt(snapshot.variables().size());
			for (Variable variable : snapshot.variables()) {
				buffer.writeUtf(variable.name(), ComputerRuntime.MAX_VALUE_LENGTH);
				ComponentSerialization.STREAM_CODEC.encode(buffer, variable.value());
			}

			for (ChannelState channel : snapshot.channels()) {
				buffer.writeUtf(channel.first(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeUtf(channel.second(), ComputerRuntime.MAX_VALUE_LENGTH);
				buffer.writeByte(channel.input());
				buffer.writeByte(channel.output());
			}
			for (String name : snapshot.wirelessNames())
				buffer.writeUtf(name, ComputerRuntime.MAX_VALUE_LENGTH);
			for (String name : snapshot.stockNames())
				buffer.writeUtf(name, ComputerRuntime.MAX_VALUE_LENGTH);

			buffer.writeVarInt(snapshot.inputPorts().size());
			for (InputPortInfo port : snapshot.inputPorts()) {
				buffer.writeVarInt(port.number() - 1);
				buffer.writeBlockPos(port.source());
				buffer.writeVarInt(port.lineCount());
			}
		}

		private static Snapshot readSnapshot(RegistryFriendlyByteBuf buffer) {
			Status status = buffer.readEnum(Status.class);
			int activeBlockIndex = Math.clamp(buffer.readVarInt(), -1, ComputerProgram.MAX_BLOCKS - 1);
			Diagnostic diagnostic = buffer.readBoolean()
				? new Diagnostic(buffer.readEnum(Problem.class), Math.clamp(buffer.readVarInt(), -1, ComputerProgram.MAX_BLOCKS - 1))
				: null;

			// Even unbound channels require two string lengths and two signal bytes on the wire.
			int computers = ComputerProgramWire.readCount(buffer, buffer.readableBytes() / (Channel.VALUES.length * 4));
			int lineCount = ComputerProgramWire.readCount(buffer, computers * ComputerIO.OUTPUT_LINES);
			List<Component> lines = new ArrayList<>(lineCount);
			for (int i = 0; i < lineCount; i++)
				lines.add(ComponentSerialization.STREAM_CODEC.decode(buffer));

			int variableCount = ComputerProgramWire.readCount(buffer, ComputerRuntime.MAX_VARIABLES);
			List<Variable> variables = new ArrayList<>(variableCount);
			for (int i = 0; i < variableCount; i++)
				variables.add(new Variable(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH),
					ComponentSerialization.STREAM_CODEC.decode(buffer)));

			int channelCount = computers * Channel.VALUES.length;
			List<ChannelState> channels = new ArrayList<>(channelCount);
			for (int i = 0; i < channelCount; i++)
				channels.add(new ChannelState(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH),
					buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH), Math.clamp(buffer.readByte(), 0, 15),
					Math.clamp(buffer.readByte(), 0, 15)));
			List<String> wirelessNames = new ArrayList<>(channelCount);
			for (int i = 0; i < channelCount; i++)
				wirelessNames.add(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH));
			int stockCount = computers * ComputerIO.STOCK_NETWORK_SLOTS;
			List<String> stockNames = new ArrayList<>(stockCount);
			for (int i = 0; i < stockCount; i++)
				stockNames.add(buffer.readUtf(ComputerRuntime.MAX_VALUE_LENGTH));

			int portCount = ComputerProgramWire.readCount(buffer, computers * ComputerIO.INPUT_PORTS);
			List<InputPortInfo> ports = new ArrayList<>(portCount);
			for (int i = 0; i < portCount; i++)
				ports.add(new InputPortInfo(1 + ComputerProgramWire.readCount(buffer, computers * ComputerIO.INPUT_PORTS - 1),
					buffer.readBlockPos(), ComputerProgramWire.readCount(buffer, ComputerRuntime.MAX_ENTRIES)));
			return new Snapshot(status, activeBlockIndex, diagnostic, lines, variables, channels, ports, wirelessNames, stockNames);
		}

		public void handle(Player player) {
			if (player.containerMenu instanceof ComputerProgramMenu menu && menu.containerId == menuId)
				menu.receive(snapshot);
		}
	}
}
