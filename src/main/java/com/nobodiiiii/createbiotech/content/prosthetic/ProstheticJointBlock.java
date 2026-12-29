package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.List;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.foundation.block.CBWrenchHelper;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.simibubi.create.AllItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;

import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DirectionalBlock;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.pathfinder.PathComputationType;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.fml.ModList;

/** The brass foot sits on the machine. FACING points from the foot towards the creature. */
public class ProstheticJointBlock extends DirectionalBlock implements EntityBlock, IWrenchable, ProperWaterloggedBlock {
	public static final MapCodec<ProstheticJointBlock> CODEC = simpleCodec(ProstheticJointBlock::create);
	static final IntegerProperty POWER = BlockStateProperties.POWER;
	private static final VoxelShaper SHAPE = VoxelShaper.forDirectional(Shapes.or(
		box(1, 0, 1, 15, 3, 15), box(4, 3, 4, 12, 7, 12),
		box(2, 3, 7, 14, 7, 9), box(7, 3, 2, 9, 7, 14),
		box(3, 7, 3, 13, 11, 13), box(5, 11, 5, 11, 12, 11)), Direction.UP);

	public static ProstheticJointBlock create(Properties properties) {
		return ModList.get().isLoaded("sable")
			? SableProstheticJointBlock.forSable(properties) : new ProstheticJointBlock(properties);
	}

	public ProstheticJointBlock(Properties properties) {
		super(properties);
		registerDefaultState(defaultBlockState().setValue(FACING, Direction.UP)
			.setValue(WATERLOGGED, false).setValue(POWER, 0));
	}

	@Override
	protected MapCodec<? extends ProstheticJointBlock> codec() {
		return CODEC;
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FACING, WATERLOGGED, POWER);
	}

	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return withWater(defaultBlockState().setValue(FACING, context.getClickedFace()), context);
	}

	@Override
	protected BlockState updateShape(BlockState state, Direction direction, BlockState neighbor,
		LevelAccessor level, BlockPos pos, BlockPos neighborPos) {
		updateWater(level, state, pos);
		return super.updateShape(state, direction, neighbor, level, pos, neighborPos);
	}

	@Override
	protected FluidState getFluidState(BlockState state) {
		return fluidState(state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return SHAPE.get(state.getValue(FACING));
	}

	@Override
	protected boolean isPathfindable(BlockState state, PathComputationType type) {
		return false;
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return state.setValue(FACING, rotation.rotate(state.getValue(FACING)));
	}

	@Override
	protected BlockState mirror(BlockState state, Mirror mirror) {
		return rotate(state, mirror.getRotation(state.getValue(FACING)));
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!level.isClientSide && level.getBlockEntity(pos) instanceof ProstheticJointBlockEntity joint)
			joint.placedFromItem(placer instanceof Player player ? player.getUUID() : null);
	}

	@Override
	protected ItemInteractionResult useItemOn(ItemStack stack, BlockState state, Level level, BlockPos pos,
		Player player, InteractionHand hand, BlockHitResult hit) {
		boolean repair = AllItems.BRASS_SHEET.isIn(stack);
		if (!repair && !stack.is(Items.SLIME_BALL)) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (level.isClientSide) return ItemInteractionResult.SUCCESS;
		if (!(level.getBlockEntity(pos) instanceof ProstheticJointBlockEntity joint) || !joint.canEdit(player)) {
			player.displayClientMessage(Component.translatable("create_biotech.prosthetic_joint.cannot_edit"), true);
			return ItemInteractionResult.FAIL;
		}
		if (joint.service(repair)) {
			stack.consume(1, player);
			level.playSound(null, pos, repair ? SoundEvents.ANVIL_USE : SoundEvents.SLIME_BLOCK_HIT,
				SoundSource.BLOCKS, 0.6f, 1.2f);
		}
		var status = joint.status();
		player.displayClientMessage(condition(status.energy(), status.wear()), true);
		return ItemInteractionResult.CONSUME;
	}

	private static Component condition(double energy, double wear) {
		return Component.translatable("create_biotech.prosthetic_joint.condition", (int) energy,
			(int) Math.ceil(wear)).withStyle(wear >= 100 ? ChatFormatting.RED :
				energy < 20 || wear >= 70 ? ChatFormatting.GOLD : ChatFormatting.AQUA);
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		if (player.isSpectator() || CBWrenchHelper.isWrench(player.getMainHandItem()))
			return InteractionResult.PASS;
		if (player instanceof ServerPlayer serverPlayer && level.getBlockEntity(pos) instanceof ProstheticJointBlockEntity joint) {
			if (!joint.canEdit(player))
				player.displayClientMessage(Component.translatable("create_biotech.prosthetic_joint.cannot_edit"), true);
			else if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty())
				ProstheticLinks.select(serverPlayer, joint);
			else
				JointProgramOpenPacket.open(serverPlayer, joint);
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		return wrench(state, context, false);
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
		return wrench(state, context, true);
	}

	private InteractionResult wrench(BlockState state, UseOnContext context, boolean pickup) {
		Level level = context.getLevel();
		// Clients do not know the binding. Let the server choose between detaching and normal wrench use.
		if (level.isClientSide)
			return InteractionResult.SUCCESS;
		if (!(context.getPlayer() instanceof ServerPlayer player)
			|| !(level.getBlockEntity(context.getClickedPos()) instanceof ProstheticJointBlockEntity joint)
			|| !joint.canEdit(player))
			return InteractionResult.FAIL;
		if (ProstheticLinks.detach(player, joint))
			return InteractionResult.SUCCESS;
		return pickup ? IWrenchable.super.onSneakWrenched(state, context) : IWrenchable.super.onWrenched(state, context);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		List<ItemStack> drops = super.getDrops(state, params);
		if (params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ProstheticJointBlockEntity joint)
			for (ItemStack stack : drops)
				if (stack.is(asItem()))
					joint.copyProgramTo(stack);
		return drops;
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		super.appendHoverText(stack, context, tooltip, flag);
		var data = stack.getOrDefault(DataComponents.BLOCK_ENTITY_DATA, CustomData.EMPTY);
		if (data.contains(ProstheticJointBlockEntity.ROLE)) {
			var role = ProstheticRole.byId(data.copyTag().getString(ProstheticJointBlockEntity.ROLE));
			if (role.type() != null)
				tooltip.add(Component.translatable("gui.create_biotech.joint_program.link." + role.id())
					.withStyle(ChatFormatting.GOLD));
		}
		if (data.contains(ProstheticJointBlockEntity.PROGRAM))
			tooltip.add(Component.translatable("create_biotech.prosthetic_joint.programmed").withStyle(ChatFormatting.AQUA));
		if (data.contains(JointActuator.TAG)) {
			var actuator = new JointActuator();
			actuator.load(data.copyTag());
			tooltip.add(condition(actuator.energy(), actuator.wear()));
		}
	}

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
		return side != null && side != state.getValue(FACING).getOpposite();
	}

	@Override
	protected boolean isSignalSource(BlockState state) {
		return true;
	}

	@Override
	protected int getSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		return direction == state.getValue(FACING) ? state.getValue(POWER) : 0;
	}

	@Override
	protected int getDirectSignal(BlockState state, BlockGetter level, BlockPos pos, Direction direction) {
		return getSignal(state, level, pos, direction);
	}

	@Override
	protected void onRemove(BlockState state, Level level, BlockPos pos, BlockState next, boolean moving) {
		if (!moving && !next.is(this) && level instanceof ServerLevel server
			&& level.getBlockEntity(pos) instanceof ProstheticJointBlockEntity joint && joint.bindingId() != null)
			ProstheticLinks.onBroken(server, joint);
		super.onRemove(state, level, pos, next, moving);
		if (!level.isClientSide && state.getValue(POWER) != 0
			&& (!next.is(this) || next.getValue(FACING) != state.getValue(FACING)))
			notifyOutput(level, pos, state);
	}

	static void notifyOutput(Level level, BlockPos pos, BlockState state) {
		Direction facing = state.getValue(FACING);
		BlockPos output = pos.relative(facing.getOpposite());
		level.neighborChanged(output, state.getBlock(), pos);
		level.updateNeighborsAtExceptFromFacing(output, state.getBlock(), facing);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new ProstheticJointBlockEntity(pos, state);
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || type != CBBlockEntityTypes.PROSTHETIC_JOINT.get())
			return null;
		return (world, pos, blockState, joint) -> ((ProstheticJointBlockEntity) joint).expireOutput();
	}
}
