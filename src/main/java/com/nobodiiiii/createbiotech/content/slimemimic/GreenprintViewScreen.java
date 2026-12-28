package com.nobodiiiii.createbiotech.content.slimemimic;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;

import net.createmod.catnip.gui.AbstractSimiScreen;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class GreenprintViewScreen extends AbstractSimiScreen {
	private static final ResourceLocation PANEL = CreateBiotech.asResource("greenprint_table/preview");
	private final GreenprintPreview preview;
	private float yawOffset;
	private float pitchOffset;

	GreenprintViewScreen(Component name, GreenprintPreview preview) {
		super(name);
		this.preview = preview;
	}

	@Override
	protected void init() {
		setWindowSize(192, 172);
		super.init();
	}

	@Override
	protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.blitSprite(PANEL, guiLeft, guiTop, 192, 172);
		String name = title.getString();
		if (font.width(name) > 182)
			name = font.plainSubstrByWidth(name, 174) + "…";
		graphics.drawString(font, name, guiLeft + (192 - font.width(name)) / 2, guiTop + 4, 0x505050, false);
		preview.renderModel(graphics, guiLeft + 96, guiTop + 86, 132, yawOffset, pitchOffset);
		Component hint = Component.translatable("gui.create_biotech.greenprint.rotate");
		graphics.drawString(font, hint, guiLeft + (192 - font.width(hint)) / 2, guiTop + 157, 0x355337, false);
		if (mouseY >= guiTop && mouseY < guiTop + 15 && mouseX >= guiLeft && mouseX < guiLeft + 192)
			graphics.renderTooltip(font, title, mouseX, mouseY);
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (button != 0)
			return super.mouseDragged(x, y, button, dx, dy);
		yawOffset = Mth.wrapDegrees(yawOffset + (float) dx * 1.5f);
		pitchOffset = Mth.clamp(pitchOffset + (float) dy, -75, 45);
		return true;
	}
}
