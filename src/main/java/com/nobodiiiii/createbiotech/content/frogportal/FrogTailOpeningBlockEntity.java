package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;

public class FrogTailOpeningBlockEntity extends BlockEntity {

	public static final int DURATION_TICKS = 20;
	private long spaceIndex = -1;
	private int elapsedTicks;
	private long syncGameTime;
	private boolean footprintPrepared;

	public FrogTailOpeningBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.FROG_TAIL_OPENING.get(), pos, state);
	}

	void start(ServerLevel level, long index) {
		spaceIndex = index;
		footprintPrepared = true;
		setChanged();
		level.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	static void tick(Level level, BlockPos pos, BlockState state, FrogTailOpeningBlockEntity opening) {
		if (!(level instanceof ServerLevel server) || opening.spaceIndex < 0)
			return;
		if (!opening.footprintPrepared) {
			if (!FrogStomachSpace.isTailOpeningAt(server, opening.spaceIndex, pos)) {
				opening.spaceIndex = -1;
				opening.setChanged();
				return;
			}
			// Restore reservations before resuming, including when the frame crosses a chunk edge.
			FrogStomachSpace.prepareTailOpening(server, pos);
			opening.footprintPrepared = true;
		}
		opening.elapsedTicks = Math.min(opening.elapsedTicks + 1, DURATION_TICKS);
		opening.setChanged();
		if (opening.elapsedTicks == DURATION_TICKS) {
			FrogStomachSpace.finishTailOpening(server, opening.spaceIndex, pos);
		} else if (opening.elapsedTicks % 5 == 0) {
			level.sendBlockUpdated(pos, state, state, Block.UPDATE_CLIENTS);
		}
	}

	float progress(float partialTick) {
		if (level == null)
			return 0;
		long sinceSync = Math.max(0, level.getGameTime() - syncGameTime);
		return Mth.clamp((elapsedTicks + sinceSync + partialTick) / DURATION_TICKS, 0, 1);
	}

	boolean isStarted() {
		return spaceIndex >= 0;
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putLong("SpaceIndex", spaceIndex);
		tag.putInt("ElapsedTicks", elapsedTicks);
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		spaceIndex = tag.contains("SpaceIndex", Tag.TAG_LONG) ? tag.getLong("SpaceIndex") : -1;
		elapsedTicks = Mth.clamp(tag.getInt("ElapsedTicks"), 0, DURATION_TICKS);
		syncGameTime = tag.getLong("SyncGameTime");
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = saveWithoutMetadata(registries);
		if (level != null)
			tag.putLong("SyncGameTime", level.getGameTime());
		return tag;
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}
}
