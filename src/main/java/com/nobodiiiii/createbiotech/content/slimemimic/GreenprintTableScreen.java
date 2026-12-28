package com.nobodiiiii.createbiotech.content.slimemimic;

import static com.simibubi.create.foundation.gui.AllGuiTextures.PLAYER_INVENTORY;
import static com.simibubi.create.foundation.gui.AllGuiTextures.SCHEMATIC_TABLE;
import static com.simibubi.create.foundation.gui.AllGuiTextures.SCHEMATIC_TABLE_PROGRESS;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.Create;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;

import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public class GreenprintTableScreen extends AbstractSimiContainerScreen<GreenprintTableMenu> {
	private static final String UI = "gui.create_biotech.greenprint_table.";
	private static final ResourceLocation SHEET = Create.asResource("gui/schematics_greenprint");
	private static final ResourceLocation PREVIEW = CreateBiotech.asResource("greenprint_table/preview");
	private static final int PREVIEW_HEIGHT = 96;
	private final ItemStack table = new ItemStack(CBItems.GREENPRINT_TABLE.get());
	private final SelectionScrollInput fileSelector = new SelectionScrollInput(0, 0, 139, 18);
	private List<Path> files = List.of();
	private List<Rect2i> extraAreas = List.of();
	private GreenprintButton confirm;
	private GreenprintButton refresh;
	@Nullable private GreenprintPreview filePreview;
	@Nullable private GreenprintPreview slotPreview;
	@Nullable private GreenprintTableMenu.SlotPreview lastSlot;

	public GreenprintTableScreen(GreenprintTableMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
	}

	@Override
	protected void init() {
		setWindowSize(SCHEMATIC_TABLE.getWidth(), SCHEMATIC_TABLE.getHeight() + 4 + PLAYER_INVENTORY.getHeight());
		setWindowOffset(-11, 8);
		super.init();
		fileSelector.setPosition(leftPos + 45, topPos + 23);
		fileSelector.calling(index -> refreshFilePreview());
		addRenderableWidget(fileSelector);
		button(20, 23, AllIcons.I_OPEN_FOLDER, "folder", this::openFolder);
		refresh = button(206, 23, AllIcons.I_REFRESH, "refresh", this::refresh);
		confirm = button(44, 58, AllIcons.I_CONFIRM, "import", this::upload);
		refresh();
		refreshSlotPreview();
	}

	private GreenprintButton button(int x, int y, AllIcons icon, String tooltip, Runnable click) {
		return addRenderableWidget(new GreenprintButton(leftPos + x, topPos + y, icon,
			Component.translatable(UI + tooltip), click));
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		updateButtons();
		refreshSlotPreview();
	}

	private void updateButtons() {
		boolean selecting = !menu.busy() && !menu.getSlot(1).hasItem();
		fileSelector.visible = selecting && !files.isEmpty();
		refresh.active = selecting;
		confirm.active = !files.isEmpty() && menu.canWrite();
	}

	private void refresh() {
		Path current = files.isEmpty() ? null : files.get(fileSelector.getState());
		try {
			Files.createDirectories(GreenprintFiles.LOCAL);
			try (var paths = Files.list(GreenprintFiles.LOCAL)) {
				files = paths.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
					.filter(path -> GreenprintFiles.validFilename(path.getFileName().toString()))
					.sorted(GreenprintTableScreen::compareNames).toList();
			}
		} catch (IOException | RuntimeException e) {
			files = List.of();
			fileError();
		}
		fileSelector.forOptions(files.stream().map(path -> Component.literal(path.getFileName().toString())).toList())
			.titled(Component.translatable(UI + "available"))
			.setState(current == null ? 0 : Math.max(0, files.indexOf(current)));
		refreshFilePreview();
		updateButtons();
	}

	private void refreshFilePreview() {
		filePreview = null;
		if (!files.isEmpty()) {
			try {
				byte[] bytes = GreenprintFiles.read(files.get(fileSelector.getState()));
				filePreview = GreenprintPreview.forDisplay(GreenprintFiles.decode(bytes));
			} catch (IOException | RuntimeException ignored) {
				// A missing or invalid file must not prevent scrolling to the next one.
			}
		}
		updateExtraAreas();
	}

	private void refreshSlotPreview() {
		var current = menu.slotPreview();
		if (lastSlot == current)
			return;
		lastSlot = current;
		slotPreview = null;
		if (current != null) {
			try {
				slotPreview = GreenprintPreview.forDisplay(GreenprintFiles.decode(current.data()));
			} catch (IOException | RuntimeException ignored) {
				// Don't keep displaying a different specimen after the slot changes.
			}
		}
		updateExtraAreas();
	}

	private int previewWidth() {
		return Math.min(96, leftPos - 6);
	}

	private void updateExtraAreas() {
		var areas = new ArrayList<Rect2i>(4);
		areas.add(new Rect2i(leftPos + imageWidth, topPos + SCHEMATIC_TABLE.getHeight() - 40, 48, 48));
		areas.add(new Rect2i(refresh.getX(), refresh.getY(), refresh.getWidth(), refresh.getHeight()));
		int w = previewWidth();
		if (w >= 24) {
			if (filePreview != null)
				areas.add(new Rect2i(leftPos - w - 3, topPos, w, PREVIEW_HEIGHT));
			if (slotPreview != null)
				areas.add(new Rect2i(leftPos - w - 3, topPos + imageHeight - PREVIEW_HEIGHT, w, PREVIEW_HEIGHT));
		}
		extraAreas = List.copyOf(areas);
	}

	// Compare numeric runs by length first so _2 precedes _10 even with non-Latin filenames.
	private static int compareNames(Path a, Path b) {
		String left = a.getFileName().toString(), right = b.getFileName().toString();
		int l = left.length() - 4, r = right.length() - 4;
		for (int i = 0; i < Math.min(l, r); i++) {
			char x = left.charAt(i), y = right.charAt(i);
			if (Character.isDigit(x) && Character.isDigit(y)) {
				int end = i, other = i;
				while (end < l && Character.isDigit(left.charAt(end))) end++;
				while (other < r && Character.isDigit(right.charAt(other))) other++;
				if (end != other) return end - other;
			}
			if (x != y) return x - y;
		}
		return l - r;
	}

	private void upload() {
		if (files.isEmpty())
			return;
		try {
			GreenprintUpload.start(menu, files.get(fileSelector.getState()));
		} catch (IOException | RuntimeException e) {
			fileError();
		}
	}

	private void openFolder() {
		try {
			Files.createDirectories(GreenprintFiles.LOCAL);
			Util.getPlatform().openFile(GreenprintFiles.LOCAL.toFile());
		} catch (IOException | RuntimeException e) {
			fileError();
		}
	}

	private void fileError() {
		if (minecraft.player != null)
			minecraft.player.displayClientMessage(Component.translatable("message.create_biotech.greenprint_table.file_error"), false);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int mouseX, int mouseY) {
		renderPlayerInventory(graphics, getLeftOfCentered(PLAYER_INVENTORY.getWidth()),
			topPos + SCHEMATIC_TABLE.getHeight() + 4);
		GreenprintButton.drawRegion(graphics, SHEET, SCHEMATIC_TABLE, leftPos, topPos);
		ItemStack output = menu.getSlot(1).getItem();
		boolean busy = menu.busy(), done = !output.isEmpty();
		Component heading = busy ? Component.translatable(UI + "uploading")
			: done ? Component.translatable(UI + "finished") : title;
		graphics.drawString(font, heading, leftPos + (imageWidth - 8 - font.width(heading)) / 2, topPos + 4,
			0x505050, false);
		String name = busy ? menu.table.filename() : done ? output.getOrDefault(AllDataComponents.SCHEMATIC_FILE, "")
			: files.isEmpty() ? Component.translatable(UI + "no_files").getString()
			: files.get(fileSelector.getState()).getFileName().toString();
		if (font.width(name) > 128)
			name = font.plainSubstrByWidth(name, 128 - font.width("…")) + "…";
		graphics.drawString(font, name, leftPos + 51, topPos + 28,
			busy || done ? 0xd5ffc8 : files.isEmpty() ? 0xd3d3d3 : 0xffffff);
		if (busy || done) {
			int width = Math.round(SCHEMATIC_TABLE_PROGRESS.getWidth() * (busy ? menu.table.progress() : 1));
			graphics.blitSprite(SHEET, 256, 256, SCHEMATIC_TABLE_PROGRESS.getStartX(),
				SCHEMATIC_TABLE_PROGRESS.getStartY(), leftPos + 70, topPos + 59, width, SCHEMATIC_TABLE_PROGRESS.getHeight());
		}
		GuiGameElement.of(table).<GuiGameElement.GuiRenderBuilder>at(leftPos + imageWidth,
			topPos + SCHEMATIC_TABLE.getHeight() - 40, -200).scale(3).render(graphics);
		drawPreview(graphics, filePreview, topPos, "file_preview");
		drawPreview(graphics, slotPreview, topPos + imageHeight - PREVIEW_HEIGHT, "item_preview");
	}

	private void drawPreview(GuiGraphics graphics, @Nullable GreenprintPreview preview, int y, String label) {
		int w = previewWidth();
		if (preview == null || w < 24)
			return;
		int x = leftPos - w - 3;
		graphics.blitSprite(PREVIEW, x, y, w, PREVIEW_HEIGHT);
		Component caption = Component.translatable(UI + label);
		if (font.width(caption) > w - 4)
			caption = Component.translatable(UI + label + "_short");
		graphics.drawString(font, caption, x + (w - font.width(caption)) / 2, y + 4, 0x505050, false);
		preview.renderInTable(graphics, x + w / 2, y + 55, Math.min(w - 6, 75));
	}

	@Override
	public List<Rect2i> getExtraAreas() {
		return extraAreas;
	}

	@Override
	protected boolean hasClickedOutside(double x, double y, int left, int top, int button) {
		for (Rect2i area : extraAreas)
			if (area.contains((int) x, (int) y))
				return false;
		return super.hasClickedOutside(x, y, left, top, button);
	}
}
