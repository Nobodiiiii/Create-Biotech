package com.nobodiiiii.createbiotech.foundation.render;

import java.io.IOException;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import javax.annotation.Nullable;

import org.joml.Vector3f;
import org.slf4j.Logger;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.simibubi.create.foundation.block.connected.AllCTTypes;
import com.simibubi.create.foundation.block.connected.ConnectedTextureBehaviour.CTContext;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Bakes the Blockbench casing panels into the animated frog's rigid parts. */
public final class GiantFrogCasingModel {
	private static final Logger LOGGER = LogUtils.getLogger();
	private static final ResourceLocation MODEL_FILE = CreateBiotech.asResource("blockbench/giant_frog_factory.bbmodel");
	private static final ResourceLocation EYE_TEXTURE = CreateBiotech.asResource("block/giant_frog_factory_eye");
	private static final FaceBakery FACE_BAKERY = new FaceBakery();
	private static final int TILE_SIZE = 16;
	private static final int PREVIEW_SHEET_SIZE = 8;
	private static final Map<Integer, CTContext> PREVIEW_CONNECTIONS = previewConnections();
	private static final RendererReloadCache<ResourceLocation, Map<String, List<Panel>>> PANELS =
		new RendererReloadCache<>(GiantFrogCasingModel::loadPanels);
	private static final RendererReloadCache<Block, Map<PartialModel, List<BakedQuad>>> QUADS =
		new RendererReloadCache<>(GiantFrogCasingModel::bakeQuads);
	private static final RendererReloadCache<Block, Map<PartialModel, Model>> MODELS =
		new RendererReloadCache<>(GiantFrogCasingModel::bakeModels);

	private GiantFrogCasingModel() {}

	public static Map<PartialModel, List<BakedQuad>> quads(@Nullable Block casing) {
		return casing == null ? Map.of() : QUADS.get(casing);
	}

	public static Map<PartialModel, Model> models(@Nullable Block casing) {
		return casing == null ? Map.of() : MODELS.get(casing);
	}

	private static Map<String, List<Panel>> loadPanels(ResourceLocation file) {
		try (var reader = Minecraft.getInstance().getResourceManager().openAsReader(file)) {
			JsonObject model = GsonHelper.parse(reader);
			Map<String, JsonObject> groups = indexByUuid(GsonHelper.getAsJsonArray(model, "groups"));
			Map<String, JsonObject> elements = indexByUuid(GsonHelper.getAsJsonArray(model, "elements"));
			JsonArray textures = GsonHelper.getAsJsonArray(model, "textures");
			Map<String, List<Panel>> panels = new HashMap<>();
			for (JsonElement root : GsonHelper.getAsJsonArray(model, "outliner"))
				readGroup(root.getAsJsonObject(), "", groups, elements, textures, panels);
			return Map.copyOf(panels);
		} catch (IOException | RuntimeException exception) {
			LOGGER.error("Could not load the Giant Frog Factory casing model {}", file, exception);
			return Map.of();
		}
	}

	private static Map<String, JsonObject> indexByUuid(JsonArray objects) {
		Map<String, JsonObject> result = new HashMap<>();
		for (JsonElement element : objects) {
			JsonObject object = element.getAsJsonObject();
			result.put(GsonHelper.getAsString(object, "uuid"), object);
		}
		return result;
	}

	private static void readGroup(JsonObject branch, String parent, Map<String, JsonObject> groups,
		Map<String, JsonObject> elements, JsonArray textures, Map<String, List<Panel>> panels) {
		JsonObject group = groups.get(GsonHelper.getAsString(branch, "uuid"));
		String name = GsonHelper.getAsString(group, "name");
		String part = parent.isEmpty() ? name : parent + "/" + name;
		Vector3f origin = vector(group, "origin");
		List<Panel> faces = new ArrayList<>();
		for (JsonElement child : GsonHelper.getAsJsonArray(branch, "children")) {
			if (child.isJsonObject()) {
				readGroup(child.getAsJsonObject(), name.equals("$root") ? "" : part, groups, elements, textures, panels);
			} else {
				readElement(elements.get(child.getAsString()), origin, textures, faces);
			}
		}
		if (!faces.isEmpty())
			panels.put(part, List.copyOf(faces));
	}

	private static void readElement(JsonObject element, Vector3f origin, JsonArray textures, List<Panel> panels) {
		Vector3f a = modelCoordinates(vector(element, "from"), origin);
		Vector3f b = modelCoordinates(vector(element, "to"), origin);
		Vector3f from = new Vector3f(a).min(b);
		Vector3f to = new Vector3f(a).max(b);
		for (Map.Entry<String, JsonElement> entry : GsonHelper.getAsJsonObject(element, "faces").entrySet()) {
			JsonObject face = entry.getValue().getAsJsonObject();
			JsonElement texture = face.get("texture");
			if (texture == null || texture.isJsonNull())
				continue;
			Direction worldFace = Direction.byName(entry.getKey());
			Direction modelFace = worldFace.getAxis() == Direction.Axis.Z ? worldFace : worldFace.getOpposite();
			JsonArray uv = GsonHelper.getAsJsonArray(face, "uv");
			boolean eye = GsonHelper.getAsString(textures.get(texture.getAsInt()).getAsJsonObject(), "name")
				.equals("giant_frog_factory_eye.png");
			// The render transform flips X and Y. Reverse both face axes to match the editor.
			panels.add(new Panel(from, to, modelFace, worldFace, eye,
				uv.get(2).getAsFloat(), uv.get(3).getAsFloat(), uv.get(0).getAsFloat(), uv.get(1).getAsFloat()));
		}
	}

	private static Vector3f vector(JsonObject object, String key) {
		JsonArray array = GsonHelper.getAsJsonArray(object, key);
		return new Vector3f(array.get(0).getAsFloat(), array.get(1).getAsFloat(), array.get(2).getAsFloat());
	}

	private static Vector3f modelCoordinates(Vector3f point, Vector3f origin) {
		// The project measures faces in the placed machine's pixels. The pose applies the scale.
		return point.sub(origin).mul(-1, -1, 1).div(GiantFrogBlock.FROG_SCALE);
	}

	private static Map<PartialModel, List<BakedQuad>> bakeQuads(Block casing) {
		MachineCreatureModel frog = MachineCreatureModels.frog();
		Map<Direction, CasingTexture> textures = new EnumMap<>(Direction.class);
		for (Direction face : Direction.values())
			textures.put(face, CasingTexture.of(casing, face));
		TextureAtlasSprite eye = Minecraft.getInstance().getTextureAtlas(InventoryMenu.BLOCK_ATLAS).apply(EYE_TEXTURE);

		Map<PartialModel, List<BakedQuad>> replacements = new HashMap<>();
		PANELS.get(MODEL_FILE).forEach((part, panels) -> replacements.put(frog.part(part).partial(),
			panels.stream().map(panel -> bakePanel(panel, textures, eye)).toList()));
		return Map.copyOf(replacements);
	}

	private static BakedQuad bakePanel(Panel panel, Map<Direction, CasingTexture> textures, TextureAtlasSprite eye) {
		TextureAtlasSprite sprite = eye;
		float[] uv;
		if (panel.eye()) {
			uv = new float[] { panel.u0(), panel.v0(), panel.u1(), panel.v1() };
		} else {
			CasingTexture casing = textures.get(panel.worldFace());
			int x = (int) Math.min(panel.u0(), panel.u1()) / TILE_SIZE;
			int y = (int) Math.min(panel.v0(), panel.v1()) / TILE_SIZE;
			int previewTile = y * PREVIEW_SHEET_SIZE + x;
			CTContext context = PREVIEW_CONNECTIONS.getOrDefault(previewTile, CTContext.EMPTY);
			int tile = casing.type() == null ? 0 : casing.type().getTextureIndex(context);
			int u = x * TILE_SIZE;
			int v = y * TILE_SIZE;
			uv = casing.atlasUv(tile, panel.u0() - u, panel.v0() - v, panel.u1() - u, panel.v1() - v);
			sprite = casing.sprite();
		}

		BlockElementFace face = new BlockElementFace(null, -1, "#casing", new BlockFaceUV(uv, 0));
		return FACE_BAKERY.bakeQuad(panel.from(), panel.to(), face, sprite, panel.modelFace(),
			BlockModelRotation.X0_Y0, null, true);
	}

	private static Map<Integer, CTContext> previewConnections() {
		// Back-project the rectangular panel layouts from the biotech casing's omnidirectional sheet.
		Map<Integer, CTContext> connections = new HashMap<>();
		for (int mask = 0; mask < 16; mask++) {
			CTContext context = new CTContext();
			context.up = (mask & 1) != 0;
			context.down = (mask & 2) != 0;
			context.left = (mask & 4) != 0;
			context.right = (mask & 8) != 0;
			context.topLeft = context.up && context.left;
			context.topRight = context.up && context.right;
			context.bottomLeft = context.down && context.left;
			context.bottomRight = context.down && context.right;
			connections.put(AllCTTypes.OMNIDIRECTIONAL.getTextureIndex(context), context);
		}
		return Map.copyOf(connections);
	}

	private static Map<PartialModel, Model> bakeModels(Block casing) {
		Map<PartialModel, Model> replacements = new HashMap<>();
		quads(casing).forEach((partial, quads) -> {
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

	private record Panel(Vector3f from, Vector3f to, Direction modelFace, Direction worldFace, boolean eye,
		float u0, float v0, float u1, float v1) {}
}
