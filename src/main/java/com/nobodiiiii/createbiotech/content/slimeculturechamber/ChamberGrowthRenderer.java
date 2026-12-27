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
	private static final float FLOOR = 1f;
	private static final float WELL_BOTTOM = 6 / 16f;
	private static final float MAX_HEIGHT = 2.14f;
	private static final float MAX_SPAN = 1.64f;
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
		BakedCapturedEntityIcon body = GreenprintPreview.growingBody(be.greenprint());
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
		float breathe = Mth.sin(phase) * .022f * (1 - drop);
		float squash = be.pulse().squash(partialTick);
		float swell = be.pulse().swell(partialTick);
		float fall = Math.max(0, (drop - SQUEEZE_END) / (1 - SQUEEZE_END));
		pose.pushPose();
		try {
			pose.translate(0, Mth.lerp(fall * fall, FLOOR, WELL_BOTTOM), 0);
			// Keep the feet on the plate. Squashing displaces gel sideways before the
			// new tissue expands and settles back to its actual size.
			float width = 1 - breathe * .5f + .047f * squash + .018f * swell;
			float height = 1 + breathe - .09f * squash + .055f * swell;
			pose.scale(width, height, width);
			renderBody(body, pose, buffer, light, growth, drop);
		} finally {
			pose.popPose();
		}
	}

	private static void renderBody(BakedCapturedEntityIcon body, PoseStack pose, MultiBufferSource buffer,
		int light, float growth, float drop) {
		float span = Math.max(body.span(), .001f);
		float height = Math.max(body.height(), .001f);
		float scale = Math.min(1.8f, Math.min(MAX_HEIGHT / height, MAX_SPAN / span));
		// Draw the edges inward before the feet leave the floor. The body stretches slightly
		// under its own weight, then collapses into the well with its head following last.
		float throat = Math.min(1, HATCH_SPAN / (span * scale));
		float width = scale * Mth.lerp(smooth(0, SQUEEZE_END, drop), 1, throat);
		float stretch = 1 + .045f * Mth.sin(drop * Mth.PI);
		pose.scale(width, scale * stretch, width);
		if (growth < 1) {
			ChamberGrowthPlan plan = PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			plan.pose(growth);
			body.render(pose, buffer, light, plan);
			return;
		}
		if (drop <= .21f) {
			body.render(pose, buffer, light, null);
			return;
		}
		body.render(pose, buffer, light, (part, point) -> {
			float y = point.y / height;
			float sink = 1 - smooth(.21f + .32f * y, 1, drop);
			point.mul(sink);
		});
	}

	private static float smooth(float from, float to, float progress) {
		float t = Mth.clamp((progress - from) / (to - from), 0, 1);
		return t * t * (3 - 2 * t);
	}
}
