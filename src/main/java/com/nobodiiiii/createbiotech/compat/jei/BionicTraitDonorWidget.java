package com.nobodiiiii.createbiotech.compat.jei;

import java.util.List;
import java.util.Optional;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.client.BionicTraitDonorIndex;
import com.nobodiiiii.createbiotech.entity.trait.BionicTrait;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBItems;

import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.ingredient.IRecipeSlotDrawable;
import mezz.jei.api.gui.inputs.IJeiInputHandler;
import mezz.jei.api.gui.inputs.RecipeSlotUnderMouse;
import mezz.jei.api.gui.widgets.ISlottedRecipeWidget;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenPosition;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemLore;

/** Inventory-sized creature previews with the captured slime item's GUI transform. */
final class BionicTraitDonorWidget implements ISlottedRecipeWidget, IJeiInputHandler {
	private static final int WIDTH = BionicTraitJeiCategory.WIDTH;
	private static final int COLUMNS = 9;
	private static final int CELL = 18;
	private static final int GRID_X = (WIDTH - COLUMNS * CELL) / 2;
	private static final int GRID_Y = 13;
	static final int HEIGHT = GRID_Y + CELL;
	static final int PAGE_SIZE = COLUMNS;
	private final BionicTrait trait;
	private final int y;
	private final List<IRecipeSlotDrawable> slots;
	private final @Nullable BionicTraitPageButtons buttons;
	private final IDrawable slotBackground;
	private final @Nullable List<EntityType<?>> previewDonors;
	private final EntityType<?>[] displayedTypes = new EntityType<?>[PAGE_SIZE];
	private final ItemStack[] displayedItems = new ItemStack[PAGE_SIZE];
	private int page;
	private int visibleCount;
	private long donorRevision = -1;

	static BionicTraitDonorWidget forJemi(BionicTrait trait, int y, IDrawable slotBackground) {
		return new BionicTraitDonorWidget(trait, y, List.of(), slotBackground, null);
	}

	BionicTraitDonorWidget(BionicTrait trait, int y, List<IRecipeSlotDrawable> slots, IDrawable slotBackground,
		@Nullable List<EntityType<?>> previewDonors) {
		this.trait = trait;
		this.y = y;
		this.slots = List.copyOf(slots);
		this.slotBackground = slotBackground;
		this.previewDonors = previewDonors == null ? null : List.copyOf(previewDonors);
		// JEMI has no drawable slots for a slotted widget. Draw the same previews with local controls.
		buttons = slots.isEmpty() ? new BionicTraitPageButtons(WIDTH - BionicTraitPageButtons.WIDTH - 2, 0,
			this::turnPage) : null;
		for (int cell = 0; cell < PAGE_SIZE; cell++) {
			displayedItems[cell] = ItemStack.EMPTY;
			if (!slots.isEmpty())
				this.slots.get(cell).setPosition(GRID_X + cell * CELL + 1, GRID_Y + 1);
		}
	}

	@Override
	public ScreenPosition getPosition() { return new ScreenPosition(0, y); }
	@Override
	public ScreenRectangle getArea() { return new ScreenRectangle(0, y, WIDTH, HEIGHT); }

	@Override
	public void drawWidget(GuiGraphics graphics, double mouseX, double mouseY) {
		if (previewDonors == null)
			BionicTraitDonorIndex.requestIfNeeded();
		if (!enabled()) {
			updateSlots(List.of());
			return;
		}
		List<EntityType<?>> donors = donors();
		updateSlots(donors);
		var font = Minecraft.getInstance().font;
		graphics.drawString(font, tr("title"), 2, 1, 0x303030, false);
		int start = page * PAGE_SIZE;
		int end = Math.min(start + PAGE_SIZE, donors.size());
		Component counter = tr("page", donors.isEmpty() ? 0 : start + 1, end, donors.size());
		boolean hasFailures = previewDonors == null && BionicTraitDonorIndex.failures() > 0;
		int right = WIDTH - 2;
		if (buttons != null && donors.size() > PAGE_SIZE) {
			buttons.draw(graphics, mouseX, mouseY, page, lastPage(donors));
			right -= BionicTraitPageButtons.WIDTH + 3;
		}
		int counterRight = hasFailures ? right - 10 : right;
		graphics.drawString(font, counter, counterRight - font.width(counter), 1, 0x606060, false);
		if (hasFailures)
			graphics.drawString(font, "!", right - 7, 1, 0xA06020, false);
		if (donors.isEmpty()) {
			graphics.drawString(font, tr(previewDonors != null || BionicTraitDonorIndex.complete() ? "empty" : "waiting"),
				GRID_X, GRID_Y + (CELL - font.lineHeight) / 2, 0x606060, false);
			return;
		}
		int hovered = slots.isEmpty() ? hoveredCell(mouseX, mouseY) : -1;
		for (int cell = 0; cell < COLUMNS; cell++) {
			int x = GRID_X + cell * CELL;
			int top = GRID_Y;
			slotBackground.draw(graphics, x, top);
			if (cell >= visibleCount)
				continue;
			graphics.renderItem(displayedItems[cell], x + 1, top + 1);
			if (cell == hovered)
				graphics.fill(RenderType.guiOverlay(), x + 1, top + 1, x + CELL - 1, top + CELL - 1, 0x80FFFFFF);
			else if (!slots.isEmpty() && slots.get(cell).isMouseOver(mouseX, mouseY))
				slots.get(cell).drawHighlight(graphics, 0x80FFFFFF);
		}
	}

	@Override
	public void getTooltip(ITooltipBuilder tooltip, double mouseX, double mouseY) {
		if (!enabled())
			return;
		if (mouseX < 0 || mouseX >= WIDTH || mouseY < 0 || mouseY >= HEIGHT)
			return;
		if (mouseY < GRID_Y) {
			tooltip.add(tr(buttons == null ? "scroll" : "source"));
			if (previewDonors == null && !BionicTraitDonorIndex.complete())
				tooltip.add(tr("loading", BionicTraitDonorIndex.checked(), BionicTraitDonorIndex.total()));
			if (previewDonors == null && BionicTraitDonorIndex.failures() > 0)
				tooltip.add(tr("incomplete", BionicTraitDonorIndex.failures()));
		} else if (buttons != null) {
			int cell = hoveredCell(mouseX, mouseY);
			if (cell >= 0) {
				ItemStack stack = displayedItems[cell];
				tooltip.add(stack.getHoverName());
				tooltip.addAll(stack.getOrDefault(DataComponents.LORE, ItemLore.EMPTY).lines());
			}
		}
	}

	private int hoveredCell(double mouseX, double mouseY) {
		if (mouseY < GRID_Y + 1 || mouseY >= GRID_Y + CELL - 1)
			return -1;
		for (int cell = 0; cell < visibleCount; cell++) {
			int x = GRID_X + cell * CELL;
			if (mouseX >= x + 1 && mouseX < x + CELL - 1)
				return cell;
		}
		return -1;
	}

	@Override
	public Optional<RecipeSlotUnderMouse> getSlotUnderMouse(double mouseX, double mouseY) {
		if (slots.isEmpty() || !enabled())
			return Optional.empty();
		updateSlots(donors());
		for (int cell = 0; cell < visibleCount; cell++) {
			IRecipeSlotDrawable slot = slots.get(cell);
			if (slot.isMouseOver(mouseX, mouseY))
				return Optional.of(new RecipeSlotUnderMouse(slot, getPosition()));
		}
		return Optional.empty();
	}

	private void updateSlots(List<EntityType<?>> donors) {
		long revision = previewDonors == null ? BionicTraitDonorIndex.revision() : 0;
		page = Math.min(page, lastPage(donors));
		int start = page * PAGE_SIZE;
		visibleCount = Math.min(PAGE_SIZE, donors.size() - start);
		for (int cell = 0; cell < PAGE_SIZE; cell++) {
			EntityType<?> type = cell < visibleCount ? donors.get(start + cell) : null;
			if (displayedTypes[cell] != type || donorRevision != revision) {
				displayedTypes[cell] = type;
				displayedItems[cell] = type == null ? ItemStack.EMPTY
					: CBItems.BIONIC_DONOR_PREVIEW.get().createStack(type);
				if (type != null) {
					// Native item tooltip content stays below the name and above JEI's mod name.
					List<Component> lines = List.of(BionicTraitJeiText.donorTooltip(trait, type));
					displayedItems[cell].set(DataComponents.LORE, new ItemLore(lines, lines));
				}
			}
			if (slots.isEmpty())
				continue;
			IRecipeSlotDrawable slot = slots.get(cell);
			ItemStack stack = displayedItems[cell];
			if (!ItemStack.isSameItemSameComponents(slot.getDisplayedItemStack().orElse(ItemStack.EMPTY), stack)) {
				slot.clearDisplayOverrides();
				if (!stack.isEmpty())
					slot.createDisplayOverrides().addItemStack(stack);
			}
		}
		donorRevision = revision;
	}

	@Override
	public boolean handleMouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
		if (!enabled() || scrollY == 0)
			return false;
		turnPage(scrollY > 0 ? -1 : 1);
		return true;
	}

	boolean click(double mouseX, double mouseY) {
		return buttons != null && enabled() && donors().size() > PAGE_SIZE && buttons.click(mouseX, mouseY);
	}

	private void turnPage(int step) {
		page = Math.clamp(page + step, 0, lastPage(donors()));
	}

	private static int lastPage(List<?> donors) { return Math.max(0, (donors.size() - 1) / PAGE_SIZE); }
	private List<EntityType<?>> donors() {
		return previewDonors == null ? BionicTraitDonorIndex.donors(trait) : previewDonors;
	}

	private boolean enabled() {
		return previewDonors != null || CBConfigs.CLIENT.showBionicTraitDonorsInJei.get();
	}

	private static Component tr(String key, Object... args) {
		return Component.translatable("create_biotech.jei.trait.donors." + key, args);
	}
}
