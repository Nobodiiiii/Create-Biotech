package com.nobodiiiii.createbiotech.content.giantfrog;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyItem;
import com.simibubi.create.content.processing.sequenced.SequencedAssemblyRecipe.SequencedAssembly;

import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

public final class IncompleteGiantFrogItem extends SequencedAssemblyItem {
	private final ResourceLocation temperateRecipe;

	public IncompleteGiantFrogItem(Properties properties, String recipeName) {
		super(properties);
		temperateRecipe = CreateBiotech.asResource("sequenced_assembly/" + recipeName);
	}

	@Override
	public void verifyComponentsAfterLoad(ItemStack stack) {
		super.verifyComponentsAfterLoad(stack);

		// The previous implementation could store any frog variant under the original recipe ID.
		SequencedAssembly assembly = stack.get(AllDataComponents.SEQUENCED_ASSEMBLY);
		if (assembly == null || !temperateRecipe.equals(assembly.id()))
			return;
		GiantFrogVariant variant = GiantFrogVariant.fromStack(stack);
		if (variant != GiantFrogVariant.TEMPERATE) {
			ResourceLocation recipe = temperateRecipe.withSuffix("_" + variant.getSerializedName());
			stack.set(AllDataComponents.SEQUENCED_ASSEMBLY,
				new SequencedAssembly(recipe, assembly.step(), assembly.progress()));
		}
	}
}
