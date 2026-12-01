package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.IntPredicate;

import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;

/** Names follow the actual bindings across runs, independently of the order of blocks in the editor. */
final class ComputerChannelNames {
	private final List<String> names;
	private final Set<String> referenced = new HashSet<>();

	ComputerChannelNames(int capacity) {
		names = new ArrayList<>(Collections.nCopies(capacity, ""));
	}

	void beginProgram() {
		referenced.clear();
	}

	void reference(String name) {
		referenced.add(name);
	}

	void reserveLegacyNumbers() {
		for (int i = 0; i < names.size(); i++)
			reference(Integer.toString(i + 1));
	}

	int find(String name) {
		return name.isEmpty() ? -1 : names.indexOf(name);
	}

	int slotToBind(String name, IntPredicate sameBinding) {
		int existing = find(name);
		if (existing >= 0)
			return existing;
		// A renamed setter can keep its existing hardware slot. Never displace an unrelated binding.
		for (int i = 0; i < names.size(); i++)
			if (!names.get(i).isEmpty() && !referenced.contains(names.get(i)) && sameBinding.test(i))
				return i;
		for (int i = 0; i < names.size(); i++)
			if (names.get(i).isEmpty() && name.equals(Integer.toString(i + 1)))
				return i;
		return names.indexOf("");
	}

	boolean set(int slot, String name) {
		return !names.set(slot, name).equals(name);
	}

	List<String> snapshot() {
		return List.copyOf(names);
	}

	ListTag save() {
		ListTag tag = new ListTag();
		for (String name : names)
			tag.add(StringTag.valueOf(name));
		return tag;
	}

	void load(ListTag tag, int boundSlots) {
		for (int i = 0; i < names.size(); i++) {
			String name = tag.getString(i);
			if ((boundSlots & (1 << i)) == 0)
				name = "";
			else if (name.isBlank() || name.length() > ComputerRuntime.MAX_VALUE_LENGTH)
				name = Integer.toString(i + 1);
			names.set(i, name);
		}
	}
}
