package com.nobodiiiii.createbiotech.foundation.render;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.Create;
import com.simibubi.create.foundation.block.connected.AllCTTypes;
import com.simibubi.create.foundation.block.connected.ConnectedTextureBehaviour.CTContext;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Remaps the casing tiles on the Minecraft JSON parts to the installed material. */
public final class GiantFrogCasingModel {
	public static final PartialModel BELT_SUPPORT = PartialModel.of(
		CreateBiotech.asResource("block/machine_creature/frog_casing/belt_support"));
	private static final ResourceLocation TEMPLATE_TEXTURE = Create.asResource("block/andesite_casing_connected");
	private static final int TEMPLATE_SHEET_SIZE = AllCTTypes.OMNIDIRECTIONAL.getSheetSize();
	private static final Map<Integer, CTContext> TEMPLATE_CONNECTIONS = templateConnections();
	private static final RendererReloadCache<Block, Map<PartialModel, List<BakedQuad>>> QUADS =
		new RendererReloadCache<>(GiantFrogCasingModel::bakeQuads);
	private static final RendererReloadCache<Block, Map<PartialModel, Model>> MODELS =
		new RendererReloadCache<>(casing -> bakeModels(quads(casing)));
	private static final RendererReloadCache<Block, List<BakedQuad>> BELT_SUPPORT_QUADS =
		new RendererReloadCache<>(casing -> remapQuads(BELT_SUPPORT.get(), casingTextures(casing, false)));

	private GiantFrogCasingModel() {}

	public static Map<PartialModel, List<BakedQuad>> quads(@Nullable Block casing) {
		return casing == null ? Map.of() : QUADS.get(casing);
	}

	public static Map<PartialModel, Model> models(@Nullable Block casing) {
		return casing == null ? Map.of() : MODELS.get(casing);
	}

	public static void renderBeltSupport(Block casing, PoseStack pose, MultiBufferSource buffer, int light) {
		var consumer = buffer.getBuffer(Sheets.cutoutBlockSheet());
		for (BakedQuad quad : BELT_SUPPORT_QUADS.get(casing))
			consumer.putBulkData(pose.last(), quad, 1, 1, 1, 1, light, OverlayTexture.NO_OVERLAY);
	}

	private static Map<PartialModel, List<BakedQuad>> bakeQuads(Block casing) {
		MachineCreatureModel frog = MachineCreatureModels.frog();
		MachineCreatureModel casingModel = MachineCreatureModels.frogCasing();
		Map<Direction, CasingTexture> textures = casingTextures(casing, true);
		Map<PartialModel, List<BakedQuad>> replacements = new HashMap<>();
		for (MachineCreatureModel.Part part : frog.parts()) {
			if (part.isEmpty())
				continue;
			BakedModel template = casingModel.part(part.path()).partial().get();
			replacements.put(part.partial(), remapQuads(template, textures));
		}
		return Map.copyOf(replacements);
	}

	private static Map<Direction, CasingTexture> casingTextures(Block casing, boolean flippedY) {
		Map<Direction, CasingTexture> textures = new EnumMap<>(Direction.class);
		for (Direction face : Direction.values())
			textures.put(face, CasingTexture.of(casing,
				flippedY && face.getAxis().isVertical() ? face.getOpposite() : face));
		return textures;
	}

	private static List<BakedQuad> remapQuads(BakedModel model, Map<Direction, CasingTexture> textures) {
		return model.getQuads(null, null, RandomSource.create(42), ModelData.EMPTY, null)
			.stream().map(quad -> applyCasing(quad, textures)).toList();
	}

	private static BakedQuad applyCasing(BakedQuad quad, Map<Direction, CasingTexture> textures) {
		TextureAtlasSprite source = quad.getSprite();
		if (!TEMPLATE_TEXTURE.equals(source.contents().name()))
			return quad;

		Direction modelFace = quad.getDirection();
		CasingTexture casing = textures.get(modelFace);
		if (source == casing.sprite())
			return quad;

		int[] vertices = quad.getVertices().clone();
		float centerU = 0;
		float centerV = 0;
		for (int vertex = 0; vertex < 4; vertex++) {
			centerU += source.getUOffset(BakedQuadHelper.getU(vertices, vertex));
			centerV += source.getVOffset(BakedQuadHelper.getV(vertices, vertex));
		}
		int x = (int) (centerU * TEMPLATE_SHEET_SIZE / 4);
		int y = (int) (centerV * TEMPLATE_SHEET_SIZE / 4);
		int templateTile = y * TEMPLATE_SHEET_SIZE + x;
		CTContext context = TEMPLATE_CONNECTIONS.getOrDefault(templateTile, CTContext.EMPTY);
		int tile = casing.type() == null ? 0 : casing.type().getTextureIndex(context);
		int sheet = casing.type() == null ? 1 : casing.type().getSheetSize();
		for (int vertex = 0; vertex < 4; vertex++) {
			float u = source.getUOffset(BakedQuadHelper.getU(vertices, vertex)) * TEMPLATE_SHEET_SIZE - x;
			float v = source.getVOffset(BakedQuadHelper.getV(vertices, vertex)) * TEMPLATE_SHEET_SIZE - y;
			BakedQuadHelper.setU(vertices, vertex, casing.sprite().getU((tile % sheet + u) / sheet));
			BakedQuadHelper.setV(vertices, vertex, casing.sprite().getV((tile / sheet + v) / sheet));
		}
		return new BakedQuad(vertices, quad.getTintIndex(), modelFace, casing.sprite(),
			quad.isShade(), quad.hasAmbientOcclusion());
	}

	private static Map<Integer, CTContext> templateConnections() {
		Map<Integer, CTContext> connections = new HashMap<>();
		// The authored tiles include open and filled diagonals for the same four edge connections.
		for (int mask = 0; mask < 256; mask++) {
			CTContext context = new CTContext();
			context.up = (mask & 1) != 0;
			context.down = (mask & 2) != 0;
			context.left = (mask & 4) != 0;
			context.right = (mask & 8) != 0;
			context.topLeft = context.up && context.left && (mask & 16) != 0;
			context.topRight = context.up && context.right && (mask & 32) != 0;
			context.bottomLeft = context.down && context.left && (mask & 64) != 0;
			context.bottomRight = context.down && context.right && (mask & 128) != 0;
			connections.put(AllCTTypes.OMNIDIRECTIONAL.getTextureIndex(context), context);
		}
		return Map.copyOf(connections);
	}

	static Map<PartialModel, Model> bakeModels(Map<PartialModel, List<BakedQuad>> parts) {
		Map<PartialModel, Model> replacements = new HashMap<>();
		parts.forEach((partial, quads) -> {
			BakedModel retextured = new BakedModelWrapper<BakedModel>(partial.get()) {
				@Override
				public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
					return side == null ? quads : List.of();
				}

				@Override
				public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side,
					RandomSource random, ModelData data, @Nullable RenderType renderType) {
					return side == null ? quads : List.of();
				}
			};
			replacements.put(partial, MachineCreatureRenderTypes.bake(retextured, true));
		});
		return Map.copyOf(replacements);
	}
}
