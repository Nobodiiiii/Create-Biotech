package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;

/** One snapshot and one shared tree budget per NBT, clipboard or wire read. */
abstract class ComputerProgramReader {
	final ComputerCatalog catalog;
	final int version;
	int remaining = ComputerProgram.MAX_BLOCKS;

	ComputerProgramReader(ComputerCatalog catalog, int version) {
		this.catalog = catalog;
		this.version = version;
	}

	final void begin(int depth, int slots, int branches) {
		if (depth > ComputerProgram.MAX_DEPTH || remaining-- <= 0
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
		Block block = catalog.bind(saved, inputs, bodies);
		remaining -= block.definition().blockCost(inputs.size()) - 1;
		if (remaining < 0)
			throw new IllegalArgumentException("Too many branches");
		return block;
	}

	final Block legacy(String op, List<Input> inputs, List<List<Block>> bodies) {
		Saved saved = version == 4 ? LegacyComputerBlocks.format4(op, inputs) : LegacyComputerBlocks.lookup(op);
		return finish(saved, inputs, bodies);
	}
}
