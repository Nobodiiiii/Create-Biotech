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
	private static final int STEPS_PER_ROUND = 2;
	private static final int ROUNDS = 4;
	private static final float SCALE_PER_ROUND = 0.11f;
	private static final float ITEM_SCALE_MULTIPLIER = 1.56f;

	public GiantFrogItemRenderer() {
		super(MachineCreatureModels.frog(), 0.83f);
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
		int completedRounds = ROUNDS;
		if (stack.is(CBItems.INCOMPLETE_GIANT_FROG.get())) {
			SequencedAssembly assembly = stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
			completedRounds = assembly == null ? 0 : Mth.clamp(assembly.step() / STEPS_PER_ROUND, 0, ROUNDS);
		}
		float scale = (super.scaleFor(stack, displayContext) + completedRounds * SCALE_PER_ROUND) * ITEM_SCALE_MULTIPLIER;
		return displayContext == ItemDisplayContext.GUI ? scale : scale * 2;
	}
}
