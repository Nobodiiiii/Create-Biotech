package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nobodiiiii.createbiotech.content.prosthetic.SableProstheticPhysics;

import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;

/** Observe Rapier's existing contact report without draining its queue or changing collision effects. */
@Mixin(targets = "dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline")
public abstract class ProstheticContactMixin {
	@Shadow @Final private ServerLevel level;
	@Shadow @Final private Int2ObjectMap<ServerSubLevel> activeSubLevels;

	// The solver already transfers momentum. Read contacts only for support and sensors.
	@ModifyExpressionValue(method = "processCollisionEffects()V", at = @At(value = "INVOKE",
		target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;clearCollisions(J)[D"), require = 1)
	private double[] createBiotech$reportContacts(double[] collisions) {
		SableProstheticPhysics.contacts(level, activeSubLevels, collisions);
		return collisions;
	}
}
