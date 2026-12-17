package com.nobodiiiii.createbiotech.content.biocomputing;

import java.lang.management.ManagementFactory;
import java.lang.management.ThreadMXBean;

/** One allowance per network and game tick, including starts from different members. */
final class ComputerExecutionBudget implements AutoCloseable {
	private static final ThreadMXBean THREADS = ManagementFactory.getThreadMXBean();

	private long lastTick = Long.MIN_VALUE;
	private long limitNanos;
	private long elapsedNanos;
	private long cpuNanos;
	private long started;
	private long cpuStart;
	private long nextCheck;

	ComputerExecutionBudget begin(long tick) {
		if (lastTick != tick) {
			lastTick = tick;
			limitNanos = ComputerConfig.executionBudgetNanos();
			elapsedNanos = 0;
			cpuNanos = 0;
		}
		if (remaining() <= 0)
			throw new Exceeded();
		cpuStart = cpuTime();
		started = System.nanoTime();
		nextCheck = started + remaining();
		return this;
	}

	void check() {
		// Only consult the more expensive thread clock when enough real time has passed.
		if (System.nanoTime() - nextCheck >= 0)
			charge();
	}

	@Override
	public void close() {
		// Exclude time between interpreter calls, even when start and tick share a game tick.
		if (remaining() > 0)
			charge();
	}

	private long remaining() {
		// Some JVMs report CPU time in coarse increments. Cap it by elapsed time across
		// the whole tick so short calls still add up and a clock jump cannot stop a quick script.
		return limitNanos - Math.min(elapsedNanos, cpuNanos);
	}

	private void charge() {
		long now = System.nanoTime();
		long cpu = cpuTime();
		// Ignore GC pauses and descheduling. Fall back to elapsed time when CPU timing is disabled.
		elapsedNanos += now - started;
		cpuNanos += cpuStart >= 0 && cpu >= cpuStart ? cpu - cpuStart : now - started;
		if (remaining() <= 0)
			throw new Exceeded();
		started = now;
		cpuStart = cpu;
		nextCheck = now + remaining();
	}

	private static long cpuTime() {
		return THREADS.isCurrentThreadCpuTimeSupported() ? THREADS.getCurrentThreadCpuTime() : -1;
	}

	static final class Exceeded extends RuntimeException {
		Exceeded() {
			super(null, null, false, false);
		}
	}
}
