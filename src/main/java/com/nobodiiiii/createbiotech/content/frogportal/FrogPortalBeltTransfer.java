package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.beltsurface.StandardItemBeltPort;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlockEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;

public final class FrogPortalBeltTransfer {

	// Transport runs south through the stomach regardless of the frog's exterior orientation.
	static final Direction STOMACH_MOVEMENT = Direction.SOUTH;
	private static final int MOUTH_WIDTH = FrogStomachSpace.PORTAL_SIZE;
	private static final int MOUTH_SLOTS = MOUTH_WIDTH * MOUTH_WIDTH;

	private FrogPortalBeltTransfer() {}

	/** Returns null when the mouth has no connected belts and can use its normal item ejection. */
	@Nullable
	public static MouthTransfer insertAtMouth(ServerLevel stomach, long index, TransportedItemStack item, int nextSlot) {
		BlockPos anchor = FrogStomachSpace.savedPortalPos(stomach, index, FrogStomachSpace.PortalType.MOUTH);
		boolean waiting = false;
		for (int offset = 0; offset < MOUTH_SLOTS; offset++) {
			int slot = (nextSlot + offset) % MOUTH_SLOTS;
			BlockPos portalPos = anchor.offset(slot % MOUTH_WIDTH, slot / MOUTH_WIDTH, 0);
			BlockPos beltPos = portalPos.relative(STOMACH_MOVEMENT);
			if (!hasChunk(stomach, portalPos) || !hasChunk(stomach, beltPos)) {
				waiting = true;
				continue;
			}
			if (!stomach.getBlockState(portalPos).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
				continue;
			BeltOutput output = getAlignedBelt(stomach, beltPos, STOMACH_MOVEMENT);
			if (output == null)
				continue;
			waiting = true;
			ItemStack remainder = output.insert(item, false);
			if (!ItemStack.matches(item.stack, remainder))
				return new MouthTransfer(remainder, (slot + 1) % MOUTH_SLOTS);
		}
		return waiting ? new MouthTransfer(item.stack, nextSlot) : null;
	}

	private static boolean hasChunk(ServerLevel level, BlockPos pos) {
		return level.getChunkSource().hasChunk(SectionPos.blockToSectionCoord(pos.getX()),
			SectionPos.blockToSectionCoord(pos.getZ()));
	}

	@Nullable
	static BeltOutput getTailOutput(ServerLevel stomach, long index) {
		FrogStomachSavedData.FrogLocation location = FrogStomachSavedData.get(stomach.getServer()).getFrogLocation(index);
		if (location == null)
			return null;
		ServerLevel exterior = stomach.getServer().getLevel(location.dimension());
		if (exterior == null)
			return null;
		BlockEntity anchor = SubLevelCompat.getLoadedBlockEntity(exterior, location.pos());
		if (!(anchor instanceof GiantFrogBlockEntity frog) || !GiantFrogBlock.isMain(frog.getBlockState())
			|| !frog.hasSpace() || frog.getSpaceIndex() != index)
			return null;
		Direction facing = frog.getBlockState().getValue(GiantFrogBlock.FACING);
		return getAlignedBelt(exterior, GiantFrogBlock.getTailExitPos(location.pos(), facing), facing.getOpposite());
	}

	@Nullable
	private static BeltOutput getAlignedBelt(ServerLevel level, BlockPos pos, Direction movement) {
		BlockEntity be = SubLevelCompat.getLoadedBlockEntity(level, pos);
		Direction beltMovement;
		float speed;
		if (be instanceof BeltBlockEntity belt && belt.getBlockState().hasProperty(BeltBlock.SLOPE)
			&& belt.getBlockState().getValue(BeltBlock.SLOPE) == BeltSlope.HORIZONTAL) {
			beltMovement = belt.getMovementFacing();
			speed = belt.getSpeed();
		} else if (be instanceof StandardItemBeltPort belt && belt.createBiotech$isHorizontalItemPort()) {
			beltMovement = belt.createBiotech$getMovementFacing();
			speed = belt.createBiotech$getSpeed();
		} else {
			return null;
		}
		// A stopped belt still occupies its lane. Wait for it to start rather than ejecting around it.
		if (beltMovement.getAxis() != movement.getAxis() || speed != 0 && beltMovement != movement)
			return null;
		DirectBeltInputBehaviour input = BlockEntityBehaviour.get(be, DirectBeltInputBehaviour.TYPE);
		return input == null ? null : new BeltOutput(input, movement);
	}

	public record MouthTransfer(ItemStack remainder, int nextSlot) {}

	record BeltOutput(DirectBeltInputBehaviour input, Direction movement) {
		ItemStack insert(TransportedItemStack item, boolean simulate) {
			return input.canInsertFromSide(movement) ? input.handleInsertion(item, movement, simulate) : item.stack;
		}
	}
}
