package com.nobodiiiii.createbiotech.content.giantfrog;

import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogDigestiveTractBehaviour;
import com.nobodiiiii.createbiotech.content.frogportal.FrogPortalBeltTransfer;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachCasingPacket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachChunkTicket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachDimensions;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachRoom;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSavedData;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlock;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.slimearmor.SlimeArmorHandler;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltBlock;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltBlockEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class GiantFrogBlockEntity extends SmartBlockEntity {
	private static final int EAT_INTERVAL = 20;
	private static final int TONGUE_ANIMATION_TICKS = 20;
	private static final int CATCH_ANIMATION_TICKS = 6;
	private static final int EAT_FINISH_TICKS = 10;
	private static final int STOMACH_ENTRY_PORTAL_COOLDOWN = 10;
	private static final double CAPTURE_BOX_SIZE = 2.0d;
	private static final double TONGUE_PULL_SPEED = 0.75d;
	static final float BELT_CONNECTION_FORWARD_DISTANCE = 1.5f;
	static final float BELT_SURFACE_HEIGHT = 13.0f / 16.0f;
	/** Covers the legs, the extended tongue and the belt handoff, none of which are in the body box. */
	private static final double RENDER_BOUNDS_PADDING = BELT_CONNECTION_FORWARD_DISTANCE;
	private static final double BELT_ITEM_Y = BELT_SURFACE_HEIGHT + 1.0d / 8.0d;
	// A belt hands off the item a quarter block before its end, at BeltInventory's INSERT margin.
	private static final float BELT_HANDOFF_DISTANCE = 0.25f;
	private static final float BELT_TRANSFER_DISTANCE = BELT_HANDOFF_DISTANCE + 0.5f;
	private static final float DEFAULT_BELT_TRANSFER_TICKS = 8.0f;

	private int eatCooldown;
	private int tongueAnimationTicks;
	private int tongueAnimationAge;
	private boolean hasSpace;
	private long spaceIndex = -1L;
	private boolean frogLocationRecorded;
	@Nullable
	private FrogStomachChunkTicket stomachChunkTicket;
	private Block casing;
	private PendingEat pendingEat;
	private TransportedItemStack beltTransferItem;
	private int beltTransferAge;
	private int previousBeltTransferAge;
	private float beltTransferDuration = DEFAULT_BELT_TRANSFER_TICKS;
	private boolean beltTransferRoomReady;
	private int nextMouthBeltSlot;

	public GiantFrogBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.GIANT_FROG.get(), pos, state);
		eatCooldown = levelRandomOffset(pos);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		if (GiantFrogBlock.isMouthInputPart(getBlockState())) {
			behaviours.add(new DirectBeltInputBehaviour(this).onlyInsertWhen(this::canAcceptBeltInput)
				.considerOccupiedWhen(this::isBeltTransferOccupied)
				.setInsertionHandler(this::handleBeltInsertion));
		}
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level instanceof ServerLevel serverLevel)
			updateStomachChunkTicket(serverLevel);
	}

	@Override
	public void invalidate() {
		releaseStomachChunkTicket();
		super.invalidate();
	}

	@Override
	protected AABB createRenderBoundingBox() {
		// The default single-block box would cull the frog as soon as its anchor left
		// the frustum, even though the model covers three blocks. Padding covers the
		// legs, the tongue and the item riding the handoff in front of the mouth.
		if (!GiantFrogBlock.isMain(getBlockState()))
			return super.createRenderBoundingBox();
		return GiantFrogBlock.getBodyBounds(worldPosition, getBlockState())
			.inflate(RENDER_BOUNDS_PADDING);
	}

	public static void tick(Level level, BlockPos pos, BlockState state, GiantFrogBlockEntity be) {
		be.tickSmartBlockEntity();
		if (!GiantFrogBlock.isMain(state))
			return;
		if (!(level instanceof ServerLevel serverLevel)) {
			be.tickClientAnimation();
			return;
		}
		if (!be.frogLocationRecorded && (be.hasSpace || be.stomachChunkTicket != null))
			be.recordFrogLocation(serverLevel.getServer());

		if (GiantFrogBlock.isFactory(state)) {
			be.tickServerBeltTransfer();
			be.tickFactoryMouth(serverLevel, pos, state);
			return;
		}
		be.tickHunting(serverLevel, pos, state);
	}

	private void tickHunting(ServerLevel level, BlockPos pos, BlockState state) {
		if (pendingEat != null) {
			tickPendingEat(level, pos, state);
			return;
		}

		if (eatCooldown > 0) {
			eatCooldown--;
			return;
		}

		eatCooldown = EAT_INTERVAL;
		tryStartEating(level, pos, state);
	}

	private void tryStartEating(ServerLevel level, BlockPos pos, BlockState state) {
		Entity target = findSlimeDisguisedPlayer(level, pos, state);
		if (target == null)
			target = findSlime(level, pos, state);
		if (target == null)
			return;

		pendingEat = new PendingEat(target);
		playTongueEffects(level, pos);
	}

	private void tickPendingEat(ServerLevel level, BlockPos pos, BlockState state) {
		if (pendingEat.phase == PendingEatPhase.CATCH) {
			Entity target = level.getEntity(pendingEat.uuid);
			if (target == null || !target.canUsePortal(false)) {
				pendingEat = null;
				return;
			}

			pullTargetTowardMouth(target, pos, state);
			pendingEat.age++;
			if (pendingEat.age < CATCH_ANIMATION_TICKS)
				return;

			PendingEat eat = pendingEat;
			eat.phase = PendingEatPhase.EAT;
			eat.age = 0;
			playEatSound(level, pos);
			finishPendingEat(level, eat, target);
			return;
		}

		pendingEat.age++;
		if (pendingEat.age >= EAT_FINISH_TICKS)
			pendingEat = null;
	}

	private void finishPendingEat(ServerLevel level, PendingEat eat, Entity target) {
		MinecraftServer server = level.getServer();
		ServerLevel frogLevel = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (frogLevel == null || !canEnterStomach(level, frogLevel, target))
			return;

		long index = ensureRoom(server, frogLevel);
		if (index >= 0)
			enterStomach(level, frogLevel, target, eat.returnPos, FrogStomachSpace.mouthEntryPos(frogLevel, index, target),
				FrogStomachSpace.entityMouthEntryVelocity());
	}

	private void tickFactoryMouth(ServerLevel level, BlockPos pos, BlockState state) {
		Direction facing = getFacing(state);
		BlockPos beltPos = GiantFrogBlock.getMouthExitPos(pos, facing);
		BlockEntity belt = SubLevelCompat.getLoadedBlockEntity(level, beltPos);
		boolean hasBelt = belt instanceof BeltBlockEntity || belt instanceof SlimeBeltBlockEntity
			|| belt instanceof MagmaBeltBlockEntity;
		if (!hasBelt) {
			if (!hasActiveBeltTransfer())
				tickHunting(level, pos, state);
			return;
		}

		// Even a stopped belt occupies the mouth. Cancel any pull started before it was placed.
		pendingEat = null;
		List<Entity> passengers = FrogPortalBeltTransfer.mouthPassengers(belt, facing.getOpposite());
		if (passengers.isEmpty())
			return;
		MinecraftServer server = level.getServer();
		ServerLevel frogLevel = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (frogLevel == null)
			return;
		passengers = passengers.stream().filter(entity -> canEnterStomach(level, frogLevel, entity)).toList();
		if (passengers.isEmpty())
			return;
		long index = beltTransferRoomReady ? spaceIndex : ensureRoom(server, frogLevel);
		if (index < 0)
			return;
		for (Entity entity : passengers) {
			Vec3 landing = FrogPortalBeltTransfer.mouthPassengerLanding(frogLevel, index, entity, nextMouthBeltSlot);
			Vec3 velocity = Vec3.ZERO;
			if (landing == null) {
				landing = FrogStomachSpace.mouthEntryPos(frogLevel, index, entity);
				velocity = FrogStomachSpace.entityMouthEntryVelocity();
			}
			enterStomach(level, frogLevel, entity, entity.position(), landing, velocity);
		}
	}

	private static boolean canEnterStomach(ServerLevel source, ServerLevel stomach, Entity entity) {
		return entity.canUsePortal(false) && source.getServer().isLevelEnabled(stomach)
			&& (source == stomach || entity.canChangeDimensions(source, stomach));
	}

	private void enterStomach(ServerLevel source, ServerLevel stomach, Entity entity, Vec3 returnPos, Vec3 entryPos,
		Vec3 entryVelocity) {
		Entity changed = entity.changeDimension(FrogDigestiveTractBehaviour.transitionTo(stomach, entity, entryPos,
			entryVelocity));
		if (changed == null)
			return;

		if (changed instanceof ServerPlayer player) {
			FrogStomachSavedData.get(source.getServer()).setReturn(player.getUUID(), spaceIndex, source.dimension(), returnPos);
			// ServerPlayer's dimension transition does not apply the supplied velocity in 1.21.1.
			player.setDeltaMovement(entryVelocity);
			player.hurtMarked = true;
		}
		// Keep the mouth from immediately returning the entity, while allowing it to use the tail soon after.
		changed.setPortalCooldown(STOMACH_ENTRY_PORTAL_COOLDOWN);
	}

	private static void pullTargetTowardMouth(Entity target, BlockPos pos, BlockState state) {
		Vec3 direction = target.position().vectorTo(getMouthPos(pos, state));
		target.setDeltaMovement(direction.lengthSqr() < 1.0E-7d
			? Vec3.ZERO
			: direction.normalize()
				.scale(TONGUE_PULL_SPEED));
		target.hasImpulse = true;
		target.hurtMarked = true;
	}

	private void playTongueEffects(Level level, BlockPos pos) {
		level.playSound(null, pos, SoundEvents.FROG_TONGUE, SoundSource.NEUTRAL, 1.0f,
			0.9f + level.random.nextFloat() * 0.2f);
		if (level instanceof ServerLevel serverLevel)
			CBPackets.sendToTrackingChunk(new GiantFrogEatPacket(pos), serverLevel, pos);
	}

	private void playEatSound(Level level, BlockPos pos) {
		level.playSound(null, pos, SoundEvents.FROG_EAT, SoundSource.NEUTRAL, 1.0f,
			0.9f + level.random.nextFloat() * 0.2f);
	}

	public void startEatAnimation() {
		startTongueAnimation();
	}

	public void startTongueAnimation() {
		tongueAnimationTicks = TONGUE_ANIMATION_TICKS;
		tongueAnimationAge = 0;
	}

	public boolean isTongueAnimating() {
		return tongueAnimationTicks > 0;
	}

	public boolean isMouthHeldOpenByBelt() {
		BlockState state = getBlockState();
		if (level == null || !GiantFrogBlock.isFactory(state) || !GiantFrogBlock.isMain(state))
			return false;
		Direction facing = getFacing(state);
		BlockPos beltPos = GiantFrogBlock.getMouthExitPos(worldPosition, facing);
		return hasActiveBeltTransfer() || isBeltMovingToward(level, beltPos, facing.getOpposite());
	}

	public float getTongueAnimationAge(float partialTicks) {
		return isTongueAnimating() ? tongueAnimationAge + partialTicks : 0.0f;
	}

	public ItemStack getBeltTransferStack() {
		return beltTransferItem == null ? ItemStack.EMPTY : beltTransferItem.stack;
	}

	public TransportedItemStack getBeltTransferItem() {
		return beltTransferItem;
	}

	public float getBeltTransferProgress(float partialTicks) {
		if (!hasActiveBeltTransfer())
			return 0.0f;
		float age = Mth.lerp(partialTicks, (float) previousBeltTransferAge, (float) beltTransferAge);
		return Mth.clamp(age / beltTransferDuration, 0.0f, 1.0f);
	}

	Vec3 getBeltTransferPosition(float partialTicks) {
		Direction facing = getFacing(getBlockState());
		float progress = getBeltTransferProgress(partialTicks);
		float forward = BELT_CONNECTION_FORWARD_DISTANCE + BELT_HANDOFF_DISTANCE - BELT_TRANSFER_DISTANCE * progress;
		float sideOffset = beltTransferItem.sideOffset;
		// BeltRenderer uses world +X for north/south belts and world -Z for east/west belts.
		return facing.getAxis() == Direction.Axis.Z
			? new Vec3(0.5d + sideOffset, BELT_ITEM_Y, 0.5d + facing.getStepZ() * forward)
			: new Vec3(0.5d + facing.getStepX() * forward, BELT_ITEM_Y, 0.5d - sideOffset);
	}

	private void tickClientAnimation() {
		tickClientBeltTransfer();
		if (tongueAnimationTicks > 0) {
			tongueAnimationTicks--;
			tongueAnimationAge++;
		}
	}

	public long ensureRoom(MinecraftServer server, ServerLevel frogLevel) {
		FrogStomachSavedData data = FrogStomachSavedData.get(server);
		if (!hasSpace) {
			spaceIndex = data.allocateSpace();
			BlockState state = getBlockState();
			FrogStomachSpace.createRoom(frogLevel, spaceIndex, GiantFrogBlock.isFactory(state),
				state.getValue(GiantFrogBlock.VARIANT), casing != null);
			hasSpace = true;
			setChanged();
		} else {
			FrogStomachRoom room = data.getRoom(spaceIndex);
			if (room == null || !FrogStomachSpace.hasBoundMouth(frogLevel, spaceIndex, room))
				return -1L;
		}
		recordFrogLocation(server);
		return spaceIndex;
	}

	public boolean hasSpace() {
		return hasSpace;
	}

	public long getSpaceIndex() {
		return spaceIndex;
	}

	@Nullable
	public Block getCasing() {
		return casing;
	}

	public void setCasing(@Nullable Block casing) {
		if (this.casing == casing)
			return;
		boolean casingToggled = (this.casing == null) != (casing == null);
		this.casing = casing;
		if (level instanceof ServerLevel serverLevel) {
			MinecraftServer server = serverLevel.getServer();
			if (hasSpace && casingToggled) {
				ServerLevel stomach = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
				if (stomach != null)
					FrogStomachSpace.syncCasedPortals(stomach, spaceIndex, casing != null);
			}
			recordFrogLocation(server);
		}
		notifyUpdate();
	}

	public void setSpaceIndex(long index) {
		if (index < 0)
			return;
		spaceIndex = index;
		hasSpace = true;
		setChanged();
		if (level instanceof ServerLevel serverLevel)
			recordFrogLocation(serverLevel.getServer());
	}

	private void recordFrogLocation(MinecraftServer server) {
		if (!(level instanceof ServerLevel serverLevel) || !GiantFrogBlock.isMain(getBlockState()))
			return;
		updateStomachChunkTicket(serverLevel);
		if (!hasSpace)
			return;
		FrogStomachSavedData data = FrogStomachSavedData.get(server);
		ResourceLocation casingId = casing == null ? null : BuiltInRegistries.BLOCK.getKey(casing);
		ResourceLocation previousCasing = data.getCasing(spaceIndex);
		data.setFrogLocation(spaceIndex, serverLevel.dimension(), worldPosition, getFacing(getBlockState()), casingId);
		if (!Objects.equals(previousCasing, casingId))
			FrogStomachCasingPacket.broadcast(server, spaceIndex, casingId);
		frogLocationRecorded = true;
	}

	private void updateStomachChunkTicket(ServerLevel serverLevel) {
		if (!hasSpace || spaceIndex < 0 || !GiantFrogBlock.isMain(getBlockState())) {
			releaseStomachChunkTicket();
			return;
		}
		if (stomachChunkTicket != null && stomachChunkTicket.matches(spaceIndex))
			return;
		releaseStomachChunkTicket();
		FrogStomachRoom room = FrogStomachSavedData.get(serverLevel.getServer()).getRoom(spaceIndex);
		if (room == null)
			return;
		ServerLevel stomachLevel = serverLevel.getServer().getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (stomachLevel != null)
			stomachChunkTicket = new FrogStomachChunkTicket(stomachLevel, spaceIndex, room);
	}

	private void releaseStomachChunkTicket() {
		if (stomachChunkTicket != null) {
			stomachChunkTicket.release();
			stomachChunkTicket = null;
		}
	}

	private void tickSmartBlockEntity() {
		super.tick();
	}

	private boolean canAcceptBeltInput(Direction side) {
		return getFeedingBeltSpeed(side) > 0.0f && getMainFrog() != null;
	}

	private boolean isBeltTransferOccupied(Direction side) {
		if (!isMouthInputSide(side))
			return false;
		GiantFrogBlockEntity mainFrog = getMainFrog();
		return mainFrog == null || mainFrog.hasActiveBeltTransfer();
	}

	private boolean isMouthInputSide(Direction side) {
		return GiantFrogBlock.isMouthInputPart(getBlockState()) && side == getFacing(getBlockState()).getOpposite();
	}

	private ItemStack handleBeltInsertion(TransportedItemStack transported, Direction side, boolean simulate) {
		float speed = getFeedingBeltSpeed(side);
		GiantFrogBlockEntity mainFrog = speed > 0.0f ? getMainFrog() : null;
		if (mainFrog == null || mainFrog.hasActiveBeltTransfer())
			return transported.stack;
		if (simulate)
			return ItemStack.EMPTY;

		float duration = speed > 1.0E-4f ? BELT_TRANSFER_DISTANCE / speed : DEFAULT_BELT_TRANSFER_TICKS;
		mainFrog.beginBeltTransfer(transported, duration);
		return ItemStack.EMPTY;
	}

	private boolean hasActiveBeltTransfer() {
		return beltTransferItem != null && !beltTransferItem.stack.isEmpty();
	}

	private void beginBeltTransfer(TransportedItemStack transported, float duration) {
		beltTransferItem = transported.copy();
		beltTransferItem.prevSideOffset = beltTransferItem.sideOffset;
		beltTransferAge = 0;
		previousBeltTransferAge = 0;
		beltTransferDuration = duration;
		setChanged();
		sendData();
	}

	private void tickServerBeltTransfer() {
		if (!hasActiveBeltTransfer())
			return;

		previousBeltTransferAge = beltTransferAge;
		if (beltTransferAge < beltTransferDuration) {
			beltTransferAge++;
			setChanged();
		}
		if (beltTransferAge < beltTransferDuration)
			return;

		ItemStack remainder = insertBeltTransferIntoStomach();
		if (ItemStack.matches(remainder, beltTransferItem.stack))
			return;
		if (remainder.isEmpty())
			clearBeltTransfer();
		else
			beltTransferItem.stack = remainder;
		setChanged();
		sendData();
	}

	public void dropBeltTransferItem() {
		if (!hasActiveBeltTransfer())
			return;

		ItemStack transferred = beltTransferItem.stack.copy();
		Vec3 dropPos = getBeltTransferPosition(1.0f).add(Vec3.atLowerCornerOf(worldPosition));
		clearBeltTransfer();
		dropItemAtBeltTransfer(transferred, dropPos);
		setChanged();
		sendData();
	}

	private void tickClientBeltTransfer() {
		if (!hasActiveBeltTransfer())
			return;
		previousBeltTransferAge = beltTransferAge;
		if (beltTransferAge < beltTransferDuration)
			beltTransferAge++;
	}

	private void clearBeltTransfer() {
		beltTransferItem = null;
		beltTransferAge = 0;
		previousBeltTransferAge = 0;
		beltTransferDuration = DEFAULT_BELT_TRANSFER_TICKS;
		beltTransferRoomReady = false;
	}

	private float getFeedingBeltSpeed(Direction side) {
		if (level == null || !isMouthInputSide(side))
			return 0.0f;

		// Create also exposes direct input to machines such as saws and funnels.
		BlockEntity source = SubLevelCompat.getLoadedBlockEntity(level, worldPosition.relative(side.getOpposite()));
		float speed = switch (source) {
			case BeltBlockEntity belt when BeltBlock.canTransportObjects(belt.getBlockState())
				&& belt.getMovementFacing() == side -> belt.getDirectionAwareBeltMovementSpeed();
			case MagmaBeltBlockEntity belt when MagmaBeltBlock.canTransportObjects(belt.getBlockState())
				&& belt.getMovementFacing() == side -> belt.getDirectionAwareBeltMovementSpeed();
			// The back track moves opposite the front track.
			case SlimeBeltBlockEntity belt when SlimeBeltBlock.canTransportObjects(belt.getBlockState())
				&& belt.getMovementFacing().getAxis() == side.getAxis() -> belt.getDirectionAwareBeltMovementSpeed();
			case null, default -> 0.0f;
		};
		return Float.isFinite(speed) ? Math.abs(speed) : 0.0f;
	}

	private void dropBeltTransferRemainder(ItemStack stack) {
		BlockPos mouthPos = GiantFrogBlock.getMouthInputPos(worldPosition, getBlockState());
		Vec3 dropPos = Vec3.atBottomCenterOf(mouthPos)
			.add(0.0d, BELT_ITEM_Y, 0.0d);
		dropItemAtBeltTransfer(stack, dropPos);
	}

	private void dropItemAtBeltTransfer(ItemStack stack, Vec3 dropPos) {
		if (!(level instanceof ServerLevel serverLevel) || stack.isEmpty())
			return;

		ItemEntity item = new ItemEntity(serverLevel, dropPos.x, dropPos.y, dropPos.z, stack.copy());
		item.setDeltaMovement(Vec3.atLowerCornerOf(getFacing(getBlockState()).getOpposite()
			.getNormal())
			.scale(0.05d));
		item.setDefaultPickUpDelay();
		serverLevel.addFreshEntity(item);
	}

	private ItemStack insertBeltTransferIntoStomach() {
		ItemStack stack = beltTransferItem.stack;
		if (!(level instanceof ServerLevel serverLevel))
			return stack;

		MinecraftServer server = serverLevel.getServer();
		ServerLevel frogLevel = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (frogLevel == null || !beltTransferRoomReady && ensureRoom(server, frogLevel) < 0) {
			dropBeltTransferRemainder(stack);
			return ItemStack.EMPTY;
		}
		beltTransferRoomReady = true;

		FrogPortalBeltTransfer.MouthTransfer transfer =
			FrogPortalBeltTransfer.insertAtMouth(frogLevel, spaceIndex, beltTransferItem, nextMouthBeltSlot);
		if (transfer != null) {
			nextMouthBeltSlot = transfer.nextSlot();
			return transfer.remainder();
		}

		Vec3 entryPos = FrogStomachSpace.mouthEntryPos(frogLevel, spaceIndex);
		ItemEntity item = new ItemEntity(frogLevel, entryPos.x, entryPos.y, entryPos.z, stack.copy());
		item.setDeltaMovement(FrogStomachSpace.itemMouthEntryVelocity());
		item.setPortalCooldown();
		item.setDefaultPickUpDelay();
		if (!frogLevel.addFreshEntity(item))
			dropBeltTransferRemainder(stack);

		return ItemStack.EMPTY;
	}

	private GiantFrogBlockEntity getMainFrog() {
		if (level == null)
			return null;
		BlockPos mainPos = GiantFrogBlock.getMainPos(worldPosition, getBlockState());
		if (level.getBlockEntity(mainPos) instanceof GiantFrogBlockEntity frog
			&& GiantFrogBlock.isFactory(frog.getBlockState())
			&& GiantFrogBlock.isMain(frog.getBlockState()))
			return frog;
		return null;
	}

	private static Slime findSlime(Level level, BlockPos pos, BlockState state) {
		AABB bounds = getCaptureBounds(pos, state);
		Vec3 frogCenter = getCaptureCenter(bounds);
		List<Slime> slimes = level.getEntitiesOfClass(Slime.class, bounds,
			slime -> (slime.getType() == EntityType.SLIME || slime.getType() == EntityType.MAGMA_CUBE)
				&& slime.canUsePortal(false) && !slime.isOnPortalCooldown());
		return slimes.stream()
			.min(Comparator.comparingDouble(slime -> slime.distanceToSqr(frogCenter)))
			.orElse(null);
	}

	private static Player findSlimeDisguisedPlayer(Level level, BlockPos pos, BlockState state) {
		AABB bounds = getCaptureBounds(pos, state);
		Vec3 frogCenter = getCaptureCenter(bounds);
		List<Player> players = level.getEntitiesOfClass(Player.class, bounds, GiantFrogBlockEntity::canEatPlayer);
		return players.stream()
			.min(Comparator.comparingDouble(player -> player.distanceToSqr(frogCenter)))
			.orElse(null);
	}

	private static boolean canEatPlayer(Player player) {
		return player.isAlive() && !player.isSpectator() && player.canUsePortal(false)
			&& SlimeArmorHandler.testForSlimeStealth(player);
	}

	private static AABB getCaptureBounds(BlockPos pos, BlockState state) {
		AABB body = GiantFrogBlock.getBodyBounds(pos, state);
		Direction facing = getFacing(state);
		double centerX = (body.minX + body.maxX) * 0.5d;
		double centerZ = (body.minZ + body.maxZ) * 0.5d;
		double minY = body.minY;
		double maxY = minY + CAPTURE_BOX_SIZE;
		double halfSize = CAPTURE_BOX_SIZE / 2.0d;

		return switch (facing) {
			case NORTH -> new AABB(centerX - halfSize, minY, body.minZ - CAPTURE_BOX_SIZE,
				centerX + halfSize, maxY, body.minZ);
			case SOUTH -> new AABB(centerX - halfSize, minY, body.maxZ,
				centerX + halfSize, maxY, body.maxZ + CAPTURE_BOX_SIZE);
			case WEST -> new AABB(body.minX - CAPTURE_BOX_SIZE, minY, centerZ - halfSize,
				body.minX, maxY, centerZ + halfSize);
			case EAST -> new AABB(body.maxX, minY, centerZ - halfSize,
				body.maxX + CAPTURE_BOX_SIZE, maxY, centerZ + halfSize);
			default -> body;
		};
	}

	private static Vec3 getCaptureCenter(AABB bounds) {
		return new Vec3((bounds.minX + bounds.maxX) * 0.5d, (bounds.minY + bounds.maxY) * 0.5d,
			(bounds.minZ + bounds.maxZ) * 0.5d);
	}

	private static Vec3 getMouthPos(BlockPos pos, BlockState state) {
		AABB body = GiantFrogBlock.getBodyBounds(pos, state);
		Direction facing = getFacing(state);
		double centerX = (body.minX + body.maxX) * 0.5d;
		double centerZ = (body.minZ + body.maxZ) * 0.5d;
		double mouthY = body.minY + Math.min(0.75d, (body.maxY - body.minY) * 0.65d);

		return switch (facing) {
			case NORTH -> new Vec3(centerX, mouthY, body.minZ);
			case SOUTH -> new Vec3(centerX, mouthY, body.maxZ);
			case WEST -> new Vec3(body.minX, mouthY, centerZ);
			case EAST -> new Vec3(body.maxX, mouthY, centerZ);
			default -> body.getCenter();
		};
	}

	private static Direction getFacing(BlockState state) {
		return state.hasProperty(GiantFrogBlock.FACING) ? state.getValue(GiantFrogBlock.FACING) : Direction.NORTH;
	}

	private static boolean isBeltMovingToward(Level level, BlockPos pos, Direction movement) {
		if (level.getBlockEntity(pos) instanceof BeltBlockEntity belt)
			return belt.getSpeed() != 0 && belt.getMovementFacing() == movement;
		if (level.getBlockEntity(pos) instanceof SlimeBeltBlockEntity belt)
			return belt.getSpeed() != 0 && belt.getMovementFacing() == movement;
		if (level.getBlockEntity(pos) instanceof MagmaBeltBlockEntity belt)
			return belt.getSpeed() != 0 && belt.getMovementFacing() == movement;
		return false;
	}

	private static int levelRandomOffset(BlockPos pos) {
		return Math.floorMod(pos.getX() * 31 + pos.getY() * 17 + pos.getZ() * 13, EAT_INTERVAL);
	}

	@Override
	protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.write(tag, registries, clientPacket);
		if (!GiantFrogBlock.isMain(getBlockState()))
			return;
		tag.putBoolean("HasSpace", hasSpace);
		tag.putLong("SpaceIndex", spaceIndex);
		if (casing != null)
			tag.putString("Casing", BuiltInRegistries.BLOCK.getKey(casing).toString());
		if (GiantFrogBlock.isFactory(getBlockState()) && hasActiveBeltTransfer()) {
			tag.put("BeltTransferItem", beltTransferItem.serializeNBT(registries));
			tag.putInt("BeltTransferAge", beltTransferAge);
			tag.putFloat("BeltTransferDuration", beltTransferDuration);
		}
	}

	@Override
	protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.read(tag, registries, clientPacket);
		if (!GiantFrogBlock.isMain(getBlockState()))
			return;
		spaceIndex = tag.contains("SpaceIndex", Tag.TAG_LONG) ? tag.getLong("SpaceIndex") : -1L;
		hasSpace = tag.getBoolean("HasSpace") && spaceIndex >= 0;
		boolean factory = GiantFrogBlock.isFactory(getBlockState());
		ResourceLocation casingId = factory && tag.contains("Casing", Tag.TAG_STRING)
			? ResourceLocation.tryParse(tag.getString("Casing")) : null;
		casing = casingId == null ? null : BuiltInRegistries.BLOCK.getOptional(casingId).orElse(null);
		frogLocationRecorded = false;
		beltTransferRoomReady = false;
		if (factory && tag.contains("BeltTransferItem", Tag.TAG_COMPOUND)) {
			beltTransferItem = TransportedItemStack.read(tag.getCompound("BeltTransferItem"), registries);
			beltTransferAge = tag.getInt("BeltTransferAge");
			previousBeltTransferAge = beltTransferAge;
			float duration = tag.getFloat("BeltTransferDuration");
			beltTransferDuration = duration > 0.0f && Float.isFinite(duration) ? duration : DEFAULT_BELT_TRANSFER_TICKS;
			if (!hasActiveBeltTransfer())
				clearBeltTransfer();
			return;
		}
		clearBeltTransfer();
	}

	private enum PendingEatPhase {
		CATCH,
		EAT
	}

	private static class PendingEat {
		private final UUID uuid;
		private final Vec3 returnPos;
		private PendingEatPhase phase = PendingEatPhase.CATCH;
		private int age;

		private PendingEat(Entity target) {
			uuid = target.getUUID();
			returnPos = target.position();
		}
	}
}
