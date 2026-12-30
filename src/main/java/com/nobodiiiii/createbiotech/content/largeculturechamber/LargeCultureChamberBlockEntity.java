package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;
import com.nobodiiiii.createbiotech.foundation.block.CBMultiBlockLifecycle;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponentMap;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.ItemContainerContents;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.items.IItemHandler;

public final class LargeCultureChamberBlockEntity extends SyncedBlockEntity implements IHaveGoggleInformation {
	static final int OPEN_TICKS = 8;
	static final int DROP_TICKS = 11;
	static final int CLOSE_TICKS = 6;
	static final int RELEASE_TICKS = 20;
	static final int SETTLE_TICKS = RELEASE_TICKS - DROP_TICKS - CLOSE_TICKS;
	static final ModelProperty<Boolean> HATCH_ACTIVE = new ModelProperty<>();
	private static final ModelData ACTIVE_DECK = ModelData.builder().with(HATCH_ACTIVE, true).build();

	@Nullable
	private final ChamberInventory inventory;
	@Nullable
	private final ChamberFeed feed;
	@Nullable
	private final ChamberGrowthPulse pulse;
	// The chamber keeps its only persistent inventory on the front core. The controller
	// uses a working copy while both chunks are available and writes back on each item change.
	@Nullable
	private LargeCultureChamberBlockEntity itemCore;
	private ItemStack greenprint = ItemStack.EMPTY;
	// Resolve once on insertion or core attachment. Never store a second copy of the specimen.
	@Nullable
	private CompoundTag specimen;
	private int releaseTicks;
	private boolean ruptured;
	private boolean syncGreenprint;
	private ChamberDimensions dimensions = ChamberDimensions.STANDARD;

	private int clientBoxes;
	private boolean clientPackage;
	private int animationTicks;

	public LargeCultureChamberBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.LARGE_CULTURE_CHAMBER.get(), pos, state);
		boolean anchor = state.getValue(LargeCultureChamberBlock.PART) == LargeCultureChamberBlock.ANCHOR_PART;
		inventory = anchor ? new ChamberInventory(this) : null;
		feed = anchor ? new ChamberFeed(this) : null;
		pulse = anchor ? new ChamberGrowthPulse() : null;
	}

	// Port blocks have no inventory or tank of their own. Both capabilities must be discoverable
	// before a pipe or funnel is placed, so the visual state never gates access.
	@Nullable
	private LargeCultureChamberBlockEntity connectedController(@Nullable Direction side) {
		if (level == null || isRemoved())
			return null;
		Direction outward = ChamberPort.outward(getBlockState());
		if (outward == null || side != null && side != outward)
			return null;
		return LargeCultureChamberBlock.controller(level, worldPosition, getBlockState());
	}

	@Nullable
	public IItemHandler items(@Nullable Direction side) {
		if (side == Direction.DOWN && inventory != null && !isRemoved())
			return inventory;
		var connected = connectedController(side);
		return connected == null ? null : connected.inventory;
	}

	@Nullable
	public IFluidHandler fluids(@Nullable Direction side) {
		var connected = connectedController(side);
		return connected == null ? null : connected.feed;
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level == null || getBlockState().getValue(LargeCultureChamberBlock.PART) == ChamberAssembly.FRONT)
			return;
		CBMultiBlockLifecycle.scheduleValidation(level, worldPosition, getBlockState().getBlock());
		if (feed == null)
			return;
		if (level instanceof ServerLevel server && !itemsAvailable())
			findCore(server);
		invalidatePorts();
	}

	@Override
	public void setRemoved() {
		super.setRemoved();
		if (inventory != null)
			invalidatePorts();
	}

	ChamberDimensions dimensions() {
		return dimensions;
	}

	void setDimensions(ChamberDimensions dimensions) {
		this.dimensions = dimensions;
		itemCore = null;
		invalidatePorts();
		notifyUpdate();
	}

	private void invalidatePorts() {
		if (level == null)
			return;
		Direction front = getBlockState().getValue(LargeCultureChamberBlock.FACING);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (side == front)
				continue;
			BlockPos port = dimensions.port(worldPosition, front, side);
			if (level.isLoaded(port)) {
				level.invalidateCapabilities(port);
				if (!isRemoved() && level.getBlockState(port).is(getBlockState().getBlock()))
					CBMultiBlockLifecycle.scheduleValidation(level, port, getBlockState().getBlock());
			}
		}
	}

	public ItemStack greenprint() {
		return greenprint;
	}

	@Nullable
	CompoundTag specimen() {
		return specimen;
	}

	boolean canExchangeGreenprint() {
		return itemsAvailable() && !releasing() && !(ruptured && feed.mature());
	}

	void exchangeGreenprint(Player player, InteractionHand hand) {
		if (!(level instanceof ServerLevel server) || !canExchangeGreenprint())
			return;
		ItemStack held = player.getItemInHand(hand);
		CompoundTag file = held.isEmpty() ? null : GreenprintData.readForChamber(held);
		GreenprintModelSize size = GreenprintModelSize.read(file);
		if (!held.isEmpty() && size == null) {
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.invalid_target"), true);
			return;
		}
		if (size != null && ChamberSpace.tooLarge(size, dimensions)) {
			player.displayClientMessage(Component.translatable("create_biotech.large_culture_chamber.goggles.too_large")
				.withStyle(ChatFormatting.RED), true);
			return;
		}
		specimen = file;
		ItemStack previous = greenprint;
		greenprint = held.copyWithCount(1);
		if (!player.isCreative()) {
			if (!held.isEmpty())
				held.shrink(1);
			if (held.isEmpty())
				player.setItemInHand(hand, previous);
			else if (!previous.isEmpty() && !player.getInventory().add(previous))
				player.drop(previous, false);
		}

		inventory.resetPreview();
		feed.reset();
		pulse.reset();
		feed.bind(server, size);
		syncGreenprint = true;
		itemsChanged();
		level.playSound(null, worldPosition, SoundEvents.BOOK_PAGE_TURN, SoundSource.BLOCKS, 0.7f, 1f);
	}

	void insertBoxes(Player player, ItemStack stack) {
		if (inventory == null || !(level instanceof ServerLevel))
			return;
		int inserted = stack.getCount() - inventory.insertItem(ChamberInventory.INPUT, stack, false).getCount();
		if (inserted <= 0)
			return;
		if (!player.isCreative())
			stack.shrink(inserted);
		level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, .6f, 1f);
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
		itemsChanged();
		level.playSound(null, worldPosition, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, .6f, 1f);
		return true;
	}

	boolean hasPackage() {
		return inventory != null && inventory.hasPackage();
	}

	boolean readyToRelease() {
		return feed != null && !ruptured && !feed.oversized() && feed.mature() && pulse.ready(feed.required());
	}

	ItemStack boxMimic(ItemStack input) {
		CompoundTag body = GreenprintData.cultivationEntity(specimen);
		return body == null ? ItemStack.EMPTY : CapturedEntityBoxHelper.boxSnapshot(input, body, feed.maxHealth());
	}

	boolean releasing() {
		return releaseTicks > 0;
	}

	@Override
	public ModelData getModelData() {
		return releasing() ? ACTIVE_DECK : ModelData.EMPTY;
	}

	private void setClientReleaseTicks(int ticks) {
		boolean wasActive = releasing();
		releaseTicks = ticks;
		// Rebuild the section only when the moving panels take over or hand back the deck.
		if (wasActive == releasing() || level == null || !level.isClientSide)
			return;
		requestModelDataUpdate();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS | Block.UPDATE_IMMEDIATE);
	}

	boolean ruptured() {
		return ruptured;
	}

	float growthMotionTime(float partialTick) {
		return pulse.motionTime(feed.required(), feed.oversized(), ruptured, partialTick);
	}

	void tick() {
		if (inventory == null || level == null)
			return;
		if (level.isClientSide) {
			animationTicks++;
			pulse.clientTick();
			if (releasing())
				setClientReleaseTicks(releaseTicks - 1);
			return;
		}
		if (!(level instanceof ServerLevel server))
			return;
		if (!itemsAvailable() && !findCore(server))
			return;
		if (releasing()) {
			releaseTicks--;
			setChanged();
			if (releaseTicks == RELEASE_TICKS - DROP_TICKS)
				level.playSound(null, worldPosition, SoundEvents.SLIME_BLOCK_FALL, SoundSource.BLOCKS, .65f, .8f);
			if (!releasing()) {
				level.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, .55f, .85f);
				sendData();
			}
			return;
		}

		if (ruptured) {
			tickRuptured(server);
			return;
		}
		switch (pulse.tick(feed.consumed(), feed.required())) {
		case ADVANCED -> setChanged();
		case STARTED, SETTLED, READY -> notifyUpdate();
		case EXPANDING -> {
			float progress = (float) feed.consumed() / feed.required();
			float volume = Mth.clampedLerp(.18f, .6f, progress);
			level.playSound(null, worldPosition.above(), SoundEvents.SLIME_SQUISH_SMALL, SoundSource.BLOCKS, volume, 1.05f);
			setChanged();
		}
		case NONE -> {}
		}
		if (feed.oversized()) {
			if (!feed.mature() || !pulse.readyToBurst(feed.required())
				|| !ChamberAssembly.canChangeShell(server, worldPosition, getBlockState(), dimensions))
				return;
			// Mark the floor first: every upper part synchronously calls onRemove during the break.
			ruptured = true;
			inventory.resetPreview();
			ChamberAssembly.burst(server, worldPosition, getBlockState(), dimensions);
			pulse.beginExtension();
			notifyUpdate();
			return;
		}
		if (inventory.beginRequestedRelease()) {
			feed.reset();
			pulse.reset();
			releaseTicks = RELEASE_TICKS;
			level.playSound(null, worldPosition, SoundEvents.IRON_TRAPDOOR_OPEN, SoundSource.BLOCKS, .55f, .8f);
			itemsChanged();
		}
	}

	private void tickRuptured(ServerLevel server) {
		if (feed.consumed() == 0) {
			// Return the surviving floor to the core so the shell can be rebuilt.
			BlockState base = getBlockState();
			if (ChamberAssembly.canChangeShell(server, worldPosition, base, dimensions))
				ChamberAssembly.restore(server, worldPosition, base);
			return;
		}
		// The floor owns the finished body until the world accepts it. Never offer it to a funnel.
		if (!feed.mature())
			return;
		ChamberGrowthPulse.Event event = pulse.tickExtension();
		if (event != ChamberGrowthPulse.Event.NONE)
			setChanged();
		boolean retry = Math.floorMod(server.getGameTime() + worldPosition.hashCode(), 20) == 0;
		if (event == ChamberGrowthPulse.Event.ADVANCED || (event == ChamberGrowthPulse.Event.NONE && !retry))
			return;
		LivingEntity body = feed.createBody(server);
		if (body == null)
			return;
		Direction facing = getBlockState().getValue(LargeCultureChamberBlock.FACING);
		float yaw = facing.toYRot();
		var center = dimensions.bounds(worldPosition, facing).getCenter();
		body.moveTo(center.x, worldPosition.getY() + 1, center.z, yaw, 0);
		body.setYBodyRot(yaw);
		body.setYHeadRot(yaw);
		body.yBodyRotO = body.yHeadRotO = yaw;
		body.setHealth(body.getMaxHealth());
		if (body instanceof Mob mob && CapturedEntityBoxHelper.isAiDisabledByMod(mob)) {
			mob.setNoAi(false);
			CapturedEntityBoxHelper.unmarkAiDisabledByMod(mob);
		}
		if (!server.addFreshEntity(body))
			return;
		feed.reset();
		pulse.reset();
		notifyUpdate();
	}

	float animationTime(float partialTick) {
		return (animationTicks & 63) + partialTick;
	}

	float growth(float partialTick) {
		return releasing() ? 1 : pulse.growth(feed.required(), partialTick);
	}

	float releaseTime(float partialTick) {
		return releasing() ? RELEASE_TICKS - releaseTicks + partialTick : 0;
	}

	boolean itemsAvailable() {
		return inventory != null && level != null && !isRemoved()
			&& (level.isClientSide || itemCore != null && !itemCore.isRemoved());
	}

	void itemsChanged() {
		if (itemCore != null) {
			DataComponentMap.Builder builder = DataComponentMap.builder().addAll(itemCore.components());
			ItemContainerContents contents = inventory.coreContents();
			builder.set(DataComponents.CONTAINER, contents.equals(ItemContainerContents.EMPTY) ? null : contents);
			itemCore.setComponents(builder.build());
			itemCore.setChanged();
		}
		notifyUpdate();
	}

	// The core may load later than the hatch or return while the hatch stays loaded.
	private boolean findCore(ServerLevel server) {
		BlockState state = getBlockState();
		BlockPos pos = dimensions.coreFromAnchor(worldPosition, state.getValue(LargeCultureChamberBlock.FACING));
		if (!server.isLoaded(pos) || !ChamberAssembly.belongs(server.getBlockState(pos), state, ChamberAssembly.FRONT)
			|| !(server.getBlockEntity(pos) instanceof LargeCultureChamberBlockEntity front))
			return false;
		attachCore(server, front);
		return true;
	}

	void attachCore(ServerLevel server, LargeCultureChamberBlockEntity front) {
		itemCore = front;
		ItemContainerContents contents = front.components().getOrDefault(DataComponents.CONTAINER, ItemContainerContents.EMPTY);
		greenprint = inventory.restoreContents(contents);
		if (!hasPackage())
			releaseTicks = 0;
		specimen = greenprint.isEmpty() ? null : GreenprintData.readForChamber(greenprint);
		feed.bind(server, GreenprintModelSize.read(specimen));
		syncGreenprint = true;
		notifyUpdate();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (inventory == null)
			return;
		dimensions.write(tag);
		writeGrowth(tag);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		if (inventory == null)
			return;
		dimensions = ChamberDimensions.read(tag);
		itemCore = null;
		greenprint = inventory.restoreContents(ItemContainerContents.EMPTY);
		specimen = null;
		feed.load(tag);
		pulse.read(tag, feed.consumed(), false);
		ruptured = tag.getBoolean("Ruptured");
		releaseTicks = Mth.clamp(tag.getInt("ReleaseTicks"), 0, RELEASE_TICKS);
		// Contraptions may restore NBT onto an already placed controller in a watched chunk.
		syncGreenprint = true;
	}

	private void writeGrowth(CompoundTag tag) {
		feed.save(tag);
		pulse.write(tag);
		tag.putBoolean("Ruptured", ruptured);
		tag.putInt("ReleaseTicks", releaseTicks);
	}

	private CompoundTag writeProgress(CompoundTag tag) {
		if (inventory == null)
			return tag;
		dimensions.write(tag);
		writeGrowth(tag);
		tag.putLong("Required", feed.required());
		tag.putBoolean("Oversized", feed.oversized());
		tag.putBoolean("TooLarge", feed.tooLarge());
		tag.putInt("BoxCount", inventory.getStackInSlot(ChamberInventory.INPUT).getCount());
		tag.putBoolean("Packaged", hasPackage());
		return tag;
	}

	@Override
	public CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider registries) {
		if (inventory != null)
			tag.put("Greenprint", greenprint.saveOptional(registries));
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
		if (feed == null)
			return;
		dimensions = ChamberDimensions.read(tag);
		if (tag.contains("Greenprint")) {
			greenprint = ItemStack.parseOptional(registries, tag.getCompound("Greenprint"));
			specimen = tag.contains("Specimen") ? tag.getCompound("Specimen") : null;
		}
		feed.readClient(tag);
		boolean wasRuptured = ruptured;
		ruptured = tag.getBoolean("Ruptured");
		pulse.read(tag, feed.consumed(), !tag.contains("Greenprint") && wasRuptured == ruptured);
		setClientReleaseTicks(tag.getInt("ReleaseTicks"));
		clientBoxes = tag.getInt("BoxCount");
		clientPackage = tag.getBoolean("Packaged");
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean sneaking) {
		if (feed == null)
			return false;
		String key = "create_biotech.large_culture_chamber.goggles.";
		tooltip.add(getBlockState().getBlock().getName().withStyle(ChatFormatting.GRAY));
		tooltip.add(Component.translatable(key + "boxes", clientBoxes).withStyle(ChatFormatting.GOLD));
		if (clientPackage) {
			tooltip.add(Component.translatable(key + (releasing() ? "packing" : "packed")).withStyle(ChatFormatting.GREEN));
		} else if (ruptured) {
			tooltip.add(Component.translatable(key + (feed.consumed() > 0 ? "emerging" : "repair")).withStyle(ChatFormatting.RED));
		} else if (feed.tooLarge()) {
			tooltip.add(Component.translatable(key + "too_large").withStyle(ChatFormatting.RED));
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
		if (feed.oversized() && !ruptured && !clientPackage)
			tooltip.add(Component.translatable(key + "oversized").withStyle(ChatFormatting.RED));
		return true;
	}
}
