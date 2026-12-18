package com.nobodiiiii.createbiotech.content.frogportal;

import org.jetbrains.annotations.Nullable;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.equipment.wrench.IWrenchable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.chunk.LightChunk;
import net.minecraft.world.phys.shapes.VoxelShape;

public class FrogStomachFungusStemBlock extends RotatedPillarBlock implements IWrenchable {

	public static final MapCodec<FrogStomachFungusStemBlock> CODEC = simpleCodec(FrogStomachFungusStemBlock::new);
	private static final BooleanProperty CAP_NEGATIVE = BooleanProperty.create("cap_negative");
	private static final BooleanProperty CAP_POSITIVE = BooleanProperty.create("cap_positive");
	private static final Direction[] SIDES = Direction.values();

	public FrogStomachFungusStemBlock(Properties properties) {
		// Dynamic shapes bypass the cached solidity calculation.
		super(properties.dynamicShape().forceSolidOn());
		registerDefaultState(defaultBlockState().setValue(CAP_NEGATIVE, false).setValue(CAP_POSITIVE, false));
	}

	@Override
	public MapCodec<FrogStomachFungusStemBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(CAP_NEGATIVE, CAP_POSITIVE);
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		Direction face = context.getClickedFace();
		if (face.getAxis() != state.getValue(AXIS))
			return InteractionResult.PASS;
		Level level = context.getLevel();
		if (!level.isClientSide && level.setBlockAndUpdate(context.getClickedPos(), state.cycle(capProperty(face))))
			IWrenchable.playRotateSound(level, context.getClickedPos());
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		Direction positive = Direction.fromAxisAndDirection(state.getValue(AXIS), AxisDirection.POSITIVE);
		return orientCaps(state, rotation.rotate(positive));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		Direction positive = Direction.fromAxisAndDirection(state.getValue(AXIS), AxisDirection.POSITIVE);
		return orientCaps(state, mirror.mirror(positive));
	}

	private static BlockState orientCaps(BlockState state, Direction positive) {
		return state.setValue(AXIS, positive.getAxis())
			.setValue(capProperty(positive), state.getValue(CAP_POSITIVE))
			.setValue(capProperty(positive.getOpposite()), state.getValue(CAP_NEGATIVE));
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		Axis axis = state.getValue(AXIS);
		int openings = sideConnections(level, pos, state);
		Direction positive = Direction.fromAxisAndDirection(axis, AxisDirection.POSITIVE);
		if (!isCapped(state, positive))
			openings |= FrogStemDuctShape.sideBit(positive);
		if (!isCapped(state, positive.getOpposite()))
			openings |= FrogStemDuctShape.sideBit(positive.getOpposite());
		return FrogStemDuctShape.forOpenings(axis, openings);
	}

	@Override
	protected boolean useShapeForLightOcclusion(BlockState state) {
		return true;
	}

	@Nullable
	static Axis stemAxis(@Nullable BlockState state) {
		return state != null && state.getBlock() instanceof FrogStomachFungusStemBlock ? state.getValue(AXIS) : null;
	}

	public static boolean isCapped(BlockState state, Direction face) {
		return state.getValue(AXIS) == face.getAxis() && state.getValue(capProperty(face));
	}

	static BlockState capEnd(BlockState state, Direction face) {
		return state.setValue(capProperty(face), true);
	}

	static boolean hasOpenEnd(@Nullable BlockState state, Direction end) {
		return stemAxis(state) == end.getAxis() && !isCapped(state, end);
	}

	private static BooleanProperty capProperty(Direction face) {
		return face.getAxisDirection() == AxisDirection.POSITIVE ? CAP_POSITIVE : CAP_NEGATIVE;
	}

	public static int sideConnections(BlockGetter level, BlockPos pos, BlockState state) {
		Axis axis = state.getValue(AXIS);
		int sides = 0;
		for (Direction side : SIDES) {
			Axis sideAxis = side.getAxis();
			if (sideAxis == axis)
				continue;
			BlockPos neighbor = pos.relative(side);
			if (hasOpenEnd(neighborState(level, pos, neighbor), side.getOpposite()))
				sides |= FrogStemDuctShape.sideBit(side);
		}
		return sides;
	}

	@Nullable
	private static BlockState neighborState(BlockGetter level, BlockPos pos, BlockPos neighbor) {
		if (level instanceof ServerLevel server) {
			// Occlusion runs on the light thread. Level.getBlockState can wait for the server even for loaded chunks.
			LightChunk chunk = server.getChunkSource().getChunkForLighting(
				SectionPos.blockToSectionCoord(neighbor.getX()), SectionPos.blockToSectionCoord(neighbor.getZ()));
			return chunk == null ? null : chunk.getBlockState(neighbor);
		}
		// A single chunk masks X/Z to local coordinates, wrapping edge neighbors to its opposite side.
		if (level instanceof LightChunk && ChunkPos.asLong(pos) != ChunkPos.asLong(neighbor))
			return null;
		if (level instanceof Level world && !world.isLoaded(neighbor))
			return null;
		return level.getBlockState(neighbor);
	}
}
