package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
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

/** The unassembled front panel. Once assembled, the floor controller owns all machine state. */
public class LargeCultureChamberBlock extends ChamberCoreBlock {
	public static final MapCodec<LargeCultureChamberBlock> CODEC = simpleCodec(LargeCultureChamberBlock::new);
	public static final BooleanProperty JOINED = BooleanProperty.create("joined");

	public LargeCultureChamberBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.SOUTH).setValue(JOINED, false));
	}

	@Override
	protected MapCodec<LargeCultureChamberBlock> codec() {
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
		return SlimeCultureChamberBlock.partShape(ChamberAssembly.FRONT, state.getValue(FACING));
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		if (level instanceof ServerLevel server && (!next.is(this) || state.getValue(FACING) != next.getValue(FACING))
			&& level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity core) {
			core.releaseFloor(server);
			if (next.is(this))
				core.requestStructureCheck();
		}
		super.onRemove(state, level, pos, next, moving);
	}

	@Override
	public LargeCultureChamberBlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new LargeCultureChamberBlockEntity(pos, state);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player,
		BlockHitResult hit) {
		if (!player.getMainHandItem().isEmpty())
			return InteractionResult.PASS;
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity core) {
			SlimeCultureChamberBlockEntity controller = core.forceStructureCheck()
				? SlimeCultureChamberBlock.controller(level, pos, level.getBlockState(pos)) : null;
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
