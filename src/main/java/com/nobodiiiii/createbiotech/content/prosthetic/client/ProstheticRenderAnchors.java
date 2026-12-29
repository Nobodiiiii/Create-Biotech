package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicRenderer;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.companion.math.Pose3dc;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Retain the simulated rotation, but sample the attached end on the mob's render clock. */
public final class ProstheticRenderAnchors {
	private ProstheticRenderAnchors() {}

	@Nullable
	public static Vec3 offset(Level level, UUID space, float partialTick, Pose3dc pose) {
		SlimeBionicEntity host = ProstheticMounts.clientHost(level, space);
		if (host == null) return null;
		var mount = host.prostheticMount(space);
		if (mount == null || !mount.powered()) return null;
		Vec3 pad = SlimeBionicRenderer.prostheticOffset(host, mount, partialTick);
		if (pad == null) return null;
		Vec3 target = renderOrigin(host, partialTick).add(pad);
		Vec3 delta = target.subtract(pose.transformPosition(mount.plotPoint()));
		// Do not disguise a distant machine still approaching after installation or a teleport.
		double distance = delta.length();
		if (distance >= 2) return null;
		return distance <= 1 ? delta : delta.scale(2 - distance);
	}

	private static Vec3 renderOrigin(SlimeBionicEntity host, float pt) {
		Vec3 previous = new Vec3(host.xOld, host.yOld, host.zOld);
		var carrier = SubLevelCompat.getTrackingOrVehicleSubLevel(host);
		if (carrier == null || host.isPassenger() || host.ownsProstheticSpace(carrier.getUniqueId()))
			return previous.lerp(host.position(), pt);
		Vec3 start = SubLevelCompat.toPreviousLocal(carrier, previous);
		Vec3 end = SubLevelCompat.toLocal(carrier, host.position());
		return SubLevelCompat.toRenderWorld(carrier, start.lerp(end, pt), pt);
	}
}
