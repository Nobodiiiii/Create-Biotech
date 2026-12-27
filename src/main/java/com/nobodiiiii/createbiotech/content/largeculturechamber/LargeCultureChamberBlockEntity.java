package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;
import java.util.Objects;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.foundation.block.ChamberCoreBlock;
import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout;
import com.nobodiiiii.createbiotech.foundation.block.ChamberLayout.CorePosition;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.api.equipment.goggles.IHaveGoggleInformation;
import com.simibubi.create.content.decoration.palettes.AllPaletteBlocks;
import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;
import com.simibubi.create.foundation.utility.CreateLang;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

public class LargeCultureChamberBlockEntity extends SyncedBlockEntity implements IHaveGoggleInformation {
	private static final int SIZE = 3;
	private static final String CORE_OFFSET = "CoreOffset";

	@Nullable
	private BlockPos structureOrigin;
	private int recheckTimer;

	public LargeCultureChamberBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.LARGE_CULTURE_CHAMBER.get(), pos, state);
	}

	void tick() {
		if (--recheckTimer <= 0)
			forceStructureCheck();
	}

	public void forceStructureCheck() {
		if (level == null || level.isClientSide)
			return;
		recheckTimer = ChamberCoreBlock.RECHECK_INTERVAL_TICKS;
		BlockPos previous = structureOrigin;
		// A partially unloaded chamber keeps its binding until the whole footprint can be checked.
		if (previous != null && !ChamberLayout.isLoaded(level, previous, SIZE))
			return;
		if (previous == null || !matches(level, worldPosition, previous))
			structureOrigin = ChamberLayout.find(level, worldPosition, SIZE, CorePosition.EDGE_CENTER,
				origin -> matches(level, worldPosition, origin) ? origin : null);
		ChamberCoreBlock.syncFormed(this, isStructureValid());
		if (!Objects.equals(previous, structureOrigin))
			notifyUpdate();
	}

	private static boolean matches(Level level, BlockPos core, BlockPos origin) {
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int y = 0; y < ChamberLayout.HEIGHT; y++) {
			for (int x = 0; x < SIZE; x++) {
				for (int z = 0; z < SIZE; z++) {
					cursor.setWithOffset(origin, x, y, z);
					BlockState state = level.getBlockState(cursor);
					if (y == 0 || y == ChamberLayout.HEIGHT - 1) {
						// Only this core may replace a casing. A second core fails the casing check.
						if (!state.is(cursor.equals(core) ? CBBlocks.LARGE_CULTURE_CHAMBER.get() : CBBlocks.BIOTECH_CASING.get()))
							return false;
					} else if (x == SIZE / 2 && z == SIZE / 2) {
						if (!state.isAir())
							return false;
					} else if (!state.is(Blocks.GLASS_PANE) && !AllPaletteBlocks.FRAMED_GLASS_PANE.has(state)) {
						return false;
					}
				}
			}
		}
		return true;
	}

	public boolean isStructureValid() {
		return structureOrigin != null;
	}

	@Nullable
	public BlockPos getStructureOrigin() {
		return structureOrigin;
	}

	Component getStructureStatus() {
		return Component.translatable(isStructureValid() ? "block.create_biotech.large_culture_chamber.status.formed"
			: "block.create_biotech.large_culture_chamber.status.not_formed");
	}

	@Override
	public boolean addToGoggleTooltip(List<Component> tooltip, boolean isPlayerSneaking) {
		CreateLang.builder().add(getStructureStatus()).forGoggles(tooltip);
		return true;
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		if (structureOrigin != null)
			tag.putLong(CORE_OFFSET, worldPosition.subtract(structureOrigin).asLong());
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		structureOrigin = null;
		if (tag.contains(CORE_OFFSET, Tag.TAG_LONG)) {
			BlockPos offset = BlockPos.of(tag.getLong(CORE_OFFSET));
			if (offset.getY() == 0 && CorePosition.EDGE_CENTER.accepts(offset.getX(), offset.getZ(), SIZE))
				structureOrigin = worldPosition.subtract(offset);
		}
	}
}
