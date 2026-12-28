package com.nobodiiiii.createbiotech.content.slimemimic;

import com.simibubi.create.Create;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.IconButton;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;

final class GreenprintButton extends IconButton {
	private static final ResourceLocation WIDGETS = Create.asResource("gui/widgets_greenprint");

	GreenprintButton(int x, int y, AllIcons icon, Component tooltip, Runnable action) {
		super(x, y, icon);
		setToolTip(tooltip);
		withCallback(action);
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
