package com.nobodiiiii.createbiotech.content.biocomputing.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlock;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.foundation.blockEntity.renderer.SafeBlockEntityRenderer;
import com.simibubi.create.foundation.render.RenderTypes;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.SectionPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** The handle and link lights move independently of the baked casing, glass and villager. */
public final class ComputerRenderer extends SafeBlockEntityRenderer<ComputerBlockEntity> {
	public static final PartialModel LEVER = PartialModel.of(CreateBiotech.asResource("block/computer/lever"));

	public ComputerRenderer(BlockEntityRendererProvider.Context context) {}

	@Override
	public AABB getRenderBoundingBox(ComputerBlockEntity computer) {
		return new AABB(computer.getBlockPos().above()).inflate(3 / 16d);
	}

	@Override
	public boolean shouldRenderOffScreen(ComputerBlockEntity computer) {
		// The lower block's section can be culled while the top is still in view.
		return SectionPos.sectionRelative(computer.getBlockPos().getY()) == 15;
	}

	@Override
	protected void renderSafe(ComputerBlockEntity computer, float partialTick, PoseStack pose,
		MultiBufferSource buffers, int light, int overlay) {
		float glow = computer.displayGlow(partialTick);
		BlockState state = computer.getBlockState();
		pose.pushPose();
		pose.translate(.5, 1, .5);
		pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(ComputerBlock.FACING).toYRot()));
		pose.translate(-.5, 0, -.5);

		// The item model already holds the lever at -45 degrees. Swing around the base pin.
		float pull = ComputerLeverInteraction.position(computer, partialTick);
		CachedBuffers.partial(LEVER, state)
			.translate(.5, 10 / 16d, 3 / 16d)
			.rotateYDegrees(90 * pull)
			.translate(-.5, -10 / 16d, -3 / 16d)
			.light(LevelRenderer.getLightColor(computer.getLevel(), computer.getBlockPos().above()))
			.renderInto(pose, buffers.getBuffer(RenderType.cutout()));

		if (computer.leverLit())
			renderLeverLight(computer, partialTick, pose, buffers);
		if (glow >= .125f)
			renderDisplayBulb(state, pose, buffers, glow);
		if (computer.receivingRedstone())
			renderRedstoneTube(state, pose, buffers, 6);
		if (computer.transmittingRedstone())
			renderRedstoneTube(state, pose, buffers, 10);
		pose.popPose();
	}

	private static void renderLeverLight(ComputerBlockEntity computer, float partialTick, PoseStack pose,
		MultiBufferSource buffers) {
		float phase = (computer.getLevel().getGameTime() % 40 + partialTick) * Mth.TWO_PI / 40;
		float brightness = .6f - .4f * Mth.cos(phase);
		boolean error = computer.leverError();
		int red = (int) ((error ? 255 : 32) * brightness);
		int green = (int) ((error ? 32 : 235) * brightness);
		int blue = (int) ((error ? 16 : 76) * brightness);
		// The recessed strip on the fixed base is 6 x 2 pixels. Keep the brass rim and handle unlit.
		CachedBuffers.partial(AllPartialModels.SIGNAL_WHITE_CUBE, computer.getBlockState())
			.translate(.5, 10 / 16d, 2 / 16d).scale(6, 2, 1 / 16f)
			.light(LightTexture.FULL_BRIGHT).disableDiffuse().color(red, green, blue, 255)
			.renderInto(pose, buffers.getBuffer(RenderTypes.additive()));
	}

	private static void renderDisplayBulb(BlockState state, PoseStack pose, MultiBufferSource buffers, float glow) {
		// Create's LinkBulbRenderer pulse, fitted to the 3-pixel bulb in upper_glass.
		int color = (int) (200 * Mth.clamp(1 - 2 * Mth.square(glow - .75f), 0, 1));
		pose.pushPose();
		pose.translate(5.5 / 16, 15 / 16d, 6 / 16d);
		// Slightly oversize the 5-pixel tube so its faces clear the static glass.
		pose.scale(.61f, .61f, .61f);
		pose.translate(0, -2.5 / 16, 0);
		CachedBuffers.partial(AllPartialModels.DISPLAY_LINK_TUBE, state)
			.light(LightTexture.FULL_BRIGHT)
			.renderInto(pose, buffers.getBuffer(RenderType.translucent()));
		CachedBuffers.partial(AllPartialModels.DISPLAY_LINK_GLOW, state)
			.light(LightTexture.FULL_BRIGHT).color(color, color, color, 255).disableDiffuse()
			.renderInto(pose, buffers.getBuffer(RenderTypes.additive()));
		pose.popPose();
	}

	private static void renderRedstoneTube(BlockState state, PoseStack pose, MultiBufferSource buffers, int z) {
		pose.pushPose();
		pose.translate(1 / 16d, 10 / 16d, z / 16d);
		CachedBuffers.partial(AllPartialModels.SIGNAL_RED_CUBE, state)
			.light(LightTexture.FULL_BRIGHT).disableDiffuse().scale(1.5f, 1.75f, 1.75f)
			.renderInto(pose, buffers.getBuffer(RenderType.translucent()));
		CachedBuffers.partial(AllPartialModels.SIGNAL_RED_GLOW, state)
			.light(LightTexture.FULL_BRIGHT).disableDiffuse().scale(2.25f, 3.25f, 3.25f)
			.renderInto(pose, buffers.getBuffer(RenderTypes.additive()));
		pose.popPose();
	}
}
