package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Transformation;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.VillagerAppearance;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.IQuadTransformer;
import net.neoforged.neoforge.client.model.QuadTransformers;
import net.neoforged.neoforge.common.util.ConcatenatedListView;

/** Reassemble the same two villager meshes used by the placed machine, ahead of its glass pass. */
final class ComputerItemModel extends BakedModelWrapper<BakedModel> {
	private static final IQuadTransformer RAISE = QuadTransformers.applying(
		new Transformation(new Vector3f(0, 1, 0), null, null, null));
	private final Supplier<ComputerVillagerModel> villagers;
	private final Cache<CustomData, VillagerAppearance> appearances = CacheBuilder.newBuilder().weakKeys().build();
	private final Cache<VillagerAppearance, BakedModel> passes = CacheBuilder.newBuilder().maximumSize(128).build();

	ComputerItemModel(BakedModel casing, Supplier<ComputerVillagerModel> villagers) {
		super(casing);
		this.villagers = villagers;
	}

	@Override
	public BakedModel applyTransform(ItemDisplayContext context, PoseStack poseStack, boolean leftHanded) {
		originalModel.applyTransform(context, poseStack, leftHanded);
		return this;
	}

	@Override
	public List<BakedModel> getRenderPasses(ItemStack stack, boolean fabulous) {
		List<BakedModel> casing = originalModel.getRenderPasses(stack, fabulous);
		ComputerVillagerModel model = villagers.get();
		if (model == null)
			return casing;
		CustomData data = stack.getOrDefault(DataComponents.BLOCK_ENTITY_DATA, CustomData.EMPTY);
		VillagerAppearance appearance = appearances.asMap().computeIfAbsent(data,
			tag -> VillagerAppearance.fromItemTag(CBItemData.readOnlySnapshot(tag)));
		BakedModel pass = passes.asMap().computeIfAbsent(appearance, key -> villagerPass(model, key));
		return ConcatenatedListView.of(List.of(pass), casing);
	}

	private BakedModel villagerPass(ComputerVillagerModel model, VillagerAppearance appearance) {
		List<BakedQuad> quads = ConcatenatedListView.of(
			model.quads(appearance, Direction.NORTH, DoubleBlockHalf.LOWER),
			RAISE.process(model.quads(appearance, Direction.NORTH, DoubleBlockHalf.UPPER)));
		return new BakedModelWrapper<>(originalModel) {
			@Override
			public List<RenderType> getRenderTypes(ItemStack stack, boolean fabulous) {
				return List.of(Sheets.cutoutBlockSheet());
			}

			@Override
			public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random) {
				return side == null ? quads : List.of();
			}
		};
	}
}
