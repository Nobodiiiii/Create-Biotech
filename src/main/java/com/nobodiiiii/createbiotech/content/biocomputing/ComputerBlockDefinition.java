package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Hint;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.TimeUnit;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** One resolved mode. No runtime lookup is needed to execute or validate its sockets. */
public record ComputerBlockDefinition(Saved saved, Op op, ResourceLocation operationId,
	ComputerLibrary library, List<Slot> slots, int bodyCount,
	Hint result, Component name, Component label, Component caption, int color, boolean compact,
	@Nullable TimeUnit timeUnit, @Nullable ComputerExpression expression, @Nullable ComputerOperations.Operation extension,
	Map<String, String> parameters) {

	public static final int MAX_ID = 160;
	public static final int MAX_MODE = 48;
	static final Pattern LOCAL_ID = Pattern.compile("[a-z0-9_.-]{1,48}");

	/** Only stable identity and structural information travel with a program. Never trust executable metadata from it. */
	public record Saved(ResourceLocation id, String mode, Shape shape, boolean declaration) {
		public Saved {
			if (id.toString().length() > MAX_ID || id.getPath().isEmpty() || !mode.isEmpty() && !LOCAL_ID.matcher(mode).matches()
				|| declaration && shape != Shape.COMMAND)
				throw new IllegalArgumentException("Invalid computer block " + id + "/" + mode);
		}
	}

	public ComputerBlockDefinition {
		slots = List.copyOf(slots);
		parameters = Map.copyOf(parameters);
	}

	public ResourceLocation id() { return saved.id(); }
	public Shape shape() { return saved.shape(); }
	public boolean isDeclaration() { return saved.declaration(); }
	public boolean missing() { return op == Op.MISSING; }

	/** A missing startup definition must still fit the original workspace's depth and step limits. */
	public boolean isStartupHat() {
		return op == Op.STARTUP || missing() && saved.equals(ComputerCatalog.STARTUP) && slots.isEmpty() && bodyCount == 1;
	}

	public boolean requiresStockAccess() { return op == Op.SET_STOCK_FREQUENCY || op.hasStockNetworkInput(); }
	public Slot slot(int index) {
		if (op.isFunctionSignature())
			return slots.get(index == 0 ? 0 : 1);
		return slots.get(op.hasVariableInputs() ? index % slots.size() : index);
	}
	public int bodyCount(int inputs) { return op.hasVariableInputs() ? op.bodyCount(inputs) : bodyCount; }
	public int blockCost(int inputs) {
		if (shape() != Shape.COMMAND)
			return 0;
		if (!missing())
			return op.blockCost(inputs);
		// A missing variable-branch command still consumes the workspace budget.
		return Math.max(1, bodyCount - 1);
	}
	public boolean fits(int inputs, int bodies) {
		return (op.hasVariableInputs() ? op.acceptsInputCount(inputs) : inputs == slots.size()) && bodies == bodyCount(inputs);
	}

	static ComputerBlockDefinition missing(Saved saved, int inputs, int bodies, ComputerLibrary core) {
		String id = saved.id().toString() + (saved.mode().isEmpty() ? "" : " (" + saved.mode() + ")");
		Component name = Component.translatable("create_biotech.biocomputing.scratch.missing_block", id);
		Slot generic = new Slot("unknown", Socket.VALUE, null, DataType.TEXT, Hint.ANY);
		return new ComputerBlockDefinition(saved, Op.MISSING, ComputerCatalog.id("missing"), core, Collections.nCopies(inputs, generic), bodies,
			saved.shape() == Shape.BOOLEAN ? Hint.BOOLEAN : Hint.ANY, name, name, Component.empty(), 0xffbe4343, false,
			null, null, null, Map.of());
	}
}
