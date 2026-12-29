package com.nobodiiiii.createbiotech.mixin.compat.sable;

import java.util.function.Predicate;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticJointBlock;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Keep Sable's exact block face and interpolated ray. Only the matching host
 * yields to its joint, or to construction on the rest of that same machine. */
@Mixin(GameRenderer.class)
public abstract class ProstheticPickMixin {
	@WrapOperation(method = "pick(Lnet/minecraft/world/entity/Entity;DDF)Lnet/minecraft/world/phys/HitResult;",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/projectile/ProjectileUtil;getEntityHitResult(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/Vec3;Lnet/minecraft/world/phys/AABB;Ljava/util/function/Predicate;D)Lnet/minecraft/world/phys/EntityHitResult;"))
	private EntityHitResult createBiotech$pickJoint(Entity camera, Vec3 eye, Vec3 end, AABB area,
		Predicate<Entity> filter, double distanceSqr, Operation<EntityHitResult> original,
		@Local HitResult blockHit, @Local(argsOnly = true, ordinal = 0) double blockReach) {
		if (camera instanceof Player player && blockHit instanceof BlockHitResult hit
			&& hit.getType() == HitResult.Type.BLOCK && distanceSqr < blockReach * blockReach) {
			var pos = hit.getBlockPos();
			var space = SubLevelCompat.getSpaceId(camera.level(), pos);
			if (space != null && (camera.level().getBlockState(pos).getBlock() instanceof ProstheticJointBlock
				|| ProstheticJointBlock.isBuilding(player))) {
				filter = filter.and(candidate -> {
					var host = ProstheticMounts.hostOf(candidate);
					return host == null || !host.ownsProstheticSpace(space);
				});
			}
		}
		return original.call(camera, eye, end, area, filter, distanceSqr);
	}
}
