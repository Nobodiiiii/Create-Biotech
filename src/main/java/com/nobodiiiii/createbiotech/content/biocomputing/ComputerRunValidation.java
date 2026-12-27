package com.nobodiiiii.createbiotech.content.biocomputing;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerPlacementValidation.name;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.PlacementIssue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.Scalar;

/** Checks a whole program without evaluating any reporter, including user-defined functions. */
final class ComputerRunValidation {
	private static final int DUPLICATE = -1;
	private final ComputerCapacity capacity;
	private final LibrarySet libraries;
	private final List<PlacementIssue> issues;
	private final Map<String, Integer> functions = new HashMap<>();
	private final Map<String, Integer> procedures = new HashMap<>();

	private ComputerRunValidation(ComputerCapacity capacity, LibrarySet libraries, List<PlacementIssue> issues) {
		this.capacity = capacity;
		this.libraries = libraries;
		this.issues = issues;
	}

	static List<PlacementIssue> find(List<Block> commands, ComputerCapacity capacity, LibrarySet libraries) {
		var check = new ComputerRunValidation(capacity, libraries, ComputerPlacementValidation.find(commands));
		// Collect signatures first so forward references and same-named functions and procedures work.
		for (Block root : commands)
			if (root.op().isRoutineDefinition())
				check.signatures(root.op()).merge(name(root), root.inputs().size() - 1, (a, b) -> DUPLICATE);
		for (Block root : commands) {
			Set<String> parameters = root.op().isRoutineDefinition() ? check.definition(root) : Set.of();
			check.visit(root, root, parameters);
		}
		return check.issues;
	}

	private Map<String, Integer> signatures(Op op) {
		return op == Op.DEFINE_FUNCTION || op == Op.CALL_FUNCTION ? functions : procedures;
	}

	private Set<String> definition(Block root) {
		boolean function = root.op() == Op.DEFINE_FUNCTION;
		String name = name(root);
		if (!root.unfilled(0) && (name.isEmpty() || signatures(root.op()).get(name) == DUPLICATE))
			issues.add(new PlacementIssue(root, function ? Problem.FUNCTION_NAME : Problem.PROCEDURE_NAME, 0));
		Set<String> parameters = new HashSet<>();
		for (int i = 1; i < root.inputs().size(); i++)
			if (root.inputs().get(i) instanceof Literal parameter) {
				String value = parameter.text().strip();
				if (value.isEmpty() || !parameters.add(value))
					issues.add(new PlacementIssue(root, Problem.FUNCTION_PARAMETERS, i));
			}
		if (function && canFallThrough(root.bodies().getFirst()))
			issues.add(new PlacementIssue(root, Problem.MISSING_RETURN));
		return parameters;
	}

	// Single-arm conditions and cooldowns can skip their body. A later return can cover that path.
	private static boolean canFallThrough(List<Block> body) {
		for (Block command : body) {
			if (command.op() == Op.RETURN || command.op() == Op.STOP)
				return false;
			if (command.op() == Op.IF_ELSE && command.bodies().stream().noneMatch(ComputerRunValidation::canFallThrough))
				return false;
		}
		return true;
	}

	private void visit(Block block, Block root, Set<String> parameters) {
		if (!libraries.allows(block.definition()))
			issues.add(new PlacementIssue(block, Problem.UNAVAILABLE_BLOCK));
		switch (block.op()) {
			case CALL_FUNCTION, CALL_PROCEDURE -> {
				if (block.unfilled(0))
					break;
				boolean function = block.op() == Op.CALL_FUNCTION;
				String target = name(block);
				Integer arity = signatures(block.op()).get(target);
				if (arity == null || target.isEmpty())
					issues.add(new PlacementIssue(block, function ? Problem.UNKNOWN_FUNCTION : Problem.UNKNOWN_PROCEDURE, 0));
				else if (arity != DUPLICATE && arity != block.inputs().size() - 1)
					issues.add(new PlacementIssue(block, function ? Problem.FUNCTION_ARITY : Problem.PROCEDURE_ARITY));
			}
			case FUNCTION_PARAMETER -> {
				if (root.op().isRoutineDefinition() && !block.unfilled(0) && !parameters.contains(name(block)))
					issues.add(new PlacementIssue(block, Problem.PARAMETER_SCOPE, 0));
			}
			case DEFINE_VARIABLE, VARIABLE, SET, CHANGE, TOGGLE -> {
				if (!block.unfilled(0) && name(block).isEmpty())
					issues.add(new PlacementIssue(block, Problem.EMPTY_VARIABLE, 0));
			}
			case READ_INPUT_PORT, READ_INPUT_LINE, WHEN_INPUT_PORT_CHANGED -> port(block, capacity.inputPorts(), Problem.INPUT_PORT);
			case SET_LINE -> port(block, capacity.outputLines(), Problem.OUTPUT_LINE);
			case ORDER_ITEM -> {
				item(block, 0);
				quantity(block, 1);
				address(block, 2);
			}
			case ORDER_BATCH -> {
				orderItems(block);
				address(block, 1);
			}
			case STOCK_DETAILS, STOCK_COUNT, HAS_STOCK -> {
				if (block.inputs().getFirst() instanceof Block list && list.op() == Op.LIST) {
					for (int i = 0; i < list.inputs().size(); i++)
						stockFilter(list, i, block.op());
				} else
					stockFilter(block, 0, block.op());
			}
			default -> {}
		}
		for (int i = 0; i < block.inputs().size(); i++) {
			if (block.unfilled(i)) {
				Problem problem = missingInput(block.op(), i, root.op());
				issues.add(new PlacementIssue(block, problem, i));
				if (problem == Problem.MISSING_RETURN)
					issues.add(PlacementIssue.highlight(root, Problem.MISSING_RETURN));
			} else if (block.inputs().get(i) instanceof Block child)
				visit(child, root, parameters);
		}
		for (List<Block> body : block.bodies())
			for (Block child : body)
				visit(child, root, parameters);
	}

	private static Problem missingInput(Op op, int index, Op root) {
		return switch (op) {
			case DEFINE_FUNCTION -> index == 0 ? Problem.FUNCTION_NAME : Problem.FUNCTION_PARAMETERS;
			case DEFINE_PROCEDURE -> index == 0 ? Problem.PROCEDURE_NAME : Problem.FUNCTION_PARAMETERS;
			case DEFINE_VARIABLE, VARIABLE, SET, CHANGE, TOGGLE -> index == 0 ? Problem.EMPTY_VARIABLE : Problem.EMPTY_INPUT;
			case RETURN -> root == Op.DEFINE_FUNCTION ? Problem.MISSING_RETURN : Problem.EMPTY_INPUT;
			default -> Problem.EMPTY_INPUT;
		};
	}

	private void port(Block block, int limit, Problem problem) {
		if (block.inputs().getFirst() instanceof Literal port
			&& !ComputerRuntime.validIndex(new Scalar(port.text(), port.type()).tryNumber(false), limit))
			issues.add(new PlacementIssue(block, problem, 0));
	}

	private void address(Block block, int index) {
		if (block.inputs().get(index) instanceof Literal address && address.text().isBlank())
			issues.add(new PlacementIssue(block, Problem.ADDRESS, index));
	}

	private void quantity(Block block, int index) {
		if (block.inputs().get(index) instanceof Literal amount
			&& ComputerRuntime.orderQuantity(new Scalar(amount.text(), amount.type())) < 1)
			issues.add(new PlacementIssue(block, Problem.QUANTITY, index));
	}

	private void stockFilter(Block block, int index, Op op) {
		// Count queries ignore blank filters. Stock details require every entry to be an item or tag.
		if (op == Op.STOCK_DETAILS || block.inputs().get(index) instanceof Literal filter && !filter.text().isBlank())
			item(block, index);
	}

	private void item(Block block, int index) {
		if (block.inputs().get(index) instanceof Literal item) {
			String reference = item.text().strip();
			if (ComputerItemReference.parseTag(reference, false) == null && ComputerItemReference.read(reference, false).isEmpty())
				issues.add(new PlacementIssue(block, Problem.ITEM, index));
		}
	}

	private void orderItems(Block order) {
		Input items = order.inputs().getFirst();
		if (items instanceof Literal single) {
			if (single.text().isBlank())
				issues.add(new PlacementIssue(order, Problem.ORDER_ITEMS, 0));
			else
				item(order, 0);
		} else if (items instanceof Block map && map.op() == Op.MAP) {
			boolean empty = true;
			for (int i = 0; i < map.inputs().size(); i += 2) {
				Input key = map.inputs().get(i);
				// Blank rows are ignored, and a computed key may turn out to be blank too.
				if (key instanceof Literal literal && literal.text().isBlank())
					continue;
				empty = false;
				if (key instanceof Literal) {
					item(map, i);
					quantity(map, i + 1);
				}
			}
			if (empty)
				issues.add(new PlacementIssue(map, Problem.ORDER_ITEMS));
		} else if (items instanceof Block list && list.op() == Op.LIST) {
			// The runtime converts a list of [item, quantity] pairs to a map, keeping the last
			// quantity for each key. Only check that conversion if its keys are all known.
			Map<String, Block> rows = new LinkedHashMap<>();
			for (Input entry : list.inputs()) {
				if (entry instanceof Literal || entry instanceof Block pair && pair.op() == Op.LIST && pair.inputs().size() != 2) {
					issues.add(new PlacementIssue(list, Problem.ORDER_ITEMS));
					return;
				}
				if (!(entry instanceof Block pair) || pair.op() != Op.LIST || !(pair.inputs().getFirst() instanceof Literal key))
					return;
				if (!key.text().isBlank())
					rows.put(key.text(), pair);
			}
			if (rows.isEmpty())
				issues.add(new PlacementIssue(list, Problem.ORDER_ITEMS));
			for (Block pair : rows.values()) {
				item(pair, 0);
				quantity(pair, 1);
			}
		}
	}
}
