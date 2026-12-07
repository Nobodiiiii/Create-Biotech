package com.nobodiiiii.createbiotech.content.frogportal;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The four solid leaves occupying the portal plane before the tail opens. */
public class FrogDigestiveTractValveBlock extends Block {

	public static final EnumProperty<Quadrant> QUADRANT = EnumProperty.create("quadrant", Quadrant.class);

	public FrogDigestiveTractValveBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any()
			.setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X)
			.setValue(QUADRANT, Quadrant.BOTTOM_LEFT));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return FrogDigestiveTractBehaviour.getShape(state, level, pos, context);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return FrogDigestiveTractBehaviour.getStateForPlacement(defaultBlockState(), context);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		Direction.Axis axis = state.getValue(FrogDigestiveTractBehaviour.AXIS);
		// X is authored from north; the Z model turns that view clockwise to east.
		boolean flip = switch (rotation) {
			case CLOCKWISE_180 -> true;
			case CLOCKWISE_90 -> axis == Direction.Axis.Z;
			case COUNTERCLOCKWISE_90 -> axis == Direction.Axis.X;
			default -> false;
		};
		BlockState rotated = FrogDigestiveTractBehaviour.rotate(state, rotation);
		return flip ? rotated.setValue(QUADRANT, state.getValue(QUADRANT).mirror()) : rotated;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		Direction.Axis axis = state.getValue(FrogDigestiveTractBehaviour.AXIS);
		boolean flip = axis == Direction.Axis.X ? mirror == Mirror.FRONT_BACK : mirror == Mirror.LEFT_RIGHT;
		return flip ? state.setValue(QUADRANT, state.getValue(QUADRANT).mirror()) : state;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FrogDigestiveTractBehaviour.AXIS, QUADRANT);
	}

	public enum Quadrant implements StringRepresentable {
		BOTTOM_LEFT("bottom_left"), BOTTOM_RIGHT("bottom_right"), TOP_LEFT("top_left"), TOP_RIGHT("top_right");

		private final String name;

		Quadrant(String name) {
			this.name = name;
		}

		static Quadrant at(boolean left, boolean top) {
			return top ? (left ? TOP_LEFT : TOP_RIGHT) : (left ? BOTTOM_LEFT : BOTTOM_RIGHT);
		}

		private Quadrant mirror() {
			return switch (this) {
				case BOTTOM_LEFT -> BOTTOM_RIGHT;
				case BOTTOM_RIGHT -> BOTTOM_LEFT;
				case TOP_LEFT -> TOP_RIGHT;
				case TOP_RIGHT -> TOP_LEFT;
			};
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}
}
