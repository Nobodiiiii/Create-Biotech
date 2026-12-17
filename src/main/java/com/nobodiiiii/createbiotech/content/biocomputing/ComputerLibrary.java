package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.HashSet;
import java.util.List;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;

/** A named library can be provided by any number of vanilla or modded villager professions. */
public record ComputerLibrary(ResourceLocation id, Component label, int order, List<ResourceLocation> providers) {
	public static final ResourceLocation CORE = ResourceLocation.fromNamespaceAndPath("create_biotech", "core");
	public static final ResourceLocation LOGISTICS = ResourceLocation.fromNamespaceAndPath("create_biotech", "logistics");
	private static final String PREFIX = "create_biotech.biocomputing.scratch.";

	public ComputerLibrary {
		providers = List.copyOf(providers);
	}

	public static MutableComponent professionLabel(ResourceLocation profession) {
		String name = profession.getNamespace().equals("minecraft") ? profession.getPath()
			: profession.getNamespace() + "." + profession.getPath();
		return Component.translatableWithFallback("entity.minecraft.villager." + name, name);
	}

	@Nullable
	public MutableComponent providersLabel() {
		if (providers.isEmpty())
			return null;
		MutableComponent list = Component.empty();
		for (ResourceLocation provider : providers) {
			if (!list.getSiblings().isEmpty())
				list.append("/");
			list.append(professionLabel(provider));
		}
		return list;
	}

	public Component labelWithProviders() {
		MutableComponent list = providersLabel();
		return list == null ? label : Component.translatable(PREFIX + "library_providers", label, list);
	}

	public record LibrarySet(boolean all, Set<ResourceLocation> ids) {
		public static final LibrarySet CORE_ONLY = new LibrarySet(false, Set.of());
		public static final LibrarySet ALL = new LibrarySet(true, Set.of());

		public LibrarySet {
			ids = Set.copyOf(ids);
		}

		static LibrarySet union(List<LibrarySet> members) {
			if (members.size() == 1)
				return members.getFirst();
			Set<ResourceLocation> combined = new HashSet<>();
			for (LibrarySet member : members) {
				if (member.all)
					return ALL;
				combined.addAll(member.ids);
			}
			return combined.isEmpty() ? CORE_ONLY : new LibrarySet(false, combined);
		}

		public boolean allows(ComputerBlockDefinition block) {
			return !block.missing() && contains(block.library().id())
				&& (!block.requiresStockAccess() || includesLogistics());
		}

		public boolean contains(ResourceLocation library) {
			return all || CORE.equals(library) || ids.contains(library);
		}

		public boolean includesLogistics() { return contains(LOGISTICS); }

		public Component label(ComputerCatalog catalog) {
			if (all)
				return Component.translatable(PREFIX + "library.all");
			MutableComponent joined = null;
			for (ComputerLibrary library : catalog.libraries()) {
				if (library.id.equals(CORE) || !contains(library.id))
					continue;
				if (joined == null)
					joined = library.label.copy();
				else
					joined.append(Component.translatable(PREFIX + "library_separator")).append(library.label);
			}
			return joined == null ? catalog.library(CORE).label() : joined;
		}
	}
}
