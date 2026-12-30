package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.content.cardboardbox.BakedCapturedEntityIcon;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicCubeGeometry;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicFragmentSpawner;
import com.nobodiiiii.createbiotech.foundation.render.SlimeShellRenderType;

import net.createmod.catnip.render.SuperRenderTypeBuffer;
import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.DROP_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.OPEN_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.SETTLE_TICKS;

/** Chamber-local coordinates, centered on the hatch, with +Z toward the paper. */
final class ChamberGrowthRenderer {
	static final float SWELL_HEIGHT = .055f;
	// Center the footprint before the descent reaches one pixel. Height keeps easing through opening.
	private static final int ALIGN_TICKS = 5;
	// The cached pose holds bounds and transforms only, so a resource reload can reclaim the mesh.
	private static final Map<BakedCapturedEntityIcon, ChamberGrowthPlan> PLANS = new WeakHashMap<>();

	private ChamberGrowthRenderer() {}

	static void render(CultureChamberCoreBlockEntity be, BakedCapturedEntityIcon body, boolean direct,
		float descent, float partialTick, PoseStack pose, MultiBufferSource buffer, int light) {
		// Prepare the path while idle so the first visible frame can reuse it.
		float growth = be.growth(partialTick);
		if (growth <= 0) {
			PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
			return;
		}
		pose.pushPose();
		try {
			ChamberGrowthPlan plan = poseBody(be, body, pose, growth, be.growthMotionTime(partialTick),
				direct, descent, partialTick);
			// Ponder draws block entities before terrain. The gel writes no depth, so the deck
			// behind it would overwrite the shell unless it blends after the opaque sections.
			if (be.getLevel() instanceof PonderLevel && buffer instanceof SuperRenderTypeBuffer scene)
				buffer = type -> SlimeShellRenderType.isShell(SlimeShellRenderType.baseMaterial(type))
					? scene.getLateBuffer(type) : scene.getBuffer(type);
			body.render(pose, buffer, light, plan);
		} finally {
			pose.popPose();
		}
	}

	static List<SlimeMimicCubeGeometry> deathGeometry(CultureChamberCoreBlockEntity be, BakedCapturedEntityIcon body,
		PoseStack pose, ChamberDeathPacket request) {
		ChamberGrowthPlan plan = poseBody(be, body, pose, request.growth(), request.motion(), false, 0, 0);
		Vec3 origin = Vec3.atLowerCornerOf(be.anchor());
		List<SlimeMimicCubeGeometry> cubes = new ArrayList<>();
		for (int i = 0; i < body.parts().size(); i++) {
			var cube = body.parts().get(i).cube();
			if (cube == null || plan != null && !plan.visible(i))
				continue;
			List<Vec3> corners = new ArrayList<>(8);
			for (Vec3 corner : cube.corners()) {
				var point = corner.toVector3f();
				if (plan != null)
					plan.apply(i, point);
				pose.last().pose().transformPosition(point);
				// Add the world origin after the float transforms to preserve small parts far from spawn.
				corners.add(origin.add(point.x, point.y, point.z));
			}
			if (SlimeMimicFragmentSpawner.measure(corners) != null)
				cubes.add(new SlimeMimicCubeGeometry(cube.source(), cube.cube(), corners));
		}
		return cubes;
	}

	@Nullable
	private static ChamberGrowthPlan poseBody(CultureChamberCoreBlockEntity be, BakedCapturedEntityIcon body,
		PoseStack pose, float growth, float motion, boolean direct, float descent, float partialTick) {
		// Server clock corrections must not move the breathing phase.
		float phase = be.animationTime(partialTick) * (Mth.TWO_PI / 64)
			+ (be.anchor().hashCode() & 31) * .21f;
		float extension = be.ruptured() ? ChamberGrowthPulse.expansion(motion) : 0;
		float breathe = Mth.sin(phase) * .022f * (1 - extension);
		float squash = ChamberGrowthPulse.squash(motion);
		float swell = ChamberGrowthPulse.swell(motion);
		ChamberDimensions chamber = be.dimensions();
		float floor = ChamberSpace.FLOOR - descent;
		// Keep the feet on the plate. Squashing displaces gel sideways before the
		// new tissue expands and settles back to its actual size.
		float width = 1 - breathe * .5f + .047f * squash + .018f * swell;
		float height = 1 + breathe - .09f * squash + SWELL_HEIGHT * swell;
		float depth = width;
		float align = 0;
		// A later funnel can open the hatch beneath a different specimen already growing here.
		float releaseTime = be.slimeBatch() == null ? be.releaseTime(partialTick) : 0;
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
		// Live occupants slide from their actual position. A growing model starts at the chamber center.
		Vec3 start = be.packingStart();
		float x = (start == null ? chamber.centerOffsetX() : (float) start.x) * (1 - align);
		float z = (start == null ? chamber.centerOffsetZ() : (float) start.z) * (1 - align);
		if (start != null)
			floor += (float) start.y * (1 - align);
		// The hatch offset is in chamber space. Turn only the model about its own center.
		pose.translate(x, floor, z);
		boolean turned = start == null && be.fluids().turned();
		if (turned)
			pose.mulPose(Axis.YP.rotationDegrees(90));
		pose.scale(width, height, depth);
		// Apply breathing and pulse to each clearance in the model's local coordinate system.
		float side = ChamberSpace.wall(chamber.width(), chamber.centerOffsetX() - x);
		float front = ChamberSpace.wall(chamber.depth(), chamber.centerOffsetZ() - z);
		float wallX = Math.max(ChamberSpace.CLEARANCE, turned ? front : side) / width;
		float wallZ = Math.max(ChamberSpace.CLEARANCE, turned ? side : front) / depth;
		float rise = start == null ? 0 : Math.max(0, floor - ChamberSpace.FLOOR);
		float ceiling = Math.max(ChamberSpace.CLEARANCE, ChamberSpace.maxHeight(chamber) - rise) / height;
		// Keep vertices hidden by the lining from poking out of the underside of the base.
		float minY = floor < ChamberSpace.CLEARANCE ? (ChamberSpace.CLEARANCE - floor) / height : 0;
		boolean fits = body.width() <= wallX * 2 && body.depth() <= wallZ * 2 && body.height() <= ceiling;
		if (growth >= 1 && minY == 0 && (fits || extension >= 1))
			return null;
		ChamberGrowthPlan plan = PLANS.computeIfAbsent(body, ChamberGrowthPlan::new);
		plan.pose(growth, wallX, ceiling, wallZ, minY, extension);
		return plan;
	}
}
