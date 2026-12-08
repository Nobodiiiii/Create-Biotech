package com.nobodiiiii.createbiotech.content.buttercat.block;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.client.ButterCatPartials;
import com.nobodiiiii.createbiotech.mixin.client.LevelRendererAccessor;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.engine_room.flywheel.api.visualization.VisualizationManager;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import dev.engine_room.flywheel.lib.visualization.VisualizationHelper;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.math.AngleHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Direction.Axis;
import net.minecraft.core.Direction.AxisDirection;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

import static net.minecraft.world.level.block.state.properties.BlockStateProperties.HORIZONTAL_FACING;

public class ButterCatEngineRenderer  extends KineticBlockEntityRenderer<ButterCatEngineBlockEntity> {
    public ButterCatEngineRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    public boolean shouldRenderOffScreen(ButterCatEngineBlockEntity be) {
        return false;
    }
    @Override
    protected BlockState getRenderedBlockState(ButterCatEngineBlockEntity be) {
        return shaft(getRotationAxisOf(be));
    }


    @Override
    protected void renderSafe(ButterCatEngineBlockEntity be, float partialTicks, PoseStack ms, MultiBufferSource buffer, int light, int overlay) {
        if (VisualizationManager.supportsVisualization(be.getLevel())
            && VisualizationHelper.skipVanillaRender(be))
            return;

        BlockState shaftState = getRenderedBlockState(be);
        renderRotatingBuffer(be, getRotatedModel(be, shaftState), ms,
            buffer.getBuffer(getRenderType(be, shaftState)), light);

        Axis axis = getRotationAxisOf(be);
        float degree = getAttachmentAngleForBe(be, be.getBlockPos(), axis, partialTicks);
        renderAttachments(be, ms, buffer, light, overlay, degree);
    }

    public static void renderAttachments(ButterCatEngineBlockEntity be, PoseStack pose, MultiBufferSource buffer,
        int light, int overlay, float angle) {
        Direction facing = be.getBlockState().getValue(HORIZONTAL_FACING);
        Direction shaftAxis = Direction.get(AxisDirection.POSITIVE, facing.getAxis());
        pose.pushPose();
        TransformStack.of(pose).center()
            .rotateDegrees(angle, shaftAxis)
            .rotateYDegrees(AngleHelper.horizontalAngle(facing))
            .uncenter();
        var renderer = Minecraft.getInstance().getItemRenderer();
        renderer.renderModelLists(ButterCatPartials.getCatModel(be.getCatVariant()).get(), ItemStack.EMPTY,
            light, overlay, pose, buffer.getBuffer(Sheets.cutoutBlockSheet()));
        var solid = buffer.getBuffer(Sheets.solidBlockSheet());
        renderer.renderModelLists(ButterCatPartials.getButterModel(be.isInfinite(), be.getButterLevel()).get(),
            ItemStack.EMPTY, light, overlay, pose, solid);
        renderer.renderModelLists(ButterCatPartials.getBreadModel(be.hasBread()).get(), ItemStack.EMPTY,
            light, overlay, pose, solid);
        renderer.renderModelLists(ButterCatPartials.getRopeModel(be.hasBread()).get(), ItemStack.EMPTY,
            light, overlay, pose, solid);
        pose.popPose();
    }

    static float getAttachmentAngleForBe(ButterCatEngineBlockEntity be, BlockPos pos, Axis axis, float partialTicks) {
        float time = getKineticRenderTicks(be.getLevel(), partialTicks);
        return (time * be.getSpeed() * 3f / 10 + getAttachmentRotationOffsetForBe(be, pos, axis)) % 360;
    }

    static float getAttachmentRotationOffsetForBe(ButterCatEngineBlockEntity be, BlockPos pos, Axis axis) {
        return getRotationOffsetForPosition(be, pos, axis) + be.getAttachmentRotationOffset();
    }

    static float getKineticRenderTicks(Level level, float partialTicks) {
        if (level != null && VisualizationManager.supportsVisualization(level)
            && Minecraft.getInstance().levelRenderer instanceof LevelRendererAccessor accessor)
            return accessor.create_biotech$getTicks() + partialTicks;
        return AnimationTickHolder.getRenderTime(level);
    }

}

