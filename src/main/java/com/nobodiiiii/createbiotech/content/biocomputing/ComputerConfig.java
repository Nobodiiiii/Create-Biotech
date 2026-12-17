package com.nobodiiiii.createbiotech.content.biocomputing;

import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.neoforged.neoforge.common.ModConfigSpec;

/** Server settings shared by normal and creative biocomputers. */
public final class ComputerConfig {
	private static final int DEFAULT_MULTIPLIER = 64;
	private static final int DEFAULT_BUDGET_MS = 40;
	private static final int DEFAULT_HOLD_TICKS = 20;

	public final ModConfigSpec.IntValue stepBlocks;
	public final ModConfigSpec.IntValue inputPorts;
	public final ModConfigSpec.IntValue outputLines;
	public final ModConfigSpec.IntValue wirelessChannels;
	public final ModConfigSpec.IntValue stockNetworkSlots;
	public final ModConfigSpec.IntValue creativeMultiplier;
	public final ModConfigSpec.IntValue executionBudgetMillis;
	public final ModConfigSpec.IntValue minimumOutputTicks;

	public ComputerConfig(ModConfigSpec.Builder builder) {
		builder.comment("Biocomputer capacity and execution settings.")
			.translation("create_biotech.configuration.biocomputing").push("biocomputing");
		ComputerCapacity defaults = ComputerCapacity.DEFAULT;
		stepBlocks = capacity(builder, "stepBlocks", "Step blocks per normal computer. Each workspace is limited to 8192 steps.",
			defaults.stepBlocks(), ComputerProgram.MAX_BLOCKS);
		inputPorts = capacity(builder, "inputPorts", "Display Link input ports per normal computer.", defaults.inputPorts(), 64);
		outputLines = capacity(builder, "outputLines", "Text output lines per normal computer.", defaults.outputLines(), 64);
		wirelessChannels = capacity(builder, "wirelessChannels", "Redstone Link frequency pairs per normal computer.", defaults.wirelessChannels(), 64);
		stockNetworkSlots = capacity(builder, "stockNetworkSlots", "Stock network slots per normal computer.", defaults.stockNetworkSlots(), 64);
		creativeMultiplier = capacity(builder, "creativeMultiplier", "Multiply all five normal capacities for creative computers. Timing is shared.",
			DEFAULT_MULTIPLIER, 128);
		executionBudgetMillis = builder.comment("Script execution budget per network per game tick in milliseconds. High values can delay server ticks.")
			.translation("create_biotech.configuration.biocomputing.executionBudgetMillis")
			.defineInRange("executionBudgetMillis", DEFAULT_BUDGET_MS, 1, 1000);
		minimumOutputTicks = builder.comment("Minimum lifetime in ticks for new text and steady redstone outputs after writing. Zero disables the hold.")
			.translation("create_biotech.configuration.biocomputing.minimumOutputTicks")
			.defineInRange("minimumOutputTicks", DEFAULT_HOLD_TICKS, 0, 1200);
		builder.pop();
	}

	// The block entity allocates and restores its local slot arrays when the world loads.
	private static ModConfigSpec.IntValue capacity(ModConfigSpec.Builder builder, String name, String comment, int initial, int max) {
		return builder.comment(comment).translation("create_biotech.configuration.biocomputing." + name)
			.worldRestart().defineInRange(name, initial, 1, max);
	}

	static ComputerCapacity capacity(boolean creative) {
		// Item previews and virtual levels can exist before a server config is available.
		if (!CBConfigs.SERVER_SPEC.isLoaded())
			return creative ? ComputerCapacity.DEFAULT.scaled(DEFAULT_MULTIPLIER) : ComputerCapacity.DEFAULT;
		ComputerConfig config = CBConfigs.SERVER.biocomputing;
		var base = new ComputerCapacity(config.stepBlocks.getAsInt(), config.inputPorts.getAsInt(), config.outputLines.getAsInt(),
			config.wirelessChannels.getAsInt(), config.stockNetworkSlots.getAsInt());
		return creative ? base.scaled(config.creativeMultiplier.getAsInt()) : base;
	}

	static long executionBudgetNanos() {
		int millis = CBConfigs.SERVER_SPEC.isLoaded() ? CBConfigs.SERVER.biocomputing.executionBudgetMillis.getAsInt() : DEFAULT_BUDGET_MS;
		return millis * 1_000_000L;
	}

	static int outputHoldTicks() {
		return CBConfigs.SERVER_SPEC.isLoaded() ? CBConfigs.SERVER.biocomputing.minimumOutputTicks.getAsInt() : DEFAULT_HOLD_TICKS;
	}
}
