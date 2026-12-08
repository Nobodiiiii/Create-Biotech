package com.nobodiiiii.createbiotech.client;

import java.util.List;

import javax.annotation.Nullable;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.ChunkRenderTypeSet;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.common.util.TriState;

/** Renders the actual casing or bars model, including its connected textures and particles. */
final class FrogPortalModel extends BakedModelWrapper<BakedModel> {
	private static final ModelProperty<Material> MATERIAL = new ModelProperty<>();

	FrogPortalModel(BakedModel originalModel) {
		super(originalModel);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter view, BlockPos pos, BlockState state, ModelData data) {
		BlockState material = state.getAppearance(view, pos, Direction.UP, null, null);
		BakedModel model = Minecraft.getInstance().getBlockRenderer().getBlockModel(material);
		ModelData materialData = model.getModelData(view, pos, material, data);
		return data.derive().with(MATERIAL, new Material(material, model, materialData)).build();
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		Material material = data.get(MATERIAL);
		return material == null ? super.getQuads(state, side, random, data, renderType)
			: material.model().getQuads(material.state(), side, random, material.data(), renderType);
	}

	@Override
	public ChunkRenderTypeSet getRenderTypes(BlockState state, RandomSource random, ModelData data) {
		Material material = data.get(MATERIAL);
		return material == null ? super.getRenderTypes(state, random, data)
			: material.model().getRenderTypes(material.state(), random, material.data());
	}

	@Override
	public TriState useAmbientOcclusion(BlockState state, ModelData data, RenderType renderType) {
		Material material = data.get(MATERIAL);
		return material == null ? super.useAmbientOcclusion(state, data, renderType)
			: material.model().useAmbientOcclusion(material.state(), material.data(), renderType);
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		Material material = data.get(MATERIAL);
		return material == null ? super.getParticleIcon(data) : material.model().getParticleIcon(material.data());
	}

	private record Material(BlockState state, BakedModel model, ModelData data) {}
}
