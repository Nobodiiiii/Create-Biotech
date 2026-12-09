package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.List;
import java.util.Map;
import java.util.function.ToIntFunction;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.beltsurface.StandardItemBeltPort;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlockEntity;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlock;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.magmabelt.transport.MagmaBeltMovementHandler;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltBlock;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.slimebelt.transport.SlimeBeltMovementHandler;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.transport.BeltMovementHandler;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.Vec3;

public final class FrogPortalBeltTransfer {

	// Transport runs south through the stomach regardless of the frog's exterior orientation.
	static final Direction STOMACH_MOVEMENT = Direction.SOUTH;
	private static final int MOUTH_WIDTH = FrogStomachSpace.PORTAL_SIZE;
	private static final int MOUTH_SLOTS = MOUTH_WIDTH * MOUTH_WIDTH;
	private static final double BELT_END_MARGIN = 1.0d / 16.0d;

	private FrogPortalBeltTransfer() {}

	/** Returns null when the mouth has no connected belts and can use its normal item ejection. */
	@Nullable
	public static MouthTransfer insertAtMouth(ServerLevel stomach, long index, TransportedItemStack item, int nextSlot) {
		BlockPos anchor = FrogStomachSpace.savedPortalPos(stomach, index, FrogStomachSpace.PortalType.MOUTH);
		boolean waiting = false;
		for (int offset = 0; offset < MOUTH_SLOTS; offset++) {
			int slot = (nextSlot + offset) % MOUTH_SLOTS;
			BlockPos portalPos = mouthPortalPos(anchor, slot);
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

	public static List<Entity> mouthPassengers(ServerLevel level, BlockPos pos, Direction movement) {
		BlockEntity segment = SubLevelCompat.getLoadedBlockEntity(level, pos);
		if (segment instanceof BeltBlockEntity belt && Math.abs(belt.getSpeed()) >= 1
			&& belt.getMovementFacing() == movement && BeltBlock.canTransportObjects(belt.getBlockState())) {
			BeltBlockEntity controller = belt.getControllerBE();
			if (controller != null)
				return passengersAtEnd(controller.passengers, BeltMovementHandler.TransportedEntityInfo::getTicksSinceLastCollision,
					pos, movement, belt.getBeltMovementSpeed());
		} else if (segment instanceof SlimeBeltBlockEntity belt && Math.abs(belt.getSpeed()) >= 1
			&& belt.getMovementFacing() == movement && SlimeBeltBlock.canTransportEntities(belt.getBlockState())) {
			SlimeBeltBlockEntity controller = belt.getControllerBE();
			if (controller != null)
				return passengersAtEnd(controller.passengers,
					SlimeBeltMovementHandler.TransportedEntityInfo::getTicksSinceLastCollision,
					pos, movement, belt.getBeltMovementSpeed());
		} else if (segment instanceof MagmaBeltBlockEntity belt && Math.abs(belt.getSpeed()) >= 1
			&& belt.getMovementFacing() == movement && MagmaBeltBlock.canTransportObjects(belt.getBlockState())) {
			MagmaBeltBlockEntity controller = belt.getControllerBE();
			if (controller != null)
				return passengersAtEnd(controller.passengers,
					MagmaBeltMovementHandler.TransportedEntityInfo::getTicksSinceLastCollision,
					pos, movement, belt.getBeltMovementSpeed());
		}
		return List.of();
	}

	private static <T> List<Entity> passengersAtEnd(@Nullable Map<Entity, T> passengers, ToIntFunction<T> ticksSinceContact,
		BlockPos pos, Direction movement, float speed) {
		if (passengers == null || passengers.isEmpty())
			return List.of();
		Vec3 center = Vec3.atBottomCenterOf(pos);
		Vec3 forward = Vec3.atLowerCornerOf(movement.getNormal());
		Vec3 across = Vec3.atLowerCornerOf(movement.getClockWise().getNormal());
		double lastPosition = 0.5d + Math.max(BELT_END_MARGIN, Math.abs(speed));
		return passengers.entrySet().stream()
			.filter(entry -> ticksSinceContact.applyAsInt(entry.getValue()) <= 2)
			.map(Map.Entry::getKey)
			.filter(entity -> isAtBeltEnd(entity, center, forward, across, lastPosition))
			.toList();
	}

	private static boolean isAtBeltEnd(Entity entity, Vec3 center, Vec3 forward, Vec3 across, double lastPosition) {
		if (!BeltMovementHandler.canBeTransported(entity) || !entity.canUsePortal(false)
			|| entity instanceof Player player && (player.isSpectator() || player.getAbilities().flying))
			return false;
		Vec3 offset = entity.position().subtract(center);
		double along = offset.dot(forward);
		double reach = Math.min(entity.getBbWidth() / 2.0d, 0.5d);
		return offset.y >= 0.25d && offset.y <= 1.25d && Math.abs(offset.dot(across)) <= 0.75d
			&& along + reach >= 0.5d - BELT_END_MARGIN && along <= lastPosition;
	}

	@Nullable
	public static Vec3 mouthPassengerLanding(ServerLevel stomach, long index, Entity entity, int nextItemSlot) {
		BlockPos anchor = FrogStomachSpace.savedPortalPos(stomach, index, FrogStomachSpace.PortalType.MOUTH);
		double portalEdge = FrogDigestiveTractBehaviour.X_AXIS_AABB.max(Direction.Axis.Z);
		double clearance = Math.max(0.0d, entity.getBbWidth() / 2.0d - (1.5d - portalEdge) + BELT_END_MARGIN);
		// Start with the most recent item lane so passengers can follow items through the same opening.
		for (int offset = -1; offset < MOUTH_SLOTS - 1; offset++) {
			int slot = Math.floorMod(nextItemSlot + offset, MOUTH_SLOTS);
			BlockPos portalPos = mouthPortalPos(anchor, slot);
			if (!hasChunk(stomach, portalPos) || !stomach.getBlockState(portalPos).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
				continue;
			BeltOutput output = getAlignedBelt(stomach, portalPos.relative(STOMACH_MOVEMENT), STOMACH_MOVEMENT);
			if (output != null) {
				Vec3 landing = output.passengerLanding(entity, clearance);
				if (landing != null)
					return landing;
			}
		}
		return null;
	}

	private static BlockPos mouthPortalPos(BlockPos anchor, int slot) {
		return anchor.offset(slot % MOUTH_WIDTH, slot / MOUTH_WIDTH, 0);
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
		if (!(anchor instanceof GiantFrogBlockEntity frog) || !GiantFrogBlock.isFactory(frog.getBlockState())
			|| !GiantFrogBlock.isMain(frog.getBlockState())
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
		return input == null ? null : new BeltOutput(input, movement, level, pos);
	}

	public record MouthTransfer(ItemStack remainder, int nextSlot) {}

	record BeltOutput(DirectBeltInputBehaviour input, Direction movement, ServerLevel level, BlockPos pos) {
		ItemStack insert(TransportedItemStack item, boolean simulate) {
			return input.canInsertFromSide(movement) ? input.handleInsertion(item, movement, simulate) : item.stack;
		}

		@Nullable
		Vec3 passengerLanding(Entity entity, double clearance) {
			double top = level.getBlockState(pos).getShape(level, pos).max(Direction.Axis.Y);
			Vec3 center = Vec3.atBottomCenterOf(pos).add(0.0d, top, 0.0d);
			Vec3 forward = Vec3.atLowerCornerOf(movement.getNormal());
			// Wider entities may still overlap the portal frame or frog at the center of the belt.
			for (double offset = clearance; offset < 0.5d; offset += 0.125d) {
				Vec3 landing = SubLevelCompat.toWorld(level, pos, center.add(forward.scale(offset)));
				if (!level.getBlockCollisions(entity, entity.getBoundingBox().move(landing.subtract(entity.position())))
					.iterator().hasNext())
					return landing;
			}
			return null;
		}
	}
}
