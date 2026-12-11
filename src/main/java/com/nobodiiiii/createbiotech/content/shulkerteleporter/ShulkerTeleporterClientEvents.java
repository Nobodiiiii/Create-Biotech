package com.nobodiiiii.createbiotech.content.shulkerteleporter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Set;

import org.slf4j.Logger;

import com.google.common.collect.MapMaker;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.trains.track.TrackBlockOutline;
import com.simibubi.create.foundation.utility.CreateLang;

import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderHighlightEvent;
import net.neoforged.neoforge.client.event.RenderLivingEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public class ShulkerTeleporterClientEvents {

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final Set<LivingEntity> FAILED_CLIPPING = Collections.newSetFromMap(new MapMaker().weakKeys().makeMap());
	private static boolean renderingClippedEntity;

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void showClipboardActions(ClientTickEvent.Post event) {
		Minecraft minecraft = Minecraft.getInstance();
		Player player = minecraft.player;
		if (player == null || minecraft.screen != null || !(minecraft.hitResult instanceof BlockHitResult hit))
			return;
		ItemStack clipboard = player.getMainHandItem();
		ShulkerTeleporterBlockEntity teleporter =
			ShulkerTeleporterClipboardHandler.getClipboardTarget(player, clipboard, hit.getBlockPos());
		if (teleporter == null)
			return;

		boolean canCopy = !teleporter.getOwnAddress().isBlank() || !teleporter.getCandidateAddresses().isEmpty();
		boolean canPaste = ShulkerTeleporterClipboardHandler.clipboardAddresses(clipboard).findFirst().isPresent();
		if (!canCopy && !canPaste)
			return;
		List<MutableComponent> tip = new ArrayList<>();
		tip.add(CreateLang.translateDirect("clipboard.actions"));
		if (canCopy)
			tip.add(CreateLang.translateDirect("clipboard.to_copy", Component.keybind("key.use")));
		if (canPaste)
			tip.add(CreateLang.translateDirect("clipboard.to_paste", Component.keybind("key.attack")));
		CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(tip);
	}

	@SubscribeEvent
	public static void highlightClipboardTarget(RenderHighlightEvent.Block event) {
		Player player = Minecraft.getInstance().player;
		BlockPos pos = event.getTarget().getBlockPos();
		if (player == null
			|| ShulkerTeleporterClipboardHandler.getClipboardTarget(player, player.getMainHandItem(), pos) == null)
			return;
		Level level = player.level();
		VoxelShape shape = level.getBlockState(pos).getShape(level, pos);
		if (shape.isEmpty())
			return;

		Vec3 offset = Vec3.atLowerCornerOf(pos).subtract(event.getCamera().getPosition());
		PoseStack pose = event.getPoseStack();
		pose.pushPose();
		pose.translate(offset.x, offset.y, offset.z);
		TrackBlockOutline.renderShape(shape, pose, event.getMultiBufferSource().getBuffer(RenderType.lines()), true);
		pose.popPose();
		event.setCanceled(true);
	}

	@SubscribeEvent
	public static void clipPlayerAboveClosingShell(RenderPlayerEvent.Pre event) {
		if (!(event.getEntity() instanceof AbstractClientPlayer player))
			return;
		Minecraft minecraft = Minecraft.getInstance();
		if (player == minecraft.player && minecraft.options.getCameraType() == CameraType.FIRST_PERSON)
			return;
		if (renderClipped(player, event.getRenderer(), event.getPartialTick(), event.getPoseStack(),
			event.getMultiBufferSource(), event.getPackedLight()))
			event.setCanceled(true);
	}

	@SubscribeEvent
	public static <T extends LivingEntity, M extends EntityModel<T>> void clipLivingEntityAboveClosingShell(
		RenderLivingEvent.Pre<T, M> event) {
		if (event.getEntity() instanceof Player)
			return;
		@SuppressWarnings("unchecked")
		T entity = (T) event.getEntity();
		if (renderClipped(entity, event.getRenderer(), event.getPartialTick(), event.getPoseStack(),
			event.getMultiBufferSource(), event.getPackedLight()))
			event.setCanceled(true);
	}

	private static <T extends LivingEntity> boolean renderClipped(T entity, LivingEntityRenderer<T, ?> renderer,
		float partialTick, PoseStack poseStack, MultiBufferSource bufferSource, int packedLight) {
		if (renderingClippedEntity || !CBConfigs.CLIENT_SPEC.isLoaded()
			|| !CBConfigs.CLIENT.enableShulkerTeleporterPlayerClipping.get())
			return false;
		ShulkerTeleporterBlockEntity teleporter = findRelevantTeleporter(entity, partialTick);
		if (teleporter == null || FAILED_CLIPPING.contains(entity)
			|| SubLevelCompat.getContaining(entity.level(), teleporter.getBlockPos()) != null)
			return false;

		// LevelRenderer submits camera-relative world coordinates. View rotation is applied at draw time.
		double cameraY = Minecraft.getInstance().gameRenderer.getMainCamera().getPosition().y;
		double clipY = teleporter.getTopShellTopY(partialTick) - cameraY;
		MultiBufferSource clippedBuffer = type -> {
			VertexConsumer consumer = bufferSource.getBuffer(type);
			return type.mode() == VertexFormat.Mode.QUADS ? new YClippingVertexConsumer(consumer, clipY) : consumer;
		};
		float yaw = Mth.lerp(partialTick, entity.yRotO, entity.getYRot());
		// A failed layer can leave unbalanced poses. Keep the original stack usable for the fallback render.
		PoseStack clippedPose = new PoseStack();
		clippedPose.mulPose(poseStack.last().pose());
		try {
			renderingClippedEntity = true;
			renderer.render(entity, yaw, partialTick, clippedPose, clippedBuffer, packedLight);
			return true;
		} catch (RuntimeException exception) {
			FAILED_CLIPPING.add(entity);
			LOGGER.warn("Could not clip {} at shulker teleporter {}", entity, teleporter.getBlockPos(), exception);
			return false;
		} finally {
			renderingClippedEntity = false;
		}
	}

	public static Vec3 getFirstPersonCameraOffset(Player player, float partialTick) {
		ShulkerTeleporterBlockEntity teleporter = findRelevantTeleporter(player, partialTick);
		if (teleporter == null)
			return Vec3.ZERO;
		double localYOffset =
			teleporter.getTopShellYOffset(partialTick) - ShulkerTeleporterBlockEntity.TOP_SHELL_OPEN_Y;
		return SubLevelCompat.localOffsetToRenderWorld(player.level(), teleporter.getBlockPos(),
			new Vec3(0.0d, localYOffset, 0.0d), partialTick);
	}

	private static ShulkerTeleporterBlockEntity findRelevantTeleporter(LivingEntity entity, float partialTick) {
		Level level = entity.level();
		ShulkerTeleporterBlockEntity best = null;
		float bestProgress = 0.0f;
		for (BlockPos pos : ShulkerTeleporterBlockEntity.activeClientTeleporters(level)) {
			BlockEntity blockEntity = level.getBlockEntity(pos);
			if (!(blockEntity instanceof ShulkerTeleporterBlockEntity teleporter))
				continue;
			float progress = teleporter.getClosingProgress(partialTick);
			if (progress <= 0)
				continue;
			if (!teleporter.isEntityInTeleportArea(entity))
				continue;
			if (best == null || progress > bestProgress) {
				best = teleporter;
				bestProgress = progress;
			}
		}
		return best;
	}

	@SubscribeEvent
	public static void clearActiveTeleporters(LevelEvent.Unload event) {
		if (event.getLevel() instanceof Level level && level.isClientSide())
			ShulkerTeleporterBlockEntity.clearActiveClientTeleporters(level);
	}

	private static class YClippingVertexConsumer implements VertexConsumer {
		private final VertexConsumer wrapped;
		private final double clipY;
		private final List<ClippedVertex> quad = new ArrayList<>(4);
		private ClippedVertex current = new ClippedVertex();

		private YClippingVertexConsumer(VertexConsumer wrapped, double clipY) {
			this.wrapped = wrapped;
			this.clipY = clipY;
		}

		@Override
		public VertexConsumer addVertex(float x, float y, float z) {
			current = new ClippedVertex();
			current.x = x;
			current.y = y;
			current.z = z;
			return this;
		}

		@Override
		public VertexConsumer setColor(int red, int green, int blue, int alpha) {
			current.red = red;
			current.green = green;
			current.blue = blue;
			current.alpha = alpha;
			return this;
		}

		@Override
		public VertexConsumer setUv(float u, float v) {
			current.u = u;
			current.v = v;
			return this;
		}

		@Override
		public VertexConsumer setUv1(int u, int v) {
			current.overlay = u | v << 16;
			return this;
		}

		@Override
		public VertexConsumer setUv2(int u, int v) {
			current.light = u | v << 16;
			return this;
		}

		@Override
		public VertexConsumer setNormal(float x, float y, float z) {
			current.normalX = x;
			current.normalY = y;
			current.normalZ = z;
			quad.add(current.copy());
			if (quad.size() < 4)
				return this;
			emitClippedQuad(quad);
			quad.clear();
			return this;
		}

		private void emitClippedQuad(List<ClippedVertex> source) {
			List<ClippedVertex> clipped = clip(source);
			if (clipped.size() < 3)
				return;
			for (int i = 1; i < clipped.size() - 1; i++)
				emitDegenerateQuad(clipped.get(0), clipped.get(i), clipped.get(i + 1));
		}

		private List<ClippedVertex> clip(List<ClippedVertex> source) {
			List<ClippedVertex> result = new ArrayList<>();
			for (int i = 0; i < source.size(); i++) {
				ClippedVertex current = source.get(i);
				ClippedVertex previous = source.get((i + source.size() - 1) % source.size());
				double currentDistance = current.y - clipY;
				double previousDistance = previous.y - clipY;
				boolean currentInside = currentDistance <= 0;
				boolean previousInside = previousDistance <= 0;

				if (currentInside != previousInside)
					result.add(ClippedVertex.lerp(previous, current,
						-previousDistance / (currentDistance - previousDistance)));
				if (currentInside)
					result.add(current);
			}
			return result;
		}

		private void emitDegenerateQuad(ClippedVertex a, ClippedVertex b, ClippedVertex c) {
			emit(a);
			emit(b);
			emit(c);
			emit(c);
		}

		private void emit(ClippedVertex vertex) {
			wrapped.addVertex((float) vertex.x, (float) vertex.y, (float) vertex.z)
				.setColor(vertex.red, vertex.green, vertex.blue, vertex.alpha)
				.setUv(vertex.u, vertex.v)
				.setOverlay(vertex.overlay)
				.setLight(vertex.light)
				.setNormal(vertex.normalX, vertex.normalY, vertex.normalZ);
		}
	}

	private static class ClippedVertex {
		private double x;
		private double y;
		private double z;
		private int red = 255;
		private int green = 255;
		private int blue = 255;
		private int alpha = 255;
		private float u;
		private float v;
		private int overlay;
		private int light;
		private float normalX;
		private float normalY = 1;
		private float normalZ;

		private ClippedVertex copy() {
			ClippedVertex copy = new ClippedVertex();
			copy.x = x;
			copy.y = y;
			copy.z = z;
			copy.red = red;
			copy.green = green;
			copy.blue = blue;
			copy.alpha = alpha;
			copy.u = u;
			copy.v = v;
			copy.overlay = overlay;
			copy.light = light;
			copy.normalX = normalX;
			copy.normalY = normalY;
			copy.normalZ = normalZ;
			return copy;
		}

		private static ClippedVertex lerp(ClippedVertex from, ClippedVertex to, double t) {
			ClippedVertex result = new ClippedVertex();
			result.x = Mth.lerp(t, from.x, to.x);
			result.y = Mth.lerp(t, from.y, to.y);
			result.z = Mth.lerp(t, from.z, to.z);
			result.red = Mth.floor(Mth.lerp(t, from.red, to.red));
			result.green = Mth.floor(Mth.lerp(t, from.green, to.green));
			result.blue = Mth.floor(Mth.lerp(t, from.blue, to.blue));
			result.alpha = Mth.floor(Mth.lerp(t, from.alpha, to.alpha));
			result.u = (float) Mth.lerp(t, from.u, to.u);
			result.v = (float) Mth.lerp(t, from.v, to.v);
			result.overlay = from.overlay;
			result.light = from.light;
			result.normalX = (float) Mth.lerp(t, from.normalX, to.normalX);
			result.normalY = (float) Mth.lerp(t, from.normalY, to.normalY);
			result.normalZ = (float) Mth.lerp(t, from.normalZ, to.normalZ);
			return result;
		}
	}

	private ShulkerTeleporterClientEvents() {}
}
