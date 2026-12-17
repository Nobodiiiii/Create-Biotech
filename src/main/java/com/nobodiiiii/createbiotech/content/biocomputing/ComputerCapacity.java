package com.nobodiiiii.createbiotech.content.biocomputing;

/** Effective quotas for one machine or the complete network. Physical member counts are separate. */
public record ComputerCapacity(int stepBlocks, int inputPorts, int outputLines, int wirelessChannels, int stockNetworkSlots) {
	public static final ComputerCapacity DEFAULT = new ComputerCapacity(128, 4, 4, 4, 4);

	ComputerCapacity scaled(int multiplier) {
		return new ComputerCapacity(Math.min(ComputerProgram.MAX_BLOCKS, stepBlocks * multiplier),
			inputPorts * multiplier, outputLines * multiplier, wirelessChannels * multiplier, stockNetworkSlots * multiplier);
	}
}
