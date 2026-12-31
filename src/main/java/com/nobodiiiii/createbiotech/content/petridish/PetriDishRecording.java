package com.nobodiiiii.createbiotech.content.petridish;

import java.util.List;
import java.util.Objects;
import java.util.UUID;

import javax.annotation.Nullable;

import com.mojang.authlib.GameProfile;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicHandler;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.entity.PlayerMimicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

/** PetriDishRecording algorithms over the canonical PetriDishBlockEntity state. */
final class PetriDishRecording {
	private PetriDishRecording() {}

	/** Only the installed body is inherited. Inventory, ownership and pending growth stay with the donor. */
	record BionicSample(UUID donor, SurgicalAssembly assembly, boolean wildDevourer) {
		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putUUID("Donor", donor);
			tag.put("SurgicalAssembly", assembly.save());
			tag.putBoolean("WildDevourer", wildDevourer);
			return tag;
		}

		@Nullable
		static BionicSample load(CompoundTag tag) {
			if (!tag.hasUUID("Donor"))
				return null;
			SurgicalAssembly assembly = SurgicalAssembly.loadCached(tag.getCompound("SurgicalAssembly"));
			return assembly != null && assembly.isReadyForEntity()
				? new BionicSample(tag.getUUID("Donor"), assembly, tag.getBoolean("WildDevourer")) : null;
		}

		void apply(SlimeBionicEntity body) {
			if (wildDevourer)
				body.getPersistentData().putBoolean("WildDevourer", true);
			body.setAssembly(assembly.unlinkedProsthetics());
			body.setHealth(body.getMaxHealth());
		}
	}

	static void refreshTargetMode(PetriDishBlockEntity operationOwner) {
		if (operationOwner.recordedEntityId == null)
			return;
		if (PetriDishRecording.isPlayerTargetMode(operationOwner) != (operationOwner.recordedPlayerProfile != null))
			PetriDishRecording.clearRecordedEntity(operationOwner);
	}

	static boolean isPlayerTargetMode(PetriDishBlockEntity operationOwner) {
		return operationOwner.getLevel() != null && operationOwner.getLevel().hasNeighborSignal(operationOwner.getBlockPos());
	}

	static void updateRecordedEntityFromNearby(PetriDishBlockEntity operationOwner) {
		if (operationOwner.getLevel() == null || !operationOwner.hasBionicMechanism())
			return;
		if (operationOwner.recordedEntityId != null) {
			if (operationOwner.getRequiredFluidAmount() > 0)
				return;
			// A config reload can make a previously valid target too expensive.
			clearRecordedEntity(operationOwner);
		}
		List<? extends LivingEntity> nearby = isPlayerTargetMode(operationOwner)
			? getNearbyPlayers(operationOwner) : getNearbyMobs(operationOwner);
		if (!nearby.isEmpty())
			recordTarget(operationOwner, nearby.getFirst());
	}

	static boolean hasMatchingEntityNearby(PetriDishBlockEntity operationOwner) {
		if (operationOwner.getRequiredFluidAmount() == 0)
			return false;
		if (operationOwner.recordedPlayerProfile != null) {
			for (Player player : PetriDishRecording.getNearbyPlayers(operationOwner)) {
				if (operationOwner.recordedPlayerProfile.getId().equals(player.getGameProfile().getId()))
					return true;
			}
			return false;
		}
		for (Mob entity : PetriDishRecording.getNearbyMobs(operationOwner)) {
			ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
			// All assemblies share one entity type. A different body cannot stand in for the donor.
			if (Objects.equals(operationOwner.recordedEntityId, entityId)
				&& (operationOwner.recordedBionic == null || operationOwner.recordedBionic.donor().equals(entity.getUUID())))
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

	// Apply the same limit to initial scans and subsequent donor checks, including same-type mobs.
	private static boolean fitsDish(LivingEntity entity) {
		return entity.isAlive() && !entity.isSpectator() && PetriDishBlockEntity.fluidCost(entity.getMaxHealth()) > 0;
	}

	static boolean isRecordableEntity(PetriDishBlockEntity operationOwner, Mob entity) {
		if (!fitsDish(entity))
			return false;
		if (entity.blockPosition().equals(operationOwner.getBlockPos()))
			return false;
		if (entity.getType() == CBEntityTypes.PLAYER_MIMIC.get())
			return false;
		if (entity instanceof SlimeBionicEntity bionic)
			return bionic.getAssembly() != null && SlimeMimicHandler.canBecomeSlimeMimic(bionic);
		ResourceLocation entityId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		return entityId != null;
	}

	static boolean isRecordablePlayer(PetriDishBlockEntity operationOwner, Player player) {
		return fitsDish(player);
	}

	static void snapshotPlayerProfileAtSpawn(PetriDishBlockEntity operationOwner) {
		if (operationOwner.recordedPlayerProfile == null)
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

	private static void recordTarget(PetriDishBlockEntity dish, LivingEntity entity) {
		GameProfile player = null;
		MimicProfile mimic = null;
		BionicSample bionic = null;
		if (entity instanceof Player target) {
			player = copyPlayerProfile(target);
			if (player == null)
				return;
		} else if (entity instanceof SlimeBionicEntity target) {
			SurgicalAssembly assembly = target.getAssembly();
			if (assembly == null)
				return;
			bionic = new BionicSample(target.getUUID(), assembly, target.wildSlimeSize() > 0);
		} else {
			mimic = MimicProfile.capture(entity);
			if (mimic == null)
				return;
		}

		dish.recordedEntityId = player != null ? CBEntityTypes.PLAYER_MIMIC.getId()
			: BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		dish.recordedBionic = bionic;
		dish.recordedMimicProfile = mimic;
		dish.recordedPlayerProfile = player;
		dish.recordedMaxHealth = entity.getMaxHealth();
		dish.recordedWidth = player != null ? PlayerMimicEntity.WIDTH : entity.getBbWidth();
		dish.recordedHeight = player != null ? PlayerMimicEntity.HEIGHT : entity.getBbHeight();
		dish.clientPreviewEntityId = null;
		dish.clientPreviewEntity = null;
		dish.setChanged();
		dish.sendData();
	}

	static void clearRecordedEntity(PetriDishBlockEntity operationOwner) {
		resetRecording(operationOwner);
		operationOwner.setChanged();
		operationOwner.sendData();
	}

	static void resetRecording(PetriDishBlockEntity operationOwner) {
		operationOwner.recordedBionic = null;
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
	}
}
