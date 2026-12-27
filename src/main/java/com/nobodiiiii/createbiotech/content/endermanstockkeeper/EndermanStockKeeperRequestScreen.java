package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nobodiiiii.createbiotech.content.endermanstockkeeper.StockKeeperCraftGui.CraftButton;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.StockKeeperCraftGui.ScrollBar;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.content.logistics.AddressEditBox;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageStyles;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;
import com.simibubi.create.content.trains.station.NoShadowFontWrapper;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.data.Pair;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class EndermanStockKeeperRequestScreen extends StockKeeperRequestScreen {

	private static final int PANEL_WIDTH = 252;
	private static final int PANEL_HEIGHT = 220;
	private static final int PREVIEW_TOP = 73;
	private static final int VISIBLE_LINES = 6;
	private static final int QUANTITY_TOP = 74;
	private static final int ADDRESS_TOP = 118;
	private static final int PREVIEW_ADDRESS_TOP = 19;
	private static final int JOBS_TOP = 50;
	private static final int JOB_HEIGHT = 32;
	private static final int VISIBLE_JOBS = 4;
	private static final int TREE_BUTTON_X = 179;

	private List<List<BigItemStack>> mergedSnapshot;
	private ItemStack selected = ItemStack.EMPTY;
	private Phase phase = Phase.NONE;
	private final ItemStack parcel = PackageStyles.getDefaultBox();
	private final List<AbstractWidget> overlayWidgets = new ArrayList<>();
	private EditBox quantityBox;
	private AddressEditBox orderAddressBox;
	private Button decreaseButton;
	private Button increaseButton;
	private Button nextButton;
	private Button confirmButton;
	private Button previewModeButton;
	private Button cancelJobButton;
	private Button backButton;
	private Button jobsButton;
	private final List<Button> jobTreeButtons = new ArrayList<>();
	private GaugeCraftTreeView jobTree;
	private UUID inspectedJob;
	private int inspectedCount;
	private int treeRefreshTicks;
	private Button fitTreeButton;
	private CraftButton compactTreeButton;
	private CraftButton fullTreeButton;
	private List<GaugeCraftJobs.Summary> jobs = List.of();
	private UUID selectedJob;
	private int jobsScroll;
	private int jobsRefreshTicks;
	private boolean jobsLoaded;
	private List<GaugeCraftPlan.Line> previewLines = List.of();
	private List<GaugeCraftPlan.Line> materials = List.of();
	private GaugeCraftTreeView previewTree;
	private boolean showPreviewTree;
	private UUID previewToken = new UUID(0, 0);
	private String previewStatus = "";
	private int materialsScroll;
	private boolean draggingList;
	private double scrollAnchor;

	private enum Phase { NONE, SELECT, WAITING, PREVIEW, JOBS, TREE }

	public EndermanStockKeeperRequestScreen(EndermanStockKeeperRequestMenu menu, Inventory inventory,
		Component title) {
		super(menu, inventory, title);
	}

	private static MutableComponent label(String key, Object... args) {
		return Component.translatable("create_biotech.gauge_craft." + key, args);
	}

	private int panelX() {
		return (width - PANEL_WIDTH) / 2;
	}

	private int panelY() {
		return (height - PANEL_HEIGHT) / 2;
	}

	// Register for focus and narration, but draw only once, above the dimmed parent screen.
	private <T extends AbstractWidget> T overlay(T widget) {
		overlayWidgets.add(widget);
		return addWidget(widget);
	}

	@Override
	protected void rebuildWidgets() {
		boolean editingAddress = phase == Phase.SELECT && orderAddressBox.isFocused();
		super.rebuildWidgets();
		if (phase == Phase.SELECT)
			setFocused(editingAddress ? orderAddressBox : quantityBox);
	}

	@Override
	protected void setInitialFocus() {
		if (phase == Phase.NONE)
			super.setInitialFocus();
	}

	@Override
	protected void init() {
		String previous = quantityBox == null ? "1" : quantityBox.getValue();
		String previousAddress = orderAddressBox == null ? "" : orderAddressBox.getValue();
		super.init();
		int left = panelX(), top = panelY();
		if (jobTree == null)
			jobTree = new GaugeCraftTreeView(font);
		jobTree.resize(width, height);
		previewTree = null;
		if (showPreviewTree)
			createPreviewTree();
		draggingList = false;
		overlayWidgets.clear();
		jobsButton = addRenderableWidget(new CraftButton(Math.min(width - 48, getGuiLeft() + imageWidth + 4),
			getGuiTop() + 38, 44, label("jobs"), AllIcons.I_VIEW_SCHEDULE, this::openJobs));

		orderAddressBox = overlay(new AddressEditBox(this, new NoShadowFontWrapper(font), left + 50,
			StockKeeperCraftGui.fieldTop(top + ADDRESS_TOP) + 10, 154, 10, true));
		orderAddressBox.setTextColor(StockKeeperCraftGui.LABEL);
		orderAddressBox.setHint(label("warehouse"));
		orderAddressBox.setValue(previousAddress);
		quantityBox = overlay(new EditBox(font, left + 126, StockKeeperCraftGui.fieldTop(top + QUANTITY_TOP) + 5,
			74, 10, label("quantity")));
		quantityBox.setBordered(false);
		quantityBox.setMaxLength(5);
		quantityBox.setFilter(value -> value.matches("[0-9]*"));
		quantityBox.setValue(previous);
		quantityBox.setTextColor(0xF8F8EC);
		decreaseButton = overlay(new CraftButton(left + 100, StockKeeperCraftGui.fieldTop(top + QUANTITY_TOP),
			18, label("decrease"), null, () -> adjustQuantity(-1)));
		increaseButton = overlay(new CraftButton(left + 208, StockKeeperCraftGui.fieldTop(top + QUANTITY_TOP),
			18, label("increase"), AllIcons.I_ADD, () -> adjustQuantity(1)));
		quantityBox.setResponder(value -> {
			if ("input".equals(previewStatus))
				previewStatus = "";
			updateQuantityButtons();
		});
		int footerY = top + PANEL_HEIGHT - 25;
		nextButton = overlay(new CraftButton(left + 134, footerY, 103, label("preview"), AllIcons.I_CONFIG_NEXT, this::requestPreview));
		previewModeButton = overlay(new CraftButton(left + 74, footerY, 55, label("tree.button"),
			AllIcons.I_TUNNEL_SPLIT, this::togglePreviewMode));
		confirmButton = overlay(new CraftButton(left + 154, footerY, 83, label("order"), AllIcons.I_CONFIRM, this::confirmOrder));

		jobTreeButtons.clear();
		for (int row = 0; row < VISIBLE_JOBS; row++) {
			final int visibleRow = row;
			jobTreeButtons.add(overlay(new CraftButton(left + TREE_BUTTON_X, top + JOBS_TOP + row * JOB_HEIGHT + 7,
				45, label("tree.button"), AllIcons.I_TUNNEL_SPLIT, () -> openJobTree(visibleRow))));
		}
		cancelJobButton = overlay(new CraftButton(left + 119, footerY, 118, label("cancel_job"), AllIcons.I_MTD_CLOSE, this::cancelSelectedJob));
		compactTreeButton = overlay(new CraftButton(0, 0, 75, label("tree.compact_view"), null, () -> setTreeMode(false)));
		fullTreeButton = overlay(new CraftButton(0, 0, 75, label("tree.full_view"), null, () -> setTreeMode(true)));
		fitTreeButton = overlay(new CraftButton(0, 0, 48, label("tree.fit"), AllIcons.I_TARGET, () -> activeTree().fit()));
		backButton = overlay(new CraftButton(left + 15, footerY, 68, Component.translatable("gui.cancel"),
			AllIcons.I_CONFIG_BACK, this::backFromOverlay));
		updateOverlayWidgets();
	}

	private GaugeCraftTreeView activeTree() {
		if (phase == Phase.TREE)
			return jobTree;
		return phase == Phase.PREVIEW && showPreviewTree ? previewTree : null;
	}

	private void createPreviewTree() {
		previewTree = GaugeCraftTreeView.preview(font, GaugeCraftPreviewTree.build(previewLines, previewStatus),
			new Rect2i(panelX() + 20, panelY() + 60, PANEL_WIDTH - 40, 111));
	}

	private void togglePreviewMode() {
		draggingList = false;
		if (previewTree == null)
			createPreviewTree();
		previewTree.mouseReleased();
		showPreviewTree = !showPreviewTree;
		updateOverlayWidgets();
	}

	private void setTreeMode(boolean full) {
		jobTree.setFullView(full);
		updateOverlayWidgets();
	}

	private void cancelSelectedJob() {
		if (selectedJob == null)
			return;
		CBPackets.sendToServer(new GaugeCraftCancelPacket(getMenu().containerId, selectedJob));
		selectedJob = null;
		updateOverlayWidgets();
	}

	private int quantity() {
		String value = quantityBox.getValue();
		return value.isEmpty() ? 0 : Integer.parseInt(value);
	}

	private void adjustQuantity(int change) {
		quantityBox.setValue(Integer.toString(Mth.clamp(quantity() + change, 1, GaugeCraftPlan.MAX_REQUEST)));
		setFocused(quantityBox);
	}

	private void updateQuantityButtons() {
		int value = quantity();
		decreaseButton.active = value > 1;
		increaseButton.active = value < GaugeCraftPlan.MAX_REQUEST;
	}

	private void openJobTree(int visibleRow) {
		int index = jobsScroll + visibleRow;
		if (index >= jobs.size())
			return;
		GaugeCraftJobs.Summary job = jobs.get(index);
		selectedJob = inspectedJob = job.id();
		selected = job.output().copy();
		inspectedCount = job.count();
		phase = Phase.TREE;
		jobTree.reset();
		setFocused(null);
		updateOverlayWidgets();
		refreshTree();
	}

	private void refreshTree() {
		treeRefreshTicks = 20;
		if (inspectedJob != null)
			CBPackets.sendToServer(new GaugeCraftTreeRequestPacket(getMenu().containerId, inspectedJob));
	}

	public void acceptTree(GaugeCraftTreePacket packet) {
		if (phase == Phase.TREE && packet.jobId().equals(inspectedJob)) {
			jobTree.accept(packet.tree());
			updateOverlayWidgets();
		}
	}

	private void backFromOverlay() {
		if (phase != Phase.TREE) {
			closeCraftOverlay();
			return;
		}
		phase = Phase.JOBS;
		jobTree.mouseReleased();
		setFocused(null);
		updateOverlayWidgets();
		refreshJobs();
	}

	private void openJobs() {
		if (!((EndermanStockKeeperRequestMenu) getMenu()).supportsGaugeCrafting())
			return;
		phase = Phase.JOBS;
		jobs = List.of();
		selectedJob = null;
		jobsScroll = 0;
		jobsLoaded = false;
		searchBox.setFocused(false);
		addressBox.setFocused(false);
		setFocused(null);
		updateOverlayWidgets();
		refreshJobs();
	}

	private void refreshJobs() {
		jobsRefreshTicks = 20;
		CBPackets.sendToServer(new GaugeCraftJobsRequestPacket(getMenu().containerId));
	}

	public void acceptJobs(GaugeCraftJobsPacket packet) {
		if (phase != Phase.JOBS)
			return;
		jobs = packet.jobs();
		jobsLoaded = true;
		jobsScroll = Math.min(jobsScroll, Math.max(0, jobs.size() - VISIBLE_JOBS));
		if (jobs.stream().noneMatch(job -> job.id().equals(selectedJob)))
			selectedJob = null;
		updateOverlayWidgets();
	}

	public boolean isCraftable(ItemStack stack) {
		return ((EndermanStockKeeperRequestMenu) getMenu()).getGaugeOutputs().stream()
			.anyMatch(output -> ItemStack.isSameItemSameComponents(output, stack));
	}

	public void beginCraft(ItemStack stack) {
		if (!isCraftable(stack))
			return;
		selected = stack.copyWithCount(1);
		phase = Phase.SELECT;
		previewLines = List.of();
		materials = List.of();
		previewTree = null;
		showPreviewTree = false;
		previewStatus = "";
		materialsScroll = 0;
		quantityBox.setValue("1");
		orderAddressBox.setValue(addressBox.getValue());
		searchBox.setFocused(false);
		addressBox.setFocused(false);
		setFocused(quantityBox);
		updateOverlayWidgets();
	}

	private void requestPreview() {
		int quantity = quantity();
		if (quantity <= 0 || quantity > GaugeCraftPlan.MAX_REQUEST) {
			previewStatus = "input";
			return;
		}
		phase = Phase.WAITING;
		setFocused(null);
		previewStatus = "";
		updateOverlayWidgets();
		CBPackets.sendToServer(new GaugeCraftRequestPacket(false, new UUID(0, 0), selected,
			quantity, orderAddressBox.getValue()));
	}

	private boolean canConfirmPreview() {
		return "ready".equals(previewStatus) || "refreshed".equals(previewStatus);
	}

	private void confirmOrder() {
		if (phase != Phase.PREVIEW || !canConfirmPreview())
			return;
		phase = Phase.WAITING;
		setFocused(null);
		updateOverlayWidgets();
		CBPackets.sendToServer(new GaugeCraftRequestPacket(true, previewToken, ItemStack.EMPTY, 0, ""));
	}

	public void acceptPreview(GaugeCraftPreviewPacket packet) {
		if (phase != Phase.WAITING)
			return;
		previewToken = packet.token();
		previewLines = packet.lines();
		materials = GaugeCraftPreviewTree.materials(previewLines, quantity());
		previewTree = null;
		showPreviewTree = false;
		previewStatus = packet.status();
		materialsScroll = 0;
		if ("accepted".equals(previewStatus)) {
			closeCraftOverlay();
			return;
		}
		phase = Phase.PREVIEW;
		updateOverlayWidgets();
	}

	private void editOrderAddress() {
		phase = Phase.SELECT;
		previewStatus = "";
		showPreviewTree = false;
		draggingList = false;
		updateOverlayWidgets();
		setFocused(orderAddressBox);
		orderAddressBox.setHighlightPos(0);
		orderAddressBox.setCursorPosition(orderAddressBox.getValue().length());
	}

	private void closeCraftOverlay() {
		phase = Phase.NONE;
		showPreviewTree = false;
		previewTree = null;
		draggingList = false;
		quantityBox.setFocused(false);
		setFocused(null);
		updateOverlayWidgets();
	}

	private void updateOverlayWidgets() {
		if (quantityBox == null)
			return;
		jobsButton.visible = phase == Phase.NONE
			&& ((EndermanStockKeeperRequestMenu) getMenu()).supportsGaugeCrafting();
		fitTreeButton.visible = activeTree() != null;
		compactTreeButton.visible = phase == Phase.TREE;
		compactTreeButton.active = jobTree.fullView();
		fullTreeButton.visible = phase == Phase.TREE;
		fullTreeButton.active = !jobTree.fullView() && jobTree.canExpand();
		compactTreeButton.selected = !jobTree.fullView();
		fullTreeButton.selected = jobTree.fullView();
		for (int row = 0; row < jobTreeButtons.size(); row++)
			jobTreeButtons.get(row).visible = phase == Phase.JOBS && jobsScroll + row < jobs.size();
		quantityBox.visible = phase == Phase.SELECT;
		orderAddressBox.visible = phase == Phase.SELECT;
		increaseButton.visible = decreaseButton.visible = quantityBox.visible;
		updateQuantityButtons();
		nextButton.visible = phase == Phase.SELECT;
		previewModeButton.visible = phase == Phase.PREVIEW;
		previewModeButton.active = !previewLines.isEmpty();
		previewModeButton.setMessage(label(showPreviewTree ? "list" : "tree.button"));
		confirmButton.visible = phase == Phase.PREVIEW;
		confirmButton.active = canConfirmPreview();
		cancelJobButton.visible = phase == Phase.JOBS;
		cancelJobButton.active = jobs.stream().anyMatch(job -> job.id().equals(selectedJob) && job.canCancel());
		backButton.visible = phase != Phase.NONE;
		backButton.setMessage(Component.translatable(phase == Phase.JOBS || phase == Phase.TREE ? "gui.back" : "gui.cancel"));
		if (phase == Phase.TREE) {
			Rect2i bounds = jobTree.bounds();
			int x = bounds.getX() + 15, y = bounds.getY() + bounds.getHeight() - 25;
			int right = bounds.getX() + bounds.getWidth() - 15;
			int modeWidth = Math.min(84, (right - x - 126) / 2);
			compactTreeButton.setRectangle(modeWidth, 18, x, y);
			fullTreeButton.setRectangle(modeWidth, 18, x + modeWidth + 3, y);
			fitTreeButton.setRectangle(48, 18, right - 111, y);
			backButton.setRectangle(60, 18, right - 60, y);
		} else {
			int footerY = panelY() + PANEL_HEIGHT - 25;
			backButton.setRectangle(phase == Phase.PREVIEW ? 55 : 68, 18, panelX() + 15, footerY);
			fitTreeButton.setRectangle(18, 18, panelX() + 132, footerY);
		}
	}

	private Component fullTreeTooltip() {
		return Component.translatable(jobTree.expansionTooLarge() ? "create_biotech.gauge_craft.tree.too_large"
			: "create_biotech.gauge_craft.tree.full_hint");
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		boolean modal = phase != Phase.NONE;
		super.render(graphics, modal ? -1 : mouseX, modal ? -1 : mouseY, partialTick);
		if (!modal)
			return;
		graphics.pose().pushPose();
		// Create renders the address suggestions at z=500.
		graphics.pose().translate(0, 0, 520);
		graphics.fill(0, 0, width, height, 0xA0000000);
		int left = panelX(), top = panelY();
		if (phase == Phase.TREE) {
			jobTree.render(graphics, mouseX, mouseY, selected, inspectedCount);
		} else {
			Component title = label(switch (phase) {
				case JOBS -> "jobs_title";
				case PREVIEW -> "preview_title";
				default -> "title";
			});
			StockKeeperCraftGui.frame(graphics, left, top, PANEL_WIDTH, PANEL_HEIGHT, title);
			switch (phase) {
				case JOBS -> renderJobs(graphics, left, top, mouseX, mouseY);
				case PREVIEW -> renderPreview(graphics, left, top, mouseX, mouseY);
				default -> renderOrder(graphics, left, top);
			}
		}
		for (AbstractWidget widget : overlayWidgets)
			if (widget.visible)
				widget.render(graphics, mouseX, mouseY, partialTick);
		renderOverlayTooltip(graphics, mouseX, mouseY);
		graphics.pose().popPose();
	}

	private void renderOrder(GuiGraphics graphics, int x, int y) {
		StockKeeperCraftGui.parcel(graphics, x + 26, y + 30, parcel);
		StockKeeperCraftGui.slot(graphics, x + 100, y + 34, selected);
		graphics.drawString(font, fit(selected.getHoverName(), 105), x + 122, y + 39, 0xF8F8EC);
		graphics.drawString(font, label("quantity"), x + 100, y + 60, 0xF8F8EC);
		StockKeeperCraftGui.quantity(graphics, x + 121, y + QUANTITY_TOP, 84);
		if (phase == Phase.WAITING)
			graphics.drawString(font, quantityBox.getValue(), quantityBox.getX(), quantityBox.getY(), 0xF8F8EC);

		graphics.drawString(font, label("destination"), x + 26, y + 106, 0xF8F8EC);
		if (phase == Phase.SELECT)
			StockKeeperCraftGui.address(graphics, x + 24, y + ADDRESS_TOP, 204);
		else
			renderAddress(graphics, x + 24, y + ADDRESS_TOP, 204);
		graphics.drawString(font, fit(label("address_hint"), 202), x + 26, y + 147, 0xEBD2B2);
		if ("input".equals(previewStatus))
			graphics.drawCenteredString(font, label("invalid"), x + PANEL_WIDTH / 2, y + 168, 0xFFACA0);
		else if (phase == Phase.WAITING)
			graphics.drawCenteredString(font, label("planning"), x + PANEL_WIDTH / 2, y + 168, 0xFFDC87);
	}

	private void renderAddress(GuiGraphics graphics, int x, int y, int width) {
		StockKeeperCraftGui.address(graphics, x, y, width);
		String address = orderAddressBox.getValue();
		Component destination = address.isBlank() ? label("warehouse") : Component.literal(address);
		graphics.drawString(font, fit(destination, width - 32), x + 26, StockKeeperCraftGui.fieldTop(y) + 10,
			address.isBlank() ? 0x967E6C : StockKeeperCraftGui.LABEL, false);
	}

	private Component previewMessage() {
		return switch (previewStatus) {
			case "ready", "refreshed", "missing", "busy", "expired", "unavailable" -> label("status." + previewStatus);
			default -> label("status.invalid").append("  ").append(Component.literal(previewStatus));
		};
	}

	private static Component sourceLabel(GaugeCraftPlan.Line line) {
		return label(line.missing() ? "missing" : line.stocked() ? "stock" : "craft");
	}

	private void renderPreview(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
		StockKeeperCraftGui.slot(graphics, x + 24, y + 23, selected);
		graphics.drawString(font, itemLabel(selected, quantity(), 86), x + 46, y + 28, 0xF8F8EC);
		renderAddress(graphics, x + 135, y + PREVIEW_ADDRESS_TOP, 94);
		boolean ready = canConfirmPreview();
		(ready ? AllGuiTextures.INDICATOR_GREEN : AllGuiTextures.INDICATOR_RED).render(graphics, x + 24, y + 47);
		graphics.drawString(font, fit(previewMessage(), 184), x + 46, y + 46, ready ? 0xC9FFAB : 0xFFB4A6);

		if (showPreviewTree) {
			previewTree.renderPreview(graphics, mouseX, mouseY);
			return;
		}
		StockKeeperCraftGui.paper(graphics, x + 18, y + 57, 216, 129);
		int ink = StockKeeperCraftGui.LABEL;
		graphics.drawString(font, label("materials"), x + 28, y + 62, ink, false);
		Component amount = label("quantity");
		graphics.drawString(font, amount, x + 165 - font.width(amount), y + 62, ink, false);
		graphics.drawString(font, label("source"), x + 179, y + 62, ink, false);
		graphics.fill(x + 26, y + 71, x + 225, y + 72, 0xFFCEB99D);
		int hovered = previewRow(mouseX, mouseY);
		for (int i = 0; i < VISIBLE_LINES && materialsScroll + i < materials.size(); i++) {
			int index = materialsScroll + i;
			GaugeCraftPlan.Line line = materials.get(index);
			int row = y + PREVIEW_TOP + i * 18;
			if (line.missing() || index == hovered || i % 2 == 1)
				graphics.fill(x + 25, row, x + 225, row + 18,
					line.missing() ? 0x45EF5840 : index == hovered ? 0x29556DDD : 0x12714A40);
			int itemX = x + 27;
			graphics.renderItem(line.stack(), itemX, row + 1);
			int sourceColor = line.missing() ? StockKeeperCraftGui.RED
				: line.stocked() ? StockKeeperCraftGui.GREEN : StockKeeperCraftGui.PURPLE;
			String count = Integer.toString(line.count());
			int amountX = x + 165 - font.width(count);
			int color = line.missing() ? StockKeeperCraftGui.RED : StockKeeperCraftGui.INK;
			graphics.drawString(font, fit(line.stack().getHoverName(), amountX - itemX - 22), itemX + 19, row + 5, color, false);
			graphics.drawString(font, count, amountX, row + 5, color, false);
			StockKeeperCraftGui.source(graphics, x + 174, row + 5, line);
			graphics.drawString(font, sourceLabel(line), x + 185, row + 5, sourceColor, false);
		}
		scrollBar().render(graphics);
		if (materials.isEmpty())
			graphics.drawWordWrap(font, previewMessage(), x + 28, y + 86, 194, StockKeeperCraftGui.RED);
	}

	private void renderJobs(GuiGraphics graphics, int x, int y, int mouseX, int mouseY) {
		graphics.drawString(font, label("jobs_count", jobs.size(), GaugeCraftJobs.MAX_ACTIVE_JOBS),
			x + 24, y + 28, jobs.size() >= GaugeCraftJobs.MAX_ACTIVE_JOBS ? 0xFFB4A6 : 0xF8F8EC);
		if (jobs.size() > VISIBLE_JOBS) {
			String range = (jobsScroll + 1) + "–" + (jobsScroll + VISIBLE_JOBS) + " / " + jobs.size();
			graphics.drawString(font, range, x + 228 - font.width(range), y + 28, 0xEBD2B2);
		}
		StockKeeperCraftGui.paper(graphics, x + 18, y + 43, 216, 141);
		if (!jobsLoaded || jobs.isEmpty())
			graphics.drawWordWrap(font, label(jobsLoaded ? "no_jobs" : "loading_jobs"), x + 30, y + 65, 190, StockKeeperCraftGui.LABEL);
		int hovered = jobRow(mouseX, mouseY);
		for (int i = 0; i < VISIBLE_JOBS && jobsScroll + i < jobs.size(); i++) {
			int index = jobsScroll + i;
			GaugeCraftJobs.Summary job = jobs.get(index);
			int row = y + JOBS_TOP + i * JOB_HEIGHT;
			boolean chosen = job.id().equals(selectedJob);
			if (chosen || index == hovered)
				graphics.fill(x + 25, row, x + 225, row + JOB_HEIGHT - 1, chosen ? 0x605D74D1 : 0x29556DDD);
			if (chosen)
				graphics.fill(x + 25, row, x + 27, row + JOB_HEIGHT - 1, 0xFF485C9E);
			if (i != 0)
				graphics.fill(x + 25, row - 1, x + 225, row, 0xFFDFCEB0);
			StockKeeperCraftGui.slot(graphics, x + 29, row + 7, job.output());
			String batches = job.completed() + "/" + job.total();
			int countX = x + 174 - font.width(batches);
			graphics.drawString(font, itemLabel(job.output(), job.count(), countX - x - 55),
				x + 51, row + 5, StockKeeperCraftGui.INK, false);
			graphics.drawString(font, batches, countX, row + 5, StockKeeperCraftGui.LABEL, false);
			boolean paused = job.status().startsWith("paused_") || "stalled_output".equals(job.status());
			Component status = hasCurrentStep(job) ? jobDetail(job) : label("row." + job.status());
			graphics.drawString(font, fit(status, 82), x + 51, row + 18,
				paused ? StockKeeperCraftGui.RED : StockKeeperCraftGui.LABEL, false);
			StockKeeperCraftGui.progress(graphics, x + 135, row + 20, 39, job.completed(), job.total());
		}
		scrollBar().render(graphics);
	}

	private ScrollBar scrollBar() {
		return phase == Phase.JOBS
			? new ScrollBar(panelX() + 226, panelY() + JOBS_TOP, VISIBLE_JOBS * JOB_HEIGHT, jobsScroll, VISIBLE_JOBS, jobs.size())
			: new ScrollBar(panelX() + 226, panelY() + PREVIEW_TOP, VISIBLE_LINES * 18, materialsScroll, VISIBLE_LINES, materials.size());
	}

	private void scrollToMouse(double mouseY) {
		int offset = scrollBar().position(mouseY, scrollAnchor);
		if (phase == Phase.JOBS)
			jobsScroll = offset;
		else
			materialsScroll = offset;
	}

	private String itemLabel(ItemStack stack, int count, int width) {
		String suffix = " ×" + count;
		return fit(stack.getHoverName(), width - font.width(suffix)) + suffix;
	}

	private String fit(Component text, int width) {
		String value = text.getString();
		if (font.width(value) <= width)
			return value;
		return font.plainSubstrByWidth(value, Math.max(0, width - font.width("…"))) + "…";
	}

	private void renderOverlayTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
		int x = mouseX - panelX(), y = mouseY - panelY();
		if (phase == Phase.TREE) {
			if (compactTreeButton.isHovered())
				graphics.renderTooltip(font, font.split(label("tree.compact_hint"), 240), mouseX, mouseY);
			else if (fullTreeButton.isHovered())
				graphics.renderTooltip(font, font.split(fullTreeTooltip(), 240), mouseX, mouseY);
			else if (fitTreeButton.isHovered())
				graphics.renderTooltip(font, label("tree.controls"), mouseX, mouseY);
			return;
		}
		if (phase == Phase.JOBS) {
			int index = jobRow(mouseX, mouseY);
			if (index >= 0 && x < TREE_BUTTON_X) {
				GaugeCraftJobs.Summary job = jobs.get(index);
				graphics.renderComponentTooltip(font, List.of(job.output().getHoverName(), jobDetail(job),
					label("progress", job.completed(), job.total()), destination(job.address())), mouseX, mouseY);
			} else if (index >= 0 && jobTreeButtons.get(index - jobsScroll).isHovered())
				graphics.renderTooltip(font, label("view_tree"), mouseX, mouseY);
			return;
		}
		if (phase == Phase.PREVIEW) {
			int index = showPreviewTree ? -1 : previewRow(mouseX, mouseY);
			if (index >= 0) {
				GaugeCraftPlan.Line line = materials.get(index);
				graphics.renderComponentTooltip(font, List.of(line.stack().getHoverName(),
					label("tree.required", line.count()), sourceLabel(line)), mouseX, mouseY);
			} else if (x >= 24 && x < 229 && y >= 44 && y < 56)
				graphics.renderTooltip(font, font.split(previewMessage(), 220), mouseX, mouseY);
			else if (overPreviewAddress(mouseX, mouseY))
				graphics.renderComponentTooltip(font, List.of(destination(orderAddressBox.getValue()), label("edit_address")),
					mouseX, mouseY);
			else if (x >= 24 && x < 135 && y >= 20 && y < 44)
				graphics.renderTooltip(font, selected.getHoverName(), mouseX, mouseY);
			else if (fitTreeButton.visible && fitTreeButton.isHovered())
				graphics.renderComponentTooltip(font, List.of(label("tree.fit"), label("tree.controls")), mouseX, mouseY);
		} else if (!orderAddressBox.isFocused() && x >= 100 && x < 227 && y >= StockKeeperCraftGui.fieldTop(34)
			&& y < StockKeeperCraftGui.fieldTop(34) + 18) {
			graphics.renderTooltip(font, selected.getHoverName(), mouseX, mouseY);
		}
	}

	private boolean overPreviewAddress(double mouseX, double mouseY) {
		int top = StockKeeperCraftGui.fieldTop(panelY() + PREVIEW_ADDRESS_TOP);
		return mouseX >= panelX() + 135 && mouseX < panelX() + 229 && mouseY >= top && mouseY < top + 25;
	}

	private static Component destination(String address) {
		return address.isBlank() ? label("address_hint") : label("address", address);
	}

	private static boolean hasCurrentStep(GaugeCraftJobs.Summary job) {
		return !job.currentOutput().isEmpty() && ("processing".equals(job.status()) || "waiting_output".equals(job.status()));
	}

	private static Component jobDetail(GaugeCraftJobs.Summary job) {
		return hasCurrentStep(job) ? label("current_step", job.currentOutput().getHoverName()) : label("status." + job.status());
	}

	private int jobRow(double mouseX, double mouseY) {
		return listRow(mouseX, mouseY, JOBS_TOP, JOB_HEIGHT, VISIBLE_JOBS, jobsScroll, jobs.size());
	}

	private int previewRow(double mouseX, double mouseY) {
		return listRow(mouseX, mouseY, PREVIEW_TOP, 18, VISIBLE_LINES, materialsScroll, materials.size());
	}

	private int listRow(double mouseX, double mouseY, int top, int rowHeight, int visible, int offset, int size) {
		double x = mouseX - panelX(), y = mouseY - panelY() - top;
		if (x < 25 || x >= 225 || y < 0 || y >= rowHeight * visible)
			return -1;
		int index = offset + (int) y / rowHeight;
		return index < size ? index : -1;
	}

	@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		if (phase == Phase.NONE) {
			if (jobsButton.mouseClicked(mouseX, mouseY, button))
				return true;
			if (button == GLFW.GLFW_MOUSE_BUTTON_MIDDLE) {
				ItemStack hovered = getHoveredIngredient((int) mouseX, (int) mouseY)
					.map(Pair::getFirst).orElse(ItemStack.EMPTY);
				if (!hovered.isEmpty() && isCraftable(hovered)) {
					beginCraft(hovered);
					return true;
				}
			}
			return super.mouseClicked(mouseX, mouseY, button);
		}
		if (phase == Phase.PREVIEW && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && overPreviewAddress(mouseX, mouseY)) {
			editOrderAddress();
			return true;
		}
		if ((phase == Phase.JOBS || phase == Phase.PREVIEW && !showPreviewTree) && button == GLFW.GLFW_MOUSE_BUTTON_LEFT
			&& scrollBar().contains(mouseX, mouseY)) {
			draggingList = true;
			scrollAnchor = scrollBar().anchor(mouseY);
			scrollToMouse(mouseY);
			return true;
		}
		for (AbstractWidget widget : overlayWidgets) {
			if (widget.visible && widget.mouseClicked(mouseX, mouseY, button)) {
				if (widget instanceof EditBox)
					setFocused(widget);
				return true;
			}
		}
		GaugeCraftTreeView tree = activeTree();
		if (tree != null)
			tree.mouseClicked(mouseX, mouseY, button);
		else if (phase == Phase.JOBS && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			int row = jobRow(mouseX, mouseY);
			if (row >= 0) {
				selectedJob = jobs.get(row).id();
				updateOverlayWidgets();
			}
		} else if (phase == Phase.SELECT && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			int x = panelX();
			int y = StockKeeperCraftGui.fieldTop(panelY() + QUANTITY_TOP);
			int tagY = StockKeeperCraftGui.fieldTop(panelY() + ADDRESS_TOP);
			if (mouseX >= x + 121 && mouseX < x + 205 && mouseY >= y && mouseY < y + 18) {
				setFocused(quantityBox);
				quantityBox.onClick(mouseX, mouseY);
			} else if (mouseX >= x + 42 && mouseX < x + 228 && mouseY >= tagY + 4 && mouseY < tagY + 22) {
				setFocused(orderAddressBox);
				orderAddressBox.onClick(mouseX, mouseY);
			} else if (orderAddressBox.isFocused())
				setFocused(null);
		}
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (phase == Phase.SELECT && orderAddressBox.isFocused()) {
			orderAddressBox.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
			return true;
		}
		GaugeCraftTreeView tree = activeTree();
		if (tree != null) {
			tree.scroll(mouseX, mouseY, scrollY);
			return true;
		}
		if (phase == Phase.JOBS) {
			jobsScroll = Math.max(0, Math.min(Math.max(0, jobs.size() - VISIBLE_JOBS),
				jobsScroll - (int) Math.signum(scrollY)));
			updateOverlayWidgets();
			return true;
		}
		if (phase == Phase.PREVIEW) {
			materialsScroll = Math.max(0, Math.min(Math.max(0, materials.size() - VISIBLE_LINES),
				materialsScroll - (int) Math.signum(scrollY)));
			return true;
		}
		return phase != Phase.NONE || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (draggingList && button == GLFW.GLFW_MOUSE_BUTTON_LEFT && (phase == Phase.JOBS || phase == Phase.PREVIEW)) {
			scrollToMouse(mouseY);
			return true;
		}
		GaugeCraftTreeView tree = activeTree();
		if (tree != null) {
			tree.mouseDragged(dragX, dragY);
			return true;
		}
		return phase != Phase.NONE || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		draggingList = false;
		GaugeCraftTreeView tree = activeTree();
		if (tree != null)
			tree.mouseReleased();
		return phase != Phase.NONE || super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (phase == Phase.NONE)
			return super.keyPressed(keyCode, scanCode, modifiers);
		if (phase == Phase.SELECT && orderAddressBox.isFocused() && keyCode != GLFW.GLFW_KEY_ENTER
			&& orderAddressBox.keyPressed(keyCode, scanCode, modifiers))
			return true;
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			backFromOverlay();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_TAB) {
			List<AbstractWidget> controls = overlayWidgets.stream().filter(widget -> widget.visible && widget.active).toList();
			int index = controls.indexOf(getFocused());
			int direction = hasShiftDown() ? -1 : 1;
			setFocused(controls.get(index < 0 ? (direction > 0 ? 0 : controls.size() - 1)
				: Math.floorMod(index + direction, controls.size())));
			return true;
		}
		if ((keyCode == GLFW.GLFW_KEY_ENTER || keyCode == GLFW.GLFW_KEY_SPACE)
			&& getFocused() instanceof Button focused && focused.visible && focused.active) {
			focused.onPress();
			return true;
		}
		GaugeCraftTreeView tree = activeTree();
		if (tree != null) {
			switch (keyCode) {
				case GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_F -> tree.fit();
				case GLFW.GLFW_KEY_LEFT -> tree.pan(24, 0);
				case GLFW.GLFW_KEY_RIGHT -> tree.pan(-24, 0);
				case GLFW.GLFW_KEY_UP -> tree.pan(0, 24);
				case GLFW.GLFW_KEY_DOWN -> tree.pan(0, -24);
				case GLFW.GLFW_KEY_ENTER -> {
					if (phase == Phase.PREVIEW)
						confirmOrder();
				}
			}
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_ENTER) {
			if (phase == Phase.SELECT)
				requestPreview();
			else if (phase == Phase.PREVIEW)
				confirmOrder();
			return true;
		}
		return phase == Phase.SELECT && quantityBox.isFocused() && quantityBox.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		if (phase == Phase.NONE)
			return super.charTyped(codePoint, modifiers);
		if (phase != Phase.SELECT)
			return false;
		if (orderAddressBox.isFocused())
			return orderAddressBox.charTyped(codePoint, modifiers);
		return quantityBox.isFocused() && quantityBox.charTyped(codePoint, modifiers);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (!((EndermanStockKeeperRequestMenu) getMenu()).supportsGaugeCrafting())
			return;
		if (phase == Phase.SELECT)
			orderAddressBox.tick();
		if (phase == Phase.JOBS && --jobsRefreshTicks <= 0)
			refreshJobs();
		if (phase == Phase.TREE && !jobTree.terminal() && --treeRefreshTicks <= 0)
			refreshTree();

		List<List<BigItemStack>> snapshot = getMenu().contentHolder.getClientStockSnapshot();
		if (snapshot == null || snapshot == mergedSnapshot || snapshot.isEmpty())
			return;

		EndermanStockKeeperRequestMenu endermanMenu = (EndermanStockKeeperRequestMenu) getMenu();
		List<BigItemStack> unsorted = snapshot.get(snapshot.size() - 1);
		for (ItemStack output : endermanMenu.getGaugeOutputs()) {
			boolean alreadyVisible = snapshot.stream()
				.flatMap(List::stream)
				.anyMatch(entry -> ItemStack.isSameItemSameComponents(entry.stack, output));
			if (!alreadyVisible)
				unsorted.add(new GaugeOutputBigItemStack(output));
		}

		mergedSnapshot = snapshot;
		refreshSearchNextTick = true;
		moveToTopNextTick = false;
	}

	@Override
	public Optional<Pair<ItemStack, Rect2i>> getHoveredIngredient(int mouseX, int mouseY) {
		return phase == Phase.NONE ? super.getHoveredIngredient(mouseX, mouseY) : Optional.empty();
	}

	@Override
	public List<Rect2i> getExtraAreas() {
		List<Rect2i> areas = new ArrayList<>(super.getExtraAreas());
		if (jobsButton != null && jobsButton.visible)
			areas.add(new Rect2i(jobsButton.getX(), jobsButton.getY(), jobsButton.getWidth(), jobsButton.getHeight()));
		if (phase == Phase.TREE)
			areas.add(jobTree.bounds());
		else if (phase != Phase.NONE)
			areas.add(new Rect2i(panelX(), panelY(), PANEL_WIDTH, PANEL_HEIGHT));
		return areas;
	}
}
