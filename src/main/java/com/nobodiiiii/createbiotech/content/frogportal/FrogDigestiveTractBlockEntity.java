package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.List;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.simibubi.create.content.kinetics.belt.behaviour.DirectBeltInputBehaviour;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.foundation.blockEntity.SmartBlockEntity;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;

/**
 * Persistent room and mouth/tail binding for the {@link FrogDigestiveTractBlock}. Generated rooms
 * set both explicitly; old or repaired rooms can infer them from the deterministic room-grid
 * position.
 */
public class FrogDigestiveTractBlockEntity extends SmartBlockEntity {

	private long spaceIndex = -1L;
	private FrogStomachSpace.PortalType portalType;
	private boolean beltOutputConnected;

	public FrogDigestiveTractBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.FROG_DIGESTIVE_TRACT.get(), pos, state);
	}

	@Override
	public void addBehaviours(List<BlockEntityBehaviour> behaviours) {
		behaviours.add(new DirectBeltInputBehaviour(this)
			.onlyInsertWhen(side -> side == FrogPortalBeltTransfer.STOMACH_MOVEMENT)
			.setInsertionHandler(this::insertIntoTailOutput));
	}

	@Override
	public <T extends BlockEntityBehaviour> T getBehaviour(BehaviourType<T> type) {
		if (type == DirectBeltInputBehaviour.TYPE) {
			// Create chooses whether to eject based on the presence of the behaviour, before asking to insert.
			if (level instanceof ServerLevel server)
				resolveTailOutput(server);
			if (!beltOutputConnected)
				return null;
		}
		return super.getBehaviour(type);
	}

	private ItemStack insertIntoTailOutput(TransportedItemStack item, Direction side, boolean simulate) {
		if (!(level instanceof ServerLevel server) || side != FrogPortalBeltTransfer.STOMACH_MOVEMENT)
			return item.stack;
		FrogPortalBeltTransfer.BeltOutput output = resolveTailOutput(server);
		return output == null ? item.stack : output.insert(item, simulate);
	}

	@Nullable
	private FrogPortalBeltTransfer.BeltOutput resolveTailOutput(ServerLevel server) {
		FrogPortalBeltTransfer.BeltOutput output = server.dimension().equals(FrogStomachDimensions.FROG_STOMACH)
			&& getPortalType() == FrogStomachSpace.PortalType.TAIL
			? FrogPortalBeltTransfer.getTailOutput(server, getSpaceIndex()) : null;
		boolean connected = output != null;
		if (beltOutputConnected != connected) {
			beltOutputConnected = connected;
			sendData();
		}
		return output;
	}

	public void setSpaceIndex(long index) {
		spaceIndex = index;
		setChanged();
	}

	public void setBinding(long index, FrogStomachSpace.PortalType type) {
		spaceIndex = index;
		portalType = type;
		setChanged();
	}

	boolean hasSavedBinding(long index) {
		return spaceIndex == index;
	}

	long savedSpaceIndex() {
		return spaceIndex;
	}

	public long getSpaceIndex() {
		if (spaceIndex >= 0)
			return spaceIndex;
		long inferred = FrogStomachSpace.spaceIndexFromDigestiveTractPos(worldPosition);
		if (inferred >= 0)
			setSpaceIndex(inferred);
		return spaceIndex;
	}

	public FrogStomachSpace.PortalType getPortalType() {
		if (portalType != null)
			return portalType;
		long index = getSpaceIndex();
		if (index >= 0) {
			portalType = FrogStomachSpace.portalTypeFromDigestiveTractPos(index, worldPosition);
			if (portalType != null)
				setChanged();
		}
		return portalType;
	}

	@Override
	protected void write(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.write(tag, registries, clientPacket);
		tag.putLong("SpaceIndex", spaceIndex);
		if (portalType != null)
			tag.putString("PortalType", portalType.name());
		if (clientPacket)
			tag.putBoolean("BeltOutputConnected", beltOutputConnected);
	}

	@Override
	protected void read(CompoundTag tag, HolderLookup.Provider registries, boolean clientPacket) {
		super.read(tag, registries, clientPacket);
		spaceIndex = tag.contains("SpaceIndex", Tag.TAG_LONG) ? tag.getLong("SpaceIndex") : -1L;
		portalType = null;
		if (tag.contains("PortalType", Tag.TAG_STRING)) {
			try {
				portalType = FrogStomachSpace.PortalType.valueOf(tag.getString("PortalType"));
			} catch (IllegalArgumentException ignored) {}
		}
		beltOutputConnected = clientPacket && tag.getBoolean("BeltOutputConnected");
	}
}
