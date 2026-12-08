package com.nobodiiiii.createbiotech.content.slimearmor;

import java.util.Map;
import java.util.WeakHashMap;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.foundation.render.EntityRenderHelper;

import net.minecraft.SharedConstants;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

import org.jetbrains.annotations.Nullable;

/**
 * Renders a player wearing the full slime set while crouching as a small slime instead of Create's
 * cardboard package. Runs at {@link EventPriority#HIGHEST} and cancels the render event, which both
 * hides the vanilla player model and prevents Create's cardboard box renderer (priority HIGH) from
 * firing, since it does not receive cancelled events.
 */
@EventBusSubscriber(value = Dist.CLIENT, modid = CreateBiotech.MOD_ID)
public class SlimeArmorRenderHandler {
	private static final double MIN_HOP_SPEED_SQUARED = 0.01 * 0.01;
	private static final Map<AbstractClientPlayer, HopAnimation> HOPS = new WeakHashMap<>();

	@Nullable
	private static Slime cachedSlime;
	@Nullable
	private static Level cachedLevel;

	private SlimeArmorRenderHandler() {}

	@SubscribeEvent
	public static void tickHopAnimation(EntityTickEvent.Post event) {
		if (!(event.getEntity() instanceof AbstractClientPlayer player))
			return;
		if (!SlimeArmorHandler.testForSlimeStealth(player) || !player.onGround() || player.isPassenger()) {
			HOPS.remove(player);
			return;
		}

		boolean moving = Mth.lengthSquared(player.getX() - player.xo, player.getZ() - player.zo)
			> MIN_HOP_SPEED_SQUARED;
		HopAnimation hop = HOPS.get(player);
		if (hop == null) {
			if (!moving)
				return;
			hop = new HopAnimation();
			HOPS.put(player, hop);
		}
		hop.tick(moving);
		if (hop.landedThisTick())
			spawnLandingParticles(player);
		if (hop.isAtRest())
			HOPS.remove(player);
	}

	private static void spawnLandingParticles(AbstractClientPlayer player) {
		float slimeWidth = EntityType.SLIME.getWidth();
		// Match the vanilla landing loop's rounding before halving its count.
		int count = Mth.ceil(slimeWidth * 32.0f) / 2;
		float scaledWidth = slimeWidth * player.getScale();
		var random = player.getRandom();
		Level level = player.level();
		for (int i = 0; i < count; i++) {
			float angle = random.nextFloat() * Mth.TWO_PI;
			float radius = (0.5f + random.nextFloat() * 0.5f) * scaledWidth;
			level.addParticle(ParticleTypes.ITEM_SLIME, player.getX() + Mth.sin(angle) * radius,
				player.getY(), player.getZ() + Mth.cos(angle) * radius, 0, 0, 0);
		}
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void playerRendersAsSlimeWhenSneaking(RenderPlayerEvent.Pre event) {
		Player player = event.getEntity();
		if (!SlimeArmorHandler.testForSlimeStealth(player))
			return;

		event.setCanceled(true);

		if (player == Minecraft.getInstance().player
			&& Minecraft.getInstance().options.getCameraType() == CameraType.FIRST_PERSON)
			return;

		Slime slime = getOrCreateSlime(player.level());
		if (slime == null)
			return;

		PoseStack ms = event.getPoseStack();
		ms.pushPose();

		Vec3 renderOffset = event.getRenderer()
			.getRenderOffset((AbstractClientPlayer) player, event.getPartialTick());
		ms.translate(0, -renderOffset.y, 0);

		float interpolatedYaw = Mth.lerp(event.getPartialTick(), player.yRotO, player.getYRot());
		float scale = player.getScale();
		ms.scale(scale, scale, scale);

		HopAnimation hop = HOPS.get(player);
		if (hop != null && player.onGround())
			ms.translate(0, hop.heightInBlocks(event.getPartialTick()), 0);

		EntityRenderHelper.render(EntityRenderHelper.settings(slime)
			.packedLight(event.getPackedLight())
			.partialTicks(event.getPartialTick())
			.yaw(interpolatedYaw)
			.bodyYaw(interpolatedYaw)
			.headYaw(interpolatedYaw)
			.pitch(0f)
			.dispatcherYaw(interpolatedYaw), ms, event.getMultiBufferSource());

		ms.popPose();
	}

	private static final class HopAnimation {
		private static final float CYCLE_SECONDS = 0.60f;
		private static final int CYCLE_TICKS = (int) (CYCLE_SECONDS * SharedConstants.TICKS_PER_SECOND);
		private static final float LANDING_SECONDS = 0.44f;
		private static final int LANDING_TICK = Mth.ceil(LANDING_SECONDS * SharedConstants.TICKS_PER_SECOND);
		private static final float STOP_BLEND_PER_TICK = 1.0f / (0.10f * SharedConstants.TICKS_PER_SECOND);

		// Vertical position track from SlimeCraft's SlimeCraft_RP/animations/slime_armor.animation.json.
		private static final HopKeyframe[] HEIGHTS = {
			new HopKeyframe(0.00f, 0.0f),
			new HopKeyframe(0.08f, 0.0f),
			new HopKeyframe(0.16f, 2.6f),
			new HopKeyframe(0.24f, 4.0f),
			new HopKeyframe(0.32f, 3.2f),
			new HopKeyframe(0.40f, 1.2f),
			new HopKeyframe(LANDING_SECONDS, 0.0f),
			new HopKeyframe(CYCLE_SECONDS, 0.0f)
		};

		private int cycleTick = -1;
		private float previousBlend = 1.0f;
		private float blend = 1.0f;

		private void tick(boolean moving) {
			cycleTick = (cycleTick + 1) % CYCLE_TICKS;
			previousBlend = blend;
			blend = Mth.clamp(blend + (moving ? STOP_BLEND_PER_TICK : -STOP_BLEND_PER_TICK), 0, 1);
		}

		private boolean landedThisTick() {
			return cycleTick == LANDING_TICK;
		}

		private boolean isAtRest() {
			return previousBlend == 0.0f && blend == 0.0f;
		}

		private float heightInBlocks(float partialTick) {
			float seconds = (cycleTick + partialTick) / SharedConstants.TICKS_PER_SECOND;
			for (int i = 1; i < HEIGHTS.length; i++) {
				HopKeyframe end = HEIGHTS[i];
				if (seconds <= end.seconds()) {
					HopKeyframe start = HEIGHTS[i - 1];
					float progress = (seconds - start.seconds()) / (end.seconds() - start.seconds());
					float height = Mth.lerp(progress, start.pixels(), end.pixels());
					return height * Mth.lerp(partialTick, previousBlend, blend) / 16.0f;
				}
			}
			return 0.0f;
		}

		private record HopKeyframe(float seconds, float pixels) {}
	}

	@Nullable
	private static Slime getOrCreateSlime(Level level) {
		if (cachedSlime != null && cachedLevel == level)
			return cachedSlime;

		Slime slime = EntityType.SLIME.create(level);
		if (slime == null)
			return null;
		slime.setNoAi(true);
		slime.setSize(1, false);
		cachedLevel = level;
		cachedSlime = slime;
		return slime;
	}
}
