package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Scrollbar;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

final class ScratchNameDropdown {
	private static final int ROW_HEIGHT = 14;
	private static final int MAX_ROWS = 8;
	private static final int TEXT_INSET = 4;
	private static final int SCROLLBAR_GUTTER = Scrollbar.WIDTH + 1;
	private final IntConsumer onSelect;
	private final List<String> names;
	private final String emptyLabel;
	private final float originX;
	private final float originY;
	private final float scale;
	private final Rect bounds;
	private final int rows;
	private final boolean scrollable;
	private final float textScale;
	private int first;
	private int selected;

	ScratchNameDropdown(Font font, List<String> names, int initial, String emptyLabel, Rect anchor,
		Rect panel, Rect available, float scale, IntConsumer onSelect) {
		this.names = names;
		this.onSelect = onSelect;
		this.emptyLabel = emptyLabel;
		this.scale = Math.max(0.1f, scale);
		int wanted = Math.clamp(names.size(), 1, MAX_ROWS);
		int preferredHeight = wanted * ROW_HEIGHT + 2;
		float scaledPreferredHeight = preferredHeight * this.scale;
		float y = anchor.bottom() + scaledPreferredHeight <= panel.bottom() ? anchor.bottom()
			: Math.max(panel.y(), anchor.y() - scaledPreferredHeight);
		float availableLocalHeight = (panel.bottom() - y) / this.scale;
		rows = Math.clamp((int) Math.floor((availableLocalHeight - 2) / ROW_HEIGHT), 1, wanted);
		scrollable = names.size() > rows;
		int localHeight = rows * ROW_HEIGHT + 2;
		originY = y;

		int labelWidth = names.stream().mapToInt(font::width).max().orElseGet(() -> font.width(emptyLabel));
		int padding = 2 * TEXT_INSET + (scrollable ? SCROLLBAR_GUTTER : 0);
		int preferredWidth = Math.max((int) Math.ceil(anchor.width() / this.scale), labelWidth + padding);
		Rect horizontal = preferredWidth * this.scale <= panel.width() ? panel : available;
		int maxLocalWidth = Math.max(1, (int) Math.floor(horizontal.width() / this.scale));
		int localWidth = Math.min(preferredWidth, maxLocalWidth);
		float scaledWidth = localWidth * this.scale;
		originX = Math.clamp((float) anchor.x(), (float) horizontal.x(), Math.max((float) horizontal.x(), horizontal.right() - scaledWidth));
		bounds = new Rect(0, 0, localWidth, localHeight);
		// Fit the entire label on one line even when it is wider than the screen.
		int textWidth = Math.max(1, localWidth - padding);
		textScale = labelWidth > textWidth ? textWidth / (float) labelWidth : 1;

		selected = Math.max(0, initial);
		scroll(selected - rows + 1);
	}

	void select(int index) {
		if (index >= 0 && index < names.size())
			onSelect.accept(index);
	}

	int indexAt(double x, double y) {
		double localX = (x - originX) / scale;
		double localY = (y - originY) / scale;
		if (!bounds.inflate(-1).contains(localX, localY) || scrollable && localX >= bounds.right() - SCROLLBAR_GUTTER)
			return -1;
		int index = first + (int) ((localY - 1) / ROW_HEIGHT);
		return index < names.size() ? index : -1;
	}

	void scroll(int delta) {
		setFirst(first + delta);
	}

	private void setFirst(int index) {
		first = Math.clamp(index, 0, Math.max(0, names.size() - rows));
		selected = Math.clamp(selected, first, first + rows - 1);
	}

	private Scrollbar scrollbar() {
		return new Scrollbar(bounds.right() - SCROLLBAR_GUTTER, 1, rows * ROW_HEIGHT, rows, names.size(), first);
	}

	@Nullable
	DoubleConsumer startScrollbarDrag(double x, double y) {
		DoubleConsumer drag = scrollbar().startDrag((x - originX) / scale, (y - originY) / scale, this::setFirst);
		return drag == null ? null : panelY -> drag.accept((panelY - originY) / scale);
	}

	void moveSelection(int delta) {
		if (names.isEmpty())
			return;
		selected = Math.clamp(selected + delta, 0, names.size() - 1);
		first = Math.clamp(first, Math.max(0, selected - rows + 1), selected);
	}

	int selected() { return names.isEmpty() ? -1 : selected; }

	void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		graphics.pose().pushPose();
		graphics.pose().translate(originX, originY, 0);
		graphics.pose().scale(scale, scale, 1);
		ScratchPanelArt.recess(graphics, bounds, 0xff352f28, 0xffa18b6e);
		int hovered = indexAt(mouseX, mouseY);
		int right = bounds.right() - (scrollable ? SCROLLBAR_GUTTER : 0) - 1;
		int textX = TEXT_INSET;
		int textOffsetY = Math.round((ROW_HEIGHT - (font.lineHeight - 1) * textScale) / 2f);
		for (int row = 0; row < rows; row++) {
			int index = first + row;
			int y = 1 + row * ROW_HEIGHT;
			if (!names.isEmpty() && index == selected)
				graphics.fill(1, y, right, y + ROW_HEIGHT, 0xff554534);
			if (index == hovered)
				graphics.fill(1, y, right, y + ROW_HEIGHT, 0xff72583a);
			String label = names.isEmpty() ? emptyLabel : names.get(index);
			graphics.pose().pushPose();
			graphics.pose().translate(textX, y + textOffsetY, 0);
			graphics.pose().scale(textScale, textScale, 1);
			graphics.drawString(font, label, 0, 0, ScratchPanelArt.LABEL_COLOR, false);
			graphics.pose().popPose();
		}
		scrollbar().render(graphics, (mouseX - originX) / scale, (mouseY - originY) / scale);
		graphics.pose().popPose();
	}
}
