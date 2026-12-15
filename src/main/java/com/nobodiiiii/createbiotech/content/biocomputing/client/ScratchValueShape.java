package com.nobodiiiii.createbiotech.content.biocomputing.client;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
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
			case Tile tile -> valueOf(tile.definition.result().name());
		};
	}

	static ScratchValueShape forInput(Tile tile, int index) {
		return valueOf(tile.definition.slot(index).hint().name());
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
