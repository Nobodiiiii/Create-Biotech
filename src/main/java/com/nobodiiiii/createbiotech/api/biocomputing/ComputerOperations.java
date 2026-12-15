package com.nobodiiiii.createbiotech.api.biocomputing;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;

import org.jetbrains.annotations.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;

/**
 * Register during common setup, before server data loading. A data pack supplies
 * the presentation, literal defaults and library. Callbacks only run on the server thread.
 * Addons are responsible for checking permissions for their own world interactions.
 */
public final class ComputerOperations {
	public static final int MAX_INPUTS = 16;
	private static final Map<ResourceLocation, Operation> OPERATIONS = new HashMap<>();
	private static boolean sealed;

	private ComputerOperations() {}

	public enum Type { NUMBER, TEXT, BOOLEAN, ITEM, ITEM_TAG }

	/** A scalar after the interpreter's normal conversions. */
	public record Value(Type type, String text) {
		public Value {
			Objects.requireNonNull(type);
			Objects.requireNonNull(text);
			if (type == Type.NUMBER && !Double.isFinite(Double.parseDouble(text)))
				throw new IllegalArgumentException("A finite number is required");
			if (type == Type.BOOLEAN && !text.equals("true") && !text.equals("false"))
				throw new IllegalArgumentException("A boolean is required");
		}

		public static Value number(double value) { return new Value(Type.NUMBER, Double.toString(value)); }
		public static Value text(String value) { return new Value(Type.TEXT, value); }
		public static Value bool(boolean value) { return new Value(Type.BOOLEAN, Boolean.toString(value)); }
		public double asNumber() { return Double.parseDouble(text); }
		public boolean asBoolean() { return Boolean.parseBoolean(text); }
	}

	public record Context(ServerLevel level, BlockPos position, @Nullable UUID operator,
		List<Value> inputs, Map<String, String> parameters) {
		public Context {
			Objects.requireNonNull(level);
			position = position.immutable();
			inputs = List.copyOf(inputs);
			parameters = Map.copyOf(parameters);
		}
	}

	public record Operation(List<Type> inputs, @Nullable Type result, Function<Context, Value> handler) {
		public Operation {
			inputs = List.copyOf(inputs);
			if (inputs.size() > MAX_INPUTS)
				throw new IllegalArgumentException("At most " + MAX_INPUTS + " computer operation inputs");
			Objects.requireNonNull(handler);
		}
	}

	public static void registerReporter(ResourceLocation id, List<Type> inputs, Type result, Function<Context, Value> handler) {
		register(id, new Operation(inputs, Objects.requireNonNull(result), handler));
	}

	public static void registerCommand(ResourceLocation id, List<Type> inputs, Consumer<Context> handler) {
		Objects.requireNonNull(handler);
		register(id, new Operation(inputs, null, context -> {
			handler.accept(context);
			return null;
		}));
	}

	private static synchronized void register(ResourceLocation id, Operation operation) {
		if (sealed)
			throw new IllegalStateException("Register computer operations before the first data reload");
		if (id.getNamespace().equals("create_biotech") || OPERATIONS.putIfAbsent(id, operation) != null)
			throw new IllegalArgumentException("Reserved or duplicate computer operation " + id);
	}

	/** Internal handoff to the data loader. Registrations persist across worlds. */
	public static synchronized Map<ResourceLocation, Operation> freeze() {
		sealed = true;
		return Map.copyOf(OPERATIONS);
	}
}
