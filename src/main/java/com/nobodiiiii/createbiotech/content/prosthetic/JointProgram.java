package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.FriendlyByteBuf;

/**
 * An ordered set of event stacks, re-evaluated from native defaults each game tick.
 * Matching rotations accumulate; scalar assignments use the last matching block.
 * A program cannot loop, mutate its inputs or perform world operations.
 */
public record JointProgram(List<Rule> rules) {
	public static final int MAX_RULES = 16;
	public static final int MAX_COMMANDS = 48;
	public static final int MIN_PERIOD = 4;
	public static final int MAX_PERIOD = 400;
	public static final JointProgram EMPTY = new JointProgram(List.of());
	private static final Output NATIVE = new Output(1, 0, 0, 0, 1, 0);

	public JointProgram {
		rules = List.copyOf(rules);
		if (rules.size() > MAX_RULES || rules.stream().mapToInt(rule -> rule.commands.size()).sum() > MAX_COMMANDS)
			throw new IllegalArgumentException("Too many joint blocks");
	}

	public enum Phase { NONE, WINDUP, STRIKE, RECOVERY }

	/** Phase refers only to the arm that owns this joint. A fixed mount has no limb type. */
	public record Input(@Nullable SurgicalLimbType type, boolean driving, boolean moving, boolean grounded,
		boolean hasTarget, boolean hurt, Phase phase, int redstone, long tick) {}

	/** Angles in degrees. Blend and power are multipliers, not percentages. */
	public record Output(double blend, double pitch, double yaw, double roll, double power, int signal) {}

	public enum Event {
		ALWAYS, DRIVE, SHOULDER, ELBOW, NECK, HIP, KNEE, ATTACK, WINDUP, STRIKE, RECOVERY,
		MOVING, RESTING, AIRBORNE, TARGET, HURT, POWERED, UNPOWERED;

		public boolean matches(Input input) {
			return switch (this) {
				case ALWAYS -> true;
				case DRIVE -> input.driving;
				case SHOULDER -> input.driving && input.type == SurgicalLimbType.SHOULDER;
				case ELBOW -> input.driving && input.type == SurgicalLimbType.ELBOW;
				case NECK -> input.driving && input.type == SurgicalLimbType.NECK;
				case HIP -> input.driving && input.type == SurgicalLimbType.HIP;
				case KNEE -> input.driving && input.type == SurgicalLimbType.KNEE;
				case ATTACK -> input.phase != Phase.NONE;
				case WINDUP -> input.phase == Phase.WINDUP;
				case STRIKE -> input.phase == Phase.STRIKE;
				case RECOVERY -> input.phase == Phase.RECOVERY;
				case MOVING -> input.moving;
				case RESTING -> !input.moving && input.grounded && input.phase == Phase.NONE;
				case AIRBORNE -> !input.grounded;
				case TARGET -> input.hasTarget;
				case HURT -> input.hurt;
				case POWERED -> input.redstone > 0;
				case UNPOWERED -> input.redstone <= 0;
			};
		}
	}

	public enum Op {
		BLEND(0, 100, 50), POWER(0, 200, 125), SIGNAL(0, 15, 15),
		PITCH, YAW, ROLL, WAVE_PITCH, WAVE_YAW, WAVE_ROLL,
		INPUT_PITCH, INPUT_YAW, INPUT_ROLL;

		public final int min, max, initial;

		Op() { this(-180, 180, 30); }
		Op(int min, int max, int initial) {
			this.min = min;
			this.max = max;
			this.initial = initial;
		}

		public boolean wave() { return this == WAVE_PITCH || this == WAVE_YAW || this == WAVE_ROLL; }
	}

	public record Command(Op op, int value, int period) {
		public Command {
			if (value < op.min || value > op.max || (op.wave() && (period < MIN_PERIOD || period > MAX_PERIOD)))
				throw new IllegalArgumentException("Out of range joint block argument");
			if (!op.wave()) period = 0;
		}

		public Command(Op op, int value) { this(op, value, 40); }
	}

	public record Rule(Event event, List<Command> commands) {
		public Rule {
			Objects.requireNonNull(event);
			commands = List.copyOf(commands);
		}
	}

	public int commandCount() {
		return rules.stream().mapToInt(rule -> rule.commands.size()).sum();
	}

	public Output evaluate(Input input) {
		if (rules.isEmpty()) return NATIVE;
		double blend = 1, pitch = 0, yaw = 0, roll = 0, power = 1;
		int signal = 0;
		double strength = Math.clamp(input.redstone, 0, 15) / 15d;
		for (Rule rule : rules) {
			if (!rule.event.matches(input)) continue;
			for (Command command : rule.commands) {
				int v = command.value;
				switch (command.op) {
					case BLEND -> blend = v / 100d;
					case POWER -> power = v / 100d;
					case SIGNAL -> signal = v;
					case PITCH -> pitch += v;
					case YAW -> yaw += v;
					case ROLL -> roll += v;
					case WAVE_PITCH -> pitch += wave(command, input.tick);
					case WAVE_YAW -> yaw += wave(command, input.tick);
					case WAVE_ROLL -> roll += wave(command, input.tick);
					case INPUT_PITCH -> pitch += v * strength;
					case INPUT_YAW -> yaw += v * strength;
					case INPUT_ROLL -> roll += v * strength;
				}
			}
		}
		return new Output(blend, Math.clamp(pitch, -180, 180), Math.clamp(yaw, -180, 180),
			Math.clamp(roll, -180, 180), power, signal);
	}

	private static double wave(Command command, long tick) {
		return command.value * Math.sin(Math.TAU * (tick % command.period) / command.period);
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		ListTag stacks = new ListTag();
		for (Rule rule : rules) {
			CompoundTag stack = new CompoundTag();
			stack.putString("Event", rule.event.name());
			ListTag blocks = new ListTag();
			for (Command command : rule.commands) {
				CompoundTag block = new CompoundTag();
				block.putString("Op", command.op.name());
				block.putInt("Value", command.value);
				if (command.op.wave()) block.putInt("Period", command.period);
				blocks.add(block);
			}
			stack.put("Commands", blocks);
			stacks.add(stack);
		}
		tag.put("Rules", stacks);
		return tag;
	}

	public static JointProgram load(CompoundTag tag) {
		ListTag stacks = tag.getList("Rules", Tag.TAG_COMPOUND);
		if (stacks.isEmpty() || stacks.size() > MAX_RULES) return EMPTY;
		List<Rule> rules = new ArrayList<>();
		int remaining = MAX_COMMANDS;
		try {
			for (int i = 0; i < stacks.size(); i++) {
				CompoundTag stack = stacks.getCompound(i);
				ListTag blocks = stack.getList("Commands", Tag.TAG_COMPOUND);
				if (blocks.size() > remaining) return EMPTY;
				remaining -= blocks.size();
				List<Command> commands = new ArrayList<>();
				for (int j = 0; j < blocks.size(); j++) {
					CompoundTag block = blocks.getCompound(j);
					if (!block.contains("Value", Tag.TAG_INT)) return EMPTY;
					commands.add(new Command(Op.valueOf(block.getString("Op")), block.getInt("Value"), block.getInt("Period")));
				}
				rules.add(new Rule(Event.valueOf(stack.getString("Event")), commands));
			}
			return new JointProgram(rules);
		} catch (IllegalArgumentException malformed) {
			return EMPTY;
		}
	}

	// The wire format is bounded independently of persisted NBT, including for hostile packets.
	void write(FriendlyByteBuf buffer) {
		buffer.writeByte(rules.size());
		for (Rule rule : rules) {
			buffer.writeEnum(rule.event);
			buffer.writeByte(rule.commands.size());
			for (Command command : rule.commands) {
				buffer.writeEnum(command.op);
				buffer.writeShort(command.value);
				if (command.op.wave()) buffer.writeShort(command.period);
			}
		}
	}

	static JointProgram read(FriendlyByteBuf buffer) {
		int count = buffer.readUnsignedByte();
		if (count > MAX_RULES) throw new IllegalArgumentException("Too many joint events");
		List<Rule> rules = new ArrayList<>(count);
		int remaining = MAX_COMMANDS;
		for (int i = 0; i < count; i++) {
			Event event = buffer.readEnum(Event.class);
			int size = buffer.readUnsignedByte();
			if (size > remaining) throw new IllegalArgumentException("Too many joint commands");
			remaining -= size;
			List<Command> commands = new ArrayList<>(size);
			for (int j = 0; j < size; j++) {
				Op op = buffer.readEnum(Op.class);
				commands.add(new Command(op, buffer.readShort(), op.wave() ? buffer.readUnsignedShort() : 0));
			}
			rules.add(new Rule(event, commands));
		}
		return new JointProgram(rules);
	}
}
