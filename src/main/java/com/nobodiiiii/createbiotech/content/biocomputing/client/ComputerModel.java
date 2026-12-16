package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlock;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.VillagerAppearance;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.ModelManager;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.common.util.ConcatenatedListView;

public final class ComputerModel extends BakedModelWrapper<BakedModel> {
	private static final ModelResourceLocation BODY = template("villager");
	private static final ModelResourceLocation ARMS = template("villager_arms");
	private static volatile ComputerVillagerModel villagers;

	private ComputerModel(BakedModel casing) {
		super(casing);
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
		// The creative variant already includes its fixed villager in the block and item JSON.
		for (BlockState state : CBBlocks.COMPUTER.get().getStateDefinition().getPossibleStates())
			event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
				(location, model) -> new ComputerModel(model));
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
		VillagerAppearance appearance = world.getModelData(pos.below()).get(ComputerBlockEntity.VILLAGER);
		return appearance == null ? casing : casing.derive().with(ComputerBlockEntity.VILLAGER, appearance).build();
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		List<BakedQuad> casing = super.getQuads(state, side, random, data, renderType);
		if (state == null || side != null || (renderType != null && renderType != RenderType.cutout()))
			return casing;
		ComputerVillagerModel model = villagers;
		VillagerAppearance appearance = data.get(ComputerBlockEntity.VILLAGER);
		if (model == null || appearance == null)
			return casing;
		List<BakedQuad> parts = model.quads(appearance, state.getValue(ComputerBlock.FACING),
			state.getValue(ComputerBlock.HALF));
		return parts.isEmpty() ? casing : ConcatenatedListView.of(casing, parts);
	}
}
