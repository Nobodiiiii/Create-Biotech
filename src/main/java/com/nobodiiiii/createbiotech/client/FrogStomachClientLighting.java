package com.nobodiiiii.createbiotech.client;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachDimensions;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachLightingPacket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachRoom;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class FrogStomachClientLighting {
	private static volatile FrogStomachClientLighting active;

	private final ClientLevel level;
	private final Map<Long, SyncedRoom> rooms = new HashMap<>();
	private volatile Map<Long, SyncedRoom> roomsByChunk = Map.of();
	private final Map<Long, ProjectedSection> sections = new ConcurrentHashMap<>();

	private FrogStomachClientLighting(ClientLevel level) {
		this.level = level;
	}

	@Nullable
	public static FrogStomachClientLighting forLevel(ClientLevel level) {
		FrogStomachClientLighting state = active;
		return state != null && state.level == level ? state : null;
	}

	@Nullable
	SyncedRoom roomAt(BlockPos pos) {
		SyncedRoom entry = roomsByChunk.get(ChunkPos.asLong(pos));
		return entry != null && entry.room().contains(pos.getX(), pos.getY(), pos.getZ()) ? entry : null;
	}

	@Nullable
	FrogStomachRoom room(long index) {
		SyncedRoom entry = rooms.get(index);
		return entry == null ? null : entry.room();
	}

	public int skyAt(long pos, int raw) {
		if (raw == 0)
			return 0;
		int x = BlockPos.getX(pos), y = BlockPos.getY(pos), z = BlockPos.getZ(pos);
		SyncedRoom entry = roomsByChunk.get(ChunkPos.asLong(x >> 4, z >> 4));
		if (entry == null)
			return raw;
		FrogStomachRoom room = entry.room();
		return room.contains(x, y, z) ? Math.max(0, raw - room.skyReduction()) : raw;
	}

	@Nullable
	public DataLayer skySection(long section, @Nullable DataLayer raw, Object visibleMap, RawSky sampler) {
		SyncedRoom entry = roomsByChunk.get(ChunkPos.asLong(SectionPos.x(section), SectionPos.z(section)));
		if (entry == null)
			return raw;
		FrogStomachRoom room = entry.room();
		int y = SectionPos.y(section) << 4;
		if (y >= room.origin().getY() + room.height() || y + 15 < room.origin().getY())
			return raw;
		// A published explicit layer is copy-on-write. An implicit layer depends on the visible map above it.
		Object source = raw == null ? visibleMap : raw;
		ProjectedSection cached = sections.get(section);
		if (cached != null && cached.source().get() == source && cached.room() == room)
			return cached.light();
		DataLayer light = project(section, raw, room, sampler);
		sections.put(section, new ProjectedSection(new WeakReference<>(source), room, light));
		return light;
	}

	private static DataLayer project(long section, @Nullable DataLayer raw, FrogStomachRoom room, RawSky sampler) {
		int x0 = SectionPos.x(section) << 4, y0 = SectionPos.y(section) << 4, z0 = SectionPos.z(section) << 4;
		int reduction = room.skyReduction();
		if (raw != null && raw.isDefinitelyHomogenous() && room.contains(x0, y0, z0)
			&& room.contains(x0 + 15, y0 + 15, z0 + 15))
			return new DataLayer(Math.max(0, raw.get(0, 0, 0) - reduction));
		DataLayer projected = new DataLayer();
		for (int z = 0; z < 16; z++)
			for (int x = 0; x < 16; x++) {
				// Vanilla repeats the bottom row of the first stored section above a missing section.
				int implicit = raw == null ? sampler.rawSky(BlockPos.asLong(x0 + x, y0, z0 + z)) : 0;
				for (int y = 0; y < 16; y++) {
					int value = raw == null ? implicit : raw.get(x, y, z);
					if (room.contains(x0 + x, y0 + y, z0 + z))
						value = Math.max(0, value - reduction);
					if (value != 0)
						projected.set(x, y, z, value);
				}
			}
		return projected;
	}

	public static void update(ClientLevel level, FrogStomachLightingPacket packet) {
		if (!level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return;
		FrogStomachClientLighting state = forLevel(level);
		if (state == null) {
			state = new FrogStomachClientLighting(level);
			active = state;
		}
		state.updateRoom(packet.index(), packet.room());
	}

	private void updateRoom(long index, FrogStomachRoom room) {
		SyncedRoom previous = rooms.get(index);
		if (previous != null && room.equals(previous.room()))
			return;
		SyncedRoom entry = new SyncedRoom(index, room);
		rooms.put(index, entry);
		Map<Long, SyncedRoom> byChunk = new HashMap<>(roomsByChunk);
		if (previous != null)
			ChunkPos.rangeClosed(previous.room().firstChunk(), previous.room().lastChunk())
				.forEach(chunk -> byChunk.remove(chunk.toLong(), previous));
		ChunkPos.rangeClosed(room.firstChunk(), room.lastChunk()).forEach(chunk -> byChunk.put(chunk.toLong(), entry));
		roomsByChunk = Map.copyOf(byChunk);
		if (previous != null)
			refresh(previous.room());
		refresh(room);
	}

	private void refresh(FrogStomachRoom room) {
		BlockPos min = room.origin(), max = room.max();
		for (int x = (min.getX() - 1) >> 4; x <= (max.getX() + 1) >> 4; x++)
			for (int z = (min.getZ() - 1) >> 4; z <= (max.getZ() + 1) >> 4; z++) {
				invalidateColumn(x, z);
				if (!level.getChunkSource().hasChunk(x, z))
					continue;
				for (int y = (min.getY() - 1) >> 4; y <= (max.getY() + 1) >> 4; y++)
					level.getChunkSource().onLightUpdate(LightLayer.SKY, SectionPos.of(x, y, z));
			}
	}

	private void invalidateColumn(int x, int z) {
		var engine = level.getLightEngine();
		for (int y = engine.getMinLightSection(); y < engine.getMaxLightSection(); y++)
			sections.remove(SectionPos.asLong(x, y, z));
	}

	@SubscribeEvent
	public static void onChunkUnload(ChunkEvent.Unload event) {
		FrogStomachClientLighting state = active;
		if (state != null && event.getLevel() == state.level) {
			ChunkPos pos = event.getChunk().getPos();
			state.invalidateColumn(pos.x, pos.z);
		}
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		FrogStomachClientLighting state = active;
		if (state != null && event.getLevel() == state.level)
			active = null;
	}

	@SubscribeEvent
	public static void onLogout(ClientPlayerNetworkEvent.LoggingOut event) {
		active = null;
	}

	public interface Storage {
		@Nullable FrogStomachClientLighting createBiotech$frogStomachLighting();
	}

	public interface RawSky {
		int rawSky(long pos);
	}

	record SyncedRoom(long index, FrogStomachRoom room) {}

	private record ProjectedSection(WeakReference<Object> source, FrogStomachRoom room, DataLayer light) {}
}
