package com.nobodiiiii.createbiotech.mixin.compat.sable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.network.protocol.game.ServerboundMoveVehiclePacket;
import net.minecraft.server.network.ServerGamePacketListenerImpl;

/** Steering remains vanilla. A late absolute vehicle packet from the previous ownership
 * mode cannot overwrite the transform of an already active physical skeleton. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ProstheticVehicleMixin {
	@Inject(method = "handleMoveVehicle", at = @At(value = "INVOKE",
		target = "Lnet/minecraft/world/entity/Entity;getControllingPassenger()Lnet/minecraft/world/entity/LivingEntity;"),
		cancellable = true)
	private void createBiotech$physicalVehicle(ServerboundMoveVehiclePacket packet, CallbackInfo ci) {
		var player = ((ServerGamePacketListenerImpl) (Object) this).player;
		if (player.getRootVehicle() instanceof SlimeBionicEntity host && host.hasPhysicalSkeleton())
			ci.cancel();
	}
}
