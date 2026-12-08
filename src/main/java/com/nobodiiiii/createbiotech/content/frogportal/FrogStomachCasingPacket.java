package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlockEntity;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.chunk.LevelChunk;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkWatchEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public record FrogStomachCasingPacket(long room, @Nullable ResourceLocation casing) {

	public FrogStomachCasingPacket(RegistryFriendlyByteBuf buffer) {
		this(buffer.readVarLong(), buffer.readNullable(FriendlyByteBuf::readResourceLocation));
	}

	public void write(RegistryFriendlyByteBuf buffer) {
		buffer.writeVarLong(room);
		buffer.writeNullable(casing, FriendlyByteBuf::writeResourceLocation);
	}

	public static void broadcast(MinecraftServer server, long room, @Nullable ResourceLocation casing) {
		ServerLevel level = server.getLevel(FrogStomachDimensions.FROG_STOMACH);
		if (level == null)
			return;
		FrogStomachCasingPacket packet = new FrogStomachCasingPacket(room, casing);
		level.players().forEach(player -> CBPackets.sendToPlayer(packet, player));
	}

	@SubscribeEvent
	public static void onChunkSent(ChunkWatchEvent.Sent event) {
		ServerLevel level = event.getLevel();
		if (!level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return;
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		long room = data.roomInChunk(event.getPos());
		if (room >= 0) {
			CBPackets.sendToPlayer(new FrogStomachLightingPacket(room, data.getRoom(room)), event.getPlayer());
		} else {
			// A player can log in in an old room before its bound frog has ticked.
			for (var blockEntity : event.getChunk().getBlockEntities().values()) {
				if (blockEntity instanceof FrogDigestiveTractBlockEntity portal && portal.savedSpaceIndex() >= 0) {
					room = portal.savedSpaceIndex();
					break;
				}
			}
			long legacyRoom = room;
			BlockPos floor = legacyRoom < 0 ? findFloor(event.getChunk()) : null;
			if (legacyRoom >= 0 || floor != null)
				level.getServer().tell(new TickTask(level.getServer().getTickCount(),
					() -> {
						if (data.roomInChunk(event.getPos()) < 0)
							migrateWatchedRoom(level, data, floor == null ? legacyRoom : FrogStomachRoomMigration.indexFromFloor(level, floor));
					}));
		}
		if (room < 0)
			return;
		ResourceLocation casing = data.getCasing(room);
		if (casing != null) {
			CBPackets.sendToPlayer(new FrogStomachCasingPacket(room, casing), event.getPlayer());
			FrogStomachRoom savedRoom = data.getRoom(room);
			if (savedRoom != null && FrogStomachSpace.hasUncasedPortal(event.getChunk(), savedRoom)) {
				long index = room;
				level.getServer().tell(new TickTask(level.getServer().getTickCount(),
					() -> FrogStomachSpace.syncCasedPortals(level, index)));
			}
		}
	}

	@Nullable
	private static BlockPos findFloor(LevelChunk chunk) {
		ChunkPos chunkPos = chunk.getPos();
		for (int x : new int[] { chunkPos.getMinBlockX(), chunkPos.getMaxBlockX() })
			for (int z : new int[] { chunkPos.getMinBlockZ(), chunkPos.getMaxBlockZ() }) {
				BlockPos floor = new BlockPos(x, 0, z);
				if (chunk.getBlockState(floor).is(CBBlocks.FROG_STOMACH_WALL.get()))
					return floor;
			}
		return null;
	}

	private static void migrateWatchedRoom(ServerLevel level, FrogStomachSavedData data, long index) {
		if (index < 0 || data.getRoom(index) != null)
			return;
		FrogStomachSavedData.FrogLocation location = data.getFrogLocation(index);
		if (location == null)
			return;
		ServerLevel ownerLevel = level.getServer().getLevel(location.dimension());
		if (ownerLevel != null && ownerLevel.getBlockEntity(location.pos()) instanceof GiantFrogBlockEntity frog
			&& frog.hasSpace() && frog.getSpaceIndex() == index
			&& FrogStomachSpace.updateLighting(level, index, frog.getBlockState().is(CBBlocks.GIANT_FROG_FACTORY.get()))
			&& location.casing() != null)
			FrogStomachSpace.syncCasedPortals(level, index);
	}
}
