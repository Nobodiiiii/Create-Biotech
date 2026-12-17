package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Immutable, separately published server and client snapshots, including pre-sorted palette rows. */
public final class ComputerCatalog {
	public record Category(ResourceLocation id, Component name, Component shortName, ResourceLocation icon,
		int color, List<Section> sections) {}

	public record Section(@Nullable Component name, List<DataType> literals, List<ComputerBlockDefinition> blocks) {}

	static final Saved STARTUP = new Saved(id("flow/startup"), "", Shape.COMMAND, true);
	static final ComputerCatalog EMPTY = new ComputerCatalog(0,
		List.of(new Category(id("flow"), Component.empty(), Component.empty(), ResourceLocation.withDefaultNamespace("paper"),
			0xffac8750, List.of())),
		List.of(new ComputerLibrary(id("core"), Component.translatable("create_biotech.biocomputing.scratch.library.core"), 0, List.of())),
		Map.of(), "");
	private static volatile ComputerCatalog server = EMPTY;
	private static volatile ComputerCatalog client = EMPTY;

	private final long revision;
	private final List<Category> categories;
	private final List<ComputerLibrary> libraries;
	private final Map<ResourceLocation, ComputerLibrary> byLibrary;
	private final Map<ResourceLocation, LibrarySet> byProfession;
	private final Map<ResourceLocation, List<ComputerBlockDefinition>> blocks;
	private final Map<Saved, ComputerBlockDefinition> modes;
	private final Map<Op, ComputerBlockDefinition> structures;
	final String payload;

	ComputerCatalog(long revision, List<Category> categories, List<ComputerLibrary> libraries,
		Map<ResourceLocation, List<ComputerBlockDefinition>> blocks, String payload) {
		this.revision = revision;
		this.categories = List.copyOf(categories);
		this.libraries = List.copyOf(libraries);
		this.blocks = Map.copyOf(blocks);
		this.payload = payload;
		Map<ResourceLocation, ComputerLibrary> lookup = new HashMap<>();
		Map<ResourceLocation, Set<ResourceLocation>> unlocked = new HashMap<>();
		for (ComputerLibrary library : libraries) {
			lookup.put(library.id(), library);
			for (ResourceLocation provider : library.providers())
				unlocked.computeIfAbsent(provider, key -> new HashSet<>()).add(library.id());
		}
		byLibrary = Map.copyOf(lookup);
		Map<ResourceLocation, LibrarySet> index = new HashMap<>();
		unlocked.forEach((key, ids) -> index.put(key, new LibrarySet(false, ids)));
		byProfession = Map.copyOf(index);
		Map<Saved, ComputerBlockDefinition> variants = new HashMap<>();
		Map<Op, ComputerBlockDefinition> collections = new HashMap<>();
		for (var group : blocks.values())
			for (var block : group) {
				variants.put(block.saved(), block);
				if (block.op().isCollection())
					collections.merge(block.op(), block, ComputerCatalog::preferredStructure);
			}
		modes = Map.copyOf(variants);
		structures = Map.copyOf(collections);
	}

	private static ComputerBlockDefinition preferredStructure(ComputerBlockDefinition a, ComputerBlockDefinition b) {
		ResourceLocation canonical = id("collections/" + a.op().key());
		if (a.id().equals(canonical) || b.id().equals(canonical))
			return a.id().equals(canonical) ? a : b;
		return a.id().compareTo(b.id()) <= 0 ? a : b;
	}

	public static ResourceLocation id(String path) { return ResourceLocation.fromNamespaceAndPath("create_biotech", path); }
	public static ComputerCatalog server() { return server; }
	public static ComputerCatalog client() { return client; }
	static void publishServer(ComputerCatalog catalog) { server = catalog; }
	static void publishClient(ComputerCatalog catalog) { client = catalog; }

	Block startup(List<Block> body) {
		return bind(STARTUP, List.of(), List.of(body));
	}

	ComputerProgram initialProgram() {
		Block hat = startup(List.of());
		return hat.op() == Op.STARTUP ? new ComputerProgram(List.of(hat), Map.of(), List.of(), List.of()) : ComputerProgram.EMPTY;
	}

	public long revision() { return revision; }
	public List<Category> categories() { return categories; }
	public List<ComputerLibrary> libraries() { return libraries; }
	public ComputerLibrary library(ResourceLocation id) { return byLibrary.get(id); }

	public LibrarySet forProfession(String profession) {
		ResourceLocation id = ResourceLocation.tryParse(profession);
		return id == null ? LibrarySet.CORE_ONLY : byProfession.getOrDefault(id, LibrarySet.CORE_ONLY);
	}

	public List<ComputerBlockDefinition> choices(ComputerBlockDefinition block) {
		if (block.missing() || block.saved().mode().isEmpty())
			return List.of();
		return blocks.getOrDefault(block.id(), List.of());
	}

	@Nullable public ComputerBlockDefinition structure(Op op) { return structures.get(op); }

	/** Existing interpreter frames may continue through presentation-only changes. */
	boolean sameExecution(ComputerBlockDefinition previous) {
		var next = modes.get(previous.saved());
		return next != null && next.operationId().equals(previous.operationId()) && next.parameters().equals(previous.parameters())
			&& (previous.expression() == null || previous.expression().sameCode(next.expression())
				&& previous.slots().stream().map(ComputerProgram.Slot::id).toList()
					.equals(next.slots().stream().map(ComputerProgram.Slot::id).toList()));
	}

	/** Missing or changed signatures keep their original tree and can resolve on the next reload. */
	Block bind(Saved saved, List<Input> inputs, List<List<Block>> bodies) {
		ComputerBlockDefinition definition = modes.get(saved);
		if (definition != null && definition.fits(inputs.size(), bodies.size())) {
			try {
				return new Block(definition, inputs, bodies);
			} catch (IllegalArgumentException incompatible) {
				// A pack can change the socket contract under an existing ID.
			}
		}
		return new Block(ComputerBlockDefinition.missing(saved, inputs.size(), bodies.size(), library(ComputerLibrary.CORE)), inputs, bodies);
	}
}
