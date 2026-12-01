package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.ListValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.Scalar;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.MutableComponent;

/** The last complete Display Link transmission to one numbered port. */
record ComputerInputPort(@Nullable BlockPos source, ListValue lines) {
	static final ComputerInputPort EMPTY = new ComputerInputPort(null, new ListValue(List.of()));
	private static final Pattern LINE_BREAK = Pattern.compile("\\r\\n?|\\n");

	static ComputerInputPort receive(BlockPos source, List<MutableComponent> text) {
		List<ComputerValue> lines = new ArrayList<>();
		for (MutableComponent component : text) {
			int remaining = ComputerRuntime.MAX_ENTRIES - lines.size();
			String[] rows = LINE_BREAK.split(component.getString(), remaining + 1);
			for (int i = 0; i < Math.min(rows.length, remaining); i++)
				lines.add(new Scalar(rows[i]));
			if (lines.size() == ComputerRuntime.MAX_ENTRIES)
				break;
		}
		return new ComputerInputPort(source.immutable(), new ListValue(lines));
	}

	CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		if (source != null) {
			tag.putLong("Source", source.asLong());
			ListTag rows = new ListTag();
			for (ComputerValue line : lines.entries())
				rows.add(StringTag.valueOf(line.asText()));
			tag.put("Lines", rows);
		}
		return tag;
	}

	static ComputerInputPort load(CompoundTag tag) {
		if (!tag.contains("Source", Tag.TAG_LONG))
			return EMPTY;
		ListTag rows = tag.getList("Lines", Tag.TAG_STRING);
		List<ComputerValue> lines = new ArrayList<>();
		for (int i = 0; i < Math.min(rows.size(), ComputerRuntime.MAX_ENTRIES); i++)
			lines.add(new Scalar(rows.getString(i)));
		return new ComputerInputPort(BlockPos.of(tag.getLong("Source")), new ListValue(lines));
	}
}
