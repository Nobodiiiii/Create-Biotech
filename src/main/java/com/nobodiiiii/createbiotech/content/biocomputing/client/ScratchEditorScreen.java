package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramMenu.GRID_TOP;
import static com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramMenu.SLOT_SIZE;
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
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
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
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Problem;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Status;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.DragBounds;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Drop;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.InlineInput;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Insertion;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.MovingSelection;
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
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.HorizontalScrollbar;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.PanelButton;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Scrollbar;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Theme;
import com.nobodiiiii.createbiotech.foundation.gui.CanvasViewport;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBConfigs.ComputerPanelStyle;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBlockItem;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;
import com.simibubi.create.foundation.gui.widget.Label;
import com.simibubi.create.foundation.gui.widget.ScrollInput;
import com.simibubi.create.foundation.gui.widget.SelectionScrollInput;

import net.createmod.catnip.gui.element.GuiGameElement;
import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Options;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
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
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/**
 * Shared block editor. Layout, drag/drop, selection, nesting, clipboard, history, input and
 * acknowledgement handling stay identical when a device supplies a different block catalog.
 */
public abstract class ScratchEditorScreen extends AbstractContainerScreen<ComputerProgramMenu> {
	/** An inventory-free device can replace the computer terminal with its own inspector. */
	public interface Inspector {
		List<Component> tabs();
		Component help();
		/** Device settings are submitted and reverted together with the canvas. */
		default boolean isDirty() { return false; }
		default long revision() { return 0; }
		default void reload() {}
		void render(GuiGraphics graphics, ScreenRectangle area, int page, int x, int y,
			ComputerProgram program, Consumer<Component> tooltip);
		void click(ScreenRectangle area, int page, int x, int y, int button, Consumer<ComputerProgram> insert);
		void scroll(int page, int direction);
		@Nullable DoubleConsumer startDrag(ScreenRectangle area, int page, int x, int y);
	}

	@Nullable private final Inspector inspector;
	private int page;

	private static final int PALETTE_SCROLL_STEP = 27;
	private static final ResourceLocation CUSTOM_CATEGORY = ComputerCatalog.id("custom");
	private static final int PALETTE_PADDING = 4;
	private static final int PALETTE_SCROLLBAR_GUTTER = 8;
	private static final float NARROW_PALETTE_SCALE = 0.75f;
	private static final int MAX_SIDEBAR_WIDTH = 240;
	private static final int SCREEN_MARGIN = 6;
	private static final int MIN_PANEL_WIDTH = 224;
	private static final int MIN_PANEL_HEIGHT = 160;
	private static final int MIN_LAYOUT_HEIGHT = 320;
	private static final int RESIZE_GRIP_SIZE = 14;
	private static final int PANEL_PADDING = 8;
	private static final int PANE_GAP = 6;
	private static final int TITLE_TOP = 2;
	private static final int TITLE_HEIGHT = 15;
	private static final int VILLAGER_TOP_PADDING = 2;
	private static final int TOOLBAR_HEIGHT = 30;
	private static final int BUTTON_SIZE = 18;
	// StockKeeperCategoryScreen places its 18 px confirm button at width - 25.
	private static final int CONFIRM_RIGHT_MARGIN = 7;
	// FactoryPanelScreen places separate 18 px actions on a 22 px pitch.
	private static final int ACTION_STEP = BUTTON_SIZE + 4;
	// SchematicannonScreen starts its adjacent options 25 px from the settings button.
	private static final int OPTIONS_OFFSET = 25;
	private static final int DIVIDER_GAP = 4;
	private static final int WIDE_CATEGORY_COLUMNS = 4;
	private static final int NARROW_CATEGORY_COLUMNS = 2;
	private static final int CATEGORY_GAP = 2;
	private static final int CATEGORY_TAB_WIDTH = 42;
	private static final int CATEGORY_TAB_HEIGHT = 18;
	private static final int CATEGORY_ROW_HEIGHT = CATEGORY_TAB_HEIGHT + CATEGORY_GAP;
	private static final int CATEGORY_PALETTE_GAP = 3;
	private static final int MIN_PALETTE_HEIGHT = 4 + 32 + PALETTE_SCROLLBAR_GUTTER;
	private static final int WORKSPACE_HEADER_HEIGHT = 19;
	private static final int EJECTED_BLOCK_GAP = 8;
	private static final int CONSOLE_TAB_HEIGHT = 16;
	private static final int CONSOLE_TAB_WIDTH = 36;
	private static final int CONSOLE_HEADER_HEIGHT = 20;
	private static final int INVENTORY_WIDTH = AllGuiTextures.PLAYER_INVENTORY.getWidth();
	// The last eight rows of Create's inventory sprite taper to the two pixels at x=51 and x=52.
	private static final int INVENTORY_ARROW_CENTER = 52;
	private static final int CONSOLE_HEIGHT = 100;
	// Leave room for four full-width characters and an ellipsis without moving tabs as the status changes.
	private static final int CONSOLE_CONTROLS_WIDTH = 60;
	private static final int MIN_CONSOLE_WIDTH = ScratchTerminal.Mode.values().length * 18 + CONSOLE_CONTROLS_WIDTH;
	// Both layouts keep the complete palette beside the terminal and inventory.
	private static final int MIN_WORKSPACE_WIDTH = MIN_CONSOLE_WIDTH + PANE_GAP + INVENTORY_WIDTH;
	private static final int MIN_LAYOUT_WIDTH = 2 * PANEL_PADDING + minSidebarWidth(NARROW_CATEGORY_COLUMNS)
		+ PANE_GAP + MIN_WORKSPACE_WIDTH;
	// JEI's IngredientGridWithNavigationLayout insets each side by 6 + 5 + 2 with the background on.
	private static final int JEI_WIDTH = 5 * SLOT_SIZE + 2 * (6 + 5 + 2);
	private static final int JEI_BUTTON_SIZE = 20;
	private static final int PREVIEW_SCALE = 5;
	private static final int PREVIEW_SIZE = 16 * PREVIEW_SCALE;

	// Share the player's adjustments across editors until the client exits.
	private static int sessionWidthAdjustment, sessionHeightAdjustment;

	private final ScratchDraft draft;
	private final GuiGameElement.GuiRenderBuilder computerPreview;
	private List<Rect2i> extraAreas = List.of();
	private final CanvasViewport viewport = new CanvasViewport();
	private final ScratchTerminal terminal = new ScratchTerminal();
	private ComputerCatalog catalog;
	private Category category;
	private final Map<ResourceLocation, ComputerBlockDefinition> paletteModes = new HashMap<>();
	private long paletteRevision = -1;
	private LibrarySet libraries;
	private List<PaletteRow> paletteRows = List.of();
	@Nullable private PalettePreview hoveredPalettePreview;
	private Rect paletteViewport;
	private int paletteContentWidth, paletteContentHeight;
	private int paletteScrollX, paletteScrollY;
	private LibrarySet validatedLibraries;
	private long validatedRevision = -1;
	private ComputerBlockDefinition unavailable, locked;
	private int unavailableIndex = -1;
	private boolean validDraft = true;
	private String extraCount = "";
	private ScratchCanvas canvas;
	private float panelScale = 1;
	private ScrollInput scaleScroll;
	private Label scaleLabel;
	private boolean scrollingScale;
	private ResizeDrag resizeDrag;
	private ScrollbarDrag scrollbarDrag;
	private Rect panelArea, titleVillager, paletteArea, workspaceArea, canvasArea, consoleArea, consoleBody, inventoryArea, resizeGrip;
	private PanelButton[] tabs;
	private Rect categoryArea;
	private int categoryColumns, firstCategoryRow;
	private final PanelButton[] consoleTabs;
	private PanelButton help, styleToggle, scaleToggle, inventoryToggle, independent, merge, run, stop, save, reset, reload;
	private final PanelButton[] styleButtons = new PanelButton[ComputerPanelStyle.values().length];
	private boolean showPanelStyles;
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

	protected ScratchEditorScreen(ComputerProgramMenu menu, Inventory inventory, Component title,
		ComputerCatalog catalog, ItemStack preview, @Nullable Inspector inspector) {
		super(menu, inventory, title);
		this.catalog = catalog;
		this.inspector = inspector;
		category = catalog.categories().getFirst();
		consoleTabs = new PanelButton[inspector == null ? ScratchTerminal.Mode.values().length : inspector.tabs().size()];
		ProgramState programs = menu.programState();
		computerPreview = GuiGameElement.of(preview).scale(PREVIEW_SCALE);
		draft = new ScratchDraft(programs.saved(), catalog);
		draft.setCapacity(programs.capacity());
		draftBaseRevision = programs.revision();
		libraries = programs.libraries();
	}

	protected abstract void send(Action action, long revision, long catalogRevision, Optional<ComputerProgram> program);

	protected ComputerCatalog currentCatalog() { return ComputerCatalog.client(); }
	protected boolean allowed(ComputerProgram program) { return true; }
	protected int clipboardNodeLimit() { return ComputerProgram.MAX_TREE_NODES; }
	protected Component invalidDraft() { return text("edit_rejected"); }
	protected Component rejection() { return invalidDraft(); }
	protected String extraCount(ComputerProgram program) { return ""; }

	@Override
	protected void init() {
		nameDropdown = null;
		clearCanvasSelection();
		if (input != null)
			finishInput();
		super.init();
		resizeDrag = null;
		scrollbarDrag = null;
		scrollingScale = false;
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
		}

		for (int i = 0; i < consoleTabs.length; i++) {
			if (inspector != null) {
				int index = i;
				consoleTabs[i] = addRenderableWidget(PanelButton.consoleTab(CONSOLE_TAB_WIDTH, CONSOLE_TAB_HEIGHT,
					inspector.tabs().get(i), null, null, () -> selectPage(index)));
				consoleTabs[i].selected = page == i;
			} else {
				ScratchTerminal.Mode mode = ScratchTerminal.Mode.values()[i];
				consoleTabs[i] = addRenderableWidget(PanelButton.consoleTab(CONSOLE_TAB_WIDTH, CONSOLE_TAB_HEIGHT,
					mode.title(), mode.shortTitle(), mode.icon(), () -> selectConsole(mode)));
				consoleTabs[i].selected = mode == terminal.mode();
			}
		}
		reload = iconButton("reload_program", AllIcons.I_REFRESH, this::reloadProgram);
		reload.setTooltip(Tooltip.create(text("reload_program_tooltip")));
		sizePanel(availableWidth() + sessionWidthAdjustment, availableHeight() + sessionHeightAdjustment);
	}

	private void initToolbar() {
		help = iconButton("help_title", ScratchPanelArt.HELP_ICON, () -> {});
		help.setTooltip(Tooltip.create(inspector != null ? inspector.help() : text("help_title").append("\n").append(text("help").withStyle(ChatFormatting.GRAY))));
		styleToggle = iconButton("panel_style", AllIcons.I_PLACEMENT_SETTINGS, this::togglePanelStyles);
		for (ComputerPanelStyle style : ComputerPanelStyle.values()) {
			Theme theme = Theme.forStyle(style);
			PanelButton button = iconButton("panel_style." + theme.name().toLowerCase(Locale.ROOT), theme,
				() -> selectPanelStyle(style));
			button.visible = showPanelStyles;
			styleButtons[style.ordinal()] = button;
		}
		scaleToggle = iconButton("gui_scale", ScratchPanelArt.GUI_SCALE_ICON, () -> scaleToggle.selected = !scaleToggle.selected);
		initScaleInput();
		inventoryToggle = iconButton("inventory", AllIcons.I_TOOLBOX, this::toggleInventory);
		updateInventoryToggle();
		independent = mergeButton(false, AllIcons.I_FX_BLEND_OFF);
		merge = mergeButton(true, AllIcons.I_FX_BLEND);
		run = iconButton("run", AllIcons.I_PLAY, this::runProgram);
		stop = iconButton("stop", AllIcons.I_STOP, this::stopProgram);
		if (inspector != null)
			inventoryToggle.visible = independent.visible = merge.visible = run.visible = stop.visible = false;
		save = iconButton("save", AllIcons.I_CONFIRM, this::saveProgram);
		reset = iconButton("reset_view", AllIcons.I_TARGET, this::resetView);
		reset.canvasOverlay = true;
	}

	private void initScaleInput() {
		int max = minecraft.getWindow().calculateScale(Options.AUTO_GUI_SCALE, minecraft.isEnforceUnicode());
		List<Component> scales = new ArrayList<>();
		scales.add(Component.translatable("options.guiScale.auto"));
		for (int i = 1; i <= max; i++)
			scales.add(Component.literal(Integer.toString(i)));
		// Match AllayPortScreen's selector, but render and route its input in scaled panel coordinates.
		scaleLabel = new Label(0, 0, Component.empty()).withShadow();
		scaleScroll = new SelectionScrollInput(0, 0, 53, 16)
			.forOptions(scales)
			.titled(null)
			.writingTo(scaleLabel)
			.setState(CBConfigs.CLIENT.computerGuiScale.get())
			.calling(this::setEditorGuiScale);
	}

	private void togglePanelStyles() {
		showPanelStyles = !showPanelStyles;
		for (PanelButton button : styleButtons)
			button.visible = showPanelStyles;
		layoutStyleControls();
	}

	private void setEditorGuiScale(int scale) {
		var preference = CBConfigs.CLIENT.computerGuiScale;
		if (preference.get() == scale)
			return;
		preference.set(scale);
		preference.save();
		hoveredSlot = null;
		sizePanel(imageWidth, imageHeight);
	}

	private static void selectPanelStyle(ComputerPanelStyle style) {
		var preference = CBConfigs.CLIENT.computerPanelStyle;
		if (preference.get() == style)
			return;
		preference.set(style);
		preference.save();
	}

	private void toggleInventory() {
		if (inspector != null || inventoryPick != null || drag != null)
			return;
		menu.toggleInventory();
		hoveredSlot = null;
		updateInventoryToggle();
		layoutAreas();
	}

	private void updateInventoryToggle() {
		inventoryToggle.selected = menu.inventoryVisible();
		Component action = text(menu.inventoryVisible() ? "hide_inventory" : "show_inventory");
		inventoryToggle.setMessage(action);
		inventoryToggle.setTooltip(Tooltip.create(action));
	}

	private PanelButton mergeButton(boolean enabled, AllIcons icon) {
		String key = enabled ? "merge_on" : "merge_off";
		PanelButton button = iconButton(key, icon, () -> setMerge(enabled));
		button.setTooltip(Tooltip.create(text(key).append("\n").append(text(key + "_help").withStyle(ChatFormatting.GRAY))));
		return button;
	}

	private PanelButton iconButton(String key, ScreenElement icon, Runnable action) {
		PanelButton button = addRenderableWidget(new PanelButton(BUTTON_SIZE, text(key), icon, action));
		button.setTooltip(Tooltip.create(button.getMessage()));
		return button;
	}

	private int availableWidth() {
		return Math.max(1, width - 2 * JEI_WIDTH);
	}

	private int availableHeight() {
		return Math.max(1, height - 2 * SCREEN_MARGIN);
	}

	private void sizePanel(int requestedWidth, int requestedHeight) {
		int maxWidth = Math.max(1, width - 2 * SCREEN_MARGIN);
		int nativeWidth = availableWidth();
		int nativeHeight = availableHeight();
		// Preserve equal margins when the screen is odd-sized, even at the drag limits.
		imageWidth = Math.clamp(requestedWidth, Math.min(MIN_PANEL_WIDTH + (width & 1), nativeWidth), maxWidth);
		imageHeight = Math.clamp(requestedHeight, Math.min(MIN_PANEL_HEIGHT + (height & 1), nativeHeight), nativeHeight);
		panelScale = fitPanelScale();
		leftPos = (width - imageWidth) / 2;
		topPos = (height - imageHeight) / 2;
		panelArea = new Rect(leftPos, topPos, Math.round(imageWidth / panelScale), Math.round(imageHeight / panelScale));
		layoutComputerPreview();
		layoutAreas();
	}

	private void layoutComputerPreview() {
		// JEI's bookmark and history buttons stay on the bottom row even with extra areas.
		int x = leftPos - PREVIEW_SIZE;
		int y = Math.min(topPos + imageHeight, height - SCREEN_MARGIN - JEI_BUTTON_SIZE) - PREVIEW_SIZE;
		if (x < SCREEN_MARGIN || y < topPos) {
			extraAreas = List.of();
			return;
		}
		computerPreview.at(x, y, -200);
		extraAreas = List.of(new Rect2i(x, y, PREVIEW_SIZE, PREVIEW_SIZE));
	}

	public List<Rect2i> getExtraAreas() {
		return extraAreas;
	}

	private float fitPanelScale() {
		var window = minecraft.getWindow();
		int setting = scaleScroll.getState();
		// Screen coordinates already use the player's current GUI scale, including vanilla Auto.
		float relativeScale = setting == Options.AUTO_GUI_SCALE ? 1f
			: (float) (window.calculateScale(setting, minecraft.isEnforceUnicode()) / window.getGuiScale());
		float layoutFit = Math.min(imageWidth / (float) MIN_LAYOUT_WIDTH, imageHeight / (float) MIN_LAYOUT_HEIGHT);
		return Math.min(layoutFit, relativeScale);
	}

	private static int minSidebarWidth(int columns) {
		return columns * (CATEGORY_TAB_WIDTH + CATEGORY_GAP) - CATEGORY_GAP;
	}

	private int sidebarWidth() {
		int available = panelArea.width() - 2 * PANEL_PADDING - PANE_GAP - MIN_WORKSPACE_WIDTH;
		int preferred = Math.clamp(panelArea.width() / 3, minSidebarWidth(WIDE_CATEGORY_COLUMNS), MAX_SIDEBAR_WIDTH);
		return Math.min(available, preferred);
	}

	private int categoryRows() {
		return Math.ceilDiv(tabs.length, categoryColumns);
	}

	private void layoutAreas() {
		int left = leftPos + PANEL_PADDING;
		int right = panelArea.right() - PANEL_PADDING;
		int sidebarWidth = sidebarWidth();
		int previousColumns = categoryColumns;
		categoryColumns = sidebarWidth < minSidebarWidth(WIDE_CATEGORY_COLUMNS) ? NARROW_CATEGORY_COLUMNS : WIDE_CATEGORY_COLUMNS;
		// Center the nose over the sidebar and align the first visible row with the panel top.
		titleVillager = new Rect(left + sidebarWidth / 2 - 13, topPos - VILLAGER_TOP_PADDING, 37, 25);
		int bodyY = titleVillager.bottom() + CATEGORY_GAP;
		int workspaceX = left + sidebarWidth + PANE_GAP;
		int toolbarY = panelArea.bottom() - TOOLBAR_HEIGHT;
		resizeGrip = new Rect(panelArea.right() - RESIZE_GRIP_SIZE, panelArea.bottom() - RESIZE_GRIP_SIZE,
			RESIZE_GRIP_SIZE, RESIZE_GRIP_SIZE);
		int workspaceBottom = layoutLowerPanels(workspaceX, right, toolbarY);
		layoutInventorySlots();
		workspaceArea = new Rect(workspaceX, bodyY, right - workspaceX, workspaceBottom - bodyY);
		canvasArea = new Rect(workspaceX + 2, bodyY + 2 + WORKSPACE_HEADER_HEIGHT, workspaceArea.width() - 4,
			workspaceArea.height() - WORKSPACE_HEADER_HEIGHT - 4);
		int paletteBottom = toolbarY - PANE_GAP;
		int available = paletteBottom - bodyY - CATEGORY_PALETTE_GAP;
		// Reserve at least one usable block row, and more on taller panels.
		int maxRows = (available - Math.max(MIN_PALETTE_HEIGHT, available / 4)) / CATEGORY_ROW_HEIGHT;
		int visibleRows = Math.min(categoryRows(), Math.max(1, maxRows));
		categoryArea = new Rect(left, bodyY, sidebarWidth + PANE_GAP, visibleRows * CATEGORY_ROW_HEIGHT);
		int selectedRow = catalog.categories().indexOf(category) / categoryColumns;
		layoutCategoryTabs(Math.clamp(firstCategoryRow, selectedRow - visibleRows + 1, selectedRow));

		int paletteY = categoryArea.bottom() + CATEGORY_PALETTE_GAP;
		boolean relayoutRows = paletteArea == null || previousColumns != categoryColumns;
		paletteArea = new Rect(left + 2, paletteY + 2, sidebarWidth - 4, paletteBottom - paletteY - 4);
		if (relayoutRows)
			rebuildPalette();
		else
			layoutPaletteViewport();

		reload.visible = canReload();
		placeButton(reload, consoleArea.right() - 4 - BUTTON_SIZE, consoleArea.y() + 2);
		layoutConsoleTabs();
		placeButton(reset, canvasArea.right() - BUTTON_SIZE - 4, canvasArea.bottom() - BUTTON_SIZE - 4);
		int y = toolbarY + (TOOLBAR_HEIGHT - BUTTON_SIZE) / 2;
		placeButton(help, left, y);
		placeButton(styleToggle, left + ACTION_STEP, y);
		layoutStyleControls();
		placeButton(inventoryToggle, inventoryArea.x() + INVENTORY_ARROW_CENTER - BUTTON_SIZE / 2, y);
		placeButton(save, panelArea.right() - CONFIRM_RIGHT_MARGIN - BUTTON_SIZE, y);
		placeButton(stop, save.panelBounds.x() - ACTION_STEP, y);
		placeButton(run, stop.panelBounds.x() - ACTION_STEP, y);
		// Create's filter footer leaves five pixels before the divider and four after it.
		placeButton(merge, dividerX() - 5 - BUTTON_SIZE, y);
		placeButton(independent, merge.panelBounds.x() - BUTTON_SIZE, y);
	}

	private void layoutStyleControls() {
		int y = styleToggle.panelBounds.y();
		int lastX = styleToggle.panelBounds.x();
		if (showPanelStyles) {
			int optionsX = lastX + OPTIONS_OFFSET;
			for (int i = 0; i < styleButtons.length; i++) {
				lastX = optionsX + i * BUTTON_SIZE;
				placeButton(styleButtons[i], lastX, y);
			}
		}
		placeButton(scaleToggle, lastX + ACTION_STEP, y);
		int x = scaleToggle.panelBounds.x() + OPTIONS_OFFSET;
		scaleScroll.setPosition(x, y - 1);
		scaleLabel.setPosition(x + 4, y + 5);
	}

	private void layoutConsoleTabs() {
		int cx = consoleArea.x() + 5;
		int available = consoleArea.width() - CONSOLE_CONTROLS_WIDTH - (reload.visible ? BUTTON_SIZE + 2 : 0);
		int tabWidth = Math.clamp(available / consoleTabs.length, ScratchPanelArt.CONSOLE_ICON_SIZE + 4,
			inspector == null ? CONSOLE_TAB_WIDTH : 74);
		for (PanelButton tab : consoleTabs) {
			placeButton(tab, cx, consoleArea.y() + CONSOLE_HEADER_HEIGHT - CONSOLE_TAB_HEIGHT, tabWidth);
			syncOverflowTooltip(tab);
			cx += tabWidth;
		}
	}

	private int layoutLowerPanels(int consoleX, int right, int toolbarY) {
		int y = toolbarY - PANE_GAP - CONSOLE_HEIGHT;
		// Keep the arrow and its button anchored even when the terminal takes the full row.
		inventoryArea = new Rect(right - INVENTORY_WIDTH, y, INVENTORY_WIDTH, AllGuiTextures.PLAYER_INVENTORY.getHeight());
		int consoleRight = menu.inventoryVisible() ? inventoryArea.x() - PANE_GAP : right;
		consoleArea = new Rect(consoleX, y, consoleRight - consoleX, CONSOLE_HEIGHT);
		consoleBody = new Rect(consoleX, y + CONSOLE_HEADER_HEIGHT, consoleArea.width(),
			CONSOLE_HEIGHT - CONSOLE_HEADER_HEIGHT).inflate(-ScratchPanelArt.CONSOLE_BORDER);
		return y - PANE_GAP;
	}

	private int dividerX() {
		return (inspector == null ? run : save).panelBounds.x() - DIVIDER_GAP - 2;
	}

	private boolean overResizeGrip(double screenX, double screenY) {
		// Reserve the button's whole hitbox, including when saving is disabled.
		return screenBounds(resizeGrip).contains(screenX, screenY)
			&& !save.getRectangle().containsPoint((int) screenX, (int) screenY);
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
		button.setScreenBounds(bounds, panelArea, panelScale);
	}

	private void resetView() {
		viewport.reset();
	}

	private void layoutCategoryTabs(int firstRow) {
		int visibleRows = categoryArea.height() / CATEGORY_ROW_HEIGHT;
		firstCategoryRow = Math.clamp(firstRow, 0, categoryRows() - visibleRows);
		int span = categoryArea.width() - PANE_GAP + CATEGORY_GAP;
		for (int i = 0; i < tabs.length; i++) {
			int row = i / categoryColumns - firstCategoryRow;
			tabs[i].visible = row >= 0 && row < visibleRows;
			if (!tabs[i].visible)
				continue;
			int column = i % categoryColumns;
			int start = column * span / categoryColumns;
			int width = (column + 1) * span / categoryColumns - start - CATEGORY_GAP;
			placeButton(tabs[i], categoryArea.x() + start, categoryArea.y() + row * CATEGORY_ROW_HEIGHT, width);
			syncOverflowTooltip(tabs[i]);
		}
	}

	private void select(Category option) {
		category = option;
		paletteScrollX = paletteScrollY = 0;
		rebuildPalette();
		for (int i = 0; i < tabs.length; i++)
			tabs[i].selected = catalog.categories().get(i) == option;
	}

	private void selectPage(int index) {
		page = index;
		for (int i = 0; i < consoleTabs.length; i++)
			consoleTabs[i].selected = i == index;
	}

	private void selectConsole(ScratchTerminal.Mode mode) {
		terminal.select(mode);
		ScratchTerminal.Mode[] modes = ScratchTerminal.Mode.values();
		for (int i = 0; i < consoleTabs.length; i++)
			consoleTabs[i].selected = modes[i] == mode;
	}

	private void rebuildPalette() {
		paletteRevision = draft.revision();
		List<PaletteRow> rows = new ArrayList<>();
		int y = PALETTE_PADDING;
		for (var section : category.sections()) {
			if (section.name() != null)
				y = addPaletteRow(rows, paletteHeading(section.name(), y));
			y = addPaletteData(rows, y, section.literals());
			for (var block : section.blocks()) {
				var mode = paletteModes.getOrDefault(block.id(), block);
				y = addPaletteRow(rows, paletteEntry(Tile.create(mode, catalog), y));
			}
			if (!category.id().equals(CUSTOM_CATEGORY))
				continue;
			// Keep the full set of variable controls together above the named shortcuts.
			for (var block : section.blocks()) {
				var mode = paletteModes.getOrDefault(block.id(), block);
				List<Tile> shortcuts = draft.namedTiles(mode);
				if (shortcuts.isEmpty())
					continue;
				y = addPaletteRow(rows, paletteHeading(text("defined." + mode.op().key()), y));
				for (Tile shortcut : shortcuts)
					y = addPaletteRow(rows, paletteEntry(shortcut, y));
			}
		}
		paletteRows = List.copyOf(rows);
		paletteContentWidth = rows.stream().mapToInt(PaletteRow::width).max().orElse(0);
		paletteContentHeight = y + PALETTE_PADDING;
		layoutPaletteViewport();
	}

	private void layoutPaletteViewport() {
		int width = paletteArea.width() - PALETTE_PADDING - PALETTE_SCROLLBAR_GUTTER;
		int bottom = paletteContentWidth > width ? PALETTE_SCROLLBAR_GUTTER : 0;
		paletteViewport = new Rect(paletteArea.x() + PALETTE_PADDING, paletteArea.y(), width, paletteArea.height() - bottom);
		paletteScrollX = Math.min(paletteScrollX, paletteLimitX());
		paletteScrollY = Math.min(paletteScrollY, paletteLimitY());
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

	private PaletteHeading paletteHeading(Component title, int y) {
		return new PaletteHeading(y, font.lineHeight + 4, font.width(title) + 2, title);
	}

	private PaletteEntry paletteEntry(Element element, int y) {
		boolean enabled = !(element instanceof Tile tile) || libraries.allows(tile.definition);
		Preview dragPreview = canvas.preview(element, !enabled, false);
		Preview preview = element instanceof Datum datum && (datum.type == DataType.ITEM || datum.type == DataType.ITEM_TAG)
			? canvas.previewItem(datum, text("data." + datum.type.key()).getString())
			: canvas.preview(element, !enabled, true);
		float scale = categoryColumns == NARROW_CATEGORY_COLUMNS ? NARROW_PALETTE_SCALE : 1;
		return new PaletteEntry(element.snapshot(), preview, dragPreview, enabled, y, scale);
	}

	private ComputerBlockDefinition unavailableBlock() {
		if (!Objects.equals(validatedLibraries, libraries) || validatedRevision != draft.revision()) {
			validatedLibraries = libraries;
			validatedRevision = draft.revision();
			ComputerProgram program = draft.snapshot();
			validDraft = allowed(program);
			extraCount = extraCount(program);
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

	private void setMerge(boolean enabled) {
		if (inspector != null || pendingAction != null || drag != null || menu.programState().mergeEnabled() == enabled)
			return;
		pendingAction = enabled ? Action.ENABLE_MERGE : Action.DISABLE_MERGE;
		send(pendingAction, draftBaseRevision, catalog.revision(), Optional.empty());
	}

	private void saveProgram() {
		submitProgram(Action.SAVE);
	}

	private void runProgram() {
		submitProgram(Action.RUN);
	}

	private boolean checkBeforeRun() {
		statusFlash = null;
		if (draft.checkBeforeRun(libraries))
			return true;
		selectConsole(ScratchTerminal.Mode.OUTPUT);
		locateProblemBlock(0);
		return false;
	}

	private void submitProgram(Action action) {
		if ((inspector != null && action != Action.SAVE) || pendingAction != null || hasConflict() || drag != null)
			return;
		if (input != null)
			finishInput();
		if (draft.overLimit()) {
			closeRequested = false;
			flashStatus(text("block_limit"), 0xffff8983);
			return;
		}
		if (action == Action.SAVE && lockedBlock() != null) {
			closeRequested = false;
			flashStatus(libraryRequired(locked), 0xffff8983);
			return;
		}
		if (action == Action.RUN && !checkBeforeRun())
			return;
		ComputerProgram program = draft.snapshot();
		if (!allowed(program)) {
			boolean close = closeRequested;
			closeRequested = false;
			if (close) confirmDiscard(invalidDraft());
			else flashStatus(invalidDraft(), 0xffff8983);
			return;
		}
		pendingAction = action;
		submittedDraftRevision = editRevision();
		send(action, draftBaseRevision, catalog.revision(), Optional.of(program));
	}

	private void stopProgram() {
		if (inspector == null) send(Action.STOP, draftBaseRevision, catalog.revision(), Optional.empty());
	}

	private boolean hasConflict() {
		return draftBaseRevision != menu.programState().revision();
	}

	private boolean hasChanges() {
		return draft.isDirty() || inspector != null && inspector.isDirty();
	}

	/** Both counters increase monotonically. A change to either invalidates a prior rejection. */
	private long editRevision() {
		return draft.revision() + (inspector == null ? 0 : inspector.revision());
	}

	private boolean canReload() {
		return hasConflict() || ((draft.overLimit() || unavailableBlock() != null || !validDraft) && hasChanges());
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
		if (inspector != null) inspector.reload();
		draftBaseRevision = programs.revision();
		rejectionReason = null;
		statusFlash = null;
		resetView();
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
		if (selected.contains(target) || owner != null && selected.stream().anyMatch(element -> element.contains(owner)))
			return selected;
		selected.clear();
		return target == null ? selected : Set.of(target);
	}

	@Nullable
	private ComputerProgram readClipboardSelection() {
		return ComputerProgramJson.fromJson(minecraft.keyboardHandler.getClipboard(), catalog, clipboardNodeLimit())
			.filter(this::allowed)
			.filter(program -> program.firstUnavailableBlock(libraries, true) == null)
			.flatMap(program -> {
				ScratchDraft source = new ScratchDraft(program, catalog);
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
		if (!canvasArea.contains(panelX, panelY) || reset.isMouseOver(screenX, screenY))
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

	/** Presets use the same measured declaration positions, undo, selection and limits as a paste. */
	private void insertTemplate(ComputerProgram template) {
		ScratchDraft source = new ScratchDraft(template, catalog);
		var blocks = source.selectionProgram(canvas.layout(source, null).roots()).orElse(null);
		if (blocks == null || !allowed(blocks) || !draft.canPasteSelection(blocks)) {
			flashStatus(text("block_limit"), 0xffff8983);
			return;
		}
		ScratchCanvas.Layout layout = canvas.layout(draft, null);
		int x = (int) worldX(canvasArea.x() + 14);
		int y = Math.max((int) worldY(canvasArea.y() + 14), layout.contentBottom() + EJECTED_BLOCK_GAP * 2);
		pasteBlocks(layout, blocks, x, y);
		viewport.pan(14 - viewport.screenX(x), 14 - viewport.screenY(y));
		selectPage(0);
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
		scaleScroll.tick();
		if (catalog != currentCatalog()) {
			if (input != null)
				finishInput();
			catalog = currentCatalog();
			var selectedId = category.id();
			category = catalog.categories().stream().filter(entry -> entry.id().equals(selectedId))
				.findFirst().orElse(catalog.categories().getFirst());
			paletteModes.clear();
			draft.rebind(catalog);
			validatedRevision = -1;
			rejectionReason = null;
			rebuildWidgets();
		}
		if (!draft.capacity().equals(menu.programState().capacity())) {
			draft.setCapacity(menu.programState().capacity());
			contextActions = null;
			rejectionReason = null;
		}
		if (!libraries.equals(menu.programState().libraries())) {
			libraries = menu.programState().libraries();
			draft.clearRunIssues();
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
			&& nameDropdown == null && contextActions == null && !hasChanges())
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
			if (action == Action.RUN && editRevision() == submittedDraftRevision
				&& (response.result() == EditResult.INVALID_PLACEMENT || response.result() == EditResult.LIBRARY_LOCKED)
				&& !checkBeforeRun())
				return;
			Component reason = switch (response.result()) {
				case CONFLICT -> text("edit_conflict");
				case BLOCK_LIMIT -> text("block_limit");
				case LIBRARY_LOCKED -> libraryRequired(unavailableBlock());
				case STOCK_LINK_REQUIRED -> text("stock_link_required");
				case INCOMPLETE -> text("fill_inputs");
				default -> rejection();
			};
			if (action == Action.SAVE) {
				rejectedRevision = submittedDraftRevision;
				rejectionReason = reason;
			}
			if (close && action == Action.SAVE && editRevision() == submittedDraftRevision)
				confirmDiscard(reason);
			else if (close)
				onClose();
			else
				flashStatus(reason, 0xffff8983);
			return;
		}
		rejectionReason = null;
		ComputerProgram saved = response.state().saved();
		if (editRevision() == submittedDraftRevision && !draft.snapshot().equals(saved)) {
			if (input != null)
				finishInput();
			if (editRevision() == submittedDraftRevision) {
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
		} else if (!hasChanges()) {
			closeEditor();
		} else if (hasConflict()) {
			confirmDiscard(text("edit_conflict"));
		} else if (draft.overLimit()) {
			confirmDiscard(text("block_limit"));
		} else if (lockedBlock() != null) {
			confirmDiscard(libraryRequired(lockedBlock()));
		} else if (rejectedRevision == editRevision() && rejectionReason != null) {
			confirmDiscard(rejectionReason);
		} else {
			closeRequested = true;
			submitProgram(Action.SAVE);
		}
	}

	private void closeEditor() {
		// A local preview owns no live container. Closing it must not close the player's menu.
		if (inspector != null) minecraft.setScreen(null);
		else super.onClose();
	}

	private void confirmDiscard(Component reason) {
		minecraft.setScreen(new ConfirmScreen(discard -> {
			if (minecraft.player == null || (inspector == null && minecraft.player.containerMenu != menu))
				minecraft.setScreen(null);
			else if (discard)
				closeEditor();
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
		if (category.id().equals(CUSTOM_CATEGORY) && paletteRevision != draft.revision())
			rebuildPalette();
		boolean canSubmit = drag == null && pendingAction == null && !hasConflict() && !draft.overLimit()
			&& (inspector != null || catalog.revision() == menu.programState().catalogRevision());
		boolean running = menu.snapshot().status() == Status.RUNNING;
		// Even with live placement errors, Run can collect the rest of the diagnostics.
		run.active = canSubmit;
		run.selected = running;
		save.active = canSubmit && lockedBlock() == null && validDraft;
		if (showPanelStyles) {
			int current = CBConfigs.CLIENT.computerPanelStyle.get().ordinal();
			for (int i = 0; i < styleButtons.length; i++)
				styleButtons[i].selected = i == current;
		}
		merge.selected = menu.programState().mergeEnabled();
		independent.selected = !merge.selected;
		independent.active = merge.active = pendingAction == null && drag == null;
		stop.active = (pendingAction == null || !pendingAction.changesMerge()) && (running
			|| menu.snapshot().channels().stream().anyMatch(channel -> channel.output() > 0));
		boolean showReload = canReload();
		if (reload.visible != showReload) {
			reload.visible = showReload;
			layoutConsoleTabs();
		}
		reload.active = pendingAction == null;
		hoveredPalettePreview = null;
		// Container events and screen widgets use the original screen pose and mouse coordinates.
		super.render(graphics, mouseX, mouseY, partialTick);
		int panelX = (int) Math.floor(panelCoordinate(mouseX, leftPos));
		int panelY = (int) Math.floor(panelCoordinate(mouseY, topPos));
		pushPanelPose(graphics);
		// Repeat the same preview above the canvas and slots, outside the palette scissor.
		if (hoveredPalettePreview != null) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 250);
			hoveredPalettePreview.render(graphics);
			graphics.pose().popPose();
		}
		if (drag != null && drag.moved) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 250);
			float scale = (float) viewport.scale();
			double left = drag.left(drag.mouseX, scale), top = drag.top(drag.mouseY, scale);
			if (drag.selection != null) {
				graphics.pose().translate(left, top, 0);
				graphics.pose().scale(scale, scale, 1);
				int visibleX = (int) Math.floor((panelCoordinate(0, leftPos) - left) / scale);
				int visibleY = (int) Math.floor((panelCoordinate(0, topPos) - top) / scale);
				drag.selection.preview().render(graphics, new Rect(visibleX, visibleY,
					(int) Math.ceil(width / panelScale / scale) + 2, (int) Math.ceil(height / panelScale / scale) + 2));
			} else {
				drag.preview.render(graphics, left, top, scale);
			}
			graphics.pose().popPose();
		}
		if (inventoryPick != null && (hoveredSlot == null || hoveredSlot.index != inventoryPick.index())) {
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
		if (inventoryPick == null && drag == null && nameDropdown == null && contextActions == null && scrollbarDrag == null)
			renderTooltip(graphics, mouseX, mouseY);
	}

	@Override
	protected void renderBg(GuiGraphics graphics, float partialTick, int screenX, int screenY) {
		if (!extraAreas.isEmpty())
			computerPreview.render(graphics);
		int mouseX = (int) Math.floor(panelCoordinate(screenX, leftPos));
		int mouseY = (int) Math.floor(panelCoordinate(screenY, topPos));
		pushPanelPose(graphics);
		ScratchPanelArt.background(graphics, panelArea, titleVillager, paletteArea.inflate(2), workspaceArea, consoleArea, consoleTabs);
		categoryScrollbar().render(graphics, mouseX, mouseY);
		if (scaleToggle.selected)
			drawScaleField(graphics, mouseX, mouseY, partialTick);
		graphics.blit(AllGuiTextures.FILTER.location, dividerX(), panelArea.bottom() - TOOLBAR_HEIGHT + 2,
			175, 71, 2, TOOLBAR_HEIGHT - 4);
		boolean overGrip = overResizeGrip(screenX, screenY);
		ScratchPanelArt.resizeGrip(graphics, resizeGrip, overGrip || resizeDrag != null);
		if (overGrip && resizeDrag == null)
			setTooltipForNextRenderPass(text("resize"));
		int titleLeft = titleVillager.right() + PANEL_PADDING;
		String heading = canvas.shorten(title.getString() + (hasChanges() ? " *" : ""),
			panelArea.right() - PANEL_PADDING - titleLeft);
		int titleX = Math.max(titleLeft, leftPos + (panelArea.width() - font.width(heading)) / 2);
		graphics.drawString(font, heading, titleX, topPos + TITLE_TOP + (TITLE_HEIGHT - font.lineHeight) / 2,
			ScratchPanelArt.LABEL_COLOR, false);

		drawPalette(graphics, mouseX, mouseY);
		drawWorkspaceHeader(graphics);
		drawCanvas(graphics, mouseX, mouseY);
		drawConsole(graphics, mouseX, mouseY);
		if (menu.inventoryVisible())
			drawInventory(graphics, mouseX, mouseY);
		graphics.pose().popPose();
	}

	@Override
	protected void renderLabels(GuiGraphics graphics, int mouseX, int mouseY) {}

	private void drawScaleField(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		// The station's door selector shares its frame with the Allay Port's return-mode selector.
		AllGuiTextures station = AllGuiTextures.STATION;
		graphics.blit(station.location, scaleScroll.getX() - 4, scaleScroll.getY() + 1,
			station.getStartX() + 31, station.getStartY() + 103, 58, 18);
		scaleScroll.render(graphics, mouseX, mouseY, partialTick);
		scaleLabel.render(graphics, mouseX, mouseY, partialTick);
		if (scaleScroll.isMouseOver(mouseX, mouseY) && !scrollingScale && drag == null && inventoryPick == null
			&& contextActions == null && nameDropdown == null && scrollbarDrag == null && resizeDrag == null)
			setTooltipForNextRenderPass(scaleToggle.getMessage());
	}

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
		String count = extraCount + blocks + "/" + draft.blockLimit();
		int countColor = !validDraft || blocks >= draft.blockLimit() ? 0xffff8983
			: blocks >= draft.blockLimit() * 4 / 5 ? 0xffffd17a : 0xffb7b0a3;
		int countX = header.right() - 6 - font.width(count);
		int labelX = header.x() + 6;
		int y = header.y() + (header.height() - font.lineHeight) / 2;
		String label = canvas.shorten(text("program_root").getString(), countX - labelX - 6);
		graphics.drawString(font, label, labelX, y, ScratchPanelArt.LABEL_COLOR, true);
		graphics.drawString(font, count, countX, y, countColor, false);
	}

	private void drawPalette(GuiGraphics graphics, int mouseX, int mouseY) {
		if (paletteArea.height() == 0)
			return;
		scissor(graphics, paletteViewport);
		boolean canHover = drag == null && inventoryPick == null && scrollbarDrag == null && resizeDrag == null && !scrollingScale
			&& nameDropdown == null && contextActions == null && marqueeStart == null && panButton == -1
			&& paletteViewport.contains(mouseX, mouseY);
		for (PaletteRow item : paletteRows) {
			Rect row = paletteRow(item);
			if (!row.intersects(paletteViewport))
				continue;
			switch (item) {
				case PaletteHeading heading -> {
					graphics.drawString(font, heading.title(), row.x() + 1, row.y() + 2, ScratchPanelArt.LABEL_COLOR, false);
					if (canHover && row.contains(mouseX, mouseY)
						&& (row.x() < paletteViewport.x() || row.right() > paletteViewport.right()))
						setTooltipForNextRenderPass(heading.title());
				}
				case PaletteEntry entry -> {
					PalettePreview placement = entry.place(row);
					if (canHover && row.contains(mouseX, mouseY)) {
						hoveredPalettePreview = foregroundPreview(placement, row);
						if (entry.enabled())
							ScratchPanelArt.fill(graphics, row, 0xff4b3c2d);
						else if (entry.template() instanceof Block block)
							setTooltipForNextRenderPass(paletteTooltip(requiredLibrary(block.definition())));
					}
					placement.render(graphics);
				}
			}
		}
		graphics.disableScissor();
		paletteScrollbar().renderOnPalette(graphics, mouseX, mouseY);
		paletteHorizontalScrollbar().renderOnPalette(graphics, mouseX, mouseY);
	}

	private PalettePreview foregroundPreview(PalettePreview placement, Rect row) {
		// A custom call can exceed the screen itself. Manual horizontal scrolling keeps its controls at full size.
		double available = panelCoordinate(width - SCREEN_MARGIN, leftPos) - placement.x();
		Rect bounds = placement.preview().bounds();
		if (paletteScrollX > 0 || bounds.width() * placement.scale() <= available)
			return placement;
		float fit = (float) (available / bounds.width());
		return new PalettePreview(placement.preview(), placement.x(), row.centeredY((int) Math.ceil(bounds.height() * fit)), fit);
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
		if (drag != null && drag.moved && drag.selection == null)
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
		} else if (drag == null || !drag.moved) {
			Set<Element> highlighted = contextActions == null ? selected : contextActions.selection();
			layout.highlightSelection(layout.selected(highlighted));
		}
		if (inventoryPick != null)
			layout.highlightItemTargets(AllBlocks.STOCK_LINK.isIn(inventoryPick.stack()));
		if (drag != null && drag.target != null)
			layout.highlightInput(drag.target);
		layout.highlightPlacementIssues(draft.placementIssues());
		layout.render(graphics, visible);
		graphics.pose().popPose();
		graphics.disableScissor();
		if (drag == null && scrollbarDrag == null && inventoryPick == null && nameDropdown == null && contextActions == null && marqueeStart == null
			&& input == null && panButton == -1 && canvasArea.contains(mouseX, mouseY) && !reset.panelBounds.contains(mouseX, mouseY)) {
			double x = worldX(mouseX);
			double y = worldY(mouseY);
			Placed placed = layout.blockAt(x, y);
			var field = layout.fieldAt(placed, x, y);
			Problem fieldProblem = field == null ? null : draft.placementIssues().fields().get(field);
			Placed itemSpot = itemSpotAt(layout, mouseX, mouseY);
			if (fieldProblem != null) {
				setTooltipForNextRenderPass(fieldProblem.message(draft.capacity()));
			} else if (itemSpot != null) {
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
				RowControl control = layout.rowControlAt(placed, x, y);
				Drop empty = layout.emptyAt(placed, x, y);
				if (placed != null && placed.element() instanceof Tile tile && draft.placementIssues().problems().containsKey(tile)) {
					setTooltipForNextRenderPass(placementMessage(tile, draft.placementIssues().problems().get(tile)));
				} else if (layout.modeAt(placed, x, y) != null) {
					setTooltipForNextRenderPass(text("mode_help"));
				} else if (control != null && control.tile().op().hasParameters()) {
					setTooltipForNextRenderPass(text(control.row() < 0 ? "add_parameter" : "remove_parameter"));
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

	private Component placementMessage(Tile tile, Problem problem) {
		return problem == Problem.UNAVAILABLE_BLOCK ? libraryRequired(tile.definition)
			: problem.message(draft.capacity());
	}

	private int currentProblemBlockIndex() {
		var target = draft.currentProblem();
		if (target != null)
			return target.block();
		if (unavailableBlock() != null)
			return unavailableIndex;
		return draftMatchesExecution() ? menu.snapshot().problemBlockIndex() : -1;
	}

	private void locateProblemBlock(int direction) {
		draft.stepProblem(direction);
		int index = currentProblemBlockIndex();
		if (index < 0 || canvas == null)
			return;
		ScratchCanvas.Layout layout = canvas.layout(draft, -1, index, null, null);
		var target = draft.currentProblem();
		Rect bounds = layout.problemBounds(target == null ? null : target.field());
		if (bounds == null)
			return;
		double targetX = bounds.x() + bounds.width() / 2.0;
		double targetY = bounds.y() + bounds.height() / 2.0;
		viewport.pan(canvasArea.width() / 2.0 - viewport.screenX(targetX),
			canvasArea.height() / 2.0 - viewport.screenY(targetY));
	}

	private ScratchTerminal.State terminalState() {
		Snapshot snapshot = menu.snapshot();
		ProgramState programs = menu.programState();
		int problemIndex = currentProblemBlockIndex();
		boolean canLocate = problemIndex >= 0 && draft.blockAt(problemIndex) != null;

		Component statusShort;
		Component statusFull;
		int statusColor;
		ScratchTerminal.Banner banner = null;

		if (pendingAction != null) {
			statusShort = statusFull = text("submitting");
			statusColor = 0xff7cd4ff;
		} else if (hasConflict()) {
			statusShort = statusFull = text("edit_conflict");
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, false);
		} else if (draft.currentProblem() != null) {
			Problem problem = draft.currentProblem().problem();
			int count = draft.placementIssues().targets().size();
			statusShort = text("terminal.status.errors", count);
			statusFull = placementMessage(draft.blockAt(problemIndex), problem);
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, canLocate, draft.problemIndex(), count);
		} else if (statusFlash != null) {
			statusShort = statusFull = statusFlash;
			statusColor = statusFlashColor;
			if (statusFlashColor == 0xffff8983 || statusFlashColor == 0xffffd17a)
				banner = new ScratchTerminal.Banner(statusFull, statusFlashColor == 0xffff8983, canLocate);
		} else if (draft.overLimit()) {
			statusShort = text("terminal.status.block_limit");
			statusFull = text("block_limit");
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, false);
		} else if (unavailableBlock() != null) {
			statusShort = text("terminal.status.library_locked");
			statusFull = libraryRequired(unavailableBlock());
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, canLocate);
		} else if (!validDraft) {
			statusShort = text("terminal.status.block_limit");
			statusFull = invalidDraft();
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, false);
		} else if (snapshot.diagnostic() != null && draftMatchesExecution()) {
			Component diag = snapshot.diagnostic().message(programs.capacity());
			statusShort = text("output_error");
			statusFull = text("status." + snapshot.status().name().toLowerCase(Locale.ROOT)).append(" · ").append(diag);
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(diag, true, canLocate);
		} else if (snapshot.status().isError()) {
			statusShort = text("output_error");
			statusFull = text("status." + snapshot.status().name().toLowerCase(Locale.ROOT));
			statusColor = 0xffff8983;
			banner = new ScratchTerminal.Banner(statusFull, true, canLocate);
		} else if (programs.differentPrograms()) {
			statusShort = text("terminal.status.different_programs");
			statusFull = text("different_programs");
			statusColor = 0xffffd17a;
			banner = new ScratchTerminal.Banner(statusFull, false, false);
		} else {
			Status status = snapshot.status();
			if (status == Status.RUNNING && snapshot.holdingOutputs()) {
				statusShort = text("terminal.status.holding");
				statusFull = text("terminal.info.holding_outputs");
			} else if (status == Status.RUNNING && snapshot.activeScripts() == 0 && snapshot.eventListeners() > 0) {
				statusShort = text("terminal.status.listening");
				statusFull = text("terminal.info.listening", snapshot.eventListeners());
			} else {
				statusShort = statusFull = text("status." + status.name().toLowerCase(Locale.ROOT));
			}
			statusColor = status == Status.RUNNING ? 0xff8efc1a : 0xffdce8ff;
		}
		boolean allowTooltips = drag == null && scrollbarDrag == null && inventoryPick == null
			&& nameDropdown == null && contextActions == null;
		return new ScratchTerminal.State(snapshot, programs, catalog, libraries,
			statusShort, statusFull, statusColor, banner, canLocate, allowTooltips);
	}

	private ScreenRectangle inspectorArea() {
		return new ScreenRectangle(consoleBody.x(), consoleBody.y(), consoleBody.width(), consoleBody.height());
	}

	private void drawConsole(GuiGraphics graphics, int mouseX, int mouseY) {
		ScratchTerminal.State state = terminalState();
		ScratchTerminal.Mode[] modes = ScratchTerminal.Mode.values();
		for (int i = 0; i < consoleTabs.length; i++)
			consoleTabs[i].alertColor = inspector == null ? terminal.tabAlertColor(modes[i], state) : 0;
		Rect last = consoleTabs[consoleTabs.length - 1].panelBounds;
		int left = last.right() + 4;
		int right = reload.visible ? reload.panelBounds.x() - 3 : consoleArea.right() - 5;
		terminal.renderHeaderStatus(graphics, font, new Rect(left, last.y(), right - left, last.height()), state, mouseX, mouseY,
			this::setTooltipForNextRenderPass);
		if (inspector != null && state.banner() == null) {
			scissor(graphics, consoleBody);
			inspector.render(graphics, inspectorArea(), page, mouseX, mouseY, draft.snapshot(),
				state.allowTooltips() ? this::setTooltipForNextRenderPass : ignored -> {});
			graphics.disableScissor();
			return;
		}
		terminal.renderBody(graphics, font, consoleBody, state, mouseX, mouseY,
			area -> scissor(graphics, area), graphics::disableScissor,
			this::setTooltipForNextRenderPass, this::locateProblemBlock);
	}

	private void drawInventory(GuiGraphics graphics, int mouseX, int mouseY) {
		AllGuiTextures.PLAYER_INVENTORY.render(graphics, inventoryArea.x(), inventoryArea.y());
		graphics.drawString(font, playerInventoryTitle, inventoryArea.x() + 8, inventoryArea.y() + 6, 0xff404040, false);
		if (inventoryArea.contains(mouseX, mouseY) && mouseY < inventoryArea.y() + GRID_TOP && inventoryPick == null && drag == null)
			setTooltipForNextRenderPass(text("inventory_help"));
	}

	private void layoutInventorySlots() {
		if (inspector != null) return;
		// Container coordinates are relative to the unscaled screen origin, even on a scaled panel.
		inventoryLabelX = screenCoordinate(inventoryArea.x() + 8, leftPos) - leftPos;
		inventoryLabelY = screenCoordinate(inventoryArea.y() + 6, topPos) - topPos;
		for (int i = 0; i < Inventory.INVENTORY_SIZE; i++) {
			Slot slot = menu.getSlot(i);
			slot.x = screenCoordinate(inventoryArea.x() + ComputerProgramMenu.slotX(i), leftPos) - leftPos;
			slot.y = screenCoordinate(inventoryArea.y() + ComputerProgramMenu.slotY(i), topPos) - topPos;
		}
	}

	@Override
	protected void slotClicked(@Nullable Slot slot, int slotId, int button, ClickType type) {
		if (inspector == null) super.slotClicked(slot, slotId, button, type);
	}

	private void pushSlotPose(GuiGraphics graphics, Slot slot) {
		// Keep the fractional origin used by the inventory texture without scaling Slot.x/y twice.
		graphics.pose().pushPose();
		graphics.pose().scale(panelScale, panelScale, 1);
		graphics.pose().translate(inventoryArea.x() - leftPos + ComputerProgramMenu.slotX(slot.index) - slot.x,
			inventoryArea.y() - topPos + ComputerProgramMenu.slotY(slot.index) - slot.y, 0);
	}

	@Override
	protected void renderSlot(GuiGraphics graphics, Slot slot) {
		pushSlotPose(graphics, slot);
		super.renderSlot(graphics, slot);
		graphics.pose().popPose();
	}

	@Override
	protected void renderSlotHighlight(GuiGraphics graphics, Slot slot, int mouseX, int mouseY, float partialTick) {
		pushSlotPose(graphics, slot);
		super.renderSlotHighlight(graphics, slot, mouseX, mouseY, partialTick);
		graphics.pose().popPose();
	}

	@Override
	protected boolean isHovering(int x, int y, int width, int height, double mouseX, double mouseY) {
		if (inspector != null) return false;
		if (panelScale == 1 || width != 16 || height != 16)
			return super.isHovering(x, y, width, height, mouseX, mouseY);
		// The vanilla 16+2 hit box would overlap adjacent cells on a shrunken panel.
		int index = inventoryIndexAt(panelCoordinate(mouseX, leftPos), panelCoordinate(mouseY, topPos));
		return index >= 0 && menu.getSlot(index).x == x && menu.getSlot(index).y == y;
	}

	private int inventoryIndexAt(double x, double y) {
		return inspector == null && menu.inventoryVisible() ? ComputerProgramMenu.inventoryIndexAt(x - inventoryArea.x(), y - inventoryArea.y()) : -1;
	}

	private Scrollbar categoryScrollbar() {
		return new Scrollbar(categoryArea.right() - PANE_GAP, categoryArea.y(), categoryArea.height(),
			categoryArea.height() / CATEGORY_ROW_HEIGHT, categoryRows(), firstCategoryRow);
	}

	private Scrollbar paletteScrollbar() {
		int height = paletteViewport.height() - 4;
		return new Scrollbar(paletteArea.right() - Scrollbar.WIDTH, paletteArea.y() + 2,
			height, paletteViewport.height(), paletteContentHeight, paletteScrollY);
	}

	private HorizontalScrollbar paletteHorizontalScrollbar() {
		int width = paletteViewport.width();
		return new HorizontalScrollbar(paletteViewport.x(), paletteArea.bottom() - Scrollbar.WIDTH,
			width, width, paletteContentWidth, paletteScrollX);
	}

	private record ScrollbarDrag(DoubleConsumer move, boolean horizontal) {
		@Nullable
		static ScrollbarDrag vertical(@Nullable DoubleConsumer move) {
			return move == null ? null : new ScrollbarDrag(move, false);
		}

		void update(double x, double y) {
			move.accept(horizontal ? x : y);
		}
	}

	@Nullable
	private ScrollbarDrag startScrollbarDrag(double x, double y) {
		if (categoryArea.contains(x, y))
			return ScrollbarDrag.vertical(categoryScrollbar().startDrag(x, y, this::layoutCategoryTabs));
		if (paletteArea.contains(x, y)) {
			DoubleConsumer horizontal = paletteHorizontalScrollbar().startDrag(x, y, position -> paletteScrollX = position);
			if (horizontal != null)
				return new ScrollbarDrag(horizontal, true);
			return ScrollbarDrag.vertical(paletteScrollbar().startDrag(x, y, position -> paletteScrollY = position));
		}
		if (consoleBody.contains(x, y)) {
			if (inspector != null && terminalState().banner() == null) {
				DoubleConsumer move = inspector.startDrag(inspectorArea(), page, (int) x, (int) y);
				return move == null ? null : new ScrollbarDrag(move, true);
			}
			return ScrollbarDrag.vertical(terminal.startScrollbarDrag(x, y));
		}
		return null;
	}

	@Override
	public boolean mouseClicked(double screenX, double screenY, int button) {
		scrollingScale = false;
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
				scrollbarDrag = ScrollbarDrag.vertical(nameDropdown.startScrollbarDrag(mouseX, mouseY));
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
		if ((scaleToggle.selected && scaleScroll.isMouseOver(mouseX, mouseY))
			|| (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && scaleToggle.isMouseOver(screenX, screenY))) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT)
				scaleScroll.setState(Options.AUTO_GUI_SCALE).onChanged();
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			scrollbarDrag = startScrollbarDrag(mouseX, mouseY);
			if (scrollbarDrag != null) {
				if (input != null)
					finishInput();
				return true;
			}
		}
		if (getChildAt(screenX, screenY).isPresent()) {
			if (input != null && !inventoryToggle.isMouseOver(screenX, screenY))
				finishInput();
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
		if (overResizeGrip(screenX, screenY)) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
				resizeDrag = new ResizeDrag(screenX, screenY, getXSize(), getYSize());
				return true;
			}
			if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT) {
				sessionWidthAdjustment = 0;
				sessionHeightAdjustment = 0;
				sizePanel(availableWidth(), availableHeight());
				return true;
			}
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && paletteArea.contains(mouseX, mouseY)) {
			if (!paletteViewport.contains(mouseX, mouseY))
				return true;
			for (PaletteRow item : paletteRows) {
				Rect row = paletteRow(item);
				if (!row.contains(mouseX, mouseY))
					continue;
				if (item instanceof PaletteEntry entry && entry.enabled()) {
					selected.clear();
					PalettePreview placement = foregroundPreview(entry.place(row), row);
					Rect modeField = placement.modeAt(mouseX, mouseY);
					if (modeField != null && entry.template() instanceof Block block) {
						openModeMenu(block.definition(), modeField, placement.scale(), mode -> {
							paletteModes.put(mode.id(), mode);
							rebuildPalette();
						});
					} else {
						drag = beginPaletteDrag(entry, placement, mouseX, mouseY);
					}
				}
				break;
			}
			return true;
		}
		if (inspector != null && consoleBody.contains(mouseX, mouseY) && terminalState().banner() == null) {
			inspector.click(inspectorArea(), page, (int) mouseX, (int) mouseY, button, this::insertTemplate);
			return true;
		}
		if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT && consoleArea.contains(mouseX, mouseY)) {
			var state = terminalState();
			if (inspector == null || state.banner() != null)
				terminal.mouseClicked(mouseX, mouseY, state);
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
		MovingSelection moving = layout.movingSelection(selected);
		if (moving != null) {
			drag = new Drag(moving, mouseX, mouseY, x, y);
			return true;
		}
		selected.clear();
		Placed picked = layout.blockAt(x, y);
		if (activateCanvasControl(layout, picked, x, y))
			return true;
		if (picked != null) {
			drag = new Drag(picked.element(), picked, canvas.preview(picked), mouseX, mouseY,
				x - picked.bounds().x(), y - picked.bounds().y());
		} else {
			marqueeStart = new CanvasPosition((int) Math.floor(x), (int) Math.floor(y));
			marquee = null;
		}
		return true;
	}

	private boolean activateCanvasControl(ScratchCanvas.Layout layout, @Nullable Placed picked, double x, double y) {
		NameControl name = layout.nameControlAt(picked, x, y);
		if (name != null) {
			Rect anchor = visibleScreenArea(name.bounds());
			if (anchor != null) {
				InputPoint point = name.point();
				List<String> choices = draft.choices(point, menu.snapshot());
				int selectedChoice = choices.indexOf(point.field().selection());
				List<ScratchNameDropdown.Option> labels = choices.stream().map(key -> point.field().isOrderResult()
					? ScratchNameDropdown.Option.plain(OrderResult.displayName(key).getString())
					: ScratchNameDropdown.Option.name(key)).toList();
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
			} else if (control.tile().op().hasParameters()) {
				draft.editParameters(control.tile(), control.row() < 0);
			} else {
				draft.editCollection(control.tile(), control.row());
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
		return false;
	}

	@Override
	public boolean mouseDragged(double screenX, double screenY, int button, double dx, double dy) {
		if (scrollbarDrag != null) {
			if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT)
				scrollbarDrag.update(panelCoordinate(screenX, leftPos), panelCoordinate(screenY, topPos));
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
				scrollbarDrag.update(panelCoordinate(screenX, leftPos), panelCoordinate(screenY, topPos));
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
		drag = null;
		if (!released.moved) {
			Placed clicked = released.source;
			if (released.selection != null) {
				// Defer controls until release so even a drag starting on a socket moves the selection.
				selected.clear();
				ScratchCanvas.Layout layout = canvas.layout(draft, null);
				clicked = layout.blockAt(released.grabX, released.grabY);
				if (activateCanvasControl(layout, clicked, released.grabX, released.grabY))
					return true;
			}
			if (clicked != null && clicked.element() instanceof Datum datum
				&& datum.type != DataType.STOCK_LINK && datum.type != DataType.CHANNEL_NAME)
				edit(clicked, datum);
		} else if (released.selection != null) {
			MovingSelection moving = released.selection;
			if (canvasArea.contains(mouseX, mouseY))
				draft.moveSelection(moving.blocks(), Math.round(worldX(mouseX) - released.grabX),
					Math.round(worldY(mouseY) - released.grabY), moving.declarationPositions());
			else
				deleteBlocks(moving.blocks());
		} else {
			Drop target = released.target;
			if (target != null) {
				if (released.element instanceof Datum item && item.type == DataType.ITEM
					&& target.location() instanceof InputPoint point && point.isNameChoice()) {
					selectItemName(point, item.text);
					return true;
				}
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
					if (coerced != null && draft.canDrop(coerced, released.from(), point, ejection != null)) {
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
		}
		return true;
	}

	private record ResizeDrag(double x, double y, int width, int height) {}

	private void resizeToMouse(double mouseX, double mouseY) {
		// Each edge moves by the same distance from the original grab.
		int requestedWidth = resizeDrag.width() + 2 * (int) Math.round(mouseX - resizeDrag.x());
		int requestedHeight = resizeDrag.height() + 2 * (int) Math.round(mouseY - resizeDrag.y());
		if (requestedWidth == imageWidth && requestedHeight == imageHeight)
			return;
		sizePanel(requestedWidth, requestedHeight);
		sessionWidthAdjustment = imageWidth - availableWidth();
		sessionHeightAdjustment = imageHeight - availableHeight();
	}

	@Override
	public void mouseMoved(double mouseX, double mouseY) {
		scrollingScale = false;
		super.mouseMoved(mouseX, mouseY);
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
		if (scaleToggle.selected && (scrollingScale || scaleScroll.isMouseOver(mouseX, mouseY) || scaleToggle.isMouseOver(screenX, screenY))) {
			if (direction != 0 && drag == null && inventoryPick == null && panButton == -1) {
				// Resizing moves the field under a stationary mouse. Keep the wheel until the pointer moves.
				scrollingScale = true;
				scaleScroll.mouseScrolled(mouseX, mouseY, horizontal, vertical);
			}
			return true;
		}
		if (super.mouseScrolled(screenX, screenY, horizontal, vertical))
			return true;
		boolean overPalette = paletteArea.contains(mouseX, mouseY);
		boolean scrollAcross = overPalette && paletteLimitX() > 0
			&& (hasShiftDown() || Math.abs(horizontal) > Math.abs(vertical) || mouseY >= paletteViewport.bottom());
		if (scrollAcross && Math.abs(horizontal) > Math.abs(vertical))
			direction = (int) Math.signum(horizontal);
		if (direction == 0)
			return false;
		if (drag == null && categoryArea.contains(mouseX, mouseY)) {
			layoutCategoryTabs(firstCategoryRow - direction);
			return true;
		}
		if (inventoryPick != null || (menu.inventoryVisible() && inventoryArea.contains(mouseX, mouseY)))
			return true;
		if (!overPalette && !consoleArea.contains(mouseX, mouseY) && !canvasArea.contains(mouseX, mouseY))
			return false;
		if (input != null)
			finishInput();
		if (scrollAcross) {
			paletteScrollX = Math.clamp(paletteScrollX - direction * PALETTE_SCROLL_STEP, 0, paletteLimitX());
		} else if (overPalette) {
			paletteScrollY = Math.clamp(paletteScrollY - direction * PALETTE_SCROLL_STEP, 0, paletteLimitY());
		} else if (consoleArea.contains(mouseX, mouseY)) {
			if (inspector != null && terminalState().banner() == null) inspector.scroll(page, direction);
			else terminal.mouseScrolled(direction);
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
		return new Rect(paletteViewport.x() - paletteScrollX, paletteViewport.y() + entry.y() - paletteScrollY,
			entry.width(), entry.height());
	}

	private int paletteLimitX() { return Math.max(0, paletteContentWidth - paletteViewport.width()); }
	private int paletteLimitY() { return Math.max(0, paletteContentHeight - paletteViewport.height()); }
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
		if (!drag.moved || drag.selection != null)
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

	protected final <T> List<T> itemDropTargets(BiFunction<Rect2i, Consumer<ItemStack>, T> targetFactory) {
		return visibleItemTargets().stream().map(target -> {
			Rect area = screenBounds(target.area());
			return targetFactory.apply(new Rect2i(area.x(), area.y(), area.width(), area.height()), stack -> {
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

	private void selectItemName(InputPoint point, String key) {
		if (!draft.selectChoice(point, key, menu.snapshot()))
			flashStatus(text("unknown_item_name"), 0xffff8983);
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
			if (destination.isNameChoice())
				selectItemName(destination, value);
			else if (draft.canDrop(item, null, destination))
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
		var labels = modes.stream().map(mode -> ScratchNameDropdown.Option.plain(mode.caption().getString())).toList();
		openOptions(labels, modes.indexOf(current), "", anchor, scale, i -> select.accept(modes.get(i)));
	}

	private void openOptions(List<ScratchNameDropdown.Option> labels, int initial, String emptyLabel, Rect anchor, float scale, IntConsumer select) {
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
			if (isSelectAll(key)) {
				selectBlocks(canvas.layout(draft, null).roots());
				return true;
			}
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

	private Drag beginPaletteDrag(PaletteEntry entry, PalettePreview placement, double mouseX, double mouseY) {
		Element element = ScratchDraft.element(entry.template());
		Preview preview = entry.dragPreview();
		if (element instanceof Tile tile) {
			boolean binding = tile.op().isFrequencyBinding() || tile.op() == Op.SET_STOCK_FREQUENCY;
			if (binding && tile.definition.slot(0).initial() == null)
				tile.fields.getFirst().value = new Datum(DataType.NUMBER, nextNumericName(tile.op()));
			if (draft.fillDefaultReferences(tile, menu.snapshot()) || binding)
				preview = canvas.preview(tile, false, false);
		}
		// Resolving names on pickup can shorten the preview.
		int paletteWidth = entry.preview().bounds().width();
		double grabX = Math.clamp((mouseX - placement.x()) / placement.scale(), 0, paletteWidth);
		if (preview.bounds().width() < paletteWidth)
			grabX *= preview.bounds().width() / (double) paletteWidth;
		double grabY = Math.clamp((mouseY - placement.y()) / placement.scale(), 0, entry.preview().bounds().height());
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
		int width();
	}

	private record PaletteHeading(int y, int height, int width, Component title) implements PaletteRow {}

	private record PaletteEntry(Input template, Preview preview, Preview dragPreview, boolean enabled, int y, float scale) implements PaletteRow {
		@Override
		public int width() { return (int) Math.ceil(preview.bounds().width() * scale) + 2; }

		@Override
		public int height() { return (int) Math.ceil(Math.max(24, preview.bounds().height() + 6) * scale); }

		PalettePreview place(Rect row) {
			return new PalettePreview(preview, row.x() + 1, row.centeredY((int) Math.ceil(preview.bounds().height() * scale)), scale);
		}
	}

	private record PalettePreview(Preview preview, int x, int y, float scale) {
		void render(GuiGraphics graphics) {
			preview.render(graphics, x, y, scale);
		}

		@Nullable
		Rect modeAt(double mouseX, double mouseY) {
			float left = x - preview.bounds().x() * scale;
			float top = y - preview.bounds().y() * scale;
			Rect field = preview.modeAt((mouseX - left) / scale, (mouseY - top) / scale);
			if (field == null)
				return null;
			int fx = Math.round(left + field.x() * scale);
			int fy = Math.round(top + field.y() * scale);
			return new Rect(fx, fy, Math.round(left + field.right() * scale) - fx, Math.round(top + field.bottom() * scale) - fy);
		}
	}

	private static final class Drag {
		final MovingSelection selection;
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
			this(null, element, source, preview, startX, startY, grabX, grabY);
		}

		Drag(MovingSelection selection, double startX, double startY, double grabX, double grabY) {
			this(selection, null, null, null, startX, startY, grabX, grabY);
		}

		private Drag(MovingSelection selection, Element element, Placed source, Preview preview,
			double startX, double startY, double grabX, double grabY) {
			this.selection = selection;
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
			return moved ? new Insertion(source, preview, stackTarget(), selection) : null;
		}
		void track(double x, double y) {
			mouseX = x;
			mouseY = y;
			moved |= Math.abs(x - startX) >= 4 || Math.abs(y - startY) >= 4;
		}
	}
	private record InventoryPick(int index, ItemStack stack) {}
	private record ItemTarget(Rect area, @Nullable Placed spot, @Nullable Drop slot) {}
}
