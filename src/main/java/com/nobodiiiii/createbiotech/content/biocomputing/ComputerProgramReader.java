package com.nobodiiiii.createbiotech.content.biocomputing;

/** One snapshot and one shared tree budget per NBT, clipboard or wire read. */
abstract class ComputerProgramReader {
	final ComputerCatalog catalog;
	int remaining = ComputerProgram.MAX_TREE_NODES;

	ComputerProgramReader(ComputerCatalog catalog) {
		this.catalog = catalog;
	}

	final void begin(int depth, int slots, int branches) {
		// The program validates exact depth after binding. A startup hat adds one serialized level.
		if (depth > ComputerProgram.MAX_DEPTH + 1 || remaining-- <= 0
			|| slots > ComputerProgram.MAX_BLOCKS || branches > ComputerProgram.MAX_BLOCKS + 1)
			throw new IllegalArgumentException("Program exceeds block or depth limit");
	}
}
