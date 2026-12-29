package com.nobodiiiii.createbiotech.content.biocomputing;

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

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;

/** The executable scripts and disconnected blocks in a computer's workspace. */
public record ComputerProgram(List<Block> commands, Map<Integer, CanvasPosition> declarationPositions,
	List<DetachedStack> detachedStacks, List<DetachedValue> detachedValues) {

	static final int FORMAT_VERSION = 7;

	// Storage and packet readers accept a full workspace independently of the current network.
	public static final int MAX_BLOCKS = 8192;
	public static final int MAX_TREE_NODES = 65536 + 1; // Include the free startup hat.
	public static final int MAX_DETACHED_VALUES = 4096;
	public static final int MAX_DEPTH = 32;
	public static final int MAX_LITERAL_LENGTH = 48;
	public static final int MAX_COLLECTION_ROWS = 64;
	public static final int MAX_FUNCTION_PARAMETERS = 16;
	private static final String DEFAULT_NUMBER = "0";
	public static final ComputerProgram EMPTY = new ComputerProgram(List.of(), Map.of(), List.of(), List.of());

	public record CanvasPosition(int x, int y) {}

	public record DetachedStack(CanvasPosition position, List<Block> commands) {
		public DetachedStack {
			Objects.requireNonNull(position);
			commands = List.copyOf(commands);
			if (commands.isEmpty())
				throw new IllegalArgumentException("A detached stack requires a command");
			for (Block block : commands)
				requireCommand(block);
		}
	}

	public record DetachedValue(CanvasPosition position, Input value) {
		public DetachedValue {
			Objects.requireNonNull(position);
			Objects.requireNonNull(value);
			if (value == EmptyInput.INSTANCE || value instanceof Block block && block.definition().shape() == Shape.COMMAND)
				throw new IllegalArgumentException("A detached value requires a literal or reporter");
		}
	}

	public ComputerProgram {
		commands = List.copyOf(commands);
		declarationPositions = Map.copyOf(declarationPositions);
		detachedStacks = List.copyOf(detachedStacks);
		detachedValues = List.copyOf(detachedValues);
		if (detachedValues.size() > MAX_DETACHED_VALUES)
			throw new IllegalArgumentException("Too many detached values");
		for (int index : declarationPositions.keySet())
			if (index < 0 || index >= commands.size())
				throw new IllegalArgumentException("Only root declarations have canvas positions");
		validateBounds(commands, detachedStacks, detachedValues);
	}

	public boolean fits(int blockLimit) {
		return countStepBlocks(commands, detachedStacks) <= blockLimit;
	}

	/** Empty startup hats alone should not let a fresh computer start or replace a group's program. */
	boolean hasCommands() {
		return commands.stream().anyMatch(block -> block.op() != Op.STARTUP || !block.bodies().getFirst().isEmpty());
	}

	// The first startup hat is free. Additional hats cost one step each.
	private static int startupAllowance(List<Block> commands) {
		return commands.stream().anyMatch(block -> block.definition().isStartupHat()) ? 1 : 0;
	}

	private static void validateBounds(List<Block> commands, List<DetachedStack> detachedStacks, List<DetachedValue> detachedValues) {
		int[] budget = { MAX_BLOCKS + startupAllowance(commands), MAX_TREE_NODES };
		for (Block command : commands) {
			if (!command.definition().isDeclaration())
				throw new IllegalArgumentException("Executable stacks require a declaration");
			measure(command, command.definition().isStartupHat() ? 0 : 1, budget);
		}
		for (DetachedStack stack : detachedStacks)
			for (Block command : stack.commands())
				measure(command, 1, budget);
		for (DetachedValue value : detachedValues)
			if (value.value() instanceof Block reporter)
				measure(reporter, 1, budget);
	}

	private static int countStepBlocks(List<Block> commands, List<DetachedStack> detachedStacks) {
		int steps = -startupAllowance(commands);
		for (Block command : commands)
			steps += countSteps(command);
		for (DetachedStack stack : detachedStacks)
			for (Block command : stack.commands())
				steps += countSteps(command);
		return steps;
	}

	private static int countSteps(Block block) {
		if (block.definition().shape() != Shape.COMMAND)
			return 0;
		int steps = block.definition().blockCost(block.inputs().size());
		for (List<Block> body : block.bodies())
			for (Block command : body)
				steps += countSteps(command);
		return steps;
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
		for (Block block : commands)
			collectStockLink(block, frequencies);
	}

	private static void collectStockLink(Input input, Set<UUID> frequencies) {
		if (input instanceof Literal link && link.type() == DataType.STOCK_LINK && !link.text().isEmpty())
			frequencies.add(UUID.fromString(link.text()));
		if (input instanceof Block block) {
			for (Input child : block.inputs())
				collectStockLink(child, frequencies);
			for (List<Block> body : block.bodies())
				collectStockFrequencies(body, frequencies);
		}
	}

	/** Resolve a previous revision without throwing away detached elements or canvas positions. */
	public ComputerProgram rebind(ComputerCatalog catalog) {
		if (commands.isEmpty() && detachedStacks.isEmpty() && detachedValues.isEmpty())
			return EMPTY;
		return new ComputerProgram(rebind(commands, catalog), declarationPositions,
			detachedStacks.stream().map(stack -> new DetachedStack(stack.position(), rebind(stack.commands(), catalog))).toList(),
			detachedValues.stream().map(value -> new DetachedValue(value.position(), rebind(value.value(), catalog))).toList());
	}

	private static List<Block> rebind(List<Block> commands, ComputerCatalog catalog) {
		return commands.stream().map(block -> (Block) rebind(block, catalog)).toList();
	}

	private static Input rebind(Input input, ComputerCatalog catalog) {
		if (!(input instanceof Block block))
			return input;
		return catalog.bind(block.definition.saved(), block.inputs.stream().map(value -> rebind(value, catalog)).toList(),
			block.bodies.stream().map(body -> rebind(body, catalog)).toList());
	}

	public boolean hasEmptyInputs() {
		return commands.stream().anyMatch(Block::hasEmptyInputs);
	}

	/** A related definition may be outlined without adding a second stop to the error navigator. */
	public record PlacementIssue(Block block, Problem problem, int input, boolean highlightOnly) {
		PlacementIssue(Block block, Problem problem) { this(block, problem, -1, false); }
		PlacementIssue(Block block, Problem problem, int input) { this(block, problem, input, false); }

		static PlacementIssue highlight(Block block, Problem problem) {
			return new PlacementIssue(block, problem, -1, true);
		}
	}

	/** Only attached scripts affect execution. Detached blocks are checked by the editor. */
	public List<PlacementIssue> placementIssues() {
		return ComputerPlacementValidation.find(commands);
	}

	/** A run checks all attached scripts against the current machine or group's quotas. */
	public List<PlacementIssue> runIssues(ComputerCapacity capacity) {
		return runIssues(capacity, ComputerLibrary.LibrarySet.ALL);
	}

	public List<PlacementIssue> runIssues(ComputerCapacity capacity, ComputerLibrary.LibrarySet libraries) {
		return ComputerRunValidation.find(commands, capacity, libraries);
	}

	@Nullable
	public ComputerBlockDefinition firstUnavailable(ComputerLibrary.LibrarySet libraries) {
		Block block = firstUnavailableBlock(libraries);
		return block == null ? null : block.definition();
	}

	@Nullable
	public Block firstUnavailableBlock(ComputerLibrary.LibrarySet libraries) {
		return firstUnavailableBlock(libraries, false);
	}

	@Nullable
	public Block firstUnavailableBlock(ComputerLibrary.LibrarySet libraries, boolean allowMissing) {
		return firstUnavailable(commands, libraries, allowMissing);
	}

	@Nullable
	private static Block firstUnavailable(List<Block> stack, ComputerLibrary.LibrarySet libraries, boolean allowMissing) {
		for (Block block : stack) {
			Block unavailable = block.firstUnavailable(libraries, allowMissing);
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

	private static void measure(Block block, int depth, int[] budget) {
		budget[0] -= block.definition().blockCost(block.inputs().size());
		budget[1]--;
		if (depth > MAX_DEPTH || budget[0] < 0 || budget[1] < 0)
			throw new IllegalArgumentException("Computer program exceeds its block or nesting limit");
		for (Input input : block.inputs())
			if (input instanceof Block reporter)
				measure(reporter, depth + 1, budget);
		for (List<Block> body : block.bodies())
			for (Block command : body)
				measure(command, depth + 1, budget);
	}

	private static void requireCommand(Block block) {
		if (block.definition().shape() != Shape.COMMAND)
			throw new IllegalArgumentException("A script body requires command blocks");
		if (block.definition().isDeclaration())
			throw new IllegalArgumentException("Declarations belong at the top level");
	}

	public sealed interface Input permits Block, Literal, EmptyInput {}

	public enum EmptyInput implements Input { INSTANCE }

	public record Literal(String text, DataType type) implements Input {
		public Literal {
			if (text == null || type == null || text.length() > type.maxLength() || !type.isValid(text))
				throw new IllegalArgumentException("Computer literal is invalid or too long");
		}
	}

	public record Block(ComputerBlockDefinition definition, List<Input> inputs, List<List<Block>> bodies) implements Input {
		public Op op() { return definition.op(); }

		public Block {
			Objects.requireNonNull(definition);
			Op op = definition.op();
			bodies = bodies.stream().map(List::copyOf).toList();
			if (!definition.fits(inputs.size(), bodies.size()) || inputs.size() > MAX_BLOCKS || bodies.size() > MAX_BLOCKS + 1
				|| definition.shape() != Shape.COMMAND && !bodies.isEmpty())
				throw new IllegalArgumentException("Incorrect inputs or bodies for " + definition.id());
			for (int i = 0; i < inputs.size(); i++) {
				Input input = inputs.get(i);
				if (input instanceof Block reporter && reporter.definition().shape() == Shape.COMMAND)
					throw new IllegalArgumentException("A value slot requires a value for " + op);
				if (definition.missing())
					continue;
				Socket socket = definition.slot(i).socket();
				if (socket == Socket.ORDER_RESULT && !(input instanceof Literal result && result.type() == DataType.TEXT
					&& OrderResult.keys().contains(result.text())))
					throw new IllegalArgumentException("An order result requires a selected status");
				if (input == EmptyInput.INSTANCE)
					continue;
				boolean channelName = input instanceof Literal name && name.type() == DataType.CHANNEL_NAME;
				if (socket.isChannel() != channelName)
					throw new IllegalArgumentException("A channel reference requires a selected name");
				if ((socket == Socket.FIXED_NAME || socket == Socket.CHANNEL_LABEL || socket == Socket.VARIABLE_NAME)
					&& !(input instanceof Literal))
					throw new IllegalArgumentException("A declaration or variable name requires a literal");
				boolean stockLinkSlot = socket == Socket.STOCK_LINK;
				boolean sampledLink = input instanceof Literal literal && literal.type() == DataType.STOCK_LINK;
				if (stockLinkSlot != sampledLink)
					throw new IllegalArgumentException("A stock frequency requires a sampled Stock Link");
				if (input instanceof Literal label && definition.slot(i).storesAsText(label.type())) {
					inputs = new ArrayList<>(inputs);
					inputs.set(i, new Literal(label.text(), DataType.TEXT));
				}
			}
			inputs = List.copyOf(inputs);
			for (List<Block> body : bodies)
				body.forEach(ComputerProgram::requireCommand);
		}

		boolean unfilled(int i) {
			Input input = inputs.get(i);
			return input == EmptyInput.INSTANCE || input instanceof Literal literal && literal.text().isBlank()
				&& (definition.slot(i).socket() == Socket.CHANNEL_LABEL || literal.type() == DataType.CHANNEL_NAME);
		}

		private boolean hasEmptyInputs() {
			for (int i = 0; i < inputs.size(); i++) {
				Input input = inputs.get(i);
				if (unfilled(i) || input instanceof Block reporter && reporter.hasEmptyInputs())
					return true;
			}
			return bodies.stream().flatMap(List::stream).anyMatch(Block::hasEmptyInputs);
		}

		@Nullable
		private Block firstUnavailable(ComputerLibrary.LibrarySet libraries, boolean allowMissing) {
			if (!libraries.allows(definition) && !(allowMissing && definition.missing()))
				return this;
			for (Input input : inputs) {
				if (input instanceof Block reporter) {
					Block unavailable = reporter.firstUnavailable(libraries, allowMissing);
					if (unavailable != null)
						return unavailable;
				}
			}
			for (List<Block> body : bodies) {
				Block unavailable = ComputerProgram.firstUnavailable(body, libraries, allowMissing);
				if (unavailable != null)
					return unavailable;
			}
			return null;
		}
	}

	public enum Hint { ANY, NUMBER, TEXT, BOOLEAN, ITEM, ITEM_TAG, STOCK_LINK, LIST, MAP }

	public enum Shape { COMMAND, REPORTER, BOOLEAN }

	public enum DataType {
		NUMBER(DEFAULT_NUMBER), TEXT(""), BOOLEAN("false"), ITEM(""), ITEM_TAG(""), STOCK_LINK(""), CHANNEL_NAME("");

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
				case TEXT, ITEM, ITEM_TAG, CHANNEL_NAME -> true;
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
		VALUE, CONDITION, VARIABLE_NAME, FIXED_NAME, REDSTONE_CHANNEL, STOCK_NETWORK, CHANNEL_LABEL, STOCK_LINK, LIST, MAP,
		LIST_REFERENCE, MAP_REFERENCE, LIST_TARGET, MAP_TARGET, ORDER_RESULT, STOCK_ITEMS, ORDER_ITEMS;

		@Nullable
		public Op defaultStructure() {
			return switch (this) {
				case LIST, STOCK_ITEMS -> Op.LIST;
				case MAP, ORDER_ITEMS -> Op.MAP;
				default -> null;
			};
		}

		public boolean isChannel() {
			return this == REDSTONE_CHANNEL || this == STOCK_NETWORK;
		}

		public boolean isItemCollection() {
			return this == STOCK_ITEMS || this == ORDER_ITEMS;
		}
	}

	public record Slot(String id, Socket socket, @Nullable String initial, DataType dataType, Hint hint) {
		public boolean storesAsText(DataType type) {
			return socket == Socket.CHANNEL_LABEL && (type == DataType.ITEM || type == DataType.ITEM_TAG || type == DataType.BOOLEAN);
		}

		public boolean isFixedName() {
			return socket == Socket.FIXED_NAME;
		}
	}

	public enum TimeUnit {
		SECONDS, TICKS;

		int duration(double value) {
			return this == SECONDS ? Math.clamp((long) Math.ceil(value * 20), 1, Integer.MAX_VALUE)
				: Math.clamp(Math.round(value), 1, Integer.MAX_VALUE);
		}

		double elapsed(long ticks) { return this == SECONDS ? ticks / 20.0 : ticks; }
	}

	/** Native execution signatures. The catalog supplies the palette, modes, defaults and unlock rules. */
	public enum Op {
		STARTUP(1),
		WAIT(0, Socket.VALUE),
		WAIT_UNTIL(0, Socket.CONDITION),
		WAIT_STABLE(0, Socket.CONDITION, Socket.VALUE),
		IF(1, Socket.CONDITION),
		IF_ELSE(2, Socket.CONDITION),
		EVERY(1, Socket.VALUE),
		FOREVER(1, Socket.VALUE),
		REPEAT(1, Socket.VALUE, Socket.VALUE),
		REPEAT_UNTIL(1, Socket.CONDITION, Socket.VALUE),
		FOR_EACH(1, Socket.VALUE),
		ITERATION_KEY(Shape.REPORTER),
		ITERATION_VALUE(Shape.REPORTER),
		BREAK_LOOP(0),
		STOP(0),
		COOLDOWN(1, Socket.VALUE),
		TIMER(Shape.REPORTER),
		RESET_TIMER(0),
		DEFINE_PROCEDURE(1, Socket.FIXED_NAME, Socket.FIXED_NAME),
		CALL_PROCEDURE(0, Socket.FIXED_NAME, Socket.VALUE),
		DEFINE_FUNCTION(1, Socket.FIXED_NAME, Socket.FIXED_NAME),
		CALL_FUNCTION(Shape.REPORTER, Socket.FIXED_NAME, Socket.VALUE),
		FUNCTION_PARAMETER(Shape.REPORTER, Socket.FIXED_NAME),
		RETURN(0, Socket.VALUE),
		ON_BROADCAST(1, Socket.FIXED_NAME),
		BROADCAST(0, Socket.CHANNEL_LABEL),

		DEFINE_VARIABLE(0, Socket.FIXED_NAME, Socket.VALUE),
		VARIABLE(Shape.REPORTER, Socket.FIXED_NAME),
		SET(0, Socket.VARIABLE_NAME, Socket.VALUE),
		CHANGE(0, Socket.VARIABLE_NAME, Socket.VALUE),
		TOGGLE(0, Socket.VARIABLE_NAME),
		TO_NUMBER(Shape.REPORTER, Socket.VALUE),
		TO_TEXT(Shape.REPORTER, Socket.VALUE),
		TO_BOOLEAN(Shape.BOOLEAN, Socket.VALUE),
		TO_ITEM(Shape.REPORTER, Socket.VALUE),
		ITEM_HAS_TAG(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		TO_LIST(Shape.REPORTER, Socket.VALUE),
		TO_MAP(Shape.REPORTER, Socket.VALUE),

		ADD(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		SUBTRACT(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		MULTIPLY(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		DIVIDE(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		MOD(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		ROUND(Shape.REPORTER, Socket.VALUE),
		FLOOR(Shape.REPORTER, Socket.VALUE),
		CEIL(Shape.REPORTER, Socket.VALUE),
		ABS(Shape.REPORTER, Socket.VALUE),
		MIN(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		MAX(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		CLAMP(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		MAP_RANGE(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		POWER(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		SQRT(Shape.REPORTER, Socket.VALUE),
		SIN(Shape.REPORTER, Socket.VALUE),
		COS(Shape.REPORTER, Socket.VALUE),
		TAN(Shape.REPORTER, Socket.VALUE),
		PI(Shape.REPORTER),
		E(Shape.REPORTER),
		LERP(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		LERP_ANGLE(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		LN(Shape.REPORTER, Socket.VALUE),
		LOG10(Shape.REPORTER, Socket.VALUE),
		LOG2(Shape.REPORTER, Socket.VALUE),
		EXP(Shape.REPORTER, Socket.VALUE),
		LOG(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		ASIN(Shape.REPORTER, Socket.VALUE),
		ACOS(Shape.REPORTER, Socket.VALUE),
		ATAN(Shape.REPORTER, Socket.VALUE),
		ATAN2(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		TO_RADIANS(Shape.REPORTER, Socket.VALUE),
		TO_DEGREES(Shape.REPORTER, Socket.VALUE),

		EQUALS(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		NOT_EQUALS(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		LESS(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		LESS_EQUAL(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		GREATER(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		GREATER_EQUAL(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		AND(Shape.BOOLEAN, Socket.CONDITION, Socket.CONDITION),
		OR(Shape.BOOLEAN, Socket.CONDITION, Socket.CONDITION),
		NOT(Shape.BOOLEAN, Socket.CONDITION),
		XOR(Shape.BOOLEAN, Socket.CONDITION, Socket.CONDITION),

		RANDOM(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		CHANCE(Shape.BOOLEAN, Socket.VALUE),
		PICK_LIST(Shape.REPORTER, Socket.VALUE),
		PICK_TEXT(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		SEED_RANDOM(0, Socket.VALUE),

		JOIN(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		FORMAT_NUMBER(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		PROGRESS_BAR(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		LENGTH(Shape.REPORTER, Socket.VALUE),
		TEXT_EQUALS(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		CONTAINS(Shape.BOOLEAN, Socket.VALUE, Socket.VALUE),
		SUBSTRING(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		REPLACE_TEXT(Shape.REPORTER, Socket.VALUE, Socket.VALUE, Socket.VALUE),
		SPLIT_LIST(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		PARSE_NUMBER(Shape.REPORTER, Socket.VALUE),

		LIST(Shape.REPORTER, Socket.VALUE),
		LIST_LENGTH(Shape.REPORTER, Socket.LIST_REFERENCE),
		LIST_GET(Shape.REPORTER, Socket.LIST_REFERENCE, Socket.VALUE),
		LIST_ADD(0, Socket.LIST_TARGET, Socket.VALUE),
		LIST_SET(0, Socket.LIST_TARGET, Socket.VALUE, Socket.VALUE),
		LIST_REMOVE(0, Socket.LIST_TARGET, Socket.VALUE),
		LIST_JOIN(Shape.REPORTER, Socket.LIST_REFERENCE, Socket.VALUE),

		MAP(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		MAP_LENGTH(Shape.REPORTER, Socket.MAP_REFERENCE),
		MAP_HAS(Shape.BOOLEAN, Socket.MAP_REFERENCE, Socket.VALUE),
		MAP_GET(Shape.REPORTER, Socket.MAP_REFERENCE, Socket.VALUE),
		MAP_SET(0, Socket.MAP_TARGET, Socket.VALUE, Socket.VALUE),
		MAP_REMOVE(0, Socket.MAP_TARGET, Socket.VALUE),

		DEFINE_FREQUENCY(0, Socket.CHANNEL_LABEL, Socket.LIST),
		BIND_FREQUENCY(0, Socket.CHANNEL_LABEL, Socket.LIST),
		WHEN_SIGNAL_CHANGED(1, Socket.REDSTONE_CHANNEL),
		WHEN_SIGNAL_RISES(1, Socket.REDSTONE_CHANNEL),
		WHEN_SIGNAL_FALLS(1, Socket.REDSTONE_CHANNEL),
		HAS_REDSTONE(Shape.BOOLEAN, Socket.REDSTONE_CHANNEL),
		READ_REDSTONE(Shape.REPORTER, Socket.REDSTONE_CHANNEL),
		RISING_EDGE(Shape.BOOLEAN, Socket.REDSTONE_CHANNEL),
		FALLING_EDGE(Shape.BOOLEAN, Socket.REDSTONE_CHANNEL),
		SEND_REDSTONE(0, Socket.REDSTONE_CHANNEL, Socket.CONDITION),
		SET_REDSTONE(0, Socket.REDSTONE_CHANNEL, Socket.VALUE),
		PULSE_REDSTONE(0, Socket.REDSTONE_CHANNEL, Socket.VALUE, Socket.VALUE),

		SET_LINE(0, Socket.VALUE, Socket.VALUE),
		DISPLAY(0, Socket.VALUE),
		DISPLAY_LINES(0, Socket.VALUE),
		DISPLAY_ITEM_LIST(0, Socket.ORDER_ITEMS),
		CLEAR_OUTPUT(0),
		UPDATE_DISPLAY(0),
		WHEN_INPUT_PORT_CHANGED(1, Socket.VALUE),
		READ_INPUT_LINE(Shape.REPORTER, Socket.VALUE, Socket.VALUE),
		READ_INPUT_PORT(Shape.REPORTER, Socket.VALUE),

		SET_STOCK_FREQUENCY(0, Socket.CHANNEL_LABEL, Socket.STOCK_LINK),
		HAS_STOCK(Shape.BOOLEAN, Socket.STOCK_ITEMS, Socket.VALUE, Socket.STOCK_NETWORK),
		STOCK_COUNT(Shape.REPORTER, Socket.STOCK_ITEMS, Socket.STOCK_NETWORK),
		STOCK_DETAILS(Shape.REPORTER, Socket.STOCK_ITEMS, Socket.STOCK_NETWORK),
		STOCK_TOTAL(Shape.REPORTER, Socket.STOCK_NETWORK),
		STOCK_TYPES(Shape.REPORTER, Socket.STOCK_NETWORK),
		ORDER_ITEM(0, Socket.VALUE, Socket.VALUE, Socket.VALUE, Socket.STOCK_NETWORK),
		ORDER_BATCH(0, Socket.ORDER_ITEMS, Socket.VALUE, Socket.STOCK_NETWORK),
		LAST_ORDER(Shape.BOOLEAN),
		ORDER_RESULT_IS(Shape.BOOLEAN, Socket.ORDER_RESULT),
		ORDER_RESULT(Shape.REPORTER),

		EXPRESSION(Shape.REPORTER), EXTENSION(Shape.REPORTER), MISSING(Shape.REPORTER),

		// Synthesized by the joint palette only. Cannot be requested by a computer data pack.
		JOINT_ACTION(0), JOINT_INPUT(Shape.REPORTER);

		private static final Map<String, Op> BY_KEY = buildKeyMap();

		private final Shape shape;
		private final int bodyCount;
		private final List<Socket> sockets;
		private final String key;

		Op(int bodies, Socket... sockets) { this(Shape.COMMAND, bodies, sockets); }
		Op(Shape shape, Socket... sockets) { this(shape, 0, sockets); }

		Op(Shape shape, int bodies, Socket... sockets) {
			this.shape = shape;
			this.bodyCount = bodies;
			this.sockets = List.of(sockets);
			key = name().toLowerCase(Locale.ROOT);
		}

		public Shape shape() { return shape; }
		public List<Socket> sockets() { return sockets; }
		public int bodyCount() { return bodyCount; }
		public boolean timed() {
			return switch (this) {
				case WAIT, WAIT_STABLE, EVERY, FOREVER, REPEAT, REPEAT_UNTIL, COOLDOWN, TIMER, PULSE_REDSTONE -> true;
				default -> false;
			};
		}
		public int bodyCount(int inputs) { return this == IF_ELSE ? inputs + 1 : bodyCount; }
		public int blockCost(int inputs) { return shape != Shape.COMMAND ? 0 : this == IF_ELSE ? inputs : 1; }
		public boolean isRoutineDefinition() { return this == DEFINE_FUNCTION || this == DEFINE_PROCEDURE; }
		public boolean isRoutineCall() { return this == CALL_FUNCTION || this == CALL_PROCEDURE; }
		public boolean isLoop() {
			return switch (this) {
				case EVERY, FOREVER, REPEAT, REPEAT_UNTIL, FOR_EACH -> true;
				default -> false;
			};
		}

		@Nullable
		public Problem scopeProblem(@Nullable Op root, boolean inLoop, boolean inIteration) {
			return switch (this) {
				case RETURN -> root == DEFINE_FUNCTION ? null : Problem.RETURN_SCOPE;
				case FUNCTION_PARAMETER -> root != null && root.isRoutineDefinition() ? null : Problem.PARAMETER_SCOPE;
				case BREAK_LOOP -> inLoop ? null : Problem.LOOP_SCOPE;
				case ITERATION_KEY, ITERATION_VALUE -> inIteration ? null : Problem.ITERATION_SCOPE;
				default -> null;
			};
		}

		public boolean hasParameters() { return isRoutineDefinition() || isRoutineCall(); }
		public boolean hasVariableInputs() { return isCollection() || this == IF_ELSE || hasParameters(); }
		public String key() { return key; }

		public boolean isCollection() {
			return this == LIST || this == MAP;
		}

		public boolean isFrequencyBinding() {
			return this == DEFINE_FREQUENCY || this == BIND_FREQUENCY;
		}

		boolean hasStockNetworkInput() { return sockets.contains(Socket.STOCK_NETWORK); }

		public boolean hasFrequencyInput() {
			return isFrequencyBinding() || sockets.contains(Socket.REDSTONE_CHANNEL);
		}

		public int maxInputs() {
			if (hasParameters())
				return 1 + MAX_FUNCTION_PARAMETERS;
			return this == IF_ELSE ? MAX_BLOCKS : sockets.size() * (isCollection() ? MAX_COLLECTION_ROWS : 1);
		}

		public boolean acceptsInputCount(int count) {
			if (this == IF_ELSE || hasParameters())
				return count >= 1 && count <= maxInputs();
			return isCollection() ? count >= 0 && count <= maxInputs() && count % sockets.size() == 0 : count == sockets.size();
		}

		public boolean isDeclaration() {
			return switch (this) {
				case STARTUP, EVERY, DEFINE_PROCEDURE, DEFINE_FUNCTION, ON_BROADCAST,
					DEFINE_FREQUENCY, WHEN_SIGNAL_CHANGED, WHEN_SIGNAL_RISES, WHEN_SIGNAL_FALLS,
					WHEN_INPUT_PORT_CHANGED, SET_STOCK_FREQUENCY -> true;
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
				if (op != JOINT_ACTION && op != JOINT_INPUT)
					map.put(op.key, op);
			return Map.copyOf(map);
		}

	}
}
