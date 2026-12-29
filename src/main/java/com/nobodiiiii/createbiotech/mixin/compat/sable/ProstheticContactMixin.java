package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.nobodiiiii.createbiotech.content.prosthetic.SableProstheticPhysics;

import dev.ryanhcode.sable.physics.impl.rapier.RapierPhysicsPipeline;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;
import it.unimi.dsi.fastutil.ints.Int2ObjectMap;
import net.minecraft.server.level.ServerLevel;

/** Observe Rapier's existing contact report without draining its queue or changing collision effects. */
@Mixin(RapierPhysicsPipeline.class)
public abstract class ProstheticContactMixin {
	@Shadow @Final private ServerLevel level;
	@Shadow @Final private Int2ObjectMap<ServerSubLevel> activeSubLevels;

	// The normal pre-physics event precedes the application of queued forces such as propellers.
	@Inject(method = "physicsTick(D)V", at = @At("HEAD"), require = 1)
	private void createBiotech$beforeSolve(double dt, CallbackInfo ci) {
		SableProstheticPhysics.beforeSolve(level, dt);
	}

	// Sable 1.x passes a scene ID, 2.x a native handle. Both return the same 15-double records.
	@ModifyExpressionValue(method = "processCollisionEffects()V", at = {
		@At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;clearCollisions(I)[D"),
		@At(value = "INVOKE", target = "Ldev/ryanhcode/sable/physics/impl/rapier/Rapier3D;clearCollisions(J)[D")
	}, require = 1, allow = 1)
	private double[] createBiotech$reportContacts(double[] collisions) {
		SableProstheticPhysics.contacts(level, activeSubLevels, collisions);
		return collisions;
	}
}
