package com.nobodiiiii.createbiotech.network;

import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberDeathPacket;
import com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberRenderer;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintOpenPacket;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintPromptScreen;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintTableMenu;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintTooltip;
import com.nobodiiiii.createbiotech.content.surgery.stats.BionicStatsPacket;

import com.nobodiiiii.createbiotech.client.BionicTraitDonorIndex;
import com.nobodiiiii.createbiotech.client.BionicTraitClientRules;
import com.nobodiiiii.createbiotech.client.FrogStomachWallModel;
import com.nobodiiiii.createbiotech.client.FrogStomachClientLighting;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalogPacket;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPosePacket;
import com.nobodiiiii.createbiotech.content.prosthetic.client.JointProgramScreen;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket;
import com.nobodiiiii.createbiotech.entity.ai.BionicHeadDataPacket;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitDonorsPacket;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitRulesPacket;
import com.nobodiiiii.createbiotech.content.biopackager.BioPackagerContraptionAnimationPacket;
import com.nobodiiiii.createbiotech.content.biopackager.BioPackagerReleaseAnimationPacket;
import com.nobodiiiii.createbiotech.client.BioPackagerReleaseAnimationHandler;
import com.nobodiiiii.createbiotech.content.dingdongchicken.DingDongChickenVoiceSoundPacket;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftPreviewPacket;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftJobsPacket;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftTreePacket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachCasingPacket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachLightingPacket;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogEatPacket;
import com.nobodiiiii.createbiotech.content.powerbelt.PowerBeltEntityAnimationPacket;
import com.nobodiiiii.createbiotech.content.shulkerpackager.ShulkerPackagerPlacementPacket;
import com.nobodiiiii.createbiotech.content.sonicdogcannon.SonicDogCannonChargeSoundPacket;
import com.nobodiiiii.createbiotech.content.sonicdogcannon.SonicDogCannonFirePacket;
import com.nobodiiiii.createbiotech.content.sonicdogcannon.SonicDogCannonGearAnimationPacket;
import com.nobodiiiii.createbiotech.content.allay.block.allayport.AllayPortFlapPacket;
import com.nobodiiiii.createbiotech.content.allay.logistics.courier.hud.AllayCourierHudPacket;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalTableReleaseGeometryPacket;
import com.nobodiiiii.createbiotech.entity.SlimeBionicAttackActionPacket;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

@OnlyIn(Dist.CLIENT)
final class CBClientPacketHandlers {

	private CBClientPacketHandlers() {}

	static void handle(Object packet, LocalPlayer player) {
		if (packet instanceof GreenprintOpenPacket greenprint) {
			GreenprintPromptScreen.open(greenprint);
		} else if (packet instanceof GreenprintTableMenu.SlotPreview preview) {
			preview.handle(player);
			GreenprintTooltip.accept(preview);
		} else if (packet instanceof PowerBeltEntityAnimationPacket powerBeltAnimation) {
			powerBeltAnimation.handle(player);
		} else if (packet instanceof BioPackagerContraptionAnimationPacket bioPackagerAnimation) {
			bioPackagerAnimation.handle(player);
		} else if (packet instanceof ShulkerPackagerPlacementPacket.ClientBoundRequest shulkerPlacement) {
			shulkerPlacement.handle(player);
		} else if (packet instanceof ShulkerPackagerPlacementPacket.ClientBoundResult shulkerPlacementResult) {
			shulkerPlacementResult.handle(player);
		} else if (packet instanceof AllayPortFlapPacket allayPortFlap) {
			allayPortFlap.handle(player);
		} else if (packet instanceof AllayCourierHudPacket allayCourierHud) {
			allayCourierHud.handle(player);
		} else if (packet instanceof GiantFrogEatPacket giantFrogEat) {
			giantFrogEat.handle(player);
		} else if (packet instanceof FrogStomachCasingPacket frogStomachCasing) {
			if (player != null && player.level() instanceof ClientLevel level)
				FrogStomachWallModel.update(level, frogStomachCasing);
		} else if (packet instanceof FrogStomachLightingPacket lighting) {
			if (player != null && player.level() instanceof ClientLevel level)
				FrogStomachClientLighting.update(level, lighting);
		} else if (packet instanceof SonicDogCannonFirePacket sonicDogCannonFire) {
			sonicDogCannonFire.handle(player);
		} else if (packet instanceof SonicDogCannonChargeSoundPacket sonicDogCannonChargeSound) {
			sonicDogCannonChargeSound.handle(player);
		} else if (packet instanceof SonicDogCannonGearAnimationPacket sonicDogCannonGearAnimation) {
			sonicDogCannonGearAnimation.handle(player);
		} else if (packet instanceof DingDongChickenVoiceSoundPacket dingDongChickenVoiceSound) {
			dingDongChickenVoiceSound.handle(player);
		} else if (packet instanceof ContainedEntityHandoffPacket containedEntityHandoff) {
			containedEntityHandoff.handle(player);
		} else if (packet instanceof SlimeBionicAttackActionPacket bionicAttack) {
			bionicAttack.handle(player);
		} else if (packet instanceof SurgicalTableReleaseGeometryPacket.ClientBoundRequest releaseGeometry) {
			releaseGeometry.handle(player);
		} else if (packet instanceof ChamberDeathPacket death) {
			LargeCultureChamberRenderer.reportDeath(player.clientLevel, death);
		} else if (packet instanceof BioPackagerReleaseAnimationPacket bioPackagerRelease) {
			BioPackagerReleaseAnimationHandler.start(bioPackagerRelease.entityId(), player.clientLevel);
		} else if (packet instanceof GaugeCraftPreviewPacket gaugeCraftPreview) {
			gaugeCraftPreview.handle(player);
		} else if (packet instanceof GaugeCraftTreePacket gaugeCraftTree) {
			gaugeCraftTree.handle(player);
		} else if (packet instanceof GaugeCraftJobsPacket gaugeCraftJobs) {
			gaugeCraftJobs.handle(player);
		} else if (packet instanceof BionicTraitDonorsPacket donors) {
			BionicTraitDonorIndex.accept(donors);
		} else if (packet instanceof com.nobodiiiii.createbiotech.content.surgery.SurgicalTableCubeRotationPacket.Result rotation) {
			com.nobodiiiii.createbiotech.content.surgery.client.SurgicalTableClientHandler.acceptWrenchCommit(rotation);
		} else if (packet instanceof BionicHeadDataPacket headData) {
			headData.handle();
		} else if (packet instanceof BionicTraitRulesPacket rules) {
			BionicTraitClientRules.accept(rules);
		} else if (packet instanceof BionicStatsPacket stats) {
			stats.handle();
		} else if (packet instanceof JointProgramOpenPacket joint) {
			JointProgramScreen.open(joint);
		} else if (packet instanceof SkeletonPosePacket skeleton) {
			skeleton.apply(player.level());
		} else if (packet instanceof ComputerCatalogPacket catalog) {
			catalog.handle();
		} else if (packet instanceof ComputerProgramPacket.StatusUpdate computerStatus) {
			computerStatus.handle(player);
		} else if (packet instanceof ComputerProgramPacket.ProgramUpdate computerPrograms) {
			computerPrograms.handle(player);
		} else {
			throw new IllegalArgumentException("Unhandled Create Biotech clientbound packet "
				+ packet.getClass().getName());
		}
	}
}
