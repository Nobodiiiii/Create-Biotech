package com.nobodiiiii.createbiotech.mixin.client;

import javax.annotation.Nullable;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.nobodiiiii.createbiotech.client.FrogStomachClientLighting;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachDimensions;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.chunk.DataLayer;
import net.minecraft.world.level.chunk.LightChunkGetter;
import net.minecraft.world.level.lighting.DataLayerStorageMap;
import net.minecraft.world.level.lighting.LayerLightSectionStorage;

@Mixin(LayerLightSectionStorage.class)
abstract class FrogStomachLightSectionStorageMixin implements FrogStomachClientLighting.Storage {
	@Shadow protected volatile DataLayerStorageMap<?> visibleSectionData;

	@Unique @Nullable private ClientLevel createBiotech$frogStomachLevel;

	@Inject(method = "<init>", at = @At("RETURN"))
	private void createBiotech$bindLevel(LightLayer layer, LightChunkGetter chunks, DataLayerStorageMap<?> data,
		CallbackInfo ci) {
		if (layer == LightLayer.SKY && chunks.getLevel() instanceof ClientLevel level
			&& level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			createBiotech$frogStomachLevel = level;
	}

	@Override
	@Nullable
	public FrogStomachClientLighting createBiotech$frogStomachLighting() {
		ClientLevel level = createBiotech$frogStomachLevel;
		return level == null ? null : FrogStomachClientLighting.forLevel(level);
	}

	@ModifyReturnValue(method = "getDataLayerData(J)Lnet/minecraft/world/level/chunk/DataLayer;", at = @At("RETURN"))
	@Nullable
	private DataLayer createBiotech$projectSection(@Nullable DataLayer original, long section) {
		FrogStomachClientLighting lighting = createBiotech$frogStomachLighting();
		if (lighting == null || !((Object) this instanceof FrogStomachClientLighting.RawSky sampler))
			return original;
		return lighting.skySection(section, original, visibleSectionData, sampler);
	}
}
