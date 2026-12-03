package com.nobodiiiii.createbiotech.content.biocomputing.client;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Slot;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchBlockArt.Region;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Datum;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Element;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Tile;

/** Editor silhouettes for preferred input types and the known results of value blocks. */
enum ScratchValueShape {
	ANY(Region.ANY), NUMBER(Region.NUMBER), TEXT(Region.TEXT), BOOLEAN(Region.BOOLEAN),
	ITEM(Region.ITEM), ITEM_TAG(Region.ITEM), STOCK_LINK(Region.ITEM), LIST(Region.LIST), MAP(Region.MAP);

	final Region region;

	ScratchValueShape(Region region) { this.region = region; }

	static ScratchValueShape of(Element element) {
		return switch (element) {
			case Datum datum -> of(datum.type);
			case Tile tile -> switch (tile.op.operation()) {
				case SUBTRACT, MULTIPLY, DIVIDE, MOD, ROUND, FLOOR, CEIL, ABS, MAP_RANGE, CLAMP, MIN, MAX, POWER, SQRT,
					SIN, COS, TAN, RANDOM, LENGTH, PARSE_NUMBER, LIST_LENGTH, MAP_LENGTH, READ_REDSTONE, TIMER,
					STOCK_COUNT, STOCK_TOTAL, STOCK_TYPES, TO_NUMBER -> NUMBER;
				case ORDER_RESULT, PICK_TEXT, JOIN, SUBSTRING, REPLACE_TEXT, FORMAT_NUMBER, PROGRESS_BAR, LIST_JOIN, READ_INPUT_LINE, TO_TEXT -> TEXT;
				case TO_ITEM -> ITEM;
				case SPLIT_LIST, LIST, TO_LIST, READ_INPUT_PORT -> LIST;
				case STOCK_DETAILS, MAP, TO_MAP -> MAP;
				default -> tile.op.shape() == Shape.BOOLEAN ? BOOLEAN : ANY;
			};
		};
	}

	static ScratchValueShape forInput(Op op, int index) {
		Slot slot = op.slot(index);
		return switch (slot.socket()) {
			case CHANNEL, ORDER_RESULT -> TEXT;
			case STOCK_LINK -> STOCK_LINK;
			case CONDITION -> BOOLEAN;
			case LIST, LIST_REFERENCE, LIST_TARGET, STOCK_ITEMS -> LIST;
			case MAP, MAP_REFERENCE, MAP_TARGET, ORDER_ITEMS -> MAP;
			case VARIABLE_NAME, FIXED_NAME, CHANNEL_LABEL -> ANY;
			case VALUE -> switch (op.operation()) {
				case FOR_EACH, ADD, EQUALS, LESS, GREATER, LESS_EQUAL, GREATER_EQUAL, NOT_EQUALS, JOIN, PARSE_NUMBER, PICK_LIST, DEFINE_VARIABLE, SET, LIST_ADD, MAP_SET, MAP_REMOVE, MAP_GET,
					MAP_HAS, DISPLAY, DISPLAY_LINES, LIST, MAP, TO_TEXT, TO_NUMBER, TO_BOOLEAN, TO_ITEM, TO_LIST, TO_MAP -> ANY;
				case LIST_SET -> index == 1 ? NUMBER : ANY;
				case SET_LINE -> index == 0 ? NUMBER : ANY;
				default -> of(slot.dataType());
			};
		};
	}

	private static ScratchValueShape of(DataType type) {
		return switch (type) {
			case NUMBER -> NUMBER;
			case TEXT, CHANNEL_NAME -> TEXT;
			case BOOLEAN -> BOOLEAN;
			case ITEM -> ITEM;
			case ITEM_TAG -> ITEM_TAG;
			case STOCK_LINK -> STOCK_LINK;
		};
	}

}
