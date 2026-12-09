package com.nobodiiiii.createbiotech.client;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractBlock;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

/** Maps connected frog digestive tract portal planes onto the center of a shared 4x4 sprite. */
public final class FrogDigestiveTractModel extends BakedModelWrapper<BakedModel> {

	private static final int MAX_SPAN = 4;
	private static final ModelProperty<PortalTile> PORTAL_TILE = new ModelProperty<>();

	private final Map<PortalTile, List<BakedQuad>> quadCache = new ConcurrentHashMap<>();

	public FrogDigestiveTractModel(BakedModel originalModel) {
		super(originalModel);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter view, BlockPos pos, BlockState state, ModelData data) {
		if (!(state.getBlock() instanceof FrogDigestiveTractBlock))
			return data;
		Direction.Axis axis = state.getValue(BlockStateProperties.HORIZONTAL_AXIS);
		Direction negH = axis == Direction.Axis.X ? Direction.WEST : Direction.NORTH;
		Direction posH = axis == Direction.Axis.X ? Direction.EAST : Direction.SOUTH;

		int leftSteps = countSamePlane(view, pos, axis, negH);
		int rightSteps = countSamePlane(view, pos, axis, posH);
		int downSteps = countSamePlane(view, pos, axis, Direction.DOWN);
		int upSteps = countSamePlane(view, pos, axis, Direction.UP);

		int width = Math.min(MAX_SPAN, leftSteps + 1 + rightSteps);
		int height = Math.min(MAX_SPAN, downSteps + 1 + upSteps);

		int localH = Math.min(width - 1, leftSteps);
		int localY = Math.min(height - 1, downSteps);
		return data.derive().with(PORTAL_TILE, new PortalTile(axis, localH, localY, width, height)).build();
	}

	private static int countSamePlane(BlockAndTintGetter view, BlockPos origin, Direction.Axis axis, Direction step) {
		BlockPos.MutableBlockPos cursor = origin.mutable();
		int count = 0;
		for (int i = 1; i < MAX_SPAN; i++) {
			cursor.move(step);
			BlockState neighbor = view.getBlockState(cursor);
			if (neighbor.getBlock() instanceof FrogDigestiveTractBlock
				&& neighbor.getValue(BlockStateProperties.HORIZONTAL_AXIS) == axis) {
				count = i;
			} else {
				break;
			}
		}
		return count;
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		List<BakedQuad> quads = super.getQuads(state, side, random, data, renderType);
		PortalTile tile = data.get(PORTAL_TILE);
		if (tile == null || side != null || quads.isEmpty())
			return quads;
		return quadCache.computeIfAbsent(tile,
			key -> quads.stream().map(quad -> remapQuad(quad, key)).toList());
	}

	private static BakedQuad remapQuad(BakedQuad quad, PortalTile tile) {
		int[] vertices = quad.getVertices().clone();
		TextureAtlasSprite sprite = quad.getSprite();
		float u0 = sprite.getU0(), u1 = sprite.getU1();
		float v0 = sprite.getV0(), v1 = sprite.getV1();
		if (u0 == u1 || v0 == v1)
			return quad;

		Direction face = quad.getDirection();
		// NORTH (+X is screen left -> u=0) and EAST (+Z is screen left -> u=0) mirror horizontal index.
		boolean invertH = face == Direction.NORTH || face == Direction.EAST;
		int col = invertH ? (tile.width() - 1 - tile.localH()) : tile.localH();
		int row = tile.height() - 1 - tile.localY();
		float cropLeft = (MAX_SPAN - tile.width()) / 2f;
		float cropTop = (MAX_SPAN - tile.height()) / 2f;

		for (int vertex = 0; vertex < 4; vertex++) {
			float uNorm = (BakedQuadHelper.getU(vertices, vertex) - u0) / (u1 - u0);
			float vNorm = (BakedQuadHelper.getV(vertices, vertex) - v0) / (v1 - v0);
			float mappedU = (cropLeft + col + uNorm) / MAX_SPAN;
			float mappedV = (cropTop + row + vNorm) / MAX_SPAN;
			BakedQuadHelper.setU(vertices, vertex, sprite.getU(mappedU));
			BakedQuadHelper.setV(vertices, vertex, sprite.getV(mappedV));
		}
		return new BakedQuad(vertices, quad.getTintIndex(), face, sprite, quad.isShade(), quad.hasAmbientOcclusion());
	}

	private record PortalTile(Direction.Axis axis, int localH, int localY, int width, int height) {}
}
