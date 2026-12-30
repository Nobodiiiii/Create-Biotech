package com.nobodiiiii.createbiotech.content.largeculturechamber;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/** Server-timed growth and the final burst share a clock. Both endpoints are already consumed amounts. */
final class ChamberGrowthPulse {
	static final int INTERVAL = 20;
	private static final int ANIMATION_TICKS = 15;
	private static final int SQUASH_END = ANIMATION_TICKS / 4;
	private static final int EXPAND_END = ANIMATION_TICKS * 5 / 8;
	static final int READY_AT = ANIMATION_TICKS + 10;
	private static final int BURST_AT = ANIMATION_TICKS + SQUASH_END;
	private static final int EMERGE_AT = 2 * ANIMATION_TICKS;
	static final int EXTENSION_TICKS = EMERGE_AT - BURST_AT;
	private static final int MAX_AGE = Math.max(INTERVAL - 1, Math.max(READY_AT, EMERGE_AT));

	private long from;
	private long to;
	private int age;

	enum Event { NONE, ADVANCED, STARTED, EXPANDING, SETTLED, READY }

	static float volume(long consumed, long required) {
		return Mth.clampedLerp(.18f, .6f, (float) consumed / required);
	}

	void reset() {
		from = to = 0;
		age = 0;
	}

	// The pause after the hatch closes replaces the wait for the first beat of the next cycle.
	void primeNextCycle() {
		age = INTERVAL - 1;
	}

	boolean ready(long required) {
		return required > 0 && to >= required && age >= READY_AT;
	}

	boolean readyToBurst(long required) {
		return required > 0 && to >= required && age >= BURST_AT;
	}

	// Resume at peak compression even when an unloaded section delayed the break.
	void beginExtension() {
		age = BURST_AT;
	}

	Event tickExtension() {
		if (age >= EMERGE_AT)
			return Event.NONE;
		return ++age == EMERGE_AT ? Event.READY : Event.ADVANCED;
	}

	Event tick(long consumed, long required) {
		if (consumed == 0 || required == 0 || ready(required))
			return Event.NONE;
		age++;
		if (age == SQUASH_END && to > from)
			return Event.EXPANDING;
		if (to >= required) {
			if (age == ANIMATION_TICKS)
				return Event.SETTLED;
			return age == READY_AT ? Event.READY : Event.ADVANCED;
		}
		if (age < INTERVAL)
			return to > from || consumed > to ? Event.ADVANCED : Event.NONE;
		// A missed beat stays silent. Neither extra pipe calls nor a pause move the beat grid.
		age = 0;
		from = to;
		to = consumed;
		return to > from ? Event.STARTED : Event.NONE;
	}

	void clientTick() {
		if (age < MAX_AGE)
			age++;
	}

	float growth(long required, float partialTick) {
		if (required <= 0)
			return 0;
		float fraction = expansion(age + partialTick);
		double amount = from + (to - from) * (double) fraction;
		return (float) Math.min(1, amount / required);
	}

	// Replay only the motion of the final beat. Its consumed amount stays at full growth.
	float motionTime(long required, boolean oversized, boolean ruptured, float partialTick) {
		if (ruptured)
			return Math.max(SQUASH_END, age - ANIMATION_TICKS + partialTick);
		// Hold the compressed pose until the server actually removes the shell.
		if (oversized && required > 0 && to >= required && age >= ANIMATION_TICKS)
			return Math.min(SQUASH_END, age - ANIMATION_TICKS + partialTick);
		return from == to ? ANIMATION_TICKS : age + partialTick;
	}

	static float expansion(float t) {
		return smooth(SQUASH_END, EXPAND_END, t);
	}

	static float squash(float t) {
		if (t >= EXPAND_END)
			return 0;
		return smooth(0, SQUASH_END, t) - expansion(t);
	}

	static float swell(float t) {
		if (t >= ANIMATION_TICKS)
			return 0;
		return expansion(t) - smooth(EXPAND_END, ANIMATION_TICKS, t);
	}

	static float smooth(float start, float end, float tick) {
		float t = Mth.clamp((tick - start) / (end - start), 0, 1);
		return t * t * (3 - 2 * t);
	}

	void write(CompoundTag tag) {
		tag.putLong("PulseFrom", from);
		tag.putLong("PulseTo", to);
		tag.putInt("PulseAge", age);
	}

	void read(CompoundTag tag, long consumed, boolean incremental) {
		if (!tag.contains("PulseAge")) {
			// Existing chambers already displayed the full consumed amount.
			from = to = consumed;
			age = consumed == 0 ? 0 : READY_AT;
			return;
		}
		long next = Math.clamp(tag.getLong("PulseTo"), 0L, consumed);
		int elapsed = Mth.clamp(tag.getInt("PulseAge"), 0, MAX_AGE);
		// Inventory updates can repeat a snapshot during the same beat.
		age = incremental && next == to ? Math.max(age, elapsed) : elapsed;
		to = next;
		from = Math.clamp(tag.getLong("PulseFrom"), 0L, to);
	}
}
