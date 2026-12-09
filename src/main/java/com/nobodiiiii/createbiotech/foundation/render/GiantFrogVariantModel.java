package com.nobodiiiii.createbiotech.foundation.render;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogVariant;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Applies the vanilla frog textures to the original baked UVs. */
public final class GiantFrogVariantModel {
	private static final RendererReloadCache<GiantFrogVariant, Map<PartialModel, List<BakedQuad>>> QUADS =
		new RendererReloadCache<>(GiantFrogVariantModel::bakeQuads);
	private static final RendererReloadCache<GiantFrogVariant, Map<PartialModel, Model>> MODELS =
		new RendererReloadCache<>(variant -> GiantFrogCasingModel.bakeModels(QUADS.get(variant)));

	private GiantFrogVariantModel() {}

	public static Map<PartialModel, List<BakedQuad>> quads(GiantFrogVariant variant, @Nullable Block casing) {
		if (casing != null)
			return GiantFrogCasingModel.quads(casing);
		return variant == GiantFrogVariant.TEMPERATE ? Map.of() : QUADS.get(variant);
	}

	public static Map<PartialModel, Model> models(GiantFrogVariant variant, @Nullable Block casing) {
		if (casing != null)
			return GiantFrogCasingModel.models(casing);
		return variant == GiantFrogVariant.TEMPERATE ? Map.of() : MODELS.get(variant);
	}

	private static Map<PartialModel, List<BakedQuad>> bakeQuads(GiantFrogVariant variant) {
		TextureAtlasSprite texture = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS)
			.apply(variant.spriteId());
		Map<PartialModel, List<BakedQuad>> replacements = new HashMap<>();
		for (MachineCreatureModel.Part part : MachineCreatureModels.frog().parts()) {
			if (part.isEmpty())
				continue;
			PartialModel partial = part.partial();
			List<BakedQuad> source = partial.get().getQuads(null, null, RandomSource.create(42), ModelData.EMPTY, null);
			replacements.put(partial, retexture(source, texture));
		}
		return Map.copyOf(replacements);
	}

	private static List<BakedQuad> retexture(List<BakedQuad> quads, TextureAtlasSprite texture) {
		return quads.stream().map(quad -> retexture(quad, texture)).toList();
	}

	private static BakedQuad retexture(BakedQuad quad, TextureAtlasSprite texture) {
		TextureAtlasSprite source = quad.getSprite();
		if (!GiantFrogVariant.TEMPERATE.spriteId().equals(source.contents().name()))
			return quad;

		int[] vertices = quad.getVertices().clone();
		for (int vertex = 0; vertex < 4; vertex++) {
			float u = source.getUOffset(BakedQuadHelper.getU(vertices, vertex));
			float v = source.getVOffset(BakedQuadHelper.getV(vertices, vertex));
			BakedQuadHelper.setU(vertices, vertex, texture.getU(u));
			BakedQuadHelper.setV(vertices, vertex, texture.getV(v));
		}
		return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), texture, quad.isShade(),
			quad.hasAmbientOcclusion());
	}

	public static final class FactoryItem extends BakedModelWrapper<BakedModel> {
		private final Map<GiantFrogVariant, TextureAtlasSprite> textures;
		private final Map<ItemPasses, List<BakedModel>> passes = new ConcurrentHashMap<>();

		public FactoryItem(BakedModel model, Map<GiantFrogVariant, TextureAtlasSprite> textures) {
			super(model);
			this.textures = textures;
		}

		@Override
		public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean leftHanded) {
			BakedModel transformed = originalModel.applyTransform(context, poseStack, leftHanded);
			return transformed == originalModel ? this : new FactoryItem(transformed, textures);
		}

		@Override
		public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
			List<BakedModel> originalPasses = originalModel.getRenderPasses(stack, fabulous);
			GiantFrogVariant variant = GiantFrogVariant.fromStack(stack);
			TextureAtlasSprite texture = textures.get(variant);
			if (texture == null)
				return originalPasses;
			return passes.computeIfAbsent(new ItemPasses(variant, originalPasses), key -> key.models().stream()
				.<BakedModel>map(model -> new BakedModelWrapper<BakedModel>(model) {
					private final Map<List<BakedQuad>, List<BakedQuad>> quads = new ConcurrentHashMap<>();

					@Override
					public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
						RandomSource random) {
						return quads.computeIfAbsent(super.getQuads(state, side, random),
							source -> retexture(source, texture));
					}
				}).toList());
		}

		private record ItemPasses(GiantFrogVariant variant, List<BakedModel> models) {}
	}
}
