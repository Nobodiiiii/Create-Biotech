package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

/** Bounded transport for the menu and run action. */
public final class ComputerProgramWire {
	private static final int BLOCK_INPUT = 0;
	private static final int EMPTY_INPUT = 1;
	private static final int LITERAL_INPUT = 2;
	private static final int MAX_TYPE_KEY_LENGTH = 16;

	private ComputerProgramWire() {}

	static ComputerProgram read(FriendlyByteBuf buffer, ComputerCatalog catalog) {
		return read(buffer, catalog, ComputerProgram.MAX_TREE_NODES);
	}

	public static ComputerProgram read(FriendlyByteBuf buffer, ComputerCatalog catalog, int limit) {
		try {
			Reader reader = new Reader(buffer, catalog, limit);
			List<Block> commands = reader.commands(1);
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++)
				if (buffer.readBoolean())
					positions.put(i, new CanvasPosition(buffer.readInt(), buffer.readInt()));
			int count = readCount(buffer, reader.remaining);
			List<DetachedStack> stacks = new ArrayList<>(count);
			for (int i = 0; i < count; i++)
				stacks.add(new DetachedStack(new CanvasPosition(buffer.readInt(), buffer.readInt()), reader.commands(1)));
			int valueCount = readCount(buffer, Math.min(limit, ComputerProgram.MAX_DETACHED_VALUES));
			List<DetachedValue> values = new ArrayList<>(valueCount);
			for (int i = 0; i < valueCount; i++)
				values.add(new DetachedValue(new CanvasPosition(buffer.readInt(), buffer.readInt()), reader.input(1)));
			return new ComputerProgram(commands, positions, stacks, values);
		} catch (IllegalArgumentException invalid) {
			throw new DecoderException("Invalid computer program", invalid);
		}
	}

	public static void write(FriendlyByteBuf buffer, ComputerProgram program) {
		writeCommands(buffer, program.commands());
		for (int i = 0; i < program.commands().size(); i++) {
			CanvasPosition pos = program.declarationPositions().get(i);
			buffer.writeBoolean(pos != null);
			if (pos != null) {
				buffer.writeInt(pos.x());
				buffer.writeInt(pos.y());
			}
		}
		buffer.writeVarInt(program.detachedStacks().size());
		for (DetachedStack stack : program.detachedStacks()) {
			buffer.writeInt(stack.position().x());
			buffer.writeInt(stack.position().y());
			writeCommands(buffer, stack.commands());
		}
		buffer.writeVarInt(program.detachedValues().size());
		for (DetachedValue value : program.detachedValues()) {
			buffer.writeInt(value.position().x());
			buffer.writeInt(value.position().y());
			writeInput(buffer, value.value());
		}
	}

	private static void writeCommands(FriendlyByteBuf buffer, List<Block> commands) {
		buffer.writeVarInt(commands.size());
		for (Block command : commands)
			writeBlock(buffer, command);
	}

	private static void writeBlock(FriendlyByteBuf buffer, Block block) {
		Saved saved = block.definition().saved();
		buffer.writeUtf(saved.id().toString(), ComputerBlockDefinition.MAX_ID);
		buffer.writeUtf(saved.mode(), ComputerBlockDefinition.MAX_MODE);
		buffer.writeEnum(saved.shape());
		buffer.writeBoolean(saved.declaration());
		buffer.writeVarInt(block.inputs().size());
		buffer.writeVarInt(block.bodies().size());
		for (Input input : block.inputs())
			writeInput(buffer, input);
		for (List<Block> body : block.bodies())
			writeCommands(buffer, body);
	}

	private static void writeInput(FriendlyByteBuf buffer, Input input) {
		switch (input) {
			case Block reporter -> {
				buffer.writeByte(BLOCK_INPUT);
				writeBlock(buffer, reporter);
			}
			case Literal literal -> {
				buffer.writeByte(LITERAL_INPUT);
				buffer.writeUtf(literal.type().key(), MAX_TYPE_KEY_LENGTH);
				buffer.writeUtf(literal.text(), literal.type().maxLength());
			}
			case EmptyInput ignored -> buffer.writeByte(EMPTY_INPUT);
		}
	}

	static int readCount(FriendlyByteBuf buffer, int limit) {
		int size = buffer.readVarInt();
		if (size < 0 || size > limit)
			throw new DecoderException("Invalid computer list size");
		return size;
	}

	private static final class Reader extends ComputerProgramReader {
		private final FriendlyByteBuf buffer;

		private Reader(FriendlyByteBuf buffer, ComputerCatalog catalog, int limit) {
			super(catalog, limit);
			this.buffer = buffer;
		}

		private List<Block> commands(int depth) {
			int size = readCount(buffer, remaining);
			List<Block> commands = new ArrayList<>(size);
			for (int i = 0; i < size; i++)
				commands.add(block(depth));
			return commands;
		}

		private Block block(int depth) {
			Saved saved = new Saved(ComputerCatalogLoader.resource(buffer.readUtf(ComputerBlockDefinition.MAX_ID)),
				buffer.readUtf(ComputerBlockDefinition.MAX_MODE), buffer.readEnum(Shape.class), buffer.readBoolean());
			int inputCount = readCount(buffer, ComputerProgram.MAX_BLOCKS);
			int bodyCount = readCount(buffer, ComputerProgram.MAX_BLOCKS + 1);
			begin(depth, inputCount, bodyCount);
			List<Input> inputs = new ArrayList<>(inputCount);
			for (int i = 0; i < inputCount; i++)
				inputs.add(input(depth + 1));
			List<List<Block>> bodies = new ArrayList<>(bodyCount);
			for (int i = 0; i < bodyCount; i++)
				bodies.add(commands(depth + 1));
			return catalog.bind(saved, inputs, bodies);
		}

		private Input input(int depth) {
			return switch (buffer.readUnsignedByte()) {
				case BLOCK_INPUT -> block(depth);
				case EMPTY_INPUT -> { leaf(); yield EmptyInput.INSTANCE; }
				case LITERAL_INPUT -> {
					leaf();
					DataType type = DataType.byKey(buffer.readUtf(MAX_TYPE_KEY_LENGTH));
					yield new Literal(buffer.readUtf(type.maxLength()), type);
				}
				default -> throw new DecoderException("Unknown computer input type");
			};
		}
	}
}
