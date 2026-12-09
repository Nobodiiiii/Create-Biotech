package com.nobodiiiii.createbiotech.client;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.joml.Vector3f;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctShape;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachFungusStemBlock;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.BlockElement;
import net.minecraft.client.renderer.block.model.BlockElementFace;
import net.minecraft.client.renderer.block.model.BlockFaceUV;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.Material;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.util.RandomSource;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;

final class FrogStemDuctModel extends BakedModelWrapper<BakedModel> {
	private static final ModelProperty<Mesh> JUNCTION = new ModelProperty<>();
	private static final FaceBakery BAKERY = new FaceBakery();
	private static final Direction[] DIRECTIONS = Direction.values();
	private static final int SIZE = FrogStemDuctShape.GRID_SIZE;
	private final Mesh[] junctions = new Mesh[FrogStemDuctShape.ALL_SIDES + 1];

	static void register(ModelEvent.ModifyBakingResult event) {
		var block = CBBlocks.FROG_STOMACH_FUNGUS_STEM.get();
		TextureAtlasSprite side = event.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS,
			CreateBiotech.asResource("block/frog_stomach_fungus_stem")));
		TextureAtlasSprite end = event.getTextureGetter().apply(new Material(InventoryMenu.BLOCK_ATLAS,
			CreateBiotech.asResource("block/frog_stomach_fungus_stem_top")));
		for (BlockState state : block.getStateDefinition().getPossibleStates()) {
			BlockModelRotation rotation = switch (state.getValue(FrogStomachFungusStemBlock.AXIS)) {
				case X -> BlockModelRotation.X90_Y90;
				case Y -> BlockModelRotation.X0_Y0;
				case Z -> BlockModelRotation.X90_Y0;
			};
			event.getModels().computeIfPresent(BlockModelShaper.stateToModelLocation(state),
				(location, model) -> new FrogStemDuctModel(model, state, rotation, side, end));
		}
	}

	private FrogStemDuctModel(BakedModel originalModel, BlockState state, BlockModelRotation rotation,
		TextureAtlasSprite side, TextureAtlasSprite end) {
		super(originalModel);
		var matrix = rotation.getRotation().getMatrix();
		Direction top = Direction.rotate(matrix, Direction.UP);
		int axialOpenings = 0;
		if (!FrogStomachFungusStemBlock.isCapped(state, top))
			axialOpenings |= FrogStemDuctShape.sideBit(Direction.UP);
		if (!FrogStomachFungusStemBlock.isCapped(state, top.getOpposite()))
			axialOpenings |= FrogStemDuctShape.sideBit(Direction.DOWN);
		int lateral = FrogStemDuctShape.lateralSides(Axis.Y);
		for (int mask = 1; mask <= FrogStemDuctShape.ALL_SIDES; mask++) {
			if ((mask & ~lateral) != 0)
				continue;
			int worldMask = 0;
			for (Direction direction : DIRECTIONS) {
				if ((mask & FrogStemDuctShape.sideBit(direction)) != 0) {
					Direction rotated = Direction.rotate(matrix, direction);
					worldMask |= FrogStemDuctShape.sideBit(rotated);
				}
			}
			junctions[worldMask] = bake(FrogStemDuctShape.forOpenings(Axis.Y, mask | axialOpenings), rotation, side, end);
		}
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter level, BlockPos pos, BlockState state, ModelData data) {
		ModelData base = super.getModelData(level, pos, state, data);
		int connections = FrogStomachFungusStemBlock.sideConnections(level, pos, state);
		return connections == 0 ? base : base.derive().with(JUNCTION, junctions[connections]).build();
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		Mesh junction = data.get(JUNCTION);
		if (junction == null)
			return super.getQuads(state, side, random, data, renderType);
		return side == null ? junction.inner() : junction.outer().getOrDefault(side, List.of());
	}

	private static Mesh bake(FrogStemDuctShape shape, BlockModelRotation rotation,
		TextureAtlasSprite side, TextureAtlasSprite end) {
		// Each row stores the exposed cells on one plane, so adjacent faces can share a quad.
		int[][][] rows = new int[DIRECTIONS.length][SIZE + 1][SIZE];
		shape.forAllFaces((face, x, y, z) -> {
			int axis = face.getAxis().ordinal();
			int[] cell = { x, y, z };
			int plane = cell[axis] + (face.getAxisDirection() == AxisDirection.POSITIVE ? 1 : 0);
			rows[face.get3DDataValue()][plane][cell[(axis + 2) % 3]] |= 1 << cell[(axis + 1) % 3];
		});
		List<BakedQuad> inner = new ArrayList<>();
		Map<Direction, List<BakedQuad>> outer = new EnumMap<>(Direction.class);
		for (Direction face : DIRECTIONS) {
			TextureAtlasSprite sprite = face.getAxis() == Axis.Y ? end : side;
			for (int plane = 0; plane <= SIZE; plane++) {
				int[] planeRows = rows[face.get3DDataValue()][plane];
				for (int row = 0; row < SIZE; row++) {
					while (planeRows[row] != 0) {
						int first = Integer.numberOfTrailingZeros(planeRows[row]);
						int width = Integer.numberOfTrailingZeros(~(planeRows[row] >>> first));
						int columns = ((1 << width) - 1) << first;
						int lastRow = row;
						do {
							planeRows[lastRow] &= ~columns;
							lastRow++;
						} while (lastRow < SIZE && (planeRows[lastRow] & columns) == columns);
						BakedQuad quad = bakeQuad(face, plane, first, row, first + width, lastRow, sprite, rotation);
						if (plane == 0 || plane == SIZE)
							outer.computeIfAbsent(quad.getDirection(), direction -> new ArrayList<>()).add(quad);
						else
							inner.add(quad);
					}
				}
			}
		}
		outer.replaceAll((direction, quads) -> List.copyOf(quads));
		return new Mesh(List.copyOf(inner), Map.copyOf(outer));
	}

	private static BakedQuad bakeQuad(Direction face, int plane, int firstColumn, int firstRow, int lastColumn,
		int lastRow, TextureAtlasSprite sprite, BlockModelRotation rotation) {
		Vector3f from = vertex(face.getAxis(), plane, firstColumn, firstRow);
		Vector3f to = vertex(face.getAxis(), plane, lastColumn, lastRow);
		var elementFace = new BlockElementFace(null, BlockElementFace.NO_TINT, "", new BlockFaceUV(null, 0));
		// The element assigns the same block-aligned UVs as the straight stem model.
		var element = new BlockElement(from, to, Map.of(face, elementFace), null, true);
		return BAKERY.bakeQuad(element.from, element.to, elementFace, sprite, face, rotation, null, true);
	}

	private static Vector3f vertex(Axis axis, int plane, int column, int row) {
		Vector3f vertex = new Vector3f();
		vertex.setComponent(axis.ordinal(), FrogStemDuctShape.pixelEdge(plane));
		vertex.setComponent((axis.ordinal() + 1) % 3, FrogStemDuctShape.pixelEdge(column));
		vertex.setComponent((axis.ordinal() + 2) % 3, FrogStemDuctShape.pixelEdge(row));
		return vertex;
	}

	private record Mesh(List<BakedQuad> inner, Map<Direction, List<BakedQuad>> outer) {}
}
