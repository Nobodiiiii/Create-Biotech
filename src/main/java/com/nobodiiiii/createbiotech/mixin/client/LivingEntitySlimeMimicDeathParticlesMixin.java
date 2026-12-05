package com.nobodiiiii.createbiotech.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicHandler;

import net.minecraft.world.entity.LivingEntity;

@Mixin(LivingEntity.class)
public abstract class LivingEntitySlimeMimicDeathParticlesMixin {
	@Inject(method = "makePoofParticles()V", at = @At("HEAD"), cancellable = true, require = 0)
	private void createBiotech$skipMimicDeathPoof(CallbackInfo ci) {
		LivingEntity entity = (LivingEntity) (Object) this;
		if (entity.isDeadOrDying() && SlimeMimicHandler.usesMimicDeath(entity))
			ci.cancel();
	}
}
