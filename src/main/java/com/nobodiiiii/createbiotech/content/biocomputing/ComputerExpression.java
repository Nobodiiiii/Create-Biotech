package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;
import java.util.function.IntFunction;

import com.google.gson.JsonElement;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.Scalar;

/** Bounded trees of pure primitives only. No named block references, loops or indirect calls. */
final class ComputerExpression {
	private static final int MAX_NODES = 64;
	private static final int MAX_DEPTH = 10;
	private final Node root;
	private final String source;
	private final int inputs;
	private final boolean bool;

	private ComputerExpression(Node root, int inputs, boolean bool, String source) {
		this.source = source;
		this.root = root;
		this.inputs = inputs;
		this.bool = bool;
	}

	static ComputerExpression compile(JsonElement expression, List<Slot> slots, Shape shape) {
		return new ComputerExpression(new Compiler(slots).compile(expression, 1), slots.size(), shape == Shape.BOOLEAN, expression.toString());
	}

	boolean sameCode(ComputerExpression other) {
		return other != null && source.equals(other.source);
	}

	ComputerValue evaluate(IntFunction<ComputerValue> source, Runnable charge) {
		// Preserve short-circuit semantics and sample a plugged-in random or I/O reporter at most once.
		ComputerValue[] memo = new ComputerValue[inputs];
		ComputerValue result = root.evaluate(index -> {
			if (memo[index] == null)
				memo[index] = source.apply(index);
			return memo[index];
		}, charge);
		return bool ? new Scalar(Boolean.toString(result.asBoolean()), DataType.BOOLEAN) : result;
	}

	@FunctionalInterface
	private interface Node {
		ComputerValue evaluate(IntFunction<ComputerValue> inputs, Runnable charge);
	}

	private static final class Compiler {
		private final List<Slot> slots;
		private int remaining = MAX_NODES;

		Compiler(List<Slot> slots) { this.slots = slots; }

		Node compile(JsonElement element, int depth) {
			if (element == null || depth > MAX_DEPTH || remaining-- <= 0)
				throw new IllegalArgumentException("Missing or oversized expression");
			if (element.isJsonPrimitive()) {
				var literal = element.getAsJsonPrimitive();
				DataType type = literal.isBoolean() ? DataType.BOOLEAN : literal.isNumber() ? DataType.NUMBER : DataType.TEXT;
				var checked = new ComputerProgram.Literal(literal.getAsString(), type);
				ComputerValue constant = new Scalar(checked.text(), type);
				return (inputs, charge) -> constant;
			}
			var object = element.getAsJsonObject();
			if (object.has("input")) {
				if (object.size() != 1)
					throw new IllegalArgumentException("An input reference cannot contain an operation");
				String key = object.get("input").getAsString();
				for (int i = 0; i < slots.size(); i++)
					if (slots.get(i).id().equals(key)) {
						int index = i;
						return (inputs, charge) -> inputs.apply(index);
					}
				throw new IllegalArgumentException("Unknown expression input " + key);
			}
			if (!object.has("op") || !object.has("args"))
				throw new IllegalArgumentException("An expression call needs op and args");
			var op = ComputerCatalogLoader.nativeOperation(ComputerCatalogLoader.resource(object.get("op").getAsString()));
			var args = object.getAsJsonArray("args");
			if (!isPure(op) || args == null || args.size() != op.sockets().size())
				throw new IllegalArgumentException("Unsupported expression operation or arity: " + op);
			Node[] children = new Node[args.size()];
			for (int i = 0; i < children.length; i++)
				children[i] = compile(args.get(i), depth + 1);
			return (inputs, charge) -> {
				charge.run();
				return ComputerRuntime.pure(op, index -> children[index].evaluate(inputs, charge));
			};
		}

		private static boolean isPure(Op op) {
			return switch (op) {
				case ADD, SUBTRACT, MULTIPLY, DIVIDE, MOD, ROUND, FLOOR, CEIL, ABS, MIN, MAX, CLAMP, MAP_RANGE,
					POWER, SQRT, SIN, COS, TAN, PI, E, LERP, LERP_ANGLE, LN, LOG10, LOG2, EXP, LOG,
					ASIN, ACOS, ATAN, ATAN2, TO_RADIANS, TO_DEGREES,
					EQUALS, NOT_EQUALS, LESS, LESS_EQUAL, GREATER, GREATER_EQUAL,
					AND, OR, NOT, XOR, JOIN, FORMAT_NUMBER, PROGRESS_BAR, LENGTH, TEXT_EQUALS, CONTAINS, SUBSTRING,
					REPLACE_TEXT, PARSE_NUMBER, TO_NUMBER, TO_TEXT, TO_BOOLEAN -> true;
				default -> false;
			};
		}
	}
}
