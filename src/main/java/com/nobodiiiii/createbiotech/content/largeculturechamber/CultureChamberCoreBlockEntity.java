package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlock.JOINED;
import static net.minecraft.world.level.block.HorizontalDirectionalBlock.FACING;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicDeathHandler;
import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;
import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.foundation.block.ChamberWatch;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.items.IItemHandler;

/** The stand owns the inventory, cultivation cycle and occupant history throughout assembly and repairs. */
public final class CultureChamberCoreBlockEntity extends ChamberCoreBlockEntity implements IHaveGoggleInformation {
	static final int OPEN_TICKS = 8;
	static final int DROP_TICKS = 11;
	static final int CLOSE_TICKS = 6;
	static final int RELEASE_TICKS = 20;
	static final int SETTLE_TICKS = RELEASE_TICKS - DROP_TICKS - CLOSE_TICKS;

	private final ChamberInventory inventory = new ChamberInventory(this);
	private final GreenprintInventory greenprints = new GreenprintInventory(this);
	private final ChamberFeed feed = new ChamberFeed(this);
	private final ChamberGrowthPulse pulse = new ChamberGrowthPulse();
	final ChamberOccupants occupants = new ChamberOccupants();

	// Keep the last assembled volume during repairs, independently of the reshaped floor.
	private ChamberDimensions dimensions = ChamberDimensions.STANDARD;
	@Nullable
	private ChamberFloor floor;
	@Nullable
	private CompoundTag specimen;
	@Nullable
	private ChamberSlimeBatch slimeBatch;
	private int releaseTicks;
	// Keep saved occupant positions relative to the original packager, including pre-2.3.1 saves.
	@Nullable
	private Vec3 packingStart;
	// A sheet changed mid-drop no longer describes the body passing through the hatch.
	@Nullable
	private Boolean packingTurned;
	private boolean ruptured;
	private boolean dismantling;
	private boolean resolvingBody;
	private boolean needsBinding = true;
	private boolean needsValidation = true;
	private boolean syncGreenprint;

	private ItemStack clientGreenprint = ItemStack.EMPTY;
	private ItemStack clientPackingBox = ItemStack.EMPTY;
	private int clientBoxes;
	private int clientResidents;
	private boolean clientPackage;
	@Nullable
	private Vec3 clientOpening;
	private int animationTicks;

	public CultureChamberCoreBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.CULTURE_CHAMBER_CORE.get(), pos, state);
	}

	@Nullable
	public IItemHandler greenprints(@Nullable Direction side) {
		return !formed() || side == facing() ? greenprints : null;
	}

	ChamberInventory items() {
		return inventory;
	}

	ChamberFeed fluids() {
		return feed;
	}

	boolean formed() {
		return getBlockState().getValue(CultureChamberCoreBlock.FORMED);
	}

	Direction facing() {
		return getBlockState().getValue(FACING);
	}

	ChamberDimensions dimensions() {
		return dimensions;
	}

	public BlockPos anchor() {
		return dimensions.anchorFromCore(worldPosition, facing());
	}

	Vec3 hatchCenter() {
		return dimensions.hatchCenter(anchor(), facing());
	}

	boolean owns(BlockPos pos, BlockState state) {
		return formed() && state.getValue(FACING) == facing()
			&& dimensions.matches(anchor(), facing(), pos, state.getValue(LargeCultureChamberBlock.PART));
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (isRemoved())
			return;
		if (level instanceof ServerLevel server) {
			bindIfNeeded(server);
			if (formed())
				invalidatePorts();
		} else if (formed() && releasing())
			updateDeck();
	}

	@Override
	public void onChunkUnloaded() {
		if (clientOpening != null)
			setClientReleaseTicks(0);
		super.onChunkUnloaded();
	}

	@Override
	public void setRemoved() {
		if (level != null && level.isClientSide) {
			if (slimeBatch != null)
				ChamberSlimeRenderer.untrack(this);
			if (specimen != null && !releasing())
				LargeCultureChamberRenderer.rememberRemoved(this);
			if (releasing())
				setClientReleaseTicks(0);
		}
		super.setRemoved();
		if (formed())
			invalidatePorts();
	}

	private void invalidatePorts() {
		if (!(level instanceof ServerLevel server))
			return;
		// Assembly also changes which faces can access the stand's Greenprint slot.
		server.invalidateCapabilities(worldPosition);
		dimensions.forEachSidePort(anchor(), facing(), (port, side) -> {
			if (!server.isLoaded(port))
				return;
			server.invalidateCapabilities(port);
			if (!isRemoved() && server.getBlockState(port).is(CBBlocks.LARGE_CULTURE_CHAMBER.get()))
				CBMultiBlockLifecycle.scheduleValidation(server, port, CBBlocks.LARGE_CULTURE_CHAMBER.get());
		});
	}

	@Override
	protected boolean shouldCheckChange(BlockPos pos, BlockState state) {
		// Formed parts report removal synchronously. Pipe and funnel updates cannot change the shell.
		return !formed();
	}

	@Override
	protected BoundingBox watchBounds() {
		if (formed() && !needsValidation) {
			BlockPos anchor = anchor();
			return BoundingBox.fromCorners(dimensions.position(anchor, facing(), 0),
				dimensions.position(anchor, facing(), dimensions.volume() - 1));
		}
		int radius = ChamberDimensions.MAX - 1;
		Direction facing = getBlockState().getValue(FACING);
		return BoundingBox.fromCorners(worldPosition.relative(facing.getClockWise(), radius - 1),
			worldPosition.relative(facing.getCounterClockWise(), radius - 1).relative(facing.getOpposite(), radius).above(radius));
	}

	@Override
	protected boolean checkStructure(ServerLevel level) {
		if (dismantling || level.isDebug() || level.restoringBlockSnapshots || level.captureBlockSnapshots
			|| floor != null && !floor.loaded(level))
			return false;
		if (formed()) {
			if (needsValidation)
				validateShell(level);
			return formed();
		}
		BlockState state = getBlockState();
		Direction facing = state.getValue(FACING);
		// Glass walls may enclose a smaller chamber than the largest available floor.
		if (ChamberAssembly.tryForm(level, this, floor))
			return true;
		if (isRemoved())
			return false;
		ChamberFloor next = ChamberFloor.largest(level, worldPosition, facing, floor);
		boolean changed = !Objects.equals(next, floor);
		if (changed && floor != null)
			floor.release(level, next);
		if (next != null)
			next.apply(level, floor);
		if (changed) {
			floor = next;
			setChanged();
		}
		boolean joined = next != null;
		if (state.getValue(JOINED) != joined)
			level.setBlock(worldPosition, state.setValue(JOINED, joined), Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE);
		return false;
	}

	// Validate restored structures once the full footprint is available, never during placement.
	private void validateShell(ServerLevel server) {
		Direction facing = facing();
		ChamberDimensions mirror = dimensions.mirrored();
		if (!mirror.equals(dimensions)) {
			// A template can reflect the block states without changing the saved offsets.
			BlockPos marker = dimensions.mirrorMarker(anchor(), facing);
			BlockPos other = mirror.mirrorMarker(mirror.anchorFromCore(worldPosition, facing), facing);
			int part = dimensions.frontOffset() == 0 ? 3 : LargeCultureChamberBlock.ANCHOR_PART;
			if (server.isLoaded(other) && ChamberAssembly.belongs(server.getBlockState(other), getBlockState(), part)
				&& (!server.isLoaded(marker) || !ChamberAssembly.belongs(server.getBlockState(marker), getBlockState(), part))) {
				dimensions = mirror;
				invalidatePorts();
				notifyUpdate();
			}
		}
		if (!dimensions.loaded(server, anchor(), facing))
			return;
		needsValidation = false;
		int count = ruptured ? dimensions.layer() : dimensions.volume();
		if (!ChamberAssembly.intact(server, anchor(), getBlockState(), dimensions, count))
			dismantle(server);
		else
			// Old extension tiles have no saved port entity to refresh them if their chunk loaded after the core.
			invalidatePorts();
	}

	void assembled(ServerLevel server, ChamberDimensions size) {
		releaseFloor(server);
		dimensions = size;
		// Neighbour callbacks and direct item placement can run before the final block update.
		needsValidation = true;
		requestStructureCheck();
		needsBinding = true;
		bindIfNeeded(server);
		invalidatePorts();
		syncGreenprint = true;
		notifyUpdate();
	}

	void releaseFloor(ServerLevel level) {
		if (floor != null) {
			floor.release(level, null);
			floor = null;
			setChanged();
		}
	}

	void dismantle(ServerLevel server) {
		if (dismantling || !formed() || isRemoved())
			return;
		// Each restored shell part synchronously calls onRemove. Settle the body only once.
		dismantling = true;
		try {
			bindIfNeeded(server);
			if (slimeBatch != null)
				leaveSlimesInside();
			else if (releasing() && hasPackage())
				occupants.delayNextGrowth(server.getGameTime());
			releaseTicks = 0;
			packingStart = null;
			packingTurned = null;
			floor = ChamberAssembly.restoreShell(server, this);
			endCultivation(server);
			ruptured = false;
			// Keep the paper preview while the shell is missing. Its old dimensions no longer apply.
			feed.bind(server, null);
			invalidatePorts();
			if (!isRemoved() && server.getBlockState(worldPosition).is(CBBlocks.CULTURE_CHAMBER_CORE.get())) {
				syncGreenprint = true;
				notifyUpdate();
				requestStructureCheck();
			}
		} finally {
			dismantling = false;
		}
	}

	private void bindIfNeeded(ServerLevel server) {
		if (!needsBinding)
			return;
		needsBinding = false;
		ItemStack greenprint = inventory.greenprint();
		specimen = greenprint.isEmpty() ? null : GreenprintData.readForChamber(greenprint);
		feed.bind(server, formed() ? GreenprintModelSize.read(specimen) : null);
		if (!greenprint.isEmpty())
			syncGreenprint = true;
	}

	boolean itemsAvailable() {
		return level != null && formed() && !isRemoved() && !dismantling && level.isLoaded(anchor());
	}

	public ItemStack greenprint() {
		return level != null && level.isClientSide ? clientGreenprint : inventory.greenprint();
	}

	boolean recordCultivation() {
		ItemStack sheet = inventory.greenprint();
		GreenprintItem.recordCultivation(sheet);
		inventory.setGreenprint(sheet);
		syncGreenprint = true;
		setChanged();
		return GreenprintItem.exhausted(sheet);
	}

	@Nullable
	CompoundTag specimen() {
		return specimen;
	}

	boolean canExchangeGreenprint() {
		return level != null && !isRemoved() && !dismantling && !resolvingBody;
	}

	void exchangeGreenprint(Player player, InteractionHand hand) {
		ItemStack held = player.getItemInHand(hand);
		ItemStack previous = greenprint();
		if (!changeGreenprint(held, false, player) || player.isCreative())
			return;
		if (!held.isEmpty())
			held.shrink(1);
		if (held.isEmpty())
			player.setItemInHand(hand, previous);
		else if (!previous.isEmpty() && !player.getInventory().add(previous))
			player.drop(previous, false);
	}

	boolean changeGreenprint(ItemStack stack, boolean simulate, @Nullable Player player) {
		if (!(level instanceof ServerLevel server) || !canExchangeGreenprint())
			return false;
		CompoundTag file = stack.isEmpty() ? null : GreenprintData.readForChamber(stack);
		GreenprintModelSize size = GreenprintModelSize.read(file);
		if (!stack.isEmpty() && size == null) {
			if (player != null)
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid_target"), true);
			return false;
		}
		if (simulate)
			return true;
		if (formed()) {
			bindIfNeeded(server);
			// Settle the previous growth before replacing its snapshot. A committed package is independent.
			if (!endCultivation(server))
				return false;
			if (releasing() && hasPackage() && packingStart == null && packingTurned == null)
				packingTurned = feed.turned();
		}
		specimen = file;
		needsBinding = false;
		inventory.setGreenprint(stack);
		feed.bind(server, formed() ? size : null);
		syncGreenprint = true;
		notifyUpdate();
		return true;
	}

	boolean takeBoxes(Player player) {
		if (!itemsAvailable())
			return false;
		if (level.isClientSide)
			return clientBoxes > 0;
		ItemStack boxes = inventory.takeBoxes();
		if (boxes.isEmpty())
			return false;
		player.setItemInHand(InteractionHand.MAIN_HAND, boxes);
		level.playSound(null, anchor(), SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, .6f, 1f);
		return true;
	}

	boolean hasPackage() {
		return inventory.hasPackage();
	}

	@Nullable
	ChamberSlimeBatch slimeBatch() {
		return slimeBatch;
	}

	boolean hasPendingOccupants() {
		return slimeBatch != null || clientResidents > 0 || occupants.count() > 0;
	}

	public boolean holdsSlime(UUID id) {
		return formed() && !isRemoved() && slimeBatch != null && !slimeBatch.live() && slimeBatch.index(id) >= 0;
	}

	// The same UUID lookup works through missing walls, changed hatch positions and later repairs.
	@Nullable
	private static CultureChamberCoreBlockEntity tracking(ServerLevel server, Vec3 position, UUID id) {
		return ChamberWatch.find(server, BlockPos.containing(position), CultureChamberCoreBlockEntity.class,
			core -> core.tracks(id) && ChamberSpace.contains(core.dimensions.bounds(core.anchor(), core.facing()), position));
	}

	private boolean tracks(UUID id) {
		return id.equals(occupants.mimic) || occupants.residents.contains(id)
			|| slimeBatch != null && slimeBatch.live() && slimeBatch.index(id) >= 0;
	}

	@Nullable
	public static ChamberSlimeBatch beginMimicDeath(ServerLevel server, UUID mimic, Vec3 deathPosition) {
		var core = tracking(server, deathPosition, mimic);
		if (core == null || !mimic.equals(core.occupants.mimic) || core.slimeBatch != null)
			return null;
		core.slimeBatch = new ChamberSlimeBatch(core.worldPosition);
		return core.slimeBatch;
	}

	public static void trackSlimeSplit(Slime parent, List<Mob> children) {
		if (!(parent.level() instanceof ServerLevel server))
			return;
		var core = tracking(server, parent.position(), parent.getUUID());
		if (core != null && !parent.getUUID().equals(core.occupants.mimic)) {
			core.occupants.addChildren(children);
			core.setChanged();
		}
	}

	void fragmentsReady(ServerLevel server) {
		inventory.resetPreview();
		occupants.fragmentsReady(server, slimeBatch);
		if (!formed() || dismantling || slimeBatch.count() == 0 || ChamberSlimeOutlet.find(server, this).isEmpty())
			leaveSlimesInside();
		notifyUpdate();
	}

	private void leaveSlimesInside() {
		occupants.residents.addAll(slimeBatch.ids());
		slimeBatch = null;
	}

	public void slimeFormed(UUID fragment, Slime slime) {
		if (occupants.residents.remove(fragment)) {
			occupants.residents.add(slime.getUUID());
			setChanged();
		}
	}

	@Nullable
	Slime resident(ServerLevel server, UUID id) {
		Direction facing = facing();
		return ChamberOccupants.resident(server.getEntity(id), dimensions.bounds(anchor(), facing));
	}

	private void tickOccupants(ServerLevel server) {
		Direction facing = facing();
		int before = occupants.count();
		// Check the last removal every tick, but probe the perimeter less often.
		if (occupants.refresh(server, dimensions, anchor(), facing) && formed() && !ruptured
			&& Math.floorMod(server.getGameTime() + worldPosition.hashCode(), 5) == 0
			&& !ChamberSlimeOutlet.find(server, this).isEmpty()) {
			slimeBatch = ChamberSlimeBatch.gatherResidents(worldPosition, occupants.residents);
			occupants.residents.removeAll(slimeBatch.ids());
		}
		if (before != occupants.count()) {
			inventory.resetPreview();
			notifyUpdate();
		}
	}

	// A player can still take the last living slime while it is being drawn toward the hatch.
	private boolean liveBatchEmptied(ServerLevel server) {
		Direction facing = facing();
		AABB shell = dimensions.bounds(anchor(), facing);
		for (UUID id : slimeBatch.ids()) {
			Entity entity = server.getEntity(id);
			if (ChamberOccupants.awaitingSplit(entity, shell) || ChamberOccupants.resident(entity, shell) != null)
				return false;
		}
		return true;
	}

	boolean readyToRelease() {
		return itemsAvailable() && !hasPendingOccupants() && !ruptured && !feed.oversized() && feed.mature()
			&& !occupants.waitingToRestart(level.getGameTime()) && pulse.ready(feed.required());
	}

	@Nullable
	LivingEntity occupyingMimic() {
		// A pending death also reserves the UUID. Only a living, in-bounds world entity can be boxed.
		if (!(level instanceof ServerLevel server) || occupants.mimic == null || !itemsAvailable()
			|| releasing() || ruptured || slimeBatch != null || !occupants.residents.isEmpty())
			return null;
		Entity entity = server.getEntity(occupants.mimic);
		return entity instanceof LivingEntity living && !(living instanceof Player) && living.isAlive()
			&& living.level() == server && ChamberSpace.contains(dimensions.bounds(anchor(), facing()), living.position())
			? living : null;
	}

	private boolean startRequestedRelease(ServerLevel server) {
		if (resolvingBody || !inventory.takeRequest())
			return false;
		LivingEntity target = occupyingMimic();
		if (occupants.mimic != null && (target == null || ChamberSlimeOutlet.find(server, this).isEmpty()))
			return false;
		resolvingBody = true;
		try {
			if (!inventory.pack(target))
				return false;
			if (target != null) {
				packingStart = target.position().subtract(Vec3.atBottomCenterOf(anchor().above()))
					.yRot(facing().toYRot() * Mth.DEG_TO_RAD);
				occupants.mimic = null;
				syncGreenprint = true;
			}
			feed.reset();
			pulse.reset();
			openHatch();
			// The real box is already stored and locked. Removal must never trigger mimic death.
			if (target != null)
				target.discard();
			notifyUpdate();
			return true;
		} finally {
			resolvingBody = false;
		}
	}

	@Nullable
	Vec3 packingStart() {
		return packingStart;
	}

	ItemStack packingBox() {
		return clientPackingBox;
	}

	boolean bodyTurned() {
		return packingTurned != null ? packingTurned : feed.turned();
	}

	ItemStack boxMimic(ItemStack input) {
		CompoundTag body = GreenprintData.cultivationEntity(specimen);
		return body == null ? ItemStack.EMPTY : CapturedEntityBoxHelper.boxSnapshot(input, body, feed.maxHealth());
	}

	boolean releasing() {
		return releaseTicks > 0;
	}

	private void setClientReleaseTicks(int ticks) {
		boolean wasActive = releasing();
		releaseTicks = ticks;
		if (wasActive != releasing())
			updateDeck();
	}

	private void updateDeck() {
		if (level == null || !level.isClientSide)
			return;
		Vec3 next = formed() && releasing() ? hatchCenter() : null;
		if (Objects.equals(clientOpening, next))
			return;
		if (clientOpening != null)
			ChamberHatch.setOpen(level, clientOpening, false);
		clientOpening = next;
		if (next != null)
			ChamberHatch.setOpen(level, next, true);
	}

	boolean ruptured() {
		return ruptured;
	}

	float growthMotionTime(float partialTick) {
		return pulse.motionTime(feed.required(), feed.oversized(), ruptured, partialTick);
	}

	void onFluidAccepted(boolean restarting) {
		// The Greenprint may have changed while the chamber was waiting for its output to clear.
		if (restarting)
			pulse.primeNextCycle();
		setChanged();
	}

	void tick() {
		if (level == null || dismantling)
			return;
		if (!formed()) {
			if (level instanceof ServerLevel server && occupants.count() > 0)
				tickOccupants(server);
			return;
		}
		if (level.isClientSide) {
			animationTicks++;
			if (slimeBatch != null)
				slimeBatch.clientTick();
			else if (!hasPendingOccupants() && !occupants.waitingToRestart(level.getGameTime()))
				pulse.clientTick();
			// Hold the final covered frame until the server hands the slimes to their outlets.
			if (releasing() && (slimeBatch == null || releaseTicks > 1))
				setClientReleaseTicks(releaseTicks - 1);
			return;
		}
		if (!(level instanceof ServerLevel server))
			return;
		if (!itemsAvailable())
			return;
		bindIfNeeded(server);
		if (feed.needsRefresh() && !feed.mature()) {
			inventory.resetPreview();
			feed.bind(server, GreenprintModelSize.read(specimen));
			notifyUpdate();
		}
		// The stand can tick while far-side fragments are still loading. Do not expire or eject them yet.
		if (slimeBatch != null && !dimensions.entitiesLoaded(server, anchor(), facing()))
			return;
		if (slimeBatch != null && slimeBatch.live() && liveBatchEmptied(server)) {
			slimeBatch = null;
			releaseTicks = 0;
			if (occupants.residents.isEmpty())
				occupants.delayNextGrowth(server.getGameTime());
			notifyUpdate();
			return;
		}
		if (releasing()) {
			releaseTicks--;
			setChanged();
			if (releaseTicks == RELEASE_TICKS - DROP_TICKS)
				playAtHatch(SoundEvents.SLIME_BLOCK_FALL, .65f, .8f);
			if (!releasing()) {
				packingStart = null;
				packingTurned = null;
				if (slimeBatch != null) {
					slimeBatch.eject(server, this);
					leaveSlimesInside();
				}
				// A disconnected or partially successful discharge leaves survivors in the chamber.
				if (occupants.residents.isEmpty())
					occupants.delayNextGrowth(server.getGameTime());
				playAtHatch(SoundEvents.IRON_TRAPDOOR_CLOSE, .55f, .85f);
				sendData();
			}
			return;
		}

		if (slimeBatch != null) {
			switch (slimeBatch.tick(server, this)) {
			case WAIT -> {}
			case MOVING -> setChanged();
			case CANCEL -> {
				leaveSlimesInside();
				notifyUpdate();
			}
			case GATHER -> notifyUpdate();
			case OPEN -> {
				openHatch();
				notifyUpdate();
			}
			}
			return;
		}

		if (ruptured) {
			tickRuptured(server);
			return;
		}
		if (startRequestedRelease(server))
			return;
		if (occupants.count() > 0) {
			tickOccupants(server);
			return;
		}
		if (occupants.waitingToRestart(server.getGameTime()))
			return;
		if (feed.finishIfReady(server.getGameTime()))
			notifyUpdate();
		switch (pulse.tick(feed.visibleGrowth(server.getGameTime()), feed.required())) {
		case ADVANCED -> setChanged();
		case STARTED, SETTLED, READY -> notifyUpdate();
		case EXPANDING -> {
			float volume = ChamberGrowthPulse.volume(feed.consumed(), feed.required());
			Vec3 center = hatchCenter();
			level.playSound(null, center.x, center.y + 1.5, center.z, SoundEvents.SLIME_SQUISH_SMALL,
				SoundSource.BLOCKS, volume, 1.05f);
			setChanged();
		}
		case NONE -> {}
		}
		if (feed.oversized()) {
			if (!feed.mature() || !pulse.readyToBurst(feed.required())
				|| !ChamberAssembly.canChangeShell(server, anchor(), getBlockState(), dimensions))
				return;
			if (!CBConfigs.SERVER.largeCultureChamber.allowBurstDamage.get()) {
				if (endCultivation(server))
					notifyUpdate();
				return;
			}
			// Mark the floor first: every upper part synchronously calls onRemove during the break.
			beginBurst();
			ChamberAssembly.burst(server, anchor(), getBlockState(), dimensions);
			notifyUpdate();
		}
	}

	void beginBurst() {
		ruptured = true;
		inventory.resetPreview();
		pulse.beginExtension();
	}

	private void openHatch() {
		releaseTicks = RELEASE_TICKS;
		playAtHatch(SoundEvents.IRON_TRAPDOOR_OPEN, .55f, .8f);
	}

	private void playAtHatch(SoundEvent sound, float volume, float pitch) {
		Vec3 center = hatchCenter();
		level.playSound(null, center.x, center.y + .5, center.z, sound, SoundSource.BLOCKS, volume, pitch);
	}

	private void tickRuptured(ServerLevel server) {
		if (feed.consumed() == 0) {
			if (ChamberAssembly.canChangeShell(server, anchor(), getBlockState(), dimensions))
				dismantle(server);
			return;
		}
		// The floor owns the finished body until the world accepts it. Never offer it to a funnel.
		if (!feed.mature())
			return;
		ChamberGrowthPulse.Event event = pulse.tickExtension();
		if (event != ChamberGrowthPulse.Event.NONE)
			setChanged();
		boolean retry = Math.floorMod(server.getGameTime() + anchor().hashCode(), 20) == 0;
		if (event == ChamberGrowthPulse.Event.ADVANCED || (event == ChamberGrowthPulse.Event.NONE && !retry))
			return;
		if (endCultivation(server))
			notifyUpdate();
	}

	@Nullable
	LivingEntity prepareBody(Level world) {
		LivingEntity body = feed.createBody(world);
		if (body == null)
			return null;
		Direction facing = facing();
		float yaw = (feed.turned() ? facing.getCounterClockWise() : facing).toYRot();
		Vec3 center = hatchCenter();
		body.moveTo(center.x, center.y + 1, center.z, yaw, 0);
		body.setYBodyRot(yaw);
		body.setYHeadRot(yaw);
		body.yBodyRotO = body.yHeadRotO = yaw;
		body.setHealth(body.getMaxHealth());
		if (body instanceof Mob mob && CapturedEntityBoxHelper.isAiDisabledByMod(mob)) {
			mob.setNoAi(false);
			CapturedEntityBoxHelper.unmarkAiDisabledByMod(mob);
		}
		return body;
	}

	/** Dismantling, changing the Greenprint and finishing a burst all settle the same unboxed body. */
	private boolean endCultivation(ServerLevel server) {
		// Spawning an entity can synchronously trigger another inventory or block callback.
		if (resolvingBody)
			return false;
		if (feed.consumed() > 0 && feed.required() > 0 && !hasPackage() && !releasing()) {
			resolvingBody = true;
			try {
				LivingEntity body = prepareBody(server);
				if (body == null)
					return false;
				if (feed.mature()) {
					if (!server.addFreshEntity(body))
						return false;
					occupants.mimic = body.getUUID();
				} else {
					shatterGrowingBody(server, body);
				}
			} finally {
				resolvingBody = false;
			}
		}
		inventory.resetPreview();
		feed.reset();
		pulse.reset();
		return true;
	}

	private void shatterGrowingBody(ServerLevel server, LivingEntity body) {
		float progress = growth(0);
		float motion = growthMotionTime(0);
		// A pipe can deliver the first fluid before the first visible growth pulse.
		if (progress <= 0)
			progress = (float) feed.visibleGrowth(server.getGameTime()) / feed.required();
		GreenprintModelSize size = GreenprintModelSize.read(specimen);
		if (size == null)
			return;
		Direction facing = facing();
		boolean alongZ = facing.getAxis() == Direction.Axis.Z;
		double width = Math.min((feed.turned() ? size.depth() : size.width()) * progress, 2 * ChamberSpace.wall(dimensions.width(), 0));
		double depth = Math.min((feed.turned() ? size.width() : size.depth()) * progress, 2 * ChamberSpace.wall(dimensions.depth(), 0));
		double height = Math.min(size.height() * progress, ChamberSpace.maxHeight(dimensions));
		AABB fallback = AABB.ofSize(body.position().add(0, height / 2, 0),
			alongZ ? width : depth, height, alongZ ? depth : width);
		// Resolve the owner by UUID when the geometry arrives, even across a shell replacement.
		occupants.mimic = body.getUUID();
		SlimeMimicDeathHandler.chamberDeath(server, body, worldPosition, fallback, progress, motion);
	}

	float animationTime(float partialTick) {
		return (animationTicks & 63) + partialTick;
	}

	float growth(float partialTick) {
		return releasing() && slimeBatch == null ? 1 : pulse.growth(feed.required(), partialTick);
	}

	float releaseTime(float partialTick) {
		return releasing() ? RELEASE_TICKS - releaseTicks + partialTick : 0;
	}

	@Override
	protected void collectImplicitComponents(DataComponentMap.Builder components) {
		super.collectImplicitComponents(components);
		components.set(DataComponents.CONTAINER, null);
	}

	// In 1.21.1 both Ctrl-pick and saveToItem pass a separate snapshot of the machine's NBT here.
	@Override
	@SuppressWarnings("deprecation")
	public void removeComponentsFromTag(CompoundTag tag) {
		tag.getAllKeys().clear();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (floor != null) {
			CompoundTag tiles = new CompoundTag();
			floor.size().write(tiles);
			tag.put("Floor", tiles);
		}
		dimensions.write(tag);
		writeGrowth(tag, false);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		dimensions = ChamberDimensions.read(tag);
		floor = !formed() && tag.contains("Floor")
			? new ChamberFloor(worldPosition, facing(), ChamberDimensions.read(tag.getCompound("Floor"))) : null;
		inventory.resetPreview();
		needsBinding = true;
		needsValidation = true;
		specimen = null;
		feed.load(tag);
		occupants.read(tag);
		slimeBatch = ChamberSlimeBatch.read(worldPosition, tag);
		pulse.read(tag, feed.consumed(), false);
		ruptured = tag.getBoolean("Ruptured");
		releaseTicks = Mth.clamp(tag.getInt("ReleaseTicks"), 0, RELEASE_TICKS);
		packingStart = readPackingStart(tag);
		packingTurned = readPackingTurned(tag);
		// Contraptions may restore NBT onto an already placed controller in a watched chunk.
		syncGreenprint = true;
	}

	private void writeGrowth(CompoundTag tag, boolean client) {
		feed.save(tag);
		pulse.write(tag);
		occupants.write(tag, client);
		if (slimeBatch != null)
			slimeBatch.write(tag);
		tag.putBoolean("Ruptured", ruptured);
		tag.putInt("ReleaseTicks", releaseTicks);
		if (packingTurned != null)
			tag.putBoolean("PackingTurned", packingTurned);
		if (packingStart != null) {
			tag.putDouble("PackingX", packingStart.x);
			tag.putDouble("PackingY", packingStart.y);
			tag.putDouble("PackingZ", packingStart.z);
		}
	}

	@Nullable
	private static Boolean readPackingTurned(CompoundTag tag) {
		return tag.contains("PackingTurned") && tag.getInt("ReleaseTicks") > 0 ? tag.getBoolean("PackingTurned") : null;
	}

	@Nullable
	private static Vec3 readPackingStart(CompoundTag tag) {
		return tag.contains("PackingX") && tag.getInt("ReleaseTicks") > 0
			? new Vec3(tag.getDouble("PackingX"), tag.getDouble("PackingY"), tag.getDouble("PackingZ")) : null;
	}

	private CompoundTag writeProgress(CompoundTag tag) {
		dimensions.write(tag);
		writeGrowth(tag, true);
		feed.writeClient(tag);
		tag.putInt("BoxCount", inventory.getStackInSlot(ChamberInventory.INPUT).getCount());
		tag.putInt("ResidentSlimeCount", occupants.residents.size());
		tag.putBoolean("Packaged", hasPackage());
		return tag;
	}

	@Override
	public CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider registries) {
		// A chunk can request its first snapshot before the core's first tick or onLoad.
		if (needsBinding && level instanceof ServerLevel server)
			bindIfNeeded(server);
		tag.put("Greenprint", greenprint().saveOptional(registries));
		if (packingStart != null || packingTurned != null)
			tag.put("PackingBox", inventory.packedBox().saveOptional(registries));
		if (specimen != null)
			tag.put("Specimen", specimen);
		return writeProgress(tag);
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		// Chunk loads always get writeClient. Routine progress must not resend an entire surgical assembly.
		if (syncGreenprint) {
			syncGreenprint = false;
			return super.getUpdatePacket();
		}
		return ClientboundBlockEntityDataPacket.create(this, (be, registries) -> writeProgress(new CompoundTag()));
	}

	@Override
	public void readClient(CompoundTag tag, HolderLookup.Provider registries) {
		dimensions = ChamberDimensions.read(tag);
		packingStart = readPackingStart(tag);
		packingTurned = readPackingTurned(tag);
		if (packingStart == null && packingTurned == null)
			clientPackingBox = ItemStack.EMPTY;
		else if (tag.contains("PackingBox"))
			clientPackingBox = ItemStack.parseOptional(registries, tag.getCompound("PackingBox"));
		if (tag.contains("Greenprint")) {
			clientGreenprint = ItemStack.parseOptional(registries, tag.getCompound("Greenprint"));
			specimen = tag.contains("Specimen") ? tag.getCompound("Specimen") : null;
		}
		feed.readClient(tag);
		occupants.read(tag);
		if (slimeBatch != null)
			ChamberSlimeRenderer.untrack(this);
		slimeBatch = ChamberSlimeBatch.read(worldPosition, tag);
		if (slimeBatch != null && slimeBatch.live())
			ChamberSlimeRenderer.track(this);
		boolean wasRuptured = ruptured;
		ruptured = tag.getBoolean("Ruptured");
		pulse.read(tag, feed.consumed(), !tag.contains("Greenprint") && wasRuptured == ruptured);
		releaseTicks = tag.getInt("ReleaseTicks");
		updateDeck();
		clientBoxes = tag.getInt("BoxCount");
		clientResidents = tag.getInt("ResidentSlimeCount");
		clientPackage = tag.getBoolean("Packaged");
	}

	@Nullable
	MutableComponent greenprintSizeHint() {
		if (greenprint().isEmpty())
			return null;
		if (!formed() || ruptured)
			return ChamberSpace.safeSizeHint(GreenprintModelSize.read(specimen));
		String key = "create_biotech.large_culture_chamber.goggles.";
		if (feed.exhausted() || feed.restricted())
			return Component.translatable(key + (feed.exhausted() ? "exhausted" : "restricted")).withStyle(ChatFormatting.RED);
		if (!feed.tooLarge() && !feed.oversized())
			return null;
		String warning = feed.tooLarge() ? "too_large"
			: CBConfigs.SERVER.largeCultureChamber.allowBurstDamage.get() ? "oversized" : "release_inside";
		return Component.translatable(key + warning).withStyle(ChatFormatting.RED);
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		MutableComponent hint = greenprintSizeHint();
		if (!formed()) {
			if (hint == null)
				return false;
			tooltip.add(CBBlocks.CULTURE_CHAMBER_CORE.get().getName().withStyle(ChatFormatting.GRAY));
			tooltip.add(hint);
			return true;
		}
		String key = "create_biotech.large_culture_chamber.goggles.";
		tooltip.add(CBBlocks.LARGE_CULTURE_CHAMBER.get().getName().withStyle(ChatFormatting.GRAY));
		tooltip.add(Component.translatable(key + "boxes", clientBoxes).withStyle(ChatFormatting.GOLD));
		if (hint != null)
			tooltip.add(hint);
		if (occupants.mimic != null) {
			tooltip.add(Component.translatable(key + (clientBoxes > 0 ? "waiting_mimic" : "waiting_mimic_box"))
				.withStyle(ChatFormatting.YELLOW));
		} else if (slimeBatch != null) {
			tooltip.add(Component.translatable(key + "slimes", slimeBatch.count()).withStyle(ChatFormatting.GREEN));
		} else if (clientResidents > 0) {
			tooltip.add(Component.translatable(key + "waiting_slimes", clientResidents).withStyle(ChatFormatting.YELLOW));
		} else if (!clientPackage && level != null && occupants.waitingToRestart(level.getGameTime())) {
			tooltip.add(Component.translatable(key + "restarting").withStyle(ChatFormatting.GRAY));
		} else if (clientPackage) {
			tooltip.add(Component.translatable(key + (releasing() ? "packing" : "packed")).withStyle(ChatFormatting.GREEN));
		} else if (ruptured) {
			tooltip.add(Component.translatable(key + (feed.consumed() > 0 ? "emerging" : "repair")).withStyle(ChatFormatting.RED));
		} else if (feed.tooLarge() || feed.restricted() || feed.exhausted()) {
			return true;
		} else if (feed.required() <= 0) {
			tooltip.add(Component.translatable(key + "greenprint").withStyle(ChatFormatting.YELLOW));
		} else if (readyToRelease()) {
			tooltip.add(Component.translatable(key + (clientBoxes > 0 ? "ready" : "missing_box"))
				.withStyle(clientBoxes > 0 ? ChatFormatting.GREEN : ChatFormatting.YELLOW));
		} else if (feed.mature()) {
			tooltip.add(Component.translatable(key + "settling").withStyle(ChatFormatting.AQUA));
		} else {
			tooltip.add(Component.translatable(key + "growth", feed.consumed(), feed.required()).withStyle(ChatFormatting.AQUA));
		}
		return true;
	}
}
