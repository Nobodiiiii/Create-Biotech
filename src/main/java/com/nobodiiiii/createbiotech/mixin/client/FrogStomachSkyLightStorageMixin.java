package com.nobodiiiii.createbiotech.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nobodiiiii.createbiotech.client.FrogStomachClientLighting;

import net.minecraft.world.level.lighting.SkyLightSectionStorage;

@Mixin(SkyLightSectionStorage.class)
abstract class FrogStomachSkyLightStorageMixin implements FrogStomachClientLighting.RawSky {
	@Shadow protected abstract int getLightValue(long pos, boolean updating);

	@Override
	public int rawSky(long pos) {
		// The raw overload resolves implicit sections without re-entering either projected read.
		return getLightValue(pos, false);
	}

	@ModifyReturnValue(method = "getLightValue(J)I", at = @At("RETURN"))
	private int createBiotech$projectSky(int original, long pos) {
		FrogStomachClientLighting lighting = ((FrogStomachClientLighting.Storage) this).createBiotech$frogStomachLighting();
		return lighting == null ? original : lighting.skyAt(pos, original);
	}
}
