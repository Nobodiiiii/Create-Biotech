package com.nobodiiiii.createbiotech.content.slimemimic;

import org.jetbrains.annotations.Nullable;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/** Effective resting dimensions in blocks for the chamber's burst check. Older files retain their recorded spans. */
public record GreenprintModelSize(float width, float height, float depth) {
	private static final String KEY = "ModelSize";

	boolean valid() {
		return Float.isFinite(width) && Float.isFinite(height) && Float.isFinite(depth)
			&& width >= 0 && height >= 0 && depth >= 0 && (width > 0 || height > 0 || depth > 0);
	}

	void writeTo(CompoundTag file) {
		if (!valid())
			throw new IllegalArgumentException("Invalid Greenprint model size");
		CompoundTag size = new CompoundTag();
		size.putFloat("Width", width);
		size.putFloat("Height", height);
		size.putFloat("Depth", depth);
		file.put(KEY, size);
	}

	@Nullable
	public static GreenprintModelSize read(@Nullable CompoundTag file) {
		if (file == null || !file.contains(KEY, Tag.TAG_COMPOUND))
			return null;
		CompoundTag size = file.getCompound(KEY);
		if (!size.contains("Width", Tag.TAG_FLOAT) || !size.contains("Height", Tag.TAG_FLOAT)
			|| !size.contains("Depth", Tag.TAG_FLOAT))
			return null;
		var result = new GreenprintModelSize(size.getFloat("Width"), size.getFloat("Height"), size.getFloat("Depth"));
		return result.valid() ? result : null;
	}
}
