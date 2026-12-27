package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.block.state.BlockState;

public final class ChamberHatch {
	public static final PartialModel LEFT =
		PartialModel.of(CreateBiotech.asResource("block/slime_culture_chamber/hatch_left"));
	public static final PartialModel RIGHT =
		PartialModel.of(CreateBiotech.asResource("block/slime_culture_chamber/hatch_right"));

	private ChamberHatch() {}

	static void render(BlockState state, PoseStack pose, MultiBufferSource buffer, int light, float openness) {
		if (openness >= 1)
			return;
		// Lower both leaves below the surrounding deck before they retract into the base.
		float unseat = 1 / 6f;
		float drop = Math.min(1, openness / unseat) / 16f;
		float slide = Math.max(0, (openness - unseat) / (1 - unseat)) * .5f;
		float yaw = -state.getValue(SlimeCultureChamberBlock.FACING).toYRot();
		var vertices = buffer.getBuffer(RenderType.cutout());
		CachedBuffers.partial(LEFT, state).rotateYCenteredDegrees(yaw)
			.translate(-slide, -drop, 0).light(light).renderInto(pose, vertices);
		CachedBuffers.partial(RIGHT, state).rotateYCenteredDegrees(yaw)
			.translate(slide, -drop, 0).light(light).renderInto(pose, vertices);
	}
}
