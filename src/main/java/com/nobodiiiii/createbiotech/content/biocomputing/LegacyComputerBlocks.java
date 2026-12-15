package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;
import java.util.Locale;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition.Saved;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;

/** Stable format 6 migration. Never derive these IDs or modes from current palette order or category. */
final class LegacyComputerBlocks {
	private LegacyComputerBlocks() {}

	static Saved format4(String name, List<Input> inputs) {
		String key = name.toLowerCase(Locale.ROOT);
		// Older computers had a single anonymous network. Require an explicit new binding.
		switch (key) {
			case "stock_count", "has_stock", "stock_total", "stock_types", "order_item", "order_batch" ->
				inputs.add(EmptyInput.INSTANCE);
			case "when_input_changed" -> { return lookup("when_input_port_changed"); }
			case "read_input" -> {
				inputs.add(new Literal("1", DataType.NUMBER));
				return lookup("read_input_line");
			}
			case "tune_frequency" -> { return lookup("bind_frequency"); }
			case "has_redstone", "read_redstone", "rising_edge", "falling_edge", "when_signal_changed",
				"send_redstone", "set_redstone", "pulse_redstone" -> {
				if (!inputs.isEmpty() && inputs.getFirst() instanceof Literal channel)
					inputs.set(0, new Literal(channel.text(), DataType.CHANNEL_NAME));
			}
			case "pack_bits", "unpack_bit", "random_wait", "latch", "split_text" -> {
				// These operations were removed before format 6. Keep the tree editable.
				Shape shape = key.equals("pack_bits") ? Shape.REPORTER : key.equals("unpack_bit") ? Shape.BOOLEAN : Shape.COMMAND;
				return new Saved(ComputerCatalog.id("legacy_v4/" + key), "", shape, false);
			}
		}
		return lookup(key);
	}

	static Saved lookup(String name) {
		return switch (name.toLowerCase(Locale.ROOT)) {
			case "wait" -> legacy("flow/wait", "seconds", Op.WAIT);
			case "wait_ticks" -> legacy("flow/wait", "ticks", Op.WAIT);
			case "wait_until" -> legacy("flow/wait_until", "", Op.WAIT_UNTIL);
			case "wait_stable" -> legacy("flow/wait_stable", "seconds", Op.WAIT_STABLE);
			case "wait_stable_ticks" -> legacy("flow/wait_stable", "ticks", Op.WAIT_STABLE);
			case "if" -> legacy("flow/if", "", Op.IF);
			case "if_else" -> legacy("flow/if_else", "", Op.IF_ELSE);
			case "every" -> legacy("flow/every", "ticks", Op.EVERY);
			case "every_seconds" -> legacy("flow/every", "seconds", Op.EVERY);
			case "forever" -> legacy("flow/forever", "ticks", Op.FOREVER);
			case "forever_seconds" -> legacy("flow/forever", "seconds", Op.FOREVER);
			case "repeat" -> legacy("flow/repeat", "ticks", Op.REPEAT);
			case "repeat_seconds" -> legacy("flow/repeat", "seconds", Op.REPEAT);
			case "repeat_until" -> legacy("flow/repeat_until", "ticks", Op.REPEAT_UNTIL);
			case "repeat_until_seconds" -> legacy("flow/repeat_until", "seconds", Op.REPEAT_UNTIL);
			case "for_each" -> legacy("flow/for_each", "", Op.FOR_EACH);
			case "iteration_key" -> legacy("flow/iteration_key", "", Op.ITERATION_KEY);
			case "iteration_value" -> legacy("flow/iteration_value", "", Op.ITERATION_VALUE);
			case "break_loop" -> legacy("flow/break_loop", "", Op.BREAK_LOOP);
			case "stop" -> legacy("flow/stop", "", Op.STOP);
			case "cooldown" -> legacy("flow/cooldown", "seconds", Op.COOLDOWN);
			case "cooldown_ticks" -> legacy("flow/cooldown", "ticks", Op.COOLDOWN);
			case "timer" -> legacy("flow/timer", "seconds", Op.TIMER);
			case "timer_ticks" -> legacy("flow/timer", "ticks", Op.TIMER);
			case "reset_timer" -> legacy("flow/reset_timer", "", Op.RESET_TIMER);
			case "define_procedure" -> legacy("flow/define_procedure", "", Op.DEFINE_PROCEDURE);
			case "call_procedure" -> legacy("flow/call_procedure", "", Op.CALL_PROCEDURE);
			case "on_broadcast" -> legacy("flow/on_broadcast", "", Op.ON_BROADCAST);
			case "broadcast" -> legacy("flow/broadcast", "", Op.BROADCAST);
			case "define_variable" -> legacy("data/define_variable", "", Op.DEFINE_VARIABLE);
			case "variable" -> legacy("data/variable", "", Op.VARIABLE);
			case "set" -> legacy("data/set", "", Op.SET);
			case "change" -> legacy("data/change", "", Op.CHANGE);
			case "toggle" -> legacy("data/toggle", "", Op.TOGGLE);
			case "to_number" -> legacy("data/to_number", "", Op.TO_NUMBER);
			case "to_text" -> legacy("data/to_text", "", Op.TO_TEXT);
			case "to_boolean" -> legacy("data/to_boolean", "", Op.TO_BOOLEAN);
			case "to_item" -> legacy("data/to_item", "", Op.TO_ITEM);
			case "item_has_tag" -> legacy("data/item_has_tag", "", Op.ITEM_HAS_TAG);
			case "to_list" -> legacy("data/to_list", "", Op.TO_LIST);
			case "to_map" -> legacy("data/to_map", "", Op.TO_MAP);
			case "add" -> legacy("operators/add", "", Op.ADD);
			case "subtract" -> legacy("operators/subtract", "", Op.SUBTRACT);
			case "multiply" -> legacy("operators/multiply", "", Op.MULTIPLY);
			case "divide" -> legacy("operators/divide", "", Op.DIVIDE);
			case "mod" -> legacy("operators/mod", "", Op.MOD);
			case "round" -> legacy("operators/round", "round", Op.ROUND);
			case "floor" -> legacy("operators/round", "floor", Op.FLOOR);
			case "ceil" -> legacy("operators/round", "ceil", Op.CEIL);
			case "abs" -> legacy("operators/abs", "", Op.ABS);
			case "min" -> legacy("operators/min", "min", Op.MIN);
			case "max" -> legacy("operators/min", "max", Op.MAX);
			case "clamp" -> legacy("operators/clamp", "", Op.CLAMP);
			case "map_range" -> legacy("operators/map_range", "", Op.MAP_RANGE);
			case "power" -> legacy("operators/power", "", Op.POWER);
			case "sqrt" -> legacy("operators/sqrt", "", Op.SQRT);
			case "sin" -> legacy("operators/sin", "sin", Op.SIN);
			case "cos" -> legacy("operators/sin", "cos", Op.COS);
			case "tan" -> legacy("operators/sin", "tan", Op.TAN);
			case "equals" -> legacy("operators/equals", "equals", Op.EQUALS);
			case "not_equals" -> legacy("operators/equals", "not_equals", Op.NOT_EQUALS);
			case "less" -> legacy("operators/equals", "less", Op.LESS);
			case "less_equal" -> legacy("operators/equals", "less_equal", Op.LESS_EQUAL);
			case "greater" -> legacy("operators/equals", "greater", Op.GREATER);
			case "greater_equal" -> legacy("operators/equals", "greater_equal", Op.GREATER_EQUAL);
			case "and" -> legacy("operators/and", "", Op.AND);
			case "or" -> legacy("operators/or", "", Op.OR);
			case "not" -> legacy("operators/not", "", Op.NOT);
			case "xor" -> legacy("operators/xor", "", Op.XOR);
			case "random" -> legacy("operators/random", "", Op.RANDOM);
			case "chance" -> legacy("operators/chance", "", Op.CHANCE);
			case "pick_list" -> legacy("operators/pick_list", "", Op.PICK_LIST);
			case "pick_text" -> legacy("operators/pick_text", "", Op.PICK_TEXT);
			case "seed_random" -> legacy("operators/seed_random", "", Op.SEED_RANDOM);
			case "join" -> legacy("text/join", "", Op.JOIN);
			case "format_number" -> legacy("text/format_number", "", Op.FORMAT_NUMBER);
			case "progress_bar" -> legacy("text/progress_bar", "", Op.PROGRESS_BAR);
			case "length" -> legacy("text/length", "", Op.LENGTH);
			case "text_equals" -> legacy("text/text_equals", "", Op.TEXT_EQUALS);
			case "contains" -> legacy("text/contains", "", Op.CONTAINS);
			case "substring" -> legacy("text/substring", "", Op.SUBSTRING);
			case "replace_text" -> legacy("text/replace_text", "", Op.REPLACE_TEXT);
			case "split_list" -> legacy("text/split_list", "", Op.SPLIT_LIST);
			case "parse_number" -> legacy("text/parse_number", "", Op.PARSE_NUMBER);
			case "list" -> legacy("collections/list", "", Op.LIST);
			case "list_length" -> legacy("collections/list_length", "", Op.LIST_LENGTH);
			case "list_get" -> legacy("collections/list_get", "", Op.LIST_GET);
			case "list_add" -> legacy("collections/list_add", "", Op.LIST_ADD);
			case "list_set" -> legacy("collections/list_set", "", Op.LIST_SET);
			case "list_remove" -> legacy("collections/list_remove", "", Op.LIST_REMOVE);
			case "list_join" -> legacy("collections/list_join", "", Op.LIST_JOIN);
			case "map" -> legacy("collections/map", "", Op.MAP);
			case "map_length" -> legacy("collections/map_length", "", Op.MAP_LENGTH);
			case "map_has" -> legacy("collections/map_has", "", Op.MAP_HAS);
			case "map_get" -> legacy("collections/map_get", "", Op.MAP_GET);
			case "map_set" -> legacy("collections/map_set", "", Op.MAP_SET);
			case "map_remove" -> legacy("collections/map_remove", "", Op.MAP_REMOVE);
			case "define_frequency" -> legacy("redstone/define_frequency", "", Op.DEFINE_FREQUENCY);
			case "bind_frequency" -> legacy("redstone/bind_frequency", "", Op.BIND_FREQUENCY);
			case "when_signal_changed" -> legacy("redstone/when_signal_changed", "when_signal_changed", Op.WHEN_SIGNAL_CHANGED);
			case "when_signal_rises" -> legacy("redstone/when_signal_changed", "when_signal_rises", Op.WHEN_SIGNAL_RISES);
			case "when_signal_falls" -> legacy("redstone/when_signal_changed", "when_signal_falls", Op.WHEN_SIGNAL_FALLS);
			case "has_redstone" -> legacy("redstone/has_redstone", "", Op.HAS_REDSTONE);
			case "read_redstone" -> legacy("redstone/read_redstone", "", Op.READ_REDSTONE);
			case "rising_edge" -> legacy("redstone/rising_edge", "rising_edge", Op.RISING_EDGE);
			case "falling_edge" -> legacy("redstone/rising_edge", "falling_edge", Op.FALLING_EDGE);
			case "send_redstone" -> legacy("redstone/send_redstone", "", Op.SEND_REDSTONE);
			case "set_redstone" -> legacy("redstone/set_redstone", "", Op.SET_REDSTONE);
			case "pulse_redstone" -> legacy("redstone/pulse_redstone", "ticks", Op.PULSE_REDSTONE);
			case "pulse_redstone_seconds" -> legacy("redstone/pulse_redstone", "seconds", Op.PULSE_REDSTONE);
			case "set_line" -> legacy("display/set_line", "", Op.SET_LINE);
			case "display" -> legacy("display/display", "", Op.DISPLAY);
			case "display_lines" -> legacy("display/display_lines", "", Op.DISPLAY_LINES);
			case "display_item_list" -> legacy("display/display_item_list", "", Op.DISPLAY_ITEM_LIST);
			case "clear_output" -> legacy("display/clear_output", "", Op.CLEAR_OUTPUT);
			case "update_display" -> legacy("display/update_display", "", Op.UPDATE_DISPLAY);
			case "when_input_port_changed" -> legacy("display/when_input_port_changed", "", Op.WHEN_INPUT_PORT_CHANGED);
			case "read_input_line" -> legacy("display/read_input_line", "", Op.READ_INPUT_LINE);
			case "read_input_port" -> legacy("display/read_input_port", "", Op.READ_INPUT_PORT);
			case "set_stock_frequency" -> legacy("logistics/set_stock_frequency", "", Op.SET_STOCK_FREQUENCY);
			case "has_stock" -> legacy("logistics/has_stock", "", Op.HAS_STOCK);
			case "stock_count" -> legacy("logistics/stock_count", "", Op.STOCK_COUNT);
			case "stock_details" -> legacy("logistics/stock_details", "", Op.STOCK_DETAILS);
			case "stock_total" -> legacy("logistics/stock_total", "stock_total", Op.STOCK_TOTAL);
			case "stock_types" -> legacy("logistics/stock_total", "stock_types", Op.STOCK_TYPES);
			case "order_item" -> legacy("logistics/order_item", "", Op.ORDER_ITEM);
			case "order_batch" -> legacy("logistics/order_batch", "", Op.ORDER_BATCH);
			case "last_order" -> legacy("logistics/last_order", "", Op.LAST_ORDER);
			case "order_result_is" -> legacy("logistics/order_result_is", "", Op.ORDER_RESULT_IS);
			case "order_result" -> legacy("logistics/order_result", "", Op.ORDER_RESULT);
			default -> throw new IllegalArgumentException("Unknown format 6 operation " + name);
		};
	}

	private static Saved legacy(String path, String mode, Op op) {
		return new Saved(ComputerCatalog.id(path), mode, op.shape(), op.isDeclaration());
	}
}
