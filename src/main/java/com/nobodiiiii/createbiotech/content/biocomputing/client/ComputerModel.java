package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlock;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.LeverLight;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.VillagerAppearance;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.util.ConcatenatedListView;

public final class ComputerModel extends BakedModelWrapper<BakedModel> {
	private static final ModelResourceLocation BODY = template("villager");
	private static final ModelResourceLocation ARMS = template("villager_arms");
	private static final ResourceLocation LEVER_IDLE = CreateBiotech.asResource("block/computer/lever_idle");
	private static volatile ComputerVillagerModel villagers;
	private final Map<LeverLight, TextureAtlasSprite> leverSprites;

	private ComputerModel(BakedModel casing, Map<LeverLight, TextureAtlasSprite> leverSprites) {
		super(casing);
		this.leverSprites = leverSprites;
	}

	private static ModelResourceLocation template(String name) {
		return new ModelResourceLocation(CreateBiotech.asResource("block/computer/" + name),
			ModelResourceLocation.STANDALONE_VARIANT);
	}

	public static void registerTemplates(ModelEvent.RegisterAdditional event) {
		event.register(BODY);
		event.register(ARMS);
	}

	public static void register(ModelEvent.ModifyBakingResult event) {
		event.getModels().computeIfPresent(ModelResourceLocation.inventory(CBItems.COMPUTER.getId()),
			(location, model) -> new ComputerItemModel(model, () -> villagers));
		var sprites = Map.of(LeverLight.GREEN, leverSprite(event, "lever_green"),
			LeverLight.RED, leverSprite(event, "lever_red"));
		for (ComputerBlock block : List.of(CBBlocks.COMPUTER.get(), CBBlocks.CREATIVE_COMPUTER.get())) {
			for (BlockState state : block.getStateDefinition().getPossibleStates()) {
				// The creative variant already includes its fixed villager. Only its upper half needs the lamp.
				if (block == CBBlocks.CREATIVE_COMPUTER.get() && state.getValue(ComputerBlock.HALF) == DoubleBlockHalf.LOWER)
					continue;
				event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
					(location, model) -> new ComputerModel(model, sprites));
			}
		}
	}

	private static TextureAtlasSprite leverSprite(ModelEvent.ModifyBakingResult event, String name) {
		return event.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS,
			CreateBiotech.asResource("block/computer/" + name)));
	}

	public static void reload(ResourceManager resources) {
		ModelManager models = Minecraft.getInstance().getModelManager();
		// Publish the templates, atlas sprites and cache together. Section workers can finish with the old set.
		villagers = new ComputerVillagerModel(models.getModel(BODY), models.getModel(ARMS),
			models.getAtlas(InventoryMenu.BLOCK_ATLAS).getTextures(), resources);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
		ModelData casing = super.getModelData(world, pos, state, data);
		if (state.getValue(ComputerBlock.HALF) == DoubleBlockHalf.LOWER)
			return casing;
		ModelData lower = world.getModelData(pos.below());
		var upper = casing.derive();
		if (lower.has(ComputerBlockEntity.LEVER_LIGHT))
			upper.with(ComputerBlockEntity.LEVER_LIGHT, lower.get(ComputerBlockEntity.LEVER_LIGHT));
		if (state.is(CBBlocks.COMPUTER.get()) && lower.has(ComputerBlockEntity.VILLAGER))
			upper.with(ComputerBlockEntity.VILLAGER, lower.get(ComputerBlockEntity.VILLAGER));
		return upper.build();
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		List<BakedQuad> casing = super.getQuads(state, side, random, data, renderType);
		if (state == null || side != null || (renderType != null && renderType != RenderType.cutout()))
			return casing;
		LeverLight light = data.get(ComputerBlockEntity.LEVER_LIGHT);
		if (light != null && light != LeverLight.OFF && state.getValue(ComputerBlock.HALF) == DoubleBlockHalf.UPPER)
			casing = lightLever(casing, leverSprites.get(light));
		ComputerVillagerModel model = villagers;
		VillagerAppearance appearance = data.get(ComputerBlockEntity.VILLAGER);
		if (model == null || appearance == null)
			return casing;
		List<BakedQuad> parts = model.quads(appearance, state.getValue(ComputerBlock.FACING),
			state.getValue(ComputerBlock.HALF));
		return parts.isEmpty() ? casing : ConcatenatedListView.of(casing, parts);
	}

	private static List<BakedQuad> lightLever(List<BakedQuad> casing, TextureAtlasSprite sprite) {
		for (int i = 0; i < casing.size(); i++) {
			BakedQuad face = casing.get(i);
			TextureAtlasSprite idle = face.getSprite();
			if (!idle.contents().name().equals(LEVER_IDLE))
				continue;
			// Keep the original face and its orientation. The atlas animates the replacement sprite.
			int[] vertices = face.getVertices().clone();
			for (int v = 0; v < 4; v++) {
				float u = idle.getUOffset(BakedQuadHelper.getU(vertices, v));
				float t = idle.getVOffset(BakedQuadHelper.getV(vertices, v));
				BakedQuadHelper.setU(vertices, v, sprite.getU(u));
				BakedQuadHelper.setV(vertices, v, sprite.getV(t));
			}
			BakedQuad lit = new BakedQuad(vertices, -1, face.getDirection(), sprite, false, false);
			QuadTransformers.settingMaxEmissivity().processInPlace(lit);
			List<BakedQuad> result = new ArrayList<>(casing);
			result.set(i, lit);
			return result;
		}
		return casing;
	}
}
