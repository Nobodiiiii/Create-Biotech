package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import java.util.List;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlock;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/** The front core retains its container component as the chamber forms and splits. */
public class CultureChamberCoreBlock extends ChamberCoreBlock {
	public static final MapCodec<CultureChamberCoreBlock> CODEC = simpleCodec(CultureChamberCoreBlock::new);
	public static final BooleanProperty JOINED = BooleanProperty.create("joined");

	public CultureChamberCoreBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(JOINED, false));
	}

	@Override
	protected MapCodec<CultureChamberCoreBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, JOINED);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return state.setValue(FACING, mirror.mirror(state.getValue(FACING)));
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return LargeCultureChamberBlock.partShape(ChamberAssembly.FRONT, state.getValue(FACING));
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		if (level instanceof ServerLevel server && (!next.is(this) || state.getValue(FACING) != next.getValue(FACING))
			&& level.getBlockEntity(pos) instanceof CultureChamberCoreBlockEntity core) {
			core.releaseFloor(server);
			if (next.is(this))
				core.requestStructureCheck();
		}
		super.onRemove(state, level, pos, next, moving);
	}

	@Override
	public CultureChamberCoreBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new CultureChamberCoreBlockEntity(pos, state);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		super.appendHoverText(stack, context, tooltip, flag);
		for (ItemStack stored : stack.getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY).nonEmptyItems())
			tooltip.add(Component.translatable("container.shulkerBox.itemCount", stored.getHoverName(), stored.getCount()));
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		dropFilledCoreInCreative(level, pos, player);
		return super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
		Level level = context.getLevel();
		Player player = context.getPlayer();
		if (level.isClientSide || player == null || !player.isCreative())
			return super.onSneakWrenched(state, context);
		// Create skips creative loot and removes the block without calling playerWillDestroy.
		BlockPos pos = context.getClickedPos();
		var core = level.getBlockEntity(pos);
		InteractionResult result = super.onSneakWrenched(state, context);
		if (core != null && core.isRemoved())
			dropFilledCore(level, pos, core.components().get(DataComponents.CONTAINER));
		return result;
	}

	static void dropFilledCoreInCreative(Level level, BlockPos pos, Player player) {
		if (level.isClientSide || !player.isCreative())
			return;
		var be = level.getBlockEntity(pos);
		if (be != null)
			dropFilledCore(level, pos, be.collectComponents().get(DataComponents.CONTAINER));
	}

	private static void dropFilledCore(Level level, BlockPos pos, ItemContainerContents contents) {
		if (contents == null || contents.equals(ItemContainerContents.EMPTY))
			return;
		ItemStack core = new ItemStack(CBItems.CULTURE_CHAMBER_CORE.get());
		core.set(DataComponents.CONTAINER, contents);
		Block.popResource(level, pos, core);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
		BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty())
			return InteractionResult.PASS;
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof CultureChamberCoreBlockEntity core) {
			LargeCultureChamberBlockEntity controller = core.forceStructureCheck()
				? LargeCultureChamberBlock.controller(level, pos, level.getBlockState(pos)) : null;
			if (controller != null) {
				ChamberDimensions size = controller.dimensions();
				player.displayClientMessage(Component.translatable(getDescriptionId() + ".status.formed",
					size.width(), size.height(), size.depth()), true);
			} else {
				player.displayClientMessage(Component.translatable(getDescriptionId() + ".status.not_formed"), true);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}
}
