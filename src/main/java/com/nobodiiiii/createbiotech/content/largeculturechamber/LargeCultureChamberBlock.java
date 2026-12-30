package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberAssembly.Source;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;
import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout;
import com.nobodiiiii.createbiotech.foundation.block.ChamberWatch;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.api.equipment.goggles.IProxyHoveringInformation;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.BooleanOp;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

public class LargeCultureChamberBlock extends HorizontalDirectionalBlock
	implements EntityBlock, CBMultiBlockLifecycle.ConnectedPart, IProxyHoveringInformation {

	public static final MapCodec<LargeCultureChamberBlock> CODEC = simpleCodec(LargeCultureChamberBlock::new);
	// Grid used to slice the source model into reusable shapes.
	static final int WIDTH = ChamberDimensions.MIN_SPAN;
	static final int HEIGHT = ChamberLayout.HEIGHT;
	private static final int PART_COUNT = WIDTH * WIDTH * HEIGHT;
	static final int ANCHOR_PART = 4;
	public static final IntegerProperty PART = IntegerProperty.create("part", 0, ChamberDimensions.LAST_PART);

	static final EnumProperty<ChamberPort> PORT = EnumProperty.create("port", ChamberPort.class);
	static final EnumProperty<Source> SOURCE = EnumProperty.create("source", Source.class);
	private static final VoxelShape[] PART_SHAPES = makePartShapes();
	private static final VoxelShape CAP_SHAPE = box(0, 6, 0, 16, 15, 16);

	public LargeCultureChamberBlock(Properties properties) {
		super(properties.isSuffocating((state, level, pos) -> material(state).isSuffocating(level, pos)));
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(PART, ANCHOR_PART)
			.setValue(PORT, ChamberPort.CLOSED).setValue(SOURCE, Source.BUILT));
	}

	@Override
	protected MapCodec<LargeCultureChamberBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART, PORT, SOURCE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		Direction facing = context.getItemInHand().getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
			.apply(state).getValue(FACING);
		return state.setValue(FACING, facing);
	}

	@Override
	@Nullable
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		// Only the hatch and the three ports expose capabilities. The stand owns the machine.
		return state.getValue(PART) == ANCHOR_PART || ChamberPort.outward(state) != null
			? new LargeCultureChamberBlockEntity(pos, state) : null;
	}

	@Override
	public BlockPos getInformationSource(Level level, BlockPos pos, BlockState state) {
		var core = controller(level, pos, state);
		return core == null ? pos : core.getBlockPos();
	}

	@Nullable
	static CultureChamberCoreBlockEntity controller(Level level, BlockPos pos, BlockState state) {
		return controller(level, pos, state, false);
	}

	@Nullable
	private static CultureChamberCoreBlockEntity controller(Level level, BlockPos pos, BlockState state, boolean removing) {
		if (state.getBlock() instanceof CultureChamberCoreBlock)
			return level.getBlockEntity(pos) instanceof CultureChamberCoreBlockEntity core && core.formed() ? core : null;
		if (!(state.getBlock() instanceof LargeCultureChamberBlock))
			return null;
		if (level instanceof ServerLevel server) {
			var core = ChamberWatch.find(server, pos, CultureChamberCoreBlockEntity.class, be -> be.owns(pos, state));
			if (core != null)
				return core;
		}
		BlockPos target = ChamberAssembly.findCore(level, pos, state, removing);
		return target != null && level.getBlockEntity(target) instanceof CultureChamberCoreBlockEntity core
			&& !core.isRemoved() && core.owns(pos, state) ? core : null;
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
		Player player, InteractionHand hand, BlockHitResult hit) {
		return interact(stack, state, level, pos, player, hand, hit);
	}

	static ItemInteractionResult interact(ItemStack stack, BlockState state, Level level, BlockPos pos, Player player,
		InteractionHand hand, BlockHitResult hit) {
		boolean box = CapturedEntityBoxHelper.isEmptyBox(stack);
		if (!box && !stack.is(CBItems.GREENPRINT.get()))
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (player.isSpectator() || !player.mayBuild() || !box && !GreenprintItem.isBound(stack))
			return ItemInteractionResult.FAIL;
		var be = controller(level, pos, state);
		if (be == null)
			return ItemInteractionResult.FAIL;
		// A missed slot must not fall through to opening the held Greenprint.
		if (!box && !GreenprintHolder.isTargeted(state, player, hit, be))
			return ItemInteractionResult.CONSUME;
		if (!level.isClientSide) {
			if (box)
				be.insertBoxes(player, stack);
			else
				be.exchangeGreenprint(player, hand);
		}
		return ItemInteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
		BlockHitResult hit) {
		return interactEmpty(state, level, pos, player, hit);
	}

	static InteractionResult interactEmpty(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty() || player.isSpectator() || !player.mayBuild())
			return InteractionResult.PASS;
		var be = controller(level, pos, state);
		if (be == null)
			return InteractionResult.PASS;
		if (player.isShiftKeyDown() || be.greenprint().isEmpty())
			return be.takeBoxes(player) ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
		if (!GreenprintHolder.isTargeted(state, player, hit, be))
			return InteractionResult.PASS;
		if (!level.isClientSide)
			be.exchangeGreenprint(player, InteractionHand.MAIN_HAND);
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		// BlockItem applies the item state again after the whole chamber has been placed.
		BlockState anchor = defaultBlockState().setValue(FACING, state.getValue(FACING));
		if (state != anchor)
			level.setBlock(pos, anchor, Block.UPDATE_CLIENTS);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(SOURCE).wet() ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
		return ChamberAssembly.original(state).getCloneItemStack(target, level, pos, player);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		params.withOptionalParameter(LootContextParams.BLOCK_ENTITY, null);
		return ChamberAssembly.original(state).getDrops(params);
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		if (mirror == Mirror.NONE)
			return state;
		int part = state.getValue(PART);
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)))
			.setValue(PART, ChamberDimensions.mirror(part));
	}

	@Override
	public boolean connectsTo(BlockPos pos, BlockState state, Direction direction, BlockState neighbour) {
		return ChamberAssembly.connects(state.getValue(PART), state, direction, neighbour);
	}

	// Parts are numbered left to right, then back to front, then bottom to top in the export.
	private static int localX(int part) {
		return part % WIDTH - 1;
	}

	private static int localY(int part) {
		return part / (WIDTH * WIDTH);
	}

	private static int localZ(int part) {
		return part / WIDTH % WIDTH - 1;
	}

	// The front mines like a casing and all pane variants mine like plain glass panes.
	// Drops and pick-block still use the exact material supplied during assembly.
	private static BlockState material(BlockState state) {
		return (ChamberDimensions.casing(state.getValue(PART)) ? CBBlocks.BIOTECH_CASING.get() : Blocks.GLASS_PANE)
			.defaultBlockState();
	}

	@Override
	public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
		return material(state).getSoundType(level, pos, entity);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return material(state).getDestroyProgress(player, level, pos);
	}

	@Override
	public boolean canHarvestBlock(BlockState state, BlockGetter level, BlockPos pos, Player player) {
		return material(state).canHarvestBlock(level, pos, player);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		VoxelShape base = partShape(state.getValue(PART), state.getValue(FACING));
		Direction side = ChamberPort.outward(state);
		return side != null && state.getValue(PORT) != ChamberPort.CLOSED
			? Shapes.or(base, ChamberPort.shape(side)) : base;
	}

	static VoxelShape partShape(int part, Direction facing) {
		if (ChamberDimensions.cap(part))
			return CAP_SHAPE;
		int rotated = part >= ChamberDimensions.WALL_FILL ? part - ChamberDimensions.WALL_FILL + 18
			: part >= ChamberDimensions.FLOOR_FILL ? part - ChamberDimensions.FLOOR_FILL : part;
		for (Direction dir = Direction.SOUTH; dir != facing; dir = dir.getClockWise())
			rotated = localY(rotated) * 9 + (localX(rotated) + 1) * 3 + 1 - localZ(rotated);
		VoxelShape base = PART_SHAPES[rotated];
		if (part == ChamberAssembly.FRONT) {
			// Only the ten-pixel greenprint holder projects from the front panel.
			return Shapes.or(base, switch (facing) {
			case NORTH -> box(3, 6, 0, 13, 15, 4);
			case SOUTH -> box(3, 6, 12, 13, 15, 16);
			case WEST -> box(0, 6, 3, 4, 15, 13);
			case EAST -> box(12, 6, 3, 16, 15, 13);
			default -> throw new IllegalStateException("Expected horizontal chamber facing");
			});
		}
		return base;
	}

	// Approximate the four-pixel bevels with a single step at each corner.
	private static VoxelShape beveledPlate(int radius, int bottom, int top) {
		int min = 8 - radius, max = 8 + radius;
		return Shapes.or(
			box(min, bottom, min + 4, max, top, max - 4),
			box(min + 4, bottom, min, max - 4, top, max),
			box(min + 2, bottom, min + 2, max - 2, top, max - 2));
	}

	private static VoxelShape[] makePartShapes() {
		// Clipping this two-pixel ring gives straight panes and L-shaped corners up to the lid.
		// The decorative posts have no collision.
		VoxelShape glassWalls = Shapes.or(
			box(-9, 16, -9, 25, 54, -7), box(-9, 16, 23, 25, 54, 25),
			box(-9, 16, -7, -7, 54, 23), box(23, 16, -7, 25, 54, 23));
		// The deck and lid share a 40-pixel footprint. The raised cap is handled separately.
		VoxelShape outline = Shapes.or(beveledPlate(24, 0, 6), beveledPlate(20, 6, 16),
			glassWalls, beveledPlate(20, 54, 62));
		VoxelShape[] shapes = new VoxelShape[PART_COUNT];
		for (int part = 0; part < PART_COUNT; part++) {
			VoxelShape local = outline.move(-localX(part), -localY(part), -localZ(part));
			shapes[part] = Shapes.join(local, Shapes.block(), BooleanOp.AND);
		}
		return shapes;
	}

	@Override
	protected void onPlace(BlockState state, Level level, BlockPos pos, BlockState oldState, boolean isMoving) {
		super.onPlace(state, level, pos, oldState, isMoving);
		if (!oldState.is(this) && ChamberPort.outward(state) != null)
			CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
		LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		if (state.getValue(SOURCE).wet())
			level.scheduleTick(pos, Fluids.WATER, Fluids.WATER.getTickDelay(level));
		if (direction == ChamberPort.outward(state))
			CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
		return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block block,
		BlockPos fromPos, boolean moving) {
		Direction side = ChamberPort.outward(state);
		if (side != null && pos.relative(side).equals(fromPos))
			CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
	}

	@Override
	protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
		Direction side = ChamberPort.outward(state);
		if (side != null)
			ChamberPort.refresh(level, pos, state, side);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		if (!newState.is(this) && level instanceof ServerLevel server && !isMoving && !level.restoringBlockSnapshots) {
			var core = controller(server, pos, state, true);
			if (core != null && (!core.ruptured() || ChamberDimensions.floor(state.getValue(PART))))
				core.dismantle(server);
		}
		super.onRemove(state, level, pos, newState, isMoving);
	}
}
