package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;

import net.createmod.catnip.outliner.Outliner;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.world.InteractionHand;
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
import net.neoforged.neoforge.client.event.InputEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class GreenprintSlot extends ValueBoxTransform {
	private static final AABB BOUNDS = new AABB(Vec3.ZERO, Vec3.ZERO).inflate(GreenprintHolder.HALF_SIZE);
	private static final GreenprintSlot EMPTY = new GreenprintSlot(4, GreenprintHolder.BACKING);
	private static final GreenprintSlot OCCUPIED = new GreenprintSlot(6, GreenprintHolder.PAPER);
	@Nullable
	private static BlockPos highlighted;

	private final Vec3 center;
	private final float outlineScale;

	private GreenprintSlot(int iconWidth, Vec3 center) {
		this.center = center;
		// Fit both of Create's filter outlines to the same eight-pixel sheet.
		outlineScale = 8f / iconWidth;
	}

	@SubscribeEvent
	public static void tick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen == null && !mc.options.hideGui && mc.hitResult instanceof BlockHitResult hit) {
			var controller = target(mc, hit);
			if (controller != null) {
				highlighted = hit.getBlockPos();
				ItemStack stack = controller.greenprint();
				GreenprintSlot slot = stack.isEmpty() ? EMPTY : OCCUPIED;
				ValueBox box = new ValueBox.ItemValueBox(CommonComponents.EMPTY, BOUNDS, highlighted, stack, null);
				Outliner.getInstance().showOutline(GreenprintSlot.class, box.transform(slot));
				return;
			}
		}
		highlighted = null;
		Outliner.getInstance().remove(GreenprintSlot.class);
	}

	// Block use packets are sent even on a client-side miss. Stop an unlit click before that point.
	@SubscribeEvent
	public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
		Minecraft mc = Minecraft.getInstance();
		if (!event.isUseItem() || mc.player == null || !(mc.hitResult instanceof BlockHitResult hit)
			|| mc.screen == null && !mc.options.hideGui && hit.getBlockPos().equals(highlighted))
			return;
		ItemStack held = mc.player.getItemInHand(event.getHand());
		boolean remove = event.getHand() == InteractionHand.MAIN_HAND && held.isEmpty();
		if (!remove && !GreenprintItem.isBound(held))
			return;
		var controller = target(mc, hit);
		if (controller == null || remove && controller.greenprint().isEmpty())
			return;
		event.setSwingHand(false);
		event.setCanceled(true);
	}

	@Nullable
	private static LargeCultureChamberBlockEntity target(Minecraft mc, BlockHitResult hit) {
		if (mc.level == null || mc.player == null || hit.getType() != HitResult.Type.BLOCK)
			return null;
		BlockPos pos = hit.getBlockPos();
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof LargeCultureChamberBlock)
			|| state.getValue(LargeCultureChamberBlock.PART) != ChamberAssembly.FRONT)
			return null;
		var controller = LargeCultureChamberBlock.controller(mc.level, pos, state);
		return controller != null && GreenprintHolder.isTargeted(state, mc.player, hit, controller) ? controller : null;
	}

	@Override
	public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
		return rotateHorizontally(state, center);
	}

	@Override
	public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack pose) {
		pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(LargeCultureChamberBlock.FACING).toYRot()));
		pose.mulPose(Axis.XP.rotationDegrees(GreenprintHolder.TILT));
		// Reduce ValueBox's half-pixel lift to a small bias against z-fighting.
		pose.scale(outlineScale, outlineScale, 1 / 16f);
	}
}
