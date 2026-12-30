package com.nobodiiiii.createbiotech.content.largeculturechamber;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.simibubi.create.foundation.item.render.CustomRenderedItemModel;
import com.simibubi.create.foundation.item.render.CustomRenderedItemModelRenderer;
import com.simibubi.create.foundation.item.render.PartialItemModelRenderer;

import net.createmod.catnip.animation.AnimationTickHolder;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

public final class CultureChamberCoreItemRenderer extends CustomRenderedItemModelRenderer {
	private static final ItemStack TOTEM = new ItemStack(Items.TOTEM_OF_UNDYING);

	@Override
	protected void render(ItemStack stack, CustomRenderedItemModel model, PartialItemModelRenderer renderer,
		ItemDisplayContext context, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		renderer.render(model.getOriginalModel(), light);
		renderTotem(Minecraft.getInstance().level, pose, buffer, light, overlay);
	}

	/** Both the placed block and its item supply a pose centered on the core, with the window to the north. */
	static void renderTotem(@Nullable Level level, PoseStack pose, MultiBufferSource buffer, int light, int overlay) {
		float time = level == null ? AnimationTickHolder.getRenderTime() : AnimationTickHolder.getRenderTime(level);
		float bob = .5f * Mth.sin(time * .1f);
		pose.pushPose();
		try {
			// GROUND raises the sprite 2 px, minus .25 px for its blank top row.
			// Center the totem at z = 5 px between the flush glass and the back plate at z = 10 px.
			pose.translate(0, (bob - 1.75f) / 16, (5 - 8) / 16f);
			pose.mulPose(Axis.YP.rotationDegrees(180));
			Minecraft.getInstance().getItemRenderer().renderStatic(TOTEM, ItemDisplayContext.GROUND,
				light, overlay, pose, buffer, level, 0);
		} finally {
			pose.popPose();
		}
	}
}
