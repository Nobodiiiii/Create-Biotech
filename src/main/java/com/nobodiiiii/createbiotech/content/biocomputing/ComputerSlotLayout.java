package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Arrays;
import java.util.List;
import java.util.function.ToIntFunction;

/** Prefix offsets for one kind of I/O in physical member order. All configured widths are positive. */
final class ComputerSlotLayout {
	private final int[] starts;
	private final int size;

	ComputerSlotLayout(List<ComputerCapacity> capacities, ToIntFunction<ComputerCapacity> width) {
		starts = new int[capacities.size()];
		int next = 0;
		for (int i = 0; i < capacities.size(); i++) {
			starts[i] = next;
			next += width.applyAsInt(capacities.get(i));
		}
		size = next;
	}

	int size() { return size; }
	int start(int member) { return starts[member]; }

	int member(int slot) {
		if (starts.length == 1)
			return 0;
		int match = Arrays.binarySearch(starts, slot);
		return match >= 0 ? match : -match - 2;
	}

	int local(int slot) { return slot - starts[member(slot)]; }
}
