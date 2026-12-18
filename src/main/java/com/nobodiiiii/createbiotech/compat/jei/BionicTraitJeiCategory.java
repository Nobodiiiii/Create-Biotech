package com.nobodiiiii.createbiotech.compat.jei;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.entity.trait.BionicTrait;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBItems;

import mezz.jei.api.constants.VanillaTypes;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.placement.VerticalAlignment;
import mezz.jei.api.gui.widgets.IRecipeExtrasBuilder;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.AbstractRecipeCategory;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.FormattedText;
import net.minecraft.network.chat.Style;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.EntityType;

/** Trait icon and name beside right-aligned info icons, followed by the effect and donor grid. */
public class BionicTraitJeiCategory extends AbstractRecipeCategory<BionicTrait> {
	public static final RecipeType<BionicTrait> TYPE =
		RecipeType.create(CreateBiotech.MOD_ID, "bionic_traits", BionicTrait.class);
	static final int WIDTH = 170;
	static final int HEIGHT = 125;
	static final int SLOT_SIZE = 18;
	static final int NAME_X = SLOT_SIZE + 4;
	static final int TEXT_Y = 22;
	static final int DONORS_Y = HEIGHT - BionicTraitDonorWidget.HEIGHT;
	static final int TEXT_HEIGHT = DONORS_Y - TEXT_Y - 6;
	/** Matches the line spacing used by JEI's text and scroll-box widgets. */
	static final int LINE_SPACING = 2;
	final IDrawable slotBackground;
	private final @Nullable List<EntityType<?>> previewDonors;

	public BionicTraitJeiCategory(IGuiHelper guiHelper) {
		this(guiHelper, null);
	}

	BionicTraitJeiCategory(IGuiHelper guiHelper, @Nullable List<EntityType<?>> previewDonors) {
		super(TYPE, Component.translatable("create_biotech.jei.traits"),
			guiHelper.createDrawableIngredient(VanillaTypes.ITEM_STACK, new ItemStack(CBItems.SURGERY_GUIDE.get())),
			WIDTH, HEIGHT);
		slotBackground = guiHelper.getSlotDrawable();
		this.previewDonors = previewDonors == null ? null : List.copyOf(previewDonors);
	}

	@Override
	public void setRecipe(IRecipeLayoutBuilder builder, BionicTrait trait, IFocusGroup focuses) {
		addLookupSlots(builder, trait, RecipeIngredientRole.INPUT);
		// The donor widget fills these display-only slots from its selected result list.
		if (!showDonors())
			return;
		for (int slot = 0; slot < BionicTraitDonorWidget.PAGE_SIZE; slot++)
			builder.addSlot(RecipeIngredientRole.RENDER_ONLY).setStandardSlotBackground();
	}

	static void addLookupSlots(IRecipeLayoutBuilder builder, BionicTrait trait, RecipeIngredientRole usageRole) {
		builder.addSlot(usageRole).setPosition(1, 1)
			.setStandardSlotBackground()
			.addIngredient(BionicTraitJeiIngredient.TYPE, trait);
		// Both recipe and use lookups on the virtual entry lead to its information page.
		builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT)
			.addIngredient(BionicTraitJeiIngredient.TYPE, trait);
		builder.addInvisibleIngredients(usageRole)
			.addItemStack(new ItemStack(CBItems.SURGICAL_TABLE.get()));
	}

	@Override
	public void createRecipeExtras(IRecipeExtrasBuilder builder, BionicTrait trait, IFocusGroup focuses) {
		int infoX = WIDTH - BionicTraitInfoWidget.width(trait) - 1;
		builder.addWidget(new BionicTraitInfoWidget(trait, infoX, 0));
		builder.addText(BionicTraitJeiIngredient.name(trait).copy().withStyle(ChatFormatting.BOLD),
				infoX - NAME_X - 4, SLOT_SIZE)
			.setPosition(NAME_X, 0)
			.setTextAlignment(VerticalAlignment.CENTER);
		List<FormattedText> text = BionicTraitJeiText.description(trait);
		var slots = builder.getRecipeSlots().getSlots(RecipeIngredientRole.RENDER_ONLY);
		boolean showDonors = showDonors()
			&& slots.size() == BionicTraitDonorWidget.PAGE_SIZE;
		int textHeight = showDonors ? TEXT_HEIGHT : HEIGHT - TEXT_Y;
		// Keep the scrollbar only for overflowing descriptions and acquisition conditions.
		if (fits(text, textHeight))
			builder.addText(text, WIDTH, textHeight).setPosition(0, TEXT_Y);
		else
			builder.addScrollBoxWidget(WIDTH, textHeight, 0, TEXT_Y).setContents(text);
		if (!showDonors)
			return;
		BionicTraitDonorWidget donors = new BionicTraitDonorWidget(trait, DONORS_Y, slots, slotBackground, previewDonors);
		builder.addSlottedWidget(donors, slots);
		builder.addInputHandler(donors);
	}

	@Override
	public ResourceLocation getRegistryName(BionicTrait trait) {
		return BionicTraitJeiIngredient.id(trait);
	}

	final boolean showDonors() {
		return previewDonors != null || CBConfigs.CLIENT.showBionicTraitDonorsInJei.get();
	}

	/** Wraps exactly like JEI's text widgets at the full category width. */
	private static boolean fits(List<FormattedText> text, int height) {
		var font = Minecraft.getInstance().font;
		int lines = text.stream().mapToInt(line -> font.getSplitter().splitLines(line, WIDTH, Style.EMPTY).size()).sum();
		return lines * (font.lineHeight + LINE_SPACING) - LINE_SPACING <= height;
	}
}
