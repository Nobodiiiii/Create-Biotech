package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;

import net.minecraft.network.chat.Component;

/** Connects the interpreter to Create's Redstone Links, Display Links and Stock Links. */
public interface ComputerIO {
	// Every capacity unit contributes the same number of slots to each I/O bank.
	int SLOTS_PER_UNIT = 4;
	int CREATIVE_UNITS = 64;
	int STOCK_NETWORK_SLOTS = SLOTS_PER_UNIT;
	int INPUT_PORTS = SLOTS_PER_UNIT;
	int OUTPUT_LINES = SLOTS_PER_UNIT;
	int WIRELESS_CHANNELS = SLOTS_PER_UNIT;
	int MIN_OUTPUT_TICKS = 20;

	int capacityUnits();

	ComputerExecutionBudget executionBudget();

	ComputerChannelNames wirelessNames();

	ComputerChannelNames stockNames();

	int readRedstone(int slot);

	void writeRedstone(int slot, int power, int pulseTicks);

	void tuneRedstone(int slot, FrequencyPair frequency);

	ComputerValue.ListValue readInputPort(int portIndex);

	void setOutputLine(int lineIndex, Component text);

	void appendOutput(Component text);

	void clearOutput();

	/** Replaces ordinary output with an error for the rest of the execution. */
	void showError();

	void updateDisplay();

	/** Earliest time to retire the current outputs together, after script execution has stopped. */
	long outputDeadline();

	boolean setStockFrequency(int slot, @Nullable UUID network);

	long stockCount(int slot, List<String> filters);

	@Nullable
	Map<String, Long> stockDetails(int slot, List<String> items);

	long stockTotal(int slot);

	int stockTypes(int slot);

	boolean isItem(String reference, boolean allowColor);

	OrderResult orderStock(int slot, String address, List<OrderEntry> items);

	enum OrderResult {
		NONE, PACKED, PARTIAL, NOT_PACKED, INSUFFICIENT_STOCK, PACKAGER_BUSY, NETWORK_UNAVAILABLE, INVALID_ORDER;

		private static final List<String> KEYS = Arrays.stream(values()).map(OrderResult::key).toList();
		private final String key = name().toLowerCase(Locale.ROOT);

		public String key() { return key; }

		public Component displayName() { return displayName(key); }

		public static List<String> keys() { return KEYS; }

		public static Component displayName(String key) {
			return Component.translatableWithFallback("create_biotech.biocomputing.scratch.order_result." + key, key);
		}
	}

	boolean matchesStockFrequency(int slot, UUID frequency);

	boolean matchesWirelessFrequency(int slot, FrequencyPair frequency);

	ComputerOperations.Context operationContext(List<ComputerOperations.Value> inputs, Map<String, String> parameters);

	long gameTick();

	record FrequencyPair(String first, String second) {
		public boolean isEmpty() { return first.isEmpty() && second.isEmpty(); }
	}

	record OrderEntry(String item, long count) {}
}
