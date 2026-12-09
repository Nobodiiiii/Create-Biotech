package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Solid corner or recessed slimeball socket in a digestive-tract frame. */
public class FrogDigestiveTractWallBlock extends Block {

	public static final BooleanProperty HAS_SLIME = BooleanProperty.create("slime");
	public static final DirectionProperty FACING = HorizontalDirectionalBlock.FACING;
	public static final EnumProperty<Part> PART = EnumProperty.create("part", Part.class);

	private static final VoxelShape[][] EMPTY_SHAPES = new VoxelShape[4][4];
	private static final VoxelShape[][] FILLED_OUTLINES = new VoxelShape[4][4];

	static {
		// North-facing bottom socket. Roll in the wall plane first, then turn towards the room.
		for (Direction facing : Direction.Plane.HORIZONTAL) {
			for (Part part : Part.values()) {
				if (!part.hasSocket())
					continue;
				int roll = part.roll;
				int yaw = (facing.get2DDataValue() + 2) % 4;
				int direction = facing.get2DDataValue();
				EMPTY_SHAPES[direction][roll] = Shapes.or(
					rotatedBox(0, 0, 6, 16, 16, 16, roll, yaw),
					rotatedBox(0, 0, 0, 16, 10, 6, roll, yaw),
					rotatedBox(0, 10, 0, 4, 16, 6, roll, yaw),
					rotatedBox(12, 10, 0, 16, 16, 6, roll, yaw));
				FILLED_OUTLINES[direction][roll] = Shapes.or(Shapes.block(),
					rotatedBox(4, 10, -2, 12, 18, 6, roll, yaw));
			}
		}
	}

	private static VoxelShape rotatedBox(double x0, double y0, double z0, double x1, double y1, double z1,
		int roll, int yaw) {
		for (int i = 0; i < roll; i++) {
			double nextY0 = 16 - x1;
			double nextY1 = 16 - x0;
			x0 = y0;
			x1 = y1;
			y0 = nextY0;
			y1 = nextY1;
		}
		for (int i = 0; i < yaw; i++) {
			double nextX0 = 16 - z1;
			double nextX1 = 16 - z0;
			z0 = x0;
			z1 = x1;
			x0 = nextX0;
			x1 = nextX1;
		}
		return Block.box(x0, y0, z0, x1, y1, z1);
	}

	public FrogDigestiveTractWallBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any()
			.setValue(HAS_SLIME, false)
			.setValue(PART, Part.BOTTOM)
			.setValue(FACING, Direction.NORTH));
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (level instanceof ServerLevel server && state.getValue(HAS_SLIME))
			FrogDigestiveTractFrame.tryFill(server, pos, state);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack heldItem, BlockState state, Level level, BlockPos pos,
		Player player, InteractionHand hand, BlockHitResult hit) {
		if (!state.getValue(PART).hasSocket() || !heldItem.is(Items.SLIME_BALL) || state.getValue(HAS_SLIME))
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (level.isClientSide)
			return ItemInteractionResult.SUCCESS;

		BlockState filledState = state.setValue(HAS_SLIME, true);
		Block.pushEntitiesUp(state, filledState, level, pos);
		if (!level.setBlock(pos, filledState, Block.UPDATE_CLIENTS))
			return ItemInteractionResult.FAIL;
		level.updateNeighbourForOutputSignal(pos, this);
		heldItem.consume(1, player);
		level.playSound(null, pos, SoundEvents.SLIME_BLOCK_PLACE, SoundSource.BLOCKS, 1.0f, 1.0f);
		if (level instanceof ServerLevel serverLevel) {
			FrogDigestiveTractFrame.tryFill(serverLevel, pos, filledState);
			FrogStomachSpace.tryActivatePortal(serverLevel, pos);
		}
		return ItemInteractionResult.CONSUME;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		Part part = state.getValue(PART);
		if (!part.hasSocket())
			return Shapes.block();
		int direction = state.getValue(FACING).get2DDataValue();
		return (state.getValue(HAS_SLIME) ? FILLED_OUTLINES : EMPTY_SHAPES)[direction][part.roll];
	}

	@Override
	protected VoxelShape getCollisionShape(BlockState state, BlockGetter level, BlockPos pos,
		CollisionContext context) {
		return state.getValue(HAS_SLIME) ? Shapes.block() : getShape(state, level, pos, context);
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		Part part = state.getValue(PART);
		// The translucent gel leaves the recessed wall visible and does not occlude adjacent faces.
		return part.hasSocket() ? EMPTY_SHAPES[state.getValue(FACING).get2DDataValue()][part.roll] : Shapes.block();
	}

	@Override
	protected boolean useShapeForLightOcclusion(BlockState state) {
		return true;
	}

	@Override
	protected boolean hasAnalogOutputSignal(BlockState state) {
		return true;
	}

	@Override
	protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
		return state.getValue(PART).hasSocket() && state.getValue(HAS_SLIME) ? 15 : 0;
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType pathType) {
		return false;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE)
			return state;
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
			.setValue(PART, state.getValue(PART).mirror());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(HAS_SLIME, FACING, PART);
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}

	/** Left and right are as seen from the side the block faces. */
	public enum Part implements StringRepresentable {
		BOTTOM("bottom", 0), LEFT("left", 3), TOP("top", 2), RIGHT("right", 1),
		CORNER_BL("corner_bl", -1), CORNER_BR("corner_br", -1),
		CORNER_TL("corner_tl", -1), CORNER_TR("corner_tr", -1),
		PLAIN_BOTTOM("plain_bottom", -1), PLAIN_LEFT("plain_left", -1),
		PLAIN_TOP("plain_top", -1), PLAIN_RIGHT("plain_right", -1);

		private final String name;
		private final int roll;

		Part(String name, int roll) {
			this.name = name;
			this.roll = roll;
		}

		public boolean hasSocket() {
			return roll >= 0;
		}

		public boolean isCorner() {
			return switch (this) {
				case CORNER_BL, CORNER_BR, CORNER_TL, CORNER_TR -> true;
				default -> false;
			};
		}

		Part mirror() {
			return switch (this) {
				case LEFT -> RIGHT;
				case RIGHT -> LEFT;
				case PLAIN_LEFT -> PLAIN_RIGHT;
				case PLAIN_RIGHT -> PLAIN_LEFT;
				case CORNER_BL -> CORNER_BR;
				case CORNER_BR -> CORNER_BL;
				case CORNER_TL -> CORNER_TR;
				case CORNER_TR -> CORNER_TL;
				default -> this;
			};
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}
}
