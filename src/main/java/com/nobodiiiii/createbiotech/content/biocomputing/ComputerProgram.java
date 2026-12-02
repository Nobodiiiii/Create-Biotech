package com.nobodiiiii.createbiotech.content.biocomputing;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.*;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

/** The executable scripts and disconnected blocks in a computer's workspace. */
public record ComputerProgram(List<Block> commands, Map<Integer, CanvasPosition> declarationPositions,
	List<DetachedStack> detachedStacks, List<DetachedValue> detachedValues) {

	static final int FORMAT_VERSION = 6;
	public static final int MAX_BLOCKS = 128;
	public static final int MAX_DEPTH = 10;
	public static final int MAX_LITERAL_LENGTH = 48;
	public static final int MAX_COLLECTION_ROWS = 8;
	private static final String DEFAULT_NUMBER = "0";
	public static final ComputerProgram EMPTY = new ComputerProgram(List.of(), Map.of(), List.of(), List.of());

	public record CanvasPosition(int x, int y) {}

	public record DetachedStack(CanvasPosition position, List<Block> commands) {
		public DetachedStack {
			Objects.requireNonNull(position);
			commands = List.copyOf(commands);
			if (commands.isEmpty())
				throw new IllegalArgumentException("A detached stack requires a command");
			for (Block block : commands) {
				requireCommand(block);
				if (block.op().isDeclaration())
					throw new IllegalArgumentException("Declarations have their own script roots");
			}
		}
	}

	public record DetachedValue(CanvasPosition position, Input value) {
		public DetachedValue {
			Objects.requireNonNull(position);
			Objects.requireNonNull(value);
			if (value == EmptyInput.INSTANCE || value instanceof Block block && block.op().shape() == Shape.COMMAND)
				throw new IllegalArgumentException("A detached value requires a literal or reporter");
		}
	}

	public ComputerProgram {
		commands = List.copyOf(commands);
		declarationPositions = Map.copyOf(declarationPositions);
		detachedStacks = List.copyOf(detachedStacks);
		detachedValues = List.copyOf(detachedValues);
		if (detachedValues.size() > MAX_BLOCKS)
			throw new IllegalArgumentException("Too many detached values");
		for (int index : declarationPositions.keySet())
			if (index < 0 || index >= commands.size() || !commands.get(index).op().isDeclaration())
				throw new IllegalArgumentException("Only root declarations have canvas positions");
		int remaining = MAX_BLOCKS;
		for (Block command : commands) {
			requireCommand(command);
			remaining = count(command, 1, remaining);
		}
		for (DetachedStack stack : detachedStacks)
			for (Block command : stack.commands())
				remaining = count(command, 1, remaining);
		for (DetachedValue value : detachedValues) {
			if (value.value() instanceof Block reporter)
				remaining = count(reporter, 1, remaining);
			else if (value.value() instanceof Literal literal && literal.type() == DataType.ITEM) {
				if (remaining == 0)
					throw new IllegalArgumentException("Computer program exceeds its block limit");
				remaining--;
			}
		}
	}

	Set<UUID> stockFrequencies() {
		Set<UUID> frequencies = new HashSet<>();
		collectStockFrequencies(commands, frequencies);
		for (DetachedStack stack : detachedStacks)
			collectStockFrequencies(stack.commands(), frequencies);
		for (DetachedValue value : detachedValues)
			collectStockLink(value.value(), frequencies);
		return frequencies;
	}

	private static void collectStockFrequencies(List<Block> commands, Set<UUID> frequencies) {
		for (Block block : commands) {
			if (block.op() == Op.SET_STOCK_FREQUENCY)
				collectStockLink(block.inputs().get(1), frequencies);
			for (List<Block> body : block.bodies())
				collectStockFrequencies(body, frequencies);
		}
	}

	private static void collectStockLink(Input input, Set<UUID> frequencies) {
		if (input instanceof Literal link && link.type() == DataType.STOCK_LINK && !link.text().isEmpty())
			frequencies.add(UUID.fromString(link.text()));
	}

	public boolean hasEmptyInputs() {
		return commands.stream().anyMatch(Block::hasEmptyInputs);
	}

	@Nullable
	public Op firstUnavailable(ComputerLibrary library) {
		Block block = firstUnavailableBlock(library);
		return block == null ? null : block.op();
	}

	@Nullable
	public Block firstUnavailableBlock(ComputerLibrary library) {
		return library == ALL ? null : firstUnavailable(commands, library);
	}

	@Nullable
	private static Block firstUnavailable(List<Block> stack, ComputerLibrary library) {
		for (Block block : stack) {
			Block unavailable = block.firstUnavailable(library);
			if (unavailable != null)
				return unavailable;
		}
		return null;
	}

	/** Assigns pre-order indices in saved program order for execution and editor diagnostics. */
	public Map<Block, Integer> indexBlocks() {
		Map<Block, Integer> indices = new IdentityHashMap<>();
		int next = 0;
		for (Block command : commands)
			next = indexBlock(command, indices, next);
		return indices;
	}

	private static int indexBlock(Block block, Map<Block, Integer> indices, int next) {
		indices.put(block, next++);
		for (Input input : block.inputs())
			if (input instanceof Block reporter)
				next = indexBlock(reporter, indices, next);
		for (List<Block> body : block.bodies())
			for (Block command : body)
				next = indexBlock(command, indices, next);
		return next;
	}

	private static int count(Block block, int depth, int remaining) {
		if (depth > MAX_DEPTH || remaining <= 0)
			throw new IllegalArgumentException("Computer program exceeds its block or nesting limit");
		if (depth > 1 && block.op().isDeclaration())
			throw new IllegalArgumentException("Declarations belong at the top level");
		remaining--;
		for (Input input : block.inputs()) {
			if (input instanceof Block reporter)
				remaining = count(reporter, depth + 1, remaining);
			else if (input instanceof Literal literal && literal.type() == DataType.ITEM) {
				if (depth >= MAX_DEPTH || remaining <= 0)
					throw new IllegalArgumentException("Computer program exceeds its block or nesting limit");
				remaining--;
			}
		}
		for (List<Block> body : block.bodies())
			for (Block command : body)
				remaining = count(command, depth + 1, remaining);
		return remaining;
	}

	private static void requireCommand(Block block) {
		if (block.op().shape() != Shape.COMMAND)
			throw new IllegalArgumentException("A script body requires command blocks");
	}

	public sealed interface Input permits Block, Literal, EmptyInput {}

	public enum EmptyInput implements Input { INSTANCE }

	public record Literal(String text, DataType type) implements Input {
		public Literal {
			if (text == null || type == null || text.length() > type.maxLength() || !type.isValid(text))
				throw new IllegalArgumentException("Computer literal is invalid or too long");
		}
	}

	public record Block(Op op, List<Input> inputs, List<List<Block>> bodies) implements Input {
		public Block {
			if (op == null)
				throw new IllegalArgumentException("Computer block op cannot be null");
			bodies = bodies.stream().map(List::copyOf).toList();
			if (!op.acceptsInputCount(inputs.size()) || bodies.size() != op.bodyCount())
				throw new IllegalArgumentException("Incorrect inputs or bodies for " + op);
			for (int i = 0; i < inputs.size(); i++) {
				Input input = inputs.get(i);
				if (input == EmptyInput.INSTANCE)
					continue;
				Socket socket = op.slot(i).socket();
				boolean channelName = input instanceof Literal name && name.type() == DataType.CHANNEL_NAME;
				if ((socket == Socket.CHANNEL) != channelName)
					throw new IllegalArgumentException("A channel reference requires a selected name");
				if ((socket == Socket.FIXED_NAME || socket == Socket.CHANNEL_LABEL || socket == Socket.VARIABLE_NAME
					|| op == Op.DEFINE_PROCEDURE || op == Op.ON_BROADCAST || op == Op.CALL_PROCEDURE || op == Op.BROADCAST)
					&& !(input instanceof Literal))
					throw new IllegalArgumentException("A declaration or variable name requires a literal");
				boolean stockLinkSlot = socket == Socket.STOCK_LINK;
				boolean sampledLink = input instanceof Literal literal && literal.type() == DataType.STOCK_LINK;
				if (stockLinkSlot != sampledLink)
					throw new IllegalArgumentException("A stock frequency requires a sampled Stock Link");
				if (input instanceof Literal label && op.slot(i).storesAsText(label.type())) {
					inputs = new ArrayList<>(inputs);
					inputs.set(i, new Literal(label.text(), DataType.TEXT));
				}
				if (input instanceof Block reporter && reporter.op().shape() == Shape.COMMAND)
					throw new IllegalArgumentException("A value slot requires a value for " + op);
			}
			inputs = List.copyOf(inputs);
			for (List<Block> body : bodies)
				body.forEach(ComputerProgram::requireCommand);
		}

		private boolean hasEmptyInputs() {
			for (int i = 0; i < inputs.size(); i++) {
				Input input = inputs.get(i);
				if (input == EmptyInput.INSTANCE || (input instanceof Block reporter && reporter.hasEmptyInputs()))
					return true;
				if (input instanceof Literal literal && (op.slot(i).socket() == Socket.CHANNEL_LABEL || literal.type() == DataType.CHANNEL_NAME)
					&& literal.text().isBlank())
					return true;
			}
			return bodies.stream().flatMap(List::stream).anyMatch(Block::hasEmptyInputs);
		}

		@Nullable
		private Block firstUnavailable(ComputerLibrary library) {
			if (!library.allows(op))
				return this;
			for (Input input : inputs) {
				if (input instanceof Block reporter) {
					Block unavailable = reporter.firstUnavailable(library);
					if (unavailable != null)
						return unavailable;
				}
			}
			for (List<Block> body : bodies) {
				Block unavailable = ComputerProgram.firstUnavailable(body, library);
				if (unavailable != null)
					return unavailable;
			}
			return null;
		}
	}

	public enum Category { FLOW, DATA, OPERATORS, TEXT, COLLECTIONS, REDSTONE, DISPLAY, LOGISTICS }

	public enum Shape { COMMAND, REPORTER, BOOLEAN }

	public enum DataType {
		NUMBER(DEFAULT_NUMBER), TEXT(""), BOOLEAN("false"), ITEM(""), STOCK_LINK(""), CHANNEL_NAME("");

		private final String initial;
		private final String key;

		DataType(String initial) {
			this.initial = initial;
			key = name().toLowerCase(Locale.ROOT);
		}

		public String initial() { return initial; }
		public String key() { return key; }

		public int maxLength() {
			return this == NUMBER || this == BOOLEAN ? MAX_LITERAL_LENGTH : ComputerRuntime.MAX_VALUE_LENGTH;
		}

		public boolean isValid(String text) {
			return switch (this) {
				case NUMBER -> !text.isEmpty() && isNumber(text);
				case BOOLEAN -> text.equals("true") || text.equals("false");
				case TEXT, ITEM, CHANNEL_NAME -> true;
				case STOCK_LINK -> {
					if (text.isEmpty())
						yield true; // An untuned Stock Link clears the slot.
					try {
						yield UUID.fromString(text).toString().equals(text);
					} catch (IllegalArgumentException invalid) {
						yield false;
					}
				}
			};
		}

		static DataType byKey(String key) {
			DataType type = valueOf(key.toUpperCase(Locale.ROOT));
			if (!type.key.equals(key))
				throw new IllegalArgumentException("Unknown computer data type");
			return type;
		}

		private static boolean isNumber(String text) {
			return Double.isFinite(ComputerValue.Scalar.parseNumber(text, false));
		}
	}

	/** Supplies editor defaults and hints for a value slot. */
	public enum Socket {
		VALUE, CONDITION, VARIABLE_NAME, FIXED_NAME, CHANNEL, CHANNEL_LABEL, SLOT, STOCK_LINK, LIST, MAP, LIST_REFERENCE, MAP_REFERENCE, LIST_TARGET, MAP_TARGET;

		@Nullable
		public Op defaultStructure() {
			return switch (this) {
				case LIST -> Op.LIST;
				case MAP -> Op.MAP;
				case SLOT, LIST_REFERENCE, MAP_REFERENCE, LIST_TARGET, MAP_TARGET -> Op.VARIABLE;
				default -> null;
			};
		}
	}

	public record Slot(Socket socket, @Nullable String initial, DataType dataType) {
		public boolean storesAsText(DataType type) {
			return socket == Socket.CHANNEL_LABEL && (type == DataType.ITEM || type == DataType.BOOLEAN);
		}

		public boolean isFixedName() {
			return socket == Socket.FIXED_NAME;
		}
	}

	public enum Op {
		DEFINE_PROCEDURE(Category.FLOW, 1, empty()),
		CALL_PROCEDURE(Category.FLOW, 0, empty()),
		ON_BROADCAST(TIMING, Category.FLOW, 1, empty()),
		BROADCAST(TIMING, Category.FLOW, 0, empty()),
		IF(Category.FLOW, 1, condition()),
		IF_ELSE(Category.FLOW, 2, condition()),
		REPEAT(TIMING, Category.FLOW, 1, value("10"), value("1")),
		FOREVER(Category.FLOW, 1, value("1")),
		REPEAT_UNTIL(TIMING, Category.FLOW, 1, condition(), value("1")),
		STOP(Category.FLOW, 0),
		WAIT(Category.FLOW, 0, value("1")),
		WAIT_TICKS(Category.FLOW, 0, value("1")),
		RANDOM_WAIT(RANDOMNESS, Category.FLOW, 0, value("1"), value("5")),
		WAIT_UNTIL(TIMING, Category.FLOW, 0, condition()),
		WAIT_STABLE(TIMING, Category.FLOW, 0, condition(), value("1")),
		COOLDOWN(TIMING, Category.FLOW, 1, value("1")),
		TIMER(TIMING, Category.FLOW, Shape.REPORTER),
		RESET_TIMER(TIMING, Category.FLOW, 0),

		DEFINE_VARIABLE(Category.DATA, 0, fixedName(), value("0")),
		VARIABLE(Category.DATA, Shape.REPORTER, fixedName()),
		SET(Category.DATA, 0, variable(), value("0")),
		CHANGE(Category.DATA, 0, variable(), value("1")),
		TOGGLE(SIGNAL, Category.DATA, 0, variable()),
		LATCH(SIGNAL, Category.DATA, 0, variable(), condition()),
		TO_TEXT(Category.DATA, Shape.REPORTER, empty()),
		TO_NUMBER(Category.DATA, Shape.REPORTER, value("0")),
		TO_BOOLEAN(Category.DATA, Shape.BOOLEAN, condition()),
		TO_ITEM(Category.DATA, Shape.REPORTER, empty()),
		TO_LIST(Category.DATA, Shape.REPORTER, empty()),
		TO_MAP(Category.DATA, Shape.REPORTER, empty()),

		ADD(Category.OPERATORS, Shape.REPORTER, value("0"), value("0")),
		SUBTRACT(Category.OPERATORS, Shape.REPORTER, value("0"), value("0")),
		MULTIPLY(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("1")),
		DIVIDE(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("1")),
		MOD(MATH, Category.OPERATORS, Shape.REPORTER, empty(DataType.NUMBER), empty(DataType.NUMBER)),
		ROUND(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		FLOOR(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		CEIL(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		ABS(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		MIN(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("1")),
		MAX(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("1")),
		CLAMP(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("0"), value("15")),
		MAP_RANGE(MATH, Category.OPERATORS, Shape.REPORTER, value("0"), value("0"), value("100"), value("0"), value("15")),
		POWER(MATH, Category.OPERATORS, Shape.REPORTER, empty(DataType.NUMBER), empty(DataType.NUMBER)),
		SQRT(MATH, Category.OPERATORS, Shape.REPORTER, empty(DataType.NUMBER)),
		SIN(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		COS(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),
		TAN(MATH, Category.OPERATORS, Shape.REPORTER, value("0")),

		EQUALS(Category.OPERATORS, Shape.BOOLEAN, value("0"), value("0")),
		LESS(Category.OPERATORS, Shape.BOOLEAN, value("0"), value("1")),
		GREATER(Category.OPERATORS, Shape.BOOLEAN, value("1"), value("0")),
		AND(SIGNAL, Category.OPERATORS, Shape.BOOLEAN, condition(), condition()),
		OR(SIGNAL, Category.OPERATORS, Shape.BOOLEAN, condition(), condition()),
		NOT(Category.OPERATORS, Shape.BOOLEAN, condition()),
		XOR(SIGNAL, Category.OPERATORS, Shape.BOOLEAN, condition(), condition()),

		RANDOM(RANDOMNESS, Category.OPERATORS, Shape.REPORTER, value("1"), value("10")),
		CHANCE(RANDOMNESS, Category.OPERATORS, Shape.BOOLEAN, value("50")),
		PICK_TEXT(RANDOMNESS, Category.OPERATORS, Shape.REPORTER, empty(), value(",")),
		PICK_LIST(RANDOMNESS, Category.OPERATORS, Shape.REPORTER, empty()),
		SEED_RANDOM(RANDOMNESS, Category.OPERATORS, 0, value("0")),

		JOIN(TEXT, Category.TEXT, Shape.REPORTER, empty(), empty()),
		LENGTH(TEXT, Category.TEXT, Shape.REPORTER, empty()),
		TEXT_EQUALS(Category.TEXT, Shape.BOOLEAN, empty(), empty()),
		CONTAINS(TEXT, Category.TEXT, Shape.BOOLEAN, empty(), empty()),
		SUBSTRING(TEXT, Category.TEXT, Shape.REPORTER, empty(), value("1"), value("3")),
		REPLACE_TEXT(TEXT, Category.TEXT, Shape.REPORTER, empty(), empty(), empty()),
		SPLIT_TEXT(TEXT, Category.TEXT, 0, empty(), value(","), listTarget()),
		PARSE_NUMBER(TEXT, Category.TEXT, Shape.REPORTER, value("0")),
		FORMAT_NUMBER(TEXT, Category.TEXT, Shape.REPORTER, value("0"), value("2")),
		PROGRESS_BAR(TEXT, Category.TEXT, Shape.REPORTER, value("0"), value("100"), value("10")),

		LIST(Category.COLLECTIONS, Shape.REPORTER, empty()),
		LIST_GET(TEXT, Category.COLLECTIONS, Shape.REPORTER, listReference(), value("1")),
		LIST_ADD(TEXT, Category.COLLECTIONS, 0, listTarget(), empty()),
		LIST_SET(TEXT, Category.COLLECTIONS, 0, listTarget(), value("1"), empty()),
		LIST_REMOVE(TEXT, Category.COLLECTIONS, 0, listTarget(), value("1")),
		LIST_LENGTH(TEXT, Category.COLLECTIONS, Shape.REPORTER, listReference()),
		LIST_JOIN(TEXT, Category.COLLECTIONS, Shape.REPORTER, listReference(), value(",")),

		MAP(Category.COLLECTIONS, Shape.REPORTER, empty(), empty()),
		MAP_GET(TEXT, Category.COLLECTIONS, Shape.REPORTER, mapReference(), empty()),
		MAP_SET(TEXT, Category.COLLECTIONS, 0, mapTarget(), empty(), empty()),
		MAP_REMOVE(TEXT, Category.COLLECTIONS, 0, mapTarget(), empty()),
		MAP_HAS(TEXT, Category.COLLECTIONS, Shape.BOOLEAN, mapReference(), empty()),
		MAP_LENGTH(TEXT, Category.COLLECTIONS, Shape.REPORTER, mapReference()),

		WHEN_SIGNAL_CHANGED(TIMING, Category.REDSTONE, 1, channel()),
		HAS_REDSTONE(Category.REDSTONE, Shape.BOOLEAN, channel()),
		READ_REDSTONE(SIGNAL, Category.REDSTONE, Shape.REPORTER, channel()),
		RISING_EDGE(SIGNAL, Category.REDSTONE, Shape.BOOLEAN, channel()),
		FALLING_EDGE(SIGNAL, Category.REDSTONE, Shape.BOOLEAN, channel()),
		SEND_REDSTONE(Category.REDSTONE, 0, channel(), condition()),
		SET_REDSTONE(SIGNAL, Category.REDSTONE, 0, channel(), value("15")),
		PULSE_REDSTONE(SIGNAL, Category.REDSTONE, 0, channel(), value("15"), value("10")),
		PACK_BITS(SIGNAL, Category.REDSTONE, Shape.REPORTER, condition(), condition(), condition(), condition()),
		UNPACK_BIT(SIGNAL, Category.REDSTONE, Shape.BOOLEAN, value("0"), value("1")),
		BIND_FREQUENCY(Category.REDSTONE, 0, channelLabel(), collection(Socket.LIST)),

		WHEN_INPUT_CHANGED(TIMING, Category.DISPLAY, 1, slot()),
		READ_INPUT(Category.DISPLAY, Shape.REPORTER, slot()),
		WHEN_INPUT_PORT_CHANGED(TIMING, Category.DISPLAY, 1, value("1")),
		READ_INPUT_PORT(Category.DISPLAY, Shape.REPORTER, value("1")),
		DISPLAY(Category.DISPLAY, 0, empty()),
		DISPLAY_LINES(Category.DISPLAY, 0, empty()),
		DISPLAY_ITEM_LIST(Category.DISPLAY, 0, collection(Socket.MAP)),
		SET_LINE(TEXT, Category.DISPLAY, 0, slot(), empty()),
		CLEAR_OUTPUT(Category.DISPLAY, 0),
		UPDATE_DISPLAY(Category.DISPLAY, 0),

		SET_STOCK_FREQUENCY(LOGISTICS, Category.LOGISTICS, 0, channelLabel(), new Slot(Socket.STOCK_LINK, null, DataType.STOCK_LINK)),
		STOCK_COUNT(LOGISTICS, Category.LOGISTICS, Shape.REPORTER, collection(Socket.LIST), channel()),
		HAS_STOCK(LOGISTICS, Category.LOGISTICS, Shape.BOOLEAN, collection(Socket.LIST), value("1"), channel()),
		STOCK_TOTAL(LOGISTICS, Category.LOGISTICS, Shape.REPORTER, channel()),
		STOCK_TYPES(LOGISTICS, Category.LOGISTICS, Shape.REPORTER, channel()),
		ORDER_ITEM(LOGISTICS, Category.LOGISTICS, 0, item(), value("1"), empty(), channel()),
		ORDER_BATCH(LOGISTICS, Category.LOGISTICS, 0, collection(Socket.MAP), empty(), channel()),
		LAST_ORDER(LOGISTICS, Category.LOGISTICS, Shape.BOOLEAN);

		private static final Map<String, Op> BY_KEY = buildKeyMap();

		private final ComputerLibrary library;
		private final Category category;
		private final Shape shape;
		private final int bodyCount;
		private final List<Slot> slots;
		private final String key;

		Op(Category category, int bodyCount, Slot... slots) {
			this(CORE, category, Shape.COMMAND, bodyCount, slots);
		}

		Op(Category category, Shape shape, Slot... slots) {
			this(CORE, category, shape, 0, slots);
		}

		Op(ComputerLibrary library, Category category, int bodyCount, Slot... slots) {
			this(library, category, Shape.COMMAND, bodyCount, slots);
		}

		Op(ComputerLibrary library, Category category, Shape shape, Slot... slots) {
			this(library, category, shape, 0, slots);
		}

		Op(ComputerLibrary library, Category category, Shape shape, int bodyCount, Slot... slots) {
			this.library = library;
			this.category = category;
			this.shape = shape;
			this.bodyCount = bodyCount;
			this.slots = List.of(slots);
			this.key = name().toLowerCase(Locale.ROOT);
		}

		public ComputerLibrary library() { return library; }
		public Category category() { return category; }
		public Shape shape() { return shape; }
		public int bodyCount() { return bodyCount; }
		public List<Slot> slots() { return slots; }
		public String key() { return key; }

		public boolean isCollection() {
			return this == LIST || this == MAP;
		}

		public boolean isFrequencyBinding() {
			return this == BIND_FREQUENCY;
		}

		boolean hasStockNetworkInput() {
			return switch (this) {
				case STOCK_COUNT, HAS_STOCK, STOCK_TOTAL, STOCK_TYPES, ORDER_ITEM, ORDER_BATCH -> true;
				default -> false;
			};
		}

		public boolean hasFrequencyInput() {
			return isFrequencyBinding() || category == Category.REDSTONE && !slots.isEmpty() && slots.getFirst().socket() == Socket.CHANNEL;
		}

		public Slot slot(int index) {
			return slots.get(isCollection() ? index % slots.size() : index);
		}

		public int maxInputs() {
			return slots.size() * (isCollection() ? MAX_COLLECTION_ROWS : 1);
		}

		public boolean acceptsInputCount(int count) {
			return isCollection() ? count >= 0 && count <= maxInputs() && count % slots.size() == 0 : count == slots.size();
		}

		public boolean isDeclaration() {
			return switch (this) {
				case DEFINE_VARIABLE, DEFINE_PROCEDURE, WHEN_SIGNAL_CHANGED, WHEN_INPUT_CHANGED, WHEN_INPUT_PORT_CHANGED, ON_BROADCAST -> true;
				default -> false;
			};
		}

		@Nullable
		public static Op byKey(String key) {
			return key == null ? null : BY_KEY.get(key.toLowerCase(Locale.ROOT));
		}

		private static Map<String, Op> buildKeyMap() {
			Map<String, Op> map = new java.util.HashMap<>();
			for (Op op : values())
				map.put(op.key, op);
			return Map.copyOf(map);
		}

		private static Slot value(String initial) {
			return new Slot(Socket.VALUE, initial, DataType.isNumber(initial) ? DataType.NUMBER : DataType.TEXT);
		}
		private static Slot empty() { return empty(DataType.TEXT); }
		private static Slot empty(DataType type) { return new Slot(Socket.VALUE, null, type); }
		private static Slot item() { return empty(DataType.ITEM); }
		private static Slot condition() { return new Slot(Socket.CONDITION, null, DataType.BOOLEAN); }
		private static Slot variable() { return variableName(Socket.VARIABLE_NAME); }
		private static Slot fixedName() { return variableName(Socket.FIXED_NAME); }
		private static Slot channel() { return new Slot(Socket.CHANNEL, null, DataType.CHANNEL_NAME); }
		private static Slot channelLabel() { return new Slot(Socket.CHANNEL_LABEL, "1", DataType.NUMBER); }
		private static Slot slot() { return variableName(Socket.SLOT); }
		private static Slot collection(Socket socket) { return new Slot(socket, null, DataType.TEXT); }
		private static Slot listReference() { return variableName(Socket.LIST_REFERENCE); }
		private static Slot listTarget() { return variableName(Socket.LIST_TARGET); }
		private static Slot mapReference() { return variableName(Socket.MAP_REFERENCE); }
		private static Slot mapTarget() { return variableName(Socket.MAP_TARGET); }
		private static Slot variableName(Socket socket) { return new Slot(socket, null, DataType.TEXT); }
	}
}
