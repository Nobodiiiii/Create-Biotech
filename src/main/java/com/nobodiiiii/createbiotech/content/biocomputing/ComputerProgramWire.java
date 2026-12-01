package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;

import io.netty.handler.codec.DecoderException;
import net.minecraft.network.FriendlyByteBuf;

/** Bounded transport for the menu and run action. */
final class ComputerProgramWire {
	private static final int BLOCK_INPUT = 0;
	private static final int EMPTY_INPUT = 1;
	private static final int LITERAL_INPUT = 2;
	// Legacy programs start directly with a nonnegative command count.
	private static final int WITH_POSITIONS = -1;
	private static final int WITH_DETACHED_STACKS = -2;
	private static final int MAX_OP_KEY_LENGTH = 32;
	private static final int MAX_TYPE_KEY_LENGTH = 16;

	private ComputerProgramWire() {}

	static ComputerProgram read(FriendlyByteBuf buffer) {
		try {
			Reader reader = new Reader(buffer);
			int header = buffer.readVarInt();
			if (header != WITH_POSITIONS && header != WITH_DETACHED_STACKS)
				return new ComputerProgram(reader.commands(1, header));
			List<Block> commands = reader.commands(1);
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++)
				if (commands.get(i).op().isDeclaration() && buffer.readBoolean())
					positions.put(i, new CanvasPosition(buffer.readInt(), buffer.readInt()));
			if (header == WITH_POSITIONS)
				return new ComputerProgram(commands, positions);
			int count = readCount(buffer, reader.remaining);
			List<DetachedStack> stacks = new ArrayList<>(count);
			for (int i = 0; i < count; i++)
				stacks.add(new DetachedStack(new CanvasPosition(buffer.readInt(), buffer.readInt()), reader.commands(1)));
			return new ComputerProgram(commands, positions, stacks);
		} catch (IllegalArgumentException invalid) {
			throw new DecoderException("Invalid computer program", invalid);
		}
	}

	static void write(FriendlyByteBuf buffer, ComputerProgram program) {
		boolean detached = !program.detachedStacks().isEmpty();
		boolean positioned = detached || !program.declarationPositions().isEmpty();
		if (positioned)
			buffer.writeVarInt(detached ? WITH_DETACHED_STACKS : WITH_POSITIONS);
		writeCommands(buffer, program.commands());
		if (positioned) {
			for (int i = 0; i < program.commands().size(); i++) {
				if (!program.commands().get(i).op().isDeclaration())
					continue;
				CanvasPosition pos = program.declarationPositions().get(i);
				buffer.writeBoolean(pos != null);
				if (pos != null) {
					buffer.writeInt(pos.x());
					buffer.writeInt(pos.y());
				}
			}
		}
		if (detached) {
			buffer.writeVarInt(program.detachedStacks().size());
			for (DetachedStack stack : program.detachedStacks()) {
				buffer.writeInt(stack.position().x());
				buffer.writeInt(stack.position().y());
				writeCommands(buffer, stack.commands());
			}
		}
	}

	private static void writeCommands(FriendlyByteBuf buffer, List<Block> commands) {
		buffer.writeVarInt(commands.size());
		for (Block command : commands)
			writeBlock(buffer, command);
	}

	private static void writeBlock(FriendlyByteBuf buffer, Block block) {
		Op op = block.op();
		buffer.writeUtf(op.key(), MAX_OP_KEY_LENGTH);
		if (op.isCollection())
			buffer.writeVarInt(block.inputs().size());
		for (Input input : block.inputs()) {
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
		for (List<Block> body : block.bodies())
			writeCommands(buffer, body);
	}

	static int readCount(FriendlyByteBuf buffer, int limit) {
		int size = buffer.readVarInt();
		if (size < 0 || size > limit)
			throw new DecoderException("Invalid computer list size");
		return size;
	}

	private static final class Reader {
		private final FriendlyByteBuf buffer;
		private int remaining = ComputerProgram.MAX_BLOCKS;

		private Reader(FriendlyByteBuf buffer) {
			this.buffer = buffer;
		}

		private List<Block> commands(int depth) {
			return commands(depth, buffer.readVarInt());
		}

		private List<Block> commands(int depth, int size) {
			if (size < 0 || size > remaining)
				throw new DecoderException("Invalid computer command count");
			List<Block> commands = new ArrayList<>(size);
			for (int i = 0; i < size; i++)
				commands.add(block(depth));
			return commands;
		}

		private Block block(int depth) {
			if (depth > ComputerProgram.MAX_DEPTH || remaining-- <= 0)
				throw new DecoderException("Computer program exceeds its block or nesting limit");
			Op op = Op.byKey(buffer.readUtf(MAX_OP_KEY_LENGTH));
			if (op == null)
				throw new DecoderException("Unknown computer operation");
			int inputCount = op.isCollection() ? readCount(buffer, op.maxInputs()) : op.slots().size();
			if (!op.acceptsInputCount(inputCount))
				throw new DecoderException("Mismatched computer inputs for " + op);
			List<Input> inputs = new ArrayList<>(inputCount);
			for (int i = 0; i < inputCount; i++) {
				int inputKind = buffer.readUnsignedByte();
				inputs.add(switch (inputKind) {
					case BLOCK_INPUT -> block(depth + 1);
					case EMPTY_INPUT -> EmptyInput.INSTANCE;
					case LITERAL_INPUT -> {
						DataType type = DataType.byKey(buffer.readUtf(MAX_TYPE_KEY_LENGTH));
						yield new Literal(buffer.readUtf(type.maxLength()), type);
					}
					default -> throw new DecoderException("Unknown computer input type");
				});
			}
			List<List<Block>> bodies = new ArrayList<>(op.bodyCount());
			for (int i = 0; i < op.bodyCount(); i++)
				bodies.add(commands(depth + 1));
			return new Block(op, inputs, bodies);
		}
	}
}
