package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;

final class ScratchPanelArt {
	private static final ResourceLocation WIDGETS = CreateBiotech.asResource("textures/gui/biocomputing/editor_widgets.png");
	private static final ResourceLocation FRAME = CreateBiotech.asResource("biocomputing/editor_frame");
	private static final ResourceLocation TITLE_VILLAGER = CreateBiotech.asResource("biocomputing/title_villager");
	private static final ResourceLocation PALETTE = CreateBiotech.asResource("biocomputing/palette");
	private static final ResourceLocation WORKSPACE = CreateBiotech.asResource("biocomputing/workspace");
	private static final ResourceLocation CONSOLE = CreateBiotech.asResource("biocomputing/console");
	private static final int WIDGETS_WIDTH = 128;
	private static final int WIDGETS_HEIGHT = 32;
	static final int SYMBOL_SIZE = 12;
	static final int LABEL_COLOR = 0xfff2ecdf;

	private static final Finish BUTTON = new Finish(0xff878889, 0xffd5d6d4, 0xff525253, 0xff3b3b3b);
	private static final Finish TAB = new Finish(0xff646465, 0xffa5a4a2, 0xff454344, 0xff201d1b);
	private static final Finish SELECTED_TAB = new Finish(0xff72583a, 0xffd4ad67, 0xff48351f, 0xff271e17);
	private static final Finish SAVE = new Finish(0xff537044, 0xffafb98a, 0xff364c30, 0xff30392a);
	private static final Finish DISABLED = new Finish(0xff656461, 0xff8a8985, 0xff51514f, 0xff474642);

	enum Symbol {
		RUN(0, 0xffe4efcb), STOP(1, 0xffedcdc7), SAVE(2), COPY(3), PASTE(4),
		CENTER(5), HELP(6), RELOAD(7);

		private final int index;
		private final int color;

		Symbol(int index) { this(index, LABEL_COLOR); }

		Symbol(int index, int color) {
			this.index = index;
			this.color = color;
		}

		void draw(GuiGraphics graphics, int x, int y, int tint) {
			RenderSystem.enableBlend();
			graphics.setColor(FastColor.ARGB32.red(tint) / 255f, FastColor.ARGB32.green(tint) / 255f,
				FastColor.ARGB32.blue(tint) / 255f, 1);
			graphics.blit(WIDGETS, x, y, index % 8 * 16, index / 8 * 16,
				SYMBOL_SIZE, SYMBOL_SIZE, WIDGETS_WIDTH, WIDGETS_HEIGHT);
			graphics.setColor(1, 1, 1, 1);
			RenderSystem.disableBlend();
		}
	}

	private ScratchPanelArt() {}

	static void background(GuiGraphics graphics, Rect frame, Rect titleVillager, Rect palette, Rect workspace, Rect console) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		// The frame sprite includes a two-pixel drop shadow beyond the panel bounds.
		graphics.blitSprite(FRAME, frame.x(), frame.y(), frame.width() + 2, frame.height() + 2);
		graphics.blitSprite(TITLE_VILLAGER, titleVillager.x(), titleVillager.y(), titleVillager.width(), titleVillager.height());
		graphics.blitSprite(PALETTE, palette.x(), palette.y(), palette.width(), palette.height());
		graphics.blitSprite(WORKSPACE, workspace.x(), workspace.y(), workspace.width(), workspace.height());
		graphics.blitSprite(CONSOLE, console.x(), console.y(), console.width(), console.height());
		RenderSystem.disableBlend();
	}

	static void resizeGrip(GuiGraphics graphics, Rect area, boolean hovered) {
		for (int i = 0; i < 3; i++) {
			for (int j = 0; j <= i; j++) {
				int x = area.right() - 4 - 3 * j;
				int y = area.bottom() - 4 - 3 * (i - j);
				graphics.fill(x, y, x + 2, y + 2, hovered ? 0xff58442d : 0xff787672);
			}
		}
	}

	static void recess(GuiGraphics graphics, Rect area, int color, int lip) {
		fill(graphics, area, lip);
		graphics.fill(area.x(), area.y(), area.right() - 1, area.bottom() - 1, 0xff25241e);
		fill(graphics, area.inflate(-1), color);
	}

	/** Track geometry is in local pixels. The list position can be in rows or pixels. */
	record Scrollbar(int x, int y, int height, int visible, int total, int position) {
		static final int WIDTH = 5;

		Scrollbar {
			position = Math.clamp(position, 0, Math.max(0, total - visible));
		}

		int limit() { return Math.max(0, total - visible); }

		private int thumbHeight() {
			return Math.min(height - 1, Math.max(6, (int) ((long) height * visible / total)));
		}

		private int thumbTop() {
			return y + (int) Math.round((height - thumbHeight()) * (double) position / limit());
		}

		private boolean contains(double mouseX, double mouseY) {
			return height > 1 && limit() > 0 && mouseX >= x && mouseX < x + WIDTH && mouseY >= y && mouseY < y + height;
		}

		void render(GuiGraphics graphics, double mouseX, double mouseY) {
			if (height <= 1 || limit() == 0)
				return;
			int top = thumbTop();
			boolean hovered = contains(mouseX, mouseY);
			recess(graphics, new Rect(x, y, WIDTH, height), 0xff362d24, 0xff594a3b);
			graphics.fill(x + 1, top, x + WIDTH - 1, top + thumbHeight(), hovered ? 0xffc0a689 : 0xff9a8265);
			graphics.fill(x + 1, top, x + WIDTH - 1, top + 1, hovered ? 0xffe0cc9f : 0xffc0a689);
		}

		@Nullable
		DoubleConsumer startDrag(double mouseX, double mouseY, IntConsumer setPosition) {
			if (!contains(mouseX, mouseY))
				return null;
			double unitsPerPixel = limit() / (double) (height - thumbHeight());
			boolean onThumb = mouseY >= thumbTop() && mouseY < thumbTop() + thumbHeight();
			// Anchor to the exact list position so grabbing a rounded thumb cannot move the list.
			double start = onThumb ? position : (mouseY - y - thumbHeight() / 2.0) * unitsPerPixel;
			DoubleConsumer drag = currentY -> setPosition.accept(
				Math.clamp(Math.round(start + (currentY - mouseY) * unitsPerPixel), 0, limit()));
			if (!onThumb)
				drag.accept(mouseY);
			return drag;
		}
	}

	static void fill(GuiGraphics graphics, Rect area, int color) {
		if (area.width() > 0 && area.height() > 0)
			graphics.fill(area.x(), area.y(), area.right(), area.bottom(), color);
	}

	private static void bevel(GuiGraphics graphics, Rect bounds, Finish finish) {
		fill(graphics, bounds, finish.edge());
		fill(graphics, bounds.inflate(-1), finish.light());
		graphics.fill(bounds.x() + 2, bounds.y() + 2, bounds.right() - 1, bounds.bottom() - 1, finish.shade());
		fill(graphics, bounds.inflate(-2), finish.face());
	}

	static final class PanelButton extends Button {
		@Nullable
		private final Symbol symbol;
		private final boolean iconOnly;
		private final ItemStack itemIcon;
		@Nullable Component shortLabel;
		Rect panelBounds;
		private float drawScale = 1;
		boolean selected;
		boolean toggle;

		PanelButton(int width, int height, Component label, Symbol symbol, boolean iconOnly, Runnable action) {
			this(width, height, label, symbol, iconOnly, ItemStack.EMPTY, action);
		}

		PanelButton(int width, int height, Component label, ItemStack itemIcon, Runnable action) {
			this(width, height, label, null, false, itemIcon, action);
		}

		private PanelButton(int width, int height, Component label, @Nullable Symbol symbol, boolean iconOnly, ItemStack itemIcon, Runnable action) {
			super(0, 0, width, height, label, ignored -> action.run(), DEFAULT_NARRATION);
			this.panelBounds = new Rect(0, 0, width, height);
			this.symbol = symbol;
			this.iconOnly = iconOnly;
			this.itemIcon = itemIcon;
		}

		void setScreenBounds(Rect bounds, float scale) {
			setRectangle(bounds.width(), bounds.height(), bounds.x(), bounds.y());
			drawScale = scale;
		}

		boolean isLabelTruncated(Font font) {
			if (iconOnly)
				return true;
			String label = getMessage().getString();
			boolean showSymbol = symbol != null && font.width(label) + SYMBOL_SIZE + 3 <= panelBounds.width() - 6;
			boolean hasItem = !itemIcon.isEmpty();
			int iconSpace = toggle ? 19 : hasItem ? SYMBOL_SIZE + 2 : showSymbol ? SYMBOL_SIZE + 3 : 0;
			int captionWidth = panelBounds.width() - (hasItem ? 4 : 6) - iconSpace;
			return font.width(label) > captionWidth;
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			// Screen-space bounds drive the standard button's hover, focus, click and tooltip handling.
			graphics.pose().pushPose();
			float x = getX() + (getWidth() - panelBounds.width() * drawScale) / 2;
			float y = getY() + (getHeight() - panelBounds.height() * drawScale) / 2;
			graphics.pose().translate(x, y, 0);
			graphics.pose().scale(drawScale, drawScale, 1);
			drawButton(graphics, new Rect(0, 0, panelBounds.width(), panelBounds.height()));
			graphics.pose().popPose();
		}

		private void drawButton(GuiGraphics graphics, Rect area) {
			Finish finish;
			if (!active)
				finish = DISABLED;
			else if (selected)
				finish = SELECTED_TAB;
			else if (symbol == null)
				finish = TAB;
			else
				finish = symbol == Symbol.SAVE ? SAVE : BUTTON;
			bevel(graphics, area, finish);
			if (active && isHoveredOrFocused())
				graphics.renderOutline(area.x(), area.y(), area.width(), area.height(), 0xffe0cc9f);

			Font font = Minecraft.getInstance().font;
			String label = getMessage().getString();
			boolean showSymbol = symbol != null && (iconOnly || font.width(label) + SYMBOL_SIZE + 3 <= area.width() - 6);
			boolean hasItem = !itemIcon.isEmpty();
			int iconSpace = toggle ? 19 : hasItem ? SYMBOL_SIZE + 2 : showSymbol && !iconOnly ? SYMBOL_SIZE + 3 : 0;
			int center = area.x() + area.width() / 2;
			int captionWidth = area.width() - (hasItem ? 4 : 6) - iconSpace;
			if (shortLabel != null && font.width(label) > captionWidth)
				label = shortLabel.getString();
			String caption = iconOnly ? "" : ScratchCanvas.shorten(font, label, captionWidth);
			int contentWidth = font.width(caption) + (caption.isEmpty() ? 0 : iconSpace);
			int x = area.x() + (area.width() - contentWidth) / 2;
			int y = area.y() + (area.height() - font.lineHeight) / 2;
			int iconX = caption.isEmpty() ? center - SYMBOL_SIZE / 2 : x;
			int iconY = area.y() + (area.height() - SYMBOL_SIZE) / 2;
			if (toggle) {
				Rect track = new Rect(iconX, iconY + 1, 16, 10);
				recess(graphics, track, selected ? 0xff648e42 : 0xff353331, finish.light());
				bevel(graphics, new Rect(iconX + (selected ? 8 : 1), iconY + 2, 7, 8), active ? BUTTON : DISABLED);
			} else if (hasItem) {
				graphics.pose().pushPose();
				graphics.pose().translate(iconX, iconY, 0);
				graphics.pose().scale(SYMBOL_SIZE / 16f, SYMBOL_SIZE / 16f, 1);
				graphics.renderFakeItem(itemIcon, 0, 0);
				graphics.pose().popPose();
			} else if (showSymbol) {
				symbol.draw(graphics, iconX + 1, iconY + 1, finish.shade());
				symbol.draw(graphics, iconX, iconY, active ? symbol.color : 0xffb2afa6);
			}
			if (!caption.isEmpty())
				graphics.drawString(font, caption, x + iconSpace, y, active ? LABEL_COLOR : 0xffc5c0b5, true);
		}
	}

	private record Finish(int face, int light, int shade, int edge) {}
}
