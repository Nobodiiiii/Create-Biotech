package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlockEntity.DROP_TICKS;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlockEntity.OPEN_TICKS;
import static com.nobodiiiii.createbiotech.content.slimeculturechamber.SlimeCultureChamberBlockEntity.RELEASE_TICKS;

public final class SlimeCultureChamberRenderer implements BlockEntityRenderer<SlimeCultureChamberBlockEntity> {
	public static final PartialModel PAPER =
		PartialModel.of(CreateBiotech.asResource("block/slime_culture_chamber/greenprint"));

	public SlimeCultureChamberRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	public AABB getRenderBoundingBox(SlimeCultureChamberBlockEntity be) {
		return new AABB(be.getBlockPos()).inflate(1, 0, 1).expandTowards(0, 3, 0);
	}

	@Override
	public void render(SlimeCultureChamberBlockEntity be, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int packedLight, int overlay) {
		BlockState state = be.getBlockState();
		if (be.getLevel() == null || state.getValue(SlimeCultureChamberBlock.PART) != SlimeCultureChamberBlock.ANCHOR_PART)
			return;
		float time = be.releaseTime(partialTick);
		float open = Mth.clamp(Math.min(time, RELEASE_TICKS - time) / OPEN_TICKS, 0, 1);
		float drop = Mth.clamp((time - OPEN_TICKS) / DROP_TICKS, 0, 1);
		int insideLight = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
		ChamberHatch.render(state, pose, buffer, insideLight, open * open * (3 - 2 * open));
		if (be.greenprint().isEmpty())
			return;
		Direction facing = state.getValue(SlimeCultureChamberBlock.FACING);
		int light = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(facing, 2));
		pose.pushPose();
		try {
			pose.translate(.5, 0, .5);
			pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
			ChamberGrowthRenderer.render(be, be.growth(partialTick), drop, partialTick, pose, buffer, insideLight);
			pose.translate(-.5, 0, .5);
			CachedBuffers.partial(PAPER, state).light(light).renderInto(pose, buffer.getBuffer(RenderType.cutout()));

			// Match the front part's 8 x 8 sheet pivot and tip the flattened box face onto its surface.
			pose.translate(.5, 7 / 16f, 15 / 16f);
			pose.mulPose(Axis.XP.rotationDegrees(-22.5f));
			pose.translate(0, 4 / 16f, 1 / 16f + 1 / 1024f);
			pose.scale(.7f, .7f, .7f);
			GreenprintPreview.of(be.greenprint()).renderOnPaper(pose, buffer, light);
		} finally {
			pose.popPose();
		}
	}
}
