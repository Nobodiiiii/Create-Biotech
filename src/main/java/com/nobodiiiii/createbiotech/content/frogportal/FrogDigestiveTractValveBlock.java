package com.nobodiiiii.createbiotech.content.frogportal;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The four solid leaves in the stomach's south wall before the tail opens. */
public class FrogDigestiveTractValveBlock extends Block {

	public static final EnumProperty<Quadrant> QUADRANT = EnumProperty.create("quadrant", Quadrant.class);

	public FrogDigestiveTractValveBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(QUADRANT, Quadrant.BOTTOM_LEFT));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return FrogDigestiveTractBehaviour.X_AXIS_AABB;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return rotation == Rotation.CLOCKWISE_180 ? mirror(state, Mirror.FRONT_BACK) : state;
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return mirror == Mirror.FRONT_BACK ? state.setValue(QUADRANT, state.getValue(QUADRANT).mirror()) : state;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(QUADRANT);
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
