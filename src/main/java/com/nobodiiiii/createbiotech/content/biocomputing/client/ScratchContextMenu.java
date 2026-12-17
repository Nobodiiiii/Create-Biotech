package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.EnumSet;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;

import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;

final class ScratchContextMenu {
	enum Action {
		COPY("context_menu.copy"), PASTE("context_menu.paste"), DELETE("context_menu.delete");

		final String label;

		Action(String label) { this.label = label; }
	}

	private static final Action[] ROWS = Action.values();
	private static final int WIDTH = 64;
	private static final int ROW_HEIGHT = 14;
	private final EnumSet<Action> enabled = EnumSet.noneOf(Action.class);
	private final Rect bounds;
	private final int rowHeight;

	ScratchContextMenu(Rect panel, int mouseX, int mouseY, boolean canCopy, boolean canPaste, boolean canDelete) {
		if (canCopy) enabled.add(Action.COPY);
		if (canPaste) enabled.add(Action.PASTE);
		if (canDelete) enabled.add(Action.DELETE);
		int width = Math.min(WIDTH, panel.width());
		rowHeight = Math.clamp((panel.height() - 2) / ROWS.length, 0, ROW_HEIGHT);
		int height = Math.min(panel.height(), rowHeight * ROWS.length + 2);
		bounds = new Rect(Math.clamp(mouseX, panel.x(), panel.right() - width),
			Math.clamp(mouseY, panel.y(), panel.bottom() - height), width, height);
	}

	boolean contains(double x, double y) {
		return bounds.contains(x, y);
	}

	boolean isEnabled(Action action) {
		return enabled.contains(action);
	}

	@Nullable
	Action actionAt(double x, double y) {
		if (rowHeight == 0 || !bounds.inflate(-1).contains(x, y))
			return null;
		Action row = ROWS[(int) ((y - bounds.y() - 1) / rowHeight)];
		return isEnabled(row) ? row : null;
	}

	void render(GuiGraphics graphics, Font font, int mouseX, int mouseY) {
		if (bounds.width() < 2 || bounds.height() < 2)
			return;
		ScratchPanelArt.recess(graphics, bounds, 0xff352f28, 0xffa18b6e);
		Action hovered = actionAt(mouseX, mouseY);
		for (int i = 0; i < ROWS.length; i++) {
			Action row = ROWS[i];
			Rect area = new Rect(bounds.x() + 1, bounds.y() + 1 + i * rowHeight, bounds.width() - 2, rowHeight);
			if (row == hovered)
				ScratchPanelArt.fill(graphics, area, 0xff72583a);
			if (rowHeight < font.lineHeight)
				continue;
			String label = ScratchCanvas.shorten(font, ScratchCanvas.text(row.label).getString(), bounds.width() - 8);
			int color = isEnabled(row) ? ScratchPanelArt.LABEL_COLOR : 0xffa29887;
			graphics.drawString(font, label, bounds.x() + 4, area.centeredTextY(font), color, false);
		}
	}
}
