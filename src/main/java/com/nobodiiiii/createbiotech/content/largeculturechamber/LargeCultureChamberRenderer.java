package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.concurrent.TimeUnit;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicDeathGeometryPacket;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.network.CBPackets;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.CLOSE_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.DROP_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.OPEN_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity.RELEASE_TICKS;

public final class LargeCultureChamberRenderer implements BlockEntityRenderer<CultureChamberCoreBlockEntity> {
	private static final int DIRECT_OPEN_TICKS = 6;
	// The mining client can predict removal of the stand before the server's request arrives.
	private static final Cache<BlockPos, CultureChamberCoreBlockEntity> REMOVED = CacheBuilder.newBuilder()
		.weakValues().maximumSize(32).expireAfterWrite(2, TimeUnit.SECONDS).build();
	public static final PartialModel PAPER =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/greenprint"));

	public LargeCultureChamberRenderer(BlockEntityRendererProvider.Context context) {}

	static void rememberRemoved(CultureChamberCoreBlockEntity be) {
		REMOVED.put(be.getBlockPos(), be);
	}

	public static void reportDeath(ClientLevel level, ChamberDeathPacket request) {
		var be = level.getBlockEntity(request.core()) instanceof CultureChamberCoreBlockEntity current
			? current : REMOVED.getIfPresent(request.core());
		if (be == null || be.getLevel() != level || be.releasing())
			return;
		var body = GreenprintPreview.growingBody(be.specimen());
		if (body == null || body.parts().isEmpty())
			return;
		PoseStack pose = new PoseStack();
		orient(pose, be.getBlockState().getValue(LargeCultureChamberBlock.FACING));
		var cubes = ChamberGrowthRenderer.deathGeometry(be, body, pose, request);
		if (!cubes.isEmpty() && cubes.size() <= SurgicalAssembly.MAX_CUBES)
			CBPackets.sendToServer(new SlimeMimicDeathGeometryPacket(request.entityId(), cubes));
	}

	static void orient(PoseStack pose, Direction facing) {
		pose.translate(.5, 0, .5);
		pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
	}

	static float descent(float time, boolean direct) {
		float fall = Math.min(1, time / DROP_TICKS);
		return (ChamberSpace.FLOOR - ChamberSpace.WELL_FLOOR) * (direct ? fall : fall * fall * fall);
	}

	@Override
	public AABB getRenderBoundingBox(CultureChamberCoreBlockEntity be) {
		if (!be.formed())
			return new AABB(be.getBlockPos());
		Direction facing = be.getBlockState().getValue(LargeCultureChamberBlock.FACING);
		AABB chamber = be.dimensions().bounds(be.anchor(), facing);
		if (!be.ruptured() || be.growth(0) <= 0)
			return chamber;
		var body = GreenprintPreview.growingBody(be.specimen());
		if (body == null)
			return chamber;
		boolean alongZ = (facing.getAxis() == Direction.Axis.Z) != be.fluids().turned();
		double extraX = Math.max(0, (alongZ ? body.width() : body.depth()) * .52 - chamber.getXsize() * .5);
		double extraZ = Math.max(0, (alongZ ? body.depth() : body.width()) * .52 - chamber.getZsize() * .5);
		double extraY = Math.max(0, ChamberSpace.FLOOR + body.height() * (1 + ChamberGrowthRenderer.SWELL_HEIGHT)
			- chamber.getYsize());
		return chamber.inflate(extraX, 0, extraZ).expandTowards(0, extraY, 0);
	}

	@Override
	public boolean shouldRenderOffScreen(CultureChamberCoreBlockEntity be) {
		// The paper or growing body can be visible even when the stand's section is out of view.
		return be.formed();
	}

	@Override
	public boolean shouldRender(CultureChamberCoreBlockEntity be, Vec3 camera) {
		return BlockEntityRenderer.super.shouldRender(be, camera)
			|| be.formed() && getRenderBoundingBox(be).distanceToSqr(camera) < Mth.square(getViewDistance());
	}

	@Override
	public void render(CultureChamberCoreBlockEntity be, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int packedLight, int overlay) {
		if (be.getLevel() == null)
			return;
		if (!be.formed()) {
			pose.pushPose();
			try {
				orient(pose, be.facing());
				pose.translate(0, .5, 0);
				CultureChamberCoreItemRenderer.renderTotem(be.getLevel(), pose, buffer, packedLight, overlay);
			} finally {
				pose.popPose();
			}
		} else if (be.releasing() || !be.greenprint().isEmpty() && !be.fluids().tooLarge()) {
			BlockPos hatch = be.anchor();
			pose.pushPose();
			try {
				pose.translate(hatch.getX() - be.getBlockPos().getX(), 0, hatch.getZ() - be.getBlockPos().getZ());
				renderAtHatch(be, be.getBlockState(), partialTick, pose, buffer, LevelRenderer.getLightColor(be.getLevel(), hatch.above()));
			} finally {
				pose.popPose();
			}
		}
		if (be.greenprint().isEmpty())
			return;

		// The rack is fixed to the core, even without a floor or while rebuilding at a different size.
		int light = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().relative(be.facing()));
		pose.pushPose();
		try {
			orient(pose, be.facing());
			pose.translate(-.5, 0, -.5);
			CachedBuffers.partial(PAPER, be.getBlockState()).light(light).renderInto(pose, buffer.getBuffer(RenderType.cutout()));
			pose.translate(.5, 7 / 16f, 15 / 16f);
			pose.mulPose(Axis.XP.rotationDegrees(-GreenprintHolder.TILT));
			pose.translate(0, 4 / 16f, .5f / 16f + 1 / 1024f);
			pose.scale(.7f, .7f, .7f);
			GreenprintPreview.of(be.specimen()).renderOnPaper(pose, buffer, light);
		} finally {
			pose.popPose();
		}
	}

	private void renderAtHatch(CultureChamberCoreBlockEntity be, BlockState state, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int insideLight) {
		// A captured occupant can be unrelated to the Greenprint currently on the stand.
		var body = !be.packingBox().isEmpty() ? GreenprintPreview.packedBody(be.packingBox())
			: be.fluids().tooLarge() ? null : GreenprintPreview.growingBody(be.specimen());
		// Give small bodies the full alignment time when the hatch is away from the center.
		boolean direct = be.slimeBatch() == null && body != null && body.span() <= 1 && body.height() <= 1
			&& Math.abs(be.dimensions().centerOffsetX()) <= .5f && Math.abs(be.dimensions().centerOffsetZ()) <= .5f;
		float descent = 0;
		if (be.releasing()) {
			float time = be.releaseTime(partialTick);
			int openTicks = direct ? DIRECT_OPEN_TICKS : OPEN_TICKS;
			// Bodies that already fit descend immediately and reach the same landing cue.
			descent = descent(time, direct);
			float open = ChamberGrowthPulse.smooth(0, openTicks, time);
			float close = ChamberGrowthPulse.smooth(RELEASE_TICKS - CLOSE_TICKS, RELEASE_TICKS, time);
			ChamberHatch.render(state, pose, buffer, insideLight, open - close, time < openTicks ? descent : 0);
		}
		if (body == null || body.parts().isEmpty())
			return;
		pose.pushPose();
		try {
			orient(pose, be.facing());
			ChamberGrowthRenderer.render(be, body, direct, be.slimeBatch() == null ? descent : 0,
				partialTick, pose, buffer, insideLight);
		} finally {
			pose.popPose();
		}
	}
}
