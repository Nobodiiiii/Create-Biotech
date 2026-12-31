package com.nobodiiiii.createbiotech.content.slimemimic;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.Create;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.widget.IconButton;

import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class GreenprintButton extends IconButton {
	private static final ResourceLocation WIDGETS = Create.asResource("gui/widgets_greenprint");
	private final Component normalHint;
	@Nullable private Component disabledReason;

	GreenprintButton(int x, int y, ScreenElement icon, Component tooltip, Runnable action) {
		super(x, y, icon);
		normalHint = tooltip;
		setToolTip(tooltip);
		withCallback(action);
	}

	void setDisabledReason(@Nullable Component reason) {
		if (disabledReason == reason)
			return;
		disabledReason = reason;
		setToolTip(reason == null ? normalHint : reason);
	}

	@Override
	public boolean isMouseOver(double x, double y) {
		// Create asks isMouseOver for foreground tooltips. Inactive widgets normally return false.
		return super.isMouseOver(x, y) || disabledReason != null && visible
			&& x >= getX() && x < getRight() && y >= getY() && y < getBottom();
	}

	@Override
	protected void drawBg(GuiGraphics graphics, AllGuiTextures background) {
		drawRegion(graphics, WIDGETS, background, getX(), getY());
	}

	static void drawRegion(GuiGraphics graphics, ResourceLocation sheet, AllGuiTextures region, int x, int y) {
		graphics.blitSprite(sheet, 256, 256, region.getStartX(), region.getStartY(), x, y,
			region.getWidth(), region.getHeight());
	}
}
