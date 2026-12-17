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

/** One snapshot and one shared tree budget per NBT, clipboard or wire read. */
abstract class ComputerProgramReader {
	final ComputerCatalog catalog;
	final int version;
	int remaining = ComputerProgram.MAX_TREE_NODES;

	ComputerProgramReader(ComputerCatalog catalog, int version) {
		this.catalog = catalog;
		this.version = version;
	}

	final ComputerProgram program(List<Block> commands, Map<Integer, CanvasPosition> positions,
		List<DetachedStack> stacks, List<DetachedValue> values) {
		if (commands.stream().allMatch(block -> block.definition().isDeclaration()))
			return new ComputerProgram(commands, positions, stacks, values);
		// Older workspaces interleaved one implicit startup stack with independent declarations.
		List<Block> startup = new ArrayList<>();
		List<Block> roots = new ArrayList<>();
		Map<Integer, CanvasPosition> remapped = new HashMap<>();
		for (int i = 0; i < commands.size(); i++) {
			Block command = commands.get(i);
			if (!command.definition().isDeclaration()) {
				startup.add(command);
				continue;
			}
			if (positions.containsKey(i))
				remapped.put(roots.size() + 1, positions.get(i));
			roots.add(command);
		}
		roots.addFirst(catalog.startup(startup));
		return new ComputerProgram(roots, remapped, stacks, values);
	}

	final void begin(int depth, int slots, int branches) {
		// The program validates exact depth after binding. A startup hat adds one serialized level.
		if (depth > ComputerProgram.MAX_DEPTH + 1 || remaining-- <= 0
			|| slots > ComputerProgram.MAX_BLOCKS || branches > ComputerProgram.MAX_BLOCKS + 1)
			throw new IllegalArgumentException("Program exceeds block or depth limit");
	}

	final Input literal(String text, String key) {
		DataType type = DataType.byKey(key);
		if (version == 4 && type == DataType.NUMBER && text.isEmpty())
			return EmptyInput.INSTANCE;
		return new Literal(text, type);
	}

	final Block finish(Saved saved, List<Input> inputs, List<List<Block>> bodies) {
		return catalog.bind(saved, inputs, bodies);
	}

	final Block legacy(String op, List<Input> inputs, List<List<Block>> bodies) {
		Saved saved = version == 4 ? LegacyComputerBlocks.format4(op, inputs) : LegacyComputerBlocks.lookup(op);
		return finish(saved, inputs, bodies);
	}
}
