package com.nobodiiiii.createbiotech.content.slimemimic;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

final class GreenprintViewScreen extends AbstractSimiScreen {
	private static final ResourceLocation BACKGROUND = CreateBiotech.asResource("greenprint/preview");
	private static final int TITLE_HEIGHT = 15;
	private static final int PANEL_WIDTH = 184;
	private static final int PREVIEW_SIDE = PANEL_WIDTH - 6;
	private static final int MODEL_MARGIN = 6;
	private static final int ICON_SCALE = 3;
	private final GreenprintPreview preview;
	private final GreenprintDonorPanel donors = new GreenprintDonorPanel(null);
	private ScreenRectangle viewport;
	@Nullable private ScreenRectangle greenprintIcon;
	private float zoom = 1;
	private float yawOffset;
	private float pitchOffset;

	GreenprintViewScreen(Component name, GreenprintPreview preview, @Nullable GreenprintData.Specimen mimic) {
		super(name);
		this.preview = preview;
		donors.setSpecimen(mimic, preview);
	}

	@Override
	protected void init() {
		setWindowSize(192, 223);
		setWindowOffset(-6, 0);
		super.init();
		if (donors.visible) {
			guiLeft = donors.layout(width, height, guiLeft, guiTop, windowWidth, false);
			addRenderableWidget(donors);
		}
		viewport = new ScreenRectangle(guiLeft + (PANEL_WIDTH - PREVIEW_SIDE) / 2, guiTop + TITLE_HEIGHT,
			PREVIEW_SIDE, PREVIEW_SIDE);
		// Keep Create's SchematicEditScreen anchor even when the donor list is visible.
		greenprintIcon = new ScreenRectangle(guiLeft + windowWidth + 6, guiTop + windowHeight - 40,
			16 * ICON_SCALE, 16 * ICON_SCALE);
		if (donors.visible && donors.getRectangle().overlaps(greenprintIcon))
			greenprintIcon = null;
		addRenderableWidget(new GreenprintButton(guiLeft + windowWidth - 33, guiTop + windowHeight - 24,
			AllIcons.I_CONFIRM, CommonComponents.GUI_DONE, this::onClose));
	}

	@Override
	protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.blitSprite(BACKGROUND, guiLeft, guiTop, windowWidth, windowHeight);
		String name = title.getString();
		if (font.width(name) > PREVIEW_SIDE)
			name = font.plainSubstrByWidth(name, PREVIEW_SIDE - font.width("…")) + "…";
		graphics.drawString(font, name, guiLeft + (PANEL_WIDTH - font.width(name)) / 2, guiTop + 4, 0x505050, false);
		if (greenprintIcon != null && minecraft.player != null && GreenprintItem.isBound(minecraft.player.getMainHandItem()))
			GuiGameElement.of(minecraft.player.getMainHandItem())
				.<GuiGameElement.GuiRenderBuilder>at(greenprintIcon.left(), greenprintIcon.top(), -200)
				.scale(ICON_SCALE).render(graphics);
		graphics.flush();
		graphics.enableScissor(viewport.left(), viewport.top(), viewport.right(), viewport.bottom());
		try {
			preview.renderModel(graphics, viewport.left() + PREVIEW_SIDE / 2, viewport.top() + PREVIEW_SIDE / 2,
				(PREVIEW_SIDE - 2 * MODEL_MARGIN) * zoom, yawOffset, pitchOffset);
		} finally {
			graphics.disableScissor();
		}
		if (mouseY >= guiTop && mouseY < guiTop + TITLE_HEIGHT && mouseX >= guiLeft && mouseX < guiLeft + PANEL_WIDTH)
			graphics.renderTooltip(font, title, mouseX, mouseY);
	}

	@Override
	public boolean mouseScrolled(double x, double y, double scrollX, double scrollY) {
		if (scrollY == 0 || !viewport.containsPoint(Mth.floor(x), Mth.floor(y)))
			return super.mouseScrolled(x, y, scrollX, scrollY);
		zoom = Mth.clamp(zoom * (float) Math.pow(1.15, scrollY), .25f, 4f);
		return true;
	}

	@Override
	public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
		if (button != 0 || donors.isMouseOver(x, y))
			return super.mouseDragged(x, y, button, dx, dy);
		yawOffset = Mth.wrapDegrees(yawOffset + (float) dx * 1.5f);
		pitchOffset = Mth.clamp(pitchOffset + (float) dy, -75, 45);
		return true;
	}
}
