package com.nobodiiiii.createbiotech.compat.jei;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.platform.InputConstants;
import com.nobodiiiii.createbiotech.entity.trait.BionicTrait;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitRegistry;

import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.gui.widgets.IRecipeWidget;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.util.FormattedCharSequence;

/** EMI's JEI bridge forwards category draw, tooltip and click callbacks but cannot host JEI's slotted widgets. */
final class BionicTraitJemiCategory extends BionicTraitJeiCategory {
	private final Map<BionicTrait, Page> pages = new HashMap<>();
	private List<BionicTrait> catalog;
	private Language language;
	private boolean donorsEnabled;

	BionicTraitJemiCategory(IGuiHelper guiHelper) {
		super(guiHelper);
	}

	@Override
	public void setRecipe(IRecipeLayoutBuilder builder, BionicTrait trait, IFocusGroup focuses) {
		// EMI indexes catalysts for uses without treating the page as a recipe that consumes its own output.
		addLookupSlots(builder, trait, RecipeIngredientRole.CATALYST);
	}

	@Override
	public void createRecipeExtras(IRecipeExtrasBuilder builder, BionicTrait trait, IFocusGroup focuses) {
		// JEMI 1.1.24 supplies a null slot view here. All non-ingredient content is drawn below.
	}

	@Override
	public void draw(BionicTrait trait, IRecipeSlotsView slots, GuiGraphics graphics, double mouseX, double mouseY) {
		page(trait).draw(graphics, mouseX, mouseY);
	}

	@Override
	public void getTooltip(ITooltipBuilder tooltip, BionicTrait trait, IRecipeSlotsView slots, double mouseX, double mouseY) {
		page(trait).getTooltip(tooltip, mouseX, mouseY);
	}

	@Override
	@SuppressWarnings("removal") // JEMI forwards clicks here instead of dispatching JEI input handlers.
	public boolean handleInput(BionicTrait trait, double mouseX, double mouseY, InputConstants.Key input) {
		return input.getType() == InputConstants.Type.MOUSE && input.getValue() == InputConstants.MOUSE_BUTTON_LEFT
			&& page(trait).click(mouseX, mouseY);
	}

	private Page page(BionicTrait recipe) {
		// One category can draw several traits in the same frame. Each catalog publishes a new immutable list.
		var current = BionicTraitRegistry.clientTraits();
		boolean enabled = showDonors();
		if (catalog != current || language != Language.getInstance() || donorsEnabled != enabled) {
			pages.clear();
			catalog = current;
			language = Language.getInstance();
			donorsEnabled = enabled;
		}
		BionicTrait trait = BionicTraitRegistry.clientTrait(recipe.id());
		return pages.computeIfAbsent(trait != null ? trait : recipe, Page::new);
	}

	private final class Page {
		private final Component name;
		private final FormattedCharSequence title;
		private final boolean clipped;
		private final BionicTraitInfoWidget info;
		private final @Nullable BionicTraitDonorWidget donors;
		private final List<FormattedCharSequence> lines;
		private final int lineStep;
		private final int linesPerPage;
		private final int buttonsY;
		private final @Nullable BionicTraitPageButtons buttons;
		private int textPage;

		Page(BionicTrait trait) {
			var font = Minecraft.getInstance().font;
			int infoX = WIDTH - BionicTraitInfoWidget.width(trait) - 1;
			info = new BionicTraitInfoWidget(trait, infoX, 0);
			name = BionicTraitJeiIngredient.name(trait).copy().withStyle(ChatFormatting.BOLD);
			int nameWidth = infoX - NAME_X - 4;
			clipped = font.width(name) > nameWidth;
			title = clipped ? language.getVisualOrder(FormattedText.composite(
				font.substrByWidth(name, nameWidth - font.width(CommonComponents.ELLIPSIS)), CommonComponents.ELLIPSIS))
				: name.getVisualOrderText();

			donors = donorsEnabled ? BionicTraitDonorWidget.forJemi(trait, DONORS_Y, slotBackground) : null;
			lines = BionicTraitJeiText.description(trait).stream().flatMap(text -> font.split(text, WIDTH).stream()).toList();
			lineStep = font.lineHeight + LINE_SPACING;
			int textHeight = donorsEnabled ? TEXT_HEIGHT : HEIGHT - TEXT_Y;
			buttonsY = (donorsEnabled ? DONORS_Y - 3 : HEIGHT) - BionicTraitPageButtons.SIZE;
			if (lines.size() * lineStep - LINE_SPACING > textHeight) {
				linesPerPage = Math.max(1, (buttonsY - TEXT_Y) / lineStep);
				buttons = new BionicTraitPageButtons(WIDTH - BionicTraitPageButtons.WIDTH - 2, buttonsY,
					step -> textPage = Math.clamp(textPage + step, 0, lastPage()));
			} else {
				linesPerPage = Math.max(1, lines.size());
				buttons = null;
			}
		}

		private int lastPage() {
			return (lines.size() - 1) / linesPerPage;
		}

		void draw(GuiGraphics graphics, double mouseX, double mouseY) {
			var font = Minecraft.getInstance().font;
			graphics.drawString(font, title, NAME_X, (SLOT_SIZE - font.lineHeight) / 2, 0x303030, false);
			drawWidget(info, graphics, mouseX, mouseY);
			int start = textPage * linesPerPage;
			for (int i = 0; i < linesPerPage && start + i < lines.size(); i++)
				graphics.drawString(font, lines.get(start + i), 0, TEXT_Y + i * lineStep, 0x303030, false);
			if (buttons != null) {
				String counter = (textPage + 1) + " / " + (lastPage() + 1);
				graphics.drawString(font, counter, WIDTH - BionicTraitPageButtons.WIDTH - 5 - font.width(counter),
					buttonsY + 1, 0x606060, false);
				buttons.draw(graphics, mouseX, mouseY, textPage, lastPage());
			}
			if (donors != null)
				drawWidget(donors, graphics, mouseX, mouseY);
		}

		void getTooltip(ITooltipBuilder tooltip, double mouseX, double mouseY) {
			int infoX = info.getPosition().x();
			if (clipped && mouseX >= NAME_X && mouseX < infoX && mouseY >= 0 && mouseY < SLOT_SIZE)
				tooltip.add(name);
			info.getTooltip(tooltip, mouseX - infoX, mouseY);
			if (donors != null)
				donors.getTooltip(tooltip, mouseX, mouseY - DONORS_Y);
		}

		boolean click(double mouseX, double mouseY) {
			return buttons != null && buttons.click(mouseX, mouseY)
				|| donors != null && donors.click(mouseX, mouseY - DONORS_Y);
		}
	}

	private static void drawWidget(IRecipeWidget widget, GuiGraphics graphics, double mouseX, double mouseY) {
		var pos = widget.getPosition();
		graphics.pose().pushPose();
		try {
			graphics.pose().translate(pos.x(), pos.y(), 0);
			widget.drawWidget(graphics, mouseX - pos.x(), mouseY - pos.y());
		} finally {
			graphics.pose().popPose();
		}
	}
}
