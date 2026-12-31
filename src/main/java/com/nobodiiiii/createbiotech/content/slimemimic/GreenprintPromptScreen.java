package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.gui.AbstractSimiScreen;
import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class GreenprintPromptScreen extends AbstractSimiScreen {
	private static final ResourceLocation BACKGROUND = CreateBiotech.asResource("greenprint/prompt");
	private static final ResourceLocation CONVERT_ICON = CreateBiotech.asResource("greenprint/convert");
	private static final String UI = "gui.create_biotech.greenprint.";
	private static final int MEASURE_TIMEOUT = 200;
	private final GreenprintOpenPacket capture;
	private final CompoundTag specimen;
	private final ItemStack paper = new ItemStack(CBItems.EMPTY_GREENPRINT.get());
	private final ItemStack quill = new ItemStack(CBItems.GREENPRINT_AND_QUILL.get());
	private EditBox name;
	private String convertFile = "";
	@Nullable private GreenprintModelSize size;
	private int waitTicks;
	private boolean pendingConvert;

	public static void open(GreenprintOpenPacket packet) {
		try {
			CompoundTag file = GreenprintFiles.decode(packet.data());
			if (packet.ticket() != 0) {
				ScreenOpener.open(new GreenprintPromptScreen(packet, file));
				return;
			}
			GreenprintPreview preview = GreenprintPreview.forDisplay(file);
			if (preview != null) {
				ScreenOpener.open(new GreenprintViewScreen(packet.name(), preview, GreenprintData.mimicForView(file)));
				return;
			}
		} catch (IOException | RuntimeException ignored) {
			if (packet.ticket() != 0)
				CBPackets.sendToServer(new GreenprintAndQuillItem.Finish(packet.ticket(), "", null));
		}
		var player = Minecraft.getInstance().player;
		if (player != null)
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid"), true);
	}

	private GreenprintPromptScreen(GreenprintOpenPacket capture, CompoundTag specimen) {
		super(Component.translatable(UI + "title"));
		this.capture = capture;
		this.specimen = specimen;
	}

	@Override
	protected void init() {
		setWindowSize(213, 79);
		super.init();
		String value = name == null ? capture.name().getString() : name.getValue();
		name = new EditBox(font, guiLeft + 49, guiTop + 28, 131, 10, title);
		name.setBordered(false);
		name.setTextColor(0xffffff);
		name.setMaxLength(35);
		name.setValue(value);
		name.setEditable(waitTicks == 0);
		addRenderableWidget(name);
		setInitialFocus(name);
		addRenderableWidget(new GreenprintButton(guiLeft + 7, guiTop + 55, AllIcons.I_TRASH,
			Component.translatable("create.action.discard"), this::onClose));
		addRenderableWidget(new GreenprintButton(guiLeft + 158, guiTop + 55, AllIcons.I_CONFIRM,
			Component.translatable("create.action.saveToFile"), () -> save(false)));
		addRenderableWidget(new GreenprintButton(guiLeft + 180, guiTop + 55,
			(graphics, x, y) -> graphics.blitSprite(CONVERT_ICON, x, y, 16, 16),
			Component.translatable(UI + "convert"), () -> save(true)));
	}

	@Override
	public void tick() {
		super.tick();
		if (size != null || minecraft.player == null)
			return;
		// Queue the same undeformed mimic mesh as the chamber while the player types.
		var body = GreenprintPreview.growingBody(specimen);
		if (body != null && !body.parts().isEmpty())
			size = body.cultivationSize();
		if (waitTicks == 0)
			return;
		if (size == null && --waitTicks > 0)
			return;
		waitTicks = 0;
		name.setEditable(true);
		if (size != null)
			save(pendingConvert);
		else
			minecraft.player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.failed"), true);
	}

	@Override
	protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		graphics.blitSprite(BACKGROUND, guiLeft, guiTop, windowWidth, windowHeight);
		Component heading = waitTicks > 0 ? Component.translatable(UI + "measuring") : title;
		graphics.drawString(font, heading, guiLeft + (windowWidth - 8 - font.width(heading)) / 2,
			guiTop + 4, 0x505050, false);
		// The blank greenprint's paper sits one pixel higher in its sprite than Create's schematic.
		GuiGameElement.of(paper).at(guiLeft + 22, guiTop + 25, 0).render(graphics);
		GuiGameElement.of(quill).<GuiGameElement.GuiRenderBuilder>at(guiLeft + windowWidth + 6,
			guiTop + windowHeight - 38, -200).scale(3).render(graphics);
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
		if (minecraft.player == null || waitTicks > 0)
			return;
		if (size == null) {
			pendingConvert = convert;
			waitTicks = MEASURE_TIMEOUT;
			name.setEditable(false);
			return;
		}
		String value = name.getValue();
		if (value.isEmpty())
			value = Component.translatable(UI + "fallback").getString();
		try {
			size.writeTo(specimen);
			byte[] data = GreenprintFiles.encode(specimen);
			String file = GreenprintFiles.saveLocal(value, data);
			minecraft.player.displayClientMessage(Component.translatable("create.schematicAndQuill.saved", file), true);
			if (convert && (minecraft.hasSingleplayerServer() || GreenprintUpload.checkSize(data.length)))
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
			CBPackets.sendToServer(new GreenprintAndQuillItem.Finish(capture.ticket(), convertFile,
				convertFile.isEmpty() ? null : size));
	}
}
