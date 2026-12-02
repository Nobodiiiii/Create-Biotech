package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonNull;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedStack;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DetachedValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;

/** Bounded clipboard JSON import/export for sharing Scratch programs. */
public final class ComputerProgramJson {
	private static final String FORMAT_ID = "create_biotech.scratch";
	// Includes explicit type keys and worst-case escaping for all literal slots.
	private static final int MAX_JSON_LENGTH = 2 * 1024 * 1024;
	private static final Gson GSON = new GsonBuilder().disableHtmlEscaping().create();

	private ComputerProgramJson() {}

	public static String toJson(ComputerProgram program) {
		JsonObject root = new JsonObject();
		root.addProperty("format", FORMAT_ID);
		root.addProperty("version", ComputerProgram.FORMAT_VERSION);
		JsonArray commands = writeCommands(program.commands());
		program.declarationPositions().forEach((index, pos) -> {
			JsonObject command = commands.get(index).getAsJsonObject();
			command.addProperty("x", pos.x());
			command.addProperty("y", pos.y());
		});
		root.add("commands", commands);
		if (!program.detachedStacks().isEmpty()) {
			JsonArray detached = new JsonArray();
			for (DetachedStack stack : program.detachedStacks()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("x", stack.position().x());
				entry.addProperty("y", stack.position().y());
				entry.add("commands", writeCommands(stack.commands()));
				detached.add(entry);
			}
			root.add("detachedStacks", detached);
		}
		if (!program.detachedValues().isEmpty()) {
			JsonArray values = new JsonArray();
			for (DetachedValue value : program.detachedValues()) {
				JsonObject entry = new JsonObject();
				entry.addProperty("x", value.position().x());
				entry.addProperty("y", value.position().y());
				entry.add("value", writeInput(value.value()));
				values.add(entry);
			}
			root.add("detachedValues", values);
		}
		return GSON.toJson(root);
	}

	public static Optional<ComputerProgram> fromJson(String json) {
		if (json == null || json.isBlank() || json.length() > MAX_JSON_LENGTH)
			return Optional.empty();
		try {
			JsonElement parsed = JsonParser.parseString(json);
			if (!parsed.isJsonObject())
				return Optional.empty();
			JsonObject root = parsed.getAsJsonObject();
			if (!FORMAT_ID.equals(stringOrNull(root.get("format"))))
				return Optional.empty();
			JsonElement version = root.get("version");
			if (version == null || !version.isJsonPrimitive() || !version.getAsJsonPrimitive().isNumber())
				return Optional.empty();
			if (version.getAsBigDecimal().intValueExact() != ComputerProgram.FORMAT_VERSION)
				return Optional.empty();
			JsonElement commands = root.get("commands");
			if (commands == null || !commands.isJsonArray())
				return Optional.empty();
			Reader reader = new Reader();
			JsonArray entries = commands.getAsJsonArray();
			List<Block> blocks = reader.commands(entries, 1);
			Map<Integer, CanvasPosition> positions = new HashMap<>();
			for (int i = 0; i < blocks.size(); i++) {
				JsonObject entry = entries.get(i).getAsJsonObject();
				if (blocks.get(i).op().isDeclaration() && entry.has("x") && entry.has("y"))
					positions.put(i, readPosition(entry));
			}
			List<DetachedStack> stacks = new ArrayList<>();
			if (root.has("detachedStacks")) {
				JsonArray detached = root.get("detachedStacks").getAsJsonArray();
				if (detached.size() > reader.remaining)
					return Optional.empty();
				for (JsonElement element : detached) {
					JsonObject entry = element.getAsJsonObject();
					if (!entry.has("x") || !entry.has("y") || !entry.has("commands"))
						return Optional.empty();
					stacks.add(new DetachedStack(readPosition(entry), reader.commands(entry.get("commands").getAsJsonArray(), 1)));
				}
			}
			List<DetachedValue> values = new ArrayList<>();
			if (root.has("detachedValues")) {
				JsonArray detached = root.get("detachedValues").getAsJsonArray();
				if (detached.size() > ComputerProgram.MAX_BLOCKS)
					return Optional.empty();
				for (JsonElement element : detached) {
					JsonObject entry = element.getAsJsonObject();
					if (!entry.has("x") || !entry.has("y") || !entry.has("value"))
						return Optional.empty();
					values.add(new DetachedValue(readPosition(entry), reader.input(entry.get("value"), 1)));
				}
			}
			return Optional.of(new ComputerProgram(blocks, positions, stacks, values));
		} catch (JsonParseException | IllegalArgumentException | IllegalStateException | UnsupportedOperationException | ArithmeticException ignored) {
			return Optional.empty();
		}
	}

	private static CanvasPosition readPosition(JsonObject entry) {
		return new CanvasPosition(entry.get("x").getAsBigDecimal().intValueExact(), entry.get("y").getAsBigDecimal().intValueExact());
	}

	private static JsonArray writeCommands(List<Block> commands) {
		JsonArray array = new JsonArray();
		for (Block command : commands)
			array.add(writeBlock(command));
		return array;
	}

	private static JsonObject writeBlock(Block block) {
		JsonObject obj = new JsonObject();
		obj.addProperty("op", block.op().key());
		if (!block.inputs().isEmpty()) {
			JsonArray inputs = new JsonArray();
			for (Input input : block.inputs())
				inputs.add(writeInput(input));
			obj.add("inputs", inputs);
		}
		if (!block.bodies().isEmpty()) {
			JsonArray bodies = new JsonArray();
			for (List<Block> body : block.bodies())
				bodies.add(writeCommands(body));
			obj.add("bodies", bodies);
		}
		return obj;
	}

	private static String stringOrNull(JsonElement element) {
		return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()
			? element.getAsString() : null;
	}

	private static JsonElement writeInput(Input input) {
		return switch (input) {
			case Literal literal -> {
				JsonObject data = new JsonObject();
				data.addProperty("type", literal.type().key());
				data.addProperty("value", literal.text());
				yield data;
			}
			case Block reporter -> writeBlock(reporter);
			case EmptyInput ignored -> JsonNull.INSTANCE;
		};
	}

	private static final class Reader {
		private int remaining = ComputerProgram.MAX_BLOCKS;

		private List<Block> commands(JsonArray array, int depth) {
			if (array.size() > remaining)
				throw new IllegalArgumentException("Too many commands");
			List<Block> commands = new ArrayList<>(array.size());
			for (JsonElement element : array) {
				if (!element.isJsonObject())
					throw new IllegalArgumentException("Expected command object");
				commands.add(block(element.getAsJsonObject(), depth));
			}
			return commands;
		}

		private Block block(JsonObject obj, int depth) {
			if (depth > ComputerProgram.MAX_DEPTH || remaining-- <= 0)
				throw new IllegalArgumentException("Program exceeds block or depth limit");
			Op op = Op.byKey(stringOrNull(obj.get("op")));
			if (op == null)
				throw new IllegalArgumentException("Unknown op");

			JsonElement inputsEl = obj.get("inputs");
			if (inputsEl != null && !inputsEl.isJsonArray())
				throw new IllegalArgumentException("Expected input array");
			JsonArray inputArray = inputsEl == null ? null : inputsEl.getAsJsonArray();
			int inputCount = inputArray == null ? 0 : inputArray.size();
			if (!op.acceptsInputCount(inputCount))
				throw new IllegalArgumentException("Mismatched input count");
			remaining -= op.blockCost(inputCount) - 1;
			if (remaining < 0)
				throw new IllegalArgumentException("Too many conditional branches");
			List<Input> inputs = new ArrayList<>(inputCount);
			if (inputArray != null)
				for (JsonElement element : inputArray)
					inputs.add(input(element, depth + 1));

			List<List<Block>> bodies = new ArrayList<>(op.bodyCount(inputCount));
			JsonElement bodiesEl = obj.get("bodies");
			if (op.bodyCount(inputCount) == 0) {
				if (bodiesEl != null && (!bodiesEl.isJsonArray() || !bodiesEl.getAsJsonArray().isEmpty()))
					throw new IllegalArgumentException("Unexpected bodies");
			} else {
				if (bodiesEl == null || !bodiesEl.isJsonArray() || bodiesEl.getAsJsonArray().size() != op.bodyCount(inputCount))
					throw new IllegalArgumentException("Mismatched body count");
				for (JsonElement element : bodiesEl.getAsJsonArray()) {
					if (!element.isJsonArray())
						throw new IllegalArgumentException("Expected body array");
					bodies.add(commands(element.getAsJsonArray(), depth + 1));
				}
			}
			return new Block(op, inputs, bodies);
		}

		private Input input(JsonElement element, int depth) {
			if (element.isJsonNull())
				return EmptyInput.INSTANCE;
			JsonObject data = element.getAsJsonObject();
			String type = stringOrNull(data.get("type"));
			return type == null ? block(data, depth) : new Literal(stringOrNull(data.get("value")), DataType.byKey(type));
		}
	}
}
