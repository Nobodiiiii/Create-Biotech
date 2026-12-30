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

import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.CLOSE_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.DROP_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.OPEN_TICKS;
import static com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberBlockEntity.RELEASE_TICKS;

public final class LargeCultureChamberRenderer implements BlockEntityRenderer<LargeCultureChamberBlockEntity> {
	private static final int DIRECT_OPEN_TICKS = 6;
	// The mining client can predict removal of the hatch before the server's request arrives.
	private static final Cache<BlockPos, LargeCultureChamberBlockEntity> REMOVED = CacheBuilder.newBuilder()
		.weakValues().maximumSize(32).expireAfterWrite(2, TimeUnit.SECONDS).build();
	public static final PartialModel PAPER =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/greenprint"));

	public LargeCultureChamberRenderer(BlockEntityRendererProvider.Context context) {}

	static void rememberRemoved(LargeCultureChamberBlockEntity be) {
		REMOVED.put(be.getBlockPos(), be);
	}

	public static void reportDeath(ClientLevel level, ChamberDeathPacket request) {
		var be = level.getBlockEntity(request.anchor()) instanceof LargeCultureChamberBlockEntity current
			? current : REMOVED.getIfPresent(request.anchor());
		if (be == null || be.getLevel() != level || !isController(be) || be.releasing())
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

	private static void orient(PoseStack pose, Direction facing) {
		pose.translate(.5, 0, .5);
		pose.mulPose(Axis.YP.rotationDegrees(-facing.toYRot()));
	}

	private static boolean isController(LargeCultureChamberBlockEntity be) {
		return be.getBlockState().getValue(LargeCultureChamberBlock.PART) == LargeCultureChamberBlock.ANCHOR_PART;
	}

	static float descent(float time, boolean direct) {
		float fall = Math.min(1, time / DROP_TICKS);
		return (ChamberSpace.FLOOR - ChamberSpace.WELL_FLOOR) * (direct ? fall : fall * fall * fall);
	}

	@Override
	public AABB getRenderBoundingBox(LargeCultureChamberBlockEntity be) {
		if (!isController(be))
			return new AABB(be.getBlockPos());
		Direction facing = be.getBlockState().getValue(LargeCultureChamberBlock.FACING);
		AABB chamber = be.dimensions().bounds(be.getBlockPos(), facing);
		if (!be.ruptured() || be.growth(0) <= 0)
			return chamber;
		var body = GreenprintPreview.growingBody(be.specimen());
		if (body == null)
			return chamber;
		boolean alongZ = facing.getAxis() == Direction.Axis.Z;
		double extraX = Math.max(0, (alongZ ? body.width() : body.depth()) * .52 - chamber.getXsize() * .5);
		double extraZ = Math.max(0, (alongZ ? body.depth() : body.width()) * .52 - chamber.getZsize() * .5);
		double extraY = Math.max(0, ChamberSpace.FLOOR + body.height() * (1 + ChamberGrowthRenderer.SWELL_HEIGHT)
			- chamber.getYsize());
		return chamber.inflate(extraX, 0, extraZ).expandTowards(0, extraY, 0);
	}

	@Override
	public boolean shouldRenderOffScreen(LargeCultureChamberBlockEntity be) {
		// The paper or growing body can be visible even when the hatch's section is out of view.
		return isController(be);
	}

	@Override
	public boolean shouldRender(LargeCultureChamberBlockEntity be, Vec3 camera) {
		return isController(be) && (BlockEntityRenderer.super.shouldRender(be, camera)
			|| getRenderBoundingBox(be).distanceToSqr(camera) < Mth.square(getViewDistance()));
	}

	@Override
	public void render(LargeCultureChamberBlockEntity be, float partialTick, PoseStack pose,
		MultiBufferSource buffer, int packedLight, int overlay) {
		BlockState state = be.getBlockState();
		if (be.getLevel() == null || !isController(be) || !be.releasing() && be.greenprint().isEmpty())
			return;
		int insideLight = LevelRenderer.getLightColor(be.getLevel(), be.getBlockPos().above());
		// Queue the mesh before the first fill and use its full resting bounds for the hatch.
		var body = be.slimeBatch() == null ? GreenprintPreview.growingBody(be.specimen()) : null;
		boolean direct = body != null && body.span() <= 1 && body.height() <= 1;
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
		if (be.greenprint().isEmpty())
			return;
		Direction facing = state.getValue(LargeCultureChamberBlock.FACING);
		ChamberDimensions size = be.dimensions();
		int light = LevelRenderer.getLightColor(be.getLevel(), size.coreFromAnchor(be.getBlockPos(), facing).relative(facing));
		pose.pushPose();
		try {
			orient(pose, facing);
			if (body != null && !body.parts().isEmpty())
				ChamberGrowthRenderer.render(be, body, direct, descent, partialTick, pose, buffer, insideLight);
			pose.translate(size.frontOffset() - .5, 0, size.frontDistance() - .5);
			CachedBuffers.partial(PAPER, state).light(light).renderInto(pose, buffer.getBuffer(RenderType.cutout()));

			// The inset sheet's front is half a pixel above the tilted backing.
			pose.translate(.5, 7 / 16f, 15 / 16f);
			pose.mulPose(Axis.XP.rotationDegrees(-22.5f));
			pose.translate(0, 4 / 16f, .5f / 16f + 1 / 1024f);
			pose.scale(.7f, .7f, .7f);
			GreenprintPreview.of(be.specimen()).renderOnPaper(pose, buffer, light);
		} finally {
			pose.popPose();
		}
	}
}
