package com.nobodiiiii.createbiotech.content.biocomputing;

/** One snapshot and one shared tree budget per NBT, clipboard or wire read. */
abstract class ComputerProgramReader {
	final ComputerCatalog catalog;
	int remaining;
	final int limit;

	ComputerProgramReader(ComputerCatalog catalog) {
		this(catalog, ComputerProgram.MAX_TREE_NODES);
	}

	ComputerProgramReader(ComputerCatalog catalog, int limit) {
		this.catalog = catalog;
		this.limit = Math.clamp(limit, 1, ComputerProgram.MAX_TREE_NODES);
		remaining = this.limit;
	}

	// Small specialist workspaces count disconnected literals and empty slots as well.
	final void leaf() {
		if (limit < ComputerProgram.MAX_TREE_NODES && remaining-- <= 0)
			throw new IllegalArgumentException("Workspace exceeds its input budget");
	}

	final void begin(int depth, int slots, int branches) {
		// The program validates exact depth after binding. A startup hat adds one serialized level.
		if (depth > ComputerProgram.MAX_DEPTH + 1 || remaining-- <= 0
			|| slots > Math.min(limit, ComputerProgram.MAX_BLOCKS) || branches > Math.min(limit, ComputerProgram.MAX_BLOCKS + 1))
			throw new IllegalArgumentException("Program exceeds block or depth limit");
	}
}
