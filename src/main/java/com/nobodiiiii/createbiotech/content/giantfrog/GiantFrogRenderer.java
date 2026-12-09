package com.nobodiiiii.createbiotech.content.giantfrog;

import java.util.Random;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.foundation.render.BlockEntityModelElement;
import com.nobodiiiii.createbiotech.foundation.render.GiantFrogVariantModel;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureModel;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureModels;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.kinetics.belt.transport.TransportedItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.foundation.render.ShadowRenderHelper;

import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.ponder.api.level.PonderLevel;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.entity.ItemRenderer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

public class GiantFrogRenderer implements BlockEntityRenderer<GiantFrogBlockEntity> {
	private final MachineCreatureModel frogModel;

	public GiantFrogRenderer(BlockEntityRendererProvider.Context context) {
		frogModel = MachineCreatureModels.frog();
	}

	@Override
	public void render(GiantFrogBlockEntity blockEntity, float partialTick, PoseStack poseStack,
		MultiBufferSource buffer, int packedLight, int packedOverlay) {
		if (!GiantFrogBlock.isMain(blockEntity.getBlockState()))
			return;

		Direction facing = getFacing(blockEntity.getBlockState());
		GiantFrogBeltExtension.Connection beltExtension = GiantFrogBeltExtension.find(blockEntity, facing);

		if (!VisualizationManager.supportsVisualization(blockEntity.getLevel())) {
			GiantFrogVisual.prepareBlockModel(frogModel, blockEntity, partialTick, beltExtension != null);
			BlockEntityModelElement.builder()
				.atLocal(0.5d, 0.0d, 0.5d)
				.rotateY(180.0f - facing.toYRot())
				.scale(-GiantFrogBlock.FROG_SCALE, -GiantFrogBlock.FROG_SCALE, GiantFrogBlock.FROG_SCALE)
				.packedLight(packedLight)
				.render(poseStack, buffer, (modelPose, modelBuffer, light) -> {
					modelPose.translate(0.0f, GiantFrogVisual.BLOCK_MODEL_Y_OFFSET, 0.0f);
					frogModel.render(modelPose, modelBuffer, light, OverlayTexture.NO_OVERLAY, 0xFFFFFFFF,
						GiantFrogVariantModel.quads(blockEntity.getBlockState().getValue(GiantFrogBlock.VARIANT),
							blockEntity.getCasing()));
				});
		}

		if (beltExtension != null)
			beltExtension.render(blockEntity, facing, poseStack, buffer, packedLight);
		renderBeltTransferItem(blockEntity, partialTick, poseStack, buffer, packedLight, packedOverlay);
	}

	private void renderBeltTransferItem(GiantFrogBlockEntity blockEntity, float partialTick, PoseStack poseStack,
		MultiBufferSource buffer, int packedLight, int packedOverlay) {
		TransportedItemStack transported = blockEntity.getBeltTransferItem();
		if (transported == null || transported.stack.isEmpty())
			return;

		ItemStack stack = transported.stack;
		Vec3 position = blockEntity.getBeltTransferPosition(partialTick);
		Vec3 worldPosition = position.add(Vec3.atLowerCornerOf(blockEntity.getBlockPos()));

		poseStack.pushPose();
		TransformStack.of(poseStack).nudge(transported.angle);
		poseStack.translate(position.x, position.y, position.z);
		poseStack.pushPose();
		poseStack.translate(0.0d, -1.0d / 8.0d + 0.005d, 0.0d);
		ShadowRenderHelper.renderShadow(poseStack, buffer, 0.75f, 0.2f);
		poseStack.popPose();

		Minecraft minecraft = Minecraft.getInstance();
		Level level = blockEntity.getLevel();
		ItemRenderer itemRenderer = minecraft.getItemRenderer();
		BakedModel bakedModel = itemRenderer.getModel(stack, level, null, 0);
		boolean blockItem = bakedModel.isGui3d();
		boolean box = PackageItem.isPackage(stack);
		boolean upright = BeltHelper.isItemUpright(stack);
		if (upright) {
			Vec3 cameraOffset = worldPosition.subtract(minecraft.gameRenderer.getMainCamera().getPosition());
			poseStack.mulPose(Axis.YP.rotation((float) (Mth.atan2(cameraOffset.x, cameraOffset.z) + Math.PI)));
			poseStack.translate(0.0d, 3.0d / 32.0d, 1.0d / 16.0d);
		}
		int itemLight = level == null ? packedLight : LevelRenderer.getLightColor(level,
			BlockPos.containing(worldPosition));
		boolean showStack = level instanceof PonderLevel
			|| minecraft.player != null && minecraft.player.getEyePosition(1.0f).distanceToSqr(worldPosition) < 16 * 16;
		int copies = showStack ? 1 + Mth.log2(stack.getCount()) / 2 : 1;
		Random random = new Random(transported.angle);
		for (int i = 0; i < copies; i++) {
			poseStack.pushPose();
			poseStack.mulPose(Axis.YP.rotationDegrees(transported.angle));
			if (!blockItem && !upright) {
				poseStack.translate(0.0d, -3.0d / 32.0d, 0.0d);
				poseStack.mulPose(Axis.XP.rotationDegrees(90.0f));
			}
			if (blockItem && !box)
				poseStack.translate(random.nextFloat() * i / 16.0f, 0, random.nextFloat() * i / 16.0f);
			if (box) {
				poseStack.translate(0.0d, 0.25d, 0.0d);
				poseStack.scale(1.5f, 1.5f, 1.5f);
			} else {
				poseStack.scale(0.5f, 0.5f, 0.5f);
			}
			itemRenderer.render(stack, ItemDisplayContext.FIXED, false, poseStack, buffer, itemLight, packedOverlay,
				bakedModel);
			poseStack.popPose();

			if (upright) {
				poseStack.translate(0.0d, 0.0d, -1.0d / 16.0d);
			} else {
				if (!blockItem)
					poseStack.mulPose(Axis.YP.rotationDegrees(10.0f));
				poseStack.translate(0.0d, blockItem ? 1.0d / 64.0d : 1.0d / 16.0d, 0.0d);
			}
		}
		poseStack.popPose();
	}

	private Direction getFacing(BlockState state) {
		return state.hasProperty(GiantFrogBlock.FACING) ? state.getValue(GiantFrogBlock.FACING) : Direction.SOUTH;
	}
}
