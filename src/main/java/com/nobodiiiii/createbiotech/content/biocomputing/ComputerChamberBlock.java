package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;

import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.PushReaction;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Two-block shell shared by the inert chamber and the installed machine. */
public class ComputerChamberBlock extends Block implements CBMultiBlockLifecycle.Part {
	private static final MapCodec<ComputerChamberBlock> CHAMBER_CODEC = simpleCodec(ComputerChamberBlock::new);
	public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
	public static final EnumProperty<DoubleBlockHalf> HALF = BlockStateProperties.DOUBLE_BLOCK_HALF;

	protected static final VoxelShape LEVER_BASE = box(4, 8, 2, 12, 12, 3);
	private static final VoxelShape LOWER_SHELL = Shapes.or(
		box(0, 0, 0, 16, 4, 16), // Base
		box(3, 4, 13, 13, 16, 16) // Lower backplate
	);
	private static final VoxelShape UPPER_SHELL = Shapes.or(
		LEVER_BASE,
		box(3, 7, 3, 13, 13, 13), // Head housing
		box(4, 0, 13, 12, 13, 16) // Upper backplate
	);
	private final VoxelShaper lowerShapes;
	private final VoxelShaper upperShapes;

	public ComputerChamberBlock(Properties properties) {
		this(properties, Shapes.empty(), Shapes.empty());
	}

	protected ComputerChamberBlock(Properties properties, VoxelShape lowerContents, VoxelShape upperContents) {
		super(properties);
		lowerShapes = VoxelShaper.forHorizontal(Shapes.or(LOWER_SHELL, lowerContents), Direction.NORTH);
		upperShapes = VoxelShaper.forHorizontal(Shapes.or(UPPER_SHELL, upperContents), Direction.NORTH);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.NORTH).setValue(HALF, DoubleBlockHalf.LOWER));
	}

	@Override
	protected MapCodec<? extends ComputerChamberBlock> codec() { return CHAMBER_CODEC; }

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, HALF);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		Level level = context.getLevel();
		BlockPos upper = context.getClickedPos().above();
		Player player = context.getPlayer();
		if (level.isOutsideBuildHeight(upper) || !level.getWorldBorder().isWithinBounds(upper)
			|| !level.getBlockState(upper).canBeReplaced() || (player != null && !level.mayInteract(player, upper)))
			return null;
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		level.setBlock(pos.above(), state.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
	}

	@Override
	protected boolean canSurvive(BlockState state, LevelReader level, BlockPos pos) {
		if (state.getValue(HALF) == DoubleBlockHalf.UPPER)
			return level.getBlockState(pos.below()) == state.setValue(HALF, DoubleBlockHalf.LOWER);
		BlockPos below = pos.below();
		return level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState previous, boolean moving) {
		super.onPlace(state, level, pos, previous, moving);
		CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbour, LevelAccessor level,
		BlockPos pos, BlockPos neighbourPos) {
		if (direction.getAxis().isVertical())
			CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
		return super.updateShape(state, direction, neighbour, level, pos, neighbourPos);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		BlockPos lowerPos = getMultiBlockAnchor(pos, state);
		if (!hasPair(level, lowerPos, state.setValue(HALF, DoubleBlockHalf.LOWER)) || !state.canSurvive(level, pos))
			level.destroyBlock(pos, isLower(state));
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		if (!isLower(state)) {
			Vec3 origin = params.getOptionalParameter(LootContextParams.ORIGIN);
			if (origin == null)
				return List.of();
			ServerLevel level = params.getLevel();
			BlockPos lowerPos = BlockPos.containing(origin).below();
			state = state.setValue(HALF, DoubleBlockHalf.LOWER);
			if (!hasPair(level, lowerPos, state))
				return List.of();
			params.withOptionalParameter(LootContextParams.BLOCK_ENTITY, level.getBlockEntity(lowerPos));
		}
		return super.getDrops(state, params);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		// Player mining rolls the normal loot after removal, so resolve an intact upper half first.
		if (!level.isClientSide && !isLower(state) && !player.isCreative()
			&& hasPair(level, pos.below(), state.setValue(HALF, DoubleBlockHalf.LOWER))
			&& state.canHarvestBlock(level, pos, player))
			Block.dropResources(state, level, pos, null, player, player.getMainHandItem());
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState replacement, boolean moving) {
		// Installation replaces both halves in sequence. Leave the other half in place during the swap.
		if (!level.isClientSide && !(replacement.getBlock() instanceof ComputerChamberBlock)
			&& !moving && !level.restoringBlockSnapshots) {
			boolean lower = isLower(state);
			BlockPos otherPos = lower ? pos.above() : pos.below();
			BlockState other = state.setValue(HALF, lower ? DoubleBlockHalf.UPPER : DoubleBlockHalf.LOWER);
			if (level.getBlockState(otherPos) == other)
				CBMultiBlockLifecycle.removeSilently(level, otherPos);
		}
		super.onRemove(state, level, pos, replacement, moving);
	}

	@Override
	public BlockPos getMultiBlockAnchor(BlockPos pos, BlockState state) { return isLower(state) ? pos : pos.below(); }

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return rotate(state, mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public PushReaction getPistonPushReaction(BlockState state) { return PushReaction.BLOCK; }

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return (isLower(state) ? lowerShapes : upperShapes).get(state.getValue(FACING));
	}

	protected static boolean isLower(BlockState state) { return state.getValue(HALF) == DoubleBlockHalf.LOWER; }

	static boolean hasPair(Level level, BlockPos pos, BlockState lower) {
		return level.getBlockState(pos) == lower && level.getBlockState(pos.above()) == lower.setValue(HALF, DoubleBlockHalf.UPPER);
	}
}
