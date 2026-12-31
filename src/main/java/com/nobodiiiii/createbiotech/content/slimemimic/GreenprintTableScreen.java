package com.nobodiiiii.createbiotech.content.slimemimic;

import static com.nobodiiiii.createbiotech.content.slimemimic.GreenprintDonorPanel.FOOTER;
import static com.nobodiiiii.createbiotech.content.slimemimic.GreenprintDonorPanel.GAP;
import static com.nobodiiiii.createbiotech.content.slimemimic.GreenprintDonorPanel.HEADER;
import static com.simibubi.create.foundation.gui.AllGuiTextures.PLAYER_INVENTORY;
import static com.simibubi.create.foundation.gui.AllGuiTextures.SCHEMATIC_TABLE;
import static com.simibubi.create.foundation.gui.AllGuiTextures.SCHEMATIC_TABLE_PROGRESS;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.Create;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.menu.AbstractSimiContainerScreen;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;

import net.createmod.catnip.gui.element.GuiGameElement;
import net.minecraft.ChatFormatting;
import net.minecraft.Util;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

public class GreenprintTableScreen extends AbstractSimiContainerScreen<GreenprintTableMenu> {
	private static final String UI = "gui.create_biotech.greenprint_table.";
	private static final ResourceLocation SHEET = Create.asResource("gui/schematics_greenprint");
	private static final int TABLE_HEIGHT = SCHEMATIC_TABLE.getHeight();
	// The rightmost eight pixels belong to the output arrow, outside the rectangular panel.
	private static final int TABLE_WIDTH = SCHEMATIC_TABLE.getWidth() - 8;
	private static final int ICON_SCALE = 3;
	private static final int BUTTON_SIZE = 18;
	private static final int BUTTON_GAP = 7;
	private static final int FOLDER_X = 20;
	private static final int REFRESH_X = TABLE_WIDTH - FOLDER_X - BUTTON_SIZE;
	private static final int FILE_X = FOLDER_X + BUTTON_SIZE + BUTTON_GAP;
	private static final int FILE_Y = 23;
	private static final int FILE_WIDTH = REFRESH_X - BUTTON_GAP - FILE_X;
	private final Inventory inventory;
	private final ItemStack table = new ItemStack(CBItems.GREENPRINT_TABLE.get());
	private final SelectionScrollInput fileSelector = new SelectionScrollInput(0, 0, FILE_WIDTH, BUTTON_SIZE);
	private final Component missingHint = Component.translatable(UI + "missing_donors");
	private final Component disabledHint = Component.translatable("message.create_biotech.greenprint.recording_disabled");
	private final Component consumeHint = Component.translatable(UI + "consume_donors").withStyle(ChatFormatting.RED);
	private final Component consumeWarning = Component.translatable(UI + "consume_warning");
	private List<Path> files = List.of();
	private List<Rect2i> extraAreas = List.of();
	private Rect2i fileArea;
	private Rect2i slotArea;
	@Nullable private Rect2i tableArea;
	private GreenprintButton folder;
	private GreenprintButton confirm;
	private GreenprintButton refresh;
	private GreenprintDonorPanel donors;
	@Nullable private CompletableFuture<LocalFile> loading;
	@Nullable private byte[] fileData;
	@Nullable private GreenprintData.Specimen fileSpecimen;
	@Nullable private GreenprintPreview filePreview;
	@Nullable private GreenprintPreview slotPreview;
	@Nullable private GreenprintTableMenu.SlotPreview lastSlot;

	public GreenprintTableScreen(GreenprintTableMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		this.inventory = inventory;
	}

	@Override
	protected void init() {
		setWindowSize(SCHEMATIC_TABLE.getWidth(), TABLE_HEIGHT + GAP + PLAYER_INVENTORY.getHeight());
		setWindowOffset(-11, 8);
		super.init();
		donors = addRenderableWidget(new GreenprintDonorPanel(inventory));
		fileSelector.setY(topPos + FILE_Y);
		fileSelector.calling(index -> refreshFilePreview());
		addRenderableWidget(fileSelector);
		folder = button(FILE_Y, AllIcons.I_OPEN_FOLDER, "folder", this::openFolder);
		refresh = button(FILE_Y, AllIcons.I_REFRESH, "refresh", this::refresh);
		confirm = button(58, AllIcons.I_CONFIRM, "import", this::upload);
		layoutPanels();
		refresh();
		refreshSlotPreview();
	}

	private GreenprintButton button(int y, AllIcons icon, String tooltip, Runnable click) {
		return addRenderableWidget(new GreenprintButton(0, topPos + y, icon, Component.translatable(UI + tooltip), click));
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (loading != null && loading.isDone())
			finishFilePreview();
		updateButtons();
		refreshSlotPreview();
	}

	private void updateButtons() {
		boolean selecting = !menu.busy() && !menu.getSlot(1).hasItem();
		fileSelector.visible = selecting && !files.isEmpty();
		refresh.active = selecting;
		boolean missing = donors.visible && !donors.checkInventory();
		boolean disabled = !GreenprintTableMenu.allowsImport(inventory.player)
			|| fileSpecimen != null && !GreenprintData.recordingAllowed(fileSpecimen);
		confirm.active = fileData != null && !disabled && !missing && menu.canWrite();
		confirm.setHint(disabled ? disabledHint : missing ? missingHint
			: GreenprintTableMenu.consumesDonors(inventory.player) ? consumeHint : null);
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
	}

	private void refreshFilePreview() {
		if (loading != null)
			loading.cancel(false);
		loading = null;
		filePreview = null;
		fileData = null;
		fileSpecimen = null;
		donors.setSpecimen(null, null);
		if (!files.isEmpty()) {
			Path path = files.get(fileSelector.getState());
			loading = CompletableFuture.supplyAsync(() -> LocalFile.read(path), Util.ioPool());
		} else
			layoutPanels();
		updateButtons();
		updateExtraAreas();
	}

	/** Only the current selection is polled. A slow read can never replace a later selection. */
	private void finishFilePreview() {
		LocalFile selected = loading.join();
		loading = null;
		try {
			if (selected == null)
				return;
			filePreview = GreenprintPreview.forDisplay(selected.tag());
			fileData = selected.bytes();
			fileSpecimen = selected.specimen();
			donors.setSpecimen(selected.specimen(), filePreview);
		} catch (RuntimeException ignored) {
			// A broken local preview must not prevent scrolling to the next file.
		} finally {
			layoutPanels();
			updateExtraAreas();
		}
	}

	private record LocalFile(byte[] bytes, CompoundTag tag, GreenprintData.Specimen specimen) {
		@Nullable
		static LocalFile read(Path path) {
			try {
				byte[] bytes = GreenprintFiles.read(path);
				CompoundTag file = GreenprintFiles.decode(bytes);
				return new LocalFile(bytes, file, GreenprintData.readUpload(file).specimen());
			} catch (IOException | RuntimeException ignored) {
				// A missing or invalid file must not prevent scrolling to the next one.
				return null;
			}
		}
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

	private void layoutPanels() {
		leftPos = donors.layout(width, height, (width - imageWidth) / 2 + windowXOffset, topPos, imageWidth, true);
		int panelWidth = donors.columnWidth();
		int previewX = leftPos - panelWidth - GAP;
		fileArea = new Rect2i(previewX, topPos, panelWidth, TABLE_HEIGHT);
		slotArea = new Rect2i(previewX, topPos + TABLE_HEIGHT + GAP, panelWidth, TABLE_HEIGHT);
		folder.setX(leftPos + FOLDER_X);
		fileSelector.setX(leftPos + FILE_X);
		refresh.setX(leftPos + REFRESH_X);
		confirm.setX(leftPos + 44);
	}

	private void updateExtraAreas() {
		var areas = new ArrayList<Rect2i>(4);
		if (donors.visible)
			areas.add(new Rect2i(donors.getX(), donors.getY(), donors.getWidth(), donors.getHeight()));
		int x = leftPos + imageWidth, y = topPos + TABLE_HEIGHT - 40;
		int size = 16 * ICON_SCALE;
		tableArea = donors.visible && donors.getRectangle().overlaps(new ScreenRectangle(x, y, size, size))
			? null : new Rect2i(x, y, size, size);
		if (tableArea != null)
			areas.add(tableArea);
		if (filePreview != null)
			areas.add(fileArea);
		if (slotPreview != null)
			areas.add(slotArea);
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
		if (confirm.active && fileData != null && donors.checkInventory())
			GreenprintUpload.start(menu, files.get(fileSelector.getState()).getFileName().toString(), fileData);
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
		renderPlayerInventory(graphics, getLeftOfCentered(PLAYER_INVENTORY.getWidth()), topPos + TABLE_HEIGHT + GAP);
		if (confirm.active && GreenprintTableMenu.consumesDonors(inventory.player)) {
			for (var slot : menu.slots) {
				if (slot.container == inventory && donors.consumes(slot.getContainerSlot())) {
					int x = leftPos + slot.x, y = topPos + slot.y;
					graphics.renderOutline(x - 1, y - 1, 18, 18, 0xffff5555);
				}
			}
		}
		GreenprintButton.drawRegion(graphics, SHEET, SCHEMATIC_TABLE, leftPos, topPos);
		// Move the recessed field's right edge and restore the checkerboard up to the refresh button.
		int originalEdge = SCHEMATIC_TABLE.getStartX() + 185;
		int fieldY = SCHEMATIC_TABLE.getStartY() + FILE_Y;
		graphics.blitSprite(SHEET, 256, 256, originalEdge, fieldY, fileSelector.getRight() - 1,
			fileSelector.getY(), 1, BUTTON_SIZE);
		graphics.blitSprite(SHEET, 256, 256, originalEdge + 2, fieldY, fileSelector.getRight(),
			fileSelector.getY(), BUTTON_GAP, BUTTON_SIZE);
		ItemStack output = menu.getSlot(1).getItem();
		boolean busy = menu.busy(), done = !output.isEmpty();
		Component heading = busy ? Component.translatable(UI + "uploading")
			: done ? Component.translatable(UI + "finished") : title;
		graphics.drawString(font, heading, leftPos + (TABLE_WIDTH - font.width(heading)) / 2, topPos + 4,
			0x505050, false);
		String name = busy ? menu.table.filename() : done ? output.getOrDefault(AllDataComponents.SCHEMATIC_FILE, "")
			: files.isEmpty() ? Component.translatable(UI + "no_files").getString()
			: files.get(fileSelector.getState()).getFileName().toString();
		int labelWidth = FILE_WIDTH - 12;
		if (font.width(name) > labelWidth)
			name = font.plainSubstrByWidth(name, labelWidth - font.width("…")) + "…";
		boolean invalid = !files.isEmpty() && loading == null && fileData == null;
		graphics.drawString(font, name, fileSelector.getX() + 6, fileSelector.getY() + 5,
			busy || done ? 0xd5ffc8 : invalid ? 0xff8585 : files.isEmpty() ? 0xd3d3d3 : 0xffffff);
		if (busy || done) {
			int width = Math.round(SCHEMATIC_TABLE_PROGRESS.getWidth() * (busy ? menu.table.progress() : 1));
			graphics.blitSprite(SHEET, 256, 256, SCHEMATIC_TABLE_PROGRESS.getStartX(),
				SCHEMATIC_TABLE_PROGRESS.getStartY(), leftPos + 70, topPos + 59, width, SCHEMATIC_TABLE_PROGRESS.getHeight());
		} else if (confirm.active && GreenprintTableMenu.consumesDonors(inventory.player))
			graphics.drawCenteredString(font, consumeWarning, leftPos + 114, topPos + 63, 0xff7777);
		if (tableArea != null)
			GuiGameElement.of(table).<GuiGameElement.GuiRenderBuilder>at(tableArea.getX(), tableArea.getY(), -200)
				.scale(ICON_SCALE).render(graphics);
		drawPreview(graphics, filePreview, fileArea, "file_preview");
		drawPreview(graphics, slotPreview, slotArea, "item_preview");
	}

	private void drawPreview(GuiGraphics graphics, @Nullable GreenprintPreview preview, Rect2i area, String label) {
		if (preview == null)
			return;
		int x = area.getX(), y = area.getY(), width = area.getWidth();
		GreenprintDonorPanel.drawPanel(graphics, font, x, y, width, area.getHeight(), label);
		preview.renderInTable(graphics, x + width / 2, y + HEADER + (TABLE_HEIGHT - HEADER - FOOTER) / 2, width - 12);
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
