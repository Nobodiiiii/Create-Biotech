package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.systems.RenderSystem;
import com.nobodiiiii.createbiotech.content.prosthetic.client.ProstheticRenderAnchors;

import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ClientSubLevel;
import net.minecraft.world.phys.Vec3;

/** Keep the connector on its animated socket without changing Sable's snapshot or physics poses. */
@Mixin(ClientSubLevel.class)
public abstract class ProstheticRenderPoseMixin {
	@Unique private Pose3d createBiotech$displayPose;
	@Unique private boolean createBiotech$resolvingPose;

	// In Sable 1.2.2 and 2.0.6 the first return serves the raw cache. The other return
	// delegates to renderPose(float), whose own cache hit and interpolation both pass below.
	@ModifyReturnValue(method = "renderPose()Ldev/ryanhcode/sable/companion/math/Pose3dc;",
		at = @At(value = "RETURN", ordinal = 0), remap = false)
	private Pose3dc createBiotech$cachedPose(Pose3dc raw, @Local(ordinal = 0) float partialTick) {
		return createBiotech$alignPose(raw, partialTick);
	}

	@ModifyReturnValue(method = "renderPose(F)Ldev/ryanhcode/sable/companion/math/Pose3dc;",
		at = @At("RETURN"), remap = false)
	private Pose3dc createBiotech$interpolatedPose(Pose3dc raw, float partialTick) {
		return createBiotech$alignPose(raw, partialTick);
	}

	@Unique
	private Pose3dc createBiotech$alignPose(Pose3dc raw, float partialTick) {
		if (!RenderSystem.isOnRenderThread() || createBiotech$resolvingPose || raw == createBiotech$displayPose)
			return raw;
		ClientSubLevel body = (ClientSubLevel) (Object) this;
		createBiotech$resolvingPose = true;
		try {
			Vec3 delta = ProstheticRenderAnchors.offset(body.getLevel(), body.getUniqueId(), partialTick, raw);
			if (delta == null || !Double.isFinite(delta.lengthSqr()) || delta.lengthSqr() == 0)
				return raw;
			// Sable reuses the raw pose for all passes. Always copy from it, never accumulate offsets.
			if (createBiotech$displayPose == null) createBiotech$displayPose = new Pose3d();
			createBiotech$displayPose.set(raw).position().add(delta.x, delta.y, delta.z);
			return createBiotech$displayPose;
		} finally {
			createBiotech$resolvingPose = false;
		}
	}
}
