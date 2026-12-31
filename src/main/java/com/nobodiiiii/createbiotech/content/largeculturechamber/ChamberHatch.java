package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

public final class ChamberHatch extends BakedModelWrapper<BakedModel> {
	public static final PartialModel LEFT =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/hatch_left"));
	public static final PartialModel RIGHT =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/hatch_right"));

	private final BakedModel recess;

	private ChamberHatch(BakedModel closed, BakedModel recess) {
		super(closed);
		this.recess = recess;
	}

	public static void register(ModelEvent.ModifyBakingResult event) {
		// The solid infill is the two panel tops joined into one quad. Keep that surface
		// in the terrain mesh at rest, including shadow passes and distant sections.
		var models = event.getModels();
		for (BlockState state : CBBlocks.LARGE_CULTURE_CHAMBER.get().getStateDefinition().getPossibleStates()) {
			if (state.getValue(LargeCultureChamberBlock.PART) != LargeCultureChamberBlock.ANCHOR_PART)
				continue;
			BlockState closed = state.setValue(LargeCultureChamberBlock.PART,
				ChamberDimensions.FLOOR_FILL + LargeCultureChamberBlock.ANCHOR_PART);
			BakedModel deck = models.get(BlockModelShaper.stateToModelLocation(closed));
			models.computeIfPresent(BlockModelShaper.stateToModelLocation(state),
				(location, recess) -> new ChamberHatch(deck, recess));
		}
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
		// Ponder builds its own section meshes without a client chunk's model data manager.
		if (world instanceof PonderLevel && world.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity hatch
			&& hatch.getModelData().has(LargeCultureChamberBlockEntity.HATCH_ACTIVE))
			return data.derive().with(LargeCultureChamberBlockEntity.HATCH_ACTIVE, true).build();
		return super.getModelData(world, pos, state, data);
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		// The closed deck shares its geometry with the casing infill, but the hatch is a packager.
		return recess.getParticleIcon(data);
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		return Boolean.TRUE.equals(data.get(LargeCultureChamberBlockEntity.HATCH_ACTIVE))
			? recess.getQuads(state, side, random, data, renderType)
			: super.getQuads(state, side, random, data, renderType);
	}

	static void render(BlockState state, PoseStack pose, MultiBufferSource buffer, int light, float openness,
		float descent) {
		if (openness >= 1)
			return;
		// Follow the falling body on the way out. Return at the normal height once it clears the hatch.
		float unseat = 1 / 6f;
		float drop = Math.min(1, openness / unseat) / 16f + descent;
		float slide = Math.max(0, (openness - unseat) / (1 - unseat)) * .5f;
		float yaw = -state.getValue(LargeCultureChamberBlock.FACING).toYRot();
		var vertices = buffer.getBuffer(RenderType.cutout());
		CachedBuffers.partial(LEFT, state).rotateYCenteredDegrees(yaw)
			.translate(-slide, -drop, 0).light(light).renderInto(pose, vertices);
		CachedBuffers.partial(RIGHT, state).rotateYCenteredDegrees(yaw)
			.translate(slide, -drop, 0).light(light).renderInto(pose, vertices);
	}
}
