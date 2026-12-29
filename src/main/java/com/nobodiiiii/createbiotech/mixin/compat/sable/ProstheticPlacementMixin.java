package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.EntityGetter;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Sable overwrites this test to project entities into plot space. Keep its
 * intersection tests and every other entity's obstruction on both logical sides. */
@Mixin(value = EntityGetter.class, priority = 1100)
public interface ProstheticPlacementMixin {
	@WrapOperation(method = "isUnobstructed(Lnet/minecraft/world/entity/Entity;Lnet/minecraft/world/phys/shapes/VoxelShape;)Z",
		at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/Entity;blocksBuilding:Z"))
	private boolean createBiotech$allowOwnMachine(Entity candidate, Operation<Boolean> original,
		@Local(argsOnly = true) Entity excluded, @Local(argsOnly = true) VoxelShape placement) {
		boolean blocks = original.call(candidate);
		if (!blocks || excluded != null) return blocks;
		var host = ProstheticMounts.hostOf(candidate);
		if (host == null) return true;
		var pos = BlockPos.containing(placement.bounds().getCenter());
		return !host.ownsProstheticSpace(SubLevelCompat.getSpaceId(host.level(), pos));
	}
}
