package com.nobodiiiii.createbiotech.foundation.entity;

import org.slf4j.Logger;

import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.PlayerRespawnPositionEvent;

/** Keep raw vehicle block coordinates out of player chunk tracking. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class SubLevelPlayerRecovery {
	private static final Logger LOGGER = LogUtils.getLogger();

	private SubLevelPlayerRecovery() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onRespawnPosition(PlayerRespawnPositionEvent event) {
		DimensionTransition target = event.getDimensionTransition();
		ServerLevel level = target.newLevel();
		BlockPos raw = BlockPos.containing(target.pos());
		// A tracked bed normally already supplies a world position, including across dimensions.
		if (!SubLevelCompat.isInPlotGrid(level, raw) || !(event.getEntity() instanceof ServerPlayer player))
			return;

		Vec3 projected = SubLevelCompat.toWorld(level, target.pos());
		BlockPos pos = BlockPos.containing(projected);
		if (!SubLevelCompat.isInPlotGrid(level, pos) && level.isInWorldBounds(pos)
			&& level.getWorldBorder().isWithinBounds(pos) && level.isLoaded(raw)
			&& level.noCollision(player, player.getDimensions(Pose.STANDING).makeBoundingBox(projected))) {
			event.setDimensionTransition(new DimensionTransition(level, projected, target.speed(), target.yRot(),
				target.xRot(), target.missingRespawnBlock(), target.postDimensionTransition()));
			return;
		}

		// Leave the bed binding intact in case the vehicle is only temporarily unavailable.
		LOGGER.warn("Cannot project respawn at {} in {} for {}, using world spawn", raw, level.dimension().location(),
			player.getScoreboardName());
		event.setDimensionTransition(new DimensionTransition(level.getServer().overworld(), player,
			target.postDimensionTransition()));
	}

	@SubscribeEvent(priority = EventPriority.HIGHEST)
	public static void onJoining(OnDatapackSyncEvent event) {
		// PlayerList has selected the saved dimension, but has not sent the initial teleport or
		// added the player to chunk tracking yet. PlayerLoggedInEvent would be too late.
		ServerPlayer player = event.getPlayer();
		if (player == null || player.isAddedToLevel())
			return;
		ServerLevel level = player.serverLevel();
		if (level.dimension() != Level.OVERWORLD || !SubLevelCompat.isInPlotGrid(level, player.blockPosition()))
			return;

		// A saved position alone cannot identify the original vehicle after a plot is reused.
		BlockPos spawn = player.adjustSpawnLocation(level, level.getSharedSpawnPos());
		LOGGER.warn("Recovering {} from saved plot position {} to world spawn {}", player.getScoreboardName(),
			player.blockPosition(), spawn);
		player.moveTo(spawn.getBottomCenter(), player.getYRot(), player.getXRot());
		player.setDeltaMovement(Vec3.ZERO);
		player.resetFallDistance();
	}
}
