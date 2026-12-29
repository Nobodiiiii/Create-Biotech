package com.nobodiiiii.createbiotech.content.biocomputing;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.id;
import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.bool;
import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.numeric;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.function.Function;
import java.util.function.ToDoubleFunction;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Section;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Hint;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Input;

import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

/** Fixed joint instructions and a filtered view of the current computer data pack. */
final class JointPalette {
	private static final String PREFIX = "gui.create_biotech.joint_program.";
	private static final int EVENT = 0xffae8447, ACTION = 0xff468985, INPUT = 0xff687faf;
	private static final int SERVO = 0xff4673a4, FEEDBACK = 0xff935f9d;
	private static final ComputerLibrary CORE = ComputerCatalog.EMPTY.library(ComputerLibrary.CORE);

	// Dispatch uses the definitions bound by our catalog, never a serialized opcode or a Java extension.
	final Map<ComputerBlockDefinition, Event> events = new IdentityHashMap<>();
	final Map<ComputerBlockDefinition, JointProgram.Op> actions = new IdentityHashMap<>();
	final Map<ComputerBlockDefinition, Function<Input, ComputerValue>> inputs = new IdentityHashMap<>();
	private final List<Category> categories;

	JointPalette() {
		List<ComputerBlockDefinition> hats = new ArrayList<>(), drives = new ArrayList<>(), sensors = new ArrayList<>();
		for (Event event : Event.values()) {
			String key = key(event);
			var hat = definition("event", key, Op.STARTUP, Shape.COMMAND, List.of(), EVENT);
			events.put(hat, event);
			hats.add(hat);
		}
		List<ComputerBlockDefinition> motors = new ArrayList<>(), feedback = new ArrayList<>();
		for (JointProgram.Op op : JointProgram.Op.values()) {
			Slot value = number("value", op.initial);
			List<Slot> slots = !op.takesValue() ? List.of()
				: op.wave() ? List.of(value, number("period", 40)) : List.of(value);
			boolean motor = switch (op) {
				case STIFFNESS, DAMPING, TORQUE, ANGLE_PITCH, ANGLE_YAW, ANGLE_ROLL, RATE_PITCH,
					RATE_YAW, RATE_ROLL, LOCK, RELAX, FOLLOW -> true;
				default -> false;
			};
			var action = definition("action", key(op), Op.JOINT_ACTION, Shape.COMMAND, slots, motor ? SERVO : ACTION);
			actions.put(action, op);
			(motor ? motors : drives).add(action);
		}
		sensor(sensors, "redstone", Shape.REPORTER, in -> numeric(in.redstone()));
		sensor(sensors, "tick", Shape.REPORTER, in -> numeric(in.tick()));
		sensor(sensors, "native_pitch", Shape.REPORTER, in -> numeric(in.nativePitch()));
		sensor(sensors, "native_yaw", Shape.REPORTER, in -> numeric(in.nativeYaw()));
		sensor(sensors, "native_roll", Shape.REPORTER, in -> numeric(in.nativeRoll()));
		sensor(sensors, "grounded", Shape.BOOLEAN, in -> bool(in.grounded()));
		reading(feedback, "pitch", in -> in.physical().pitch());
		reading(feedback, "yaw", in -> in.physical().yaw());
		reading(feedback, "roll", in -> in.physical().roll());
		reading(feedback, "pitch_rate", in -> in.physical().pitchRate());
		reading(feedback, "yaw_rate", in -> in.physical().yawRate());
		reading(feedback, "roll_rate", in -> in.physical().rollRate());
		reading(feedback, "effort", in -> 100 * in.effort());
		reading(feedback, "load", in -> 100 * in.physical().load());
		reading(feedback, "force", in -> in.physical().force());
		reading(feedback, "pressure", in -> in.physical().pressure());
		reading(feedback, "slip", in -> in.physical().slip());
		reading(feedback, "tilt_pitch", in -> in.physical().tiltPitch());
		reading(feedback, "tilt_roll", in -> in.physical().tiltRoll());
		reading(feedback, "speed", in -> in.physical().speed());
		reading(feedback, "center_x", in -> in.physical().centerX());
		reading(feedback, "center_z", in -> in.physical().centerZ());
		reading(feedback, "energy", Input::energy);
		reading(feedback, "wear", Input::wear);
		for (Event event : Event.values()) {
			if (event == Event.ALWAYS) continue;
			switch (event) {
				case SUPPORT, SLIPPING, TILTED, FALLEN, OVERLOADED, LOW_ENERGY, EXHAUSTED, DAMAGED, BROKEN ->
					sensor(feedback, key(event), Shape.BOOLEAN, in -> bool(event.matches(in)), FEEDBACK);
				default -> sensor(sensors, key(event), Shape.BOOLEAN, in -> bool(event.matches(in)));
			}
		}

		categories = List.of(category("events", id("prosthetic_joint"), EVENT, hats),
			category("actions", id("surgical_joint"), ACTION, drives),
			category("motors", ResourceLocation.fromNamespaceAndPath("create", "precision_mechanism"), SERVO, motors),
			category("inputs", ResourceLocation.withDefaultNamespace("observer"), INPUT, sensors),
			category("feedback", ResourceLocation.withDefaultNamespace("comparator"), FEEDBACK, feedback));
	}

	static String key(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}

	private void sensor(List<ComputerBlockDefinition> sensors, String key, Shape shape, Function<Input, ComputerValue> read) {
		sensor(sensors, key, shape, read, INPUT);
	}

	private void reading(List<ComputerBlockDefinition> sensors, String key, ToDoubleFunction<Input> read) {
		sensor(sensors, key, Shape.REPORTER, input -> numeric(read.applyAsDouble(input)), FEEDBACK);
	}

	private void sensor(List<ComputerBlockDefinition> sensors, String key, Shape shape, Function<Input, ComputerValue> read, int color) {
		var definition = definition("input", key, Op.JOINT_INPUT, shape, List.of(), color);
		inputs.put(definition, read);
		sensors.add(definition);
	}

	private static Slot number(String id, int initial) {
		return new Slot(id, Socket.VALUE, Integer.toString(initial), DataType.NUMBER, Hint.NUMBER);
	}

	private static Category category(String key, ResourceLocation icon, int color, List<ComputerBlockDefinition> blocks) {
		var label = Component.translatable(PREFIX + "category." + key);
		return new Category(id("joint/" + key), label, label, icon, color,
			List.of(new Section(null, List.of(), List.copyOf(blocks))));
	}

	private static ComputerBlockDefinition definition(String group, String key, Op op, Shape shape, List<Slot> slots, int color) {
		var block = id("joint/" + group + "/" + key);
		var title = Component.translatable(PREFIX + (op == Op.JOINT_ACTION ? "op" : group) + "." + key);
		var label = slots.isEmpty() ? title : Component.translatable(PREFIX + "label." + key);
		Hint hint = switch (shape) {
			case COMMAND -> Hint.ANY;
			case REPORTER -> Hint.NUMBER;
			case BOOLEAN -> Hint.BOOLEAN;
		};
		return new ComputerBlockDefinition(new Saved(block, "", shape, op.isDeclaration()), op, block, CORE,
			slots, op.bodyCount(), hint, title, label, Component.empty(), color, false, null, null, null, Map.of());
	}

	boolean owns(ComputerCatalog catalog) {
		return !catalog.categories().isEmpty() && catalog.categories().getFirst() == categories.getFirst();
	}

	ComputerCatalog derive(ComputerCatalog base) {
		List<Category> palette = new ArrayList<>(categories);
		Map<ResourceLocation, List<ComputerBlockDefinition>> definitions = new HashMap<>();
		for (Category category : categories)
			for (var block : category.sections().getFirst().blocks())
				definitions.put(block.id(), List.of(block));

		// Preserve palette order, localizations, and every compatible mode in a dropdown.
		for (Category category : base.categories()) {
			List<Section> sections = new ArrayList<>();
			for (Section section : category.sections()) {
				var literals = section.literals().stream().filter(JointPalette::literal).toList();
				List<ComputerBlockDefinition> blocks = new ArrayList<>();
				for (var first : section.blocks()) {
					var choices = base.choices(first);
					var allowed = (choices.isEmpty() ? List.of(first) : choices).stream().filter(JointPalette::shared).toList();
					if (allowed.isEmpty()) continue;
					definitions.put(first.id(), allowed);
					blocks.add(allowed.getFirst());
				}
				if (!literals.isEmpty() || !blocks.isEmpty())
					sections.add(new Section(section.name(), literals, List.copyOf(blocks)));
			}
			if (!sections.isEmpty())
				palette.add(new Category(category.id(), category.name(), category.shortName(), category.icon(),
					category.color(), List.copyOf(sections)));
		}
		return new ComputerCatalog(base.revision(), palette, base.libraries(), definitions, "");
	}

	static boolean literal(DataType type) {
		return type == DataType.NUMBER || type == DataType.BOOLEAN || type == DataType.TEXT;
	}

	boolean allows(ComputerBlockDefinition block) {
		return events.containsKey(block) || actions.containsKey(block) || inputs.containsKey(block) || shared(block);
	}

	/** Only immediate scalar operations and branches. No scheduler, indirect calls, channels, collections or I/O. */
	private static boolean shared(ComputerBlockDefinition block) {
		if (block.extension() != null || block.expression() != null || !block.parameters().isEmpty()
			|| block.timeUnit() != null || block.isDeclaration() || block.shape() != block.op().shape()
			|| block.bodyCount() != block.op().bodyCount() || block.slots().size() != block.op().sockets().size()
			|| !block.operationId().getNamespace().equals("create_biotech") || !block.operationId().getPath().equals(block.op().key())
			|| block.id().getNamespace().equals("create_biotech") && block.id().getPath().startsWith("joint/"))
			return false;
		for (int i = 0; i < block.slots().size(); i++) {
			Slot slot = block.slots().get(i);
			if (slot.socket() != block.op().sockets().get(i) || !literal(slot.dataType())) return false;
		}
		return switch (block.op()) {
			case IF, IF_ELSE, DEFINE_VARIABLE, VARIABLE, SET, CHANGE, TOGGLE,
				ADD, SUBTRACT, MULTIPLY, DIVIDE, MOD, ROUND, FLOOR, CEIL, ABS, MIN, MAX, CLAMP, MAP_RANGE,
				POWER, SQRT, SIN, COS, TAN, PI, E, LERP, LERP_ANGLE, LN, LOG10, LOG2, EXP, LOG,
				ASIN, ACOS, ATAN, ATAN2, TO_RADIANS, TO_DEGREES, EQUALS, NOT_EQUALS, LESS, LESS_EQUAL,
				GREATER, GREATER_EQUAL, AND, OR, NOT, XOR, TO_NUMBER, TO_TEXT, TO_BOOLEAN,
				TEXT_EQUALS, LENGTH, CONTAINS, PARSE_NUMBER -> true;
			default -> false;
		};
	}
}
