package com.nobodiiiii.createbiotech.content.biocomputing;

/** Contiguous ports in physical member order. A creative member owns 64 pages, but counts as one physical machine. */
final class ComputerSlotLayout {
	private final int[] starts;
	private final int[] membersByPage;

	ComputerSlotLayout(int[] units) {
		starts = new int[units.length];
		int pages = 0;
		for (int i = 0; i < units.length; i++) {
			starts[i] = pages * ComputerIO.SLOTS_PER_UNIT;
			pages += units[i];
		}
		membersByPage = new int[pages];
		int page = 0;
		for (int i = 0; i < units.length; i++)
			for (int j = 0; j < units[i]; j++)
				membersByPage[page++] = i;
	}

	int units() { return membersByPage.length; }
	int size() { return units() * ComputerIO.SLOTS_PER_UNIT; }
	int start(int member) { return starts[member]; }
	int member(int slot) { return membersByPage[slot / ComputerIO.SLOTS_PER_UNIT]; }
	int local(int slot) { return slot - starts[member(slot)]; }
}
