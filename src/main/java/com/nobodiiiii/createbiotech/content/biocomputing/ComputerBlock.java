package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerLeverInteraction;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.content.equipment.wrench.IWrenchable;

import net.createmod.catnip.math.VoxelShaper;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

public final class ComputerBlock extends ComputerChamberBlock implements EntityBlock, IWrenchable {
	public static final MapCodec<ComputerBlock> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
		Codec.BOOL.optionalFieldOf("creative", false).forGetter(ComputerBlock::isCreative),
		propertiesCodec()
	).apply(instance, ComputerBlock::new));
	private static final VoxelShaper LEVER_SHAPES = VoxelShaper.forHorizontal(LEVER_BASE, Direction.NORTH);

	private final boolean creative;

	public ComputerBlock(boolean creative, Properties properties) {
		// One villager column from the base to the hood, split at the block boundary.
		super(properties, box(4, 4, 5, 12, 16, 11), box(4, 0, 5, 12, 7, 11));
		this.creative = creative;
	}

	boolean isCreative() { return creative; }

	@Override
	protected MapCodec<ComputerBlock> codec() { return CODEC; }

	@Override
	public boolean canConnectRedstone(BlockState state, BlockGetter level, BlockPos pos, Direction side) {
		return side != null;
	}

	@Override
	protected void neighborChanged(BlockState state, Level level, BlockPos pos, Block neighbor, BlockPos neighborPos, boolean moving) {
		if (level instanceof ServerLevel server
			&& level.getBlockEntity(getMultiBlockAnchor(pos, state)) instanceof ComputerBlockEntity computer)
			computer.updateRedstoneInput(server);
	}

	@Override
	public void appendHoverText(ItemStack stack, Item.TooltipContext context, List<Component> tooltip, TooltipFlag flag) {
		super.appendHoverText(stack, context, tooltip, flag);
		CustomData data = stack.get(DataComponents.BLOCK_ENTITY_DATA);
		if (creative || data == null)
			return;
		ResourceLocation profession = ComputerBlockEntity.VillagerAppearance.fromItemTag(CBItemData.readOnlySnapshot(data))
			.profession();
		if (profession != null)
			tooltip.add(ComputerLibrary.professionLabel(profession).withStyle(ChatFormatting.GRAY));
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		if (!(level instanceof ServerLevel server) || !(level.getBlockEntity(pos) instanceof ComputerBlockEntity computer))
			return;
		// BlockItem already restored the dropped villager. Plain creative/command stacks have no data.
		if (!creative && !computer.hasVillager()) {
			CompoundTag villager = new CompoundTag();
			villager.putString("id", "minecraft:villager");
			computer.installVillager(villager);
		}
		if (computer.mergeEnabled())
			ComputerNetwork.invalidateAround(server, pos);
	}

	@Override
	protected List<ItemStack> getDrops(BlockState state, LootParams.Builder params) {
		List<ItemStack> drops = super.getDrops(state, params);
		if (creative || !(params.getOptionalParameter(LootContextParams.BLOCK_ENTITY) instanceof ComputerBlockEntity computer))
			return drops;
		for (ItemStack stack : drops)
			if (stack.is(CBItems.COMPUTER.get()))
				computer.saveVillagerToItem(stack);
		return drops;
	}

	@Override
	protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
		BlockPos lowerPos = getMultiBlockAnchor(pos, state);
		if (player.isSpectator() || !hasPair(level, lowerPos, state.setValue(HALF, DoubleBlockHalf.LOWER))
			|| !level.mayInteract(player, lowerPos))
			return InteractionResult.PASS;
		if (!(level.getBlockEntity(lowerPos) instanceof ComputerBlockEntity computer))
			return InteractionResult.PASS;
		boolean lever = !isLower(state) && hitsLeverBase(state.getValue(FACING), hit);
		if (lever && level.isClientSide && player.isLocalPlayer())
			ComputerLeverInteraction.begin(computer);
		if (player instanceof ServerPlayer serverPlayer) {
			if (!computer.mayEdit(player)) {
				computer.showInteractionMessage(player, "stock_protected");
			} else if (lever) {
				computer.beginLeverPull(serverPlayer);
			} else {
				ComputerProgramMenu.open(serverPlayer, computer);
			}
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	private static boolean hitsLeverBase(Direction facing, BlockHitResult hit) {
		return LEVER_SHAPES.get(facing).bounds().inflate(1e-5)
			.contains(hit.getLocation().subtract(Vec3.atLowerCornerOf(hit.getBlockPos())));
	}

	@Override
	public InteractionResult onWrenched(BlockState state, UseOnContext context) {
		if (!context.getClickedFace().getAxis().isVertical())
			return InteractionResult.PASS;
		Level level = context.getLevel();
		BlockPos lowerPos = getMultiBlockAnchor(context.getClickedPos(), state);
		BlockState lower = state.setValue(HALF, DoubleBlockHalf.LOWER);
		if (!hasPair(level, lowerPos, lower))
			return InteractionResult.PASS;
		if (!level.isClientSide) {
			BlockState rotated = rotate(lower, Rotation.CLOCKWISE_90);
			level.setBlock(lowerPos, rotated, Block.UPDATE_ALL);
			level.setBlock(lowerPos.above(), rotated.setValue(HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
			level.updateNeighborsAt(lowerPos, this);
			level.updateNeighborsAt(lowerPos.above(), this);
			IWrenchable.playRotateSound(level, context.getClickedPos());
		}
		return InteractionResult.sidedSuccess(level.isClientSide);
	}

	@Override
	protected boolean triggerEvent(BlockState state, Level level, BlockPos pos, int id, int param) {
		BlockEntity entity = level.getBlockEntity(pos);
		return entity != null && entity.triggerEvent(id, param);
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return isLower(state) ? new ComputerBlockEntity(pos, state) : null;
	}

	@Override
	public <T extends BlockEntity> BlockEntityTicker<T> getTicker(Level level, BlockState state, BlockEntityType<T> type) {
		if (level.isClientSide || !isLower(state) || type != CBBlockEntityTypes.COMPUTER.get())
			return null;
		return (world, pos, blockState, computer) -> ((ComputerBlockEntity) computer).serverTick();
	}
}
