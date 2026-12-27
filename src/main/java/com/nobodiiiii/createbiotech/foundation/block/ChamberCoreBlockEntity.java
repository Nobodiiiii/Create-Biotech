package com.nobodiiiii.createbiotech.foundation.block;

import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.structure.BoundingBox;

/** Runtime subscriptions are rebuilt from the actual core on load and never written to the save. */
public abstract class ChamberCoreBlockEntity extends SyncedBlockEntity {
	private boolean pending;

	protected ChamberCoreBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
		super(type, pos, state);
	}

	protected abstract BoundingBox watchBounds();

	protected boolean shouldCheckChange(BlockPos pos, BlockState state) {
		return true;
	}

	protected abstract boolean checkStructure(ServerLevel level);

	@Override
	public void onLoad() {
		super.onLoad();
		if (level instanceof ServerLevel server && !isRemoved()) {
			ChamberWatch.watch(server, this);
			requestStructureCheck();
		}
	}

	@Override
	public void onChunkUnloaded() {
		ChamberWatch.unwatch(this);
		super.onChunkUnloaded();
	}

	@Override
	public void setRemoved() {
		ChamberWatch.unwatch(this);
		super.setRemoved();
	}

	public final void requestStructureCheck() {
		if (level instanceof ServerLevel server && !isRemoved()) {
			pending = true;
			ChamberWatch.queue(server, this);
		}
	}

	protected final boolean structureCheckPending() {
		return pending;
	}

	public final boolean forceStructureCheck() {
		if (!(level instanceof ServerLevel server) || isRemoved() || !server.isLoaded(worldPosition)
			|| server.getBlockEntity(worldPosition) != this)
			return false;
		ChamberWatch.consume(server, this);
		pending = false;
		boolean formed = checkStructure(server);
		if (!isRemoved())
			ChamberWatch.watch(server, this);
		return formed;
	}
}
