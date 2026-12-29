package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Stream;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCapacity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.PlacementIssue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Placed;

final class ScratchDraft {
	private static final int MAX_HISTORY = 24;

	private ComputerCapacity capacity = ComputerCapacity.DEFAULT;
	private long countRevision = -1;
	private int cachedCount;
	private int cachedNodes;
	private boolean hasStartup;

	final List<Tile> commands = new ArrayList<>();
	final List<CanvasStack> detachedStacks = new ArrayList<>();
	final List<LooseData> looseData = new ArrayList<>();
	// A movable root is identified by its declaration tile, detached command list, or loose value.
	private final Map<Object, Long> layers = new IdentityHashMap<>();
	private final Deque<HistoryEntry> undoStack = new ArrayDeque<>();
	private final Deque<HistoryEntry> redoStack = new ArrayDeque<>();
	private long lastLayer;
	private ComputerCatalog catalog;
	private ComputerProgram savedBaseline;
	private long revision;
	private long dirtyCheckRevision = -1;
	private boolean cachedDirty;
	private long snapshotRevision = -1;
	private ComputerProgram cachedSnapshot;
	private final List<Tile> indexedBlocks = new ArrayList<>();
	private long indexedRevision = -1;
	private long placementRevision = -1;
	private PlacementIssues placementIssues;
	private int problemIndex;

	ScratchDraft(ComputerProgram program, ComputerCatalog catalog) {
		this.catalog = catalog;
		load(program);
		savedBaseline = program;
	}

	ComputerProgram snapshot() {
		if (snapshotRevision != revision) {
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < commands.size(); i++)
				if (commands.get(i).position != null)
					positions.put(i, commands.get(i).position);
			cachedSnapshot = new ComputerProgram(commands.stream().map(Tile::snapshot).toList(), positions,
				detachedStacks.stream().map(CanvasStack::snapshot).toList(),
				looseData.stream().map(LooseData::snapshot).toList());
			snapshotRevision = revision;
		}
		return cachedSnapshot;
	}

	ComputerCapacity capacity() { return capacity; }
	void setCapacity(ComputerCapacity capacity) {
		this.capacity = capacity;
		clearRunIssues();
	}
	int blockLimit() { return capacity.stepBlocks(); }
	boolean overLimit() {
		return blockCount() > blockLimit() || totalNodeCount() > ComputerProgram.MAX_TREE_NODES
			|| looseData.size() > ComputerProgram.MAX_DETACHED_VALUES;
	}

	int blockCount() {
		refreshCounts();
		return cachedCount;
	}

	private int totalNodeCount() {
		refreshCounts();
		return cachedNodes;
	}

	private void refreshCounts() {
		if (countRevision != revision) {
			hasStartup = commands.stream().anyMatch(tile -> tile.definition.isStartupHat());
			cachedCount = commands.stream().mapToInt(Tile::count).sum()
				+ detachedStacks.stream().flatMap(stack -> stack.tiles.stream()).mapToInt(Tile::count).sum()
				- (hasStartup ? 1 : 0);
			cachedNodes = commands.stream().mapToInt(Tile::nodes).sum()
				+ detachedStacks.stream().flatMap(stack -> stack.tiles.stream()).mapToInt(Tile::nodes).sum()
				+ looseData.stream().mapToInt(data -> data.element.nodes()).sum();
			countRevision = revision;
		}
	}

	long layer(Object root) {
		return layers.getOrDefault(root, 0L);
	}

	private void raiseRoot(Object root) {
		layers.put(root, ++lastLayer);
	}

	private void raiseContaining(Location location) {
		switch (location) {
			case LoosePoint point -> raiseRoot(point.data);
			case StackPoint point when point.owner == null -> {
				if (point.declarations)
					raiseRoot(point.stack.get(point.index));
				else
					raiseRoot(point.stack);
			}
			default -> raiseContaining(location.owner());
		}
	}

	private void raiseContaining(Tile tile) {
		for (Tile root : commands) {
			if (!root.contains(tile))
				continue;
			raiseRoot(root);
			return;
		}
		for (CanvasStack stack : detachedStacks) {
			if (stack.tiles.stream().anyMatch(root -> root.contains(tile))) {
				raiseRoot(stack.tiles);
				return;
			}
		}
		for (LooseData data : looseData) {
			if (data.element.contains(tile)) {
				raiseRoot(data);
				return;
			}
		}
	}

	private List<Object> canvasRoots() {
		List<Object> roots = new ArrayList<>(commands);
		for (CanvasStack stack : detachedStacks)
			roots.add(stack.tiles);
		roots.addAll(looseData);
		return roots;
	}

	private void discardRemovedLayers() {
		Set<Object> roots = Collections.newSetFromMap(new IdentityHashMap<>());
		roots.addAll(canvasRoots());
		layers.keySet().retainAll(roots);
	}

	long revision() {
		return revision;
	}

	record ProblemTarget(int block, Problem problem, @Nullable Field field) {}
	record PlacementIssues(List<ProblemTarget> targets, Map<Tile, Problem> problems, Map<Field, Problem> fields) {}

	boolean checkBeforeRun(LibrarySet libraries) {
		ComputerProgram program = snapshot();
		showIssues(program, program.runIssues(capacity, libraries));
		return placementIssues.targets().isEmpty();
	}

	// Run diagnostics belong to one snapshot. Editing discards the whole batch;
	// only the lightweight placement checks are live between run attempts.
	PlacementIssues placementIssues() {
		if (placementRevision != revision) {
			ComputerProgram program = snapshot();
			showIssues(program, program.placementIssues());
		}
		return placementIssues;
	}

	void clearRunIssues() {
		placementRevision = -1;
	}

	@Nullable
	ProblemTarget currentProblem() {
		List<ProblemTarget> targets = placementIssues().targets();
		return targets.isEmpty() ? null : targets.get(problemIndex);
	}

	int problemIndex() { return problemIndex; }

	void stepProblem(int direction) {
		int count = placementIssues().targets().size();
		if (count > 0)
			problemIndex = Math.floorMod(problemIndex + direction, count);
	}

	private void showIssues(ComputerProgram program, List<PlacementIssue> issues) {
		List<ProblemTarget> targets = new ArrayList<>();
		Map<Tile, Problem> problems = new IdentityHashMap<>();
		Map<Field, Problem> fields = new IdentityHashMap<>();
		if (!issues.isEmpty()) {
			Map<Block, Integer> indices = program.indexBlocks();
			for (PlacementIssue issue : issues) {
				int index = indices.get(issue.block());
				Tile tile = blockAt(index);
				problems.putIfAbsent(tile, issue.problem());
				if (issue.highlightOnly())
					continue;
				Field field = issue.input() < 0 ? null : tile.fields.get(issue.input());
				if (field != null)
					fields.put(field, issue.problem());
				targets.add(new ProblemTarget(index, issue.problem(), field));
			}
			targets.sort(Comparator.comparingInt(ProblemTarget::block));
		}
		// Loose pieces have no execution index. Mark them without blocking unrelated scripts.
		for (CanvasStack stack : detachedStacks)
			for (Tile tile : stack.tiles)
				checkDetached(tile, false, false, problems);
		for (LooseData data : looseData)
			if (data.element instanceof Tile tile)
				checkDetached(tile, false, false, problems);
		placementIssues = new PlacementIssues(List.copyOf(targets), Collections.unmodifiableMap(problems),
			Collections.unmodifiableMap(fields));
		problemIndex = 0;
		placementRevision = revision;
	}

	private static void checkDetached(Tile tile, boolean inLoop, boolean inIteration, Map<Tile, Problem> problems) {
		Problem problem = tile.op().scopeProblem(null, inLoop, inIteration);
		if (problem != null)
			problems.put(tile, problem);
		for (Field field : tile.fields)
			if (field.value instanceof Tile child)
				checkDetached(child, inLoop, inIteration, problems);
		boolean bodyInLoop = inLoop || tile.op().isLoop();
		boolean bodyInIteration = inIteration || tile.op() == Op.FOR_EACH;
		for (List<Tile> body : tile.bodies)
			for (Tile child : body)
				checkDetached(child, bodyInLoop, bodyInIteration, problems);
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

	// Match the interpreter's pre-order for diagnostics.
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

	void rebind(ComputerCatalog catalog) {
		this.catalog = catalog;
		var before = historyEntry(snapshot());
		savedBaseline = savedBaseline.rebind(catalog);
		restore(before);
	}

	void markSaved(ComputerProgram saved) {
		savedBaseline = saved;
		dirtyCheckRevision = -1;
	}

	private void recordUndo() {
		ComputerProgram before = snapshot();
		HistoryEntry previous = undoStack.peek();
		if (previous == null || !before.equals(previous.program)) {
			undoStack.push(historyEntry(before));
			while (undoStack.size() > MAX_HISTORY)
				undoStack.removeLast();
		}
		redoStack.clear();
	}

	boolean undo() {
		if (undoStack.isEmpty())
			return false;
		redoStack.push(historyEntry(snapshot()));
		restore(undoStack.pop());
		return true;
	}

	boolean redo() {
		if (redoStack.isEmpty())
			return false;
		undoStack.push(historyEntry(snapshot()));
		restore(redoStack.pop());
		return true;
	}

	private HistoryEntry historyEntry(ComputerProgram program) {
		// The program snapshot recreates the roots in the same order on undo and redo.
		return new HistoryEntry(program, canvasRoots().stream().mapToLong(this::layer).toArray());
	}

	private void restore(HistoryEntry entry) {
		load(entry.program.rebind(catalog));
		List<Object> roots = canvasRoots();
		for (int i = 0; i < roots.size(); i++)
			if (entry.layers[i] != 0)
				layers.put(roots.get(i), entry.layers[i]);
	}

	private record HistoryEntry(ComputerProgram program, long[] layers) {}

	void replaceWith(ComputerProgram program) {
		if (snapshot().equals(program))
			return;
		recordUndo();
		load(program);
	}

	void remove(Location location) {
		removeLocations(List.of(location));
	}

	void removeDragged(Location from) {
		if (!(from instanceof StackPoint point) || point.declarations) {
			remove(from);
			return;
		}
		List<Location> tail = new ArrayList<>();
		for (int i = point.index; i < point.stack.size(); i++)
			tail.add(new StackPoint(point.owner, point.stack, i, point.depth, false));
		removeLocations(tail);
	}

	boolean deleteSelection(List<Placed> selected) {
		List<Location> locations = selectionRoots(selected).stream().map(Placed::location).toList();
		if (locations.isEmpty())
			return false;
		removeLocations(locations);
		return true;
	}

	private void removeLocations(List<Location> locations) {
		var names = new LinkedHashSet<DeclarationName>();
		for (Location location : locations) {
			if (location instanceof StackPoint point) {
				point.stack.get(point.index).commandsInStack().map(this::declarationOf).filter(Objects::nonNull).forEach(names::add);
			} else {
				DeclarationName name = declarationAt(location);
				if (name != null)
					names.add(name);
			}
		}
		recordUndo();
		locations.forEach(this::raiseContaining);
		detach(locations);
		names.forEach(this::followNameChange);
		revision++;
	}

	private void detach(List<Location> locations) {
		// Remove stack entries from the end to keep every recorded index valid.
		locations.stream().sorted(Comparator.comparingInt((Location location) ->
			location instanceof StackPoint point ? point.index : -1).reversed()).forEach(Location::remove);
		detachedStacks.removeIf(stack -> stack.tiles.isEmpty());
		discardRemovedLayers();
	}

	private static List<Placed> selectionRoots(List<Placed> selected) {
		Set<Tile> covered = new HashSet<>();
		for (Placed spot : selected)
			if (spot.element() instanceof Tile tile)
				tile.collectTiles(covered);
		Set<Element> seen = new HashSet<>();
		return selected.stream().filter(spot -> !covered.contains(spot.location().owner()) && seen.add(spot.element())).toList();
	}

	Optional<ComputerProgram> selectionProgram(List<Placed> selected) {
		List<Placed> roots = selectionRoots(selected);
		if (roots.isEmpty())
			return Optional.empty();
		int left = roots.stream().mapToInt(spot -> spot.bounds().x()).min().orElseThrow();
		int top = roots.stream().mapToInt(spot -> spot.bounds().y()).min().orElseThrow();
		Selection selection = positionSelection(roots, -(long) left, -(long) top);
		if (selection == null)
			return Optional.empty();
		List<Block> declarations = new ArrayList<>();
		Map<Integer, CanvasPosition> hats = new HashMap<>();
		// Preserve program order when two selected declarations have the same canvas height.
		for (Tile tile : commands) {
			CanvasPosition pos = selection.hats.get(tile);
			if (pos != null) {
				hats.put(declarations.size(), pos);
				declarations.add(tile.snapshot());
			}
		}
		return Optional.of(new ComputerProgram(declarations, hats, selection.stacks.stream().map(CanvasStack::snapshot).toList(),
			selection.values.stream().map(LooseData::snapshot).toList()));
	}

	private record Selection(Map<Tile, CanvasPosition> hats, List<CanvasStack> stacks, List<LooseData> values,
		List<Object> layers) {}

	@Nullable
	private static Selection positionSelection(List<Placed> roots, long dx, long dy) {
		Map<Tile, CanvasPosition> hats = new IdentityHashMap<>();
		List<CanvasStack> stacks = new ArrayList<>();
		List<LooseData> values = new ArrayList<>();
		List<Object> layers = new ArrayList<>();
		StackPoint previous = null;
		// Layout supplies roots in paint order, with each stack visited from top to bottom.
		for (Placed spot : roots) {
			long x = spot.bounds().x() + dx, y = spot.bounds().y() + dy;
			if (x < Integer.MIN_VALUE || x > Integer.MAX_VALUE || y < Integer.MIN_VALUE || y > Integer.MAX_VALUE)
				return null;
			if (spot.location() instanceof StackPoint point) {
				Tile tile = (Tile) spot.element();
				if (point.declarations) {
					hats.put(tile, new CanvasPosition((int) x, (int) y));
					layers.add(tile);
				} else {
					if (previous == null || previous.stack != point.stack || previous.index + 1 != point.index) {
						CanvasStack stack = new CanvasStack(new CanvasPosition((int) x, (int) y), new ArrayList<>());
						stacks.add(stack);
						layers.add(stack.tiles);
					}
					stacks.getLast().tiles.add(tile);
				}
				previous = point;
			} else {
				if (values.size() >= ComputerProgram.MAX_DETACHED_VALUES)
					return null;
				LooseData value = new LooseData(spot.element(), (int) x, (int) y);
				values.add(value);
				layers.add(value);
			}
		}
		return new Selection(hats, stacks, values, layers);
	}

	void moveSelection(List<Placed> selected, long dx, long dy, Map<Tile, CanvasPosition> currentPositions) {
		if (dx == 0 && dy == 0)
			return;
		List<Placed> roots = selectionRoots(selected);
		Selection moved = positionSelection(roots, dx, dy);
		if (moved == null || roots.isEmpty()
			|| looseData.size() + roots.stream().filter(spot -> spot.location() instanceof InputPoint).count() > ComputerProgram.MAX_DETACHED_VALUES)
			return;
		List<Location> detached = roots.stream().map(Placed::location)
			.filter(location -> !(location instanceof StackPoint point && point.declarations)).toList();
		var names = detached.stream().map(this::declarationAt).filter(Objects::nonNull).toList();
		recordUndo();
		// Freeze automatic positions before removing children changes their parents' heights.
		currentPositions.forEach((tile, pos) -> tile.position = pos);
		detach(detached);
		moved.hats.forEach((tile, pos) -> tile.position = pos);
		if (!moved.hats.isEmpty())
			sortDeclarations();
		detachedStacks.addAll(moved.stacks);
		looseData.addAll(moved.values);
		moved.layers.forEach(this::raiseRoot);
		names.forEach(this::followNameChange);
		revision++;
	}

	boolean canPasteSelection(ComputerProgram selection) {
		return fitsSelection(new ScratchDraft(selection, catalog));
	}

	private boolean fitsSelection(ScratchDraft selection) {
		refreshCounts();
		selection.refreshCounts();
		int addedSteps = selection.cachedCount + (hasStartup && selection.hasStartup ? 1 : 0);
		return !(selection.commands.isEmpty() && selection.detachedStacks.isEmpty() && selection.looseData.isEmpty())
			&& selection.commands.stream().allMatch(tile -> tile.position != null)
			&& looseData.size() + selection.looseData.size() <= ComputerProgram.MAX_DETACHED_VALUES
			&& cachedNodes + selection.cachedNodes <= ComputerProgram.MAX_TREE_NODES
			&& (addedSteps == 0 || cachedCount + addedSteps <= blockLimit());
	}

	List<Element> pasteSelection(ComputerProgram selection, int x, int y, Map<Tile, CanvasPosition> currentDeclarationPositions) {
		ScratchDraft incoming = new ScratchDraft(selection, catalog);
		if (!fitsSelection(incoming))
			return List.of();
		List<CanvasStack> stacks = new ArrayList<>();
		List<LooseData> values = new ArrayList<>();
		try {
			for (Tile hat : incoming.commands)
				hat.position = translate(hat.position, x, y);
			for (CanvasStack stack : incoming.detachedStacks)
				stacks.add(new CanvasStack(translate(stack.position, x, y), stack.tiles));
			for (LooseData value : incoming.looseData)
				values.add(new LooseData(value.element, Math.addExact(value.x, x), Math.addExact(value.y, y)));
		} catch (ArithmeticException outsideCanvas) {
			return List.of();
		}
		if (!incoming.commands.isEmpty() && commands.stream().anyMatch(tile ->
			tile.position == null && !currentDeclarationPositions.containsKey(tile)))
			return List.of();
		recordUndo();
		if (!incoming.commands.isEmpty()) {
			currentDeclarationPositions.forEach((tile, pos) -> tile.position = pos);
			commands.addAll(incoming.commands);
			sortDeclarations();
		}
		detachedStacks.addAll(stacks);
		looseData.addAll(values);
		incoming.commands.forEach(this::raiseRoot);
		for (CanvasStack stack : stacks)
			raiseRoot(stack.tiles);
		values.forEach(this::raiseRoot);
		revision++;
		List<Element> pasted = new ArrayList<>(incoming.commands);
		for (CanvasStack stack : stacks)
			pasted.addAll(stack.tiles);
		for (LooseData value : values)
			pasted.add(value.element);
		return List.copyOf(pasted);
	}

	private static CanvasPosition translate(CanvasPosition position, int x, int y) {
		return new CanvasPosition(Math.addExact(position.x(), x), Math.addExact(position.y(), y));
	}

	static boolean isChannelLabel(Location location) {
		return location instanceof InputPoint point && point.field.slot.socket() == Socket.CHANNEL_LABEL;
	}

	void setData(Location location, Datum datum, String value) {
		setData(location, datum, datum.type, value);
	}

	void setData(Location location, Datum datum, DataType targetType, String value) {
		if (targetType == DataType.NUMBER && value.isEmpty() && !isChannelLabel(location))
			value = DataType.NUMBER.initial();
		DataType type = value.length() <= targetType.maxLength() && targetType.isValid(value) ? targetType : DataType.TEXT;
		if (datum.type != type || !datum.text.equals(value)) {
			DeclarationName before = declarationAt(location);
			recordUndo();
			datum.type = type;
			datum.text = value;
			followNameChange(before);
			raiseContaining(location);
			revision++;
		}
	}

	static Op nameFamily(Op op) {
		return op == Op.DEFINE_FREQUENCY ? Op.BIND_FREQUENCY : op;
	}

	List<String> definedNames(Op declaration) {
		return definitions(declaration).map(Tile::declaredName).filter(name -> !name.isEmpty()).distinct().toList();
	}

	// Palette shortcuts are ordinary call/variable blocks with a preselected reference.
	// They must not share any mutable fields with the definition or with other drags.
	List<Tile> namedTiles(ComputerBlockDefinition template) {
		Op declaration = switch (template.op()) {
			case VARIABLE -> Op.DEFINE_VARIABLE;
			case CALL_FUNCTION -> Op.DEFINE_FUNCTION;
			case CALL_PROCEDURE -> Op.DEFINE_PROCEDURE;
			default -> null;
		};
		if (declaration == null)
			return List.of();
		Set<String> seen = new HashSet<>();
		return definitions(declaration).filter(tile -> !tile.declaredName().isEmpty() && seen.add(tile.declaredName()))
			.map(tile -> {
				Tile reference = Tile.create(template, catalog);
				reference.fields.getFirst().setSelection(tile.declaredName());
				if (template.op().isRoutineCall())
					reference.matchArguments(tile);
				return reference;
			}).toList();
	}

	private Stream<Tile> definitions(Op declaration) {
		Op family = nameFamily(declaration);
		if (!declaration.isDeclaration() || family == Op.BIND_FREQUENCY) {
			Stream<Tile> roots = Stream.concat(commands.stream(), detachedStacks.stream().flatMap(stack -> stack.tiles.stream()));
			if (family == Op.DEFINE_VARIABLE)
				roots = roots.filter(tile -> !tile.op().isRoutineDefinition());
			return roots.flatMap(Tile::commandsInStack).filter(tile -> nameFamily(tile.op()) == family);
		}
		return commands.stream().filter(tile -> nameFamily(tile.op()) == family);
	}

	List<String> choices(InputPoint point, Snapshot snapshot) {
		if (point.field.isOrderResult())
			return OrderResult.keys();
		Op definition = point.choiceDeclaration();
		if (definition == Op.FUNCTION_PARAMETER) {
			Tile routine = routineContaining(point.owner);
			return routine == null ? List.of() : routine.parameterNames().filter(name -> !name.isEmpty()).distinct().toList();
		}
		if (definition == Op.DEFINE_VARIABLE) {
			Tile routine = routineContaining(point.owner);
			if (routine != null)
				return Stream.concat(routine.localNames(), definedNames(definition).stream()).distinct().toList();
		}
		return referenceChoices(definition, snapshot);
	}

	@Nullable
	private Tile routineContaining(Tile child) {
		return commands.stream().filter(tile -> tile.op().isRoutineDefinition() && tile.contains(child)).findFirst().orElse(null);
	}

	private List<String> referenceChoices(Op definition, Snapshot snapshot) {
		List<String> declared = definedNames(definition);
		if (definition != Op.BIND_FREQUENCY && definition != Op.SET_STOCK_FREQUENCY)
			return declared;
		var names = new LinkedHashSet<>(declared);
		names.addAll(definition == Op.BIND_FREQUENCY ? snapshot.wirelessNames() : snapshot.stockNames());
		names.remove("");
		return List.copyOf(names);
	}

	boolean fillDefaultReferences(Tile tile, Snapshot snapshot) {
		if (tile.op().isRoutineCall()) {
			if (!tile.fields.getFirst().selection().isEmpty())
				return false;
			Tile routine = definitions(tile.signature().kind()).filter(f -> !f.declaredName().isEmpty()).findFirst().orElse(null);
			if (routine == null)
				return false;
			tile.fields.getFirst().setSelection(routine.declaredName());
			tile.matchArguments(routine);
			return true;
		}
		boolean changed = false;
		for (Field field : tile.fields) {
			Op definition = tile.referenceDefinition(field);
			if (definition != Op.DEFINE_VARIABLE && definition != Op.BIND_FREQUENCY && definition != Op.SET_STOCK_FREQUENCY)
				continue;
			if (!field.selection().isEmpty())
				continue;
			List<String> available = referenceChoices(definition, snapshot);
			if (!available.isEmpty()) {
				field.setSelection(available.getFirst());
				changed = true;
			}
		}
		return changed;
	}

	boolean selectChoice(InputPoint point, String choice, Snapshot snapshot) {
		Field field = point.field;
		if (!choices(point, snapshot).contains(choice))
			return false;
		if (field.selection().equals(choice) && !point.owner.op().isRoutineCall())
			return true;
		recordUndo();
		field.setSelection(choice);
		if (point.owner.op().isRoutineCall() && field == point.owner.fields.getFirst())
			definitions(point.choiceDeclaration()).filter(f -> f.declaredName().equals(choice)).findFirst().ifPresent(point.owner::matchArguments);
		raiseContaining(point);
		revision++;
		return true;
	}

	private record DeclarationName(Tile tile, String name, @Nullable Field parameter, @Nullable Tile scope) {}

	@Nullable
	private DeclarationName declarationAt(@Nullable Location location) {
		if (!(location instanceof InputPoint point))
			return null;
		if (point.field == point.owner.fields.getFirst())
			return declarationOf(point.owner);
		if (point.owner.op().isRoutineDefinition() && !point.field.name().isEmpty())
			return new DeclarationName(point.owner, point.field.name(), point.field, point.owner);
		return null;
	}

	@Nullable
	private DeclarationName declarationOf(Tile tile) {
		String name = tile.declaredName();
		return name.isEmpty() ? null : new DeclarationName(tile, name, null,
			tile.op() == Op.DEFINE_VARIABLE ? routineContaining(tile) : null);
	}

	private void followNameChange(@Nullable DeclarationName before) {
		if (before == null)
			return;
		if (before.scope != null) {
			Tile routine = before.scope;
			if (before.parameter != null) {
				if (routine.parameterNames().noneMatch(before.name::equals))
					routine.replaceReference(before, routine.fields.contains(before.parameter) ? before.parameter.name() : "");
			} else if (routine.localNames().noneMatch(before.name::equals)) {
				routine.replaceReference(before, routine.contains(before.tile) ? before.tile.declaredName() : "");
			}
			return;
		}
		String replacement = definitions(before.tile.op()).anyMatch(tile -> tile == before.tile) ? before.tile.declaredName() : "";
		if (before.name.equals(replacement) || definedNames(before.tile.op()).contains(before.name))
			return;
		commands.forEach(tile -> tile.replaceReference(before, replacement));
		for (CanvasStack stack : detachedStacks)
			stack.tiles.forEach(tile -> tile.replaceReference(before, replacement));
		for (LooseData data : looseData)
			if (data.element instanceof Tile tile)
				tile.replaceReference(before, replacement);
	}

	void changeMode(Tile tile, ComputerBlockDefinition mode) {
		if (tile.definition == mode || !catalog.choices(tile.definition).contains(mode))
			return;
		recordUndo();
		tile.definition = mode;
		for (int i = 0; i < tile.fields.size(); i++)
			tile.fields.set(i, new Field(mode.slot(i), tile.fields.get(i).value));
		raiseContaining(tile);
		revision++;
	}

	boolean editElseIf(Tile tile, int row) {
		if (tile.op() != Op.IF_ELSE)
			return false;
		if (row < 0) {
			if (blockCount() >= blockLimit())
				return false;
			recordUndo();
			tile.fields.add(Field.withDefault(tile.definition.slot(0)));
			tile.bodies.add(tile.bodies.size() - 1, new ArrayList<>());
		} else {
			if (row == 0 || row >= tile.fields.size())
				return false;
			recordUndo();
			var names = tile.bodies.get(row).stream().flatMap(Tile::commandsInStack)
				.map(this::declarationOf).filter(Objects::nonNull).toList();
			tile.fields.remove(row);
			tile.bodies.remove(row);
			names.forEach(this::followNameChange);
		}
		raiseContaining(tile);
		revision++;
		return true;
	}

	void editParameters(Tile tile, boolean add) {
		if (!tile.op().hasParameters() || !tile.op().acceptsInputCount(tile.fields.size() + (add ? 1 : -1)))
			return;
		recordUndo();
		if (add) {
			tile.fields.add(Field.withDefault(tile.definition.slot(1)));
		} else {
			DeclarationName name = declarationAt(new InputPoint(tile, tile.fields.getLast(), 1));
			tile.fields.removeLast();
			followNameChange(name);
		}
		if (tile.op().isRoutineDefinition() && !tile.declaredName().isEmpty()) {
			Set<Tile> tiles = new HashSet<>();
			commands.forEach(root -> root.collectTiles(tiles));
			detachedStacks.forEach(stack -> stack.tiles.forEach(root -> root.collectTiles(tiles)));
			for (LooseData data : looseData)
				if (data.element instanceof Tile root)
					root.collectTiles(tiles);
			for (Tile call : tiles)
				if (call.op().isRoutineCall() && call.signature().equals(tile.signature()))
					call.matchArguments(tile);
		}
		raiseContaining(tile);
		revision++;
	}

	void editCollection(Tile list, int row) {
		int rowSize = list.definition.slots().size();
		if (row < 0) {
			if (list.fields.size() >= list.op().maxInputs())
				return;
			recordUndo();
			for (Slot slot : list.definition.slots())
				list.fields.add(Field.withDefault(slot));
		} else {
			recordUndo();
			list.fields.subList(row * rowSize, (row + 1) * rowSize).clear();
		}
		raiseContaining(list);
		revision++;
	}

	private void load(ComputerProgram program) {
		layers.clear();
		commands.clear();
		for (Block block : program.commands())
			commands.add(new Tile(block));
		program.declarationPositions().forEach((index, pos) -> commands.get(index).position = pos);
		detachedStacks.clear();
		for (DetachedStack stack : program.detachedStacks())
			detachedStacks.add(new CanvasStack(stack.position(), new ArrayList<>(stack.commands().stream().map(Tile::new).toList())));
		looseData.clear();
		for (DetachedValue value : program.detachedValues())
			looseData.add(new LooseData(element(value.value()), value.position().x(), value.position().y()));
		revision++;
	}

	boolean canDrop(Element element, Location from, Location to) {
		return canDrop(element, from, to, false);
	}

	boolean canDrop(Element element, Location from, Location to, boolean keepReplaced) {
		if (!to.accepts(element) || to.equals(from))
			return false;
		if (from instanceof StackPoint origin)
			return to instanceof StackPoint && origin.tail().allMatch(tile -> fitsAt(tile, to));
		if (to instanceof InputPoint target)
			element = target.storedValue(element);
		if (!fitsAt(element, to))
			return false;
		Element replaced = to instanceof InputPoint target ? target.field.value : null;
		if (from != null && replaced != null && replaced.contains(from.owner()))
			return false;
		boolean addsLooseValue = to instanceof LoosePoint || (keepReplaced && replaced != null);
		if (addsLooseValue && !(from instanceof LoosePoint) && looseData.size() >= ComputerProgram.MAX_DETACHED_VALUES)
			return false;
		if (from != null)
			return true;
		int removedBlocks = keepReplaced || replaced == null ? 0 : replaced.count();
		int removedNodes = keepReplaced || replaced == null ? 0 : replaced.nodes();
		refreshCounts();
		if (cachedNodes - removedNodes + element.nodes() > ComputerProgram.MAX_TREE_NODES)
			return false;
		int addedSteps = element.count();
		if (!hasStartup && element instanceof Tile tile && tile.definition.isStartupHat())
			addedSteps--;
		return addedSteps == 0 || cachedCount - removedBlocks + addedSteps <= blockLimit();
	}

	private static boolean fitsAt(Element element, Location to) {
		return !element.contains(to.owner()) && to.depth() + element.depth() - 1 <= ComputerProgram.MAX_DEPTH;
	}

	void placeLoose(Element element, Location from, int x, int y) {
		Location to = new LoosePoint(looseData, new LooseData(element, x, y));
		if (canDrop(element, from, to))
			drop(element, from, to);
		else if (to.equals(from))
			raiseContaining(from);
	}

	void placeDeclaration(Tile tile, CanvasPosition position, Map<Tile, CanvasPosition> currentPositions) {
		boolean newScript = !commands.contains(tile);
		if (!tile.definition.isDeclaration())
			return;
		if (position.equals(currentPositions.get(tile))) {
			raiseRoot(tile);
			return;
		}
		if (newScript && !canDrop(tile, null, new StackPoint(null, commands, commands.size(), 1, true)))
			return;
		recordUndo();
		// Keep automatically positioned hats in place while moving another.
		currentPositions.forEach((root, pos) -> root.position = pos);
		tile.position = position;
		if (newScript)
			commands.add(tile);
		sortDeclarations();
		raiseRoot(tile);
		revision++;
	}

	private void sortDeclarations() {
		// Hats at equal heights retain their program order.
		commands.sort(Comparator.comparingInt(root -> root.position.y()));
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
		drop(element, from, to, null);
	}

	void drop(Element element, Location from, Location to, @Nullable CanvasPosition ejectionPosition) {
		DeclarationName sourceName = declarationAt(from);
		DeclarationName targetName = declarationAt(to);
		LooseData ejected = null;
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
			if (ejectionPosition != null && to instanceof InputPoint target && target.field.value != null) {
				ejected = new LooseData(target.field.value, ejectionPosition.x(), ejectionPosition.y());
				looseData.add(ejected);
			}
			to.insert(element);
		}
		discardEmptyStack(from);
		if (from != null)
			discardRemovedLayers();
		followNameChange(sourceName);
		followNameChange(targetName);
		raiseContaining(to);
		if (ejected != null)
			raiseRoot(ejected);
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
		int nodes();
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

		@Override public int count() { return 0; }
		@Override public int nodes() { return 0; }
		@Override public int depth() { return 0; }
		@Override public boolean isValue() { return true; }
	}

	record Signature(Op kind, String name) {}

	static final class Tile implements Element {
		ComputerBlockDefinition definition;
		@Nullable CanvasPosition position;
		final List<Field> fields;
		final List<List<Tile>> bodies = new ArrayList<>();

		Op op() { return definition.op(); }

		Signature signature() {
			return new Signature(op().isRoutineDefinition() ? op() : referenceDefinition(fields.getFirst()), fields.getFirst().name());
		}

		private Tile(ComputerBlockDefinition definition, int inputCount) {
			this.definition = definition;
			fields = new ArrayList<>(inputCount);
			for (int i = 0; i < definition.bodyCount(inputCount); i++)
				bodies.add(new ArrayList<>());
		}

		static Tile create(ComputerBlockDefinition definition, ComputerCatalog catalog) {
			// Procedures still start with just a name. The second slot is the repeatable template.
			return create(definition, catalog, definition.op() == Op.DEFINE_PROCEDURE || definition.op() == Op.CALL_PROCEDURE
				? 1 : definition.slots().size());
		}

		private static Tile create(ComputerBlockDefinition definition, ComputerCatalog catalog, int inputCount) {
			Tile tile = new Tile(definition, inputCount);
			Op op = definition.op();
			for (int i = 0; i < inputCount; i++) {
				Slot slot = definition.slot(i);
				Op kind = slot.socket().defaultStructure();
				var structure = kind == null ? null : catalog.structure(kind);
				if (structure != null) {
					int rows = op.isFrequencyBinding() ? 2 : 1;
					tile.fields.add(new Field(slot, create(structure, catalog, structure.slots().size() * rows)));
				} else if (i == 0 && slot.socket() == Socket.CHANNEL_LABEL && slot.initial() == null
					&& (op.isFrequencyBinding() || op == Op.SET_STOCK_FREQUENCY)) {
					String label = ScratchCanvas.text(op.isFrequencyBinding() ? "default_channel_name" : "default_network_name").getString();
					tile.fields.add(new Field(slot, new Datum(DataType.TEXT, label)));
				} else {
					tile.fields.add(Field.withDefault(slot));
				}
			}
			return tile;
		}

		Tile(Block block) {
			this(block.definition(), block.inputs().size());
			for (int i = 0; i < block.inputs().size(); i++)
				fields.add(new Field(definition.slot(i), element(block.inputs().get(i))));
			for (int i = 0; i < bodies.size(); i++)
				for (Block command : block.bodies().get(i))
					bodies.get(i).add(new Tile(command));
		}

		private Stream<Tile> commandsInStack() {
			return Stream.concat(Stream.of(this), bodies.stream().flatMap(List::stream).flatMap(Tile::commandsInStack));
		}

		private Stream<String> localNames() {
			return commandsInStack().filter(tile -> tile.op() == Op.DEFINE_VARIABLE)
				.map(Tile::declaredName).filter(name -> !name.isEmpty());
		}

		private Stream<String> parameterNames() {
			return fields.stream().skip(1).map(Field::name);
		}

		private void matchArguments(Tile routine) {
			while (fields.size() < routine.fields.size())
				fields.add(Field.withDefault(definition.slot(1)));
			// Never discard a plugged-in expression when switching to a shorter signature.
			while (fields.size() > routine.fields.size() && fields.getLast().value == null)
				fields.removeLast();
		}

		private void collectTiles(Set<Tile> tiles) {
			if (tiles.add(this))
				children().filter(Tile.class::isInstance).map(Tile.class::cast).forEach(child -> child.collectTiles(tiles));
		}

		private String declaredName() {
			return switch (op()) {
				case DEFINE_VARIABLE, DEFINE_PROCEDURE, DEFINE_FUNCTION, BROADCAST, DEFINE_FREQUENCY, BIND_FREQUENCY, SET_STOCK_FREQUENCY -> fields.getFirst().name();
				default -> "";
			};
		}

		@Nullable
		Op referenceDefinition(Field field) {
			if (field.isChannel())
				return field.slot.socket() == Socket.REDSTONE_CHANNEL ? Op.BIND_FREQUENCY : Op.SET_STOCK_FREQUENCY;
			if (field.slot.socket() == Socket.VARIABLE_NAME)
				return Op.DEFINE_VARIABLE;
			return switch (op()) {
				case VARIABLE -> Op.DEFINE_VARIABLE;
				case CALL_PROCEDURE -> field == fields.getFirst() ? Op.DEFINE_PROCEDURE : null;
				case CALL_FUNCTION -> field == fields.getFirst() ? Op.DEFINE_FUNCTION : null;
				case FUNCTION_PARAMETER -> Op.FUNCTION_PARAMETER;
				case ON_BROADCAST -> Op.BROADCAST;
				default -> null;
			};
		}

		boolean showsDropdown(Field field) {
			return field.isOrderResult() || field.isChannel() || field.usesVariableChoice()
				|| (!(field.value instanceof Tile) && referenceDefinition(field) != null);
		}

		private void replaceReference(DeclarationName before, String replacement) {
			Op target = before.parameter != null ? Op.FUNCTION_PARAMETER : nameFamily(before.tile.op());
			if (target == Op.DEFINE_VARIABLE && op().isRoutineDefinition() && before.scope == null
				&& localNames().anyMatch(before.name::equals))
				return;
			for (Field field : fields)
				if (referenceDefinition(field) == target && before.name.equals(field.name()))
					field.value = replacement.isEmpty() ? null : new Datum(field.isChannel() ? DataType.CHANNEL_NAME : DataType.TEXT, replacement);
			children().filter(Tile.class::isInstance).map(Tile.class::cast)
				.forEach(child -> child.replaceReference(before, replacement));
		}

		@Override
		public Block snapshot() {
			return new Block(definition, fields.stream().map(Field::snapshot).toList(),
				bodies.stream().map(body -> body.stream().map(Tile::snapshot).toList()).toList());
		}

		@Override
		public boolean contains(Tile tile) {
			if (tile == null)
				return false;
			return this == tile || children().anyMatch(child -> child.contains(tile));
		}

		@Override public int depth() { return (definition.isStartupHat() ? 0 : 1) + children().mapToInt(Element::depth).max().orElse(0); }
		@Override public int count() {
			if (definition.shape() != Shape.COMMAND)
				return 0;
			return definition.blockCost(fields.size())
				+ bodies.stream().flatMap(List::stream).mapToInt(Tile::count).sum();
		}
		@Override public int nodes() { return 1 + children().mapToInt(Element::nodes).sum(); }
		@Override public boolean isValue() { return definition.shape() != Shape.COMMAND; }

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

		Datum parseEntry(DataType editorType, String text) {
			// Generic operands support both typed numbers and full-length text.
			DataType preferred = editorType == DataType.TEXT && slot.socket() == Socket.VALUE ? slot.dataType() : editorType;
			DataType type = text.length() <= preferred.maxLength() && preferred.isValid(text) ? preferred : DataType.TEXT;
			return new Datum(type, text);
		}

		boolean isChannel() {
			return slot.socket().isChannel();
		}

		boolean isOrderResult() {
			return slot.socket() == Socket.ORDER_RESULT;
		}

		boolean usesVariableChoice() {
			return value instanceof Tile child && child.op() == Op.VARIABLE && slot.socket().defaultStructure() != null;
		}

		String selection() {
			if (value instanceof Tile child && child.op() == Op.VARIABLE)
				return child.fields.getFirst().name();
			return name();
		}

		void setSelection(String choice) {
			if (usesVariableChoice() && value instanceof Tile variable)
				variable.fields.getFirst().value = new Datum(DataType.TEXT, choice);
			else
				value = new Datum(isChannel() ? DataType.CHANNEL_NAME : DataType.TEXT, choice);
		}

		String name() {
			if (!(value instanceof Datum datum))
				return "";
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
			return stack.subList(index, stack.size()).stream();
		}

		@Override public boolean accepts(Element element) {
			return element instanceof Tile tile && tile.definition.shape() == Shape.COMMAND && tile.definition.isDeclaration() == declarations;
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
			return field.slot.isFixedName() || field.slot.socket() == Socket.CHANNEL_LABEL;
		}

		boolean isNameChoice() {
			return owner.showsDropdown(field) && !field.isOrderResult();
		}

		@Override
		public boolean accepts(Element element) {
			if (field.isOrderResult())
				return false;
			if (element instanceof Datum datum && datum.type == DataType.CHANNEL_NAME)
				return field.isChannel();
			if (owner.referenceDefinition(field) != null)
				return false;
			if ((field.slot.dataType() == DataType.STOCK_LINK) != (element instanceof Datum datum && datum.type == DataType.STOCK_LINK))
				return false;
			return isFixedName() ? element instanceof Datum : element.isValue();
		}

		Element storedValue(Element element) {
			return element instanceof Datum datum && field.slot.storesAsText(datum.type)
				? new Datum(DataType.TEXT, datum.text) : element;
		}

		@Override public void insert(Element element) { field.value = storedValue(element); }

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

	record LooseData(Element element, int x, int y) {
		DetachedValue snapshot() {
			return new DetachedValue(new CanvasPosition(x, y), element.snapshot());
		}
	}
}
