package com.nobodiiiii.createbiotech.content.largeculturechamber;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureRenderer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;

/** Draw the finished slime in its fragment's render pass until the outlet takes over. */
public final class ChamberSlimeRenderer {
	private ChamberSlimeRenderer() {}

	public static boolean render(SlimeMimicCubeEntity fragment, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int light) {
		var anchor = fragment.chamberAnchor();
		if (anchor == null || !(fragment.level().getBlockEntity(anchor) instanceof LargeCultureChamberBlockEntity be))
			return false;
		ChamberSlimeBatch batch = be.slimeBatch();
		if (batch == null)
			return false;
		int index = batch.index(fragment.getUUID());
		if (index < 0)
			return false;
		float time = be.releaseTime(partialTick);
		if (time >= LargeCultureChamberBlockEntity.RELEASE_TICKS - 1)
			return true;
		float phase = (index * 2.4f) + be.animationTime(partialTick) * (Mth.TWO_PI * 2 / 64);
		float travel = ChamberGrowthPulse.smooth(index % 4 * .55f, ChamberSlimeBatch.GATHER_TICKS,
			batch.gatherTime(partialTick));
		// Center short rows independently. Each footprint gets room to wobble inside the opening.
		int columns = Mth.ceil(Math.sqrt(batch.count()));
		int rows = Math.ceilDiv(batch.count(), columns);
		int row = index / columns;
		int rowLength = Math.min(columns, batch.count() - row * columns);
		float spacing = .94f / columns;
		float x = (index % columns - (rowLength - 1) * .5f) * spacing;
		float z = (row - (rows - 1) * .5f) * spacing;
		float side = MachineCreatureRenderer.restingSlimeSide(fragment.slimeSize(), false);
		float packed = Math.min(side, spacing * .87f);
		float width = Mth.lerp(travel, side, packed);
		float settle = ChamberGrowthPulse.smooth(LargeCultureChamberBlockEntity.OPEN_TICKS,
			LargeCultureChamberBlockEntity.DROP_TICKS, time);
		float height = Mth.lerp(settle, width, Math.min(packed, ChamberSpace.WELL_HEIGHT * .96f));
		float hop = 4 * travel * (1 - travel) * (.16f + .05f * (index % 3));
		float yaw = fragment.getYRot();
		float aligned = Math.round(yaw / 90) * 90;
		pose.pushPose();
		try {
			pose.translate((anchor.getX() + .5 + x - fragment.getX()) * travel,
				(anchor.getY() + ChamberSpace.FLOOR - fragment.getY()) * travel + hop
					- LargeCultureChamberRenderer.descent(time, false),
				(anchor.getZ() + .5 + z - fragment.getZ()) * travel);
			pose.scale(width / side, height / side, width / side);
			float squish = Mth.sin(phase) * .13f * (1 - settle);
			MachineCreatureRenderer.renderSlime(pose, buffer, light, Mth.lerp(travel, yaw, aligned),
				fragment.slimeSize(), squish);
		} finally {
			pose.popPose();
		}
		return true;
	}
}
