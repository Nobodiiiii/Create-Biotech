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
	private static final ComputerLibrary CORE = ComputerCatalog.EMPTY.library(ComputerLibrary.CORE);

	// Dispatch uses the definitions bound by our catalog, never a serialized opcode or a Java extension.
	final Map<ComputerBlockDefinition, Event> events = new IdentityHashMap<>();
	final Map<ComputerBlockDefinition, JointProgram.Op> actions = new IdentityHashMap<>();
	final Map<ComputerBlockDefinition, Function<Input, ComputerValue>> inputs = new IdentityHashMap<>();
	private final List<Category> categories;

	private final Map<ResourceLocation, List<ComputerBlockDefinition>> variants = new HashMap<>();

	JointPalette() {
		List<ComputerBlockDefinition> hats = new ArrayList<>(), drives = new ArrayList<>(), sensors = new ArrayList<>();
		for (Event event : Event.values()) {
			var hat = add(hats, eventKey(event), key(event), Op.STARTUP, List.of(), EVENT);
			events.put(hat, event);
		}
		for (JointProgram.Op op : JointProgram.Op.values()) {
			Slot value = number("value", op.initial);
			List<Slot> slots = !op.takesValue() ? List.of()
				: op.wave() ? List.of(value, number("period", 40)) : List.of(value);
			actions.put(add(drives, actionKey(op), key(op), Op.JOINT_ACTION, slots, ACTION), op);
		}
		sensor(sensors, "redstone", "", in -> numeric(in.redstone()));
		sensor(sensors, "tick", "", in -> numeric(in.tick()));
		sensor(sensors, "grounded", "", Shape.BOOLEAN, in -> bool(in.grounded()));
		sensor(sensors, "native_pitch", "native", in -> numeric(in.nativePitch()));
		sensor(sensors, "native_yaw", "native", in -> numeric(in.nativeYaw()));
		sensor(sensors, "native_roll", "native", in -> numeric(in.nativeRoll()));
		sensor(sensors, "pitch", "angle", in -> numeric(in.physical().pitch()));
		sensor(sensors, "yaw", "angle", in -> numeric(in.physical().yaw()));
		sensor(sensors, "roll", "angle", in -> numeric(in.physical().roll()));
		sensor(sensors, "load", "", in -> numeric(100 * in.physical().load()));
		sensor(sensors, "slip", "", in -> numeric(in.physical().slip()));
		sensor(sensors, "tilt_pitch", "tilt", in -> numeric(in.physical().tiltPitch()));
		sensor(sensors, "tilt_roll", "tilt", in -> numeric(in.physical().tiltRoll()));
		for (Event event : Event.values())
			if (event != Event.ALWAYS)
				sensor(sensors, key(event), eventGroup(event), Shape.BOOLEAN, in -> bool(event.matches(in)));

		categories = List.of(category("events", id("prosthetic_joint"), EVENT, hats),
			category("actions", id("surgical_joint"), ACTION, drives),
			category("inputs", ResourceLocation.withDefaultNamespace("observer"), INPUT, sensors));
		variants.replaceAll((id, choices) -> List.copyOf(choices));
	}

	private static String key(Enum<?> value) {
		return value.name().toLowerCase(Locale.ROOT);
	}

	// The common canvas swaps modes in place, so each group must share an input signature.
	private static String eventGroup(Event event) {
		return switch (event) {
			case ALWAYS -> "";
			case DRIVE, SHOULDER, ELBOW, NECK, HIP, KNEE -> "drive";
			case ATTACK, WINDUP, STRIKE, RECOVERY -> "attack";
			case MOVING, RESTING, AIRBORNE -> "movement";
			case TARGET, HURT -> "combat";
			case POWERED, UNPOWERED -> "redstone_state";
			case SUPPORT, SLIPPING -> "contact";
			case TILTED, FALLEN -> "balance";
		};
	}

	static Saved eventKey(Event event) {
		return saved("event", key(event), eventGroup(event), Shape.COMMAND, true);
	}

	static Saved actionKey(JointProgram.Op op) {
		String group = switch (op) {
			case BLEND, SIGNAL -> "";
			case PITCH, YAW, ROLL -> "offset";
			case WAVE_PITCH, WAVE_YAW, WAVE_ROLL -> "wave";
			case INPUT_PITCH, INPUT_YAW, INPUT_ROLL -> "redstone";
			case ANGLE_PITCH, ANGLE_YAW, ANGLE_ROLL -> "angle";
			case RATE_PITCH, RATE_YAW, RATE_ROLL -> "rate";
			case LOCK, RELAX, FOLLOW -> "control";
		};
		return saved("action", key(op), group, Shape.COMMAND, false);
	}

	private static Saved saved(String kind, String key, String group, Shape shape, boolean declaration) {
		var block = id("joint/" + kind + "/" + (group.isEmpty() ? key : group));
		return new Saved(block, group.isEmpty() ? "" : key, shape, declaration);
	}

	private void sensor(List<ComputerBlockDefinition> sensors, String key, String group, Function<Input, ComputerValue> read) {
		sensor(sensors, key, group, Shape.REPORTER, read);
	}

	private void sensor(List<ComputerBlockDefinition> sensors, String key, String group, Shape shape, Function<Input, ComputerValue> read) {
		var saved = saved("input", key, group, shape, false);
		inputs.put(add(sensors, saved, key, Op.JOINT_INPUT, List.of(), INPUT), read);
	}

	private static Slot number(String id, int initial) {
		return new Slot(id, Socket.VALUE, Integer.toString(initial), DataType.NUMBER, Hint.NUMBER);
	}

	private static Category category(String key, ResourceLocation icon, int color, List<ComputerBlockDefinition> blocks) {
		var label = Component.translatable(PREFIX + "category." + key);
		return new Category(id("joint/" + key), label, label, icon, color,
			List.of(new Section(null, List.of(), List.copyOf(blocks))));
	}

	private ComputerBlockDefinition add(List<ComputerBlockDefinition> palette, Saved saved, String key,
		Op op, List<Slot> slots, int color) {
		String kind = op == Op.JOINT_ACTION ? "op" : op == Op.STARTUP ? "event" : "input";
		var title = Component.translatable(PREFIX + kind + "." + key);
		boolean dropdown = !saved.mode().isEmpty();
		Component label;
		if (slots.isEmpty()) label = dropdown ? Component.literal("{mode}") : title;
		else {
			String template = !dropdown ? key : slots.size() == 2 ? "oscillate"
				: key.startsWith("rate_") ? "degrees_per_second" : "degrees";
			label = Component.translatable(PREFIX + "label." + template);
		}
		Hint hint = switch (saved.shape()) {
			case COMMAND -> Hint.ANY;
			case REPORTER -> Hint.NUMBER;
			case BOOLEAN -> Hint.BOOLEAN;
		};
		var block = new ComputerBlockDefinition(saved, op, saved.id(), CORE, slots, op.bodyCount(),
			hint, title, label, dropdown ? title : Component.empty(), color, false, null, null, null, Map.of());
		var choices = variants.computeIfAbsent(saved.id(), ignored -> new ArrayList<>());
		if (choices.isEmpty()) palette.add(block);
		choices.add(block);
		return block;
	}

	boolean owns(ComputerCatalog catalog) {
		return !catalog.categories().isEmpty() && catalog.categories().getFirst() == categories.getFirst();
	}

	ComputerCatalog derive(ComputerCatalog base) {
		List<Category> palette = new ArrayList<>(categories);
		Map<ResourceLocation, List<ComputerBlockDefinition>> definitions = new HashMap<>(variants);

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
