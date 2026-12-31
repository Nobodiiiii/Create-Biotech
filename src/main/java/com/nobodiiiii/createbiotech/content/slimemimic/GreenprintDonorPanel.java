package com.nobodiiiii.createbiotech.content.slimemimic;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.narration.NarratedElementType;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.player.Inventory;

/** The table checks the viewer's inventory. The Greenprint viewer supplies no inventory. */
final class GreenprintDonorPanel extends AbstractWidget {
	private static final String UI = "gui.create_biotech.greenprint_table.";
	private static final ResourceLocation PREVIEW = CreateBiotech.asResource("greenprint_table/preview");
	static final int HEADER = 15;
	static final int FOOTER = 2;
	static final int GAP = 4;
	private static final int ROW = 18;
	private static final int COLUMN_WIDTH = 74;
	private static final int MIN_COLUMN_WIDTH = 42;
	private static final int SCREEN_MARGIN = 2;

	@Nullable private final Inventory inventory;
	private final Map<EntityType<?>, GreenprintPreview> icons = new HashMap<>();
	private List<EntityType<?>> required = List.of();
	@Nullable private GreenprintTableMenu.Donors selection;
	private int first;
	private int rows;
	private int columns;

	GreenprintDonorPanel(@Nullable Inventory inventory) {
		super(0, 0, 0, 0, Component.translatable(UI + "donors"));
		this.inventory = inventory;
		visible = false;
	}

	void setSpecimen(@Nullable GreenprintData.Specimen specimen, @Nullable GreenprintPreview preview) {
		required = specimen == null ? List.of() : specimen.donors();
		selection = null;
		icons.clear();
		// A single unassembled creature can reuse its preview, including the recorded variant.
		if (specimen != null && specimen.assembly() == null && preview != null)
			icons.put(specimen.type(), preview);
		first = 0;
		visible = !required.isEmpty();
	}

	/** Reserve a matching left preview only on the table. Return the adjusted main window origin. */
	int layout(int screenWidth, int screenHeight, int left, int top, int mainWidth, boolean leftPreview) {
		int maxRows = Math.max(1, (screenHeight - 2 * SCREEN_MARGIN - HEADER - FOOTER) / ROW);
		int leftColumns = leftPreview ? 1 : 0;
		int sideSpace = screenWidth - mainWidth - 2 * SCREEN_MARGIN - (1 + leftColumns) * GAP;
		columns = required.size() > maxRows && sideSpace >= (2 + leftColumns) * MIN_COLUMN_WIDTH ? 2 : 1;
		int columnWidth = Math.min(COLUMN_WIDTH, sideSpace / (columns + leftColumns));
		if (visible) {
			int minLeft = SCREEN_MARGIN + leftColumns * (columnWidth + GAP);
			int maxLeft = screenWidth - SCREEN_MARGIN - mainWidth - GAP - columns * columnWidth;
			left = Math.clamp(left, minLeft, maxLeft);
		} else if (leftPreview) {
			columnWidth = Math.min(columnWidth, left - GAP - SCREEN_MARGIN);
		}
		rows = Math.min(maxRows, Math.ceilDiv(required.size(), columns));
		first = Math.min(first, Math.max(0, required.size() - rows * columns));
		int panelHeight = visible ? HEADER + rows * ROW + FOOTER : 0;
		int y = Math.min(top, screenHeight - SCREEN_MARGIN - panelHeight);
		setRectangle(columns * columnWidth, panelHeight, left + mainWidth + GAP, Math.max(SCREEN_MARGIN, y));
		return left;
	}

	int columnWidth() {
		return width / columns;
	}

	boolean checkInventory() {
		if (required.isEmpty())
			return false;
		selection = inventory == null ? null : GreenprintTableMenu.findDonors(inventory, required);
		return selection == null || selection.missing().isEmpty();
	}

	boolean consumes(int slot) {
		return selection != null && selection.missing().isEmpty() && selection.slots().contains(slot);
	}

	static void drawPanel(GuiGraphics graphics, Font font, int x, int y, int width, int height, String label) {
		Component caption = Component.translatable(UI + label);
		if (font.width(caption) > width - 6)
			caption = Component.translatable(UI + label + "_short");
		graphics.blitSprite(PREVIEW, x, y, width, height);
		graphics.drawString(font, caption, x + (width - font.width(caption)) / 2, y + 4, 0x505050, false);
	}

	@Override
	protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int x = getX(), y = getY();
		var font = Minecraft.getInstance().font;
		drawPanel(graphics, font, x, y, width, height, "donors");
		int capacity = rows * columns;
		boolean scrollable = required.size() > capacity;
		int columnWidth = columnWidth();
		for (int i = 0; i < Math.min(required.size() - first, capacity); i++) {
			EntityType<?> type = required.get(first + i);
			int left = x + i / rows * columnWidth;
			int right = left + columnWidth - (scrollable && i / rows == columns - 1 ? 8 : 4);
			int top = y + HEADER + i % rows * ROW;
			icons.computeIfAbsent(type, GreenprintPreview::forDonor).renderInTable(graphics, left + 13, top + 9, 16);
			renderScrollingString(graphics, font, type.getDescription(), left + 23, left + 23, top, right, top + ROW,
				selection != null && selection.missing().contains(type) ? 0xff5555 : 0xffffff);
		}
		if (scrollable) {
			int right = x + width - 8;
			int track = rows * ROW;
			int thumb = Math.max(8, track * capacity / required.size());
			int top = y + HEADER + (track - thumb) * first / (required.size() - capacity);
			graphics.fill(right + 1, y + HEADER, right + 4, y + HEADER + track, 0x88444444);
			graphics.fill(right + 1, top, right + 4, top + thumb, 0xffeeeeee);
		}
	}

	@Override
	public boolean mouseScrolled(double x, double y, double dx, double dy) {
		int overflow = required.size() - rows * columns;
		if (dy == 0 || overflow <= 0)
			return false;
		first = Math.clamp(first + (dy > 0 ? -1 : 1), 0, overflow);
		return true;
	}

	@Override
	protected boolean isValidClickButton(int button) {
		return false;
	}

	@Override
	protected void updateWidgetNarration(NarrationElementOutput output) {
		output.add(NarratedElementType.TITLE, getMessage());
	}
}
