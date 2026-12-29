package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;

/** Joint events, actuator limits and the legacy rule list used for migration and presets. */
public record JointProgram(List<Rule> rules) {
	public static final int MAX_RULES = 16;
	public static final int MAX_COMMANDS = 48;
	public static final int MIN_PERIOD = 4;
	public static final int MAX_PERIOD = 400;
	public static final JointProgram EMPTY = new JointProgram(List.of());
	public static final Output NATIVE = new Output(1, 0, 0, 0, 1, 0);

	public JointProgram {
		rules = List.copyOf(rules);
		if (rules.size() > MAX_RULES || rules.stream().mapToInt(rule -> rule.commands.size()).sum() > MAX_COMMANDS)
			throw new IllegalArgumentException("Too many joint blocks");
	}

	public enum Phase { NONE, WINDUP, STRIKE, RECOVERY }

	/** Phase refers only to the arm that owns this joint. A fixed mount has no limb type. */
	public record Input(@Nullable SurgicalLimbType type, boolean driving, boolean moving, boolean grounded,
		boolean hasTarget, boolean hurt, Phase phase, int redstone, long tick,
		double nativePitch, double nativeYaw, double nativeRoll, JointTelemetry physical,
		double energy, double wear, double effort, boolean exhausted) {
		public Input(@Nullable SurgicalLimbType type, boolean driving, boolean moving, boolean grounded,
			boolean hasTarget, boolean hurt, Phase phase, int redstone, long tick,
			double nativePitch, double nativeYaw, double nativeRoll) {
			this(type, driving, moving, grounded, hasTarget, hurt, phase, redstone, tick, nativePitch, nativeYaw,
				nativeRoll, JointTelemetry.EMPTY, 100, 0, 0, false);
		}

		public Input withFeedback(JointTelemetry physical, double energy, double wear, double effort, boolean exhausted) {
			return new Input(type, driving, moving, grounded, hasTarget, hurt, phase, redstone, tick, nativePitch, nativeYaw,
				nativeRoll, physical, energy, wear, effort, exhausted);
		}

		public Input(@Nullable SurgicalLimbType type, boolean driving, boolean moving, boolean grounded,
			boolean hasTarget, boolean hurt, Phase phase, int redstone, long tick) {
			this(type, driving, moving, grounded, hasTarget, hurt, phase, redstone, tick, 0, 0, 0);
		}
	}

	public enum Mode { POSE, ANGLE, VELOCITY, LOCK, RELAX }

	/** Local X/Y/Z angles in degrees and rates in degrees/s. All gains are multipliers. */
	public record Output(double blend, double pitch, double yaw, double roll, double power, int signal,
		double stiffness, double damping, double torque, Mode mode, double pitchRate, double yawRate, double rollRate) {
		public Output(double blend, double pitch, double yaw, double roll, double power, int signal) {
			this(blend, pitch, yaw, roll, power, signal, 1, 1, 1, Mode.POSE, 0, 0, 0);
		}

		Output limited(double strength, @Nullable Output lock) {
			Mode next = strength <= 0 ? Mode.RELAX : mode;
			if (strength == power && next == mode && lock == null) return this;
			Output target = lock == null ? this : lock;
			return new Output(blend, target.pitch, target.yaw, target.roll, strength, signal,
				stiffness, damping, torque, next, pitchRate, yawRate, rollRate);
		}
	}

	public enum Event {
		ALWAYS, DRIVE, SHOULDER, ELBOW, NECK, HIP, KNEE, ATTACK, WINDUP, STRIKE, RECOVERY,
		MOVING, RESTING, AIRBORNE, TARGET, HURT, POWERED, UNPOWERED,
		SUPPORT, SLIPPING, TILTED, FALLEN, OVERLOADED, LOW_ENERGY, EXHAUSTED, DAMAGED, BROKEN;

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
				case SUPPORT -> input.physical.grounded();
				case SLIPPING -> input.physical.grounded() && input.physical.slip() >= 0.2;
				case TILTED -> Math.hypot(input.physical.tiltPitch(), input.physical.tiltRoll()) >= 20;
				case FALLEN -> input.physical.fallen();
				case OVERLOADED -> input.physical.load() > 1;
				case LOW_ENERGY -> input.energy < 20;
				case EXHAUSTED -> input.exhausted;
				case DAMAGED -> input.wear >= 70;
				case BROKEN -> input.wear >= 100;
			};
		}
	}

	public enum Op {
		BLEND(0, 100, 50), POWER(0, 200, 125), SIGNAL(0, 15, 15),
		PITCH, YAW, ROLL, WAVE_PITCH, WAVE_YAW, WAVE_ROLL,
		INPUT_PITCH, INPUT_YAW, INPUT_ROLL,
		STIFFNESS(0, 200, 100), DAMPING(0, 200, 100), TORQUE(0, 200, 100),
		ANGLE_PITCH, ANGLE_YAW, ANGLE_ROLL,
		RATE_PITCH(-720, 720, 90), RATE_YAW(-720, 720, 90), RATE_ROLL(-720, 720, 90),
		LOCK(0, 0, 0), RELAX(0, 0, 0), FOLLOW(0, 0, 0);

		public final int min, max, initial;

		Op() { this(-180, 180, 30); }
		Op(int min, int max, int initial) {
			this.min = min;
			this.max = max;
			this.initial = initial;
		}

		public boolean takesValue() { return this != LOCK && this != RELAX && this != FOLLOW; }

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

	/** Per-tick accumulator. Angles add in script order, while blend, force and output use the last assignment. */
	public static final class Drive {
		private final Input input;
		private double blend = 1, pitch, yaw, roll, power = 1;
		private int signal;
		private double stiffness = 1, damping = 1, torque = 1;
		private double pitchRate, yawRate, rollRate;
		private Mode mode = Mode.POSE;

		public Drive(Input input) {
			this.input = input;
		}

		public void apply(Op op, double value, double period) {
			if (!Double.isFinite(value) || !Double.isFinite(period)) return;
			double v = Math.clamp(value, op.min, op.max);
			if (op.wave()) {
				int ticks = Math.clamp(Math.round(period), MIN_PERIOD, MAX_PERIOD);
				v *= Math.sin(Math.TAU * (input.tick % ticks) / ticks);
			}
			double strength = Math.clamp(input.redstone, 0, 15) / 15d;
			switch (op) {
				case BLEND -> blend = v / 100d;
				case POWER -> power = v / 100d;
				case SIGNAL -> signal = (int) Math.round(v);
				case PITCH, WAVE_PITCH -> pitch += v;
				case YAW, WAVE_YAW -> yaw += v;
				case ROLL, WAVE_ROLL -> roll += v;
				case INPUT_PITCH -> pitch += v * strength;
				case INPUT_YAW -> yaw += v * strength;
				case INPUT_ROLL -> roll += v * strength;
				case STIFFNESS -> stiffness = v / 100;
				case DAMPING -> damping = v / 100;
				case TORQUE -> torque = v / 100;
				case ANGLE_PITCH -> { aim(); pitch = v; }
				case ANGLE_YAW -> { aim(); yaw = v; }
				case ANGLE_ROLL -> { aim(); roll = v; }
				case RATE_PITCH -> { spin(); pitchRate = v; }
				case RATE_YAW -> { spin(); yawRate = v; }
				case RATE_ROLL -> { spin(); rollRate = v; }
				case LOCK -> { measured(); mode = Mode.LOCK; }
				case RELAX -> mode = Mode.RELAX;
				case FOLLOW -> {
					mode = Mode.POSE;
					pitch = yaw = roll = 0;
					blend = 1;
				}
			}
		}

		private void measured() {
			pitch = input.physical.pitch();
			yaw = input.physical.yaw();
			roll = input.physical.roll();
		}

		private void aim() {
			if (mode != Mode.ANGLE) measured();
			mode = Mode.ANGLE;
		}

		private void spin() {
			if (mode != Mode.VELOCITY) pitchRate = yawRate = rollRate = 0;
			mode = Mode.VELOCITY;
		}

		public Output output() {
			if (power <= 0 || torque <= 0) mode = Mode.RELAX;
			if (mode == Mode.LOCK) measured();
			boolean angular = mode == Mode.ANGLE || mode == Mode.POSE || mode == Mode.LOCK;
			return new Output(mode == Mode.POSE ? blend : 0,
				angular ? Math.clamp(pitch, -180, 180) : 0, angular ? Math.clamp(yaw, -180, 180) : 0,
				angular ? Math.clamp(roll, -180, 180) : 0, mode == Mode.RELAX ? 0 : power, signal,
				stiffness, damping, torque, mode, mode == Mode.VELOCITY ? pitchRate : 0,
				mode == Mode.VELOCITY ? yawRate : 0, mode == Mode.VELOCITY ? rollRate : 0);
		}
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
}
