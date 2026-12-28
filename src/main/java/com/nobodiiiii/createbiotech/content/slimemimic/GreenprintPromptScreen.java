package com.nobodiiiii.createbiotech.content.slimemimic;

import static com.simibubi.create.foundation.gui.AllGuiTextures.SCHEMATIC_PROMPT;

import java.io.IOException;

import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.Create;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class GreenprintPromptScreen extends AbstractSimiScreen {
	private static final ResourceLocation SHEET = Create.asResource("gui/schematics_2_greenprint");
	private static final String UI = "gui.create_biotech.greenprint.";
	private final GreenprintOpenPacket capture;
	private final ItemStack paper = new ItemStack(CBItems.EMPTY_GREENPRINT.get());
	private final ItemStack quill = new ItemStack(CBItems.GREENPRINT_AND_QUILL.get());
	private EditBox name;
	private String convertFile = "";

	public static void open(GreenprintOpenPacket packet) {
		if (packet.ticket() != 0) {
			ScreenOpener.open(new GreenprintPromptScreen(packet));
			return;
		}
		try {
			GreenprintPreview preview = GreenprintPreview.forDisplay(GreenprintFiles.decode(packet.data()));
			if (preview != null) {
				ScreenOpener.open(new GreenprintViewScreen(packet.name(), preview));
				return;
			}
		} catch (IOException | RuntimeException ignored) {
			// Missing or unreadable server files have no preview.
		}
		var player = Minecraft.getInstance().player;
		if (player != null)
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid"), true);
	}

	private GreenprintPromptScreen(GreenprintOpenPacket capture) {
		super(Component.translatable(UI + "title"));
		this.capture = capture;
	}

	@Override
	protected void init() {
		setWindowSize(SCHEMATIC_PROMPT.getWidth(), SCHEMATIC_PROMPT.getHeight());
		super.init();
		String value = name == null ? capture.name().getString() : name.getValue();
		name = new EditBox(font, guiLeft + 49, guiTop + 28, 131, 10, title);
		name.setBordered(false);
		name.setTextColor(0xffffff);
		name.setMaxLength(35);
		name.setValue(value);
		addRenderableWidget(name);
		setInitialFocus(name);
		addRenderableWidget(new GreenprintButton(guiLeft + 7, guiTop + 55, AllIcons.I_TRASH,
			Component.translatable("create.action.discard"), this::onClose));
		addRenderableWidget(new GreenprintButton(guiLeft + 158, guiTop + 55, AllIcons.I_CONFIRM,
			Component.translatable("create.action.saveToFile"), () -> save(false)));
		addRenderableWidget(new GreenprintButton(guiLeft + 180, guiTop + 55, AllIcons.I_SCHEMATIC,
			Component.translatable(UI + "convert"), () -> save(true)));
	}

	@Override
	protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		GreenprintButton.drawRegion(graphics, SHEET, SCHEMATIC_PROMPT, guiLeft, guiTop);
		graphics.drawString(font, title, guiLeft + (SCHEMATIC_PROMPT.getWidth() - 8 - font.width(title)) / 2,
			guiTop + 4, 0x505050, false);
		GuiGameElement.of(paper).at(guiLeft + 22, guiTop + 24, 0).render(graphics);
		GuiGameElement.of(quill).<GuiGameElement.GuiRenderBuilder>at(guiLeft + SCHEMATIC_PROMPT.getWidth() + 6,
			guiTop + SCHEMATIC_PROMPT.getHeight() - 38, -200).scale(3).render(graphics);
	}

	@Override
	public boolean keyPressed(int key, int scan, int modifiers) {
		if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			save(false);
			return true;
		}
		return super.keyPressed(key, scan, modifiers);
	}

	private void save(boolean convert) {
		if (minecraft.player == null)
			return;
		String value = name.getValue();
		if (value.isEmpty())
			value = Component.translatable(UI + "fallback").getString();
		try {
			String file = GreenprintFiles.saveLocal(value, capture.data());
			minecraft.player.displayClientMessage(Component.translatable("create.schematicAndQuill.saved", file), true);
			if (convert && (minecraft.hasSingleplayerServer() || GreenprintUpload.checkSize(capture.data().length)))
				convertFile = file;
			onClose();
		} catch (IOException | RuntimeException e) {
			minecraft.player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.failed"), true);
		}
	}

	@Override
	public void removed() {
		super.removed();
		if (minecraft.getConnection() != null)
			CBPackets.sendToServer(new GreenprintAndQuillItem.Finish(capture.ticket(), convertFile));
	}
}
