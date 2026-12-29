package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.PartEntity;

/** Live, server-verified pairings. This is tracking data, never part of a surgical save. */
public final class ProstheticMounts {
	public record Mount(int source, UUID donor, UUID jointId, Vec3 plotPoint, boolean powered,
		@Nullable SurgicalLimbType type, int parentSource, Vec3 direction) {}

	private Map<UUID, Mount> bySpace = Map.of();
	private Map<UUID, Mount> byDonor = Map.of();

	/** NeoForge also tests individual hit parts as independent candidates. */
	public static @Nullable SlimeBionicEntity hostOf(Entity candidate) {
		Entity owner = candidate instanceof PartEntity<?> part ? part.getParent() : candidate;
		return owner instanceof SlimeBionicEntity host && host.hasPhysicalSkeleton() ? host : null;
	}

	public Map<UUID, Mount> snapshot() { return byDonor; }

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
			if (mount.type != null) tag.putString("Role", mount.type.id());
			tag.putInt("Parent", mount.parentSource);
			write(tag, "Tip", mount.direction);
			write(tag, "Plot", mount.plotPoint);
			tag.putUUID("Joint", mount.jointId);
			data.put(Integer.toString(data.size()), tag);
		});
		return data;
	}

	public void syncClient(SlimeBionicEntity host, CompoundTag data) {
		var mounts = new HashMap<UUID, Mount>();
		for (String key : data.getAllKeys()) {
			var tag = data.getCompound(key);
			if (!tag.hasUUID("Space") || !tag.hasUUID("Donor") || !tag.hasUUID("Joint")) continue;
			mounts.put(tag.getUUID("Space"), new Mount(tag.getInt("Source"), tag.getUUID("Donor"),
				tag.getUUID("Joint"), read(tag, "Plot"), tag.getBoolean("Powered"),
				SurgicalLimbType.byId(tag.getString("Role")), tag.getInt("Parent"), read(tag, "Tip")));
		}
		replace(mounts);
		if (mounts.isEmpty()) SkeletonPose.clear(host);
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
