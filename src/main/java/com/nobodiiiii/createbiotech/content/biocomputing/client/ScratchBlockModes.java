package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op.*;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.TimeUnit;

/** Modes of one block share the same input, branch and result shapes. */
final class ScratchBlockModes {
	private static final Map<Op, List<Op>> MODES = new EnumMap<>(Op.class);
	static final Set<Op> ADVANCED = EnumSet.of(POWER, SQRT, SIN, SEED_RANDOM, PACK_BITS, UNPACK_BIT, UPDATE_DISPLAY);

	static {
		for (Op op : Op.values())
			if (op != op.operation())
				group(op.operation(), op);
		group(ROUND, FLOOR, CEIL);
		group(MIN, MAX);
		group(SIN, COS, TAN);
		group(EQUALS, NOT_EQUALS, LESS, LESS_EQUAL, GREATER, GREATER_EQUAL);
		group(WHEN_SIGNAL_CHANGED, WHEN_SIGNAL_RISES, WHEN_SIGNAL_FALLS);
		group(RISING_EDGE, FALLING_EDGE);
		group(DISPLAY, DISPLAY_LINES);
		group(STOCK_TOTAL, STOCK_TYPES);
	}

	private static void group(Op... ops) {
		List<Op> modes = List.of(ops);
		for (Op op : modes)
			MODES.put(op, modes);
	}

	static List<Op> choices(Op op) { return MODES.getOrDefault(op, List.of()); }

	static String caption(Op op) {
		if (op.timeUnit() != null)
			return ScratchCanvas.text(op.timeUnit() == TimeUnit.SECONDS
				? "unit.seconds" : "unit.ticks").getString();
		return ScratchCanvas.text("mode." + op.key()).getString();
	}

	static boolean listed(Op op) {
		List<Op> modes = choices(op);
		return modes.isEmpty() || modes.getFirst() == op;
	}

	private ScratchBlockModes() {}
}
