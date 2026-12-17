package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Bounded NBT persistence for Scratch programs, keyed by block ID and mode. */
final class ComputerProgramNbt {
	private static final String KEY_VERSION = "Version";
	private static final String KEY_COMMANDS = "Commands";
	private static final String KEY_DETACHED = "DetachedStacks";
	private static final String KEY_DETACHED_VALUES = "DetachedValues";
	private static final String KEY_X = "CanvasX";
	private static final String KEY_Y = "CanvasY";
	private static final String KEY_OP = "Op";
	private static final String KEY_MODE = "Mode";
	private static final String KEY_SHAPE = "Shape";
	private static final String KEY_DECLARATION = "Declaration";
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
		if (!program.detachedValues().isEmpty()) {
			ListTag values = new ListTag();
			for (DetachedValue value : program.detachedValues()) {
				CompoundTag entry = writeInput(value.value());
				entry.putInt(KEY_X, value.position().x());
				entry.putInt(KEY_Y, value.position().y());
				values.add(entry);
			}
			tag.put(KEY_DETACHED_VALUES, values);
		}
		return tag;
	}

	static ComputerProgram read(CompoundTag tag) {
		return read(tag, null);
	}

	static ComputerProgram read(CompoundTag tag, @Nullable CompoundTag diagnostic) {
		if (tag == null || !tag.contains(KEY_COMMANDS, Tag.TAG_LIST) || !tag.contains(KEY_VERSION, Tag.TAG_INT))
			return ComputerProgram.EMPTY;
		if (!ComputerProgram.canRead(tag.getInt(KEY_VERSION)))
			return ComputerProgram.EMPTY;
		try {
			Reader reader = new Reader(tag.getInt(KEY_VERSION));
			ListTag entries = tag.getList(KEY_COMMANDS, Tag.TAG_COMPOUND);
			List<Block> commands = reader.commands(entries, 1);
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++) {
				CompoundTag entry = entries.getCompound(i);
				if (commands.get(i).definition().isDeclaration() && entry.contains(KEY_X, Tag.TAG_INT) && entry.contains(KEY_Y, Tag.TAG_INT))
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
			ListTag detachedValues = tag.getList(KEY_DETACHED_VALUES, Tag.TAG_COMPOUND);
			if (detachedValues.size() > ComputerProgram.MAX_DETACHED_VALUES)
				throw new IllegalArgumentException("Too many detached values");
			List<DetachedValue> values = new ArrayList<>(detachedValues.size());
			for (int i = 0; i < detachedValues.size(); i++) {
				CompoundTag entry = detachedValues.getCompound(i);
				values.add(new DetachedValue(new CanvasPosition(entry.getInt(KEY_X), entry.getInt(KEY_Y)), reader.input(entry, 1)));
			}
			ComputerProgram program = reader.program(commands, positions, stacks, values);
			if (diagnostic != null && diagnostic.contains("BlockIndex", Tag.TAG_INT) && !commands.equals(program.commands())) {
				// Grouping legacy steps under a hat changes the pre-order index of the failing block.
				int index = diagnostic.getInt("BlockIndex");
				Map<Block, Integer> updated = program.indexBlocks();
				int mapped = ComputerProgram.indexBlocks(commands).entrySet().stream()
					.filter(entry -> entry.getValue() == index).mapToInt(entry -> updated.get(entry.getKey())).findFirst().orElse(-1);
				diagnostic.putInt("BlockIndex", mapped);
			}
			return program;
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
		var saved = block.definition().saved();
		tag.putString(KEY_OP, saved.id().toString());
		if (!saved.mode().isEmpty())
			tag.putString(KEY_MODE, saved.mode());
		tag.putString(KEY_SHAPE, saved.shape().name());
		if (saved.declaration())
			tag.putBoolean(KEY_DECLARATION, true);
		if (!block.inputs().isEmpty()) {
			ListTag inputs = new ListTag();
			for (Input input : block.inputs())
				inputs.add(writeInput(input));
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

	private static CompoundTag writeInput(Input input) {
		CompoundTag entry = new CompoundTag();
		switch (input) {
			case Literal literal -> {
				entry.putString(KEY_LITERAL, literal.text());
				entry.putString(KEY_TYPE, literal.type().key());
			}
			case Block reporter -> entry.put(KEY_BLOCK, writeBlock(reporter));
			case EmptyInput ignored -> entry.putBoolean(KEY_EMPTY, true);
		}
		return entry;
	}

	private static final class Reader extends ComputerProgramReader {
		Reader(int version) { super(ComputerCatalog.server(), version); }

		private List<Block> commands(ListTag list, int depth) {
			if (list.size() > remaining)
				throw new IllegalArgumentException("Too many commands");
			List<Block> commands = new ArrayList<>(list.size());
			for (int i = 0; i < list.size(); i++)
				commands.add(block(list.getCompound(i), depth));
			return commands;
		}

		private Block block(CompoundTag tag, int depth) {
			ListTag inputTags = tag.getList(KEY_INPUTS, Tag.TAG_COMPOUND);
			ListTag bodyTags = tag.getList(KEY_BODIES, Tag.TAG_LIST);
			begin(depth, inputTags.size(), bodyTags.size());
			List<Input> inputs = new ArrayList<>(inputTags.size());
			for (int i = 0; i < inputTags.size(); i++)
				inputs.add(input(inputTags.getCompound(i), depth + 1));
			List<List<Block>> bodies = new ArrayList<>(bodyTags.size());
			for (int i = 0; i < bodyTags.size(); i++)
				bodies.add(commands(bodyTags.getList(i), depth + 1));
			String op = tag.getString(KEY_OP);
			if (version != ComputerProgram.FORMAT_VERSION)
				return legacy(op, inputs, bodies);
			return finish(new Saved(ComputerCatalogLoader.resource(op), tag.getString(KEY_MODE),
				Shape.valueOf(tag.getString(KEY_SHAPE)), tag.getBoolean(KEY_DECLARATION)), inputs, bodies);
		}

		private Input input(CompoundTag entry, int depth) {
			if (entry.contains(KEY_BLOCK, Tag.TAG_COMPOUND))
				return block(entry.getCompound(KEY_BLOCK), depth);
			if (entry.getBoolean(KEY_EMPTY))
				return EmptyInput.INSTANCE;
			if (entry.contains(KEY_TYPE, Tag.TAG_STRING) && entry.contains(KEY_LITERAL, Tag.TAG_STRING))
				return literal(entry.getString(KEY_LITERAL), entry.getString(KEY_TYPE));
			throw new IllegalArgumentException("Expected typed value, block or empty input");
		}
	}
}
