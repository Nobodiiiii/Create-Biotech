package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;

import net.createmod.catnip.data.Pair;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public class EndermanStockKeeperRequestScreen extends StockKeeperRequestScreen {

	private List<List<BigItemStack>> mergedSnapshot;
	private ItemStack selected = ItemStack.EMPTY;
	private Phase phase = Phase.NONE;
	private EditBox quantityBox;
	private Button nextButton;
	private Button confirmButton;
	private Button cancelJobButton;
	private Button backButton;
	private Button jobsButton;
	private final List<Button> jobTreeButtons = new ArrayList<>();
	private GaugeCraftTreeView jobTree;
	private UUID inspectedJob;
	private int inspectedCount;
	private int treeRefreshTicks;
	private Button fitTreeButton;
	private Button compactTreeButton;
	private Button fullTreeButton;
	private List<GaugeCraftJobs.Summary> jobs = List.of();
	private UUID selectedJob;
	private int jobsScroll;
	private int jobsRefreshTicks;
	private boolean jobsLoaded;
	private static final int VISIBLE_JOBS = 4;
	private List<GaugeCraftPlan.Line> preview = List.of();
	private UUID previewToken = new UUID(0, 0);
	private String previewStatus = "";
	private int treeScroll;

	private enum Phase { NONE, SELECT, WAITING, PREVIEW, JOBS, TREE }

	public EndermanStockKeeperRequestScreen(EndermanStockKeeperRequestMenu menu, Inventory inventory,
		Component title) {
		super(menu, inventory, title);
	}

	@Override
	protected void init() {
		String previous = quantityBox == null ? "1" : quantityBox.getValue();
		super.init();
		int left = (width - 252) / 2;
		int top = (height - 220) / 2;
		if (jobTree == null)
			jobTree = new GaugeCraftTreeView(font);
		jobTree.resize(width, height);
		jobTreeButtons.clear();
		for (int row = 0; row < VISIBLE_JOBS; row++) {
			final int visibleRow = row;
			jobTreeButtons.add(addRenderableWidget(Button.builder(
				Component.translatable("create_biotech.gauge_craft.tree.button"), button -> openJobTree(visibleRow))
				.bounds(left + 192, top + 51 + row * 30, 42, 18)
				.tooltip(Tooltip.create(Component.translatable("create_biotech.gauge_craft.view_tree"))).build()));
		}
		Rect2i treeBounds = jobTree.bounds();
		compactTreeButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.tree.compact_view"), button -> {
				jobTree.setFullView(false);
				updateOverlayWidgets();
			}).bounds(treeBounds.getX() + 13, treeBounds.getY() + treeBounds.getHeight() - 29, 75, 20)
			.tooltip(Tooltip.create(Component.translatable("create_biotech.gauge_craft.tree.compact_hint"))).build());
		fullTreeButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.tree.full_view"), button -> {
				jobTree.setFullView(true);
				updateOverlayWidgets();
			}).bounds(treeBounds.getX() + 92, treeBounds.getY() + treeBounds.getHeight() - 29, 75, 20).build());
		fitTreeButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.tree.fit"), button -> jobTree.fit())
			.bounds(treeBounds.getX() + treeBounds.getWidth() - 134, treeBounds.getY() + treeBounds.getHeight() - 29,
				45, 20).tooltip(Tooltip.create(Component.translatable("create_biotech.gauge_craft.tree.controls"))).build());
		jobsButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.jobs"), button -> openJobs())
			.bounds(Math.min(width - 48, getGuiLeft() + imageWidth + 4), getGuiTop() + 38, 44, 20).build());
		quantityBox = new EditBox(font, left + 82, top + 47, 88, 18,
			Component.translatable("create_biotech.gauge_craft.quantity"));
		quantityBox.setMaxLength(5);
		quantityBox.setFilter(value -> value.matches("[0-9]*"));
		quantityBox.setValue(previous);
		addRenderableWidget(quantityBox);
		nextButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.view_tree"), button -> requestPreview())
			.bounds(left + 17, top + 181, 100, 20).build());
		confirmButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.order"), button -> confirmOrder())
			.bounds(left + 17, top + 181, 100, 20).build());
		cancelJobButton = addRenderableWidget(Button.builder(
			Component.translatable("create_biotech.gauge_craft.cancel_job"), button -> {
				if (selectedJob != null) {
					CBPackets.sendToServer(new GaugeCraftCancelPacket(getMenu().containerId, selectedJob));
					selectedJob = null;
					updateOverlayWidgets();
				}
			}).bounds(left + 17, top + 181, 100, 20).build());
		backButton = addRenderableWidget(Button.builder(
			Component.translatable("gui.cancel"), button -> backFromOverlay())
			.bounds(left + 135, top + 181, 100, 20).build());
		updateOverlayWidgets();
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
		quantityBox.setFocused(false);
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
		preview = List.of();
		previewStatus = "";
		treeScroll = 0;
		quantityBox.setValue("1");
		quantityBox.setFocused(true);
		setFocused(quantityBox);
		updateOverlayWidgets();
	}

	private void requestPreview() {
		int quantity;
		try {
			quantity = Integer.parseInt(quantityBox.getValue());
		} catch (NumberFormatException exception) {
			quantity = 0;
		}
		if (quantity <= 0 || quantity > GaugeCraftPlan.MAX_REQUEST) {
			previewStatus = "input";
			return;
		}
		phase = Phase.WAITING;
		previewStatus = "";
		updateOverlayWidgets();
		CBPackets.sendToServer(new GaugeCraftRequestPacket(false, new UUID(0, 0), selected,
			quantity, addressBox.getValue()));
	}

	private boolean canConfirmPreview() {
		return "ready".equals(previewStatus) || "refreshed".equals(previewStatus);
	}

	private void confirmOrder() {
		if (phase != Phase.PREVIEW || !canConfirmPreview())
			return;
		phase = Phase.WAITING;
		updateOverlayWidgets();
		CBPackets.sendToServer(new GaugeCraftRequestPacket(true, previewToken, ItemStack.EMPTY, 0, ""));
	}

	public void acceptPreview(GaugeCraftPreviewPacket packet) {
		if (phase != Phase.WAITING)
			return;
		previewToken = packet.token();
		preview = packet.lines();
		previewStatus = packet.status();
		treeScroll = 0;
		if ("accepted".equals(previewStatus)) {
			closeCraftOverlay();
			return;
		}
		phase = Phase.PREVIEW;
		updateOverlayWidgets();
	}

	private void closeCraftOverlay() {
		phase = Phase.NONE;
		quantityBox.setFocused(false);
		setFocused(null);
		updateOverlayWidgets();
	}

	private void updateOverlayWidgets() {
		if (quantityBox == null)
			return;
		jobsButton.visible = phase == Phase.NONE
			&& ((EndermanStockKeeperRequestMenu) getMenu()).supportsGaugeCrafting();
		fitTreeButton.visible = phase == Phase.TREE;
		compactTreeButton.visible = phase == Phase.TREE;
		compactTreeButton.active = jobTree.fullView();
		fullTreeButton.visible = phase == Phase.TREE;
		fullTreeButton.active = !jobTree.fullView() && jobTree.canExpand();
		fullTreeButton.setTooltip(Tooltip.create(fullTreeTooltip()));
		for (int row = 0; row < jobTreeButtons.size(); row++)
			jobTreeButtons.get(row).visible = phase == Phase.JOBS && jobsScroll + row < jobs.size();
		quantityBox.visible = phase == Phase.SELECT;
		nextButton.visible = phase == Phase.SELECT;
		confirmButton.visible = phase == Phase.PREVIEW;
		confirmButton.active = canConfirmPreview();
		cancelJobButton.visible = phase == Phase.JOBS;
		cancelJobButton.active = jobs.stream().anyMatch(job -> job.id().equals(selectedJob) && job.canCancel());
		backButton.visible = phase != Phase.NONE;
		backButton.setMessage(Component.translatable(phase == Phase.JOBS || phase == Phase.TREE ? "gui.back" : "gui.cancel"));
		Rect2i treeBounds = jobTree.bounds();
		int treeModeWidth = Math.min(84, (treeBounds.getWidth() - 150) / 2);
		compactTreeButton.setX(treeBounds.getX() + 13);
		compactTreeButton.setY(treeBounds.getY() + treeBounds.getHeight() - 29);
		compactTreeButton.setWidth(treeModeWidth);
		fullTreeButton.setX(treeBounds.getX() + 17 + treeModeWidth);
		fullTreeButton.setY(treeBounds.getY() + treeBounds.getHeight() - 29);
		fullTreeButton.setWidth(treeModeWidth);
		fitTreeButton.setX(treeBounds.getX() + treeBounds.getWidth() - 124);
		fitTreeButton.setY(treeBounds.getY() + treeBounds.getHeight() - 29);
		backButton.setX(phase == Phase.TREE ? treeBounds.getX() + treeBounds.getWidth() - 73 : (width - 252) / 2 + 135);
		backButton.setY(phase == Phase.TREE ? treeBounds.getY() + treeBounds.getHeight() - 29 : (height - 220) / 2 + 181);
		backButton.setWidth(phase == Phase.TREE ? 60 : 100);
	}

	private Component fullTreeTooltip() {
		return Component.translatable(jobTree.expansionTooLarge() ? "create_biotech.gauge_craft.tree.too_large"
			: "create_biotech.gauge_craft.tree.full_hint");
	}

	@Override
	public void render(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		super.render(graphics, phase == Phase.NONE ? mouseX : -1, phase == Phase.NONE ? mouseY : -1, partialTick);
		if (phase == Phase.NONE)
			return;
		if (phase == Phase.TREE) {
			graphics.pose().pushPose();
			graphics.pose().translate(0, 0, 400);
			graphics.fill(0, 0, width, height, 0xA0000000);
			jobTree.render(graphics, mouseX, mouseY, selected, inspectedCount);
			compactTreeButton.render(graphics, mouseX, mouseY, partialTick);
			fullTreeButton.render(graphics, mouseX, mouseY, partialTick);
			fitTreeButton.render(graphics, mouseX, mouseY, partialTick);
			backButton.render(graphics, mouseX, mouseY, partialTick);
			if (compactTreeButton.isMouseOver(mouseX, mouseY))
				graphics.renderTooltip(font, font.split(Component.translatable("create_biotech.gauge_craft.tree.compact_hint"), 240),
					mouseX, mouseY);
			else if (fullTreeButton.isMouseOver(mouseX, mouseY))
				graphics.renderTooltip(font, font.split(fullTreeTooltip(), 240), mouseX, mouseY);
			else if (fitTreeButton.isMouseOver(mouseX, mouseY))
				graphics.renderTooltip(font, Component.translatable("create_biotech.gauge_craft.tree.controls"), mouseX, mouseY);
			graphics.pose().popPose();
			return;
		}
		int left = (width - 252) / 2;
		int top = (height - 220) / 2;
		graphics.fill(0, 0, width, height, 0xA0000000);
		graphics.fill(left, top, left + 252, top + 220, 0xFF1B1A25);
		graphics.fill(left + 2, top + 2, left + 250, top + 218, 0xFF323041);
		graphics.drawString(font, Component.translatable(phase == Phase.JOBS
			? "create_biotech.gauge_craft.jobs_title" : "create_biotech.gauge_craft.title"),
			left + 15, top + 13, 0xFFFFFF, false);
		if (phase != Phase.JOBS) {
			graphics.renderItem(selected, left + 16, top + 32);
			graphics.drawString(font, font.plainSubstrByWidth(selected.getHoverName().getString(), 192),
				left + 39, top + 35, 0xFFFFFF, false);
		}
		if (phase == Phase.JOBS) {
			renderJobs(graphics, left, top);
		} else if (phase == Phase.SELECT) {
			graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.quantity"),
				left + 16, top + 52, 0xDDDDDD, false);
			graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.address",
				addressBox.getValue()), left + 16, top + 89, 0xBBBBBB, false);
			graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.address_hint"),
				left + 16, top + 104, 0xBBBBBB, false);
			if ("input".equals(previewStatus))
				graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.invalid"),
					left + 16, top + 114, 0xFF7777, false);
		} else if (phase == Phase.WAITING) {
			graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.planning"),
				left + 16, top + 92, 0xFFFFFF, false);
		} else {
			boolean knownStatus = canConfirmPreview() || previewStatus.equals("missing")
				|| previewStatus.equals("busy") || previewStatus.equals("expired") || previewStatus.equals("unavailable");
			graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.status." +
				(knownStatus ? previewStatus : "invalid")), left + 16, top + 70,
				canConfirmPreview() ? 0x9FE99F : 0xFF9999, false);
			if (!knownStatus)
				graphics.drawString(font, font.plainSubstrByWidth(previewStatus, 220), left + 16,
					top + 82, 0xFF9999, false);
			int shown = Math.min(6, Math.max(0, preview.size() - treeScroll));
			for (int i = 0; i < shown; i++) {
				GaugeCraftPlan.Line line = preview.get(treeScroll + i);
				int y = top + 96 + i * 13;
				int indent = Math.min(line.depth(), 10) * 8;
				String prefix = line.stocked() ? "✓ " : line.missing() ? "✕ " : "↳ ";
				String label = prefix + line.stack().getHoverName().getString() + " ×" + line.count();
				graphics.drawString(font, font.plainSubstrByWidth(label, 220 - indent),
					left + 17 + indent, y, line.missing() ? 0xFF7777 : line.stocked() ? 0xA0D9A0 : 0xFFFFFF,
					false);
			}
		}
		if (quantityBox.visible)
			quantityBox.render(graphics, mouseX, mouseY, partialTick);
		if (nextButton.visible)
			nextButton.render(graphics, mouseX, mouseY, partialTick);
		if (confirmButton.visible)
			confirmButton.render(graphics, mouseX, mouseY, partialTick);
		if (cancelJobButton.visible)
			cancelJobButton.render(graphics, mouseX, mouseY, partialTick);
		if (backButton.visible)
			backButton.render(graphics, mouseX, mouseY, partialTick);
		if (phase == Phase.JOBS) {
			for (Button button : jobTreeButtons)
				if (button.visible)
					button.render(graphics, mouseX, mouseY, partialTick);
			int row = jobRow(mouseX, mouseY);
			if (row >= 0 && mouseX < left + 192) {
				GaugeCraftJobs.Summary job = jobs.get(row);
				graphics.renderComponentTooltip(font, List.of(job.output().getHoverName(),
					jobDetail(job),
					Component.translatable("create_biotech.gauge_craft.progress", job.completed(), job.total()),
					Component.translatable(job.address().isBlank() ? "create_biotech.gauge_craft.address_hint"
						: "create_biotech.gauge_craft.address", job.address())), mouseX, mouseY);
			}
			for (Button button : jobTreeButtons)
				if (button.visible && button.isMouseOver(mouseX, mouseY))
					graphics.renderTooltip(font, Component.translatable("create_biotech.gauge_craft.view_tree"), mouseX, mouseY);
		}
	}

	private void renderJobs(GuiGraphics graphics, int left, int top) {
		graphics.drawString(font, Component.translatable("create_biotech.gauge_craft.jobs_count",
			jobs.size(), GaugeCraftJobs.MAX_ACTIVE_JOBS), left + 16, top + 30,
			jobs.size() >= GaugeCraftJobs.MAX_ACTIVE_JOBS ? 0xFF9999 : 0xBBBBBB, false);
		if (!jobsLoaded || jobs.isEmpty())
			graphics.drawString(font, Component.translatable(jobsLoaded
				? "create_biotech.gauge_craft.no_jobs" : "create_biotech.gauge_craft.loading_jobs"),
				left + 16, top + 64, 0xDDDDDD, false);
		for (int row = 0; row < Math.min(VISIBLE_JOBS, jobs.size() - jobsScroll); row++) {
			GaugeCraftJobs.Summary job = jobs.get(jobsScroll + row);
			int y = top + 46 + row * 30;
			graphics.fill(left + 12, y, left + 240, y + 28,
				job.id().equals(selectedJob) ? 0xFF64577D : 0xFF242330);
			graphics.renderItem(job.output(), left + 16, y + 6);
			String label = job.output().getHoverName().getString() + " ×" + job.count();
			graphics.drawString(font, font.plainSubstrByWidth(label, 150), left + 37, y + 4, 0xFFFFFF, false);
			String status = jobDetail(job).getString();
			graphics.drawString(font, font.plainSubstrByWidth(status, 150), left + 37, y + 16, 0xBBBBBB, false);
		}
		if (jobs.size() > VISIBLE_JOBS)
			graphics.drawString(font, (jobsScroll + 1) + "–" + Math.min(jobs.size(), jobsScroll + VISIBLE_JOBS)
				+ " / " + jobs.size(), left + 175, top + 169, 0xBBBBBB, false);
	}

	private Component jobDetail(GaugeCraftJobs.Summary job) {
		if (!job.currentOutput().isEmpty()
			&& ("processing".equals(job.status()) || "waiting_output".equals(job.status())))
			return Component.translatable("create_biotech.gauge_craft.current_step", job.currentOutput().getHoverName());
		return Component.translatable("create_biotech.gauge_craft.status." + job.status());
	}

	private int jobRow(double mouseX, double mouseY) {
		int left = (width - 252) / 2;
		int y = (height - 220) / 2 + 46;
		if (mouseX < left + 12 || mouseX >= left + 240 || mouseY < y || mouseY >= y + VISIBLE_JOBS * 30)
			return -1;
		int index = jobsScroll + (int) (mouseY - y) / 30;
		return index < jobs.size() ? index : -1;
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
		if (phase == Phase.TREE) {
			if (backButton.mouseClicked(mouseX, mouseY, button) || fitTreeButton.mouseClicked(mouseX, mouseY, button)
				|| compactTreeButton.mouseClicked(mouseX, mouseY, button) || fullTreeButton.mouseClicked(mouseX, mouseY, button))
				return true;
			jobTree.mouseClicked(mouseX, mouseY, button);
			return true;
		}
		if (phase == Phase.JOBS && button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			for (Button treeButton : jobTreeButtons)
				if (treeButton.visible && treeButton.mouseClicked(mouseX, mouseY, button))
					return true;
			int row = jobRow(mouseX, mouseY);
			if (row >= 0) {
				selectedJob = jobs.get(row).id();
				updateOverlayWidgets();
				return true;
			}
		}
		if (quantityBox.visible && quantityBox.mouseClicked(mouseX, mouseY, button))
			return true;
		if (nextButton.visible && nextButton.mouseClicked(mouseX, mouseY, button))
			return true;
		if (confirmButton.visible && confirmButton.mouseClicked(mouseX, mouseY, button))
			return true;
		if (cancelJobButton.visible && cancelJobButton.mouseClicked(mouseX, mouseY, button))
			return true;
		backButton.mouseClicked(mouseX, mouseY, button);
		return true;
	}

	@Override
	public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (phase == Phase.TREE) {
			jobTree.scroll(mouseX, mouseY, scrollY);
			return true;
		}
		if (phase == Phase.JOBS) {
			jobsScroll = Math.max(0, Math.min(Math.max(0, jobs.size() - VISIBLE_JOBS),
				jobsScroll - (int) Math.signum(scrollY)));
			updateOverlayWidgets();
			return true;
		}
		if (phase == Phase.PREVIEW) {
			treeScroll = Math.max(0, Math.min(Math.max(0, preview.size() - 6),
				treeScroll - (int) Math.signum(scrollY)));
			return true;
		}
		return phase != Phase.NONE || super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
	}

	@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dragX, double dragY) {
		if (phase == Phase.TREE) {
			jobTree.mouseDragged(dragX, dragY);
			return true;
		}
		return phase != Phase.NONE || super.mouseDragged(mouseX, mouseY, button, dragX, dragY);
	}

	@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		if (phase == Phase.TREE)
			jobTree.mouseReleased();
		return phase != Phase.NONE || super.mouseReleased(mouseX, mouseY, button);
	}

	@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		if (phase == Phase.NONE)
			return super.keyPressed(keyCode, scanCode, modifiers);
		if (keyCode == GLFW.GLFW_KEY_ESCAPE) {
			backFromOverlay();
			return true;
		}
		if (keyCode == GLFW.GLFW_KEY_TAB) {
			List<AbstractWidget> controls = new ArrayList<>();
			controls.add(quantityBox);
			controls.addAll(jobTreeButtons);
			controls.addAll(List.of(nextButton, confirmButton, cancelJobButton, compactTreeButton, fullTreeButton, fitTreeButton, backButton));
			controls.removeIf(widget -> !widget.visible || !widget.active);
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
		if (phase == Phase.TREE) {
			switch (keyCode) {
				case GLFW.GLFW_KEY_HOME, GLFW.GLFW_KEY_F -> jobTree.fit();
				case GLFW.GLFW_KEY_LEFT -> jobTree.pan(24, 0);
				case GLFW.GLFW_KEY_RIGHT -> jobTree.pan(-24, 0);
				case GLFW.GLFW_KEY_UP -> jobTree.pan(0, 24);
				case GLFW.GLFW_KEY_DOWN -> jobTree.pan(0, -24);
				default -> { }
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
		return phase == Phase.SELECT && quantityBox.keyPressed(keyCode, scanCode, modifiers);
	}

	@Override
	public boolean charTyped(char codePoint, int modifiers) {
		return phase == Phase.NONE ? super.charTyped(codePoint, modifiers)
			: phase == Phase.SELECT && quantityBox.charTyped(codePoint, modifiers);
	}

	@Override
	protected void containerTick() {
		super.containerTick();
		if (!((EndermanStockKeeperRequestMenu) getMenu()).supportsGaugeCrafting())
			return;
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
			areas.add(new Rect2i((width - 252) / 2, (height - 220) / 2, 252, 220));
		return areas;
	}
}
