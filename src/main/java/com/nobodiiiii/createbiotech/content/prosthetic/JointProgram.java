package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

/** Motion commands expressed in degrees. Motor tuning is owned by the physical joint. */
public final class JointProgram {
	public static final int MIN_PERIOD = 4;
	public static final int MAX_PERIOD = 400;
	public static final Output NATIVE = new Output(1, 0, 0, 0, 0, Mode.POSE, 0, 0, 0);

	private JointProgram() {}

	public enum Phase { NONE, WINDUP, STRIKE, RECOVERY }

	/** Phase refers only to the arm that owns this joint. A fixed mount has no limb type. */
	public record Input(@Nullable SurgicalLimbType type, boolean moving, boolean grounded,
		boolean hasTarget, boolean hurt, Phase phase, int redstone, long tick,
		double nativePitch, double nativeYaw, double nativeRoll, JointTelemetry physical) {}

	public enum Mode { POSE, ANGLE, VELOCITY, LOCK, RELAX }

	public record Output(double blend, double pitch, double yaw, double roll, int signal,
		Mode mode, double pitchRate, double yawRate, double rollRate) {
		Output withLock(Output lock) {
			return new Output(0, lock.pitch, lock.yaw, lock.roll, signal, Mode.LOCK, 0, 0, 0);
		}

		/** A passive mount with only sensor or redstone scripts can stay welded. */
		boolean atRest() {
			return mode == Mode.POSE && pitch == 0 && yaw == 0 && roll == 0;
		}
	}

	public enum Event {
		ALWAYS, DRIVE, SHOULDER, ELBOW, NECK, HIP, KNEE, ATTACK, WINDUP, STRIKE, RECOVERY,
		MOVING, RESTING, AIRBORNE, TARGET, HURT, POWERED, UNPOWERED,
		SUPPORT, SLIPPING, TILTED, FALLEN;

		public boolean matches(Input input) {
			return switch (this) {
				case ALWAYS -> true;
				case DRIVE -> input.type != null;
				case SHOULDER -> input.type == SurgicalLimbType.SHOULDER;
				case ELBOW -> input.type == SurgicalLimbType.ELBOW;
				case NECK -> input.type == SurgicalLimbType.NECK;
				case HIP -> input.type == SurgicalLimbType.HIP;
				case KNEE -> input.type == SurgicalLimbType.KNEE;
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
			};
		}
	}

	public enum Op {
		BLEND(0, 100, 50), SIGNAL(0, 15, 15),
		PITCH, YAW, ROLL, WAVE_PITCH, WAVE_YAW, WAVE_ROLL,
		INPUT_PITCH, INPUT_YAW, INPUT_ROLL,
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

	/** Per-tick accumulator. Angles add in script order, while blend and signal use the last assignment. */
	public static final class Drive {
		private final Input input;
		private double blend = 1, pitch, yaw, roll;
		private int signal;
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
				case SIGNAL -> signal = (int) Math.round(v);
				case PITCH, WAVE_PITCH -> pitch += v;
				case YAW, WAVE_YAW -> yaw += v;
				case ROLL, WAVE_ROLL -> roll += v;
				case INPUT_PITCH -> pitch += v * strength;
				case INPUT_YAW -> yaw += v * strength;
				case INPUT_ROLL -> roll += v * strength;
				case ANGLE_PITCH -> { aim(); pitch = v; }
				case ANGLE_YAW -> { aim(); yaw = v; }
				case ANGLE_ROLL -> { aim(); roll = v; }
				case RATE_PITCH -> { spin(); pitchRate = v; }
				case RATE_YAW -> { spin(); yawRate = v; }
				case RATE_ROLL -> { spin(); rollRate = v; }
				case LOCK -> mode = Mode.LOCK;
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
			if (mode == Mode.VELOCITY)
				return new Output(0, 0, 0, 0, signal, mode, pitchRate, yawRate, rollRate);
			if (mode == Mode.RELAX) return new Output(0, 0, 0, 0, signal, mode, 0, 0, 0);
			if (mode == Mode.LOCK) measured();
			return new Output(mode == Mode.POSE ? blend : 0, Math.clamp(pitch, -180, 180),
				Math.clamp(yaw, -180, 180), Math.clamp(roll, -180, 180), signal, mode, 0, 0, 0);
		}
	}
}
