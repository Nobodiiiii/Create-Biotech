package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.slimeculturechamber.ChamberAssembly.Source;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;
import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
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
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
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

public class SlimeCultureChamberBlock extends HorizontalDirectionalBlock
	implements EntityBlock, CBMultiBlockLifecycle.ConnectedPart, IProxyHoveringInformation {

	public static final MapCodec<SlimeCultureChamberBlock> CODEC = simpleCodec(SlimeCultureChamberBlock::new);
	// The placeable item and the source model keep the original 3×4×3 grid.
	static final int WIDTH = ChamberDimensions.MIN_SPAN;
	static final int HEIGHT = ChamberLayout.HEIGHT;
	static final int PART_COUNT = WIDTH * WIDTH * HEIGHT;
	static final int ANCHOR_PART = 4;
	public static final IntegerProperty PART = IntegerProperty.create("part", 0, ChamberDimensions.LAST_PART);

	static final EnumProperty<ChamberPort> PORT = EnumProperty.create("port", ChamberPort.class);
	static final EnumProperty<Source> SOURCE = EnumProperty.create("source", Source.class);
	private static final VoxelShape[] PART_SHAPES = makePartShapes();
	private static final VoxelShape CAP_SHAPE = box(0, 6, 0, 16, 15, 16);

	public SlimeCultureChamberBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(PART, ANCHOR_PART)
			.setValue(PORT, ChamberPort.CLOSED).setValue(SOURCE, Source.PLACED));
	}

	@Override
	protected MapCodec<SlimeCultureChamberBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, PART, PORT, SOURCE);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		BlockState state = defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
		return context.getItemInHand().getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
			.apply(state).setValue(PART, ANCHOR_PART).setValue(PORT, ChamberPort.CLOSED).setValue(SOURCE, Source.PLACED);
	}

	@Override
	@Nullable
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		// Create checks for a block entity at the actual pipe/funnel target.
		return state.getValue(PART) == ANCHOR_PART || ChamberPort.outward(state) != null
			? new SlimeCultureChamberBlockEntity(pos, state) : null;
	}

	@Override
	@Nullable
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (state.getValue(PART) != ANCHOR_PART || type != CBBlockEntityTypes.SLIME_CULTURE_CHAMBER.get())
			return null;
		return (world, pos, blockState, be) -> ((SlimeCultureChamberBlockEntity) be).tick();
	}

	@Override
	public BlockPos getInformationSource(Level level, BlockPos pos, BlockState state) {
		SlimeCultureChamberBlockEntity be = controller(level, pos, state);
		return be == null ? pos : be.getBlockPos();
	}

	@Nullable
	static SlimeCultureChamberBlockEntity controller(Level level, BlockPos pos, BlockState state) {
		return controller(level, pos, state, false);
	}

	@Nullable
	private static SlimeCultureChamberBlockEntity controller(Level level, BlockPos pos, BlockState state, boolean removing) {
		if (!(state.getBlock() instanceof SlimeCultureChamberBlock))
			return null;
		BlockPos target = ChamberAssembly.built(state) ? ChamberAssembly.findAnchor(level, pos, state, removing)
			: itemAnchor(pos, state);
		if (target == null || !removing && !level.isLoaded(target)
			|| !(level.getBlockEntity(target) instanceof SlimeCultureChamberBlockEntity be)
			|| be.isRemoved() || !ChamberAssembly.belongs(be.getBlockState(), state, ANCHOR_PART)
			|| !be.dimensions().matches(target, state.getValue(FACING), pos, state.getValue(PART)))
			return null;
		return be;
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
		Player player, InteractionHand hand, BlockHitResult hit) {
		boolean box = CapturedEntityBoxHelper.isEmptyBox(stack);
		if (!box && !stack.is(CBItems.GREENPRINT.get()))
			return super.useItemOn(stack, state, level, pos, player, hand, hit);
		if (player.isSpectator() || !player.mayBuild() || !box && !GreenprintItem.isBound(stack))
			return ItemInteractionResult.FAIL;
		if (!level.isClientSide) {
			SlimeCultureChamberBlockEntity be = controller(level, pos, state);
			if (be == null)
				return ItemInteractionResult.FAIL;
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
		if (!player.getMainHandItem().isEmpty() || player.isSpectator() || !player.mayBuild())
			return InteractionResult.PASS;
		SlimeCultureChamberBlockEntity be = controller(level, pos, state);
		if (be == null)
			return InteractionResult.PASS;
		if (player.isShiftKeyDown() || be.greenprint().isEmpty())
			return be.takeBoxes(player) ? InteractionResult.sidedSuccess(level.isClientSide) : InteractionResult.PASS;
		if (!level.isClientSide)
			be.exchangeGreenprint(player, InteractionHand.MAIN_HAND);
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		// BlockItem applies the item state again after the whole chamber has been placed.
		if (state.getValue(PART) != ANCHOR_PART || ChamberAssembly.built(state))
			level.setBlock(pos, state.setValue(PART, ANCHOR_PART).setValue(SOURCE, Source.PLACED), Block.UPDATE_CLIENTS);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return state.getValue(SOURCE).wet() ? Fluids.WATER.getSource(false) : super.getFluidState(state);
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
		return ChamberAssembly.built(state) ? ChamberAssembly.original(state).getCloneItemStack(target, level, pos, player)
			: super.getCloneItemStack(state, target, level, pos, player);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		if (!ChamberAssembly.built(state))
			return super.getDrops(state, params);
		return ChamberAssembly.original(state).getDrops(params.withOptionalParameter(LootContextParams.BLOCK_ENTITY, null));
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
		Direction facing = state.getValue(FACING);
		return ChamberAssembly.compatible(neighbour, state)
			&& !ChamberDimensions.boundary(state.getValue(PART), facing, direction)
			&& !ChamberDimensions.boundary(neighbour.getValue(PART), facing, direction.getOpposite());
	}

	private static BlockPos itemAnchor(BlockPos pos, BlockState state) {
		BlockPos offset = partPos(BlockPos.ZERO, state.getValue(FACING), state.getValue(PART));
		return pos.subtract(offset);
	}

	static BlockPos partPos(BlockPos anchor, Direction facing, int part) {
		return anchor.relative(facing.getCounterClockWise(), localX(part))
			.relative(facing, localZ(part)).above(localY(part));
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

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		VoxelShape base = partShape(state.getValue(PART), state.getValue(FACING));
		Direction side = ChamberPort.outward(state);
		return side != null && state.getValue(PORT) != ChamberPort.CLOSED
			? Shapes.or(base, ChamberPort.shape(side)) : base;
	}

	static VoxelShape partShape(int part, Direction facing) {
		if (part == 31 || part >= ChamberDimensions.CAP)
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
		// The four joined pane walls follow the two-unit width of centred glass panes.
		VoxelShape glassWalls = Shapes.or(
			box(-9, 16, -9, 25, 54, -7), box(-9, 16, 23, 25, 54, 25),
			box(-9, 16, -7, -7, 54, 23), box(23, 16, -7, 25, 54, 23));
		VoxelShape windowPosts = Shapes.or(
			box(-11, 16, -11, -6.5, 54, -6.5), box(22.5, 16, -11, 27, 54, -6.5),
			box(-11, 16, 22.5, -6.5, 54, 27), box(22.5, 16, 22.5, 27, 54, 27));
		// The deck and lid share a 40-pixel footprint. The raised cap is handled separately.
		VoxelShape outline = Shapes.or(beveledPlate(24, 0, 6), beveledPlate(20, 6, 16),
			glassWalls, windowPosts, beveledPlate(20, 54, 62));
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
		if (oldState.is(this))
			return;
		// Only the controller validates a hand-built volume. Ports also refresh their connections.
		if (ChamberAssembly.built(state)) {
			if (state.getValue(PART) == ANCHOR_PART || ChamberPort.outward(state) != null)
				CBMultiBlockLifecycle.scheduleValidation(level, pos, this);
			return;
		}
		BlockPos anchor = itemAnchor(pos, state);
		BlockPos checkPos = CBMultiBlockLifecycle.isLoaded(level, anchor)
			&& ChamberAssembly.belongs(level.getBlockState(anchor), state, ANCHOR_PART)
			? anchor : pos;
		CBMultiBlockLifecycle.scheduleValidation(level, checkPos, this);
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
		// Structure templates and contraptions restore parts individually. Validate after placement settles.
		boolean built = ChamberAssembly.built(state);
		Direction facing = state.getValue(FACING);
		Direction side = ChamberPort.outward(state);
		if (side != null) {
			if (!built && level.isLoaded(itemAnchor(pos, state)) && controller(level, pos, state) == null)
				removePart(level, pos, state);
			else
				ChamberPort.refresh(level, pos, state, side);
			return;
		}
		BlockPos anchor = built ? pos : itemAnchor(pos, state);
		if (!level.isLoaded(anchor))
			return;
		if (!(level.getBlockEntity(anchor) instanceof SlimeCultureChamberBlockEntity be)
			|| !ChamberAssembly.belongs(be.getBlockState(), state, ANCHOR_PART)) {
			removePart(level, pos, state);
			return;
		}
		ChamberDimensions size = be.dimensions();
		// Structure mirrors transform the states but leave the controller's saved offsets unchanged.
		// On even floors the side port moves relative to the hatch. On odd floors only the stand moves.
		if (size.width() % 2 == 0 || size.frontOffset() != 0) {
			ChamberDimensions mirrored = size.mirrored();
			boolean even = size.width() % 2 == 0;
			Direction left = facing.getClockWise();
			BlockPos original = even ? size.port(anchor, facing, left) : size.coreFromAnchor(anchor, facing);
			BlockPos reflected = even ? mirrored.port(anchor, facing, left) : mirrored.coreFromAnchor(anchor, facing);
			int marker = even ? 3 : ChamberAssembly.FRONT;
			if (level.isLoaded(reflected) && ChamberAssembly.belongs(level.getBlockState(reflected), state, marker)
				&& (!level.isLoaded(original) || !ChamberAssembly.belongs(level.getBlockState(original), state, marker))) {
				size = mirrored;
				be.setDimensions(size);
			}
		}
		if (!size.loaded(level, anchor, facing)) {
			level.scheduleTick(anchor, this, ChamberLayout.RECHECK_INTERVAL_TICKS);
			return;
		}
		int expected = be.ruptured() ? size.layer() : size.volume();
		for (int i = 0; i < expected; i++) {
			BlockPos cell = size.position(anchor, facing, i);
			if (!ChamberAssembly.belongs(level.getBlockState(cell), state, size.part(i))) {
				removePart(level, anchor, be.getBlockState());
				return;
			}
		}
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState newState, boolean isMoving) {
		boolean split = !newState.is(this) && !level.isClientSide && !isMoving && !level.restoringBlockSnapshots;
		boolean anchor = state.getValue(PART) == ANCHOR_PART;
		ChamberDimensions size = ChamberDimensions.STANDARD;
		if (split && anchor && level.getBlockEntity(pos) instanceof SlimeCultureChamberBlockEntity be) {
			size = be.dimensions();
			be.dropContents();
		}
		super.onRemove(state, level, pos, newState, isMoving);
		if (!split)
			return;

		if (!anchor) {
			SlimeCultureChamberBlockEntity be = controller(level, pos, state, true);
			if (be != null && (ChamberDimensions.floor(state.getValue(PART)) || !be.ruptured()))
				removePart(level, be.getBlockPos(), be.getBlockState());
			return;
		}

		if (ChamberAssembly.built(state)) {
			ChamberAssembly.restoreShell(level, pos, state, size, 0);
			return;
		}

		// Only the first part broken participates in vanilla loot. Once the anchor is gone,
		// removing the other parts cannot trigger another teardown.
		Direction facing = state.getValue(FACING);
		for (int part = 0; part < PART_COUNT; part++) {
			BlockPos partPos = partPos(pos, facing, part);
			if (ChamberAssembly.belongs(level.getBlockState(partPos), state, part))
				CBMultiBlockLifecycle.removeSilently(level, partPos);
		}
	}

	private void removePart(Level level, BlockPos pos, BlockState state) {
		if (ChamberAssembly.built(state))
			ChamberAssembly.restore(level, pos, state);
		else
			CBMultiBlockLifecycle.removeSilently(level, pos);
	}
}
