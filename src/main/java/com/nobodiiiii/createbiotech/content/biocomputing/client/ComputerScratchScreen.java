package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.text;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerItemReference;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramJson;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramMenu;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.EditResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramUpdate;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.ChannelState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Status;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.DragBounds;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Drop;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.InlineInput;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Insertion;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.NameControl;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Placed;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Preview;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.RowControl;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Datum;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Element;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.InputPoint;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Location;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.StackPoint;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Tile;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.PanelButton;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Scrollbar;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Symbol;
import com.nobodiiiii.createbiotech.foundation.gui.CanvasViewport;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

public final class ComputerScratchScreen extends AbstractContainerScreen<ComputerProgramMenu> {
	private static final int PALETTE_SCROLL_STEP = 27;
	private static final int PALETTE_PADDING = 4;
	private static final int PALETTE_SCROLLBAR_GUTTER = 8;
	private static final int SCREEN_MARGIN = 6;
	private static final int MIN_PANEL_WIDTH = 224;
	private static final int MIN_PANEL_HEIGHT = 160;
	private static final int MIN_LAYOUT_HEIGHT = 228;
	private static final int PREFERRED_LAYOUT_WIDTH = 600;
	private static final int PREFERRED_LAYOUT_HEIGHT = 360;
	private static final float MIN_RELATIVE_TEXT_SCALE = 0.75f;
	private static final float READABLE_PIXEL_SCALE = 2f;
	private static final int RESIZE_GRIP_SIZE = 14;
	private static final int PANEL_PADDING = 8;
	private static final int PANE_GAP = 6;
	private static final int TITLE_TOP = 2;
	private static final int TITLE_HEIGHT = 15;
	private static final int TOOLBAR_HEIGHT = 25;
	private static final int TOOLBAR_BUTTON_WIDTH = 50;
	private static final int MERGE_BUTTON_WIDTH = 80;
	private static final int BODY_TOP = 24;
	private static final int WIDE_CATEGORY_COLUMNS = 4;
	private static final int NARROW_CATEGORY_COLUMNS = 2;
	private static final int CATEGORY_GAP = 2;
	private static final int CATEGORY_TAB_WIDTH = 42;
	private static final int CATEGORY_TAB_HEIGHT = 18;
	private static final int CATEGORY_ROW_HEIGHT = CATEGORY_TAB_HEIGHT + CATEGORY_GAP;
	private static final int CATEGORY_PALETTE_GAP = 3;
	private static final int MIN_PALETTE_HEIGHT = 4 + 32; // Border and one usable palette row.
	// Four console tabs, a status light and the reload button share this row.
	private static final int CONSOLE_HEADER_WIDTH = 236;
	private static final int MIN_WIDE_LAYOUT_WIDTH = 2 * PANEL_PADDING + sidebarWidth(WIDE_CATEGORY_COLUMNS)
		+ PANE_GAP + CONSOLE_HEADER_WIDTH;
	// Keep the four-column scale floor so the narrower sidebar gives space to the canvas without squeezing the toolbar.
	private static final int MIN_STACKED_LAYOUT_WIDTH = 2 * PANEL_PADDING
		+ Math.max(CONSOLE_HEADER_WIDTH, sidebarWidth(WIDE_CATEGORY_COLUMNS) + PANE_GAP + 4 + 2 * ScratchBlockArt.COMMAND_WIDTH);
	private static final int WORKSPACE_HEADER_HEIGHT = 19;
	private static final int EJECTED_BLOCK_GAP = 8;
	private static final int MIN_CONSOLE_HEIGHT = 43;
	private static final int CONSOLE_TAB_HEIGHT = 17;
	private static final int CONSOLE_BODY_OFFSET = 20;
	private static final int INVENTORY_COLUMNS = 9;
	private static final int INVENTORY_SLOT_SIZE = 18;
	private static final int INVENTORY_CONSOLE_HEIGHT = 30 + 4 * INVENTORY_SLOT_SIZE;
	// Five item columns plus room for the grid's outer margin and background on both edges.
	private static final int DEFAULT_SIDE_MARGIN = 5 * INVENTORY_SLOT_SIZE + 2 * 13;

	private enum ConsoleMode { OUTPUT, VARIABLES, IO, INVENTORY }

	private final ScratchDraft draft;
	private final CanvasViewport viewport = new CanvasViewport();
	private ComputerCatalog catalog = ComputerCatalog.client();
	private Category category = catalog.categories().getFirst();
	private final Map<ResourceLocation, ComputerBlockDefinition> paletteModes = new HashMap<>();
	private LibrarySet libraries;
	private List<PaletteRow> paletteRows = List.of();
	private int paletteContentHeight;
	private LibrarySet validatedLibraries;
	private long validatedRevision = -1;
	private ComputerBlockDefinition unavailable, locked;
	private int unavailableIndex = -1;
	private ScratchCanvas canvas;
	private float panelScale = 1;
	private int preferredWidth, preferredHeight;
	private ResizeDrag resizeDrag;
	private DoubleConsumer scrollbarDrag;
	private Rect panelArea, titleVillager, paletteArea, workspaceArea, canvasArea, consoleArea, consoleBody, resizeGrip;
	private PanelButton[] tabs;
	private Rect categoryArea;
	private int categoryColumns, firstCategoryRow;
	private final PanelButton[] consoleTabs = new PanelButton[ConsoleMode.values().length];
	private PanelButton copy, paste, help, merge, run, save, stop, reset, reload;
	private int paletteScroll, consoleScroll;
	private ConsoleMode consoleMode = ConsoleMode.OUTPUT;
	private Drag drag;
	private InventoryPick inventoryPick;
	private int panButton = -1;
	private final Set<Element> selected = Collections.newSetFromMap(new IdentityHashMap<>());
	private CanvasPosition marqueeStart;
	private Rect marquee;
	private ContextActions contextActions;
	private InlineInput input;
	private ScratchNameDropdown nameDropdown;
	private ComputerProgram executionProgram;
	private long executionCheckRevision = -1;
	private boolean matchesExecution;
	private long draftBaseRevision;
	private Action pendingAction;
	private long submittedDraftRevision;
	private boolean closeRequested;
	private long rejectedRevision = -1;
	private Component rejectionReason;
	private Component statusFlash;
	private int statusFlashColor;
	private int statusFlashTicks;

	public ComputerScratchScreen(ComputerProgramMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title);
		ProgramState programs = menu.programState();
		draft = new ScratchDraft(programs.saved());
		draft.setBlockLimit(programs.blockLimit());
		draftBaseRevision = programs.revision();
		libraries = programs.libraries();
	}

	@Override
	protected void init() {
		nameDropdown = null;
		clearCanvasSelection();
		if (input != null)
			finishInput();
		super.init();
		resizeDrag = null;
		scrollbarDrag = null;
		drag = null;
		inventoryPick = null;
		panButton = -1;
		if (canvas == null)
			resetView();
		canvas = new ScratchCanvas(font);
		paletteArea = null;

		initToolbar();
		tabs = new PanelButton[catalog.categories().size()];
		for (int i = 0; i < tabs.length; i++) {
			Category option = catalog.categories().get(i);
			ItemStack icon = BuiltInRegistries.ITEM.getOptional(option.icon()).orElse(Items.PAPER).getDefaultInstance();
			tabs[i] = addRenderableWidget(new PanelButton(CATEGORY_TAB_WIDTH, CATEGORY_TAB_HEIGHT,
				option.name(), icon, () -> select(option)));
			tabs[i].shortLabel = option.shortName();
			tabs[i].selected = option == category;
			syncOverflowTooltip(tabs[i]);
		}

		int[] modeWidths = {46, 46, 42, 53};
		ConsoleMode[] modes = ConsoleMode.values();
		for (int i = 0; i < modes.length; i++) {
			ConsoleMode mode = modes[i];
			consoleTabs[i] = addRenderableWidget(new PanelButton(modeWidths[i], CONSOLE_TAB_HEIGHT,
				consoleName(mode), ItemStack.EMPTY, () -> selectConsole(mode)));
			consoleTabs[i].selected = mode == consoleMode;
			if (mode == ConsoleMode.INVENTORY)
				consoleTabs[i].setTooltip(Tooltip.create(text("inventory_help")));
		}
		reload = iconButton(18, CONSOLE_TAB_HEIGHT, "reload_program", Symbol.RELOAD, true, this::reloadProgram);
		reload.setTooltip(Tooltip.create(text("reload_program_tooltip")));
		reload.visible = canReload();
		sizePanel(preferredWidth == 0 ? defaultPanelWidth() : preferredWidth, preferredHeight == 0 ? height : preferredHeight);
	}

	private void initToolbar() {
		copy = iconButton(TOOLBAR_BUTTON_WIDTH, 18, "copy", Symbol.COPY, false, this::copyProgram);
		copy.setTooltip(Tooltip.create(text("copy_tooltip")));
		paste = iconButton(TOOLBAR_BUTTON_WIDTH, 18, "paste", Symbol.PASTE, false, this::pasteProgram);
		paste.setTooltip(Tooltip.create(text("paste_tooltip")));
		help = iconButton(18, 18, "help_title", Symbol.HELP, true, () -> {});
		help.setTooltip(Tooltip.create(text("help")));
		merge = addRenderableWidget(new PanelButton(MERGE_BUTTON_WIDTH, 18, CommonComponents.EMPTY, ItemStack.EMPTY, this::toggleMerge));
		merge.toggle = true;
		merge.setTooltip(Tooltip.create(text("merge_help")));
		updateMergeButton();
		run = iconButton(TOOLBAR_BUTTON_WIDTH, 18, "run", Symbol.RUN, false, this::runProgram);
		stop = iconButton(TOOLBAR_BUTTON_WIDTH, 18, "stop", Symbol.STOP, false, this::stopProgram);
		save = iconButton(TOOLBAR_BUTTON_WIDTH, 18, "save", Symbol.SAVE, false, this::saveProgram);
		reset = iconButton(19, WORKSPACE_HEADER_HEIGHT - 2, "reset_view", Symbol.CENTER, true, this::resetView);
	}

	private PanelButton iconButton(int width, int height, String key, Symbol symbol, boolean iconOnly, Runnable action) {
		PanelButton button = addRenderableWidget(new PanelButton(width, height, text(key), symbol, iconOnly, action));
		if (iconOnly)
			button.setTooltip(Tooltip.create(text(key)));
		return button;
	}

	private int defaultPanelWidth() {
		return Math.max(1, width - 2 * DEFAULT_SIDE_MARGIN);
	}

	private void sizePanel(int requestedWidth, int requestedHeight) {
		int minWidth = Math.min(MIN_PANEL_WIDTH, defaultPanelWidth());
		int panelWidth = Math.min(Math.max(1, width - 2 * SCREEN_MARGIN), Math.max(minWidth, requestedWidth));
		int panelHeight = Math.min(Math.max(1, height - 2 * SCREEN_MARGIN), Math.max(MIN_PANEL_HEIGHT, requestedHeight));
		panelScale = fitPanelScale(panelWidth, panelHeight, minecraft.getWindow().getGuiScale());
		imageWidth = panelWidth;
		imageHeight = panelHeight;
		leftPos = (width - imageWidth) / 2;
		topPos = (height - imageHeight) / 2;
		panelArea = new Rect(leftPos, topPos, Math.round(imageWidth / panelScale), Math.round(imageHeight / panelScale));
		layoutAreas();
	}

	private float fitPanelScale(int panelWidth, int panelHeight, double guiScale) {
		float preferredFit = Math.min(panelWidth / (float) PREFERRED_LAYOUT_WIDTH, panelHeight / (float) PREFERRED_LAYOUT_HEIGHT);
		float wideFit = Math.min(panelWidth / (float) MIN_WIDE_LAYOUT_WIDTH, panelHeight / (float) MIN_LAYOUT_HEIGHT);
		// Size for the inventory console without shrinking the entire editor for very long category lists.
		int stackedRows = Math.min(Math.ceilDiv(tabs.length, NARROW_CATEGORY_COLUMNS), 4);
		int stackedHeight = BODY_TOP + stackedRows * CATEGORY_ROW_HEIGHT + CATEGORY_PALETTE_GAP
			+ MIN_PALETTE_HEIGHT + 2 * PANE_GAP + INVENTORY_CONSOLE_HEIGHT + TOOLBAR_HEIGHT;
		float stackedFit = Math.min(panelWidth / (float) MIN_STACKED_LAYOUT_WIDTH,
			panelHeight / (float) Math.max(MIN_LAYOUT_HEIGHT, stackedHeight));
		float pixelScale = (float) (READABLE_PIXEL_SCALE / guiScale);
		float minScale = Math.clamp(pixelScale, MIN_RELATIVE_TEXT_SCALE, 1f);
		float preferredScale = Math.clamp(preferredFit, minScale, Math.max(1f, pixelScale));
		return Math.min(Math.max(wideFit, stackedFit), preferredScale);
	}

	private static int sidebarWidth(int columns) {
		return columns * (CATEGORY_TAB_WIDTH + CATEGORY_GAP) - CATEGORY_GAP;
	}

	private int categoryRows() {
		return Math.ceilDiv(tabs.length, categoryColumns);
	}

	private void layoutAreas() {
		int left = leftPos + PANEL_PADDING;
		int right = panelArea.right() - PANEL_PADDING;
		boolean stackConsole = panelArea.width() < MIN_WIDE_LAYOUT_WIDTH;
		categoryColumns = stackConsole ? NARROW_CATEGORY_COLUMNS : WIDE_CATEGORY_COLUMNS;
		int sidebarWidth = sidebarWidth(categoryColumns);
		// The sprite's nose is 13 px from the left, and the lamp rises 4 px above the title bar.
		titleVillager = new Rect(left + sidebarWidth / 2 - 13, topPos + TITLE_TOP - 4, 37, 25);
		int bodyY = topPos + BODY_TOP;
		int workspaceX = left + sidebarWidth + PANE_GAP;
		int toolbarY = panelArea.bottom() - TOOLBAR_HEIGHT;
		resizeGrip = new Rect(panelArea.right() - RESIZE_GRIP_SIZE, panelArea.bottom() - RESIZE_GRIP_SIZE,
			RESIZE_GRIP_SIZE, RESIZE_GRIP_SIZE);
		int bottom = toolbarY - PANE_GAP;
		int consoleHeight = consoleMode == ConsoleMode.INVENTORY ? INVENTORY_CONSOLE_HEIGHT
			: Math.clamp(panelArea.height() / 6, MIN_CONSOLE_HEIGHT, 100);
		int consoleX = stackConsole ? left : workspaceX;
		consoleArea = new Rect(consoleX, bottom - consoleHeight, right - consoleX, consoleHeight);
		consoleBody = new Rect(consoleX + 3, consoleArea.y() + CONSOLE_BODY_OFFSET, consoleArea.width() - 6,
			consoleHeight - CONSOLE_BODY_OFFSET - 3);
		int workspaceBottom = consoleArea.y() - PANE_GAP;
		workspaceArea = new Rect(workspaceX, bodyY, right - workspaceX, workspaceBottom - bodyY);
		canvasArea = new Rect(workspaceX + 2, bodyY + 2 + WORKSPACE_HEADER_HEIGHT, workspaceArea.width() - 4,
			workspaceArea.height() - WORKSPACE_HEADER_HEIGHT - 4);
		int paletteBottom = stackConsole ? workspaceBottom : bottom;
		int available = paletteBottom - bodyY - CATEGORY_PALETTE_GAP;
		// Reserve at least one usable block row, and more on taller panels.
		int maxRows = (available - Math.max(MIN_PALETTE_HEIGHT, available / 4)) / CATEGORY_ROW_HEIGHT;
		int visibleRows = Math.min(categoryRows(), Math.max(1, maxRows));
		categoryArea = new Rect(left, bodyY, sidebarWidth + PANE_GAP, visibleRows * CATEGORY_ROW_HEIGHT);
		int selectedRow = catalog.categories().indexOf(category) / categoryColumns;
		layoutCategoryTabs(Math.clamp(firstCategoryRow, selectedRow - visibleRows + 1, selectedRow));

		int paletteY = categoryArea.bottom() + CATEGORY_PALETTE_GAP;
		int previousWidth = paletteArea == null ? 0 : paletteArea.width();
		paletteArea = new Rect(left + 2, paletteY + 2, sidebarWidth - 4, paletteBottom - paletteY - 4);
		if (paletteArea.width() != previousWidth)
			rebuildPalette();
		else
			paletteScroll = Math.min(paletteScroll, paletteLimit());

		int cx = consoleArea.x() + 3;
		ConsoleMode[] consoleModes = ConsoleMode.values();
		for (int i = 0; i < consoleTabs.length; i++) {
			PanelButton tab = consoleTabs[i];
			placeButton(tab, cx, consoleArea.y() + 1);
			if (consoleModes[i] != ConsoleMode.INVENTORY)
				syncOverflowTooltip(tab);
			cx += tab.panelBounds.width() + 2;
		}
		placeButton(reload, consoleArea.right() - 21, consoleArea.y() + 1);
		placeButton(reset, workspaceArea.right() - 22, workspaceArea.y() + 2);
		int y = toolbarY + 3;
		// Keep the switch centred between the two button groups, with room on both sides.
		int buttonSpace = resizeGrip.x() - left - help.panelBounds.width() - MERGE_BUTTON_WIDTH - 5 * 3 - 2 * 9;
		int buttonWidth = Math.min(TOOLBAR_BUTTON_WIDTH, buttonSpace / 5);
		placeButton(copy, left, y, buttonWidth);
		placeButton(paste, copy.panelBounds.right() + 3, y, buttonWidth);
		placeButton(help, paste.panelBounds.right() + 3, y);
		placeButton(save, resizeGrip.x() - 3 - buttonWidth, y, buttonWidth);
		placeButton(stop, save.panelBounds.x() - 3 - buttonWidth, y, buttonWidth);
		placeButton(run, stop.panelBounds.x() - 3 - buttonWidth, y, buttonWidth);
		placeButton(merge, (help.panelBounds.right() + run.panelBounds.x() - MERGE_BUTTON_WIDTH) / 2, y);
		syncOverflowTooltip(save);
		syncOverflowTooltip(stop);
		syncOverflowTooltip(run);
	}

	private void syncOverflowTooltip(PanelButton button) {
		button.setTooltip(button.isLabelTruncated(font) ? Tooltip.create(button.getMessage()) : null);
	}

	private void placeButton(PanelButton button, int x, int y) {
		placeButton(button, x, y, button.panelBounds.width());
	}

	private void placeButton(PanelButton button, int x, int y, int width) {
		button.panelBounds = new Rect(x, y, width, button.panelBounds.height());
		Rect bounds = screenBounds(button.panelBounds);
		button.setScreenBounds(bounds, panelScale);
	}

	private void resetView() {
		viewport.reset();
	}

	private void layoutCategoryTabs(int firstRow) {
		int visibleRows = categoryArea.height() / CATEGORY_ROW_HEIGHT;
		firstCategoryRow = Math.clamp(firstRow, 0, categoryRows() - visibleRows);
		for (int i = 0; i < tabs.length; i++) {
			int row = i / categoryColumns - firstCategoryRow;
			tabs[i].visible = row >= 0 && row < visibleRows;
			if (tabs[i].visible)
				placeButton(tabs[i], categoryArea.x() + i % categoryColumns * (CATEGORY_TAB_WIDTH + CATEGORY_GAP),
					categoryArea.y() + row * CATEGORY_ROW_HEIGHT);
		}
	}

	private void select(Category option) {
		category = option;
		paletteScroll = 0;
		rebuildPalette();
		for (int i = 0; i < tabs.length; i++)
			tabs[i].selected = catalog.categories().get(i) == option;
	}

	private void selectConsole(ConsoleMode mode) {
		consoleMode = mode;
		consoleScroll = 0;
		layoutAreas();
		ConsoleMode[] modes = ConsoleMode.values();
		for (int i = 0; i < consoleTabs.length; i++)
			consoleTabs[i].selected = modes[i] == mode;
	}

	private static Component consoleName(ConsoleMode mode) {
		return text(mode.name().toLowerCase(Locale.ROOT));
	}

	private void rebuildPalette() {
		List<PaletteRow> rows = new ArrayList<>();
		int y = PALETTE_PADDING;
		for (var section : category.sections()) {
			if (section.name() != null)
				y = addPaletteRow(rows, new PaletteHeading(y, font.lineHeight + 4, section.name()));
			y = addPaletteData(rows, y, section.literals());
			for (var block : section.blocks()) {
				var mode = paletteModes.getOrDefault(block.id(), block);
				y = addPaletteRow(rows, paletteEntry(Tile.create(mode), y));
			}
		}
		paletteRows = List.copyOf(rows);
		paletteContentHeight = y + PALETTE_PADDING;
		paletteScroll = Math.min(paletteScroll, paletteLimit());
	}

	private int addPaletteData(List<PaletteRow> rows, int y, List<DataType> types) {
		for (DataType type : types) {
			String initial = switch (type) {
				case TEXT -> text("data.text").getString();
				case ITEM -> ComputerItemReference.write(Items.GRASS_BLOCK.getDefaultInstance(), false);
				case ITEM_TAG -> "#" + ItemTags.LOGS.location();
				default -> type.initial();
			};
			y = addPaletteRow(rows, paletteEntry(new Datum(type, initial), y));
		}
		return y;
	}

	private static int addPaletteRow(List<PaletteRow> rows, PaletteRow row) {
		rows.add(row);
		return row.y() + row.height();
	}

	private PaletteEntry paletteEntry(Element element, int y) {
		boolean enabled = !(element instanceof Tile tile) || libraries.allows(tile.definition);
		Preview dragPreview = canvas.preview(element, !enabled, false);
		Preview preview = element instanceof Datum datum && (datum.type == DataType.ITEM || datum.type == DataType.ITEM_TAG)
			? canvas.previewItem(datum, text("data." + datum.type.key()).getString())
			: canvas.preview(element, !enabled, true);
		int width = paletteArea.width() - PALETTE_PADDING - PALETTE_SCROLLBAR_GUTTER - 2;
		float scale = Math.min(1, width / (float) preview.bounds().width());
		int previewHeight = (int) Math.ceil(preview.bounds().height() * scale);
		return new PaletteEntry(element.snapshot(), preview, dragPreview, enabled, scale, y, Math.max(24, previewHeight + 6), previewHeight);
	}

	private ComputerBlockDefinition unavailableBlock() {
		if (!Objects.equals(validatedLibraries, libraries) || validatedRevision != draft.revision()) {
			validatedLibraries = libraries;
			validatedRevision = draft.revision();
			ComputerProgram program = draft.snapshot();
			ComputerProgram.Block blocked = program.firstUnavailableBlock(libraries);
			unavailable = blocked == null ? null : blocked.definition();
			var denied = unavailable != null && unavailable.missing() ? program.firstUnavailableBlock(libraries, true) : blocked;
			locked = denied == null ? null : denied.definition();
			unavailableIndex = blocked == null ? -1 : program.indexBlocks().get(blocked);
		}
		return unavailable;
	}

	private ComputerBlockDefinition lockedBlock() {
		unavailableBlock();
		return locked;
	}

	private ComputerLibrary requiredLibrary(ComputerBlockDefinition block) {
		return block.requiresStockAccess() && !libraries.includesLogistics()
			? catalog.library(ComputerLibrary.LOGISTICS) : block.library();
	}

	private Component libraryRequired(ComputerBlockDefinition block) {
		if (block == null)
			return text("status.library_locked");
		if (block.missing())
			return block.name();
		return text("library_required", block.name(), requiredLibrary(block).labelWithProviders());
	}

	private void updateMergeButton() {
		merge.selected = menu.programState().mergeEnabled();
		merge.setMessage(text(merge.selected ? "merge_on" : "merge_off"));
	}

	private void toggleMerge() {
		if (pendingAction != null || drag != null)
			return;
		pendingAction = menu.programState().mergeEnabled() ? Action.DISABLE_MERGE : Action.ENABLE_MERGE;
		CBPackets.sendToServer(new ComputerProgramPacket(menu.containerId, pendingAction, draftBaseRevision,
			catalog.revision(), Optional.empty()));
	}

	private void saveProgram() {
		submitProgram(Action.SAVE);
	}

	private void runProgram() {
		submitProgram(Action.RUN);
	}

	private void submitProgram(Action action) {
		if (pendingAction != null || hasConflict() || drag != null)
			return;
		if (input != null)
			finishInput();
		if (draft.overLimit()) {
			closeRequested = false;
			flashStatus(text("block_limit"), 0xffff8983);
			return;
		}
		var blocked = action == Action.SAVE ? lockedBlock() : unavailableBlock();
		if (blocked != null) {
			closeRequested = false;
			flashStatus(libraryRequired(blocked), 0xffff8983);
			return;
		}
		ComputerProgram program = draft.snapshot();
		if (action == Action.RUN && program.hasEmptyInputs()) {
			flashStatus(text("fill_inputs"), 0xffffd17a);
			return;
		}
		pendingAction = action;
		submittedDraftRevision = draft.revision();
		CBPackets.sendToServer(new ComputerProgramPacket(menu.containerId, action, draftBaseRevision, catalog.revision(), Optional.of(program)));
	}

	private void stopProgram() {
		CBPackets.sendToServer(new ComputerProgramPacket(menu.containerId, Action.STOP, draftBaseRevision, catalog.revision(), Optional.empty()));
	}

	private boolean hasConflict() {
		return draftBaseRevision != menu.programState().revision();
	}

	private boolean canReload() {
		return hasConflict() || ((draft.overLimit() || unavailableBlock() != null) && draft.isDirty());
	}

	private void reloadProgram() {
		if (pendingAction != null || !canReload())
			return;
		if (input != null)
			finishInput();
		ProgramState programs = menu.programState();
		clearCanvasSelection();
		draft.replaceWith(programs.saved());
		draft.markSaved(programs.saved());
		draftBaseRevision = programs.revision();
		rejectionReason = null;
		statusFlash = null;
		resetView();
	}

	private void copyProgram() {
		if (input != null)
			finishInput();
		if (minecraft == null)
			return;
		minecraft.keyboardHandler.setClipboard(ComputerProgramJson.toJson(draft.snapshot()));
		flashStatus(text("copied"), 0xff9bdb9a);
	}

	private void pasteProgram() {
		if (input != null)
			finishInput();
		if (minecraft == null)
			return;
		Optional<ComputerProgram> parsed = ComputerProgramJson.fromJson(minecraft.keyboardHandler.getClipboard());
		if (parsed.isPresent()) {
			if (!parsed.get().fits(draft.blockLimit())) {
				flashStatus(text("block_limit"), 0xffff8983);
				return;
			}
			Block blocked = parsed.get().firstUnavailableBlock(libraries, true);
			if (blocked != null) {
				flashStatus(libraryRequired(blocked.definition()), 0xffff8983);
				return;
			}
			clearCanvasSelection();
			draft.replaceWith(parsed.get());
			resetView();
			flashStatus(text("pasted"), 0xff9bdb9a);
		} else {
			flashStatus(text("invalid_json"), 0xffff8983);
		}
	}

	private void flashStatus(Component message, int color) {
		statusFlash = message;
		statusFlashColor = color;
		statusFlashTicks = 50;
	}

	private void clearCanvasSelection() {
		selected.clear();
		marqueeStart = null;
		marquee = null;
		contextActions = null;
	}

	private void selectBlocks(List<Placed> blocks) {
		selected.clear();
		for (Placed block : blocks)
			selected.add(block.element());
	}

	private void updateMarquee(double panelX, double panelY) {
		int x = (int) Math.floor(worldX(Math.clamp(panelX, canvasArea.x(), Math.nextDown((double) canvasArea.right()))));
		int y = (int) Math.floor(worldY(Math.clamp(panelY, canvasArea.y(), Math.nextDown((double) canvasArea.bottom()))));
		if (x == marqueeStart.x() && y == marqueeStart.y()) {
			marquee = null;
			return;
		}
		marquee = new Rect(Math.min(marqueeStart.x(), x), Math.min(marqueeStart.y(), y),
			Math.abs(x - marqueeStart.x()) + 1, Math.abs(y - marqueeStart.y()) + 1);
	}

	private Set<Element> contextSelection(ScratchCanvas.Layout layout, double x, double y) {
		Placed picked = layout.blockAt(x, y);
		if (picked == null)
			return selected;
		NameControl name = layout.nameControlAt(picked, x, y);
		boolean nameValue = name != null && !name.point().field().isOrderResult();
		Element target = nameValue ? name.point().field().value : picked.element();
		Tile owner = nameValue ? name.point().owner() : picked.location().owner();
		if (target == null) {
			selected.clear();
			return selected;
		}
		if (selected.contains(target) || owner != null && selected.stream().anyMatch(element -> element.contains(owner)))
			return selected;
		selected.clear();
		return Set.of(target);
	}

	@Nullable
	private ComputerProgram readClipboardSelection() {
		return ComputerProgramJson.fromJson(minecraft.keyboardHandler.getClipboard())
			.filter(program -> program.firstUnavailableBlock(libraries, true) == null)
			.flatMap(program -> {
				ScratchDraft source = new ScratchDraft(program);
				return source.selectionProgram(canvas.layout(source, null).roots());
			})
			.filter(draft::canPasteSelection)
			.orElse(null);
	}

	private void openContextMenu(ScratchCanvas.Layout layout, double panelX, double panelY) {
		double x = worldX(panelX), y = worldY(panelY);
		Set<Element> menuSelection = contextSelection(layout, x, y);
		List<Placed> targets = layout.selected(menuSelection);
		ComputerProgram copy = draft.selectionProgram(targets).orElse(null);
		ComputerProgram paste = readClipboardSelection();
		ScratchContextMenu popup = new ScratchContextMenu(canvasArea, (int) panelX, (int) panelY,
			copy != null, paste != null, !targets.isEmpty());
		contextActions = new ContextActions(popup, Set.copyOf(menuSelection), copy, paste,
			(int) Math.floor(x), (int) Math.floor(y));
	}

	private void activateContextAction(ContextActions actions, ScratchContextMenu.Action action) {
		switch (action) {
			case COPY -> copyBlocks(actions.copy());
			case PASTE -> pasteBlocks(canvas.layout(draft, null), actions.paste(), actions.x(), actions.y());
			case DELETE -> deleteBlocks(canvas.layout(draft, null).selected(actions.selection()));
		}
	}

	private boolean activateCanvasShortcut(ScratchContextMenu.Action action) {
		if (canvas == null || minecraft == null)
			return false;
		var window = minecraft.getWindow();
		double screenX = minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
		double screenY = minecraft.mouseHandler.ypos() * window.getGuiScaledHeight() / window.getScreenHeight();
		double panelX = panelCoordinate(screenX, leftPos), panelY = panelCoordinate(screenY, topPos);
		if (!canvasArea.contains(panelX, panelY))
			return false;
		ScratchCanvas.Layout layout = canvas.layout(draft, null);
		double x = worldX(panelX), y = worldY(panelY);
		Set<Element> targets = contextSelection(layout, x, y);
		switch (action) {
			case COPY -> copyBlocks(draft.selectionProgram(layout.selected(targets)).orElse(null));
			case PASTE -> pasteBlocks(layout, readClipboardSelection(), (int) Math.floor(x), (int) Math.floor(y));
			case DELETE -> deleteBlocks(layout.selected(targets));
		}
		return true;
	}

	private void copyBlocks(@Nullable ComputerProgram blocks) {
		if (blocks != null)
			minecraft.keyboardHandler.setClipboard(ComputerProgramJson.toJson(blocks));
	}

	private void pasteBlocks(ScratchCanvas.Layout layout, @Nullable ComputerProgram blocks, int x, int y) {
		if (blocks == null)
			return;
		List<Element> inserted = draft.pasteSelection(blocks, x, y, layout.declarationPositions);
		if (!inserted.isEmpty()) {
			selected.clear();
			selected.addAll(inserted);
		}
	}

	private void deleteBlocks(List<Placed> targets) {
		if (draft.deleteSelection(targets))
			selected.clear();
	}

	private record ContextActions(ScratchContextMenu popup, Set<Element> selection, @Nullable ComputerProgram copy,
		@Nullable ComputerProgram paste, int x, int y) {}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (catalog != ComputerCatalog.client()) {
			if (input != null)
				finishInput();
			catalog = ComputerCatalog.client();
			var selectedId = category.id();
			category = catalog.categories().stream().filter(entry -> entry.id().equals(selectedId))
				.findFirst().orElse(catalog.categories().getFirst());
			paletteModes.clear();
			draft.rebind(catalog);
			validatedRevision = -1;
			rejectionReason = null;
			rebuildWidgets();
		}
		if (merge.selected != menu.programState().mergeEnabled())
			updateMergeButton();
		if (draft.blockLimit() != menu.programState().blockLimit()) {
			draft.setBlockLimit(menu.programState().blockLimit());
			contextActions = null;
			rejectionReason = null;
		}
		if (!libraries.equals(menu.programState().libraries())) {
			libraries = menu.programState().libraries();
			contextActions = null;
			rebuildPalette();
			if (drag != null && drag.source == null && drag.element instanceof Tile tile && !libraries.allows(tile.definition))
				drag = null;
		}
		if (statusFlashTicks > 0 && --statusFlashTicks == 0)
			statusFlash = null;
		ProgramUpdate response = menu.takeEditResponse();
		if (response != null && pendingAction != null)
			onEditResponse(response);
		// Follow saves from another member, but never replace a local edit in progress.
		if (hasConflict() && pendingAction == null && input == null && drag == null && inventoryPick == null
			&& nameDropdown == null && contextActions == null && !draft.isDirty())
			reloadProgram();
	}

	private void onEditResponse(ProgramUpdate response) {
		Action action = pendingAction;
		pendingAction = null;
		boolean close = closeRequested;
		closeRequested = false;
		if (action.changesMerge()) {
			// Changing membership does not save the current draft or advance its edit baseline.
			if (response.result() != EditResult.ACCEPTED)
				flashStatus(text("merge_denied"), 0xffff8983);
			else
				statusFlash = null;
			if (close)
				onClose();
			return;
		}
		if (response.result() != EditResult.ACCEPTED) {
			Component reason = switch (response.result()) {
				case CONFLICT -> text("edit_conflict");
				case BLOCK_LIMIT -> text("block_limit");
				case LIBRARY_LOCKED -> libraryRequired(unavailableBlock());
				case STOCK_LINK_REQUIRED -> text("stock_link_required");
				case INCOMPLETE -> text("fill_inputs");
				default -> text("edit_rejected");
			};
			if (action == Action.SAVE) {
				rejectedRevision = submittedDraftRevision;
				rejectionReason = reason;
			}
			if (close && action == Action.SAVE && draft.revision() == submittedDraftRevision)
				confirmDiscard(reason);
			else if (close)
				onClose();
			else
				flashStatus(reason, 0xffff8983);
			return;
		}
		rejectionReason = null;
		ComputerProgram saved = response.state().saved();
		if (draft.revision() == submittedDraftRevision && !draft.snapshot().equals(saved)) {
			if (input != null)
				finishInput();
			if (draft.revision() == submittedDraftRevision) {
				drag = null;
				inventoryPick = null;
				scrollbarDrag = null;
				nameDropdown = null;
				clearCanvasSelection();
				draft.replaceWith(saved);
			}
		}
		draft.markSaved(saved);
		draftBaseRevision = response.state().revision();
		if (close)
			onClose();
		else if (action == Action.SAVE)
			flashStatus(text("saved"), 0xff7cd4ff);
	}

	@Override
	public void onClose() {
		scrollbarDrag = null;
		nameDropdown = null;
		clearCanvasSelection();
		if (input != null)
			finishInput();
		drag = null;
		inventoryPick = null;
		if (pendingAction != null) {
			closeRequested = true;
		} else if (!draft.isDirty()) {
			super.onClose();
		} else if (hasConflict()) {
			confirmDiscard(text("edit_conflict"));
		} else if (draft.overLimit()) {
			confirmDiscard(text("block_limit"));
		} else if (lockedBlock() != null) {
			confirmDiscard(libraryRequired(lockedBlock()));
		} else if (rejectedRevision == draft.revision() && rejectionReason != null) {
			confirmDiscard(rejectionReason);
		} else {
			closeRequested = true;
			submitProgram(Action.SAVE);
		}
	}

	private void confirmDiscard(Component reason) {
		minecraft.setScreen(new ConfirmScreen(discard -> {
			if (minecraft.player == null || minecraft.player.containerMenu != menu)
				minecraft.setScreen(null);
			else if (discard)
				super.onClose();
			else
				minecraft.setScreen(this);
		}, text("discard_changes"), reason, text("discard_and_close"), CommonComponents.GUI_CANCEL));
	}

	private boolean draftMatchesExecution() {
		ComputerProgram execution = menu.programState().execution();
		if (executionProgram != execution || executionCheckRevision != draft.revision()) {
			executionProgram = execution;
			executionCheckRevision = draft.revision();
			matchesExecution = execution != null && draft.snapshot().commands().equals(execution.commands());
		}
		return matchesExecution;
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean canSubmit = drag == null && pendingAction == null && !hasConflict() && !draft.overLimit()
			&& catalog.revision() == menu.programState().catalogRevision();
		run.active = canSubmit && unavailableBlock() == null;
		save.active = canSubmit && lockedBlock() == null;
		merge.active = pendingAction == null && drag == null;
		stop.active = (pendingAction == null || !pendingAction.changesMerge()) && (menu.snapshot().status() == Status.RUNNING
			|| menu.snapshot().channels().stream().anyMatch(channel -> channel.output() > 0));
		reload.visible = canReload();
		reload.active = pendingAction == null;
		// Container events and screen widgets use the original screen pose and mouse coordinates.
		super.render(graphics, mouseX, mouseY, partialTick);
		int panelX = (int) Math.floor(panelCoordinate(mouseX, leftPos));
		int panelY = (int) Math.floor(panelCoordinate(mouseY, topPos));
		pushPanelPose(graphics);
		if (drag != null && drag.moved) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 250);
			float scale = (float) viewport.scale();
			drag.preview.render(graphics, drag.left(drag.mouseX, scale), drag.top(drag.mouseY, scale), scale);
			graphics.pose().popPose();
		}
		int index = inventoryIndexAt(panelX, panelY);
		if (inventoryPick != null && index != inventoryPick.index()) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 250);
			graphics.renderItem(inventoryPick.stack(), panelX - 8, panelY - 8);
			graphics.pose().popPose();
		}
		if (nameDropdown != null) {
			clearTooltipForNextRenderPass();
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 350);
			nameDropdown.render(graphics, font, panelX, panelY);
			graphics.pose().popPose();
		}
		if (contextActions != null) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 350);
			contextActions.popup().render(graphics, font, panelX, panelY);
			graphics.pose().popPose();
		}
		graphics.pose().popPose();
		if (inventoryPick == null && index >= 0 && drag == null && nameDropdown == null && scrollbarDrag == null) {
			ItemStack stack = menu.getSlot(index).getItem();
			if (!stack.isEmpty())
				graphics.renderTooltip(font, stack, mouseX, mouseY);
		}
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int screenX, int screenY) {
		int mouseX = (int) Math.floor(panelCoordinate(screenX, leftPos));
		int mouseY = (int) Math.floor(panelCoordinate(screenY, topPos));
		pushPanelPose(graphics);
		ScratchPanelArt.background(graphics, panelArea, titleVillager, paletteArea.inflate(2), workspaceArea, consoleArea);
		categoryScrollbar().render(graphics, mouseX, mouseY);
		int bodyColor = consoleMode == ConsoleMode.INVENTORY ? 0xff373630 : 0xff263229;
		ScratchPanelArt.recess(graphics, consoleBody, bodyColor, 0xff6e7865);
		int dividerX = run.panelBounds.x() - 8;
		graphics.fill(dividerX, run.panelBounds.y() + 1, dividerX + 1, run.panelBounds.bottom(), 0xff92938e);
		graphics.fill(dividerX + 1, run.panelBounds.y() + 1, dividerX + 2, run.panelBounds.bottom(), 0xffe2e2e1);
		boolean overGrip = resizeGrip.contains(mouseX, mouseY);
		ScratchPanelArt.resizeGrip(graphics, resizeGrip, overGrip || resizeDrag != null);
		if (overGrip && resizeDrag == null)
			setTooltipForNextRenderPass(text("resize"));
		int titleLeft = titleVillager.right() + PANEL_PADDING;
		String heading = canvas.shorten(title.getString() + (draft.isDirty() ? " *" : ""),
			panelArea.right() - PANEL_PADDING - titleLeft);
		int titleX = Math.max(titleLeft, leftPos + (panelArea.width() - font.width(heading)) / 2);
		graphics.drawString(font, heading, titleX, topPos + TITLE_TOP + (TITLE_HEIGHT - font.lineHeight) / 2,
			ScratchPanelArt.LABEL_COLOR, false);

		drawPalette(graphics, mouseX, mouseY);
		drawWorkspaceHeader(graphics);
		drawCanvas(graphics, mouseX, mouseY);
		drawConsole(graphics, mouseX, mouseY);
		graphics.pose().popPose();
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

	private void pushPanelPose(GuiGraphics graphics) {
		graphics.pose().pushPose();
		graphics.pose().translate(leftPos, topPos, 0);
		graphics.pose().scale(panelScale, panelScale, 1);
		graphics.pose().translate(-leftPos, -topPos, 0);
	}

	private double panelCoordinate(double position, int origin) {
		return origin + (position - origin) / panelScale;
	}

	private int screenCoordinate(int position, int origin) {
		return origin + Math.round((position - origin) * panelScale);
	}

	private Rect screenBounds(Rect bounds) {
		int x = screenCoordinate(bounds.x(), leftPos);
		int y = screenCoordinate(bounds.y(), topPos);
		return new Rect(x, y, screenCoordinate(bounds.right(), leftPos) - x, screenCoordinate(bounds.bottom(), topPos) - y);
	}

	private void scissor(GuiGraphics graphics, Rect area) {
		Rect screen = screenBounds(area);
		graphics.enableScissor(screen.x(), screen.y(), screen.right(), screen.bottom());
	}

	private void drawWorkspaceHeader(GuiGraphics graphics) {
		Rect header = new Rect(workspaceArea.x() + 2, workspaceArea.y() + 2, workspaceArea.width() - 4, WORKSPACE_HEADER_HEIGHT);
		int blocks = draft.blockCount();
		String count = blocks + "/" + draft.blockLimit();
		int countColor = blocks >= draft.blockLimit() ? 0xffff8983
			: blocks >= draft.blockLimit() * 4 / 5 ? 0xffffd17a : 0xffb7b0a3;
		int countX = header.right() - 26 - font.width(count);
		int labelX = header.x() + 6;
		int y = header.y() + (header.height() - font.lineHeight) / 2;
		String label = canvas.shorten(text("program_root").getString(), countX - labelX - 6);
		graphics.drawString(font, label, labelX, y, ScratchPanelArt.LABEL_COLOR, true);
		graphics.drawString(font, count, countX, y, countColor, false);
	}

	private void drawPalette(GuiGraphics graphics, int mouseX, int mouseY) {
		if (paletteArea.height() == 0)
			return;
		scissor(graphics, paletteArea);
		for (PaletteRow item : paletteRows) {
			Rect row = paletteRow(item);
			if (!row.intersects(paletteArea))
				continue;
			switch (item) {
				case PaletteHeading heading -> {
					String title = heading.title().getString();
					String shown = canvas.shorten(title, row.width() - 2);
					graphics.drawString(font, shown, row.x() + 1, row.y() + 2, ScratchPanelArt.LABEL_COLOR, false);
					if (!shown.equals(title) && drag == null && scrollbarDrag == null && row.contains(mouseX, mouseY) && paletteArea.contains(mouseX, mouseY))
						setTooltipForNextRenderPass(heading.title());
				}
				case PaletteEntry entry -> {
					boolean hovered = drag == null && scrollbarDrag == null && row.contains(mouseX, mouseY) && paletteArea.contains(mouseX, mouseY);
					if (hovered && entry.enabled())
						ScratchPanelArt.fill(graphics, row, 0xff4b3c2d);
					entry.preview().render(graphics, entry.previewX(row), entry.previewY(row), entry.scale());
					if (hovered && !entry.enabled() && entry.template() instanceof Block block)
						setTooltipForNextRenderPass(paletteTooltip(requiredLibrary(block.definition())));
				}
			}
		}
		graphics.disableScissor();
		paletteScrollbar().render(graphics, mouseX, mouseY);
	}

	private static Component paletteTooltip(ComputerLibrary library) {
		MutableComponent tooltip = text("requires_library", library.label()).withStyle(ChatFormatting.WHITE);
		MutableComponent providers = library.providersLabel();
		if (providers != null)
			tooltip.append("\n").append(providers.withStyle(ChatFormatting.GRAY));
		return tooltip;
	}

	private void applyCanvasTransform(GuiGraphics graphics, float scale) {
		graphics.pose().translate(canvasArea.x() + viewport.screenX(0), canvasArea.y() + viewport.screenY(0), 0);
		graphics.pose().scale(scale, scale, 1);
	}

	private void drawCanvas(GuiGraphics graphics, int mouseX, int mouseY) {
		if (drag != null && drag.moved)
			updateDrag(drag.mouseX, drag.mouseY);
		Snapshot snapshot = menu.snapshot();
		boolean sameProgram = draftMatchesExecution();
		int activeBlock = sameProgram && snapshot.status() == Status.RUNNING ? snapshot.activeBlockIndex() : -1;
		int problemBlock = sameProgram ? snapshot.problemBlockIndex() : -1;
		if (unavailableBlock() != null)
			problemBlock = unavailableIndex;
		ScratchCanvas.Layout layout = canvas.layout(draft, activeBlock, problemBlock, drag == null ? null : drag.insertion(), input);
		if (drag != null && drag.moved)
			drag.layout = layout;
		scissor(graphics, canvasArea);
		graphics.pose().pushPose();
		float scale = (float) viewport.scale();
		applyCanvasTransform(graphics, scale);
		int visibleLeft = (int) Math.floor(worldX(canvasArea.x()));
		int visibleTop = (int) Math.floor(worldY(canvasArea.y()));
		Rect visible = new Rect(visibleLeft, visibleTop, (int) Math.ceil(canvasArea.width() / scale) + 2,
			(int) Math.ceil(canvasArea.height() / scale) + 2);
		if (marquee != null) {
			graphics.renderOutline(marquee.x(), marquee.y(), marquee.width(), marquee.height(), 0xff99d8c0);
			layout.highlightSelection(layout.selectionIn(marquee));
		} else {
			Set<Element> highlighted = contextActions == null ? selected : contextActions.selection();
			layout.highlightSelection(layout.selected(highlighted));
		}
		if (inventoryPick != null)
			layout.highlightItemTargets(AllBlocks.STOCK_LINK.isIn(inventoryPick.stack()));
		if (drag != null && drag.target != null)
			layout.highlightInput(drag.target);
		layout.render(graphics, visible);
		graphics.pose().popPose();
		graphics.disableScissor();
		if (drag == null && scrollbarDrag == null && inventoryPick == null && nameDropdown == null && contextActions == null && marqueeStart == null
			&& input == null && panButton == -1 && canvasArea.contains(mouseX, mouseY)) {
			Placed itemSpot = itemSpotAt(layout, mouseX, mouseY);
			if (itemSpot != null) {
				String item = itemSpot.item().text;
				if (item.isEmpty()) {
					setTooltipForNextRenderPass(emptySocketTooltip(ScratchValueShape.ITEM, itemSpot.allowsItemTag()));
				} else {
					MutableComponent tooltip = ComputerItemReference.displayName(item).copy().withStyle(ChatFormatting.WHITE);
					if (!item.equals(tooltip.getString()))
						tooltip.append("\n").append(Component.literal(item).withStyle(ChatFormatting.GRAY));
					setTooltipForNextRenderPass(tooltip.append("\n").append(text("item_input_help").withStyle(ChatFormatting.GRAY)));
				}
			} else {
				double x = worldX(mouseX);
				double y = worldY(mouseY);
				Placed placed = layout.blockAt(x, y);
				RowControl control = layout.rowControlAt(placed, x, y);
				Drop empty = layout.emptyAt(placed, x, y);
				if (layout.modeAt(placed, x, y) != null) {
					setTooltipForNextRenderPass(text("mode_help"));
				} else if (control != null) {
					boolean branch = control.tile().op() == Op.IF_ELSE;
					setTooltipForNextRenderPass(text(branch ? (control.row() < 0 ? "add_else_if" : "remove_else_if")
						: (control.row() < 0 ? "add_list_entry" : "remove_list_entry")));
				} else if (empty != null) {
					setTooltipForNextRenderPass(emptySocketTooltip(empty.shape(), empty.allowsItemTag()));
				} else if (placed != null && placed.element() instanceof Datum datum) {
					if (datum.type == DataType.STOCK_LINK) {
						MutableComponent label = (datum.text.isEmpty() ? text("stock_clear")
							: Component.literal(datum.text.substring(0, Math.min(8, datum.text.length()))))
							.withStyle(ChatFormatting.WHITE);
						setTooltipForNextRenderPass(label.append("\n").append(text("stock_frequency_help").withStyle(ChatFormatting.GRAY)));
					} else if (datum.type == DataType.ITEM_TAG && datum.text.isEmpty()) {
						setTooltipForNextRenderPass(emptySocketTooltip(ScratchValueShape.ITEM_TAG, true));
					} else {
						String full = canvas.truncatedDatumText(placed);
						if (full != null)
							setTooltipForNextRenderPass(Component.literal(full));
					}
				} else if (placed != null && placed.element().isValue() && placed.location() instanceof InputPoint point) {
					Socket socket = point.field().slot.socket();
					if (socket == Socket.LIST_TARGET || socket == Socket.MAP_TARGET)
						setTooltipForNextRenderPass(text("inline_collection_help"));
				}
			}
		}
	}

	private static Component emptySocketTooltip(@Nullable ScratchValueShape shape, boolean allowsItemTag) {
		ScratchValueShape type = shape == null ? ScratchValueShape.ANY : shape;
		String labelKey = type == ScratchValueShape.ITEM && allowsItemTag
			? "data.item_or_tag"
			: "data." + type.name().toLowerCase(Locale.ROOT);
		String hintKey = switch (type) {
			case STOCK_LINK -> "stock_frequency_help";
			case ITEM -> "item_input_help";
			default -> "empty_input";
		};
		return text(labelKey).withStyle(ChatFormatting.WHITE)
			.append("\n").append(text(hintKey).withStyle(ChatFormatting.GRAY));
	}

	private void drawConsole(GuiGraphics graphics, int mouseX, int mouseY) {
		Snapshot snapshot = menu.snapshot();

		Component statusMessage;
		int statusColor;
		if (pendingAction != null) {
			statusMessage = text("submitting");
			statusColor = 0xff7cd4ff;
		} else if (hasConflict()) {
			statusMessage = text("edit_conflict");
			statusColor = 0xffff8983;
		} else if (statusFlash != null) {
			statusMessage = statusFlash;
			statusColor = statusFlashColor;
		} else if (draft.overLimit()) {
			statusMessage = text("block_limit");
			statusColor = 0xffff8983;
		} else if (unavailableBlock() != null) {
			statusMessage = libraryRequired(unavailableBlock());
			statusColor = 0xffff8983;
		} else if (snapshot.diagnostic() != null) {
			statusMessage = text("status." + snapshot.status().name().toLowerCase(Locale.ROOT)).append(" · ").append(snapshot.diagnostic().message(menu.programState().computers()));
			statusColor = 0xffff8983;
		} else if (menu.programState().differentPrograms() && !snapshot.status().isError()) {
			statusMessage = text("different_programs");
			statusColor = 0xffffd17a;
		} else {
			Status status = snapshot.status();
			statusMessage = text("status." + status.name().toLowerCase(Locale.ROOT));
			statusColor = switch (status) {
				case RUNNING -> 0xffc6da9f;
				case EMPTY_VARIABLE, VARIABLE_LIMIT, LIBRARY_LOCKED, MISSING_BLOCK, DEFINITION_CHANGED, STACK_LIMIT, COLLECTION_LIMIT -> 0xffff8983;
				default -> 0xffc1c0b4;
			};
		}
		drawConsoleStatus(graphics, statusMessage, statusColor, mouseX, mouseY);

		if (consoleMode == ConsoleMode.INVENTORY) {
			drawInventory(graphics, mouseX, mouseY);
			return;
		}
		int rowHeight = font.lineHeight + 2;
		int startY = consoleBody.y() + 3;
		List<Component> lines = consoleLines();
		Scrollbar scrollbar = consoleScrollbar(lines.size());
		consoleScroll = Math.min(scrollbar.limit(), consoleScroll);
		if (lines.isEmpty()) {
			String emptyKey = consoleMode == ConsoleMode.VARIABLES ? "no_variables" : "no_output";
			graphics.drawString(font, text(emptyKey), consoleBody.x() + 7, startY, 0xffa1ae98, false);
			return;
		}
		int from = scrollbar.position();
		for (int i = from; i < Math.min(lines.size(), from + visibleLines()); i++) {
			Component line = lines.get(i);
			String fullLine = line.getString();
			int x = consoleBody.x() + 7;
			int y = startY + (i - from) * rowHeight;
			if (consoleMode == ConsoleMode.OUTPUT) {
				graphics.drawString(font, Integer.toString(i + 1), x, y, 0xff9ea793, false);
				graphics.fill(x + 13, y, x + 14, y + font.lineHeight, 0xff465446);
				x += 21;
			}
			Rect row = new Rect(x, y, consoleBody.right() - x - 8, rowHeight);
			String shown = canvas.shorten(fullLine, row.width());
			graphics.drawString(font, shown, row.x(), row.y(), 0xffd3e0c2, false);
			if (drag == null && scrollbarDrag == null && !shown.equals(fullLine) && row.contains(mouseX, mouseY))
				setTooltipForNextRenderPass(line);
		}
		scrollbar.render(graphics, mouseX, mouseY);
	}

	private void drawConsoleStatus(GuiGraphics graphics, Component message, int color, int mouseX, int mouseY) {
		PanelButton last = consoleTabs[consoleTabs.length - 1];
		int left = last.panelBounds.right() + 5;
		int right = reload.visible ? reload.panelBounds.x() - 4 : consoleArea.right() - 6;
		if (right - left < 10)
			return;
		String status = canvas.shorten(message.getString(), right - left - 16);
		int width = status.isEmpty() ? 10 : font.width(status) + 16;
		Rect badge = new Rect(right - width, consoleArea.y() + 3, width, 13);
		ScratchPanelArt.recess(graphics, badge, 0xff343a2d, 0xff727263);
		graphics.fill(badge.x() + 3, badge.y() + 5, badge.x() + 7, badge.y() + 9, 0xff23271f);
		graphics.fill(badge.x() + 4, badge.y() + 6, badge.x() + 7, badge.y() + 9, color);
		if (!status.isEmpty())
			graphics.drawString(font, status, badge.x() + 11, badge.y() + (badge.height() - font.lineHeight) / 2, color, false);
		if (!status.equals(message.getString()) && drag == null && inventoryPick == null && badge.contains(mouseX, mouseY))
			setTooltipForNextRenderPass(message);
	}

	private void drawInventory(GuiGraphics graphics, int mouseX, int mouseY) {
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			Rect slot = inventorySlot(i);
			ScratchPanelArt.recess(graphics, slot, 0xff4d4b42, 0xff8a8575);
			if (slot.contains(mouseX, mouseY))
				ScratchPanelArt.fill(graphics, slot.inflate(-1), 0xff74684f);
			ItemStack stack = menu.getSlot(i).getItem();
			if (!stack.isEmpty()) {
				int inset = (slot.width() - 16) / 2;
				graphics.renderItem(stack, slot.x() + inset, slot.y() + inset);
				graphics.renderItemDecorations(font, stack, slot.x() + inset, slot.y() + inset);
			}
		}
	}

	private Rect inventorySlot(int index) {
		boolean hotbar = index < INVENTORY_COLUMNS;
		int row = hotbar ? 3 : index / INVENTORY_COLUMNS - 1;
		int size = INVENTORY_SLOT_SIZE;
		int x = consoleBody.x() + (consoleBody.width() - INVENTORY_COLUMNS * size) / 2;
		int y = consoleBody.y() + 3 + row * size + (hotbar ? 3 : 0);
		return new Rect(x + (index % INVENTORY_COLUMNS) * size, y, size, size);
	}

	private int inventoryIndexAt(double x, double y) {
		if (consoleMode == ConsoleMode.INVENTORY && consoleArea.contains(x, y)) {
			for (int i = 0; i < Inventory.INVENTORY_SIZE; i++)
				if (inventorySlot(i).contains(x, y))
					return i;
		}
		return -1;
	}

	private List<Component> consoleLines() {
		Snapshot snapshot = menu.snapshot();
		return switch (consoleMode) {
			case OUTPUT -> snapshot.output();
			case VARIABLES -> snapshot.variables().stream()
				.<Component>map(variable -> Component.literal(variable.name() + " = ").append(variable.value())).toList();
			case IO -> formatIoLines(snapshot);
			case INVENTORY -> List.of();
		};
	}

	private List<Component> formatIoLines(Snapshot snapshot) {
		List<Component> lines = new ArrayList<>(2 + snapshot.channels().size() + snapshot.inputPorts().size());
		ProgramState programs = menu.programState();
		if (programs.computers() > 1) {
			int first = programs.index() * ComputerIO.OUTPUT_LINES + 1;
			lines.add(text("io.network", programs.computers(), programs.index() + 1, first, first + ComputerIO.OUTPUT_LINES - 1));
			lines.add(text("io.capacity", programs.computers() * ComputerIO.INPUT_PORTS, programs.computers() * ComputerIO.Channel.VALUES.length,
				programs.computers() * ComputerIO.STOCK_NETWORK_SLOTS));
		}
		lines.add(text("io.library", libraries.label(catalog)));
		for (int i = 0; i < snapshot.channels().size(); i++) {
			ChannelState state = snapshot.channels().get(i);
			if (!snapshot.wirelessNames().get(i).isEmpty())
				lines.add(text("io.named_channel", snapshot.wirelessNames().get(i), frequencyName(state.first()), frequencyName(state.second()), state.input(), state.output()));
		}
		if (snapshot.wirelessNames().stream().allMatch(String::isEmpty))
			lines.add(text("io.channel_unbound"));
		if (libraries.includesLogistics() && snapshot.stockNames().stream().allMatch(String::isEmpty))
			lines.add(text("io.stock_unbound"));
		for (String name : snapshot.stockNames())
			if (!name.isEmpty())
				lines.add(text("io.stock_bound", name));
		if (snapshot.inputPorts().isEmpty())
			lines.add(text("io.no_input_ports"));
		for (InputPortInfo port : snapshot.inputPorts())
			lines.add(text("io.input_port", port.number(), port.source().toShortString(), port.lineCount()));
		return lines;
	}

	private static Component frequencyName(String reference) {
		return reference.isEmpty() ? Component.literal("—") : ComputerItemReference.displayName(reference);
	}

	private int visibleLines() { return Math.max(1, (consoleBody.height() - 5) / (font.lineHeight + 2)); }

	private Scrollbar categoryScrollbar() {
		return new Scrollbar(categoryArea.right() - PANE_GAP, categoryArea.y(), categoryArea.height(),
			categoryArea.height() / CATEGORY_ROW_HEIGHT, categoryRows(), firstCategoryRow);
	}

	private Scrollbar paletteScrollbar() {
		int height = paletteArea.height() - 4;
		return new Scrollbar(paletteArea.right() - Scrollbar.WIDTH, paletteArea.y() + 2,
			height, height, paletteContentHeight - 4, paletteScroll);
	}

	private Scrollbar consoleScrollbar(int lines) {
		int visible = visibleLines();
		// Output follows the latest line, so its stored offset counts up from the bottom.
		int first = consoleMode == ConsoleMode.OUTPUT ? lines - visible - consoleScroll : consoleScroll;
		return new Scrollbar(consoleBody.right() - Scrollbar.WIDTH - 1, consoleBody.y() + 3,
			visible * (font.lineHeight + 2), visible, lines, first);
	}

	@Nullable
	private DoubleConsumer startScrollbarDrag(double x, double y) {
		if (categoryArea.contains(x, y))
			return categoryScrollbar().startDrag(x, y, this::layoutCategoryTabs);
		if (paletteArea.contains(x, y))
			return paletteScrollbar().startDrag(x, y, position -> paletteScroll = position);
		if (consoleMode != ConsoleMode.INVENTORY && consoleBody.contains(x, y)) {
			Scrollbar bar = consoleScrollbar(consoleLines().size());
			return bar.startDrag(x, y, position -> consoleScroll = consoleMode == ConsoleMode.OUTPUT
				? bar.limit() - position : position);
		}
		return null;
	}

	@Override
	public boolean mouseClicked(double screenX, double screenY, int button) {
		if (resizeDrag != null || scrollbarDrag != null)
			return true;
		double mouseX = panelCoordinate(screenX, leftPos);
		double mouseY = panelCoordinate(screenY, topPos);
		if (contextActions != null) {
			ContextActions actions = contextActions;
			contextActions = null;
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				ScratchContextMenu.Action action = actions.popup().actionAt(mouseX, mouseY);
				if (action != null)
					activateContextAction(actions, action);
				else if (actions.popup().contains(mouseX, mouseY))
					contextActions = actions;
				return true;
			}
			if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT)
				return true;
		}
		if (nameDropdown != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				scrollbarDrag = nameDropdown.startScrollbarDrag(mouseX, mouseY);
				if (scrollbarDrag != null)
					return true;
			}
			int index = button == GLFW.GLFW_MOUSE_BUTTON_LEFT ? nameDropdown.indexAt(mouseX, mouseY) : -1;
			finishNameSelection(index);
			if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT)
				return true;
		}
		if (drag != null || inventoryPick != null || panButton != -1 || marqueeStart != null)
			return true;
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			scrollbarDrag = startScrollbarDrag(mouseX, mouseY);
			if (scrollbarDrag != null) {
				if (input != null)
					finishInput();
				return true;
			}
		}
		if (getChildAt(screenX, screenY).isPresent()) {
			if (input != null) {
				if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && (input.spot.item() != null || input.spot.nameSlot() != null)
					&& consoleTabs[ConsoleMode.INVENTORY.ordinal()].isMouseOver(screenX, screenY)) {
					selectConsole(ConsoleMode.INVENTORY);
					return true;
				}
				finishInput();
			}
			return super.mouseClicked(screenX, screenY, button);
		}
		if (!panelArea.contains(mouseX, mouseY))
			return false;
		int inventoryIndex = inventoryIndexAt(mouseX, mouseY);
		if (inventoryIndex >= 0) {
			ItemStack stack = menu.getSlot(inventoryIndex).getItem();
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && !stack.isEmpty())
				inventoryPick = new InventoryPick(inventoryIndex, stack.copyWithCount(1));
			return true;
		}
		ScratchCanvas.Layout layout = null;
		if (input != null) {
			if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT && isOverInput(mouseX, mouseY)) {
				if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
					input.onClick(Math.max(input.getX(), worldX(mouseX)), worldY(mouseY));
				return true;
			}
			// Committing can replace a typed item ID with a shorter display name. Hit-test the row as it was clicked.
			if (button != GLFW.GLFW_MOUSE_BUTTON_RIGHT && canvasArea.contains(mouseX, mouseY))
				layout = canvas.layout(draft, input);
			finishInput();
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && resizeGrip.contains(mouseX, mouseY)) {
			resizeDrag = new ResizeDrag(screenX, screenY, getXSize(), getYSize());
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && paletteArea.contains(mouseX, mouseY)) {
			for (PaletteRow item : paletteRows) {
				Rect row = paletteRow(item);
				if (!row.contains(mouseX, mouseY))
					continue;
				if (item instanceof PaletteEntry entry && entry.enabled()) {
					selected.clear();
					Rect modeField = entry.modeAt(row, mouseX, mouseY);
					if (modeField != null && entry.template() instanceof Block block) {
						openModeMenu(block.definition(), modeField, entry.scale(), mode -> {
							paletteModes.put(mode.id(), mode);
							rebuildPalette();
						});
					} else {
						drag = beginPaletteDrag(entry, row, mouseX, mouseY);
					}
				}
				break;
			}
			return true;
		}
		if (!canvasArea.contains(mouseX, mouseY))
			return super.mouseClicked(screenX, screenY, button);
		if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
			panButton = button;
			return true;
		}
		if (layout == null)
			layout = canvas.layout(draft, null);
		if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
			openContextMenu(layout, mouseX, mouseY);
			return true;
		}
		if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT)
			return true;
		double x = worldX(mouseX);
		double y = worldY(mouseY);
		Placed picked = layout.blockAt(x, y);
		NameControl name = layout.nameControlAt(picked, x, y);
		selected.clear();
		if (name != null) {
			Rect anchor = visibleScreenArea(name.bounds());
			if (anchor != null) {
				InputPoint point = name.point();
				List<String> choices = draft.choices(point, menu.snapshot());
				int selectedChoice = choices.indexOf(point.field().selection());
				List<String> labels = point.field().isOrderResult()
					? choices.stream().map(key -> OrderResult.displayName(key).getString()).toList() : choices;
				String emptyLabel = labels.isEmpty() ? text("no_names." + point.choiceDeclaration().key()).getString() : "";
				openOptions(labels, selectedChoice, emptyLabel, anchor, (float) viewport.scale(), i -> draft.selectChoice(point, choices.get(i), menu.snapshot()));
			}
			return true;
		}
		Rect modeField = layout.modeAt(picked, x, y);
		if (modeField != null && picked.element() instanceof Tile tile) {
			Rect anchor = visibleScreenArea(modeField);
			if (anchor != null)
				openModeMenu(tile.definition, anchor, (float) viewport.scale(), mode -> draft.changeMode(tile, mode));
			return true;
		}
		RowControl control = layout.rowControlAt(picked, x, y);
		if (control != null) {
			if (control.tile().op() == Op.IF_ELSE) {
				if (!draft.editElseIf(control.tile(), control.row()))
					flashStatus(text("else_if_limit", draft.blockLimit()), 0xffff8983);
			} else {
				draft.editCollection(control.tile(), control.row(), picked.location().depth());
			}
			return true;
		}
		Drop empty = layout.emptyAt(picked, x, y);
		if (empty != null) {
			if (empty.shape() != ScratchValueShape.STOCK_LINK && empty.location() instanceof InputPoint point) {
				DataType type = switch (empty.shape()) {
					case NUMBER -> DataType.NUMBER;
					case BOOLEAN -> DataType.BOOLEAN;
					case ITEM -> DataType.ITEM;
					case ITEM_TAG -> DataType.ITEM_TAG;
					case LIST, MAP -> point.field().slot.socket().isItemCollection() ? DataType.ITEM : DataType.TEXT;
					default -> DataType.TEXT;
				};
				Datum datum = new Datum(type, "");
				edit(new Placed(empty.area(), datum, point, empty.includeItemColor(), empty.shape(), empty.allowsItemTag()), datum);
			}
			return true;
		}
		if (picked != null) {
			drag = new Drag(picked.element(), picked, canvas.preview(picked), mouseX, mouseY,
				x - picked.bounds().x(), y - picked.bounds().y());
		} else {
			marqueeStart = new CanvasPosition((int) Math.floor(x), (int) Math.floor(y));
			marquee = null;
		}
		return true;
	}

	@Override
	public boolean mouseDragged(double screenX, double screenY, int button, double dx, double dy) {
		if (scrollbarDrag != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
				scrollbarDrag.accept(panelCoordinate(screenY, topPos));
			return true;
		}
		if (resizeDrag != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
				resizeToMouse(screenX, screenY);
			return true;
		}
		double mouseX = panelCoordinate(screenX, leftPos);
		double mouseY = panelCoordinate(screenY, topPos);
		if (marqueeStart != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			updateMarquee(mouseX, mouseY);
			return true;
		}
		if (contextActions != null)
			return true;
		if (panButton == button) {
			viewport.pan(dx / panelScale, dy / panelScale);
			return true;
		}
		if (drag != null) {
			updateDrag(mouseX, mouseY);
			return true;
		}
		if (inventoryPick != null)
			return true;
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && isDragging() && getFocused() != null
			&& getFocused().mouseDragged(screenX, screenY, button, dx, dy))
			return true;
		return super.mouseDragged(screenX, screenY, button, dx, dy);
	}

	@Override
	public boolean mouseReleased(double screenX, double screenY, int button) {
		if (scrollbarDrag != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				scrollbarDrag.accept(panelCoordinate(screenY, topPos));
				scrollbarDrag = null;
			}
			return true;
		}
		if (resizeDrag != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				resizeToMouse(screenX, screenY);
				resizeDrag = null;
			}
			return true;
		}
		double mouseX = panelCoordinate(screenX, leftPos);
		double mouseY = panelCoordinate(screenY, topPos);
		if (marqueeStart != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			updateMarquee(mouseX, mouseY);
			if (marquee != null)
				selectBlocks(canvas.layout(draft, null).selectionIn(marquee));
			marqueeStart = null;
			marquee = null;
			return true;
		}
		if (contextActions != null)
			return true;
		if (inventoryPick != null && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			InventoryPick pick = inventoryPick;
			inventoryPick = null;
			Placed spot = null;
			Drop slot = null;
			if (input != null && (inventoryIndexAt(mouseX, mouseY) == pick.index() || isOverInput(mouseX, mouseY))) {
				if (input.spot.item() != null || input.spot.nameSlot() != null)
					spot = input.spot;
			} else if (canvasArea.contains(mouseX, mouseY)) {
				ScratchCanvas.Layout layout = canvas.layout(draft, input);
				slot = layout.itemInputAt(worldX(mouseX), worldY(mouseY));
				if (slot == null)
					spot = itemSpotAt(layout, mouseX, mouseY);
			}
			if (slot != null && slot.shape() == ScratchValueShape.STOCK_LINK)
				setStockLink(slot.itemSlot(), pick.stack());
			else
				setItem(spot, slot, pick.stack());
			return true;
		}
		if (panButton == button) {
			panButton = -1;
			return true;
		}
		if (drag == null || button != GLFW.GLFW_MOUSE_BUTTON_LEFT)
			return super.mouseReleased(screenX, screenY, button);
		Drag released = drag;
		updateDrag(mouseX, mouseY);
		if (released.moved) {
			Drop target = released.target;
			if (target != null) {
				CanvasPosition ejection = ejectionPosition(target);
				Element dropped = released.element;
				if (dropped instanceof Datum datum && target.location() instanceof InputPoint point) {
					Datum coerced = null;
					if (datum.type == DataType.TEXT)
						coerced = coerceTextToSlot(datum.text, target.shape(), target.includeItemColor(), target.allowsItemTag());
					else if (datum.type == DataType.ITEM && target.allowsItemTag() && datum.text.strip().startsWith("#")) {
						String tag = ComputerItemReference.resolveExactTag(datum.text);
						if (tag != null)
							coerced = new Datum(DataType.ITEM_TAG, tag);
					}
					Element replaced = ejection == null ? point.field().value : null;
					if (coerced != null && draft.canConvertDatum(point, datum.type, coerced.type, replaced)
						&& draft.canDrop(coerced, released.from(), point, ejection != null)) {
						dropped = coerced;
					}
				}
				draft.drop(dropped, released.from(), target.location(), ejection);
			} else if (canvasArea.contains(mouseX, mouseY)) {
				double x = worldX(mouseX);
				double y = worldY(mouseY);
				int left = (int) Math.round(released.left(x, 1));
				int top = (int) Math.round(released.top(y, 1));
				ScratchCanvas.Layout layout = released.layout != null ? released.layout
					: canvas.layout(draft, -1, -1, released.insertion(), null);
				if (released.element instanceof Tile tile && !tile.isValue()) {
					CanvasPosition position = new CanvasPosition(left, top);
					if (tile.definition.isDeclaration())
						draft.placeDeclaration(tile, position, layout.declarationPositions);
					else
						draft.placeFlow(tile, released.from(), position);
				} else if (layout.blockAt(x, y) == null) {
					draft.placeLoose(released.element, released.from(), left, top);
				}
			} else if (released.source != null) {
				draft.removeDragged(released.from());
				selected.clear();
			}
		} else if (released.source != null && released.element instanceof Datum datum
			&& datum.type != DataType.STOCK_LINK && datum.type != DataType.CHANNEL_NAME) {
			edit(released.source, datum);
		}
		drag = null;
		return true;
	}

	private record ResizeDrag(double x, double y, int width, int height) {}

	private void resizeToMouse(double mouseX, double mouseY) {
		// The opposite edge moves by the same amount to keep the panel centered.
		sizePanel(resizeDrag.width() + (int) Math.round(2 * (mouseX - resizeDrag.x())),
			resizeDrag.height() + (int) Math.round(2 * (mouseY - resizeDrag.y())));
		preferredWidth = getXSize();
		preferredHeight = getYSize();
	}

	@Override
	public boolean mouseScrolled(double screenX, double screenY, double horizontal, double vertical) {
		double mouseX = panelCoordinate(screenX, leftPos);
		double mouseY = panelCoordinate(screenY, topPos);
		if (scrollbarDrag != null || resizeDrag != null || contextActions != null || marqueeStart != null)
			return true;
		int direction = (int) Math.signum(vertical);
		if (nameDropdown != null) {
			nameDropdown.scroll(-direction);
			return true;
		}
		if (super.mouseScrolled(screenX, screenY, horizontal, vertical))
			return true;
		if (direction == 0)
			return false;
		if (drag == null && categoryArea.contains(mouseX, mouseY)) {
			layoutCategoryTabs(firstCategoryRow - direction);
			return true;
		}
		if (inventoryPick != null || (consoleMode == ConsoleMode.INVENTORY && consoleArea.contains(mouseX, mouseY)))
			return true;
		if (!paletteArea.contains(mouseX, mouseY) && !consoleArea.contains(mouseX, mouseY) && !canvasArea.contains(mouseX, mouseY))
			return false;
		if (input != null)
			finishInput();
		if (paletteArea.contains(mouseX, mouseY)) {
			paletteScroll = Math.clamp(paletteScroll - direction * PALETTE_SCROLL_STEP, 0, paletteLimit());
		} else if (consoleArea.contains(mouseX, mouseY)) {
			int delta = consoleMode == ConsoleMode.OUTPUT ? direction : -direction;
			consoleScroll = Math.clamp(consoleScroll + delta, 0, Math.max(0, consoleLines().size() - visibleLines()));
		} else {
			viewport.zoomAt(mouseX - canvasArea.x(), mouseY - canvasArea.y(), direction);
			if (drag != null) {
				drag.targetX = Double.NaN;
				updateDrag(mouseX, mouseY);
			}
		}
		return true;
	}

	private Rect paletteRow(PaletteRow entry) {
		return new Rect(paletteArea.x() + PALETTE_PADDING, paletteArea.y() + entry.y() - paletteScroll,
			paletteArea.width() - PALETTE_PADDING - PALETTE_SCROLLBAR_GUTTER, entry.height());
	}

	private int paletteLimit() { return Math.max(0, paletteContentHeight - paletteArea.height()); }
	private double worldX(double x) { return viewport.worldX(x - canvasArea.x()); }
	private double worldY(double y) { return viewport.worldY(y - canvasArea.y()); }

	@Nullable
	private CanvasPosition ejectionPosition(Drop target) {
		if (!(target.location() instanceof InputPoint point) || point.field().value == null)
			return null;
		Rect slot = target.area();
		Rect block = canvas.preview(point.field().value, false).bounds();
		int left = (int) Math.ceil(worldX(canvasArea.x()));
		int top = (int) Math.ceil(worldY(canvasArea.y()));
		int right = (int) Math.floor(worldX(canvasArea.right()));
		int bottom = (int) Math.floor(worldY(canvasArea.bottom()));
		int y = slot.bottom() + EJECTED_BLOCK_GAP;
		int above = slot.y() - block.height() - EJECTED_BLOCK_GAP;
		if (y > bottom - block.height() && above >= top)
			y = above;
		return new CanvasPosition(Math.clamp(slot.x() + EJECTED_BLOCK_GAP, left, Math.max(left, right - block.width())),
			Math.clamp(y, top, Math.max(top, bottom - block.height())));
	}

	private void updateDrag(double mouseX, double mouseY) {
		drag.track(mouseX, mouseY);
		if (!drag.moved)
			return;
		boolean freeFlow = drag.element instanceof Tile tile && !tile.isValue() && !tile.definition.isDeclaration() && hasShiftDown();
		if (!canvasArea.contains(mouseX, mouseY) || freeFlow) {
			drag.target = null;
			drag.layout = null;
			drag.targetX = Double.NaN;
			return;
		}
		double x = worldX(mouseX), y = worldY(mouseY);
		if (x == drag.targetX && y == drag.targetY)
			return;
		drag.targetX = x;
		drag.targetY = y;
		if (drag.layout == null)
			drag.layout = canvas.layout(draft, -1, -1, drag.insertion(), null);
		StackPoint previous = drag.stackTarget();
		double left = drag.left(x, 1), top = drag.top(y, 1);
		if (drag.element.isValue()) {
			Rect size = drag.preview.bounds();
			DragBounds visible = new DragBounds(Math.max(left, worldX(canvasArea.x())), Math.max(top, worldY(canvasArea.y())),
				Math.min(left + size.width(), worldX(canvasArea.right())), Math.min(top + size.height(), worldY(canvasArea.bottom())));
			drag.target = drag.layout.inputDropAt(draft, drag.element, drag.from(), x, y, visible);
		} else {
			drag.target = drag.layout.stackDropAt(draft, drag.element, drag.from(), left + ScratchCanvas.COMMAND_CONNECTOR_X, top);
		}
		if (previous != drag.stackTarget())
			drag.layout = null;
	}

	private Placed itemSpotAt(ScratchCanvas.Layout layout, double x, double y) {
		Placed spot = isOverInput(x, y) ? input.spot : layout.blockAt(worldX(x), worldY(y));
		return spot != null && spot.item() != null ? spot : null;
	}

	private boolean isOverInput(double x, double y) {
		return input != null && canvasArea.contains(x, y) && input.bounds().contains(worldX(x), worldY(y));
	}

	public List<ItemDropTarget> itemDropTargets() {
		return visibleItemTargets().stream().map(target -> {
			Rect area = screenBounds(target.area());
			return new ItemDropTarget(new Rect2i(area.x(), area.y(), area.width(), area.height()), stack -> {
				// JEI keeps the original targets for the duration of a drag.
				if (screenBounds(target.area()).equals(area) && visibleItemTargets().contains(target))
					setItem(target.spot(), target.slot(), stack);
			});
		}).toList();
	}

	private List<ItemTarget> visibleItemTargets() {
		if (canvas == null || drag != null || scrollbarDrag != null || inventoryPick != null || nameDropdown != null
			|| contextActions != null || marqueeStart != null || panButton != -1)
			return List.of();
		List<ItemTarget> targets = new ArrayList<>();
		ScratchCanvas.Layout layout = canvas.layout(draft, input);
		Rect editArea = input == null ? null : visibleScreenArea(input.bounds());
		Placed editingSpot = input == null ? null : input.spot;
		if (editArea != null && (editingSpot.item() != null || editingSpot.nameSlot() != null))
			targets.add(new ItemTarget(editArea, editingSpot, null));
		for (Placed spot : layout.items()) {
			if (editingSpot != null && spot.element() == editingSpot.element())
				continue;
			Rect area = visibleScreenArea(spot.bounds());
			if (area != null && (editArea == null || !editArea.intersects(area)))
				targets.add(new ItemTarget(area, spot, null));
		}
		for (Drop slot : layout.itemInputs()) {
			if (slot.shape() == ScratchValueShape.STOCK_LINK)
				continue;
			if (editingSpot != null && slot.location().equals(editingSpot.location()))
				continue;
			Rect area = visibleScreenArea(slot.area());
			if (area != null && (editArea == null || !editArea.intersects(area)))
				targets.add(new ItemTarget(area, null, slot));
		}
		return targets;
	}

	private Rect visibleScreenArea(Rect bounds) {
		int x = Math.max(canvasArea.x(), (int) Math.floor(canvasArea.x() + viewport.screenX(bounds.x())));
		int y = Math.max(canvasArea.y(), (int) Math.floor(canvasArea.y() + viewport.screenY(bounds.y())));
		int right = Math.min(canvasArea.right(), (int) Math.ceil(canvasArea.x() + viewport.screenX(bounds.right())));
		int bottom = Math.min(canvasArea.bottom(), (int) Math.ceil(canvasArea.y() + viewport.screenY(bounds.bottom())));
		return right > x && bottom > y ? new Rect(x, y, right - x, bottom - y) : null;
	}

	private void setStockLink(InputPoint slot, ItemStack stack) {
		if (!AllBlocks.STOCK_LINK.isIn(stack)) {
			flashStatus(text("stock_frequency_help"), 0xffff8983);
			return;
		}
		UUID network = LogisticallyLinkedBlockItem.networkFromStack(stack);
		Datum sample = new Datum(DataType.STOCK_LINK, network == null ? "" : network.toString());
		if (input != null)
			finishInput();
		if (draft.canDrop(sample, null, slot))
			draft.drop(sample, null, slot);
	}

	private void setItem(@Nullable Placed spot, @Nullable Drop slot, ItemStack stack) {
		if (stack.isEmpty() || (spot == null && slot == null))
			return;
		String value = ComputerItemReference.write(stack, slot != null ? slot.includeItemColor() : spot.includeItemColor());
		if (value.length() > DataType.ITEM.maxLength()) {
			flashStatus(text("item_input_too_long"), 0xffff8983);
			return;
		}
		InputPoint destination = slot != null ? slot.itemSlot() : spot.nameSlot();
		if (destination != null) {
			Datum item = new Datum(DataType.ITEM, value);
			if (input != null)
				finishInput();
			if (draft.canDrop(item, null, destination))
				draft.drop(item, null, destination);
		} else if (input != null && input.spot.element() == spot.element()) {
			input.setValue(value);
			finishInput();
		} else {
			if (input != null)
				finishInput();
			draft.setData(spot.location(), spot.item(), value);
		}
	}

	private void edit(Placed spot, Datum datum) {
		if (datum.type == DataType.BOOLEAN && !datum.text.isEmpty()) {
			draft.setData(spot.location(), datum, Boolean.toString(!Boolean.parseBoolean(datum.text)));
			return;
		}
		input = addWidget(new InlineInput(font, spot, datum));
		setFocused(input);
	}

	private void finishInput() {
		Placed editingSpot = input.spot;
		Datum datum = (Datum) editingSpot.element();
		String value = input.getValue();
		if (editingSpot.location() instanceof InputPoint point && point.field().value == null) {
			if (!value.isEmpty()) {
				Datum entered = parseTypedEntry(point.field(), datum.type, value, editingSpot.includeItemColor(), editingSpot.allowsItemTag());
				if (draft.canDrop(entered, null, point))
					draft.drop(entered, null, point);
			}
		} else {
			if (datum.type == DataType.TEXT) {
				Datum coerced = coerceTextToSlot(value, editingSpot.expected(), editingSpot.includeItemColor(), editingSpot.allowsItemTag());
				if (coerced != null)
					draft.setData(editingSpot.location(), datum, coerced.type, coerced.text);
				else
					draft.setData(editingSpot.location(), datum, DataType.TEXT, value);
			} else if (datum.type == DataType.ITEM) {
				boolean tagAllowed = editingSpot.allowsItemTag() || editingSpot.location() instanceof ScratchDraft.LoosePoint;
				String tag = tagAllowed ? ComputerItemReference.resolveExactTag(value) : null;
				String item = tag == null ? ComputerItemReference.resolveExactItem(value, editingSpot.includeItemColor()) : null;
				if (tag != null)
					draft.setData(editingSpot.location(), datum, DataType.ITEM_TAG, tag);
				else if (item != null)
					draft.setData(editingSpot.location(), datum, DataType.ITEM, item);
				else
					draft.setData(editingSpot.location(), datum, DataType.TEXT, value);
			} else if (datum.type == DataType.ITEM_TAG) {
				String tag = ComputerItemReference.resolveExactTag(value);
				if (tag != null)
					draft.setData(editingSpot.location(), datum, DataType.ITEM_TAG, tag);
				else
					draft.setData(editingSpot.location(), datum, DataType.TEXT, value);
			} else if (datum.type == DataType.NUMBER) {
				String trimmed = value.strip();
				draft.setData(editingSpot.location(), datum, DataType.NUMBER.isValid(trimmed) ? trimmed : value);
			} else {
				draft.setData(editingSpot.location(), datum, value);
			}
		}
		setFocused(null);
		removeWidget(input);
		input = null;
	}

	private static Datum parseTypedEntry(ScratchDraft.Field field, DataType editorType, String value,
		boolean includeItemColor, boolean allowsItemTag) {
		if (editorType == DataType.BOOLEAN) {
			String resolved = resolveBoolean(value);
			return resolved != null ? new Datum(DataType.BOOLEAN, resolved) : new Datum(DataType.TEXT, value);
		}
		if (editorType == DataType.ITEM_TAG) {
			String tag = ComputerItemReference.resolveExactTag(value);
			return tag != null ? field.parseEntry(DataType.ITEM_TAG, tag) : new Datum(DataType.TEXT, value);
		}
		if (editorType == DataType.ITEM) {
			if (allowsItemTag) {
				String tag = ComputerItemReference.resolveExactTag(value);
				if (tag != null)
					return field.parseEntry(DataType.ITEM_TAG, tag);
			}
			String item = ComputerItemReference.resolveExactItem(value, includeItemColor);
			return item != null ? field.parseEntry(DataType.ITEM, item) : new Datum(DataType.TEXT, value);
		}
		if (editorType == DataType.NUMBER) {
			String trimmed = value.strip();
			return trimmed.length() <= DataType.NUMBER.maxLength() && DataType.NUMBER.isValid(trimmed)
				? new Datum(DataType.NUMBER, trimmed) : new Datum(DataType.TEXT, value);
		}
		return field.parseEntry(editorType, value);
	}

	@Nullable
	private static Datum coerceTextToSlot(String value, @Nullable ScratchValueShape shape, boolean includeItemColor, boolean allowsItemTag) {
		if (shape == null || shape == ScratchValueShape.ANY || shape == ScratchValueShape.TEXT)
			return null;
		return switch (shape) {
			case BOOLEAN -> {
				String bool = resolveBoolean(value);
				yield bool == null ? null : new Datum(DataType.BOOLEAN, bool);
			}
			case NUMBER -> {
				String trimmed = value.strip();
				yield trimmed.length() <= DataType.NUMBER.maxLength() && DataType.NUMBER.isValid(trimmed)
					? new Datum(DataType.NUMBER, trimmed) : null;
			}
			case ITEM -> {
				if (allowsItemTag) {
					String tag = ComputerItemReference.resolveExactTag(value);
					if (tag != null)
						yield new Datum(DataType.ITEM_TAG, tag);
				}
				String item = ComputerItemReference.resolveExactItem(value, includeItemColor);
				yield item == null ? null : new Datum(DataType.ITEM, item);
			}
			case ITEM_TAG -> {
				String tag = ComputerItemReference.resolveExactTag(value);
				yield tag == null ? null : new Datum(DataType.ITEM_TAG, tag);
			}
			case LIST, MAP -> {
				if (!allowsItemTag)
					yield null;
				String tag = ComputerItemReference.resolveExactTag(value);
				if (tag != null)
					yield new Datum(DataType.ITEM_TAG, tag);
				String item = ComputerItemReference.resolveExactItem(value, includeItemColor);
				yield item == null ? null : new Datum(DataType.ITEM, item);
			}
			default -> null;
		};
	}

	@Nullable
	private static String resolveBoolean(String value) {
		String trimmed = value.strip();
		if (trimmed.equalsIgnoreCase("true") || trimmed.equalsIgnoreCase(text("boolean.true").getString().strip()))
			return "true";
		if (trimmed.equalsIgnoreCase("false") || trimmed.equalsIgnoreCase(text("boolean.false").getString().strip()))
			return "false";
		return null;
	}

	@Override
	protected boolean hasClickedOutside(double x, double y, int left, int top, int button) { return false; }

	private void openModeMenu(ComputerBlockDefinition current, Rect anchor, float scale, Consumer<ComputerBlockDefinition> select) {
		var modes = catalog.choices(current);
		List<String> labels = modes.stream().map(mode -> mode.caption().getString()).toList();
		openOptions(labels, modes.indexOf(current), "", anchor, scale, i -> select.accept(modes.get(i)));
	}

	private void openOptions(List<String> labels, int initial, String emptyLabel, Rect anchor, float scale, IntConsumer select) {
		int left = (int) Math.ceil(panelCoordinate(SCREEN_MARGIN, leftPos));
		int right = (int) Math.floor(panelCoordinate(width - SCREEN_MARGIN, leftPos));
		Rect available = new Rect(left, panelArea.y(), Math.max(1, right - left), panelArea.height());
		nameDropdown = new ScratchNameDropdown(font, labels, initial, emptyLabel, anchor, panelArea, available, scale, select);
	}

	private void finishNameSelection(int index) {
		nameDropdown.select(index);
		nameDropdown = null;
	}

	@Nullable
	private static ScratchContextMenu.Action contextShortcut(int key) {
		return switch (key) {
			case GLFW.GLFW_KEY_DELETE -> ScratchContextMenu.Action.DELETE;
			case GLFW.GLFW_KEY_C -> isCopy(key) ? ScratchContextMenu.Action.COPY : null;
			case GLFW.GLFW_KEY_V -> isPaste(key) ? ScratchContextMenu.Action.PASTE : null;
			default -> null;
		};
	}

	@Override
	public boolean keyPressed(int key, int scanCode, int modifiers) {
		if (scrollbarDrag != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE)
				scrollbarDrag = null;
			return true;
		}
		if (contextActions != null) {
			ScratchContextMenu.Action action = contextShortcut(key);
			if (action != null && contextActions.popup().isEnabled(action)) {
				ContextActions actions = contextActions;
				contextActions = null;
				activateContextAction(actions, action);
			} else if (key == GLFW.GLFW_KEY_ESCAPE) {
				contextActions = null;
			}
			return true;
		}
		if (marqueeStart != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				marqueeStart = null;
				marquee = null;
			}
			return true;
		}
		if (nameDropdown != null) {
			switch (key) {
				case GLFW.GLFW_KEY_UP -> nameDropdown.moveSelection(-1);
				case GLFW.GLFW_KEY_DOWN -> nameDropdown.moveSelection(1);
				case GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_KP_ENTER -> finishNameSelection(nameDropdown.selected());
				case GLFW.GLFW_KEY_ESCAPE -> nameDropdown = null;
			}
			return true;
		}
		if (inventoryPick != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE)
				inventoryPick = null;
			return true;
		}
		if (input != null) {
			if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER || key == GLFW.GLFW_KEY_ESCAPE)
				finishInput();
			else
				input.keyPressed(key, scanCode, modifiers);
			return true;
		}
		if (drag != null && key == GLFW.GLFW_KEY_ESCAPE) {
			drag = null;
			return true;
		}
		if (drag == null && panButton == -1 && resizeDrag == null) {
			ScratchContextMenu.Action action = contextShortcut(key);
			if (action != null && activateCanvasShortcut(action))
				return true;
		}
		if (drag == null && hasControlDown()) {
			if (key == GLFW.GLFW_KEY_Z) {
				selected.clear();
				if (hasShiftDown())
					draft.redo();
				else
					draft.undo();
				return true;
			}
			if (key == GLFW.GLFW_KEY_Y) {
				selected.clear();
				draft.redo();
				return true;
			}
			if (key == GLFW.GLFW_KEY_S) {
				saveProgram();
				return true;
			}
		}
		return super.keyPressed(key, scanCode, modifiers);
	}

	private Drag beginPaletteDrag(PaletteEntry entry, Rect row, double mouseX, double mouseY) {
		Element element = ScratchDraft.element(entry.template());
		Preview preview = entry.dragPreview();
		if (element instanceof Tile tile) {
			boolean binding = tile.op().isFrequencyBinding() || tile.op() == Op.SET_STOCK_FREQUENCY;
			if (binding && tile.definition.slot(0).initial() == null)
				tile.fields.getFirst().value = new Datum(DataType.NUMBER, nextNumericName(tile.op()));
			if (draft.fillDefaultReferences(tile, menu.snapshot()) || binding)
				preview = canvas.preview(tile, false, false);
		}
		int grabWidth = Math.min(entry.preview().bounds().width(), preview.bounds().width());
		double grabX = Math.clamp((mouseX - entry.previewX(row)) / entry.scale(), 0, grabWidth);
		double grabY = Math.clamp((mouseY - entry.previewY(row)) / entry.scale(), 0, entry.preview().bounds().height());
		return new Drag(element, null, preview, mouseX, mouseY, grabX, grabY);
	}

	private String nextNumericName(Op op) {
		Set<String> used = Set.copyOf(draft.definedNames(op));
		for (int n = 1; ; n++) {
			String candidate = Integer.toString(n);
			if (!used.contains(candidate))
				return candidate;
		}
	}

	private sealed interface PaletteRow permits PaletteHeading, PaletteEntry {
		int y();
		int height();
	}

	private record PaletteHeading(int y, int height, Component title) implements PaletteRow {}

	private record PaletteEntry(Input template, Preview preview, Preview dragPreview, boolean enabled, float scale, int y, int height,
		int previewHeight) implements PaletteRow {
		int previewX(Rect row) { return row.x() + 1; }
		int previewY(Rect row) { return row.y() + (row.height() - previewHeight) / 2; }

		@Nullable
		Rect modeAt(Rect row, double x, double y) {
			int left = previewX(row);
			int top = previewY(row);
			Rect bounds = preview.bounds();
			Rect field = preview.modeAt((x - left) / scale + bounds.x(), (y - top) / scale + bounds.y());
			if (field == null)
				return null;
			return new Rect(left + (int) Math.floor((field.x() - bounds.x()) * scale),
				top + (int) Math.floor((field.y() - bounds.y()) * scale),
				(int) Math.ceil(field.width() * scale), (int) Math.ceil(field.height() * scale));
		}
	}

	private static final class Drag {
		final Element element;
		final Placed source;
		final Preview preview;
		final double startX, startY;
		final double grabX, grabY;
		double mouseX, mouseY;
		boolean moved;
		double targetX = Double.NaN, targetY = Double.NaN;
		Drop target;
		ScratchCanvas.Layout layout;

		Drag(Element element, Placed source, Preview preview, double startX, double startY, double grabX, double grabY) {
			this.element = element;
			this.source = source;
			this.preview = preview;
			this.startX = startX;
			this.startY = startY;
			this.grabX = grabX;
			this.grabY = grabY;
		}

		double left(double mouseX, double scale) { return mouseX - grabX * scale; }
		double top(double mouseY, double scale) { return mouseY - grabY * scale; }
		Location from() { return source == null ? null : source.location(); }
		StackPoint stackTarget() { return target != null && target.location() instanceof StackPoint point ? point : null; }
		Insertion insertion() {
			return moved ? new Insertion(source, preview, stackTarget()) : null;
		}
		void track(double x, double y) {
			mouseX = x;
			mouseY = y;
			moved |= Math.abs(x - startX) >= 4 || Math.abs(y - startY) >= 4;
		}
	}
	private record InventoryPick(int index, ItemStack stack) {}
	private record ItemTarget(Rect area, @Nullable Placed spot, @Nullable Drop slot) {}
	public record ItemDropTarget(Rect2i area, Consumer<ItemStack> accept) {}
}
