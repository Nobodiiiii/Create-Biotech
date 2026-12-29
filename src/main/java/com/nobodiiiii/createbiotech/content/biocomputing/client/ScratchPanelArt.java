package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBConfigs.ComputerPanelStyle;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;

import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.resources.metadata.gui.GuiSpriteScaling;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

final class ScratchPanelArt {
	private static final ResourceLocation FRAME = CreateBiotech.asResource("biocomputing/editor_frame");
	private static final ResourceLocation TITLE_VILLAGER = CreateBiotech.asResource("biocomputing/title_villager");
	private static final ResourceLocation BRASS_CORNERS = CreateBiotech.asResource("biocomputing/brass/corners");
	private static final ResourceLocation HELP = CreateBiotech.asResource("biocomputing/help");
	private static final ResourceLocation GUI_SCALE = CreateBiotech.asResource("biocomputing/gui_scale");
	static final ScreenElement HELP_ICON = (graphics, x, y) -> graphics.blitSprite(HELP, x, y, 16, 16);
	static final ScreenElement GUI_SCALE_ICON = (graphics, x, y) -> graphics.blitSprite(GUI_SCALE, x, y, 16, 16);
	static final int CONSOLE_BORDER = 2;
	static final int CONSOLE_ICON_SIZE = 10;
	private static final int ITEM_SIZE = 12;
	static final int LABEL_COLOR = 0xfff2ecdf;
	private static final int BRASS_HIGHLIGHT = 0xffd4ad67;
	private static final int BRASS_SHADOW = 0xff271e17;

	private static final Finish HOVER = new Finish(0xff8892c9, 0xffffffff, 0xffafb6da, 0xff444964);
	private static final Finish TAB = new Finish(0xff747474, 0xffe2e2e2, 0xffe2e2e2, 0xff000000);
	private static final Finish SELECTED_TAB = new Finish(0xff72583a, BRASS_HIGHLIGHT, BRASS_HIGHLIGHT, BRASS_SHADOW);
	private static final Finish SELECTED_HOVER = new Finish(0xff916d40, 0xffffeb8c, 0xffffeb8c, BRASS_SHADOW);

	private ScratchPanelArt() {}

	enum Theme implements ScreenElement {
		WOOD("wood/", 0xff705339),
		PANEL_COLORS("", 0xff6a503a),
		BRASS("brass/", 0xff634b36);

		private final ResourceLocation palette, workspace, console, consoleTab, icon;
		private final Finish paletteTrack;

		Theme(String folder, int trackLip) {
			String path = "biocomputing/" + folder;
			palette = CreateBiotech.asResource(path + "palette");
			workspace = CreateBiotech.asResource(path + "workspace");
			console = CreateBiotech.asResource(path + "console");
			consoleTab = CreateBiotech.asResource(path + "console_tab");
			icon = CreateBiotech.asResource(path + "border_icon");
			paletteTrack = new Finish(0xff303030, 0xff202020, 0xff202020, trackLip);
		}

		private static Theme current() {
			return forStyle(CBConfigs.CLIENT.computerPanelStyle.get());
		}

		static Theme forStyle(ComputerPanelStyle style) {
			return switch (style) {
				case A -> WOOD;
				case C -> PANEL_COLORS;
				case E -> BRASS;
			};
		}

		@Override
		public void render(GuiGraphics graphics, int x, int y) {
			graphics.blitSprite(icon, x, y, 16, 16);
		}

		private void drawPanel(GuiGraphics graphics, ResourceLocation sprite, Rect area) {
			panel(graphics, sprite, area);
			if (this != BRASS)
				return;
			// Keep fixed corners out of the repeating grid and striped header tiles.
			int x = area.x(), y = area.y(), right = area.right() - 10, bottom = area.bottom() - 10;
			graphics.blitSprite(BRASS_CORNERS, 20, 20, 0, 0, x, y, 10, 10);
			graphics.blitSprite(BRASS_CORNERS, 20, 20, 10, 0, right, y, 10, 10);
			graphics.blitSprite(BRASS_CORNERS, 20, 20, 0, 10, x, bottom, 10, 10);
			graphics.blitSprite(BRASS_CORNERS, 20, 20, 10, 10, right, bottom, 10, 10);
		}
	}

	static void background(GuiGraphics graphics, Rect frame, Rect titleVillager, Rect palette, Rect workspace,
		Rect console, PanelButton[] consoleTabs) {
		Theme theme = Theme.current();
		RenderSystem.enableBlend();
		RenderSystem.defaultBlendFunc();
		panel(graphics, FRAME, frame);
		graphics.blitSprite(TITLE_VILLAGER, titleVillager.x(), titleVillager.y(), titleVillager.width(), titleVillager.height());
		theme.drawPanel(graphics, theme.palette, palette);
		theme.drawPanel(graphics, theme.workspace, workspace);
		if (console.height() > 0)
			consoleBackground(graphics, theme, console, consoleTabs);
		RenderSystem.disableBlend();
	}

	private static void consoleBackground(GuiGraphics graphics, Theme theme, Rect console, PanelButton[] consoleTabs) {
		theme.drawPanel(graphics, theme.console, console);
		for (int i = 0; i < consoleTabs.length; i++) {
			PanelButton tab = consoleTabs[i];
			Rect bounds = tab.panelBounds;
			if (tab.selected) {
				// Open the console's two-pixel rim into the selected page.
				panel(graphics, theme.consoleTab, new Rect(bounds.x(), bounds.y(), bounds.width(), bounds.height() + CONSOLE_BORDER));
			} else if (i > 0 && !consoleTabs[i - 1].selected) {
				int x = bounds.x(), y = bounds.y() + 4;
				graphics.fill(x - 1, y, x, y + 8, 0xff44485a);
				graphics.fill(x, y, x + 1, y + 8, 0xff90ade0);
			}
		}
	}

	private static void panel(GuiGraphics graphics, ResourceLocation id, Rect area) {
		Matrix4f pose = graphics.pose().last().pose();
		float scale = (float) Minecraft.getInstance().getWindow().getGuiScale();
		float pixels = pose.m00() * scale;
		if (pixels == Math.round(pixels)) {
			graphics.blitSprite(id, area.x(), area.y(), area.width(), area.height());
			return;
		}

		// At fractional scales, round shared tile boundaries in framebuffer pixels. Keep the
		// complete source period and clip just the last tile, including on odd-sized panels.
		var sprites = Minecraft.getInstance().getGuiSprites();
		var sprite = sprites.getSprite(id);
		if (!(sprites.getSpriteScaling(sprite) instanceof GuiSpriteScaling.NineSlice slice)) {
			graphics.blitSprite(id, area.x(), area.y(), area.width(), area.height());
			return;
		}
		var border = slice.border();
		var horizontal = new TileAxis(area.width(), slice.width(), border.left(), border.right());
		var vertical = new TileAxis(area.height(), slice.height(), border.top(), border.bottom());
		float x0 = (pose.m00() * area.x() + pose.m30()) * scale;
		float y0 = (pose.m11() * area.y() + pose.m31()) * scale;
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX);
		for (int y = 0; y < area.height();) {
			int h = vertical.span(y), v = vertical.source(y);
			float top = Math.round(y0 + y * pixels) / scale;
			float bottom = Math.round(y0 + (y + h) * pixels) / scale;
			float v0 = sprite.getV(v / (float) slice.height());
			float v1 = sprite.getV((v + h) / (float) slice.height());
			for (int x = 0; x < area.width();) {
				int w = horizontal.span(x), u = horizontal.source(x);
				float left = Math.round(x0 + x * pixels) / scale;
				float right = Math.round(x0 + (x + w) * pixels) / scale;
				float u0 = sprite.getU(u / (float) slice.width());
				float u1 = sprite.getU((u + w) / (float) slice.width());
				buffer.addVertex(left, top, pose.m32()).setUv(u0, v0);
				buffer.addVertex(left, bottom, pose.m32()).setUv(u0, v1);
				buffer.addVertex(right, bottom, pose.m32()).setUv(u1, v1);
				buffer.addVertex(right, top, pose.m32()).setUv(u1, v0);
				x += w;
			}
			y += h;
		}
		RenderSystem.setShaderTexture(0, sprite.atlasLocation());
		RenderSystem.setShader(GameRenderer::getPositionTexShader);
		BufferUploader.drawWithShader(buffer.buildOrThrow());
	}

	private record TileAxis(int length, int sourceLength, int start, int end) {
		TileAxis {
			start = Math.min(start, length / 2);
			end = Math.min(end, length / 2);
		}

		int span(int at) {
			if (at < start) return start;
			if (at >= length - end) return end;
			return Math.min(length - end - at, sourceLength - start - end);
		}

		int source(int at) {
			return at < start ? 0 : at >= length - end ? sourceLength - end : start;
		}
	}

	static void resizeGrip(GuiGraphics graphics, Rect area, boolean hovered) {
		for (int i = 0; i < 2; i++) {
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
	// Rotate the existing palette artwork, keeping the track's length and drag coordinate on the X axis.
	record HorizontalScrollbar(int top, Scrollbar track) {
		HorizontalScrollbar(int x, int y, int width, int visible, int total, int position) {
			this(y, new Scrollbar(0, x, width, visible, total, position));
		}

		void renderOnPalette(GuiGraphics graphics, double mouseX, double mouseY) {
			if (track.limit() == 0)
				return;
			graphics.pose().pushPose();
			graphics.pose().translate(0, top + Scrollbar.WIDTH, 0);
			graphics.pose().mulPose(Axis.ZN.rotationDegrees(90));
			track.renderOnPalette(graphics, mouseY - top, mouseX);
			graphics.pose().popPose();
		}

		@Nullable
		DoubleConsumer startDrag(double mouseX, double mouseY, IntConsumer setPosition) {
			return track.startDrag(mouseY - top, mouseX, setPosition);
		}
	}

	record Scrollbar(int x, int y, int height, int visible, int total, int position) {
		static final int WIDTH = 5;
		private static final Finish TRACK = new Finish(0xff303030, 0xff202020, 0xff202020, 0xff6f6f6f);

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
			render(graphics, mouseX, mouseY, TRACK);
		}

		void renderOnPalette(GuiGraphics graphics, double mouseX, double mouseY) {
			render(graphics, mouseX, mouseY, Theme.current().paletteTrack);
		}

		private void render(GuiGraphics graphics, double mouseX, double mouseY, Finish track) {
			if (height <= 1 || limit() == 0)
				return;
			bevel(graphics, new Rect(x, y, WIDTH, height), track);
			int top = thumbTop(), h = thumbHeight();
			AllGuiTextures cap = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_TOP;
			AllGuiTextures pad = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_PAD;
			AllGuiTextures grip = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_MID;
			AllGuiTextures end = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_BOT;
			// Keep both end caps inside the draggable bounds, even on very short tracks.
			int capHeight = Math.min(cap.getHeight(), (h + 1) / 2);
			int endHeight = Math.min(end.getHeight(), h - capHeight);
			graphics.blit(pad.location, x, top, WIDTH, h, pad.getStartX(), pad.getStartY(), WIDTH, pad.getHeight(), 256, 256);
			graphics.blit(cap.location, x, top, cap.getStartX(), cap.getStartY(), WIDTH, capHeight);
			if (h > 16)
				grip.render(graphics, x, top + h / 2 - grip.getHeight() / 2);
			if (endHeight > 0)
				graphics.blit(end.location, x, top + h - endHeight, end.getStartX(), end.getStartY() + end.getHeight() - endHeight, WIDTH, endHeight);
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

	static void rowItem(GuiGraphics graphics, ItemStack stack, Rect row, int x, int size) {
		if (stack.isEmpty())
			return;
		graphics.pose().pushPose();
		graphics.pose().translate(x, row.centeredY(size), 0);
		graphics.pose().scale(size / 16f, size / 16f, 1);
		graphics.renderFakeItem(stack, 0, 0);
		graphics.pose().popPose();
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
		static final int CONSOLE_ICON_ONLY_WIDTH = 26;
		@Nullable private final ScreenElement icon;
		@Nullable private final ItemStack itemIcon;
		private final boolean consoleTab;
		@Nullable Component shortLabel;
		Rect panelBounds;
		private float drawX, drawY, drawScale = 1;
		boolean selected;
		boolean canvasOverlay;
		int alertColor;

		PanelButton(int size, Component label, ScreenElement icon, Runnable action) {
			this(size, size, label, icon, null, false, action);
		}

		PanelButton(int width, int height, Component label, @Nullable ItemStack itemIcon, Runnable action) {
			this(width, height, label, null, itemIcon, false, action);
		}

		static PanelButton consoleTab(int width, int height, Component label, @Nullable Component shortLabel,
			@Nullable ItemStack itemIcon, Runnable action) {
			PanelButton button = new PanelButton(width, height, label, null, itemIcon, true, action);
			button.shortLabel = shortLabel;
			return button;
		}

		private PanelButton(int width, int height, Component label, @Nullable ScreenElement icon,
			@Nullable ItemStack itemIcon, boolean consoleTab, Runnable action) {
			super(0, 0, width, height, label, ignored -> action.run(), DEFAULT_NARRATION);
			this.panelBounds = new Rect(0, 0, width, height);
			this.icon = icon;
			this.itemIcon = itemIcon;
			this.consoleTab = consoleTab;
		}

		void setScreenBounds(Rect bounds, Rect panel, float scale) {
			setRectangle(bounds.width(), bounds.height(), bounds.x(), bounds.y());
			// Keep adjoining buttons on the panel's pixel grid even at fractional GUI scales.
			drawX = panel.x() + (panelBounds.x() - panel.x()) * scale;
			drawY = panel.y() + (panelBounds.y() - panel.y()) * scale;
			drawScale = scale;
		}

		private boolean iconOnlyConsoleTab() {
			return consoleTab && itemIcon != null && !itemIcon.isEmpty() && panelBounds.width() < CONSOLE_ICON_ONLY_WIDTH;
		}

		private int captionWidth() {
			if (consoleTab)
				return panelBounds.width() - 6;
			return panelBounds.width() - 6 - (itemIcon == null || itemIcon.isEmpty() ? 0 : ITEM_SIZE);
		}

		boolean isLabelTruncated(Font font) {
			return iconOnlyConsoleTab() || font.width(getMessage()) > captionWidth();
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			// Screen-space bounds drive the standard button's hover, focus, click and tooltip handling.
			graphics.pose().pushPose();
			// Keep the floating icon above blocks but below drag previews and menus.
			graphics.pose().translate(drawX, drawY, canvasOverlay ? 100 : 0);
			graphics.pose().scale(drawScale, drawScale, 1);
			drawButton(graphics, new Rect(0, 0, panelBounds.width(), panelBounds.height()));
			graphics.pose().popPose();
		}

		private void drawButton(GuiGraphics graphics, Rect area) {
			if (icon != null) {
				if (canvasOverlay) {
					float shade = isHoveredOrFocused() ? 1f : 0.75f;
					graphics.setColor(shade, shade, shade, 1);
					icon.render(graphics, (area.width() - 16) / 2, area.centeredY(16));
					graphics.setColor(1, 1, 1, 1);
					return;
				}
				// Use the same textures and states as Create's IconButton at the panel's scale.
				AllGuiTextures background = !active ? AllGuiTextures.BUTTON_DISABLED
					: isHovered() && AllKeys.isMouseButtonDown(0) ? AllGuiTextures.BUTTON_DOWN
					: selected ? AllGuiTextures.BUTTON_GREEN
					: isHovered() ? AllGuiTextures.BUTTON_HOVER : AllGuiTextures.BUTTON;
				background.render(graphics, 0, 0);
				int width = icon instanceof AllGuiTextures texture ? texture.getWidth() : 16;
				int height = icon instanceof AllGuiTextures texture ? texture.getHeight() : 16;
				icon.render(graphics, (area.width() - width) / 2, area.centeredY(height));
				return;
			}

			Font font = Minecraft.getInstance().font;
			String label = getMessage().getString();
			if (shortLabel != null && font.width(label) > captionWidth())
				label = shortLabel.getString();
			String caption = ScratchCanvas.shorten(font, label, captionWidth());
			int y = area.centeredTextY(font);
			if (consoleTab) {
				drawConsoleTab(graphics, area, font, caption, y);
				return;
			}

			bevel(graphics, area, tabFinish());
			int iconSpace = itemIcon == null || itemIcon.isEmpty() ? 0 : ITEM_SIZE + 2;
			int x = (area.width() - font.width(caption) - (caption.isEmpty() ? ITEM_SIZE : iconSpace)) / 2;
			if (itemIcon != null && !itemIcon.isEmpty())
				rowItem(graphics, itemIcon, area, x, ITEM_SIZE);
			graphics.drawString(font, caption, x + iconSpace, y, LABEL_COLOR, true);
		}

		private Finish tabFinish() {
			if (selected)
				return isHovered() ? SELECTED_HOVER : SELECTED_TAB;
			return isHovered() ? HOVER : TAB;
		}

		private void drawConsoleTab(GuiGraphics graphics, Rect area, Font font, String caption, int y) {
			if (isHovered())
				graphics.fill(2, 2, area.width() - 2, area.height() - 1, 0x30ffffff);
			if (iconOnlyConsoleTab() && itemIcon != null) {
				rowItem(graphics, itemIcon, area, (area.width() - CONSOLE_ICON_SIZE) / 2, CONSOLE_ICON_SIZE);
			} else {
				graphics.drawString(font, caption, (area.width() - font.width(caption)) / 2, y, 0xffffffff, !selected);
			}
			if (!selected && alertColor != 0)
				graphics.fill(area.width() - 5, 2, area.width() - 2, 5, alertColor);
		}
	}

	private record Finish(int face, int top, int left, int shade) {}
}
