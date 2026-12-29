package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.cardboardbox.BakedCapturedEntityIcon;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

/** Chamber-local coordinates, centered on the hatch, with +Z toward the paper. */
final class ChamberGrowthRenderer {
	private static final float WELL_BOTTOM = 6 / 16f;
	private static final float HATCH_SPAN = .82f;
	private static final float SQUEEZE_END = .2f;
	// The cached pose holds bounds and transforms only, so a resource reload can reclaim the mesh.
	private static final Map<BakedCapturedEntityIcon, ChamberGrowthPlan> PLANS = new WeakHashMap<>();

	private ChamberGrowthRenderer() {}

	static void render(SlimeCultureChamberBlockEntity be, float growth, float drop, float partialTick,
		PoseStack pose, MultiBufferSource buffer, int light) {
		if (drop >= 1 || be.greenprint().isEmpty() || be.getLevel() == null)
			return;
		// Queue the real body as soon as the greenprint is installed, before the first fill.
		BakedCapturedEntityIcon body = GreenprintPreview.growingBody(be.specimen());
		if (body == null || body.parts().isEmpty())
			return;
		// Prepare the path while idle so the first visible frame can reuse it.
		if (growth <= 0) {
			PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			return;
		}
		// Server clock corrections must not move the breathing phase.
		float phase = be.animationTime(partialTick) * (Mth.TWO_PI / 64)
			+ (be.getBlockPos().hashCode() & 31) * .21f;
		float extension = be.extension(partialTick);
		float breathe = Mth.sin(phase) * .022f * (1 - drop) * (1 - extension);
		float squash = be.pulse().squash(partialTick);
		float swell = be.pulse().swell(partialTick);
		float squeeze = ChamberGrowthPulse.smooth(0, SQUEEZE_END, drop);
		float fall = Math.max(0, (drop - SQUEEZE_END) / (1 - SQUEEZE_END));
		ChamberDimensions chamber = be.dimensions();
		pose.pushPose();
		try {
			// Even spans put the chamber center between blocks. Align to the hatch before descending.
			pose.translate(chamber.centerOffsetX() * (1 - squeeze), Mth.lerp(fall * fall, ChamberSpace.FLOOR, WELL_BOTTOM),
				chamber.centerOffsetZ() * (1 - squeeze));
			// Keep the feet on the plate. Squashing displaces gel sideways before the
			// new tissue expands and settles back to its actual size.
			float width = 1 - breathe * .5f + .047f * squash + .018f * swell;
			float height = 1 + breathe - .09f * squash + .055f * swell;
			// Only packing draws the whole body inward to pass through the hatch.
			float throat = Math.min(1, HATCH_SPAN / Math.max(body.span(), .001f));
			width *= Mth.lerp(squeeze, 1, throat);
			height *= 1 + .045f * Mth.sin(drop * Mth.PI);
			pose.scale(width, height, width);
			// Apply breathing and pulse to each clearance in the model's local coordinate system.
			float wallX = ChamberSpace.wall(chamber.width(), chamber.centerOffsetX() * squeeze) / width;
			float wallZ = ChamberSpace.wall(chamber.depth(), chamber.centerOffsetZ() * squeeze) / width;
			float ceiling = ChamberSpace.maxHeight(chamber) / height;
			boolean fits = body.width() <= wallX * 2 && body.depth() <= wallZ * 2 && body.height() <= ceiling;
			if (growth >= 1 && drop <= ChamberGrowthPlan.SINK_START && (fits || extension >= 1)) {
				body.render(pose, buffer, light, null);
				return;
			}
			ChamberGrowthPlan plan = PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			plan.pose(growth, wallX, ceiling, wallZ, drop, extension);
			body.render(pose, buffer, light, plan);
		} finally {
			pose.popPose();
		}
	}
}
