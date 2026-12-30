package com.nobodiiiii.createbiotech.content.largeculturechamber;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** The same tilted surface is used for the outline and for both sides of a click. */
final class GreenprintHolder {
	static final float TILT = 22.5f;
	static final double HALF_SIZE = 4 / 16d;
	static final Vec3 BACKING = center(0);
	static final Vec3 PAPER = center(.5 / 16d);

	private GreenprintHolder() {}

	private static Vec3 center(double depth) {
		return new Vec3(.5, 7 / 16d, 15 / 16d)
			.add(new Vec3(0, HALF_SIZE, depth).xRot(TILT * Mth.DEG_TO_RAD));
	}

	static boolean isTargeted(BlockState state, Player player, BlockHitResult hit, CultureChamberCoreBlockEntity chamber) {
		if (!(state.getBlock() instanceof CultureChamberCoreBlock) || !chamber.formed()
			|| hit.getType() != HitResult.Type.BLOCK || player.isShiftKeyDown() || player.isSpectator()
			|| !player.mayBuild() || !chamber.canExchangeGreenprint())
			return false;

		// Continue the ray from the upright selection shape to the backing or the installed sheet.
		// Use the click position so a turn since the last rotation packet doesn't shift the server's aim.
		float yaw = state.getValue(LargeCultureChamberBlock.FACING).toYRot() * Mth.DEG_TO_RAD;
		Vec3 ray = hit.getLocation().subtract(player.getEyePosition()).yRot(yaw).xRot(-TILT * Mth.DEG_TO_RAD);
		if (ray.z >= 0)
			return false;
		Vec3 center = chamber.greenprint().isEmpty() ? BACKING : PAPER;
		Vec3 local = hit.getLocation().subtract(Vec3.atCenterOf(hit.getBlockPos())).yRot(yaw)
			.add(.5, .5, .5).subtract(center).xRot(-TILT * Mth.DEG_TO_RAD);
		Vec3 point = local.subtract(ray.scale(local.z / ray.z));
		return Math.abs(point.x) <= HALF_SIZE && Math.abs(point.y) <= HALF_SIZE;
	}
}
