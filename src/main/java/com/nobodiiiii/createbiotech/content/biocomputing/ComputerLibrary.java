package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;

/** Block libraries unlocked by Core (always available) and villager professions (many-to-many). */
public enum ComputerLibrary {
	CORE,
	RANDOMNESS("nitwit"),
	MATH("armorer", "weaponsmith", "toolsmith", "cartographer"),
	TEXT("librarian"),
	COLLECTIONS("librarian", "cartographer"),
	SIGNAL("cleric"),
	TIMING("farmer", "fisherman", "shepherd", "cleric"),
	LOGISTICS("butcher", "leatherworker", "mason", "fletcher");

	private static final String MINECRAFT_NAMESPACE = "minecraft:";
	private static final String LIBRARY_KEY_PREFIX = "create_biotech.biocomputing.scratch.library.";
	private static final String PROVIDERS_KEY = "create_biotech.biocomputing.scratch.library_providers";
	private static final String SEPARATOR_KEY = "create_biotech.biocomputing.scratch.library_separator";
	private static final String VILLAGER_KEY_PREFIX = "entity.minecraft.villager.";

	private final List<String> providers;
	private final String key;
	private final int bit;

	ComputerLibrary(String... providers) {
		this.providers = List.of(providers);
		this.key = name().toLowerCase(Locale.ROOT);
		this.bit = 1 << ordinal();
	}

	public String key() {
		return key;
	}

	public List<String> providers() {
		return providers;
	}

	int bit() {
		return bit;
	}

	public Component label() {
		return Component.translatable(LIBRARY_KEY_PREFIX + key);
	}

	@Nullable
	public MutableComponent providersLabel() {
		if (providers.isEmpty())
			return null;
		MutableComponent list = Component.empty();
		for (int i = 0; i < providers.size(); i++) {
			if (i > 0)
				list.append("/");
			list.append(Component.translatable(VILLAGER_KEY_PREFIX + providers.get(i)));
		}
		return list;
	}

	public Component labelWithProviders() {
		MutableComponent list = providersLabel();
		return list == null ? label() : Component.translatable(PROVIDERS_KEY, label(), list);
	}

	static LibrarySet forProfession(String id) {
		if (id == null || !id.startsWith(MINECRAFT_NAMESPACE))
			return LibrarySet.CORE;
		String profession = id.substring(MINECRAFT_NAMESPACE.length());
		int mask = CORE.bit;
		for (ComputerLibrary library : values())
			if (library.providers.contains(profession))
				mask |= library.bit;
		return new LibrarySet(mask);
	}

	/** Bitmask of unlocked libraries on a computer; always includes {@link #CORE}. */
	public record LibrarySet(int mask) {
		private static final int ALL_MASK = (1 << ComputerLibrary.values().length) - 1;
		public static final LibrarySet CORE = new LibrarySet(ComputerLibrary.CORE.bit);
		public static final LibrarySet ALL = new LibrarySet(ALL_MASK);

		public LibrarySet {
			mask = (mask & ALL_MASK) | ComputerLibrary.CORE.bit;
		}

		public boolean allows(Op op) {
			return contains(op.library());
		}

		public boolean contains(ComputerLibrary library) {
			return (mask & library.bit) != 0;
		}

		public boolean isAll() {
			return mask == ALL_MASK;
		}

		public boolean includesLogistics() {
			return contains(LOGISTICS);
		}

		public Component label() {
			if (isAll())
				return Component.translatable(LIBRARY_KEY_PREFIX + "all");
			MutableComponent joined = null;
			for (ComputerLibrary library : ComputerLibrary.values()) {
				if (library == ComputerLibrary.CORE || !contains(library))
					continue;
				if (joined == null)
					joined = library.label().copy();
				else
					joined.append(Component.translatable(SEPARATOR_KEY)).append(library.label());
			}
			return joined == null ? ComputerLibrary.CORE.label() : joined;
		}
	}
}
