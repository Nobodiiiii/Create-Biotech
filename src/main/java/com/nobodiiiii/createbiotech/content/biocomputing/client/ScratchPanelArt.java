package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;

import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FastColor;
import net.minecraft.world.item.ItemStack;

final class ScratchPanelArt {
	private static final ResourceLocation FRAME = CreateBiotech.asResource("biocomputing/editor_frame");
	private static final ResourceLocation TITLE_VILLAGER = CreateBiotech.asResource("biocomputing/title_villager");
	private static final ResourceLocation PALETTE = CreateBiotech.asResource("biocomputing/palette");
	private static final ResourceLocation WORKSPACE = CreateBiotech.asResource("biocomputing/workspace");
	private static final ResourceLocation CONSOLE = CreateBiotech.asResource("biocomputing/console");
	private static final int ITEM_SIZE = 12;
	static final int LABEL_COLOR = 0xfff2ecdf;

	private static final Finish HOVER = new Finish(0xff8892c9, 0xffffffff, 0xffafb6da, 0xff444964);
	private static final Finish TAB = new Finish(0xff747474, 0xffe2e2e2, 0xffe2e2e2, 0xff000000);
	private static final Finish SELECTED_TAB = new Finish(0xff72583a, 0xff48351f, 0xff48351f, 0xffd4ad67);
	private static final Finish SELECTED_HOVER = new Finish(0xff916d40, 0xff48351f, 0xff48351f, 0xffffeb8c);

	private ScratchPanelArt() {}

	static void background(GuiGraphics graphics, Rect frame, Rect titleVillager, Rect palette, Rect workspace, Rect console) {
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		graphics.blitSprite(FRAME, frame.x(), frame.y(), frame.width(), frame.height());
		graphics.blitSprite(TITLE_VILLAGER, titleVillager.x(), titleVillager.y(), titleVillager.width(), titleVillager.height());
		graphics.blitSprite(PALETTE, palette.x(), palette.y(), palette.width(), palette.height());
		graphics.blitSprite(WORKSPACE, workspace.x(), workspace.y(), workspace.width(), workspace.height());
		graphics.blitSprite(CONSOLE, console.x(), console.y(), console.width(), console.height());
		RenderSystem.disableBlend();
	}

	static void inventory(GuiGraphics graphics, Rect area) {
		// The stock inventory is 176 x 100 plus an arrow. Continue the straight edge over the arrow base.
		AllGuiTextures inv = AllGuiTextures.PLAYER_INVENTORY;
		graphics.blit(inv.location, area.x(), area.y(), 0, 0, area.width(), area.height());
		graphics.blit(inv.location, area.x() + 44, area.y() + 97, 64, 97, 16, 3);
	}

	static void statusLamp(GuiGraphics graphics, int x, int y, int color) {
		// Tint the white cap of the train map switch.
		AllGuiTextures lamp = AllGuiTextures.TRAINMAP_TOGGLE_ON;
		graphics.setColor(FastColor.ARGB32.red(color) / 255f, FastColor.ARGB32.green(color) / 255f,
			FastColor.ARGB32.blue(color) / 255f, 1);
		graphics.blit(lamp.location, x, y, lamp.getStartX() + 6, lamp.getStartY(), 6, 7);
		graphics.setColor(1, 1, 1, 1);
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
		bevel(graphics, area, new Finish(color, 0xff25241e, 0xff25241e, lip));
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

		void renderTerminal(GuiGraphics graphics, double mouseX, double mouseY) {
			if (height <= 1 || limit() == 0)
				return;
			recess(graphics, new Rect(x, y, WIDTH, height), 0xff143048, 0xff68849f);
			int top = thumbTop(), h = thumbHeight();
			AllGuiTextures cap = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_TOP;
			AllGuiTextures pad = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_PAD;
			AllGuiTextures end = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_BOT;
			graphics.blit(cap.location, x, top, cap.getStartX(), cap.getStartY(), WIDTH, 3);
			graphics.blit(pad.location, x, top + 3, WIDTH, h - 5, pad.getStartX(), pad.getStartY(), WIDTH, 1, 256, 256);
			graphics.blit(end.location, x, top + h - 2, end.getStartX(), end.getStartY() + end.getHeight() - 2, WIDTH, 2);
			if (contains(mouseX, mouseY))
				graphics.fill(x, top, x + WIDTH, top + h, 0x40ffffff);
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
		int x = bounds.x(), y = bounds.y(), right = bounds.right(), bottom = bounds.bottom();
		// Offset the two edges by one pixel to leave the top-right and bottom-left corners exposed.
		fill(graphics, bounds, finish.face());
		graphics.fill(x, y, right - 1, bottom - 1, finish.left());
		if (finish.top() != finish.left())
			graphics.fill(x, y, right - 1, y + 1, finish.top());
		graphics.fill(x + 1, y + 1, right, bottom, finish.shade());
		graphics.fill(x + 1, y + 1, right - 1, bottom - 1, finish.face());
	}

	static final class PanelButton extends Button {
		@Nullable private final ScreenElement icon;
		@Nullable private final ItemStack itemIcon;
		@Nullable Component shortLabel;
		Rect panelBounds;
		private float drawX, drawY, drawScale = 1;
		boolean selected;

		PanelButton(int size, Component label, ScreenElement icon, Runnable action) {
			this(size, size, label, icon, null, action);
		}

		PanelButton(int width, int height, Component label, @Nullable ItemStack itemIcon, Runnable action) {
			this(width, height, label, null, itemIcon, action);
		}

		private PanelButton(int width, int height, Component label, @Nullable ScreenElement icon, @Nullable ItemStack itemIcon, Runnable action) {
			super(0, 0, width, height, label, ignored -> action.run(), DEFAULT_NARRATION);
			this.panelBounds = new Rect(0, 0, width, height);
			this.icon = icon;
			this.itemIcon = itemIcon;
		}

		void setScreenBounds(Rect bounds, Rect panel, float scale) {
			setRectangle(bounds.width(), bounds.height(), bounds.x(), bounds.y());
			// Keep adjoining buttons on the panel's pixel grid even at fractional GUI scales.
			drawX = panel.x() + (panelBounds.x() - panel.x()) * scale;
			drawY = panel.y() + (panelBounds.y() - panel.y()) * scale;
			drawScale = scale;
		}

		private int captionWidth() {
			return panelBounds.width() - 6 - (itemIcon == null || itemIcon.isEmpty() ? 0 : ITEM_SIZE);
		}

		boolean isLabelTruncated(Font font) {
			return font.width(getMessage()) > captionWidth();
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			// Screen-space bounds drive the standard button's hover, focus, click and tooltip handling.
			graphics.pose().pushPose();
			graphics.pose().translate(drawX, drawY, 0);
			graphics.pose().scale(drawScale, drawScale, 1);
			drawButton(graphics, new Rect(0, 0, panelBounds.width(), panelBounds.height()));
			graphics.pose().popPose();
		}

		private void drawButton(GuiGraphics graphics, Rect area) {
			if (icon != null) {
				// Use the same textures and states as Create's IconButton at the panel's scale.
				AllGuiTextures background = !active ? AllGuiTextures.BUTTON_DISABLED
					: isHovered() && AllKeys.isMouseButtonDown(0) ? AllGuiTextures.BUTTON_DOWN
					: isHovered() ? AllGuiTextures.BUTTON_HOVER
					: selected ? AllGuiTextures.BUTTON_GREEN
					: isFocused() ? AllGuiTextures.BUTTON_HOVER : AllGuiTextures.BUTTON;
				background.render(graphics, 0, 0);
				int width = icon instanceof AllGuiTextures texture ? texture.getWidth() : 16;
				icon.render(graphics, (area.width() - width) / 2, 1);
				return;
			}

			Font font = Minecraft.getInstance().font;
			String label = getMessage().getString();
			if (shortLabel != null && font.width(label) > captionWidth())
				label = shortLabel.getString();
			String caption = ScratchCanvas.shorten(font, label, captionWidth());
			int y = (area.height() - font.lineHeight) / 2;
			if (itemIcon == null) {
				drawConsoleTab(graphics, area, font, caption, y);
				return;
			}

			boolean hover = isHoveredOrFocused();
			bevel(graphics, area, selected ? (hover ? SELECTED_HOVER : SELECTED_TAB) : (hover ? HOVER : TAB));
			int iconSpace = itemIcon.isEmpty() ? 0 : ITEM_SIZE + 2;
			int x = (area.width() - font.width(caption) - (caption.isEmpty() ? ITEM_SIZE : iconSpace)) / 2;
			graphics.pose().pushPose();
			graphics.pose().translate(x, (area.height() - ITEM_SIZE) / 2, 0);
			graphics.pose().scale(ITEM_SIZE / 16f, ITEM_SIZE / 16f, 1);
			graphics.renderFakeItem(itemIcon, 0, 0);
			graphics.pose().popPose();
			graphics.drawString(font, caption, x + iconSpace, y, LABEL_COLOR, true);
		}

		private void drawConsoleTab(GuiGraphics graphics, Rect area, Font font, String caption, int y) {
			// Crop the two ends of the brass Display Link or blue Factory Gauge header.
			// The Display Link sprite includes an extra eight pixels for its footer arrow.
			AllGuiTextures strip = selected ? AllGuiTextures.DATA_GATHERER : AllGuiTextures.FACTORY_GAUGE_RECIPE;
			int end = strip.getStartX() + strip.getWidth() - (selected ? 8 : 0);
			int top = selected ? 1 : 0;
			int width = area.width() - 3;
			graphics.blit(strip.location, 0, top, strip.getStartX(), strip.getStartY(), width, area.height() - top);
			graphics.blit(strip.location, width, top, end - 3, strip.getStartY(), 3, area.height() - top);
			if (isHoveredOrFocused())
				graphics.fill(1, top + 1, area.width() - 1, area.height() - 1, 0x30ffffff);
			graphics.drawString(font, caption, (area.width() - font.width(caption)) / 2, y + top,
				selected ? 0xff442b15 : LABEL_COLOR, !selected);
		}
	}

	private record Finish(int face, int top, int left, int shade) {}
}
