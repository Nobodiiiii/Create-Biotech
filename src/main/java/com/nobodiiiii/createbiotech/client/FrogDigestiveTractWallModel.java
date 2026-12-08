package com.nobodiiiii.createbiotech.client;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock;
import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractWallBlock.Part;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** Mirrors half of each straight portal-frame side so the assembled frame has full 4-axis (D4) symmetry. */
public final class FrogDigestiveTractWallModel extends BakedModelWrapper<BakedModel> {

	private static final int MAX_EDGE_SEARCH = 4;
	private static final ModelProperty<Boolean> FLIP_U = new ModelProperty<>();

	private static final ResourceLocation WALL_EDGE = CreateBiotech.asResource("block/frog_digestive_tract_wall_edge");
	private static final ResourceLocation WALL_TOP = CreateBiotech.asResource("block/frog_digestive_tract_wall_top");

	private final Map<QuadKey, List<BakedQuad>> quadCache = new ConcurrentHashMap<>();

	public FrogDigestiveTractWallModel(BakedModel originalModel) {
		super(originalModel);
	}

	public static ModelData modelData(boolean flipU) {
		return flipU ? ModelData.builder().with(FLIP_U, Boolean.TRUE).build() : ModelData.EMPTY;
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter view, BlockPos pos, BlockState state, ModelData data) {
		if (!(state.getBlock() instanceof FrogDigestiveTractWallBlock))
			return data;
		Part part = state.getValue(FrogDigestiveTractWallBlock.PART);
		if (part.isCorner())
			return data;

		Direction facing = state.getValue(FrogDigestiveTractWallBlock.FACING);
		Direction u0Dir = u0Direction(part, facing);
		Direction u1Dir = u0Dir.getOpposite();
		int stepsToU0 = countSameSide(view, pos, facing, part, u0Dir);
		int stepsToU1 = countSameSide(view, pos, facing, part, u1Dir);
		if (stepsToU1 < stepsToU0)
			return data.derive().with(FLIP_U, Boolean.TRUE).build();
		return data;
	}

	private static Direction u0Direction(Part part, Direction facing) {
		// Base model UV orientation: u=0 points screen-left on BOTTOM, screen-right on TOP, UP on LEFT, DOWN on RIGHT.
		return switch (part) {
			case BOTTOM, PLAIN_BOTTOM -> facing.getClockWise();
			case TOP, PLAIN_TOP -> facing.getCounterClockWise();
			case LEFT, PLAIN_LEFT -> Direction.UP;
			case RIGHT, PLAIN_RIGHT -> Direction.DOWN;
			default -> facing.getClockWise();
		};
	}

	private static int countSameSide(BlockAndTintGetter view, BlockPos origin, Direction facing, Part part,
		Direction step) {
		BlockPos.MutableBlockPos cursor = origin.mutable();
		int count = 0;
		for (int i = 1; i <= MAX_EDGE_SEARCH; i++) {
			cursor.move(step);
			BlockState neighbor = view.getBlockState(cursor);
			if (neighbor.getBlock() instanceof FrogDigestiveTractWallBlock
				&& neighbor.getValue(FrogDigestiveTractWallBlock.FACING) == facing
				&& sameEdgeSide(part, neighbor.getValue(FrogDigestiveTractWallBlock.PART))) {
				count = i;
			} else {
				break;
			}
		}
		return count;
	}

	private static boolean sameEdgeSide(Part a, Part b) {
		return edgeGroup(a) == edgeGroup(b);
	}

	private static int edgeGroup(Part part) {
		return switch (part) {
			case BOTTOM, PLAIN_BOTTOM -> 0;
			case TOP, PLAIN_TOP -> 1;
			case LEFT, PLAIN_LEFT -> 2;
			case RIGHT, PLAIN_RIGHT -> 3;
			default -> -1;
		};
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		List<BakedQuad> quads = super.getQuads(state, side, random, data, renderType);
		if (state == null || !Boolean.TRUE.equals(data.get(FLIP_U)) || quads.isEmpty())
			return quads;
		QuadKey key = new QuadKey(state, side, renderType);
		return quadCache.computeIfAbsent(key,
			k -> quads.stream().map(FrogDigestiveTractWallModel::flipIfWallStripe).toList());
	}

	private static BakedQuad flipIfWallStripe(BakedQuad quad) {
		TextureAtlasSprite sprite = quad.getSprite();
		ResourceLocation name = sprite.contents().name();
		if (!WALL_EDGE.equals(name) && !WALL_TOP.equals(name))
			return quad;

		int[] vertices = quad.getVertices().clone();
		float uSum = sprite.getU0() + sprite.getU1();
		for (int vertex = 0; vertex < 4; vertex++) {
			float u = BakedQuadHelper.getU(vertices, vertex);
			BakedQuadHelper.setU(vertices, vertex, uSum - u);
		}
		return new BakedQuad(vertices, quad.getTintIndex(), quad.getDirection(), sprite, quad.isShade(),
			quad.hasAmbientOcclusion());
	}

	private record QuadKey(BlockState state, @Nullable Direction side, @Nullable RenderType renderType) {}
}
