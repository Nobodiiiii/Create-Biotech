package com.nobodiiiii.createbiotech.content.magmabelt;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllItems;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.nobodiiiii.createbiotech.foundation.block.CBBeltChain;
import com.nobodiiiii.createbiotech.foundation.block.CBBeltSlicer;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity.CasingType;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltConnectorItem;
import com.nobodiiiii.createbiotech.content.magmabelt.transport.MagmaBeltInventory;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.block.ProperWaterloggedBlock;
import com.simibubi.create.foundation.utility.CreateLang;

import net.createmod.catnip.math.VecHelper;
import net.createmod.catnip.outliner.Outliner;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LevelEvent;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

public class MagmaBeltSlicer {

	public static class Feedback {
		int color = 0xffffff;
		AABB bb;
		String langKey;
		ChatFormatting formatting = ChatFormatting.WHITE;
	}

	public static ItemInteractionResult useWrench(BlockState state, Level world, BlockPos pos, Player player,
											  InteractionHand handIn, BlockHitResult hit, Feedback feedBack) {
		MagmaBeltBlockEntity controllerBE = MagmaBeltHelper.getControllerBE(world, pos);
		if (controllerBE == null)
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (state.getValue(MagmaBeltBlock.CASING) && hit.getDirection() != Direction.UP)
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
		if (state.getValue(MagmaBeltBlock.PART) == BeltPart.PULLEY && hit.getDirection()
			.getAxis() != Axis.Y)
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

		int beltLength = controllerBE.beltLength;
		if (beltLength == 2)
			return ItemInteractionResult.FAIL;

		BlockPos beltVector = BlockPos.containing(MagmaBeltHelper.getBeltVector(state));
		BeltPart part = state.getValue(MagmaBeltBlock.PART);
		List<BlockPos> beltChain = MagmaBeltBlock.getBeltChain(world, controllerBE.getBlockPos());
		boolean creative = player.isCreative();

		// Shorten from End
		if (hoveringEnd(state, hit)) {
			if (world.isClientSide)
				return ItemInteractionResult.SUCCESS;

			for (BlockPos blockPos : beltChain) {
				MagmaBeltBlockEntity belt = MagmaBeltHelper.getSegmentBE(world, blockPos);
				if (belt == null)
					continue;
				belt.detachKinetics();
				belt.invalidateItemHandler();
				belt.beltLength = 0;
			}

			MagmaBeltInventory inventory = controllerBE.inventory;
			BlockPos next = part == BeltPart.END ? pos.subtract(beltVector) : pos.offset(beltVector);
			if (!CBBeltChain.isLoadedInSameSpace(world, pos, next))
				return ItemInteractionResult.FAIL;
			BlockState replacedState = world.getBlockState(next);
			MagmaBeltBlockEntity segmentBE = MagmaBeltHelper.getSegmentBE(world, next);
			KineticBlockEntity.switchToBlockState(world, next, ProperWaterloggedBlock.withWater(world,
				state.setValue(MagmaBeltBlock.CASING, segmentBE != null && segmentBE.casing != CasingType.NONE), next));
			world.setBlock(pos, ProperWaterloggedBlock.withWater(world, Blocks.AIR.defaultBlockState(), pos),
				Block.UPDATE_ALL | Block.UPDATE_MOVE_BY_PISTON);
			world.removeBlockEntity(pos);
			world.levelEvent(LevelEvent.PARTICLES_DESTROY_BLOCK, pos, Block.getId(state));

			if (!creative && MagmaBeltBlock.isMagmaBelt(replacedState)
				&& replacedState.getValue(MagmaBeltBlock.PART) == BeltPart.PULLEY)
				player.getInventory().placeItemBackInInventory(AllBlocks.SHAFT.asStack());

			// Eject overshooting items
			if (part == BeltPart.END && inventory != null) {
				List<TransportedItemStack> toEject = new ArrayList<>();
				for (TransportedItemStack transportedItemStack : inventory.getTransportedItems())
					if (transportedItemStack.beltPosition > beltLength - 1)
						toEject.add(transportedItemStack);
				toEject.forEach(inventory::eject);
				toEject.forEach(inventory.getTransportedItems()::remove);
			}

			// Transfer items to new controller
			if (part == BeltPart.START && segmentBE != null && inventory != null) {
				controllerBE.inventory = null;
				segmentBE.inventory = null;
				segmentBE.setController(next);
				for (TransportedItemStack transportedItemStack : inventory.getTransportedItems()) {
					transportedItemStack.beltPosition -= 1;
					if (transportedItemStack.beltPosition <= 0) {
						ItemEntity entity = new ItemEntity(world, pos.getX() + .5f, pos.getY() + 11 / 16f,
							pos.getZ() + .5f, transportedItemStack.stack);
						entity.setDeltaMovement(Vec3.ZERO);
						entity.setDefaultPickUpDelay();
						entity.hurtMarked = true;
						world.addFreshEntity(entity);
					} else
						segmentBE.getInventory()
							.addItem(transportedItemStack);
				}
			}

			return ItemInteractionResult.SUCCESS;
		}

		MagmaBeltBlockEntity segmentBE = MagmaBeltHelper.getSegmentBE(world, pos);
		if (segmentBE == null)
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

		// Split in half
		int hitSegment = segmentBE.index;
		Vec3 centerOf = VecHelper.getCenterOf(hit.getBlockPos());
		Vec3 subtract = hit.getLocation()
			.subtract(centerOf);
		boolean towardPositive = subtract.dot(Vec3.atLowerCornerOf(beltVector)) > 0;
		BlockPos next = !towardPositive ? pos.subtract(beltVector) : pos.offset(beltVector);
		if (!CBBeltChain.isLoadedInSameSpace(world, pos, next))
			return ItemInteractionResult.FAIL;

		if (hitSegment == 0 || hitSegment == 1 && !towardPositive)
			return ItemInteractionResult.FAIL;
		if (hitSegment == controllerBE.beltLength - 1 || hitSegment == controllerBE.beltLength - 2 && towardPositive)
			return ItemInteractionResult.FAIL;

		int requiredShafts = (segmentBE.hasPulley() ? 0 : 1)
			+ (MagmaBeltBlock.isMagmaBelt(world.getBlockState(next))
				&& world.getBlockState(next).getValue(MagmaBeltBlock.PART) == BeltPart.MIDDLE ? 1 : 0);
		if (!creative && !CBBeltSlicer.hasSplitMaterials(player,
			stack -> stack.is(CBItems.MAGMA_BELT_CONNECTOR.get()), requiredShafts))
			return ItemInteractionResult.FAIL;
		if (world.isClientSide)
			return ItemInteractionResult.SUCCESS;
		if (!creative)
			CBBeltSlicer.consumeSplitMaterials(player, stack -> stack.is(CBItems.MAGMA_BELT_CONNECTOR.get()),
				requiredShafts);

		{
			for (BlockPos blockPos : beltChain) {
				MagmaBeltBlockEntity belt = MagmaBeltHelper.getSegmentBE(world, blockPos);
				if (belt == null)
					continue;
				belt.detachKinetics();
				belt.invalidateItemHandler();
				belt.beltLength = 0;
			}

			MagmaBeltInventory inventory = controllerBE.inventory;
			KineticBlockEntity.switchToBlockState(world, pos,
				state.setValue(MagmaBeltBlock.PART, towardPositive ? BeltPart.END : BeltPart.START));
			KineticBlockEntity.switchToBlockState(world, next, world.getBlockState(next)
				.setValue(MagmaBeltBlock.PART, towardPositive ? BeltPart.START : BeltPart.END));
			world.playSound(null, pos, SoundEvents.WOOL_HIT,
				player == null ? SoundSource.BLOCKS : SoundSource.PLAYERS, 0.5F, 2.3F);

			// Transfer items to new controller
			MagmaBeltBlockEntity newController = towardPositive ? MagmaBeltHelper.getSegmentBE(world, next) : segmentBE;
			if (newController != null && inventory != null) {
				newController.inventory = null;
				newController.setController(newController.getBlockPos());
				for (Iterator<TransportedItemStack> iterator = inventory.getTransportedItems()
					.iterator(); iterator.hasNext(); ) {
					TransportedItemStack transportedItemStack = iterator.next();
					float newPosition = transportedItemStack.beltPosition - hitSegment - (towardPositive ? 1 : 0);
					if (newPosition <= 0)
						continue;
					transportedItemStack.beltPosition = newPosition;
					iterator.remove();
					newController.getInventory()
						.addItem(transportedItemStack);
				}
			}
		}

		return ItemInteractionResult.SUCCESS;
	}

	public static ItemInteractionResult useConnector(BlockState state, Level world, BlockPos pos, Player player,
												 InteractionHand handIn, BlockHitResult hit, Feedback feedBack) {
		MagmaBeltBlockEntity controllerBE = MagmaBeltHelper.getControllerBE(world, pos);
		if (controllerBE == null)
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

		int beltLength = controllerBE.beltLength;
		if (beltLength == MagmaBeltConnectorItem.maxLength())
			return ItemInteractionResult.FAIL;

		BlockPos beltVector = BlockPos.containing(MagmaBeltHelper.getBeltVector(state));
		BeltPart part = state.getValue(MagmaBeltBlock.PART);
		Direction facing = state.getValue(MagmaBeltBlock.HORIZONTAL_FACING);
		List<BlockPos> beltChain = MagmaBeltBlock.getBeltChain(world, controllerBE.getBlockPos());
		boolean creative = player.isCreative();

		if (!hoveringEnd(state, hit))
			return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;

		BlockPos next = part == BeltPart.START ? pos.subtract(beltVector) : pos.offset(beltVector);
		if (!CBBeltChain.isLoadedInSameSpace(world, pos, next))
			return ItemInteractionResult.FAIL;
		MagmaBeltBlockEntity mergedController = null;
		int mergedBeltLength = 0;

		// Merge Belts / Extend at End
		BlockState nextState = world.getBlockState(next);
		if (!nextState.canBeReplaced()) {
			if (!MagmaBeltBlock.isMagmaBelt(nextState))
				return ItemInteractionResult.FAIL;
			if (!beltStatesCompatible(state, nextState))
				return ItemInteractionResult.FAIL;

			mergedController = MagmaBeltHelper.getControllerBE(world, next);
			if (mergedController == null)
				return ItemInteractionResult.FAIL;
			if (mergedController.beltLength + beltLength > MagmaBeltConnectorItem.maxLength())
				return ItemInteractionResult.FAIL;

			mergedBeltLength = mergedController.beltLength;

			if (!world.isClientSide) {
				boolean flipBelt = facing != nextState.getValue(MagmaBeltBlock.HORIZONTAL_FACING);
				for (BlockPos blockPos : MagmaBeltBlock.getBeltChain(world, mergedController.getBlockPos())) {
					MagmaBeltBlockEntity belt = MagmaBeltHelper.getSegmentBE(world, blockPos);
					if (belt == null)
						continue;
					belt.detachKinetics();
					belt.invalidateItemHandler();
					belt.beltLength = 0;
					if (flipBelt)
						world.setBlock(blockPos, flipBelt(world.getBlockState(blockPos)), Block.UPDATE_ALL | Block.UPDATE_MOVE_BY_PISTON);
				}

				// Reverse items
				if (flipBelt && mergedController.inventory != null) {
					List<TransportedItemStack> transportedItems = mergedController.inventory.getTransportedItems();
					for (TransportedItemStack transportedItemStack : transportedItems) {
						transportedItemStack.beltPosition = mergedBeltLength - transportedItemStack.beltPosition;
						transportedItemStack.prevBeltPosition =
							mergedBeltLength - transportedItemStack.prevBeltPosition;
					}
				}

				beltChain = MagmaBeltBlock.getBeltChain(world, mergedController.getBlockPos());
			}
		}

		if (!world.isClientSide) {
			for (BlockPos blockPos : beltChain) {
				MagmaBeltBlockEntity belt = MagmaBeltHelper.getSegmentBE(world, blockPos);
				if (belt == null)
					continue;
				belt.detachKinetics();
				belt.invalidateItemHandler();
				belt.beltLength = 0;
			}

			MagmaBeltInventory inventory = controllerBE.inventory;
			KineticBlockEntity.switchToBlockState(world, pos, state.setValue(MagmaBeltBlock.PART, BeltPart.MIDDLE));

			if (mergedController == null) {
				// Attach at end
				world.setBlock(next,
					ProperWaterloggedBlock.withWater(world, state.setValue(MagmaBeltBlock.CASING, false), next),
					Block.UPDATE_ALL | Block.UPDATE_MOVE_BY_PISTON);
				MagmaBeltBlockEntity segmentBE = MagmaBeltHelper.getSegmentBE(world, next);
				world.playSound(null, pos, SoundEvents.WOOL_PLACE,
					player == null ? SoundSource.BLOCKS : SoundSource.PLAYERS, 0.5F, 1F);

				// Transfer items to new controller
				if (part == BeltPart.START && segmentBE != null && inventory != null) {
					segmentBE.setController(next);
					for (TransportedItemStack transportedItemStack : inventory.getTransportedItems()) {
						transportedItemStack.beltPosition += 1;
						segmentBE.getInventory()
							.addItem(transportedItemStack);
					}
				}

			} else {
				// Merge with other
				MagmaBeltInventory mergedInventory = mergedController.inventory;
				world.playSound(null, pos, SoundEvents.WOOL_HIT,
					player == null ? SoundSource.BLOCKS : SoundSource.PLAYERS, 0.5F, 1.3F);
				MagmaBeltBlockEntity segmentBE = MagmaBeltHelper.getSegmentBE(world, next);
				KineticBlockEntity.switchToBlockState(world, next,
					state.setValue(MagmaBeltBlock.CASING, segmentBE != null && segmentBE.casing != CasingType.NONE)
						.setValue(MagmaBeltBlock.PART, BeltPart.MIDDLE));

				if (!creative) {
					player.getInventory().placeItemBackInInventory(AllBlocks.SHAFT.asStack(2));
					player.getInventory().placeItemBackInInventory(new ItemStack(CBItems.MAGMA_BELT_CONNECTOR.get()));
				}

				for (BlockPos blockPos : MagmaBeltBlock.getBeltChain(world, controllerBE.getBlockPos())) {
					MagmaBeltBlockEntity belt = MagmaBeltHelper.getSegmentBE(world, blockPos);
					if (belt == null)
						continue;
					belt.invalidateItemHandler();
				}

				// Transfer items to other controller
				BlockPos search = controllerBE.getBlockPos();
				for (int i = 0; i < 10000; i++) {
					BlockState blockState = world.getBlockState(search);
					if (!MagmaBeltBlock.isMagmaBelt(blockState))
						break;
					if (blockState.getValue(MagmaBeltBlock.PART) != BeltPart.START) {
						search = search.subtract(beltVector);
						continue;
					}

					MagmaBeltBlockEntity newController = MagmaBeltHelper.getSegmentBE(world, search);

					if (newController != controllerBE && inventory != null) {
						newController.setController(search);
						controllerBE.inventory = null;
						for (TransportedItemStack transportedItemStack : inventory.getTransportedItems()) {
							transportedItemStack.beltPosition += mergedBeltLength;
							newController.getInventory()
								.addItem(transportedItemStack);
						}
					}

					if (newController != mergedController && mergedInventory != null) {
						newController.setController(search);
						mergedController.inventory = null;
						for (TransportedItemStack transportedItemStack : mergedInventory.getTransportedItems()) {
							if (newController == controllerBE)
								transportedItemStack.beltPosition += beltLength;
							newController.getInventory()
								.addItem(transportedItemStack);
						}
					}

					break;
				}
			}
		}
		return ItemInteractionResult.SUCCESS;
	}

	static boolean beltStatesCompatible(BlockState state, BlockState nextState) {
		return CBBeltSlicer.beltStatesCompatible(state, nextState);
	}

	static BlockState flipBelt(BlockState state) {
		return CBBeltSlicer.flipBelt(state);
	}

	static boolean hoveringEnd(BlockState state, BlockHitResult hit) {
		return CBBeltSlicer.hoveringEnd(state, hit, MagmaBeltHelper.getBeltVector(state));
	}

	@OnlyIn(Dist.CLIENT)
	public static void tickHoveringInformation() {
		Minecraft mc = Minecraft.getInstance();
		HitResult target = mc.hitResult;
		if (target == null || !(target instanceof BlockHitResult result))
			return;

		ClientLevel world = mc.level;
		BlockPos pos = result.getBlockPos();
		BlockState state = world.getBlockState(pos);
		ItemStack held = mc.player.getItemInHand(InteractionHand.MAIN_HAND);
		ItemStack heldOffHand = mc.player.getItemInHand(InteractionHand.OFF_HAND);

		if (mc.player.isShiftKeyDown())
			return;
		if (!MagmaBeltBlock.isMagmaBelt(state))
			return;

		Feedback feedback = new Feedback();

		// TODO: Populate feedback in the methods for clientside
		if (AllItems.WRENCH.isIn(held) || AllItems.WRENCH.isIn(heldOffHand))
			useWrench(state, world, pos, mc.player, InteractionHand.MAIN_HAND, result, feedback);
		else if (held.is(CBItems.MAGMA_BELT_CONNECTOR.get()) || heldOffHand.is(CBItems.MAGMA_BELT_CONNECTOR.get()))
			useConnector(state, world, pos, mc.player, InteractionHand.MAIN_HAND, result, feedback);
		else
			return;

		if (feedback.langKey != null)
			mc.player.displayClientMessage(CreateLang.translateDirect(feedback.langKey)
				.withStyle(feedback.formatting), true);
		else
			mc.player.displayClientMessage(CommonComponents.EMPTY, true);

		if (feedback.bb != null)
			Outliner.getInstance().chaseAABB("MagmaBeltSlicer", feedback.bb)
				.lineWidth(1 / 16f)
				.colored(feedback.color);
	}

}
