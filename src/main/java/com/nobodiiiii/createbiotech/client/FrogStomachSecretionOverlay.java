package com.nobodiiiii.createbiotech.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.nobodiiiii.createbiotech.registry.CBBlocks;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

final class FrogStomachSecretionOverlay {
	private static final float OPACITY = 0.65F;

	private FrogStomachSecretionOverlay() {}

	static void render(GuiGraphics graphics, DeltaTracker partialTick) {
		Minecraft minecraft = Minecraft.getInstance();
		if (minecraft.level == null || minecraft.player == null || minecraft.player.isSpectator())
			return;

		BlockPos pos = minecraft.gameRenderer.getMainCamera().getBlockPosition();
		BlockState state = minecraft.level.getBlockState(pos);
		if (!state.is(CBBlocks.FROG_STOMACH_SECRETION.get()))
			return;

		TextureAtlasSprite texture = minecraft.getBlockRenderer().getBlockModelShaper().getTexture(state, minecraft.level, pos);
		float brightness = LightTexture.getBrightness(minecraft.level.dimensionType(), minecraft.level.getMaxLocalRawBrightness(pos));
		RenderSystem.disableDepthTest();
		try {
			graphics.blit(0, 0, 0, graphics.guiWidth(), graphics.guiHeight(), texture, brightness, brightness, brightness, OPACITY);
		} finally {
			RenderSystem.enableDepthTest();
		}
	}
}
