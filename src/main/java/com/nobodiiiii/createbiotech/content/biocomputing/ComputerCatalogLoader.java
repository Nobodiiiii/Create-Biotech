package com.nobodiiiii.createbiotech.content.biocomputing;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BiConsumer;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Section;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Hint;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.TimeUnit;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.FileToIdConverter;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.ReloadableServerResources;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.SimplePreparableReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.profiling.ProfilerFiller;

/** Parse and link all three directories together. A bad resource never publishes a partial catalog. */
public final class ComputerCatalogLoader extends SimplePreparableReloadListener<ComputerCatalog> {
	static final int MAX_LIBRARIES = 256;
	static final int MAX_PAYLOAD = 256 * 1024;

	private static final AtomicLong REVISIONS = new AtomicLong();
	// World creation replaces the ResourceManager but keeps the same ReloadableServerResources.
	// Only publish a candidate once the server has adopted that reload, since later listeners can fail.
	private static final Map<ReloadableServerResources, ComputerCatalog> PENDING =
		Collections.synchronizedMap(new WeakHashMap<>());
	private final ReloadableServerResources serverResources;

	public ComputerCatalogLoader(ReloadableServerResources serverResources) {
		this.serverResources = serverResources;
	}

	@Override
	protected ComputerCatalog prepare(ResourceManager manager, ProfilerFiller profiler) {
		JsonObject root = new JsonObject();
		for (String directory : List.of("libraries", "categories", "blocks")) {
			var converter = FileToIdConverter.json("biocomputing/" + directory);
			JsonObject resources = new JsonObject();
			for (var entry : converter.listMatchingResources(manager).entrySet()) {
				try (var reader = entry.getValue().openAsReader()) {
					JsonObject file = JsonParser.parseReader(reader).getAsJsonObject();
					if (GsonHelper.getAsBoolean(file, "enabled", true))
						resources.add(converter.fileToId(entry.getKey()).toString(), file);
				} catch (IOException | RuntimeException exception) {
					throw new IllegalArgumentException("Cannot load " + entry.getKey(), exception);
				}
			}
			root.add(directory, resources);
		}
		return compile(root, REVISIONS.incrementAndGet());
	}

	@Override
	protected void apply(ComputerCatalog catalog, ResourceManager manager, ProfilerFiller profiler) {
		PENDING.put(serverResources, catalog);
	}

	static void activate(MinecraftServer server) {
		var catalog = PENDING.remove(server.getServerResources().managers());
		if (catalog != null)
			ComputerCatalog.publishServer(catalog);
	}

	static ComputerCatalog compile(JsonObject root, long revision) {
		return compile(root, revision, false);
	}

	static ComputerCatalog compileClient(JsonObject root, long revision) {
		return compile(root, revision, true);
	}

	private static ComputerCatalog compile(JsonObject root, long revision, boolean client) {
		Builder builder = new Builder(client);
		read(root, "libraries", MAX_LIBRARIES, builder::library);
		check(builder.libraries.containsKey(ComputerLibrary.CORE), "Missing create_biotech:core library");
		read(root, "categories", 128, builder::category);
		check(!builder.categories.isEmpty(), "At least one computer category is required");
		read(root, "blocks", 2048, builder::block);
		var categories = builder.categories.values().stream()
			.sorted(Comparator.comparingInt(CategoryBuilder::order).thenComparing(CategoryBuilder::id))
			.map(CategoryBuilder::build).toList();
		var libraries = builder.libraries.values().stream()
			.sorted(Comparator.comparingInt(ComputerLibrary::order).thenComparing(ComputerLibrary::id)).toList();
		String payload = client ? "" : root.toString();
		check(payload.length() <= MAX_PAYLOAD, "Biocomputing snapshot exceeds " + MAX_PAYLOAD + " characters");
		return new ComputerCatalog(revision, categories, libraries, builder.blocks, payload);
	}

	private static void read(JsonObject root, String key, int limit, BiConsumer<ResourceLocation, JsonObject> consumer) {
		var values = root.getAsJsonObject(key);
		check(values.size() <= limit, "Too many computer " + key);
		for (var entry : values.entrySet()) {
			try {
				consumer.accept(resource(entry.getKey()), entry.getValue().getAsJsonObject());
			} catch (RuntimeException exception) {
				throw new IllegalArgumentException("Invalid biocomputing/" + key + " entry " + entry.getKey()
					+ ": " + exception.getMessage(), exception);
			}
		}
	}

	private record Placement(int order, ComputerBlockDefinition block) {}

	private record SectionBuilder(String id, int order, Component name, List<DataType> literals, List<Placement> placements) {
		Section build() {
			var sorted = placements.stream().sorted(Comparator.comparingInt(Placement::order)
				.thenComparing(row -> row.block.id())).map(Placement::block).toList();
			return new Section(name, literals, sorted);
		}
	}

	private record CategoryBuilder(ResourceLocation id, int order, Component name, Component shortName, ResourceLocation icon,
		int color, Map<String, SectionBuilder> sections) {
		Category build() {
			return new Category(id, name, shortName, icon, color, sections.values().stream()
				.sorted(Comparator.comparingInt(SectionBuilder::order).thenComparing(SectionBuilder::id))
				.map(SectionBuilder::build).toList());
		}

		void place(JsonObject json, ComputerBlockDefinition block) {
			String section = GsonHelper.getAsString(json, "section", "");
			SectionBuilder group = sections.get(section);
			check(group != null, "Unknown section " + section + " in " + id);
			group.placements.add(new Placement(ComputerCatalogLoader.order(json), block));
		}
	}

	private static final class Builder {
		final Map<ResourceLocation, ComputerLibrary> libraries = new HashMap<>();
		final Map<ResourceLocation, CategoryBuilder> categories = new HashMap<>();
		final Map<ResourceLocation, List<ComputerBlockDefinition>> blocks = new HashMap<>();
		final Map<ResourceLocation, ComputerOperations.Operation> extensions;
		final boolean client;

		Builder(boolean client) {
			this.client = client;
			extensions = client ? Map.of() : ComputerOperations.freeze();
		}

		void library(ResourceLocation id, JsonObject json) {
			List<ResourceLocation> providers = new ArrayList<>();
			for (var element : array(json, "providers", 128))
				providers.add(resource(element.getAsString()));
			libraries.put(id, new ComputerLibrary(id, text(json, "name", Component.literal(id.toString())), order(json), providers));
		}

		void category(ResourceLocation id, JsonObject json) {
			var sections = new HashMap<String, SectionBuilder>();
			sections.put("", new SectionBuilder("", Integer.MIN_VALUE, null, literals(json), new ArrayList<>()));
			for (var element : array(json, "sections", 64)) {
				JsonObject entry = element.getAsJsonObject();
				String key = local(entry);
				var section = new SectionBuilder(key, order(entry), text(entry, "name", null), literals(entry), new ArrayList<>());
				check(sections.putIfAbsent(key, section) == null, "Duplicate section " + key);
			}
			var name = text(json, "name", Component.literal(id.toString()));
			categories.put(id, new CategoryBuilder(id, order(json), name, text(json, "short_name", name),
				resource(GsonHelper.getAsString(json, "icon", "minecraft:paper")), color(json, 0xff627d8e), sections));
		}

		void block(ResourceLocation id, JsonObject json) {
			CategoryBuilder primary = categoryOf(json);
			var libraryId = resource(GsonHelper.getAsString(json, "library", ComputerLibrary.CORE.toString()));
			ComputerLibrary library = libraries.get(libraryId);
			check(library != null, "Unknown library " + libraryId);
			JsonArray modes = array(json, "modes", 32);
			List<ComputerBlockDefinition> definitions = new ArrayList<>();
			var keys = new HashSet<String>();
			if (modes.isEmpty())
				definitions.add(variant(id, json, new JsonObject(), "", primary, library));
			for (var element : modes) {
				JsonObject mode = element.getAsJsonObject();
				String key = local(mode);
				check(keys.add(key), "Duplicate mode " + key);
				ComputerBlockDefinition next = variant(id, json, mode, key, primary, library);
				if (!definitions.isEmpty()) {
					var first = definitions.getFirst();
					check(first.slots().equals(next.slots()) && first.shape() == next.shape() && first.result() == next.result()
						&& first.bodyCount() == next.bodyCount() && first.isDeclaration() == next.isDeclaration()
						&& first.op().hasVariableInputs() == next.op().hasVariableInputs()
						&& (!first.op().hasVariableInputs() || first.op() == next.op())
						&& nameOnly(first.op()) == nameOnly(next.op()), "Incompatible mode " + key);
				}
				definitions.add(next);
			}
			blocks.put(id, List.copyOf(definitions));
			primary.place(json, definitions.getFirst());
			var placed = new HashSet<ResourceLocation>();
			placed.add(primary.id);
			for (var element : array(json, "also_in", 32)) {
				JsonObject extra = element.getAsJsonObject();
				var category = categoryOf(extra);
				check(placed.add(category.id), "Duplicate category " + category.id);
				category.place(extra, definitions.getFirst());
			}
		}

		private static boolean nameOnly(Op op) {
			return op == Op.CALL_PROCEDURE || op == Op.DEFINE_PROCEDURE;
		}

		private CategoryBuilder categoryOf(JsonObject json) {
			ResourceLocation id = resource(GsonHelper.getAsString(json, "category"));
			var category = categories.get(id);
			check(category != null, "Unknown category " + id);
			return category;
		}

		private ComputerBlockDefinition variant(ResourceLocation id, JsonObject json, JsonObject mode, String key,
			CategoryBuilder category, ComputerLibrary library) {
			var operation = resource(GsonHelper.getAsString(mode.has("operation") ? mode : json, "operation"));
			ComputerOperations.Operation extension = extensions.get(operation);
			Op op = operation.getNamespace().equals("create_biotech") ? nativeOperation(operation) : Op.EXTENSION;
			if (op == Op.EXTENSION && !client)
				check(extension != null, "Unregistered Java operation " + operation);
			if (op.hasStockNetworkInput() || op == Op.SET_STOCK_FREQUENCY)
				check(libraries.containsKey(ComputerLibrary.LOGISTICS), "Stock access requires create_biotech:logistics");
			Map<String, String> parameters = new LinkedHashMap<>();
			readParameters(json, parameters);
			readParameters(mode, parameters);
			TimeUnit unit = null;
			if (op.timed()) {
				check(parameters.containsKey("unit"), "Timed operations need parameters.unit");
				unit = enumValue(TimeUnit.class, parameters.get("unit"));
			}
			if (op != Op.EXTENSION)
				check(parameters.size() == (op.timed() ? 1 : 0), "Unsupported parameters for " + operation);

			var shape = enumValue(Shape.class, GsonHelper.getAsString(json, "shape", op.shape().name()));
			var result = enumValue(Hint.class, GsonHelper.getAsString(json, "result", shape == Shape.BOOLEAN ? "boolean" : "any"));
			var inputs = array(json, "inputs", ComputerOperations.MAX_INPUTS);
			if (extension != null) {
				var type = extension.result();
				Shape expected = type == null ? Shape.COMMAND : type == ComputerOperations.Type.BOOLEAN ? Shape.BOOLEAN : Shape.REPORTER;
				check(shape == expected && inputs.size() == extension.inputs().size(), "Wrong shape or arity for " + operation);
				if (type != null) {
					Hint expectedHint = Hint.valueOf(type.name());
					check(!json.has("result") || result == expectedHint, "Incorrect extension result");
					result = expectedHint;
					// Sync inferred hints too. Clients never need to load a server-only addon handler.
					json.addProperty("result", result.name().toLowerCase(Locale.ROOT));
				}
			} else if (op == Op.EXPRESSION) {
				check(shape != Shape.COMMAND, "An expression must return a value");
			} else if (op != Op.EXTENSION) {
				check(shape == op.shape() && inputs.size() == op.sockets().size(), "Wrong shape or arity for " + operation);
			}
			check(shape != Shape.BOOLEAN || result == Hint.BOOLEAN, "Expected a boolean result");
			check(shape != Shape.COMMAND || result == Hint.ANY, "Commands have no result");
			check(result != Hint.STOCK_LINK, "Only sampled links can supply stock frequencies");
			List<Slot> slots = new ArrayList<>();
			HashSet<String> slotIds = new HashSet<>();
			for (int index = 0; index < inputs.size(); index++) {
				var input = inputs.get(index).getAsJsonObject();
				Socket socket = op == Op.EXPRESSION || op == Op.EXTENSION ? Socket.VALUE : op.sockets().get(index);
				Slot slot = slot(input, socket, index);
				check(slotIds.add(slot.id()), "Duplicate input " + slot.id());
				if (extension != null)
					check(slot.dataType().name().equals(extension.inputs().get(index).name()), "Wrong input type " + slot.id());
				slots.add(slot);
			}
			var expression = op == Op.EXPRESSION
				? ComputerExpression.compile(mode.has("expression") ? mode.get("expression") : json.get("expression"), slots, shape) : null;
			Component name = text(json, "name", null);
			Component label = text(json, "label", name == null ? Component.literal(id.toString()) : name);
			if (name == null)
				name = label;
			return new ComputerBlockDefinition(new Saved(id, key, shape, op.isDeclaration()), op, operation, library, slots,
				op.bodyCount(), result, name, label, text(mode, "caption", Component.literal(key)), color(json, category.color),
				GsonHelper.getAsBoolean(json, "compact", false), unit, expression, extension, parameters);
		}
	}

	private static Slot slot(JsonObject json, Socket expected, int index) {
		String id = json.has("id") ? local(json) : "arg" + (index + 1);
		var socket = enumValue(Socket.class, GsonHelper.getAsString(json, "socket", expected.name()));
		check(socket == expected, "Input " + id + " requires socket " + expected);
		DataType type = enumValue(DataType.class, GsonHelper.getAsString(json, "type", "text"));
		check((type == DataType.CHANNEL_NAME) == socket.isChannel()
			&& (type == DataType.STOCK_LINK) == (socket == Socket.STOCK_LINK)
			&& (socket != Socket.ORDER_RESULT || type == DataType.TEXT)
			&& (socket != Socket.CONDITION || type == DataType.BOOLEAN), "Invalid data type for " + socket);
		String initial = null;
		if (json.has("default")) {
			check(json.get("default").isJsonPrimitive() && socket != Socket.STOCK_LINK
				&& socket.defaultStructure() == null, "Unsupported default for " + socket);
			initial = json.get("default").getAsString();
			new ComputerProgram.Literal(initial, type);
		}
		if (socket == Socket.ORDER_RESULT)
			check(initial != null && ComputerIO.OrderResult.keys().contains(initial), "An order status requires a valid default");
		Hint hint = switch (socket) {
			case REDSTONE_CHANNEL, STOCK_NETWORK, ORDER_RESULT -> Hint.TEXT;
			case STOCK_LINK -> Hint.STOCK_LINK;
			case CONDITION -> Hint.BOOLEAN;
			case LIST, LIST_REFERENCE, LIST_TARGET, STOCK_ITEMS -> Hint.LIST;
			case MAP, MAP_REFERENCE, MAP_TARGET, ORDER_ITEMS -> Hint.MAP;
			case VARIABLE_NAME, FIXED_NAME, CHANNEL_LABEL -> Hint.ANY;
			case VALUE -> enumValue(Hint.class, GsonHelper.getAsString(json, "hint", type.name()));
		};
		check((hint == Hint.STOCK_LINK) == (socket == Socket.STOCK_LINK), "Invalid stock link hint");
		return new Slot(id, socket, initial, type, hint);
	}

	static Op nativeOperation(ResourceLocation id) {
		var op = id.getNamespace().equals("create_biotech") ? Op.byKey(id.getPath()) : null;
		check(op != null && op != Op.EXTENSION && op != Op.MISSING, "Unknown operation " + id);
		return op;
	}

	private static void readParameters(JsonObject json, Map<String, String> map) {
		if (!json.has("parameters"))
			return;
		for (var entry : json.getAsJsonObject("parameters").entrySet()) {
			check(ComputerBlockDefinition.LOCAL_ID.matcher(entry.getKey()).matches()
				&& entry.getValue().isJsonPrimitive() && entry.getValue().getAsString().length() <= 128, "Invalid parameter");
			map.put(entry.getKey(), entry.getValue().getAsString());
		}
		check(map.size() <= 32, "Too many parameters");
	}

	private static List<DataType> literals(JsonObject json) {
		List<DataType> types = new ArrayList<>();
		for (var element : array(json, "literals", 5)) {
			DataType type = DataType.byKey(element.getAsString());
			check(type != DataType.CHANNEL_NAME && type != DataType.STOCK_LINK && !types.contains(type), "Invalid literal " + type);
			types.add(type);
		}
		return List.copyOf(types);
	}

	private static Component text(JsonObject json, String key, Component fallback) {
		if (!json.has(key))
			return fallback;
		JsonElement value = json.get(key);
		boolean translate = value.isJsonObject() && value.getAsJsonObject().has("translate");
		String content = value.isJsonPrimitive() ? GsonHelper.getAsString(json, key)
			: GsonHelper.getAsString(value.getAsJsonObject(), translate ? "translate" : "text");
		check(content.length() <= 512, "Text too long for " + key);
		return translate ? Component.translatable(content) : Component.literal(content);
	}

	static ResourceLocation resource(String key) {
		check(key.indexOf(':') > 0 && key.length() <= ComputerBlockDefinition.MAX_ID && !key.endsWith(":"), "Invalid ID " + key);
		var id = ResourceLocation.tryParse(key);
		check(id != null, "Invalid ID " + key);
		return id;
	}

	private static String local(JsonObject json) {
		String key = GsonHelper.getAsString(json, "id");
		check(ComputerBlockDefinition.LOCAL_ID.matcher(key).matches(), "Invalid local ID " + key);
		return key;
	}

	private static int color(JsonObject json, int fallback) {
		if (!json.has("color"))
			return fallback;
		String value = GsonHelper.getAsString(json, "color");
		check(value.matches("#[0-9a-fA-F]{6}"), "Expected #RRGGBB");
		return 0xff000000 | Integer.parseInt(value.substring(1), 16);
	}

	private static int order(JsonObject json) {
		return json.has("order") ? json.get("order").getAsBigDecimal().intValueExact() : 0;
	}

	private static <T extends Enum<T>> T enumValue(Class<T> type, String name) {
		return Enum.valueOf(type, name.toUpperCase(Locale.ROOT));
	}

	private static JsonArray array(JsonObject json, String key, int limit) {
		var array = json.has(key) ? json.getAsJsonArray(key) : new JsonArray();
		check(array.size() <= limit, "Too many " + key);
		return array;
	}

	static void check(boolean valid, String message) {
		if (!valid)
			throw new IllegalArgumentException(message);
	}
}
