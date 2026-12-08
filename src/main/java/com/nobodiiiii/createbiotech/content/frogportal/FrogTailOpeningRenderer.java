package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nobodiiiii.createbiotech.client.FrogDigestiveTractWallModel;
import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock.Part;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSealedMucosaBlock.Mode;
import com.nobodiiiii.createbiotech.content.frogportal.FrogTailOpeningLayout.Rect;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.BlockRenderDispatcher;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;

public class FrogTailOpeningRenderer implements BlockEntityRenderer<FrogTailOpeningBlockEntity> {

	private static final float PORTAL_FRONT = 6 / 16.0f + 0.002f;
	private static final float PORTAL_BACK = 10 / 16.0f - 0.002f;
	private final BlockRenderDispatcher blocks;

	public FrogTailOpeningRenderer(BlockEntityRendererProvider.Context context) {
		blocks = context.getBlockRenderDispatcher();
	}

	@Override
	public boolean shouldRenderOffScreen(FrogTailOpeningBlockEntity opening) {
		// The opposite side can be in view even when the controller's chunk section is culled.
		return true;
	}

	@Override
	public AABB getRenderBoundingBox(FrogTailOpeningBlockEntity opening) {
		BlockPos anchor = opening.getBlockPos();
		int edge = FrogTailOpeningLayout.OPEN_SIZE;
		return AABB.encapsulatingFullBlocks(anchor.offset(-1, -1, -1), anchor.offset(edge, edge, 1));
	}

	@Override
	public void render(FrogTailOpeningBlockEntity opening, float partialTick, PoseStack pose,
		MultiBufferSource buffers, int packedLight, int overlay) {
		Level level = opening.getLevel();
		BlockPos anchor = opening.getBlockPos();
		if (level == null || !opening.isStarted() || !hasOpeningFootprint(level, anchor))
			return;

		float progress = FrogTailOpeningLayout.eased(opening.progress(partialTick));
		renderMucosa(level, anchor, progress, pose, buffers, overlay);
		for (var piece : FrogTailOpeningLayout.MOVING_FRAME) {
			BlockState state = FrogTailOpeningLayout.frameState(piece.part(), Direction.NORTH, true);
			drawBlock(state, piece.bounds(progress), frameModelData(piece.part(), piece.x(), piece.y()),
				level, anchor, pose, buffers, overlay);
		}
		if (progress > 0) {
			for (var piece : FrogTailOpeningLayout.PLAIN_FRAME) {
				BlockState state = FrogTailOpeningLayout.frameState(piece.part(), Direction.NORTH, false);
				drawBlock(state, piece.bounds(progress), frameModelData(piece.part(), piece.x(), piece.y()),
					level, anchor, pose, buffers, overlay);
			}
		}
		if (progress < 1) {
			for (int y = 1; y <= 2; y++)
				for (int x = 1; x <= 2; x++)
					drawBlock(FrogTailOpeningLayout.valveState(x == 2, y == 2),
						FrogTailOpeningLayout.valveBounds(x, y, progress), ModelData.EMPTY,
						level, anchor, pose, buffers, overlay);
		}
		renderPortal(level, anchor, progress, pose, buffers, overlay);
	}

	private static boolean hasOpeningFootprint(Level level, BlockPos anchor) {
		// Chunk updates may arrive separately when the frame spans a chunk border.
		int chunkZ = anchor.getZ() >> 4;
		int westChunk = (anchor.getX() - 1) >> 4;
		int eastChunk = (anchor.getX() + FrogTailOpeningLayout.OPEN_SIZE) >> 4;
		if (!level.getChunkSource().hasChunk(westChunk, chunkZ) || !level.getChunkSource().hasChunk(eastChunk, chunkZ))
			return false;
		for (BlockPos pos : FrogTailOpeningLayout.footprint(anchor)) {
			if (pos.equals(anchor))
				continue;
			BlockState state = level.getBlockState(pos);
			if (!state.is(CBBlocks.FROG_STOMACH_SEALED_MUCOSA.get())
				|| state.getValue(FrogStomachSealedMucosaBlock.MODE) == Mode.SEALED)
				return false;
		}
		return true;
	}

	private static ModelData frameModelData(Part part, int x, int y) {
		// In anchor space (viewed from north, +X is screen left): x<=1 is right half, y<=1 is bottom half.
		boolean flipU = switch (part) {
			case BOTTOM, PLAIN_BOTTOM -> x <= 1;
			case TOP, PLAIN_TOP -> x >= 2;
			case LEFT, PLAIN_LEFT -> y <= 1;
			case RIGHT, PLAIN_RIGHT -> y >= 2;
			default -> false;
		};
		return FrogDigestiveTractWallModel.modelData(flipU);
	}

	private void drawBlock(BlockState state, Rect bounds, ModelData modelData, Level level, BlockPos anchor,
		PoseStack pose, MultiBufferSource buffers, int overlay) {
		if (bounds.width() <= 0 || bounds.height() <= 0)
			return;
		int light = lightAt(level, anchor, Mth.floor((bounds.left() + bounds.right()) * 0.5f),
			Mth.floor((bounds.bottom() + bounds.top()) * 0.5f));
		pose.pushPose();
		pose.translate(bounds.left(), bounds.bottom(), 0);
		pose.scale(bounds.width(), bounds.height(), 1);
		blocks.renderSingleBlock(state, pose, buffers, light, overlay, modelData, null);
		pose.popPose();
	}

	private void renderMucosa(Level level, BlockPos anchor, float progress, PoseStack pose, MultiBufferSource buffers,
		int overlay) {
		if (progress >= 1)
			return;
		BlockState mucosa = CBBlocks.FROG_STOMACH_MUCOSA.get().defaultBlockState();
		TextureAtlasSprite sprite = blocks.getBlockModel(mucosa).getParticleIcon(ModelData.EMPTY);
		VertexConsumer out = buffers.getBuffer(Sheets.cutoutBlockSheet());
		float outerMin = -progress;
		float outerMax = FrogTailOpeningLayout.OPEN_SIZE + progress;
		for (int y = -1; y <= FrogTailOpeningLayout.OPEN_SIZE; y++) {
			for (int x = -1; x <= FrogTailOpeningLayout.OPEN_SIZE; x++) {
				if (!FrogTailOpeningLayout.isOuterRing(x, y))
					continue;
				int light = lightAt(level, anchor, x, y);
				float centreLeft = Math.max(x, outerMin);
				float centreRight = Math.min(x + 1, outerMax);
				drawFace(out, pose.last(), sprite, new Rect(x, y, Math.min(x + 1, outerMin), y + 1),
					x, y, 0, false, light, overlay);
				drawFace(out, pose.last(), sprite, new Rect(Math.max(x, outerMax), y, x + 1, y + 1),
					x, y, 0, false, light, overlay);
				drawFace(out, pose.last(), sprite, new Rect(centreLeft, y, centreRight, Math.min(y + 1, outerMin)),
					x, y, 0, false, light, overlay);
				drawFace(out, pose.last(), sprite, new Rect(centreLeft, Math.max(y, outerMax), centreRight, y + 1),
					x, y, 0, false, light, overlay);
			}
		}
	}

	private void renderPortal(Level level, BlockPos anchor, float progress, PoseStack pose, MultiBufferSource buffers,
		int overlay) {
		TextureAtlasSprite sprite = blocks.getBlockModel(FrogTailOpeningLayout.portalState()).getParticleIcon(ModelData.EMPTY);
		VertexConsumer out = buffers.getBuffer(Sheets.translucentCullBlockSheet());
		Rect aperture = FrogTailOpeningLayout.aperture(progress);
		int span = FrogTailOpeningLayout.OPEN_SIZE;
		for (int y = 0; y < span; y++) {
			for (int x = 0; x < span; x++) {
				Rect tile = new Rect(Math.max(x, aperture.left()), Math.max(y, aperture.bottom()),
					Math.min(x + 1, aperture.right()), Math.min(y + 1, aperture.top()));
				int ambient = lightAt(level, anchor, x, y);
				int light = LightTexture.pack(Math.max(11, LightTexture.block(ambient)), LightTexture.sky(ambient));
				drawPortalFace(out, pose.last(), sprite, tile, span, PORTAL_FRONT, false, light, overlay);
				drawPortalFace(out, pose.last(), sprite, tile, span, PORTAL_BACK, true, light, overlay);
			}
		}
	}

	private static void drawPortalFace(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, Rect bounds,
		int span, float z, boolean back, int light, int overlay) {
		if (bounds.width() <= 0 || bounds.height() <= 0)
			return;
		float a = back ? bounds.left() : bounds.right();
		float b = back ? bounds.right() : bounds.left();
		float invSpan = 1.0f / span;
		float u0 = sprite.getU((back ? a : span - a) * invSpan);
		float u1 = sprite.getU((back ? b : span - b) * invSpan);
		float v0 = sprite.getV((span - bounds.top()) * invSpan);
		float v1 = sprite.getV((span - bounds.bottom()) * invSpan);
		int normalZ = back ? 1 : -1;
		vertex(out, pose, a, bounds.top(), z, u0, v0, normalZ, light, overlay);
		vertex(out, pose, a, bounds.bottom(), z, u0, v1, normalZ, light, overlay);
		vertex(out, pose, b, bounds.bottom(), z, u1, v1, normalZ, light, overlay);
		vertex(out, pose, b, bounds.top(), z, u1, v0, normalZ, light, overlay);
	}

	private static int lightAt(Level level, BlockPos anchor, int x, int y) {
		return LevelRenderer.getLightColor(level, anchor.offset(x, y, -1));
	}

	private static void drawFace(VertexConsumer out, PoseStack.Pose pose, TextureAtlasSprite sprite, Rect bounds,
		int tileX, int tileY, float z, boolean back, int light, int overlay) {
		if (bounds.width() <= 0 || bounds.height() <= 0)
			return;
		float a = back ? bounds.left() : bounds.right();
		float b = back ? bounds.right() : bounds.left();
		float u0 = sprite.getU(back ? a - tileX : tileX + 1 - a);
		float u1 = sprite.getU(back ? b - tileX : tileX + 1 - b);
		float v0 = sprite.getV(tileY + 1 - bounds.top());
		float v1 = sprite.getV(tileY + 1 - bounds.bottom());
		int normalZ = back ? 1 : -1;
		vertex(out, pose, a, bounds.top(), z, u0, v0, normalZ, light, overlay);
		vertex(out, pose, a, bounds.bottom(), z, u0, v1, normalZ, light, overlay);
		vertex(out, pose, b, bounds.bottom(), z, u1, v1, normalZ, light, overlay);
		vertex(out, pose, b, bounds.top(), z, u1, v0, normalZ, light, overlay);
	}

	private static void vertex(VertexConsumer out, PoseStack.Pose pose, float x, float y, float z, float u, float v,
		int normalZ, int light, int overlay) {
		out.addVertex(pose, x, y, z).setColor(-1).setUv(u, v).setOverlay(overlay).setLight(light)
			.setNormal(pose, 0, 0, normalZ);
	}
}
