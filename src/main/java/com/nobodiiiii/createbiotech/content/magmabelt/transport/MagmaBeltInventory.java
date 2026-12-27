package com.nobodiiiii.createbiotech.content.magmabelt.transport;

import static com.nobodiiiii.createbiotech.content.magmabelt.transport.MagmaBeltTunnelInteractionHandler.flapTunnel;

import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedList;
import java.util.List;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.beltsurface.TransportedItemStackSync;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlock;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltHelper;
import com.simibubi.create.content.kinetics.belt.BeltSlope;
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.BeltProcessingBehaviour.ProcessingResult;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour;
import com.simibubi.create.content.kinetics.belt.behaviour.TransportedItemStackHandlerBehaviour.TransportedResult;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.content.kinetics.fan.processing.AllFanProcessingTypes;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessing;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;
import com.simibubi.create.foundation.utility.BlockHelper;
import com.simibubi.create.foundation.utility.ServerSpeedProvider;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class MagmaBeltInventory {

	final MagmaBeltBlockEntity belt;
	private final List<TransportedItemStack> items;
	final List<TransportedItemStack> toInsert;
	final List<TransportedItemStack> toRemove;
	boolean beltMovementPositive;
	final float SEGMENT_WINDOW = .75f;

	TransportedItemStack lazyClientItem;
	private final TransportedItemStackSync itemSync;

	public MagmaBeltInventory(MagmaBeltBlockEntity be) {
		this.belt = be;
		items = new LinkedList<>();
		toInsert = new LinkedList<>();
		toRemove = new LinkedList<>();
		itemSync = new TransportedItemStackSync();
	}

	public void tick() {

		// Residual item for "smooth" transitions
		if (lazyClientItem != null) {
			if (lazyClientItem.locked)
				lazyClientItem = null;
			else
				lazyClientItem.locked = true;
		}

		boolean inventoryChanged = refreshMovementDirection();

		// Added/Removed items from previous cycle
		inventoryChanged |= flushPendingChanges();
		if (inventoryChanged)
			belt.notifyUpdate();

		if (belt.getSpeed() == 0) {
			if (belt.getLevel().isClientSide && !belt.isVirtual())
				spawnMagmaBlastingParticles();
			else
				tickMagmaBlastingWithoutMovement();
			return;
		}

		// Assuming the first entry is furthest on the belt
		TransportedItemStack stackInFront = null;
		TransportedItemStack currentItem = null;
		Iterator<TransportedItemStack> iterator = items.iterator();

		// Useful stuff
		float beltSpeed = belt.getDirectionAwareBeltMovementSpeed();
		Direction movementFacing = belt.getMovementFacing();
		boolean horizontal = belt.getBlockState()
			.getValue(MagmaBeltBlock.SLOPE) == BeltSlope.HORIZONTAL;
		float spacing = 1;
		Level world = belt.getLevel();
		boolean onClient = world.isClientSide && !belt.isVirtual();

		// resolve ending only when items will reach it this tick
		Ending ending = Ending.UNRESOLVED;

		// Loop over items
		while (iterator.hasNext()) {
			stackInFront = currentItem;
			currentItem = iterator.next();
			currentItem.prevBeltPosition = currentItem.beltPosition;
			currentItem.prevSideOffset = currentItem.sideOffset;

			if (currentItem.stack.isEmpty()) {
				iterator.remove();
				currentItem = null;
				continue;
			}

			if (onClient)
				spawnMagmaBlastingParticles(currentItem);

			float movement = beltSpeed;
			if (onClient)
				movement *= ServerSpeedProvider.get();

			// Don't move if held by processing (client)
			if (world.isClientSide && currentItem.locked)
				continue;

			// Don't move if held by external components
			if (currentItem.lockedExternally) {
				currentItem.lockedExternally = false;
				continue;
			}

			if (!onClient && handleMagmaBlastingAndCheckIfRemoved(currentItem)) {
				iterator.remove();
				currentItem = null;
				continue;
			}

			// Don't move if other items are waiting in front
			boolean noMovement = false;
			float currentPos = currentItem.beltPosition;
			if (stackInFront != null) {
				float diff = stackInFront.beltPosition - currentPos;
				if (Math.abs(diff) <= spacing)
					noMovement = true;
				movement =
					beltMovementPositive ? Math.min(movement, diff - spacing) : Math.max(movement, diff + spacing);
			}

			// Don't move beyond the edge
			float diffToEnd = beltMovementPositive ? belt.beltLength - currentPos : -currentPos;
			if (Math.abs(diffToEnd) < Math.abs(movement) + 1) {
				if (ending == Ending.UNRESOLVED)
					ending = resolveEnding();
				diffToEnd += beltMovementPositive ? -ending.margin : ending.margin;
			}
			float limitedMovement =
				beltMovementPositive ? Math.min(movement, diffToEnd) : Math.max(movement, diffToEnd);
			float nextOffset = currentItem.beltPosition + limitedMovement;

			// Belt item processing
			if (!onClient && horizontal) {
				ItemStack stackBeforeProcessing = currentItem.stack.copy();
				if (handleBeltProcessingAndCheckIfRemoved(currentItem, nextOffset, noMovement)) {
					iterator.remove();
					belt.notifyUpdate();
					continue;
				}
				if (!ItemStack.matches(stackBeforeProcessing, currentItem.stack)) {
					clearMagmaBlastingData(currentItem);
					belt.notifyUpdate();
				}
				if (currentItem.locked)
					continue;
			}

			// Belt Funnels
			if (MagmaBeltFunnelInteractionHandler.checkForFunnels(this, currentItem, nextOffset))
				continue;

			if (noMovement)
				continue;

			// Belt Tunnels
			if (MagmaBeltTunnelInteractionHandler.flapTunnelsAndCheckIfStuck(this, currentItem, nextOffset))
				continue;

			// Horizontal Crushing Wheels
			if (MagmaBeltCrusherInteractionHandler.checkForCrushers(this, currentItem, nextOffset))
				continue;

			// Apply Movement
			currentItem.beltPosition += limitedMovement;
			float diffToMiddle = currentItem.getTargetSideOffset() - currentItem.sideOffset;
			currentItem.sideOffset += Mth.clamp(diffToMiddle * Math.abs(limitedMovement) * 6f, -Math.abs(diffToMiddle),
				Math.abs(diffToMiddle));
			currentPos = currentItem.beltPosition;

			// Movement successful
			if (limitedMovement == movement || onClient)
				continue;

			// End reached
			int lastOffset = beltMovementPositive ? belt.beltLength - 1 : 0;
			BlockPos nextPosition = MagmaBeltHelper.getPositionForOffset(belt, beltMovementPositive ? belt.beltLength : -1);

			if (ending == Ending.FUNNEL)
				continue;

			if (ending == Ending.INSERT) {
				DirectBeltInputBehaviour inputBehaviour =
					BlockEntityBehaviour.get(world, nextPosition, DirectBeltInputBehaviour.TYPE);
				if (inputBehaviour == null)
					continue;
				if (!inputBehaviour.canInsertFromSide(movementFacing))
					continue;

				ItemStack remainder = inputBehaviour.handleInsertion(currentItem, movementFacing, false);
				if (ItemStack.matches(remainder, currentItem.stack))
					continue;

				currentItem.stack = remainder;
				if (remainder.isEmpty()) {
					lazyClientItem = currentItem;
					lazyClientItem.locked = false;
					iterator.remove();
				} else
					currentItem.stack = remainder;

				flapTunnel(this, lastOffset, movementFacing, false);
				belt.notifyUpdate();
				continue;
			}

			if (ending == Ending.BLOCKED)
				continue;

			if (ending == Ending.EJECT) {
				eject(currentItem);
				iterator.remove();
				flapTunnel(this, lastOffset, movementFacing, false);
				belt.notifyUpdate();
				continue;
			}
		}
	}

	private void spawnMagmaBlastingParticles() {
		for (TransportedItemStack item : items) {
			if (item.stack.isEmpty())
				continue;
			spawnMagmaBlastingParticles(item);
		}
	}

	private void spawnMagmaBlastingParticles(TransportedItemStack item) {
		if (item.processedBy != AllFanProcessingTypes.BLASTING || item.processingTime < 0)
			return;
		Vec3 pos = MagmaBeltHelper.getVectorForOffset(belt, item.beltPosition)
			.add(MagmaBeltHelper.getSurfaceNormal(belt)
				.scale(.25d));
		AllFanProcessingTypes.BLASTING.spawnProcessingParticles(belt.getLevel(), pos);
	}

	private void tickMagmaBlastingWithoutMovement() {
		Iterator<TransportedItemStack> iterator = items.iterator();
		while (iterator.hasNext()) {
			TransportedItemStack currentItem = iterator.next();
			currentItem.prevBeltPosition = currentItem.beltPosition;
			currentItem.prevSideOffset = currentItem.sideOffset;

			if (currentItem.stack.isEmpty()) {
				iterator.remove();
				belt.notifyUpdate();
				continue;
			}

			if (currentItem.lockedExternally) {
				currentItem.lockedExternally = false;
				continue;
			}

			if (handleMagmaBlastingAndCheckIfRemoved(currentItem)) {
				iterator.remove();
				belt.notifyUpdate();
			}
		}
	}

	protected boolean handleMagmaBlastingAndCheckIfRemoved(TransportedItemStack currentItem) {
		if (currentItem.locked)
			return false;
		if (currentItem.processedBy != null && currentItem.processedBy != AllFanProcessingTypes.BLASTING)
			return false;

		if (!AllFanProcessingTypes.BLASTING.canProcess(currentItem.stack, belt.getLevel())) {
			if (currentItem.processedBy == AllFanProcessingTypes.BLASTING) {
				currentItem.clearFanProcessingData();
				currentItem.locked = false;
				belt.notifyUpdate();
			}
			return false;
		}

		boolean wasProcessing = currentItem.processedBy == AllFanProcessingTypes.BLASTING;
		ItemStack stackBefore = currentItem.stack.copy();
		TransportedResult result = FanProcessing.applyProcessing(currentItem, belt.getLevel(), AllFanProcessingTypes.BLASTING);
		if (result.doesNothing()) {
			if (!wasProcessing || !ItemStack.matches(currentItem.stack, stackBefore))
				belt.notifyUpdate();
			else
				belt.setChanged();
			return false;
		}

		if (result.didntChangeFrom(stackBefore)) {
			currentItem.clearFanProcessingData();
			currentItem.locked = false;
			return false;
		}

		if (result.hasHeldOutput()) {
			TransportedItemStack held = result.getHeldOutput();
			prepareMagmaBlastingOutput(currentItem, held);
			toInsert.add(held);
		}

		for (TransportedItemStack output : result.getOutputs()) {
			prepareMagmaBlastingOutput(currentItem, output);
			toInsert.add(output);
		}

		belt.notifyUpdate();
		return true;
	}

	private void prepareMagmaBlastingOutput(TransportedItemStack source, TransportedItemStack output) {
		output.beltPosition = source.beltPosition;
		output.prevBeltPosition = source.prevBeltPosition;
		output.sideOffset = source.sideOffset;
		output.prevSideOffset = source.prevSideOffset;
		output.clearFanProcessingData();
		output.locked = false;
		output.lockedExternally = false;
	}

	private void clearMagmaBlastingData(TransportedItemStack item) {
		if (item.processedBy == AllFanProcessingTypes.BLASTING)
			item.clearFanProcessingData();
	}

	protected boolean handleBeltProcessingAndCheckIfRemoved(TransportedItemStack currentItem, float nextOffset,
															boolean noMovement) {
		int currentSegment = (int) currentItem.beltPosition;

		// Continue processing if held
		if (currentItem.locked) {
			BeltProcessingBehaviour processingBehaviour = getBeltProcessingAtSegment(currentSegment);
			TransportedItemStackHandlerBehaviour stackHandlerBehaviour =
				getTransportedItemStackHandlerAtSegment(currentSegment);

			if (stackHandlerBehaviour == null)
				return false;
			if (processingBehaviour == null) {
				currentItem.locked = false;
				belt.notifyUpdate();
				return false;
			}

			ProcessingResult result = processingBehaviour.handleHeldItem(currentItem, stackHandlerBehaviour);
			if (result == ProcessingResult.REMOVE)
				return true;
			if (result == ProcessingResult.HOLD)
				return false;

			currentItem.locked = false;
			belt.notifyUpdate();
			return false;
		}

		if (noMovement)
			return false;

		// See if any new belt processing catches the item
		if (currentItem.beltPosition > .5f || beltMovementPositive) {
			int firstUpcomingSegment = (int) (currentItem.beltPosition + (beltMovementPositive ? .5f : -.5f));
			int step = beltMovementPositive ? 1 : -1;

			for (int segment = firstUpcomingSegment; beltMovementPositive ? segment + .5f <= nextOffset
				: segment + .5f >= nextOffset; segment += step) {

				BeltProcessingBehaviour processingBehaviour = getBeltProcessingAtSegment(segment);
				TransportedItemStackHandlerBehaviour stackHandlerBehaviour =
					getTransportedItemStackHandlerAtSegment(segment);

				if (processingBehaviour == null)
					continue;
				if (stackHandlerBehaviour == null)
					continue;
				if (BeltProcessingBehaviour.isBlocked(belt.getLevel(), MagmaBeltHelper.getPositionForOffset(belt, segment)))
					continue;

				ProcessingResult result = processingBehaviour.handleReceivedItem(currentItem, stackHandlerBehaviour);
				if (result == ProcessingResult.REMOVE)
					return true;

				if (result == ProcessingResult.HOLD) {
					currentItem.beltPosition = segment + .5f + (beltMovementPositive ? 1 / 512f : -1 / 512f);
					currentItem.locked = true;
					belt.notifyUpdate();
					return false;
				}
			}
		}

		return false;
	}

	protected BeltProcessingBehaviour getBeltProcessingAtSegment(int segment) {
		return BlockEntityBehaviour.get(belt.getLevel(), MagmaBeltHelper.getPositionForOffset(belt, segment)
			.above(2), BeltProcessingBehaviour.TYPE);
	}

	protected TransportedItemStackHandlerBehaviour getTransportedItemStackHandlerAtSegment(int segment) {
		return BlockEntityBehaviour.get(belt.getLevel(), MagmaBeltHelper.getPositionForOffset(belt, segment),
			TransportedItemStackHandlerBehaviour.TYPE);
	}

	private enum Ending {
		UNRESOLVED(0), EJECT(0), INSERT(.25f), FUNNEL(.5f), BLOCKED(.45f);

		private float margin;

		Ending(float f) {
			this.margin = f;
		}
	}

	private Ending resolveEnding() {
		Level world = belt.getLevel();
		BlockPos nextPosition = MagmaBeltHelper.getPositionForOffset(belt, beltMovementPositive ? belt.beltLength : -1);

//		if (AllBlocks.BRASS_BELT_FUNNEL.has(world.getBlockState(lastPosition.up())))
//			return Ending.FUNNEL;

		DirectBeltInputBehaviour inputBehaviour =
			BlockEntityBehaviour.get(world, nextPosition, DirectBeltInputBehaviour.TYPE);
		if (inputBehaviour != null)
			return Ending.INSERT;

		if (BlockHelper.hasBlockSolidSide(world.getBlockState(nextPosition), world, nextPosition,
			belt.getMovementFacing()
				.getOpposite()))
			return Ending.BLOCKED;

		return Ending.EJECT;
	}

	//

	public boolean canInsertAt(int segment) {
		return canInsertAtFromSide(segment, Direction.UP);
	}

	public boolean canInsertAtFromSide(int segment, Direction side) {
		// Capability insertion can be the first inventory interaction after load or
		// a kinetic reversal; use the live direction for both gating and landing.
		refreshMovementDirection();
		float segmentPos = segment;
		if (belt.getMovementFacing() == side.getOpposite())
			return false;
		if (belt.getMovementFacing() != side)
			segmentPos += .5f;
		else if (!beltMovementPositive)
			segmentPos += 1f;

		for (TransportedItemStack stack : items)
			if (isBlocking(segment, side, segmentPos, stack))
				return false;
		for (TransportedItemStack stack : toInsert)
			if (isBlocking(segment, side, segmentPos, stack))
				return false;

		return true;
	}

	private boolean isBlocking(int segment, Direction side, float segmentPos, TransportedItemStack stack) {
		float currentPos = stack.beltPosition;
		if (stack.insertedAt == segment && stack.insertedFrom == side
			&& (beltMovementPositive ? currentPos <= segmentPos + 1 : currentPos >= segmentPos - 1))
			return true;
		return false;
	}

	public void addItem(TransportedItemStack newStack) {
		toInsert.add(newStack);
	}

	private void insert(TransportedItemStack newStack) {
		if (items.isEmpty())
			items.add(newStack);
		else {
			int index = 0;
			for (TransportedItemStack stack : items) {
				if (stack.compareTo(newStack) > 0 == beltMovementPositive)
					break;
				index++;
			}
			items.add(index, newStack);
		}
	}

	public TransportedItemStack getStackAtOffset(int offset) {
		float min = offset;
		float max = offset + 1;
		for (TransportedItemStack stack : items) {
			if (toRemove.contains(stack))
				continue;
			if (stack.beltPosition > max)
				continue;
			if (stack.beltPosition > min)
				return stack;
		}
		return null;
	}

	public void read(CompoundTag nbt, HolderLookup.Provider registries, boolean clientPacket) {
		toInsert.clear();
		toRemove.clear();
		float predictionTolerance = Math.max(.125f, Math.abs(belt.getDirectionAwareBeltMovementSpeed()) * 1.5f);
		lazyClientItem = itemSync.read(nbt, registries, items, lazyClientItem, clientPacket,
			(first, second) -> Math.abs(first - second), predictionTolerance);
		beltMovementPositive = nbt.getBoolean("PositiveOrder");
	}

	public CompoundTag write(HolderLookup.Provider registries) {
		// sendData() can run immediately after addItem(), before the next inventory
		// tick. Persist and synchronize one direction-correct snapshot.
		refreshMovementDirection();
		flushPendingChanges();
		CompoundTag nbt = new CompoundTag();
		itemSync.write(nbt, registries, items, lazyClientItem);
		nbt.putBoolean("PositiveOrder", beltMovementPositive);
		return nbt;
	}

	private boolean refreshMovementDirection() {
		if (belt.getSpeed() == 0)
			return false;
		boolean movingPositive = belt.getDirectionAwareBeltMovementSpeed() > 0;
		if (beltMovementPositive == movingPositive)
			return false;
		beltMovementPositive = movingPositive;
		Collections.reverse(items);
		return true;
	}

	private boolean flushPendingChanges() {
		if (toInsert.isEmpty() && toRemove.isEmpty())
			return false;
		toInsert.forEach(this::insert);
		toInsert.clear();
		items.removeAll(toRemove);
		toRemove.clear();
		return true;
	}

	public void eject(TransportedItemStack stack) {
		ItemStack ejected = stack.stack;
		Vec3 outPos = MagmaBeltHelper.getVectorForOffset(belt, stack.beltPosition);
		float movementSpeed = Math.max(Math.abs(belt.getBeltMovementSpeed()), 1 / 8f);
		Vec3 outMotion = Vec3.atLowerCornerOf(belt.getBeltChainDirection())
			.scale(movementSpeed)
			.add(0, 1 / 8f, 0);
		outPos = outPos.add(outMotion.normalize()
			.scale(0.001));
		ItemEntity entity = new ItemEntity(belt.getLevel(), outPos.x, outPos.y + 6 / 16f, outPos.z, ejected);
		entity.setDeltaMovement(outMotion);
		entity.setDefaultPickUpDelay();
		entity.hurtMarked = true;
		belt.getLevel()
			.addFreshEntity(entity);
	}

	public void clear() {
		toInsert.clear();
		toRemove.clear();
		items.clear();
	}

	public void ejectAll() {
		// Transfers can commit in the same tick as dismantling, before the next tick or save.
		flushPendingChanges();
		for (TransportedItemStack item : items)
			if (!item.stack.isEmpty())
				eject(item);
		items.clear();
	}

	public void applyToEachWithin(float position, float maxDistanceToPosition,
								  Function<TransportedItemStack, TransportedResult> processFunction) {
		boolean dirty = false;
		for (TransportedItemStack transported : items) {
			if (toRemove.contains(transported))
				continue;
			ItemStack stackBefore = transported.stack.copy();
			if (Math.abs(position - transported.beltPosition) >= maxDistanceToPosition)
				continue;
			TransportedResult result = processFunction.apply(transported);
			if (result == null || result.didntChangeFrom(stackBefore))
				continue;

			dirty = true;
			if (result.hasHeldOutput()) {
				TransportedItemStack held = result.getHeldOutput();
				clearMagmaBlastingData(held);
				held.beltPosition = ((int) position) + .5f - (beltMovementPositive ? 1 / 512f : -1 / 512f);
				toInsert.add(held);
			}
			result.getOutputs()
				.forEach(this::clearMagmaBlastingData);
			toInsert.addAll(result.getOutputs());
			toRemove.add(transported);
		}
		if (dirty) {
			belt.notifyUpdate();
		}
	}

	public List<TransportedItemStack> getTransportedItems() {
		return items;
	}

	@Nullable
	public TransportedItemStack getLazyClientItem() {
		return lazyClientItem;
	}

}
