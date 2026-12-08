package com.nobodiiiii.createbiotech.content.giantfrog;

import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureItemRenderer;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureModels;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe.SequencedAssembly;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

public final class GiantFrogItemRenderer extends MachineCreatureItemRenderer {
	private static final int STEPS_PER_ROUND = 2;
	private static final int ROUNDS = 4;
	private static final float SCALE_PER_ROUND = 0.11f;

	public GiantFrogItemRenderer() {
		super(MachineCreatureModels.frog(), 0.83f);
	}

	@Override
	protected void prepareModel(ItemStack stack, boolean measuring) {
		GiantFrogVisual.prepareModel(model, false, 0);
	}

	@Override
	protected float scaleFor(ItemStack stack) {
		// The finished frog has no assembly progress component.
		if (stack.is(CBItems.GIANT_FROG.get()))
			return super.scaleFor(stack) + ROUNDS * SCALE_PER_ROUND;

		SequencedAssembly assembly = stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
		int completedRounds = assembly == null ? 0 : Mth.clamp(assembly.step() / STEPS_PER_ROUND, 0, ROUNDS);
		return super.scaleFor(stack) + completedRounds * SCALE_PER_ROUND;
	}
}
