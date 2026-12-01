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

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Bounded NBT persistence for Scratch programs, keyed by stable Op names. */
final class ComputerProgramNbt {
	private static final String KEY_VERSION = "Version";
	private static final String KEY_COMMANDS = "Commands";
	private static final String KEY_DETACHED = "DetachedStacks";
	private static final String KEY_X = "CanvasX";
	private static final String KEY_Y = "CanvasY";
	private static final String KEY_OP = "Op";
	private static final String KEY_INPUTS = "Inputs";
	private static final String KEY_BODIES = "Bodies";
	private static final String KEY_LITERAL = "Literal";
	private static final String KEY_TYPE = "Type";
	private static final String KEY_EMPTY = "Empty";
	private static final String KEY_BLOCK = "Block";

	private ComputerProgramNbt() {}

	static CompoundTag write(ComputerProgram program) {
		CompoundTag tag = new CompoundTag();
		tag.putInt(KEY_VERSION, ComputerProgram.FORMAT_VERSION);
		ListTag commands = writeCommands(program.commands());
		program.declarationPositions().forEach((index, pos) -> {
			CompoundTag command = commands.getCompound(index);
			command.putInt(KEY_X, pos.x());
			command.putInt(KEY_Y, pos.y());
		});
		tag.put(KEY_COMMANDS, commands);
		if (!program.detachedStacks().isEmpty()) {
			ListTag detached = new ListTag();
			for (DetachedStack stack : program.detachedStacks()) {
				CompoundTag entry = new CompoundTag();
				entry.putInt(KEY_X, stack.position().x());
				entry.putInt(KEY_Y, stack.position().y());
				entry.put(KEY_COMMANDS, writeCommands(stack.commands()));
				detached.add(entry);
			}
			tag.put(KEY_DETACHED, detached);
		}
		return tag;
	}

	static ComputerProgram read(CompoundTag tag) {
		if (tag == null || !tag.contains(KEY_COMMANDS, Tag.TAG_LIST) || !tag.contains(KEY_VERSION, Tag.TAG_INT))
			return ComputerProgram.EMPTY;
		int version = tag.getInt(KEY_VERSION);
		boolean singleNetwork = version == ComputerProgram.SINGLE_NETWORK_VERSION;
		if (version < ComputerProgram.SINGLE_NETWORK_VERSION || version > ComputerProgram.FORMAT_VERSION)
			return ComputerProgram.EMPTY;
		try {
			Reader reader = new Reader(singleNetwork);
			ListTag entries = tag.getList(KEY_COMMANDS, Tag.TAG_COMPOUND);
			List<Block> commands = reader.commands(entries, 1);
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++) {
				CompoundTag entry = entries.getCompound(i);
				if (commands.get(i).op().isDeclaration() && entry.contains(KEY_X, Tag.TAG_INT) && entry.contains(KEY_Y, Tag.TAG_INT))
					positions.put(i, new CanvasPosition(entry.getInt(KEY_X), entry.getInt(KEY_Y)));
			}
			ListTag detached = tag.getList(KEY_DETACHED, Tag.TAG_COMPOUND);
			if (detached.size() > reader.remaining)
				throw new IllegalArgumentException("Too many detached stacks");
			List<DetachedStack> stacks = new ArrayList<>(detached.size());
			for (int i = 0; i < detached.size(); i++) {
				CompoundTag entry = detached.getCompound(i);
				stacks.add(new DetachedStack(new CanvasPosition(entry.getInt(KEY_X), entry.getInt(KEY_Y)),
					reader.commands(entry.getList(KEY_COMMANDS, Tag.TAG_COMPOUND), 1)));
			}
			return new ComputerProgram(commands, positions, stacks);
		} catch (IllegalArgumentException ignored) {
			return ComputerProgram.EMPTY;
		}
	}

	private static ListTag writeCommands(List<Block> commands) {
		ListTag list = new ListTag();
		for (Block command : commands)
			list.add(writeBlock(command));
		return list;
	}

	private static CompoundTag writeBlock(Block block) {
		CompoundTag tag = new CompoundTag();
		tag.putString(KEY_OP, block.op().key());
		if (!block.inputs().isEmpty()) {
			ListTag inputs = new ListTag();
			for (Input input : block.inputs()) {
				CompoundTag entry = new CompoundTag();
				switch (input) {
					case Literal literal -> {
						entry.putString(KEY_LITERAL, literal.text());
						entry.putString(KEY_TYPE, literal.type().key());
					}
					case Block reporter -> entry.put(KEY_BLOCK, writeBlock(reporter));
					case EmptyInput ignored -> entry.putBoolean(KEY_EMPTY, true);
				}
				inputs.add(entry);
			}
			tag.put(KEY_INPUTS, inputs);
		}
		if (!block.bodies().isEmpty()) {
			ListTag bodies = new ListTag();
			for (List<Block> body : block.bodies())
				bodies.add(writeCommands(body));
			tag.put(KEY_BODIES, bodies);
		}
		return tag;
	}

	private static final class Reader {
		private final boolean singleNetwork;
		private int remaining = ComputerProgram.MAX_BLOCKS;

		private Reader(boolean singleNetwork) {
			this.singleNetwork = singleNetwork;
		}

		private List<Block> commands(ListTag list, int depth) {
			if (list.size() > remaining)
				throw new IllegalArgumentException("Too many commands");
			List<Block> commands = new ArrayList<>(list.size());
			for (int i = 0; i < list.size(); i++)
				commands.add(block(list.getCompound(i), depth));
			return commands;
		}

		private Block block(CompoundTag tag, int depth) {
			if (depth > ComputerProgram.MAX_DEPTH || remaining-- <= 0)
				throw new IllegalArgumentException("Program exceeds block or depth limit");
			Op op = Op.byKey(tag.getString(KEY_OP));
			if (op == null)
				throw new IllegalArgumentException("Unknown computer op");

			ListTag inputTags = tag.getList(KEY_INPUTS, Tag.TAG_COMPOUND);
			boolean addStockSlot = singleNetwork && op.hasStockNetworkNumber();
			if (!op.acceptsInputCount(inputTags.size() + (addStockSlot ? 1 : 0)))
				throw new IllegalArgumentException("Mismatched input count for " + op);
			List<Input> inputs = new ArrayList<>(inputTags.size());
			for (int i = 0; i < inputTags.size(); i++) {
				CompoundTag entry = inputTags.getCompound(i);
				if (entry.contains(KEY_BLOCK, Tag.TAG_COMPOUND)) {
					inputs.add(block(entry.getCompound(KEY_BLOCK), depth + 1));
				} else if (entry.getBoolean(KEY_EMPTY)) {
					inputs.add(EmptyInput.INSTANCE);
				} else if (entry.contains(KEY_TYPE, Tag.TAG_STRING) && entry.contains(KEY_LITERAL, Tag.TAG_STRING)) {
					inputs.add(new Literal(entry.getString(KEY_LITERAL), DataType.byKey(entry.getString(KEY_TYPE))));
				} else {
					throw new IllegalArgumentException("Expected typed value, block or empty input");
				}
			}

			if (addStockSlot)
				inputs.add(new Literal("1", DataType.NUMBER));

			ListTag bodyTags = tag.getList(KEY_BODIES, Tag.TAG_LIST);
			if (bodyTags.size() != op.bodyCount())
				throw new IllegalArgumentException("Mismatched body count for " + op);
			List<List<Block>> bodies = new ArrayList<>(bodyTags.size());
			for (int i = 0; i < bodyTags.size(); i++)
				bodies.add(commands(bodyTags.getList(i), depth + 1));
			return new Block(op, inputs, bodies);
		}
	}
}
