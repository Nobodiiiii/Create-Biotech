package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntPredicate;

import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

/** Names follow the actual bindings across runs, independently of the order of blocks in the editor. */
final class ComputerChannelNames {
	private final List<Bank> banks;
	private final ComputerSlotLayout layout;
	private final Map<String, Integer> slots = new HashMap<>();
	private final Set<String> referenced = new HashSet<>();

	ComputerChannelNames(ComputerSlotLayout layout, List<Bank> banks) {
		this.banks = banks;
		this.layout = layout;
		for (int i = 0; i < size(); i++)
			if (!get(i).isEmpty())
				slots.putIfAbsent(get(i), i);
	}

	int size() {
		return layout.size();
	}

	private String get(int slot) {
		return banks.get(layout.member(slot)).names.get(layout.local(slot));
	}

	void beginProgram() {
		referenced.clear();
	}

	void reference(String name) {
		referenced.add(name);
	}

	int find(String name) {
		return slots.getOrDefault(name, -1);
	}

	int slotToBind(String name, IntPredicate sameBinding) {
		int existing = find(name);
		if (existing >= 0)
			return existing;
		// A renamed setter can keep its existing hardware slot. Never displace an unrelated binding.
		int available = -1;
		for (int i = 0; i < size(); i++) {
			String current = get(i);
			if (!current.isEmpty() && !referenced.contains(current) && sameBinding.test(i))
				return i;
			// Two joined machines can have the same name. Only the first is addressable.
			if (available < 0 && find(current) != i)
				available = i;
		}
		return available;
	}

	void set(int slot, String name) {
		Bank bank = banks.get(layout.member(slot));
		String previous = bank.names.set(layout.local(slot), name);
		if (previous.equals(name))
			return;
		if (slots.remove(previous, slot)) {
			for (int i = slot + 1; i < size(); i++)
				if (previous.equals(get(i))) {
					slots.put(previous, i);
					break;
				}
		}
		if (!name.isEmpty())
			slots.put(name, slot);
		bank.changed.run();
	}

	List<String> snapshot() {
		return banks.stream().flatMap(bank -> bank.names.stream()).toList();
	}

	/** Persist names alongside the physical bindings on each machine, independent of network order. */
	static final class Bank {
		private final List<String> names;
		private final Runnable changed;

		Bank(int capacity, Runnable changed) {
			names = new ArrayList<>(Collections.nCopies(capacity, ""));
			this.changed = changed;
		}

		ListTag save() {
			ListTag tag = new ListTag();
			int end = names.size();
			while (end > 0 && names.get(end - 1).isEmpty())
				end--;
			for (int i = 0; i < end; i++)
				tag.add(StringTag.valueOf(names.get(i)));
			return tag;
		}

		boolean hasName(int slot) {
			return !names.get(slot).isEmpty();
		}

		void load(ListTag tag) {
			Set<String> seen = new HashSet<>();
			for (int i = 0; i < names.size(); i++) {
				String name = tag.getString(i).strip();
				if (name.length() > ComputerRuntime.MAX_VALUE_LENGTH || !seen.add(name))
					name = "";
				names.set(i, name);
			}
		}

		void retainBound(IntPredicate bound) {
			for (int i = 0; i < names.size(); i++)
				if (!bound.test(i))
					names.set(i, "");
		}
	}
}
