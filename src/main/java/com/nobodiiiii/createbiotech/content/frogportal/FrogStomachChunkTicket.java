package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerChunkCache;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.TicketType;
import net.minecraft.world.level.ChunkPos;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStomachChunkTicket {

	private static final TicketType<UUID> TYPE = TicketType.create("create_biotech_frog_stomach", UUID::compareTo);
	// A level-31 ticket allows entity ticking in the room chunk itself.
	private static final int TICKING_DISTANCE = 2;
	private static final Map<ServerLevel, Integer> ACTIVE_TICKETS = new ConcurrentHashMap<>();

	private final ServerLevel level;
	private final long spaceIndex;
	private final UUID owner = UUID.randomUUID();
	private final ChunkPos firstChunk;
	private final ChunkPos lastChunk;

	public FrogStomachChunkTicket(ServerLevel level, long spaceIndex, @Nullable FrogStomachRoom room) {
		this.level = level;
		this.spaceIndex = spaceIndex;
		BlockPos origin = FrogStomachSpace.origin(spaceIndex);
		int edge = FrogStomachSpace.width() - 1;
		firstChunk = room == null ? new ChunkPos(origin) : room.firstChunk();
		lastChunk = room == null ? new ChunkPos(origin.offset(edge, 0, edge)) : room.lastChunk();
		ServerChunkCache chunks = level.getChunkSource();
		ChunkPos.rangeClosed(firstChunk, lastChunk)
			.forEach(pos -> chunks.addRegionTicket(TYPE, pos, TICKING_DISTANCE, owner, true));
		ACTIVE_TICKETS.merge(level, 1, Integer::sum);
	}

	public long spaceIndex() {
		return spaceIndex;
	}

	public boolean matches(long index, @Nullable FrogStomachRoom room) {
		return spaceIndex() == index && (room == null || firstChunk.equals(room.firstChunk()) && lastChunk.equals(room.lastChunk()));
	}

	public void release() {
		ServerChunkCache chunks = level.getChunkSource();
		ChunkPos.rangeClosed(firstChunk, lastChunk)
			.forEach(pos -> chunks.removeRegionTicket(TYPE, pos, TICKING_DISTANCE, owner, true));
		ACTIVE_TICKETS.computeIfPresent(level, (key, count) -> count == 1 ? null : count - 1);
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Pre event) {
		// The vanilla empty-dimension timer only sees players and persisted forced chunks.
		if (event.getLevel() instanceof ServerLevel level && ACTIVE_TICKETS.containsKey(level))
			level.resetEmptyTime();
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level)
			ACTIVE_TICKETS.remove(level);
	}
}
