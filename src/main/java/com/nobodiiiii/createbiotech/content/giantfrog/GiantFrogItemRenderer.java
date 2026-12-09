package com.nobodiiiii.createbiotech.content.giantfrog;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.foundation.render.GiantFrogVariantModel;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureItemRenderer;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureModels;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe.SequencedAssembly;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public final class GiantFrogItemRenderer extends MachineCreatureItemRenderer {
	private static final int ASSEMBLY_STEPS = 8;
	private static final float FINISHED_ITEM_SCALE = 1.9812f;

	public GiantFrogItemRenderer() {
		super(MachineCreatureModels.frog(), FINISHED_ITEM_SCALE);
	}

	@Override
	protected void prepareModel(ItemStack stack, boolean measuring) {
		GiantFrogVisual.prepareModel(model, false, 0);
	}

	@Override
	protected void renderModel(ItemStack stack, PoseStack poseStack, MultiBufferSource buffer, int light, int overlay) {
		model.renderAsItem(stack, poseStack, buffer, light, overlay,
			GiantFrogVariantModel.quads(GiantFrogVariant.fromStack(stack), null));
	}

	@Override
	protected float scaleFor(ItemStack stack, ItemDisplayContext displayContext) {
		float finishedScale = super.scaleFor(stack, displayContext);
		if (displayContext != ItemDisplayContext.GUI)
			finishedScale *= 2;
		if (!stack.is(CBItems.INCOMPLETE_GIANT_FROG.get()))
			return finishedScale;

		// The frog first appears on step 1, after the box receives its first filling.
		SequencedAssembly assembly = stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
		int step = assembly == null ? 1 : Mth.clamp(assembly.step(), 1, ASSEMBLY_STEPS);
		float growth = (step - 1f) / (ASSEMBLY_STEPS - 1);
		return Mth.lerp(growth, 1.0f, finishedScale);
	}
}
