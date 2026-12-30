package com.nobodiiiii.createbiotech.compat.curios;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.HeadedModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.RenderLayerParent;
import net.minecraft.client.renderer.entity.layers.CustomHeadLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ArmorItem;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;
import top.theillusivec4.curios.api.SlotContext;
import top.theillusivec4.curios.api.client.CuriosRendererRegistry;
import top.theillusivec4.curios.api.client.ICurioRenderer;

@OnlyIn(Dist.CLIENT)
public final class MonocleCurioRenderer implements ICurioRenderer {
	public static void register() {
		CuriosRendererRegistry.register(CBItems.MONOCLE.get(), MonocleCurioRenderer::new);
	}

	@Override
	public <T extends LivingEntity, M extends EntityModel<T>> void render(ItemStack stack, SlotContext slot,
		PoseStack pose, RenderLayerParent<T, M> parent, MultiBufferSource buffers, int light, float limbSwing,
		float limbSwingAmount, float partialTicks, float ageInTicks, float netHeadYaw, float headPitch) {
		LivingEntity wearer = slot.entity();
		ItemStack head = wearer.getItemBySlot(EquipmentSlot.HEAD);
		if (head.is(CBItems.MONOCLE.get()) || !(parent.getModel() instanceof HeadedModel model))
			return;

		pose.pushPose();
		model.getHead().translateAndRotate(pose);
		// Clear the helmet's outer layer without flipping the lens to the other eye.
		if (head.getItem() instanceof ArmorItem)
			pose.translate(0, 0, -1 / 16f);
		CustomHeadLayer.translateToHead(pose, false);
		Minecraft.getInstance().getItemRenderer().renderStatic(stack, ItemDisplayContext.HEAD, light,
			OverlayTexture.NO_OVERLAY, pose, buffers, wearer.level(), wearer.getId());
		pose.popPose();
	}
}
