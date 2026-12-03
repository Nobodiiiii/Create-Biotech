package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import net.minecraft.Util;
import net.minecraft.core.HolderSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.DyedItemColor;

public final class ComputerItemReference {

	private ComputerItemReference() {}

	public static String write(ItemStack stack, boolean includeColor) {
		ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		DyedItemColor color = includeColor ? stack.get(DataComponents.DYED_COLOR) : null;
		return color == null ? id.toString() : "%s@%06X".formatted(id, color.rgb() & 0xffffff);
	}

	public static ItemStack read(String text, boolean includeColor) {
		int separator = includeColor ? text.indexOf('@') : -1;
		ResourceLocation id = parseId(separator < 0 ? text : text.substring(0, separator));
		ItemStack stack = id == null ? ItemStack.EMPTY
			: BuiltInRegistries.ITEM.getOptional(id).map(ItemStack::new).orElse(ItemStack.EMPTY);
		if (stack.isEmpty() || separator < 0)
			return stack;
		String rgb = text.substring(separator + 1).strip();
		if (rgb.length() != 6 || !rgb.chars().allMatch(c -> Character.digit(c, 16) >= 0))
			return ItemStack.EMPTY;
		stack.set(DataComponents.DYED_COLOR, new DyedItemColor(Integer.parseInt(rgb, 16), false));
		return stack;
	}

	@Nullable
	static ResourceLocation parseId(String text) {
		return ResourceLocation.tryParse(text.strip().toLowerCase(Locale.ROOT));
	}

	public static Component displayName(String reference) {
		ItemStack item = read(reference, true);
		return item.isEmpty() ? Component.literal(reference) : item.getHoverName();
	}

	@Nullable
	public static TagKey<Item> parseTag(String text, boolean allowBare) {
		String trimmed = text.strip();
		if (trimmed.isEmpty())
			return null;
		boolean prefixed = trimmed.startsWith("#");
		if (!prefixed && !allowBare)
			return null;
		ResourceLocation id = parseId(prefixed ? trimmed.substring(1) : trimmed);
		return id == null ? null : TagKey.create(Registries.ITEM, id);
	}

	public static boolean hasTagEntries(TagKey<Item> tag) {
		return BuiltInRegistries.ITEM.getTag(tag).map(set -> set.size() > 0).orElse(false);
	}

	@Nullable
	public static String resolveExactTag(String text) {
		String trimmed = text.strip();
		if (!trimmed.startsWith("#"))
			return null;
		String body = trimmed.substring(1);
		if (body.indexOf(':') <= 0)
			return null;
		ResourceLocation id = parseId(body);
		if (id == null)
			return null;
		TagKey<Item> tag = TagKey.create(Registries.ITEM, id);
		return hasTagEntries(tag) ? "#" + id : null;
	}

	public static boolean matchesTag(String itemReference, String tagReference) {
		ItemStack stack = read(itemReference, false);
		if (stack.isEmpty())
			return false;
		TagKey<Item> tag = parseTag(tagReference, true);
		return tag != null && stack.is(tag);
	}

	public static ItemStack cyclingTagStack(String tagReference) {
		TagKey<Item> tag = parseTag(tagReference, false);
		if (tag == null)
			return ItemStack.EMPTY;
		HolderSet.Named<Item> entries = BuiltInRegistries.ITEM.getTag(tag).orElse(null);
		if (entries == null || entries.size() == 0)
			return ItemStack.EMPTY;
		int index = (int) Math.floorMod(Util.getMillis() / 1000L, entries.size());
		return new ItemStack(entries.get(index));
	}

	@Nullable
	public static String resolveExactItem(String text, boolean includeColor) {
		String trimmed = text.strip();
		if (trimmed.isEmpty() || trimmed.startsWith("#"))
			return null;
		ItemStack direct = read(trimmed, includeColor);
		if (!direct.isEmpty())
			return write(direct, includeColor);
		Item matched = null;
		for (Item item : BuiltInRegistries.ITEM) {
			if (item == Items.AIR)
				continue;
			if (!item.getDefaultInstance().getHoverName().getString().strip().equalsIgnoreCase(trimmed))
				continue;
			ResourceLocation id = BuiltInRegistries.ITEM.getKey(item);
			if (ResourceLocation.DEFAULT_NAMESPACE.equals(id.getNamespace()))
				return id.toString();
			if (matched == null)
				matched = item;
		}
		return matched == null ? null : BuiltInRegistries.ITEM.getKey(matched).toString();
	}
}
