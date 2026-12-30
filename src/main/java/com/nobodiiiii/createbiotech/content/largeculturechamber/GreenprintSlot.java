package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;

import net.createmod.catnip.outliner.Outliner;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class GreenprintSlot extends ValueBoxTransform {
	private static final float TILT = 22.5f;
	private static final double HALF_SIZE = 4 / 16d;
	// greenprint.json rotates the sheet around the bottom edge of the backing.
	private static final Vec3 CENTER = new Vec3(.5, 7 / 16d, 15 / 16d)
		.add(new Vec3(0, HALF_SIZE, .5 / 16d).xRot(TILT * Mth.DEG_TO_RAD));
	private static final AABB BOUNDS = new AABB(Vec3.ZERO, Vec3.ZERO).inflate(HALF_SIZE);
	private static final GreenprintSlot EMPTY = new GreenprintSlot(4);
	private static final GreenprintSlot OCCUPIED = new GreenprintSlot(6);

	private final float outlineScale;

	private GreenprintSlot(int iconWidth) {
		// Fit both of Create's filter outlines to the same eight-pixel sheet.
		outlineScale = 8f / iconWidth;
	}

	@SubscribeEvent
	public static void tick(ClientTickEvent.Post event) {
		ValueBox box = hoveredSlot(Minecraft.getInstance());
		if (box == null)
			Outliner.getInstance().remove(GreenprintSlot.class);
		else
			Outliner.getInstance().showOutline(GreenprintSlot.class, box);
	}

	@Nullable
	private static ValueBox hoveredSlot(Minecraft mc) {
		if (mc.level == null || mc.player == null || mc.screen != null || mc.options.hideGui
			|| mc.player.isShiftKeyDown() || mc.player.isSpectator() || !mc.player.mayBuild()
			|| !(mc.hitResult instanceof BlockHitResult hit) || hit.getType() != HitResult.Type.BLOCK)
			return null;
		BlockPos pos = hit.getBlockPos();
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof LargeCultureChamberBlock)
			|| state.getValue(LargeCultureChamberBlock.PART) != ChamberAssembly.FRONT
			|| !EMPTY.testHit(mc.level, pos, state, hit.getLocation().subtract(Vec3.atLowerCornerOf(pos))))
			return null;
		var controller = LargeCultureChamberBlock.controller(mc.level, pos, state);
		if (controller == null || !controller.canExchangeGreenprint())
			return null;
		ItemStack stack = controller.greenprint();
		return new ValueBox.ItemValueBox(CommonComponents.EMPTY, BOUNDS, pos, stack, null)
			.transform(stack.isEmpty() ? EMPTY : OCCUPIED);
	}

	@Override
	public boolean testHit(LevelAccessor level, BlockPos pos, BlockState state, Vec3 localHit) {
		// The selection shape is upright. Continue the pick ray to the tilted sheet.
		var camera = Minecraft.getInstance().getCameraEntity();
		if (camera == null)
			return false;
		float yaw = state.getValue(LargeCultureChamberBlock.FACING).toYRot() * Mth.DEG_TO_RAD;
		Vec3 look = camera.getViewVector(1).yRot(yaw).xRot(-TILT * Mth.DEG_TO_RAD);
		if (look.z >= 0)
			return false;
		Vec3 hit = localHit.subtract(getLocalOffset(level, pos, state)).yRot(yaw).xRot(-TILT * Mth.DEG_TO_RAD);
		Vec3 point = hit.subtract(look.scale(hit.z / look.z));
		return Math.abs(point.x) <= HALF_SIZE && Math.abs(point.y) <= HALF_SIZE;
	}

	@Override
	public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
		return rotateHorizontally(state, CENTER);
	}

	@Override
	public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack pose) {
		// ValueBox faces local -Z. Keep the corners above the two retaining clips.
		pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(LargeCultureChamberBlock.FACING).toYRot()));
		pose.mulPose(Axis.XP.rotationDegrees(TILT));
		pose.translate(0, 0, -.75 / 16d);
		pose.scale(outlineScale, outlineScale, 1);
	}
}
