package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.render.CachedBuffers;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

public final class ChamberHatch extends BakedModelWrapper<BakedModel> {
	public static final PartialModel LEFT =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/hatch_left"));
	public static final PartialModel RIGHT =
		PartialModel.of(CreateBiotech.asResource("block/large_culture_chamber/hatch_right"));

	private static final AABB TILE = new AABB(0, 0, 0, 1, 1, 1);
	private static final ModelProperty<Vec3> OFFSET = new ModelProperty<>();
	// Only open tiles need data. Chunk mesh workers cannot look up a stand up to 31 blocks away.
	private static final Map<Level, Map<BlockPos, Vec3>> OPEN = new MapMaker().weakKeys().makeMap();

	private final BakedModel recess;
	private final boolean packager;

	private ChamberHatch(BakedModel closed, BakedModel recess, boolean packager) {
		super(closed);
		this.recess = recess;
		this.packager = packager;
	}

	public static void register(ModelEvent.ModifyBakingResult event) {
		// The solid infill is the two panel tops joined into one quad. Keep that surface
		// in the terrain mesh at rest, including shadow passes and distant sections.
		var models = event.getModels();
		for (BlockState state : CBBlocks.LARGE_CULTURE_CHAMBER.get().getStateDefinition().getPossibleStates()) {
			if (state.getValue(LargeCultureChamberBlock.PART) != LargeCultureChamberBlock.ANCHOR_PART)
				continue;
			BlockState closed = state.setValue(LargeCultureChamberBlock.PART,
				ChamberDimensions.FLOOR_FILL + LargeCultureChamberBlock.ANCHOR_PART);
			var anchorKey = BlockModelShaper.stateToModelLocation(state);
			var floorKey = BlockModelShaper.stateToModelLocation(closed);
			BakedModel deck = models.get(floorKey);
			BakedModel recess = models.get(anchorKey);
			if (deck == null || recess == null)
				continue;
			models.put(anchorKey, new ChamberHatch(deck, recess, true));
			models.put(floorKey, new ChamberHatch(deck, recess, false));
		}
	}

	static void setOpen(Level level, Vec3 center, boolean open) {
		var tiles = OPEN.computeIfAbsent(level, ignored -> new ConcurrentHashMap<>());
		// Each axis touches one tile for an odd span, or two half tiles for an even span.
		BlockPos first = BlockPos.containing(center.x - .5, center.y, center.z - .5);
		for (BlockPos cursor : BlockPos.betweenClosed(first, BlockPos.containing(center))) {
			BlockPos pos = cursor.immutable();
			if (open)
				tiles.put(pos, center.subtract(Vec3.atBottomCenterOf(pos)));
			else
				tiles.remove(pos);
			if (level.isLoaded(pos)) {
				BlockState state = level.getBlockState(pos);
				level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
			}
		}
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter world, BlockPos pos, BlockState state, ModelData data) {
		// Ponder supplies its own level directly. Terrain rendering supplies a chunk region.
		Level level = world instanceof Level direct ? direct : Minecraft.getInstance().level;
		var tiles = level == null ? null : OPEN.get(level);
		Vec3 offset = tiles == null ? null : tiles.get(pos);
		return offset == null ? super.getModelData(world, pos, state, data) : data.derive().with(OFFSET, offset).build();
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		return packager ? recess.getParticleIcon(data) : super.getParticleIcon(data);
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		Vec3 offset = data.get(OFFSET);
		if (offset == null || side != null)
			return super.getQuads(state, side, random, data, renderType);
		List<BakedQuad> lining = recess.getQuads(state, null, random, data, renderType);
		double dx = offset.x, dz = offset.z;
		if (dx == 0 && dz == 0)
			return lining;

		// Keep the underside and the one or two strips of deck outside the opening.
		List<BakedQuad> result = new ArrayList<>(6);
		for (BakedQuad quad : super.getQuads(state, null, random, data, renderType)) {
			if (quad.getDirection() != Direction.UP) {
				result.add(quad);
				continue;
			}
			if (dx != 0)
				result.add(crop(quad, TILE.contract(dx, 0, 0), Vec3.ZERO));
			if (dz != 0)
				result.add(crop(quad, TILE.contract(-dx, 0, dz), Vec3.ZERO));
		}
		// Clip the well in its own coordinates. Its walls face inward, so omit the ones
		// beyond this tile instead of clamping them into a divider across the opening.
		AABB slice = TILE.contract(dx, 0, dz);
		for (BakedQuad quad : lining) {
			Direction face = quad.getDirection();
			if (face != Direction.DOWN && face.getStepX() * dx + face.getStepZ() * dz >= 0)
				result.add(crop(quad, slice, offset));
		}
		return result;
	}

	private static BakedQuad crop(BakedQuad quad, AABB bounds, Vec3 offset) {
		// All horizontal edges span one block, but only a fraction of the atlas.
		// Interpolate the baked UVs along both edges, including rotations of the lining.
		int[] src = quad.getVertices();
		int[] dst = src.clone();
		for (int i = 0; i < 4; i++) {
			Vec3 p = BakedQuadHelper.getXYZ(src, i);
			Vec3 clipped = new Vec3(Mth.clamp(p.x, bounds.minX, bounds.maxX), p.y,
				Mth.clamp(p.z, bounds.minZ, bounds.maxZ));
			BakedQuadHelper.setXYZ(dst, i, clipped.add(offset));
			Vec3 delta = clipped.subtract(p);
			if (delta.lengthSqr() == 0)
				continue;
			float u = BakedQuadHelper.getU(src, i), v = BakedQuadHelper.getV(src, i);
			for (int step = 1; step <= 3; step += 2) {
				int j = (i + step) & 3;
				float t = (float) delta.dot(BakedQuadHelper.getXYZ(src, j).subtract(p));
				u += t * (BakedQuadHelper.getU(src, j) - BakedQuadHelper.getU(src, i));
				v += t * (BakedQuadHelper.getV(src, j) - BakedQuadHelper.getV(src, i));
			}
			BakedQuadHelper.setU(dst, i, u);
			BakedQuadHelper.setV(dst, i, v);
		}
		return BakedQuadHelper.cloneWithCustomGeometry(quad, dst);
	}

	static void render(BlockState state, PoseStack pose, MultiBufferSource buffer, int light, float openness,
		float descent) {
		if (openness >= 1)
			return;
		// Follow the falling body on the way out. Return at the normal height once it clears the hatch.
		float unseat = 1 / 6f;
		float drop = Math.min(1, openness / unseat) / 16f + descent;
		float slide = Math.max(0, (openness - unseat) / (1 - unseat)) * .5f;
		float yaw = -state.getValue(LargeCultureChamberBlock.FACING).toYRot();
		var vertices = buffer.getBuffer(RenderType.cutout());
		CachedBuffers.partial(LEFT, state).rotateYCenteredDegrees(yaw)
			.translate(-slide, -drop, 0).light(light).renderInto(pose, vertices);
		CachedBuffers.partial(RIGHT, state).rotateYCenteredDegrees(yaw)
			.translate(slide, -drop, 0).light(light).renderInto(pose, vertices);
	}
}
