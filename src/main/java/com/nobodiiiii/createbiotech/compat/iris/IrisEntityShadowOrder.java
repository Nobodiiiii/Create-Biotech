package com.nobodiiiii.createbiotech.compat.iris;

import java.lang.reflect.Method;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.CreateBiotech;

import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class IrisEntityShadowOrder {
	private static final Logger LOGGER = LogUtils.getLogger();

	private IrisEntityShadowOrder() {}

	@SubscribeEvent
	public static void onClientSetup(FMLClientSetupEvent event) {
		// Iris batches world entities even with shader packs disabled.
		if (ModList.get().isLoaded("iris"))
			event.enqueueWork(() -> orderShadow(RenderType.entityShadow(
				ResourceLocation.withDefaultNamespace("textures/misc/shadow.png"))));
	}

	private static void orderShadow(RenderType shadow) {
		try {
			// Iris normally batches the ground decal with translucent geometry. Its OPAQUE_DECAL
			// phase blends the shadow onto the scene before gel shells and other transparent layers.
			Class<?> blendingStateHolder = Class.forName("net.irisshaders.batchedentityrendering.impl.BlendingStateHolder");
			Method getTransparencyType = blendingStateHolder.getMethod("getTransparencyType");
			Class<?> transparencyType = getTransparencyType.getReturnType();
			if (getTransparencyType.invoke(shadow) == transparencyType.getField("GENERAL_TRANSPARENT").get(null)) {
				blendingStateHolder.getMethod("setTransparencyType", transparencyType)
					.invoke(shadow, transparencyType.getField("OPAQUE_DECAL").get(null));
			}
		} catch (ReflectiveOperationException | IllegalArgumentException | LinkageError e) {
			LOGGER.warn("Could not order entity shadows before translucent geometry in Iris", e);
		}
	}
}
