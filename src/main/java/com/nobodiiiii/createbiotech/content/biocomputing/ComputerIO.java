package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import net.minecraft.network.chat.Component;

/** Connects the interpreter to Create's Redstone Links, Display Links and Stock Links. */
public interface ComputerIO {
	int STOCK_NETWORK_SLOTS = 4;
	int INPUT_SLOTS = 8;
	int OUTPUT_LINES = 8;
	int MAX_WIRELESS_TRANSMITTERS = 4;

	int readRedstone(RedstoneFrequency frequency);

	boolean writeRedstone(RedstoneFrequency frequency, int power, int pulseTicks);

	void tuneRedstone(Channel channel, FrequencyPair frequency);

	String readInputSlot(int slotIndex);

	ComputerValue.ListValue readInputPort(int portIndex);

	void setOutputLine(int lineIndex, Component text);

	void appendOutput(Component text);

	void clearOutput();

	/** Replaces every display output with the error until the program restarts. */
	void showError();

	void updateDisplay();

	boolean setStockFrequency(int slot, @Nullable UUID network);

	long stockCount(int slot, List<String> filters);

	long stockTotal(int slot);

	int stockTypes(int slot);

	boolean isItem(String reference, boolean allowColor);

	boolean orderStock(int slot, String address, List<OrderEntry> items);

	boolean matchesStockFrequency(int slot, UUID frequency);

	boolean matchesWirelessFrequency(int slot, FrequencyPair frequency);

	void bindingNamesChanged();

	long gameTick();

	sealed interface RedstoneFrequency permits Channel, FrequencyPair {}

	record FrequencyPair(String first, String second) implements RedstoneFrequency {
		public boolean isEmpty() { return first.isEmpty() && second.isEmpty(); }
	}

	record OrderEntry(String item, long count) {}

	/** Physical slots for the computer's four named Redstone Link frequency pairs. */
	enum Channel implements RedstoneFrequency {
		ONE, TWO, THREE, FOUR;

		public static final Channel[] VALUES = values();
	}
}
