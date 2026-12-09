package com.nobodiiiii.createbiotech.client;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

final class GiantFrogParticleModel extends BakedModelWrapper<BakedModel> {
	private static final ModelProperty<Block> CASING = new ModelProperty<>();

	GiantFrogParticleModel(BakedModel originalModel) {
		super(originalModel);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		Block casing = GiantFrogBlock.getCasing(state, level, pos);
		return casing == null ? data : data.derive().with(CASING, casing).build();
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		Block casing = data.get(CASING);
		return casing == null ? super.getParticleIcon(data) : Minecraft.getInstance().getBlockRenderer()
			.getBlockModel(casing.defaultBlockState()).getParticleIcon(ModelData.EMPTY);
	}

	static int particleColor(BlockState state, @Nullable BlockAndTintGetter level, @Nullable BlockPos pos,
		int tintIndex) {
		Block casing = level == null || pos == null ? null : GiantFrogBlock.getCasing(state, level, pos);
		return casing == null ? FrogStomachWallColors.color(state.getValue(GiantFrogBlock.VARIANT))
			: Minecraft.getInstance().getBlockColors().getColor(casing.defaultBlockState(), level, pos, tintIndex);
	}
}
