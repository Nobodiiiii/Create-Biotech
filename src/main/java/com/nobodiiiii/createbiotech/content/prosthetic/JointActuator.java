package com.nobodiiiii.createbiotech.content.prosthetic;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Input;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Mode;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Output;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;

/**
 * The motor belongs to the physical block. Charge and wear follow it through dismantling.
 * Latching, telemetry and overload duration belong to one continuous session with a host.
 */
final class JointActuator {
	static final String TAG = "Actuator";
	private static final int OVERLOAD_GRACE = 40;
	private static final double RESTART_CHARGE = 15;
	private static final double IDLE_REGEN = 0.12;

	private double energy = 100, wear, effort;
	private boolean exhausted;
	private int overload;
	private long appliedAt = Long.MIN_VALUE;
	private JointTelemetry physical = JointTelemetry.EMPTY;
	private Output last = JointProgram.NATIVE;
	@Nullable private Output lock;

	double energy() { return energy; }
	double wear() { return wear; }
	boolean broken() { return wear >= 100; }
	boolean applied(long now) { return appliedAt == now; }
	Output last() { return last; }

	void release() {
		lock = null;
		overload = 0;
		effort = 0;
		physical = JointTelemetry.EMPTY;
	}

	Input feedback(Input input, JointTelemetry sample) {
		return input.withFeedback(sample, energy, wear, effort, exhausted);
	}

	JointProgramOpenPacket.Status status() {
		return new JointProgramOpenPacket.Status(physical, energy, wear, effort, exhausted,
			physical == JointTelemetry.EMPTY ? Mode.RELAX : last.mode());
	}

	Output apply(long tick, JointTelemetry sample, Output request) {
		if (applied(tick)) return last;
		if (appliedAt != tick - 1) release();
		appliedAt = tick;
		physical = sample;
		// A constantly re-issued LOCK holds the entry pose, even if the arm yields under load.
		if (request.mode() != Mode.LOCK || broken() || exhausted) lock = null;
		else if (lock == null && sample != JointTelemetry.EMPTY) lock = request;

		double strength = broken() || exhausted ? 0 : request.power();
		if (energy < 20) strength *= 0.5 + energy / 40;
		if (wear >= 70) strength *= 1 - (wear - 70) / 60;

		// At default tuning regular walking and static support are sustainable. Continuous
		// heavy loading, rapid swings and overdriving drain reserves progressively faster.
		double spin = Math.min(1, Math.hypot(Math.hypot(sample.pitchRate(), sample.yawRate()), sample.rollRate()) / 180);
		double demand = Math.max(Math.min(1, sample.load()), 0.35 * spin);
		effort = Math.min(2, strength * request.torque()) * demand;
		double cost = effort * (0.02 + 0.018 * effort + 0.006 * spin);
		charge((strength > 0 ? 0.025 : IDLE_REGEN) - cost);

		// Short impact spikes never count as sustained overload.
		if (strength > 0 && sample.load() > 1) {
			if (overload < OVERLOAD_GRACE) overload++;
			else wear = Math.min(100, wear + Math.min(0.05, (sample.load() - 1) * 0.025));
		} else {
			overload = 0;
		}
		if (broken() || exhausted) {
			strength = 0;
			lock = null;
		}
		last = request.limited(strength, lock);
		return last;
	}

	/** A loaded but unattached joint recovers without replaying any offline ticks. */
	boolean idle(long now) {
		if (appliedAt >= now - 1) return false;
		if (physical != JointTelemetry.EMPTY || lock != null) release();
		if (energy >= 100) return false;
		charge(IDLE_REGEN);
		return true;
	}

	boolean service(boolean repair) {
		if (repair) {
			if (wear <= 0) return false;
			wear = Math.max(0, wear - 40);
			overload = 0;
		} else {
			if (energy >= 100) return false;
			charge(35);
		}
		return true;
	}

	private void charge(double change) {
		energy = Math.clamp(energy + change, 0, 100);
		if (energy == 0) exhausted = true;
		else if (energy >= RESTART_CHARGE) exhausted = false;
	}

	void save(CompoundTag parent) {
		if (energy == 100 && wear == 0) return;
		CompoundTag tag = new CompoundTag();
		tag.putDouble("Energy", energy);
		tag.putDouble("Wear", wear);
		tag.putBoolean("Exhausted", exhausted);
		parent.put(TAG, tag);
	}

	void load(CompoundTag parent) {
		CompoundTag tag = parent.getCompound(TAG);
		energy = percent(tag, "Energy", 100);
		wear = percent(tag, "Wear", 0);
		exhausted = energy == 0 || energy < RESTART_CHARGE && tag.getBoolean("Exhausted");
		appliedAt = Long.MIN_VALUE;
		last = JointProgram.NATIVE;
		release();
	}

	private static double percent(CompoundTag tag, String key, double fallback) {
		double value = tag.getDouble(key);
		return tag.contains(key, Tag.TAG_ANY_NUMERIC) && Double.isFinite(value)
			? Math.clamp(value, 0, 100) : fallback;
	}
}
