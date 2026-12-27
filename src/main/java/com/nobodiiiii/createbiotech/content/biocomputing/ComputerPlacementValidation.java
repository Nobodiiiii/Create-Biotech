package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.PlacementIssue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;

/** Shared by the editor, the start checks and the synchronous function interpreter. */
final class ComputerPlacementValidation {
	private ComputerPlacementValidation() {}

	enum Step { RETURN, BRANCH, IMMEDIATE, FORBIDDEN }

	static Step step(Op op) {
		// A timed pulse and a cooldown gate both complete synchronously. Only
		// commands requiring the script scheduler cannot run inside a reporter.
		if (op.isLoop())
			return Step.FORBIDDEN;
		return switch (op) {
			case RETURN -> Step.RETURN;
			case IF, IF_ELSE, COOLDOWN -> Step.BRANCH;
			case WAIT, WAIT_UNTIL, WAIT_STABLE, CALL_PROCEDURE, BREAK_LOOP -> Step.FORBIDDEN;
			default -> Step.IMMEDIATE;
		};
	}

	private record Call(Block site, Function target) {}

	private static final class Function {
		final Block definition;
		final List<PlacementIssue> forbidden = new ArrayList<>();
		final List<Call> calls = new ArrayList<>();
		final List<Function> callers = new ArrayList<>();
		boolean visited;
		int next;
		int component = -1;

		Function(Block definition) { this.definition = definition; }
	}

	static String name(Block block) {
		return block.inputs().getFirst() instanceof Literal literal ? literal.text().strip() : "";
	}

	static List<PlacementIssue> find(List<Block> commands) {
		List<Function> definitions = new ArrayList<>();
		Map<String, Function> functions = new LinkedHashMap<>();
		List<PlacementIssue> result = new ArrayList<>();
		for (Block command : commands) {
			if (command.op() != Op.DEFINE_FUNCTION) {
				collect(command, command.op(), false, false, null, functions, result);
				continue;
			}
			// Even an unnamed or duplicate definition needs immediate body validation.
			Function function = new Function(command);
			definitions.add(function);
			String name = name(command);
			if (!name.isEmpty())
				functions.putIfAbsent(name, function);
		}
		if (definitions.isEmpty())
			return result;
		for (Function function : definitions)
			for (Block command : function.definition.bodies().getFirst())
				collect(command, Op.DEFINE_FUNCTION, false, false, function, functions, function.forbidden);

		assignComponents(definitions);
		for (Function function : definitions) {
			int start = result.size();
			result.addAll(function.forbidden);
			// Only calls within a strongly connected component are recursive.
			for (Call call : function.calls)
				if (call.target.component == function.component)
					result.add(new PlacementIssue(call.site, Problem.FUNCTION_RECURSION));
			if (result.size() > start)
				result.add(PlacementIssue.highlight(function.definition, result.get(start).problem()));
		}
		return result;
	}

	private static void assignComponents(List<Function> definitions) {
		// Iterative Kosaraju traversal: a long chain of separate definitions can be
		// much deeper than the maximum nesting depth of any one block tree.
		Deque<Function> order = new ArrayDeque<>();
		Deque<Function> stack = new ArrayDeque<>();
		for (Function root : definitions) {
			if (root.visited)
				continue;
			root.visited = true;
			stack.push(root);
			while (!stack.isEmpty()) {
				Function current = stack.peek();
				if (current.next == current.calls.size()) {
					order.push(stack.pop());
					continue;
				}
				Function next = current.calls.get(current.next++).target;
				if (!next.visited) {
					next.visited = true;
					stack.push(next);
				}
			}
		}
		int component = 0;
		for (Function root : order) {
			if (root.component >= 0)
				continue;
			root.component = component;
			stack.push(root);
			while (!stack.isEmpty()) {
				for (Function caller : stack.pop().callers) {
					if (caller.component >= 0)
						continue;
					caller.component = component;
					stack.push(caller);
				}
			}
			component++;
		}
	}

	private static void collect(Block block, Op root, boolean inLoop, boolean inIteration, @Nullable Function owner,
		Map<String, Function> functions, List<PlacementIssue> issues) {
		Problem scope = block.op().scopeProblem(root, inLoop, inIteration);
		if (scope != null)
			issues.add(new PlacementIssue(block, scope));
		else if (owner != null && block.definition().shape() == Shape.COMMAND && step(block.op()) == Step.FORBIDDEN)
			issues.add(new PlacementIssue(block, Problem.FUNCTION_COMMAND));
		if (owner != null && block.op() == Op.CALL_FUNCTION) {
			Function target = functions.get(name(block));
			if (target != null) {
				owner.calls.add(new Call(block, target));
				target.callers.add(owner);
			}
		}
		// Arguments run in the caller, so f(f(x)) outside f is not a self-call.
		for (Input input : block.inputs())
			if (input instanceof Block child)
				collect(child, root, inLoop, inIteration, owner, functions, issues);
		// A loop covers its body, not its inputs or a separate procedure it calls.
		boolean bodyInLoop = inLoop || block.op().isLoop();
		boolean bodyInIteration = inIteration || block.op() == Op.FOR_EACH;
		for (List<Block> body : block.bodies())
			for (Block command : body)
				collect(command, root, bodyInLoop, bodyInIteration, owner, functions, issues);
	}
}
