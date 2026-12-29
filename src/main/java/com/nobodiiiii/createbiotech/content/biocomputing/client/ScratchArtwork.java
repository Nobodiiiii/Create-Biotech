package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchBlockArt.Region;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.PanelButton;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Scrollbar;

import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/** Shared drawing primitives for specialist editors that do not run computer programs. */
public final class ScratchArtwork {
	private ScratchArtwork() {}

	public static final ScreenElement HELP = ScratchPanelArt.HELP_ICON;
	public static final int INK = ScratchPanelArt.LABEL_COLOR;

	private static Rect rect(ScreenRectangle box) {
		return new Rect(box.left(), box.top(), box.width(), box.height());
	}

	public static void panels(GuiGraphics graphics, int width, int height, ScreenRectangle palette,
		ScreenRectangle workspace, ScreenRectangle console) {
		ScratchPanelArt.background(graphics, new Rect(0, 0, width, height),
			new Rect(palette.left() + palette.width() / 2 - 13, -2, 37, 25),
			rect(palette), rect(workspace), rect(console), new PanelButton[0]);
	}

	public enum Shape { EVENT, COMMAND, LAST, NUMBER }

	public static void tile(GuiGraphics graphics, Shape shape, ScreenRectangle box, int tint, int outline) {
		Region region = switch (shape) {
			case EVENT -> Region.HAT;
			case COMMAND -> Region.STACK;
			case LAST -> Region.CAP;
			case NUMBER -> Region.NUMBER;
		};
		ScratchBlockArt.drawTinted(graphics, ScratchBlockArt.paintedBounds(rect(box), region), region, tint, outline);
	}

	public static Button control(int left, int top, float scale, ScreenRectangle box, Component text,
		@Nullable ScreenElement icon, Runnable action) {
		PanelButton button = icon == null ? new PanelButton(box.width(), box.height(), text, null, action)
			: new PanelButton(box.width(), text, icon, action);

		int x = Math.round(box.left() * scale), y = Math.round(box.top() * scale);
		// drawX/Y in setScreenBounds are relative to the panel origin.
		button.panelBounds = new Rect(left + box.left(), top + box.top(), box.width(), box.height());
		button.setScreenBounds(new Rect(left + x, top + y, Math.round(box.right() * scale) - x,
			Math.round(box.bottom() * scale) - y), new Rect(left, top, 0, 0), scale);
		if (icon != null) button.setTooltip(Tooltip.create(text));
		return button;
	}

	public static void select(Button button, boolean selected) {
		((PanelButton)button).selected = selected;
	}

	public record Track(ScreenRectangle area, int total, int offset) {
		private Scrollbar scrollbar() {
			return new Scrollbar(area.right() - Scrollbar.WIDTH, area.top(), area.height(), area.height(), total, offset);
		}

		public void render(GuiGraphics graphics, int x, int y) {
			scrollbar().render(graphics, x, y);
		}

		@Nullable
		public DoubleConsumer drag(int x, int y, IntConsumer move) {
			return scrollbar().startDrag(x, y, move);
		}
	}
}
