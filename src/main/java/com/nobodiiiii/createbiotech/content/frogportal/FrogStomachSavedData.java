package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlockEntity;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogVariant;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.Vec3;

/**
 * World-persistent state for the Frog Stomach dimension:
 * <ul>
 *   <li>a monotonic counter that hands out a unique space index to every Giant Frog on its first
 *       successful swallow, and</li>
 *   <li>the current dimension, block position, and facing of the Giant Frog bound to each room, and</li>
 *   <li>room bounds and per-player return points for when the bound frog's dimension is unavailable.</li>
 * </ul>
 * Stored on the overworld data storage, mirroring {@code ShulkerTeleporterSavedData}.
 */
public class FrogStomachSavedData extends SavedData {

	private static final String DATA_NAME = "create_biotech_frog_stomach";

	private long nextIndex = 0L;
	private final Map<ReturnKey, Location> returnPoints = new HashMap<>();
	private final Map<Long, FrogLocation> frogLocations = new HashMap<>();
	private final Map<Long, FrogStomachRoom> rooms = new HashMap<>();
	private final Map<Long, Long> roomByChunk = new HashMap<>();

	public static FrogStomachSavedData get(MinecraftServer server) {
		return server.overworld()
			.getDataStorage()
			.computeIfAbsent(new SavedData.Factory<>(FrogStomachSavedData::new, FrogStomachSavedData::load), DATA_NAME);
	}

	/** Allocate and return the next free space index. */
	public long allocateSpace() {
		long index = Math.max(nextIndex, FrogStomachSpace.FIRST_ROOM_INDEX);
		while (rooms.containsKey(index))
			index++;
		nextIndex = index + 1;
		setDirty();
		return index;
	}

	@Nullable
	public FrogStomachRoom getRoom(long index) {
		return rooms.get(index);
	}

	public long roomInChunk(ChunkPos chunk) {
		return roomByChunk.getOrDefault(chunk.toLong(), -1L);
	}

	void setRoom(long index, FrogStomachRoom room) {
		FrogStomachRoom previous = rooms.put(index, room);
		if (room.equals(previous))
			return;
		if (previous != null)
			ChunkPos.rangeClosed(previous.firstChunk(), previous.lastChunk())
				.forEach(chunk -> roomByChunk.remove(chunk.toLong(), index));
		ChunkPos.rangeClosed(room.firstChunk(), room.lastChunk())
			.forEach(chunk -> roomByChunk.put(chunk.toLong(), index));
		setDirty();
	}

	public void setReturn(UUID uuid, long spaceIndex, ResourceKey<Level> dimension, Vec3 pos) {
		returnPoints.put(new ReturnKey(uuid, spaceIndex), new Location(dimension, pos));
		setDirty();
	}

	@Nullable
	public Location getReturn(UUID uuid, long spaceIndex) {
		return returnPoints.get(new ReturnKey(uuid, spaceIndex));
	}

	public void setFrogLocation(long spaceIndex, ResourceKey<Level> dimension, BlockPos pos, Direction facing,
		@Nullable ResourceLocation casing) {
		FrogLocation location = new FrogLocation(dimension, pos.immutable(), facing, casing);
		if (location.equals(frogLocations.put(spaceIndex, location)))
			return;
		setDirty();
	}

	@Nullable
	public FrogLocation getFrogLocation(long spaceIndex) {
		return frogLocations.get(spaceIndex);
	}

	@Nullable
	public ResourceLocation getCasing(long spaceIndex) {
		FrogLocation location = getFrogLocation(spaceIndex);
		return location == null ? null : location.casing();
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putLong("NextIndex", nextIndex);
		ListTag entries = new ListTag();
		for (Map.Entry<ReturnKey, Location> entry : returnPoints.entrySet()) {
			CompoundTag entryTag = new CompoundTag();
			entryTag.putUUID("UUID", entry.getKey().uuid());
			entryTag.putLong("SpaceIndex", entry.getKey().spaceIndex());
			entryTag.putString("Dimension", entry.getValue().dimension().location().toString());
			entryTag.putDouble("X", entry.getValue().pos().x);
			entryTag.putDouble("Y", entry.getValue().pos().y);
			entryTag.putDouble("Z", entry.getValue().pos().z);
			entries.add(entryTag);
		}
		tag.put("ReturnPoints", entries);

		ListTag frogs = new ListTag();
		for (Map.Entry<Long, FrogLocation> entry : frogLocations.entrySet()) {
			CompoundTag frogTag = new CompoundTag();
			frogTag.putLong("SpaceIndex", entry.getKey());
			frogTag.putString("Dimension", entry.getValue().dimension().location().toString());
			frogTag.putLong("Pos", entry.getValue().pos().asLong());
			frogTag.putString("Facing", entry.getValue().facing().getSerializedName());
			if (entry.getValue().casing() != null)
				frogTag.putString("Casing", entry.getValue().casing().toString());
			frogs.add(frogTag);
		}
		tag.put("FrogLocations", frogs);
		ListTag roomTags = new ListTag();
		rooms.forEach((index, room) -> {
			CompoundTag roomTag = new CompoundTag();
			roomTag.putLong("SpaceIndex", index);
			roomTag.putLong("Origin", room.origin().asLong());
			roomTag.putInt("Width", room.width());
			roomTag.putInt("Height", room.height());
			roomTag.putBoolean("Factory", room.factory());
			roomTag.putString("Variant", room.variant().getSerializedName());
			roomTags.add(roomTag);
		});
		tag.put("Rooms", roomTags);
		return tag;
	}

	private static FrogStomachSavedData load(CompoundTag tag, HolderLookup.Provider registries) {
		FrogStomachSavedData data = new FrogStomachSavedData();
		data.nextIndex = tag.getLong("NextIndex");
		ListTag entries = tag.getList("ReturnPoints", Tag.TAG_COMPOUND);
		for (Tag rawEntry : entries) {
			CompoundTag entryTag = (CompoundTag) rawEntry;
			if (!entryTag.contains("SpaceIndex", Tag.TAG_LONG) || !entryTag.hasUUID("UUID"))
				continue;
			ResourceKey<Level> dimension = readDimension(entryTag);
			Vec3 pos = readReturnPos(entryTag);
			if (dimension != null && pos != null)
				data.returnPoints.put(new ReturnKey(entryTag.getUUID("UUID"), entryTag.getLong("SpaceIndex")),
					new Location(dimension, pos));
		}

		ListTag frogs = tag.getList("FrogLocations", Tag.TAG_COMPOUND);
		for (Tag rawFrog : frogs) {
			CompoundTag frogTag = (CompoundTag) rawFrog;
			if (!frogTag.contains("SpaceIndex", Tag.TAG_LONG) || !frogTag.contains("Pos", Tag.TAG_LONG))
				continue;
			ResourceKey<Level> dimension = readDimension(frogTag);
			Direction facing = Direction.byName(frogTag.getString("Facing"));
			if (dimension == null || facing == null || facing.getAxis().isVertical())
				continue;
			ResourceLocation casing = frogTag.contains("Casing", Tag.TAG_STRING)
				? ResourceLocation.tryParse(frogTag.getString("Casing")) : null;
			data.frogLocations.put(frogTag.getLong("SpaceIndex"),
				new FrogLocation(dimension, BlockPos.of(frogTag.getLong("Pos")), facing, casing));
		}
		for (Tag rawRoom : tag.getList("Rooms", Tag.TAG_COMPOUND)) {
			CompoundTag room = (CompoundTag) rawRoom;
			if (!room.contains("SpaceIndex", Tag.TAG_LONG) || !room.contains("Origin", Tag.TAG_LONG)
				|| !room.contains("Factory", Tag.TAG_BYTE))
				continue;
			try {
				long index = room.getLong("SpaceIndex");
				data.setRoom(index, new FrogStomachRoom(BlockPos.of(room.getLong("Origin")),
					room.getInt("Width"), room.getInt("Height"), room.getBoolean("Factory"),
					GiantFrogVariant.fromName(room.getString("Variant"))));
			} catch (IllegalArgumentException ignored) {}
		}
		data.setDirty(false);
		return data;
	}

	@Nullable
	private static ResourceKey<Level> readDimension(CompoundTag tag) {
		String name = tag.getString("Dimension");
		ResourceLocation id = name.isEmpty() ? null : ResourceLocation.tryParse(name);
		return id == null ? null : ResourceKey.create(Registries.DIMENSION, id);
	}

	@Nullable
	private static Vec3 readReturnPos(CompoundTag tag) {
		if (!tag.contains("X", Tag.TAG_DOUBLE) || !tag.contains("Y", Tag.TAG_DOUBLE) || !tag.contains("Z", Tag.TAG_DOUBLE))
			return null;
		double x = tag.getDouble("X"), y = tag.getDouble("Y"), z = tag.getDouble("Z");
		return Double.isFinite(x) && Double.isFinite(y) && Double.isFinite(z) ? new Vec3(x, y, z) : null;
	}

	private record ReturnKey(UUID uuid, long spaceIndex) {}

	public record Location(ResourceKey<Level> dimension, Vec3 pos) {}

	public record FrogLocation(ResourceKey<Level> dimension, BlockPos pos, Direction facing,
		@Nullable ResourceLocation casing) {

		@Nullable
		ServerLevel resolveExterior(MinecraftServer server, long spaceIndex) {
			ServerLevel level = server.getLevel(dimension);
			if (level == null || !SubLevelCompat.isInPlotGrid(level, pos))
				return level;
			// A plot may be unloaded or have been reassigned since this frog last ticked.
			if (SubLevelCompat.getContaining(level, pos) == null
				|| !(SubLevelCompat.getLoadedBlockEntity(level, pos) instanceof GiantFrogBlockEntity frog)
				|| !GiantFrogBlock.isMain(frog.getBlockState()) || !frog.hasSpace() || frog.getSpaceIndex() != spaceIndex)
				return null;
			return level;
		}
	}
}
