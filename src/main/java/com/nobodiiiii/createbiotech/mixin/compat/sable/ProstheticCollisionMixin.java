package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.EntityMovementExtension;
import dev.ryanhcode.sable.mixinterface.entity.entity_sublevel_collision.LivingEntityMovementExtension;
import dev.ryanhcode.sable.sublevel.SubLevel;
import dev.ryanhcode.sable.sublevel.entity_collision.SubLevelEntityCollision;
import it.unimi.dsi.fastutil.objects.ObjectSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.phys.Vec3;

/** Filter the pair before Sable generates contacts, landing flags, platform carry and impact damage. */
@Mixin(SubLevelEntityCollision.class)
public abstract class ProstheticCollisionMixin {
	// Sable snapshots the inherited velocity before calling collide. Clear that argument as well
	// as the carrier state if this host was already standing on the machine at attachment time.
	@ModifyVariable(method = "collide", at = @At("HEAD"), argsOnly = true, ordinal = 1)
	private static Vec3 createBiotech$releaseOwnCarrier(Vec3 inherited, @Local(argsOnly = true) Entity entity) {
		if (!(entity instanceof SlimeBionicEntity host) || !(entity instanceof EntityMovementExtension movement))
			return inherited;
		SubLevel tracked = movement.sable$getTrackingSubLevel();
		boolean lastWasOwn = host.ownsProstheticSpace(movement.sable$getLastTrackingSubLevelID());
		if (lastWasOwn) movement.sable$setLastTrackingSubLevelID(null);
		if (tracked == null ? !lastWasOwn : !host.ownsProstheticSpace(tracked.getUniqueId()))
			return inherited;

		movement.sable$setTrackingSubLevel(null);
		if (entity instanceof LivingEntityMovementExtension living)
			living.sable$getInheritedVelocity().zero();
		return Vec3.ZERO;
	}

	// Both the broad-phase candidates and an existing carrier are inserted into this private set.
	@WrapOperation(method = "collide", at = @At(value = "INVOKE",
		target = "Lit/unimi/dsi/fastutil/objects/ObjectSet;add(Ljava/lang/Object;)Z"), require = 1)
	private static boolean createBiotech$ignoreOwnLimb(ObjectSet<?> candidates, Object candidate,
		Operation<Boolean> original, @Local(argsOnly = true) Entity entity) {
		if (entity instanceof SlimeBionicEntity host && candidate instanceof SubLevel body
			&& host.ownsProstheticSpace(body.getUniqueId()))
			return false;
		return original.call(candidates, candidate);
	}
}
