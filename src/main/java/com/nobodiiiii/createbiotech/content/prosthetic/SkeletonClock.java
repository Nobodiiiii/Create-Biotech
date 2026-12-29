package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import dev.ryanhcode.sable.api.sublevel.ClientSubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelContainer;
import dev.ryanhcode.sable.api.sublevel.SubLevelTrackingPlugin;
import dev.ryanhcode.sable.sublevel.system.SubLevelTrackingSystem;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Sable sends its clock only to players who currently need it. Keep it running even
 * while the visible machines are stationary and only the creature's own bones move. */
final class SkeletonClock implements SubLevelTrackingPlugin {
	private static final WeakHashMap<SubLevelTrackingSystem, SkeletonClock> CLOCKS = new WeakHashMap<>();
	private final Set<UUID> viewers = new HashSet<>();

	static int track(ServerLevel level, Iterable<ServerPlayer> players) {
		var tracking = SubLevelContainer.getContainer(level).trackingSystem();
		var clock = CLOCKS.computeIfAbsent(tracking, system -> {
			SkeletonClock created = new SkeletonClock();
			system.addTrackingPlugin(created);
			return created;
		});
		for (var player : players) clock.viewers.add(player.getUUID());
		return tracking.getInterpolationTick();
	}

	@Override public Iterable<UUID> neededPlayers() { return viewers; }
	@Override public void sendTrackingData(int interpolationTick) { viewers.clear(); }

	/** Keep the client container and its Minecraft references out of server class verification. */
	static final class Client {
		static double pointer(Level level, int fallback) {
			if (SubLevelContainer.getContainer(level) instanceof ClientSubLevelContainer container) {
				var clock = container.getInterpolation();
				if (!clock.isStopped()) return clock.getTickPointer();
			}
			return fallback;
		}
	}
}
