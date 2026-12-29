package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;

/** One server-timed growth beat. Both endpoints are amounts already consumed by the body. */
final class ChamberGrowthPulse {
	private static final int INTERVAL = 20;
	private static final int ANIMATION_TICKS = 15;
	private static final int SQUASH_END = ANIMATION_TICKS / 4;
	private static final int EXPAND_END = ANIMATION_TICKS * 5 / 8;
	private static final int READY_AT = ANIMATION_TICKS + 10;
	private static final int MAX_AGE = Math.max(INTERVAL - 1, READY_AT);

	private long from;
	private long to;
	private int age;

	enum Event { NONE, ADVANCED, STARTED, EXPANDING, SETTLED, READY }

	void reset() {
		from = to = 0;
		age = 0;
	}

	boolean ready(long required) {
		return required > 0 && to >= required && age >= READY_AT;
	}

	boolean settled(long required) {
		return required > 0 && to >= required && age >= ANIMATION_TICKS;
	}

	// Use the existing pause before extraction, even if a chunk boundary delayed the break.
	void beginExtension() {
		age = ANIMATION_TICKS;
	}

	float extension(float partialTick) {
		return smooth(ANIMATION_TICKS, READY_AT, age + partialTick);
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
		float fraction = smooth(SQUASH_END, EXPAND_END, age + partialTick);
		double amount = from + (to - from) * (double) fraction;
		return (float) Math.min(1, amount / required);
	}

	float squash(float partialTick) {
		if (from == to || age >= EXPAND_END)
			return 0;
		float t = age + partialTick;
		return smooth(0, SQUASH_END, t) - smooth(SQUASH_END, EXPAND_END, t);
	}

	float swell(float partialTick) {
		if (from == to || age >= ANIMATION_TICKS)
			return 0;
		float t = age + partialTick;
		return smooth(SQUASH_END, EXPAND_END, t) - smooth(EXPAND_END, ANIMATION_TICKS, t);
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
