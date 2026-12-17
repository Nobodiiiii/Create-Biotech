package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayList;
import java.util.List;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerClipboardHandler;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.track.TrackBlockOutline;
import com.simibubi.create.foundation.utility.CreateLang;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class ComputerClipboardClient {
	private static final String PREFIX = "create_biotech.biocomputing.clipboard.";

	private ComputerClipboardClient() {}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void showActions(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		Player player = mc.player;
		if (player == null || mc.screen != null || !(mc.hitResult instanceof BlockHitResult hit))
			return;
		ComputerBlockEntity computer = ComputerClipboardHandler.target(player, player.getMainHandItem(), hit.getBlockPos());
		if (computer == null)
			return;
		List<MutableComponent> tip = new ArrayList<>();
		tip.add(CreateLang.translateDirect("clipboard.actions"));
		tip.add(Component.translatable(PREFIX + "copy", Component.keybind("key.use")));
		if (ComputerClipboardHandler.hasProgram(player.getMainHandItem())) {
			int count = computer.clientComputerCount();
			Component attack = Component.keybind("key.attack");
			tip.add(count > 1 ? Component.translatable(PREFIX + "paste_group", attack, count)
				: Component.translatable(PREFIX + "paste", attack));
		}
		CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(tip);
	}

	@SubscribeEvent
	public static void highlight(RenderHighlightEvent.Block event) {
		Player player = Minecraft.getInstance().player;
		if (player == null)
			return;
		ComputerBlockEntity computer = ComputerClipboardHandler.target(player, player.getMainHandItem(), event.getTarget().getBlockPos());
		if (computer == null)
			return;
		Level level = player.level();
		BlockPos lower = computer.getBlockPos();
		BlockPos upper = lower.above();
		Vec3 offset = Vec3.atLowerCornerOf(lower).subtract(event.getCamera().getPosition());
		PoseStack pose = event.getPoseStack();
		VertexConsumer lines = event.getMultiBufferSource().getBuffer(RenderType.lines());
		pose.pushPose();
		pose.translate(offset.x, offset.y, offset.z);
		TrackBlockOutline.renderShape(level.getBlockState(lower).getShape(level, lower), pose, lines, true);
		pose.translate(0, 1, 0);
		TrackBlockOutline.renderShape(level.getBlockState(upper).getShape(level, upper), pose, lines, true);
		pose.popPose();
		event.setCanceled(true);
	}
}
