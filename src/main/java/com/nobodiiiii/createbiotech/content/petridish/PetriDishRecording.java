package com.nobodiiiii.createbiotech.content.petridish;

import net.minecraft.core.registries.BuiltInRegistries;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import javax.annotation.Nullable;
import com.mojang.authlib.GameProfile;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.entity.PlayerMimicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;

/** PetriDishRecording algorithms over the canonical PetriDishBlockEntity state. */
final class PetriDishRecording {
	private PetriDishRecording() {}


	static void refreshTargetMode(PetriDishBlockEntity operationOwner) {
		if (operationOwner.fromGreenprint || operationOwner.recordedEntityId == null)
			return;
		if (PetriDishRecording.isPlayerTargetMode(operationOwner) != (operationOwner.recordedPlayerProfile != null))
			PetriDishRecording.clearRecordedEntity(operationOwner);
	}

	static boolean isPlayerTargetMode(PetriDishBlockEntity operationOwner) {
		return operationOwner.getLevel() != null && operationOwner.getLevel().hasNeighborSignal(operationOwner.getBlockPos());
	}

	static void updateRecordedEntityFromNearby(PetriDishBlockEntity operationOwner) {
		if (operationOwner.fromGreenprint || operationOwner.getLevel() == null || !operationOwner.hasBionicMechanism())
			return;
		if (operationOwner.recordedEntityId != null) {
			if (PetriDishRecording.requiresNearbyMatchingEntity() && !PetriDishRecording.hasMatchingEntityNearby(operationOwner)) {
				// Keep the record, but reject further filling until the type comes back nearby.
				operationOwner.sendData();
			}
			return;
		}

		if (PetriDishRecording.isPlayerTargetMode(operationOwner)) {
			for (Player player : PetriDishRecording.getNearbyPlayers(operationOwner)) {
				if (!operationOwner.isRecordablePlayer(player))
					continue;
				recordTarget(operationOwner, player, false);
				return;
			}
			return;
		}

		List<Mob> entities = PetriDishRecording.getNearbyMobs(operationOwner);
		for (Mob entity : entities) {
			if (!operationOwner.isRecordableEntity(entity))
				continue;
			recordTarget(operationOwner, entity, false);
			return;
		}
	}

	static boolean hasMatchingEntityNearby(PetriDishBlockEntity operationOwner) {
		if (operationOwner.recordedEntityId == null)
			return false;
		if (operationOwner.fromGreenprint)
			return true;
		if (operationOwner.recordedPlayerProfile != null) {
			for (Player player : PetriDishRecording.getNearbyPlayers(operationOwner)) {
				if (operationOwner.recordedPlayerProfile.getId().equals(player.getGameProfile().getId()))
					return true;
			}
			return false;
		}
		for (Mob entity : PetriDishRecording.getNearbyMobs(operationOwner)) {
			ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
			if (Objects.equals(operationOwner.recordedEntityId, entityId))
				return true;
		}
		return false;
	}

	static List<Player> getNearbyPlayers(PetriDishBlockEntity operationOwner) {
		if (operationOwner.getLevel() == null)
			return List.of();
		AABB bounds = new AABB(operationOwner.getBlockPos()).inflate(PetriDishRecording.getScanRadius());
		return operationOwner.getLevel().getEntitiesOfClass(Player.class, bounds, operationOwner::isRecordablePlayer);
	}

	static List<Mob> getNearbyMobs(PetriDishBlockEntity operationOwner) {
		if (operationOwner.getLevel() == null)
			return List.of();
		AABB bounds = new AABB(operationOwner.getBlockPos()).inflate(PetriDishRecording.getScanRadius());
		// LivingEntity is deliberately too broad: Create packages are LivingEntity instances as an
		// implementation detail. Mob is the gameplay boundary for creatures the dish may imitate.
		return operationOwner.getLevel().getEntitiesOfClass(Mob.class, bounds, operationOwner::isRecordableEntity);
	}

	static int getScanInterval() {
		return CBConfigs.SERVER.petriDish.scanInterval.get();
	}

	static int getFluidPerHealth() {
		return CBConfigs.SERVER.petriDish.fluidPerHealth.get();
	}

	static int getScanRadius() {
		return CBConfigs.SERVER.petriDish.scanRadius.get();
	}

	static int getTankCapacity() {
		return CBConfigs.SERVER.petriDish.tankCapacity.get();
	}

	static boolean requiresNearbyMatchingEntity() {
		return CBConfigs.SERVER.petriDish.requireNearbyMatchingEntity.get();
	}

	static boolean isRecordableEntity(PetriDishBlockEntity operationOwner, Mob entity) {
		if (!entity.isAlive())
			return false;
		if (entity.isSpectator())
			return false;
		if (entity.blockPosition().equals(operationOwner.getBlockPos()))
			return false;
		if (entity.getType() == CBEntityTypes.PLAYER_MIMIC.get())
			return false;
		ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		return entityId != null;
	}

	static boolean isRecordablePlayer(PetriDishBlockEntity operationOwner, Player player) {
		return player.isAlive() && !player.isSpectator();
	}

	static void snapshotPlayerProfileAtSpawn(PetriDishBlockEntity operationOwner) {
		if (operationOwner.fromGreenprint || operationOwner.recordedPlayerProfile == null)
			return;
		UUID playerId = operationOwner.recordedPlayerProfile.getId();
		for (Player player : PetriDishRecording.getNearbyPlayers(operationOwner)) {
			if (!playerId.equals(player.getGameProfile().getId()))
				continue;
			GameProfile currentProfile = PetriDishRecording.copyPlayerProfile(player);
			if (currentProfile != null)
				operationOwner.recordedPlayerProfile = currentProfile;
			return;
		}
	}

	static @Nullable
	GameProfile copyPlayerProfile(Player player) {
		return PlayerMimicEntity.decodePlayerProfile(
			PlayerMimicEntity.encodePlayerProfile(player.getGameProfile()));
	}

	static boolean recordGreenprint(PetriDishBlockEntity dish, ItemStack stack) {
		if (!(dish.getLevel() instanceof ServerLevel level) || !GreenprintItem.isOrdinaryBinding(stack))
			return false;
		CompoundTag tag = GreenprintItem.cultivationEntity(stack);
		if (tag == null || !(EntityType.loadEntityRecursive(tag, level, entity -> entity) instanceof Mob mob)
			|| mob instanceof SlimeBionicEntity || !mob.isAlive())
			return false;
		// An earlier batch is already incorporated. Reject a switch that would waste it.
		int cost = PetriDishBlockEntity.fluidCost(mob.getMaxHealth());
		return cost > 0 && cost >= dish.absorbedFluid && recordTarget(dish, mob, true);
	}

	private static boolean recordTarget(PetriDishBlockEntity dish, LivingEntity entity, boolean fromGreenprint) {
		GameProfile player = null;
		MimicProfile mimic = null;
		if (entity instanceof Player target)
			player = copyPlayerProfile(target);
		else if (entity instanceof PlayerMimicEntity target)
			player = target.getImitatedPlayer();
		else
			mimic = MimicProfile.capture(entity);
		if (mimic == null && player == null)
			return false;

		dish.fromGreenprint = fromGreenprint;
		dish.recordedEntityId = mimic != null ? mimic.entityTypeId() : CBEntityTypes.PLAYER_MIMIC.getId();
		dish.recordedMimicProfile = mimic;
		dish.recordedPlayerProfile = player;
		dish.recordedMaxHealth = entity.getMaxHealth();
		dish.recordedWidth = player != null ? PlayerMimicEntity.WIDTH : entity.getBbWidth();
		dish.recordedHeight = player != null ? PlayerMimicEntity.HEIGHT : entity.getBbHeight();
		if (!fromGreenprint)
			PetriDishCultivation.clampFluidToRequiredAmount(dish);
		dish.clientPreviewEntityId = null;
		dish.clientPreviewEntity = null;
		dish.setChanged();
		dish.sendData();
		return true;
	}

	static void clearRecordedEntity(PetriDishBlockEntity operationOwner) {
		operationOwner.fromGreenprint = false;
		operationOwner.absorbedFluid = 0;
		operationOwner.recordedEntityId = null;
		operationOwner.recordedMimicProfile = null;
		operationOwner.recordedPlayerProfile = null;
		operationOwner.recordedMaxHealth = 0;
		operationOwner.recordedWidth = 0;
		operationOwner.recordedHeight = 0;
		operationOwner.scanCooldown = 0;
		operationOwner.emergenceInProgress = false;
		operationOwner.emergenceTicksRemaining = 0;
		operationOwner.clientPreviewEntityId = null;
		operationOwner.clientPreviewEntity = null;
		PetriDishClientAnimation.stopClientEmergenceAnimation(operationOwner);
		operationOwner.setChanged();
		operationOwner.sendData();
	}
}
