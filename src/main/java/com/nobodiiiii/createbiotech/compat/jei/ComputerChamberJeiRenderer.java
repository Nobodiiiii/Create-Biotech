package com.nobodiiiii.createbiotech.compat.jei;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerChamberBlock;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.compat.jei.category.animations.AnimatedKinetics;
import com.simibubi.create.foundation.gui.AllGuiTextures;

import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;

public final class ComputerChamberJeiRenderer {
	private static final int SCALE = 17;

	private ComputerChamberJeiRenderer() {}

	public static boolean render(GuiGraphics graphics, IRecipeSlotsView slots) {
		ItemStack input = slots.getSlotViews().getFirst().getDisplayedItemStack().orElse(ItemStack.EMPTY);
		ComputerChamberBlock chamber = CBBlocks.EMPTY_COMPUTER.get();
		if (!input.is(chamber.asItem()))
			return false;

		// Create normally draws only the default state. Face the lever towards the viewer on both halves.
		BlockState lower = chamber.defaultBlockState().setValue(ComputerChamberBlock.FACING, Direction.SOUTH);
		BlockState upper = lower.setValue(ComputerChamberBlock.HALF, DoubleBlockHalf.UPPER);
		AllGuiTextures.JEI_SHADOW.render(graphics, 62, 47);
		AllGuiTextures.JEI_DOWN_ARROW.render(graphics, 74, 2);
		AnimatedKineticsWithEntities.renderScene(graphics, 77, 51, () -> {
			AnimatedKinetics.defaultBlockElement(lower).scale(SCALE).render(graphics);
			AnimatedKinetics.defaultBlockElement(upper).atLocal(0, -1, 0).scale(SCALE).render(graphics);
		});
		return true;
	}
}
