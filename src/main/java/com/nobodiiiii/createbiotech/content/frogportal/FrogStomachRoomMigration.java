package com.nobodiiiii.createbiotech.content.frogportal;

import static com.nobodiiiii.createbiotech.content.frogportal.FrogStomachWallBlock.SKYLIGHT_PASS;

import java.util.HashMap;
import java.util.Map;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace.PortalType;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

final class FrogStomachRoomMigration {
	private FrogStomachRoomMigration() {}

	static long indexFromFloor(ServerLevel level, BlockPos floor) {
		BlockPos.MutableBlockPos cursor = floor.mutable();
		int x = floor.getX(), z = floor.getZ();
		while (x > floor.getX() - 255 && isWall(level, cursor.set(x - 1, 0, z)))
			x--;
		while (z > floor.getZ() - 255 && isWall(level, cursor.set(x, 0, z - 1)))
			z--;
		int width = 1;
		while (width <= 256 && isWall(level, cursor.set(x + width, 0, z)))
			width++;
		return width >= 16 && width <= 256 ? FrogStomachSpace.spaceIndexAt(cursor.set(x, 0, z), width) : -1L;
	}

	@Nullable
	static FrogStomachRoom find(ServerLevel level, long index, boolean factory) {
		BlockPos configuredOrigin = FrogStomachSpace.origin(index);
		FrogStomachRoom room = inspectShell(level, index, configuredOrigin, factory);
		if (room != null || index == 0 || index >= FrogStomachSpace.FIRST_SPACED_INDEX)
			return room;

		// Legacy origins depended on width. Check saved portal bindings before loading any alternative origin.
		Map<ChunkPos, Boolean> portalChunks = new HashMap<>();
		for (int width = 16; width <= 256; width++) {
			BlockPos origin = FrogStomachSpace.origin(index, width);
			if (origin.equals(configuredOrigin))
				continue;
			ChunkPos mouth = new ChunkPos(FrogStomachSpace.portalPos(origin, width, 16, PortalType.MOUTH));
			ChunkPos legacyExit = new ChunkPos(origin.offset(2, 1, 2));
			if (!portalChunks.computeIfAbsent(mouth, chunk -> hasSavedPortal(level, chunk, index))
				&& !portalChunks.computeIfAbsent(legacyExit, chunk -> hasSavedPortal(level, chunk, index)))
				continue;
			room = inspectShell(level, index, origin, factory);
			if (room != null)
				return room;
		}
		return null;
	}

	private static boolean hasSavedPortal(ServerLevel level, ChunkPos pos, long index) {
		var chunks = level.getChunkSource();
		var loaded = chunks.getChunkNow(pos.x, pos.z);
		if (loaded != null)
			return loaded.getBlockEntities().values().stream().anyMatch(entity ->
				entity instanceof FrogDigestiveTractBlockEntity portal && portal.hasSavedBinding(index));
		var saved = chunks.chunkMap.read(pos).join();
		if (saved.isEmpty())
			return false;
		for (Tag entry : saved.get().getList("block_entities", Tag.TAG_COMPOUND)) {
			CompoundTag entity = (CompoundTag) entry;
			if (entity.getString("id").equals("create_biotech:frog_digestive_tract")
				&& entity.contains("SpaceIndex", Tag.TAG_LONG) && entity.getLong("SpaceIndex") == index)
				return true;
		}
		return false;
	}

	@Nullable
	private static FrogStomachRoom inspectShell(ServerLevel level, long index, BlockPos origin, boolean factory) {
		if (!isWall(level, origin))
			return null;
		int width = 1;
		while (width <= 256 && isWall(level, origin.east(width)))
			width++;
		if (width < 16 || width > 256 || !origin.equals(FrogStomachSpace.origin(index, width)))
			return null;
		int edge = width - 1;
		int height = 1;
		while (height < level.getHeight() && isWall(level, origin.above(height)))
			height++;
		if (height < 16 || !isWall(level, origin.south(edge)) || isWall(level, origin.south(width))
			|| !isWall(level, origin.offset(edge, 0, edge)) || !isWall(level, origin.offset(edge, height - 1, edge)))
			return null;
		BlockPos mouth = FrogStomachSpace.portalPos(origin, width, height, PortalType.MOUTH);
		if (level.getBlockEntity(mouth) instanceof FrogDigestiveTractBlockEntity portal && portal.hasSavedBinding(index)
			|| level.getBlockState(origin.offset(2, 1, 2)).is(CBBlocks.FROG_DIGESTIVE_TRACT.get()))
			return new FrogStomachRoom(origin, width, height, factory, 0);
		return null;
	}

	private static boolean isWall(ServerLevel level, BlockPos pos) {
		return level.getBlockState(pos).is(CBBlocks.FROG_STOMACH_WALL.get());
	}

	static void upgrade(ServerLevel level, long index, FrogStomachRoom room) {
		BlockPos origin = room.origin();
		BlockPos max = room.max();
		BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
		for (int x = origin.getX(); x <= max.getX(); x++)
			for (int z = origin.getZ(); z <= max.getZ(); z++) {
				BlockState state = level.getBlockState(pos.set(x, max.getY(), z));
				if (state.is(CBBlocks.FROG_STOMACH_WALL.get()) && !state.getValue(SKYLIGHT_PASS))
					level.setBlock(pos, state.setValue(SKYLIGHT_PASS, true), Block.UPDATE_CLIENTS);
			}
		if (!room.factory())
			FrogStomachEcology.upgradeCeiling(level, index, room);
	}
}
