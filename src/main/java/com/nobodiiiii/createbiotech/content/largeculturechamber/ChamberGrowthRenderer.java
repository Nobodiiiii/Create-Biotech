package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.cardboardbox.BakedCapturedEntityIcon;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.DROP_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.OPEN_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.SETTLE_TICKS;

/** Chamber-local coordinates, centered on the hatch, with +Z toward the paper. */
final class ChamberGrowthRenderer {
	static final float SWELL_HEIGHT = .055f;
	// Center the footprint before the descent reaches one pixel. Height keeps easing through opening.
	private static final int ALIGN_TICKS = 5;
	// The cached pose holds bounds and transforms only, so a resource reload can reclaim the mesh.
	private static final Map<BakedCapturedEntityIcon, ChamberGrowthPlan> PLANS = new WeakHashMap<>();

	private ChamberGrowthRenderer() {}

	static void render(LargeCultureChamberBlockEntity be, BakedCapturedEntityIcon body, boolean direct,
		float descent, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
		// Prepare the path while idle so the first visible frame can reuse it.
		float growth = be.growth(partialTick);
		if (growth <= 0) {
			PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			return;
		}
		// Server clock corrections must not move the breathing phase.
		float phase = be.animationTime(partialTick) * (Mth.TWO_PI / 64)
			+ (be.getBlockPos().hashCode() & 31) * .21f;
		float motion = be.growthMotionTime(partialTick);
		float extension = be.ruptured() ? ChamberGrowthPulse.expansion(motion) : 0;
		float breathe = Mth.sin(phase) * .022f * (1 - extension);
		float squash = ChamberGrowthPulse.squash(motion);
		float swell = ChamberGrowthPulse.swell(motion);
		ChamberDimensions chamber = be.dimensions();
		pose.pushPose();
		try {
			float floor = ChamberSpace.FLOOR - descent;
			// Keep the feet on the plate. Squashing displaces gel sideways before the
			// new tissue expands and settles back to its actual size.
			float width = 1 - breathe * .5f + .047f * squash + .018f * swell;
			float height = 1 + breathe - .09f * squash + SWELL_HEIGHT * swell;
			float depth = width;
			float align = 0;
			float releaseTime = be.releaseTime(partialTick);
			if (releaseTime > 0) {
				if (direct) {
					// Only the half-block offset of even chambers needs easing.
					align = ChamberGrowthPulse.smooth(0, 2, releaseTime);
					width = height = depth = 1;
				} else {
					align = ChamberGrowthPulse.smooth(0, ALIGN_TICKS, releaseTime);
					float squeeze = ChamberGrowthPulse.smooth(0, OPEN_TICKS, releaseTime);
					width = Mth.lerp(align, width, ChamberSpace.packingScale(body.width()));
					height = Mth.lerp(squeeze, height, ChamberSpace.packingScale(body.height()));
					depth = Mth.lerp(align, depth, ChamberSpace.packingScale(body.depth()));
				}
				// Carry the downward motion into the well and ease out below the returning panels.
				float t = Mth.clamp((releaseTime - DROP_TICKS) / SETTLE_TICKS, 0, 1);
				float settle = t + t * t * (1 - t);
				floor -= settle * Math.max(0, body.height() * height - ChamberSpace.WELL_HEIGHT);
			}
			// Even spans put the chamber center between blocks.
			pose.translate(chamber.centerOffsetX() * (1 - align), floor, chamber.centerOffsetZ() * (1 - align));
			pose.scale(width, height, depth);
			// Apply breathing and pulse to each clearance in the model's local coordinate system.
			float wallX = ChamberSpace.wall(chamber.width(), chamber.centerOffsetX() * align) / width;
			float wallZ = ChamberSpace.wall(chamber.depth(), chamber.centerOffsetZ() * align) / depth;
			float ceiling = ChamberSpace.maxHeight(chamber) / height;
			// Keep vertices hidden by the lining from poking out of the underside of the base.
			float minY = floor < ChamberSpace.CLEARANCE ? (ChamberSpace.CLEARANCE - floor) / height : 0;
			boolean fits = body.width() <= wallX * 2 && body.depth() <= wallZ * 2 && body.height() <= ceiling;
			if (growth >= 1 && minY == 0 && (fits || extension >= 1)) {
				body.render(pose, buffer, light, null);
				return;
			}
			ChamberGrowthPlan plan = PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			plan.pose(growth, wallX, ceiling, wallZ, minY, extension);
			body.render(pose, buffer, light, plan);
		} finally {
			pose.popPose();
		}
	}
}
