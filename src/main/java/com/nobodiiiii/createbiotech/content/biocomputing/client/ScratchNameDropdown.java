package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.text;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.NameControl;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

final class ScratchNameDropdown {
	private static final int ROW_HEIGHT = 14;
	private static final int MAX_ROWS = 8;
	final NameControl control;
	final List<String> names;
	private final String emptyLabel;
	private final Rect bounds;
	private final int rows;
	private int first;
	private int selected;

	ScratchNameDropdown(NameControl control, List<String> names, Rect anchor, int bottom) {
		this.control = control;
		this.names = names;
		emptyLabel = names.isEmpty() ? text("no_names." + control.point().choiceDeclaration().key()).getString() : "";
		int wanted = Math.clamp(names.size(), 1, MAX_ROWS);
		rows = Math.clamp((bottom - anchor.y() - 2) / ROW_HEIGHT, 1, wanted);
		int height = rows * ROW_HEIGHT + 2;
		bounds = new Rect(anchor.x(), anchor.y(), anchor.width(), height);
		selected = Math.max(0, names.indexOf(control.point().field().selection()));
		if (control.point().field().isChannel() && control.point().field().value instanceof ScratchDraft.Tile)
			selected = 0;
		scroll(selected - rows + 1);
	}

	int indexAt(double x, double y) {
		if (!bounds.inflate(-1).contains(x, y) || names.size() > rows && x >= bounds.right() - 6)
			return -1;
		int index = first + (int) ((y - bounds.y() - 1) / ROW_HEIGHT);
		return index < names.size() ? index : -1;
	}

	void scroll(int delta) {
		first = Math.clamp(first + delta, 0, Math.max(0, names.size() - rows));
		selected = Math.clamp(selected, first, first + rows - 1);
	}

	void moveSelection(int delta) {
		if (names.isEmpty())
			return;
		selected = Math.clamp(selected + delta, 0, names.size() - 1);
		first = Math.clamp(first, Math.max(0, selected - rows + 1), selected);
	}

	int selected() { return names.isEmpty() ? -1 : selected; }

	@Nullable
	String render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		ScratchPanelArt.recess(graphics, bounds, 0xff352f28, 0xffa18b6e);
		int hovered = indexAt(mouseX, mouseY);
		String tooltip = null;
		for (int row = 0; row < rows; row++) {
			int index = first + row;
			int y = bounds.y() + 1 + row * ROW_HEIGHT;
			int right = bounds.right() - (names.size() > rows ? 7 : 1);
			if (!names.isEmpty() && index == selected)
				graphics.fill(bounds.x() + 1, y, right, y + ROW_HEIGHT, 0xff554534);
			if (index == hovered)
				graphics.fill(bounds.x() + 1, y, right, y + ROW_HEIGHT, 0xff72583a);
			String label = names.isEmpty() ? emptyLabel : names.get(index);
			String caption = ScratchCanvas.shorten(font, label, right - bounds.x() - 8);
			graphics.drawString(font, caption, bounds.x() + 4, y + (ROW_HEIGHT - font.lineHeight) / 2, ScratchPanelArt.LABEL_COLOR, false);
			if ((index == hovered || names.isEmpty() && bounds.contains(mouseX, mouseY)) && !caption.equals(label))
				tooltip = label;
		}
		ScratchPanelArt.scrollBar(graphics, bounds.right() - 6, bounds.y() + 1, rows * ROW_HEIGHT,
			names.size() * ROW_HEIGHT, first * ROW_HEIGHT);
		return tooltip;
	}
}
