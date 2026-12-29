package com.nobodiiiii.createbiotech.content.prosthetic;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Live, server-verified pairings. This is tracking data, never part of a surgical save. */
public final class ProstheticMounts {
	public record Mount(int source, UUID donor, Vec3 plotPoint, Vec3 padOffset, boolean powered) {}

	// Client only. Neither side of the index owns a world, plot or entity.
	private static final Map<UUID, WeakReference<SlimeBionicEntity>> CLIENT_HOSTS = new WeakHashMap<>();
	private Map<UUID, Mount> bySpace = Map.of();
	private Map<UUID, Mount> byDonor = Map.of();

	public Set<UUID> donors() { return byDonor.keySet(); }

	@Nullable
	public Mount donor(UUID id) { return byDonor.get(id); }

	@Nullable
	public Mount get(UUID space) { return bySpace.get(space); }

	public void replace(Map<UUID, Mount> mounts) {
		bySpace = Map.copyOf(mounts);
		byDonor = mounts.values().stream().collect(Collectors.toUnmodifiableMap(Mount::donor, mount -> mount));
	}

	public CompoundTag trackingData() {
		CompoundTag data = new CompoundTag();
		bySpace.forEach((space, mount) -> {
			var tag = new CompoundTag();
			tag.putUUID("Space", space);
			tag.putUUID("Donor", mount.donor);
			tag.putInt("Source", mount.source);
			tag.putBoolean("Powered", mount.powered);
			write(tag, "Plot", mount.plotPoint);
			write(tag, "Pad", mount.padOffset);
			data.put(Integer.toString(data.size()), tag);
		});
		return data;
	}

	public void syncClient(SlimeBionicEntity host, CompoundTag data) {
		untrack(host);
		var mounts = new HashMap<UUID, Mount>();
		for (String key : data.getAllKeys()) {
			var tag = data.getCompound(key);
			if (!tag.hasUUID("Space") || !tag.hasUUID("Donor")) continue;
			mounts.put(tag.getUUID("Space"), new Mount(tag.getInt("Source"), tag.getUUID("Donor"),
				read(tag, "Plot"), read(tag, "Pad"), tag.getBoolean("Powered")));
		}
		replace(mounts);
		var ref = new WeakReference<>(host);
		for (UUID space : bySpace.keySet()) {
			// WeakHashMap.put would retain the previous host's equal key.
			CLIENT_HOSTS.remove(space);
			CLIENT_HOSTS.put(space, ref);
		}
	}

	public void untrack(SlimeBionicEntity host) {
		for (UUID space : bySpace.keySet()) {
			var ref = CLIENT_HOSTS.get(space);
			if (ref != null && ref.get() == host) CLIENT_HOSTS.remove(space);
		}
	}

	@Nullable
	public static SlimeBionicEntity clientHost(Level level, UUID space) {
		var ref = CLIENT_HOSTS.get(space);
		var host = ref == null ? null : ref.get();
		return host != null && host.level() == level && host.isAlive() && host.isAddedToLevel() ? host : null;
	}

	private static void write(CompoundTag tag, String key, Vec3 point) {
		tag.putDouble(key + "X", point.x);
		tag.putDouble(key + "Y", point.y);
		tag.putDouble(key + "Z", point.z);
	}

	private static Vec3 read(CompoundTag tag, String key) {
		return new Vec3(tag.getDouble(key + "X"), tag.getDouble(key + "Y"), tag.getDouble(key + "Z"));
	}
}
