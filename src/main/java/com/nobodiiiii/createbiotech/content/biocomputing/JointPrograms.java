package com.nobodiiiii.createbiotech.content.biocomputing;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.id;
import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.bool;
import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.numeric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;

/** The same immutable workspace as the computer, with a bounded, synchronous pass for each joint. */
public final class JointPrograms {
	public static final ComputerCapacity CAPACITY = new ComputerCapacity(128, 0, 0, 0, 0);
	public static final int MAX_NODES = 512;
	private static final JointPalette PALETTE = new JointPalette();
	private static final Map<ComputerCatalog, ComputerCatalog> CATALOGS = new WeakHashMap<>();

	private JointPrograms() {}

	/** Keep the two logical sides independent, including when they have the same revision number. */
	public static synchronized ComputerCatalog catalog(ComputerCatalog base) {
		return PALETTE.owns(base) ? base : CATALOGS.computeIfAbsent(base, PALETTE::derive);
	}

	/** A legacy stack maps to a declaration with one body. The canvas auto-positions unplaced hats. */
	public static ComputerProgram migrate(JointProgram legacy, ComputerCatalog base) {
		if (legacy.rules().isEmpty()) return ComputerProgram.EMPTY;
		ComputerCatalog catalog = catalog(base);
		List<Block> commands = new ArrayList<>();
		for (var rule : legacy.rules()) {
			List<Block> body = new ArrayList<>();
			for (var command : rule.commands()) {
				var action = new Saved(id("joint/action/" + JointPalette.key(command.op())), "", Shape.COMMAND, false);
				var value = new Literal(Integer.toString(command.value()), DataType.NUMBER);
				List<Input> inputs = !command.op().takesValue() ? List.of() : command.op().wave()
					? List.of(value, new Literal(Integer.toString(command.period()), DataType.NUMBER)) : List.of(value);
				body.add(catalog.bind(action, inputs, List.of()));
			}
			var hat = new Saved(id("joint/event/" + JointPalette.key(rule.event())), "", Shape.COMMAND, true);
			commands.add(catalog.bind(hat, List.of(), List.of(body)));
		}
		return new ComputerProgram(commands, Map.of(), List.of(), List.of());
	}

	/** Preserve missing definitions while waiting for a catalog reload, but never execute them. */
	public static boolean bounded(ComputerProgram program) {
		return new Check(Mode.LOAD).accepts(program);
	}

	public static boolean valid(ComputerProgram program) {
		return new Check(Mode.SAVE).accepts(program);
	}

	/** For the editor badge. Stop after the first node beyond the limit. */
	public static int nodeCount(ComputerProgram program) {
		var counter = new Check(Mode.COUNT);
		counter.accepts(program);
		return MAX_NODES - counter.remaining;
	}

	private enum Mode { COUNT, LOAD, SAVE }

	/** Literals and unfilled sockets also cost a node. Incomplete drafts can still round-trip. */
	private static final class Check {
		private final Mode mode;
		private int remaining = MAX_NODES;

		Check(Mode mode) {
			this.mode = mode;
		}

		boolean accepts(ComputerProgram program) {
			if (program == null || !stack(program.commands())) return false;
			for (var detached : program.detachedStacks())
				if (!stack(detached.commands())) return false;
			for (var detached : program.detachedValues())
				if (!node(detached.value())) return false;
			return mode == Mode.COUNT || program.fits(CAPACITY.stepBlocks());
		}

		boolean stack(List<Block> commands) {
			for (Block block : commands)
				if (!node(block)) return false;
			return true;
		}

		boolean node(Input input) {
			if (--remaining < 0) return false;
			if (input instanceof Literal literal)
				return mode == Mode.COUNT || JointPalette.literal(literal.type());
			if (!(input instanceof Block block)) return input == EmptyInput.INSTANCE;
			if (mode != Mode.COUNT && !(mode == Mode.LOAD && block.definition().missing())
				&& !PALETTE.allows(block.definition())) return false;
			for (var field : block.inputs())
				if (!node(field)) return false;
			for (var body : block.bodies())
				if (!stack(body)) return false;
			return true;
		}
	}

	/** Validate once when binding. Detached code is kept on the canvas but never scheduled. */
	public static JointProgram.Output evaluate(ComputerProgram program, JointProgram.Input input) {
		if (program.commands().isEmpty()) return JointProgram.NATIVE;
		return new Frame(input).run(program);
	}

	private static final class Frame {
		private final JointProgram.Input input;
		private final JointProgram.Drive drive;
		private final Map<String, ComputerValue> variables = new HashMap<>();
		private int remaining = MAX_NODES;

		Frame(JointProgram.Input input) {
			this.input = input;
			this.drive = new JointProgram.Drive(input);
		}

		JointProgram.Output run(ComputerProgram program) {
			for (Block hat : program.commands()) {
				var event = PALETTE.events.get(hat.definition());
				if (event == null || --remaining < 0) return JointProgram.NATIVE;
				if (event.matches(input)) execute(hat.bodies().getFirst());
			}
			return remaining < 0 ? JointProgram.NATIVE : drive.output();
		}

		private void execute(List<Block> body) {
			for (Block block : body) {
				if (--remaining < 0) return;
				if (!PALETTE.allows(block.definition())) continue;
				try {
					switch (block.op()) {
						case IF, IF_ELSE -> {
							int index = 0;
							while (index < block.inputs().size() && !value(block, index).asBoolean()) index++;
							if (index < block.bodies().size()) execute(block.bodies().get(index));
						}
						case DEFINE_VARIABLE, SET, CHANGE, TOGGLE -> assign(block);
						case JOINT_ACTION -> {
							var op = PALETTE.actions.get(block.definition());
							if (op != null)
								drive.apply(op, op.takesValue() ? value(block, 0).asNumber() : 0,
									op.wave() ? value(block, 1).asNumber() : 0);
						}
						default -> { /* No I/O or extension dispatch in a joint. */ }
					}
				} catch (Incomplete | ComputerRuntime.InvalidInput | ComputerValue.LimitExceeded ignored) {
					// A missing socket or invalid expression cancels just this instruction, never the limb.
				}
			}
		}

		private void assign(Block block) {
			String key = ComputerPlacementValidation.name(block);
			if (key.isEmpty()) throw Incomplete.INSTANCE;
			ComputerValue previous = variables.getOrDefault(key, ComputerValue.Missing.INSTANCE);
			ComputerValue next = switch (block.op()) {
				case CHANGE -> numeric(previous.asNumber() + value(block, 1).asNumber());
				case TOGGLE -> bool(!previous.asBoolean());
				default -> value(block, 1);
			};
			variables.put(key, next);
		}

		private ComputerValue value(Block parent, int index) {
			if (--remaining < 0) throw Incomplete.INSTANCE;
			Input field = parent.inputs().get(index);
			if (field instanceof Literal literal && JointPalette.literal(literal.type()))
				return new ComputerValue.Scalar(literal.text(), literal.type());
			if (!(field instanceof Block block) || !PALETTE.allows(block.definition())) throw Incomplete.INSTANCE;
			return switch (block.op()) {
				case JOINT_INPUT -> PALETTE.inputs.get(block.definition()).apply(input);
				case VARIABLE -> {
					String key = ComputerPlacementValidation.name(block);
					if (key.isEmpty()) throw Incomplete.INSTANCE;
					yield variables.getOrDefault(key, ComputerValue.Missing.INSTANCE);
				}
				default -> ComputerRuntime.pure(block.op(), i -> value(block, i));
			};
		}
	}

	private static final class Incomplete extends RuntimeException {
		static final Incomplete INSTANCE = new Incomplete();
		private Incomplete() { super(null, null, false, false); }
	}
}
