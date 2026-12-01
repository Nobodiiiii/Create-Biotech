package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;

final class ScratchDraft {
	private static final int MAX_HISTORY = 24;

	final List<Tile> commands = new ArrayList<>();
	final List<CanvasStack> detachedStacks = new ArrayList<>();
	final List<LooseData> looseData = new ArrayList<>();
	private final Deque<History> undoStack = new ArrayDeque<>();
	private final Deque<History> redoStack = new ArrayDeque<>();
	private ComputerProgram savedBaseline;
	private long revision;
	private long dirtyCheckRevision = -1;
	private boolean cachedDirty;
	private long snapshotRevision = -1;
	private ComputerProgram cachedSnapshot;
	private final List<Tile> indexedBlocks = new ArrayList<>();
	private long indexedRevision = -1;

	ScratchDraft(ComputerProgram program) {
		loadCommands(program);
		savedBaseline = program;
	}

	ComputerProgram snapshot() {
		if (snapshotRevision != revision) {
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++)
				if (commands.get(i).position != null)
					positions.put(i, commands.get(i).position);
			cachedSnapshot = new ComputerProgram(commands.stream().map(Tile::snapshot).toList(), positions,
				detachedStacks.stream().map(CanvasStack::snapshot).toList());
			snapshotRevision = revision;
		}
		return cachedSnapshot;
	}

	int blockCount() {
		return commands.stream().mapToInt(Tile::count).sum()
			+ detachedStacks.stream().flatMap(stack -> stack.tiles.stream()).mapToInt(Tile::count).sum()
			+ looseData.stream().mapToInt(data -> data.element.count()).sum();
	}

	long revision() {
		return revision;
	}

	@Nullable
	Tile blockAt(int executionIndex) {
		if (executionIndex < 0)
			return null;
		if (indexedRevision != revision) {
			indexedBlocks.clear();
			commands.forEach(this::indexBlock);
			indexedRevision = revision;
		}
		return executionIndex < indexedBlocks.size() ? indexedBlocks.get(executionIndex) : null;
	}

	// Match the interpreter's pre-order, including older programs with interleaved declarations.
	private void indexBlock(Tile tile) {
		indexedBlocks.add(tile);
		for (Field field : tile.fields)
			if (field.value instanceof Tile reporter)
				indexBlock(reporter);
		for (List<Tile> body : tile.bodies)
			body.forEach(this::indexBlock);
	}

	boolean isDirty() {
		if (dirtyCheckRevision != revision) {
			dirtyCheckRevision = revision;
			cachedDirty = !snapshot().equals(savedBaseline);
		}
		return cachedDirty;
	}

	void markSaved(ComputerProgram saved) {
		savedBaseline = saved;
		dirtyCheckRevision = -1;
	}

	private void recordUndo() {
		History before = history();
		if (!before.equals(undoStack.peek())) {
			undoStack.push(before);
			while (undoStack.size() > MAX_HISTORY)
				undoStack.removeLast();
		}
		redoStack.clear();
	}

	boolean undo() {
		if (undoStack.isEmpty())
			return false;
		redoStack.push(history());
		load(undoStack.pop());
		return true;
	}

	boolean redo() {
		if (redoStack.isEmpty())
			return false;
		undoStack.push(history());
		load(redoStack.pop());
		return true;
	}

	void replaceWith(ComputerProgram program) {
		if (snapshot().equals(program))
			return;
		recordUndo();
		load(new History(program, List.of()));
	}

	void remove(Location location) {
		DeclarationName before = DeclarationName.at(location);
		recordUndo();
		location.remove();
		discardEmptyStack(location);
		followNameChange(before);
		revision++;
	}

	void setData(Location location, Datum datum, String value) {
		boolean channelLabel = location instanceof InputPoint point && point.field.slot.socket() == Socket.CHANNEL_LABEL;
		if (!channelLabel && datum.type == DataType.NUMBER && value.isEmpty())
			value = DataType.NUMBER.initial();
		DataType type = !channelLabel && datum.type.isValid(value) ? datum.type : DataType.TEXT;
		if (datum.type != type || !datum.text.equals(value)) {
			DeclarationName before = DeclarationName.at(location);
			recordUndo();
			datum.type = type;
			datum.text = value;
			followNameChange(before);
			revision++;
		}
	}

	List<String> definedNames(Op declaration) {
		return definitions(declaration).map(Tile::declaredName).filter(name -> !name.isEmpty()).distinct().toList();
	}

	private Stream<Tile> definitions(Op declaration) {
		if (declaration == Op.BIND_FREQUENCY || declaration == Op.SET_STOCK_FREQUENCY) {
			Stream<Tile> roots = Stream.concat(commands.stream(), detachedStacks.stream().flatMap(stack -> stack.tiles.stream()));
			return roots.flatMap(Tile::commandsInStack).filter(tile -> tile.definition() == declaration);
		}
		return commands.stream().filter(tile -> tile.op == declaration);
	}

	List<String> choices(InputPoint point, Snapshot snapshot) {
		Op definition = point.choiceDeclaration();
		List<String> declared = definedNames(definition);
		if (!point.field.isChannel())
			return declared;
		var names = new LinkedHashSet<>(declared);
		names.addAll(definition == Op.BIND_FREQUENCY ? snapshot.wirelessNames() : snapshot.stockNames());
		names.remove("");
		return List.copyOf(names);
	}

	void selectChoice(InputPoint point, String choice, Snapshot snapshot) {
		Field field = point.field;
		if (!choices(point, snapshot).contains(choice))
			return;
		// Selecting a name also converts a legacy expression with the same caption.
		if (field.selection().equals(choice) && !(field.isChannel() && !(field.value instanceof Datum datum && datum.type == DataType.CHANNEL_NAME)))
			return;
		recordUndo();
		if (field.usesVariableChoice() && field.value instanceof Tile variable)
			variable.fields.getFirst().value = new Datum(DataType.TEXT, choice);
		else
			field.value = new Datum(field.isChannel() ? DataType.CHANNEL_NAME : DataType.TEXT, choice);
		revision++;
	}

	private record DeclarationName(Tile tile, String name) {
		@Nullable
		static DeclarationName at(@Nullable Location location) {
			Tile tile;
			if (location instanceof InputPoint point && point.field == point.owner.fields.getFirst())
				tile = point.owner;
			else if (location instanceof StackPoint point && point.index < point.stack.size())
				tile = point.stack.get(point.index);
			else
				return null;
			String name = tile.declaredName();
			return name.isEmpty() ? null : new DeclarationName(tile, name);
		}
	}

	private void followNameChange(@Nullable DeclarationName before) {
		if (before == null)
			return;
		String replacement = definitions(before.tile.definition()).anyMatch(tile -> tile == before.tile) ? before.tile.declaredName() : "";
		if (before.name.equals(replacement) || definedNames(before.tile.definition()).contains(before.name))
			return;
		commands.forEach(tile -> tile.replaceReference(before, replacement));
		for (CanvasStack stack : detachedStacks)
			stack.tiles.forEach(tile -> tile.replaceReference(before, replacement));
		for (LooseData data : looseData)
			if (data.element instanceof Tile tile)
				tile.replaceReference(before, replacement);
	}

	void editCollection(Tile list, int row) {
		int rowSize = list.op.slots().size();
		if (row < 0) {
			if (list.fields.size() >= list.op.maxInputs())
				return;
			recordUndo();
			for (Slot slot : list.op.slots())
				list.fields.add(new Field(slot, null));
		} else {
			recordUndo();
			list.fields.subList(row * rowSize, (row + 1) * rowSize).clear();
		}
		revision++;
	}

	private History history() {
		return new History(snapshot(), looseData.stream()
			.map(data -> new LooseSnapshot(data.element.snapshot(), data.x, data.y)).toList());
	}

	private void loadCommands(ComputerProgram program) {
		commands.clear();
		for (Block block : program.commands())
			commands.add(new Tile(block));
		program.declarationPositions().forEach((index, pos) -> commands.get(index).position = pos);
		detachedStacks.clear();
		for (DetachedStack stack : program.detachedStacks())
			detachedStacks.add(new CanvasStack(stack.position(), new ArrayList<>(stack.commands().stream().map(Tile::new).toList())));
	}

	private void load(History history) {
		loadCommands(history.program);
		looseData.clear();
		for (LooseSnapshot data : history.looseData)
			looseData.add(new LooseData(element(data.input), data.x, data.y));
		revision++;
	}

	boolean canDrop(Element element, Location from, Location to) {
		if (!to.accepts(element) || to.equals(from))
			return false;
		if (from instanceof StackPoint origin)
			return to instanceof StackPoint && origin.tail().allMatch(tile -> fitsAt(tile, to));
		if (!fitsAt(element, to))
			return false;
		Element replaced = to instanceof InputPoint target ? target.field.value : null;
		if (from != null && replaced != null && replaced.contains(from.owner()))
			return false;
		if (to instanceof LoosePoint && !(from instanceof LoosePoint) && looseData.size() >= ComputerProgram.MAX_BLOCKS)
			return false;
		if (from != null)
			return true;
		int replacedCount = replaced == null ? 0 : replaced.count();
		return blockCount() - replacedCount + element.count() <= ComputerProgram.MAX_BLOCKS;
	}

	private static boolean fitsAt(Element element, Location to) {
		return !element.contains(to.owner()) && to.depth() + element.depth() - 1 <= ComputerProgram.MAX_DEPTH;
	}

	void placeLoose(Element element, Location from, int x, int y) {
		Location to = new LoosePoint(looseData, new LooseData(element, x, y));
		if (canDrop(element, from, to))
			drop(element, from, to);
	}

	void placeDeclaration(Tile tile, CanvasPosition position, Map<Tile, CanvasPosition> currentPositions) {
		boolean newScript = !commands.contains(tile);
		if (!tile.op.isDeclaration() || position.equals(currentPositions.get(tile)))
			return;
		if (newScript && !canDrop(tile, null, new StackPoint(null, commands, commands.size(), 1, true)))
			return;
		recordUndo();
		// Capture old programs' automatic layout before moving any of their hats.
		currentPositions.forEach((root, pos) -> root.position = pos);
		tile.position = position;
		if (newScript)
			commands.add(tile);
		// Keep startup commands in their slots. Hats at equal heights retain their program order.
		var declarations = commands.stream().filter(root -> root.op.isDeclaration())
			.sorted(Comparator.comparingInt(root -> root.position.y())).toList().iterator();
		commands.replaceAll(root -> root.op.isDeclaration() ? declarations.next() : root);
		revision++;
	}

	void placeFlow(Tile tile, Location from, CanvasPosition position) {
		CanvasStack stack = new CanvasStack(position, new ArrayList<>());
		StackPoint target = new StackPoint(null, stack.tiles, 0, 1, false);
		if (canDrop(tile, from, target)) {
			drop(tile, from, target);
			detachedStacks.add(stack);
		}
	}

	private void discardEmptyStack(Location from) {
		if (from instanceof StackPoint origin && origin.stack.isEmpty())
			detachedStacks.removeIf(stack -> stack.tiles == origin.stack);
	}

	void drop(Element element, Location from, Location to) {
		DeclarationName sourceName = DeclarationName.at(from);
		DeclarationName targetName = DeclarationName.at(to);
		if (from instanceof StackPoint origin && to instanceof StackPoint target) {
			if (origin.stack == target.stack && target.index >= origin.index)
				return;
			List<Tile> moving = origin.tail().toList();
			recordUndo();
			origin.stack.removeAll(moving);
			target.stack.addAll(target.index, moving);
		} else {
			recordUndo();
			if (from != null)
				from.remove();
			to.insert(element);
		}
		discardEmptyStack(from);
		followNameChange(sourceName);
		followNameChange(targetName);
		revision++;
	}

	static Element element(Input input) {
		return switch (input) {
			case EmptyInput ignored -> null;
			case Literal literal -> new Datum(literal.type(), literal.text());
			case Block block -> new Tile(block);
		};
	}

	sealed interface Element permits Tile, Datum {
		Input snapshot();
		int count();
		int depth();
		boolean isValue();
		default boolean contains(Tile tile) { return false; }
	}

	static final class Datum implements Element {
		DataType type;
		String text;

		Datum(DataType type, String text) {
			this.type = type;
			this.text = text;
		}

		@Override
		public Input snapshot() {
			return new Literal(text, type);
		}

		@Override public int count() { return type == DataType.ITEM ? 1 : 0; }
		@Override public int depth() { return count(); }
		@Override public boolean isValue() { return true; }
	}

	static final class Tile implements Element {
		final Op op;
		@Nullable CanvasPosition position;
		final List<Field> fields;
		final List<List<Tile>> bodies = new ArrayList<>();

		private Tile(Op op, int inputCount) {
			this.op = op;
			fields = new ArrayList<>(inputCount);
			for (int i = 0; i < op.bodyCount(); i++)
				bodies.add(new ArrayList<>());
		}

		static Tile create(Op op) {
			return create(op, op.slots().size());
		}

		private static Tile create(Op op, int inputCount) {
			Tile tile = new Tile(op, inputCount);
			for (int i = 0; i < inputCount; i++) {
				Slot slot = op.slot(i);
				Op structure = slot.socket().defaultStructure();
				if (structure == null) {
					tile.fields.add(Field.withDefault(slot));
				} else {
					int rows = op.isFrequencyBinding() ? 2 : 1;
					tile.fields.add(new Field(slot, create(structure, structure.slots().size() * rows)));
				}
			}
			return tile;
		}

		Tile(Block block) {
			this(block.op(), block.inputs().size());
			for (int i = 0; i < block.inputs().size(); i++)
				fields.add(new Field(op.slot(i), element(block.inputs().get(i))));
			for (int i = 0; i < bodies.size(); i++)
				for (Block command : block.bodies().get(i))
					bodies.get(i).add(new Tile(command));
		}

		private Stream<Tile> commandsInStack() {
			return Stream.concat(Stream.of(this), bodies.stream().flatMap(List::stream).flatMap(Tile::commandsInStack));
		}

		private Op definition() {
			return op == Op.TUNE_FREQUENCY ? Op.BIND_FREQUENCY : op;
		}

		private String declaredName() {
			return switch (op) {
				case DEFINE_VARIABLE, DEFINE_PROCEDURE, ON_BROADCAST, BIND_FREQUENCY, TUNE_FREQUENCY, SET_STOCK_FREQUENCY -> fields.getFirst().name();
				default -> "";
			};
		}

		@Nullable
		Op referenceDefinition(Field field) {
			if (field.isChannel())
				return op.category() == ComputerProgram.Category.REDSTONE ? Op.BIND_FREQUENCY : Op.SET_STOCK_FREQUENCY;
			if (field.slot.socket() == Socket.VARIABLE_NAME)
				return Op.DEFINE_VARIABLE;
			return switch (op) {
				case VARIABLE -> Op.DEFINE_VARIABLE;
				case CALL_PROCEDURE -> Op.DEFINE_PROCEDURE;
				case BROADCAST -> Op.ON_BROADCAST;
				default -> null;
			};
		}

		boolean showsDropdown(Field field) {
			return field.isChannel() || field.usesVariableChoice()
				|| (!(field.value instanceof Tile) && referenceDefinition(field) != null);
		}

		private void replaceReference(DeclarationName before, String replacement) {
			for (Field field : fields)
				if (referenceDefinition(field) == before.tile.definition() && before.name.equals(field.name()))
					field.value = replacement.isEmpty() ? null : new Datum(field.isChannel() ? DataType.CHANNEL_NAME : DataType.TEXT, replacement);
			children().filter(Tile.class::isInstance).map(Tile.class::cast)
				.forEach(child -> child.replaceReference(before, replacement));
		}

		@Override
		public Block snapshot() {
			return new Block(op, fields.stream().map(Field::snapshot).toList(),
				bodies.stream().map(body -> body.stream().map(Tile::snapshot).toList()).toList());
		}

		@Override
		public boolean contains(Tile tile) {
			if (tile == null)
				return false;
			return this == tile || children().anyMatch(child -> child.contains(tile));
		}

		@Override public int depth() { return 1 + children().mapToInt(Element::depth).max().orElse(0); }
		@Override public int count() { return 1 + children().mapToInt(Element::count).sum(); }
		@Override public boolean isValue() { return op.shape() != Shape.COMMAND; }

		private Stream<Element> children() {
			return Stream.concat(fields.stream().map(field -> field.value).filter(Objects::nonNull),
				bodies.stream().flatMap(List::stream));
		}
	}

	static final class Field {
		final Slot slot;
		Element value;

		Field(Slot slot, Element value) {
			this.slot = slot;
			this.value = value;
		}

		static Field withDefault(Slot slot) {
			return new Field(slot, slot.initial() == null ? null : new Datum(slot.dataType(), slot.initial()));
		}

		boolean isChannel() {
			return slot.socket() == Socket.CHANNEL;
		}

		boolean usesVariableChoice() {
			return value instanceof Tile child && child.op == Op.VARIABLE
				&& (slot.socket().defaultStructure() == Op.VARIABLE || slot.socket() == Socket.LIST
					|| slot.socket() == Socket.MAP || slot.socket() == Socket.VARIABLE_NAME);
		}

		String selection() {
			if (value instanceof Tile child && child.op == Op.VARIABLE)
				return child.fields.getFirst().name();
			return name();
		}

		String name() {
			if (!(value instanceof Datum datum))
				return "";
			// Only the fixed variable name socket uses the raw text of a legacy empty number.
			if (!slot.isFixedName() && datum.type == DataType.NUMBER && datum.text.isEmpty())
				return DataType.NUMBER.initial();
			return datum.text.strip();
		}

		Input snapshot() { return value == null ? EmptyInput.INSTANCE : value.snapshot(); }
	}

	sealed interface Location permits StackPoint, InputPoint, LoosePoint {
		Tile owner();
		int depth();
		boolean accepts(Element element);
		void insert(Element element);
		void remove();
	}

	record StackPoint(Tile owner, List<Tile> stack, int index, int depth, boolean declarations) implements Location {
		Stream<Tile> tail() {
			if (declarations)
				return Stream.of(stack.get(index));
			return stack.subList(index, stack.size()).stream().filter(tile -> !tile.op.isDeclaration());
		}

		@Override public boolean accepts(Element element) {
			return element instanceof Tile tile && tile.op.shape() == Shape.COMMAND && tile.op.isDeclaration() == declarations;
		}
		@Override public void insert(Element element) { stack.add(index, (Tile) element); }
		@Override public void remove() { stack.remove(index); }
	}

	record InputPoint(Tile owner, Field field, int depth) implements Location {
		@Nullable
		Op choiceDeclaration() {
			return field.usesVariableChoice() ? Op.DEFINE_VARIABLE : owner.referenceDefinition(field);
		}

		boolean isFixedName() {
			return field.slot.isFixedName() || field.slot.socket() == Socket.CHANNEL_LABEL || owner.op == Op.DEFINE_PROCEDURE || owner.op == Op.ON_BROADCAST;
		}

		@Override
		public boolean accepts(Element element) {
			if (field.isChannel() || owner.referenceDefinition(field) != null)
				return false;
			if ((field.slot.dataType() == DataType.STOCK_LINK) != (element instanceof Datum datum && datum.type == DataType.STOCK_LINK))
				return false;
			return isFixedName() ? element instanceof Datum : element.isValue();
		}

		@Override public void insert(Element element) { field.value = element; }

		@Override public void remove() { field.value = null; }
	}

	record LoosePoint(List<LooseData> entries, LooseData data) implements Location {
		@Override public Tile owner() { return null; }
		@Override public int depth() { return 1; }
		@Override public boolean accepts(Element element) { return element.isValue(); }
		@Override public void insert(Element element) { entries.add(data); }
		@Override public void remove() { entries.remove(data); }
	}

	record CanvasStack(CanvasPosition position, List<Tile> tiles) {
		DetachedStack snapshot() {
			return new DetachedStack(position, tiles.stream().map(Tile::snapshot).toList());
		}
	}

	record LooseData(Element element, int x, int y) {}
	private record LooseSnapshot(Input input, int x, int y) {}
	private record History(ComputerProgram program, List<LooseSnapshot> looseData) {}
}
