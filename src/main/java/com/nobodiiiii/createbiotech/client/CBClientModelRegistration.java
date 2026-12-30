package com.nobodiiiii.createbiotech.client;

import java.util.Map;

import com.nobodiiiii.createbiotech.content.automaticfishreleasemachine.AutomaticFishReleaseMachineRenderer;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerModel;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerRenderer;
import com.nobodiiiii.createbiotech.content.bionicmechanism.BionicMechanismItemRenderer;
import com.nobodiiiii.createbiotech.content.experience.ExperiencePumpRenderer;
import com.nobodiiiii.createbiotech.content.boneratchet.BoneRatchetRenderer;
import com.nobodiiiii.createbiotech.content.dingdongchicken.DingDongChickenRenderer;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.client.render.SlimeBeltFunnelModel;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CardboardBoxPartials;
import com.nobodiiiii.createbiotech.content.capturenet.PoweredCaptureNetBlock;
import com.nobodiiiii.createbiotech.content.capturenet.client.CaptureNetRenderer;
import com.nobodiiiii.createbiotech.content.capturenet.client.PoweredCaptureNetRenderer;
import com.nobodiiiii.createbiotech.content.explosionproofitemvault.ExplosionProofItemVaultCTBehaviour;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBeltExtension;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogVariant;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberHatch;
import com.nobodiiiii.createbiotech.content.largeculturechamber.LargeCultureChamberRenderer;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalTableModel;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalKitItemModel;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalKitItem;
import com.nobodiiiii.createbiotech.content.universaljoint.HalfShaftVisual;
import com.nobodiiiii.createbiotech.foundation.render.MachineCreatureModels;
import com.nobodiiiii.createbiotech.foundation.render.GiantFrogVariantModel;
import com.simibubi.create.content.logistics.tableCloth.TableClothModel;
import com.nobodiiiii.createbiotech.content.allay.client.render.AllayPortRenderer;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.nobodiiiii.createbiotech.client.CasingConnectedHorizontalCTBehaviour;
import com.simibubi.create.Create;
import com.simibubi.create.CreateClient;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllPartialModels;
import com.simibubi.create.content.decoration.encasing.EncasedCTBehaviour;
import com.simibubi.create.content.decoration.MetalScaffoldingCTBehaviour;
import com.simibubi.create.content.fluids.PipeAttachmentModel;
import com.simibubi.create.foundation.block.connected.CTModel;
import com.simibubi.create.foundation.block.connected.SimpleCTBehaviour;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.createmod.catnip.data.Couple;
import net.minecraft.client.renderer.block.BlockModelShaper;
import net.minecraft.client.renderer.item.ItemProperties;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.Material;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.inventory.InventoryMenu;
import net.minecraft.world.item.component.CustomData;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;

/** Internal CBClientModelRegistration implementation; public entry points remain on CreateBiotechClient. */
final class CBClientModelRegistration {
	private CBClientModelRegistration() {}


	static boolean customBlockModelsRegistered;

	static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
		ComputerModel.registerTemplates(event);
		java.util.function.Consumer<net.minecraft.resources.ResourceLocation> register = location ->
			event.register(new ModelResourceLocation(location, ModelResourceLocation.STANDALONE_VARIANT));
		register.accept(ComputerRenderer.LEVER.modelLocation());
		register.accept(LargeCultureChamberRenderer.PAPER.modelLocation());
		register.accept(ChamberHatch.LEFT.modelLocation());
		register.accept(ChamberHatch.RIGHT.modelLocation());
		MachineCreatureModels.allPartials()
			.forEach(partial -> register.accept(partial.modelLocation()));
		GiantFrogBeltExtension.registerModels(register);
		CaptureNetRenderer.registerModels(register);
		register.accept(PoweredCaptureNetRenderer.CLAW_BASE.modelLocation());
		register.accept(CreateBiotech.asResource("block/universal_joint/endpoint_slime_overlay"));
		PartialModel asurineDoorFoldLeft = PartialModel.of(
			CreateBiotech.asResource("block/asurine_door/fold_left"));
		PartialModel asurineDoorFoldRight = PartialModel.of(
			CreateBiotech.asResource("block/asurine_door/fold_right"));
		AllPartialModels.FOLDING_DOORS.put(CreateBiotech.asResource("asurine_door"),
			Couple.create(asurineDoorFoldLeft, asurineDoorFoldRight));
		register.accept(asurineDoorFoldLeft.modelLocation());
		register.accept(asurineDoorFoldRight.modelLocation());
		register.accept(DingDongChickenRenderer.BELL_BASE_MODEL.modelLocation());
		register.accept(DingDongChickenRenderer.BELL_MODEL.modelLocation());
		register.accept(DingDongChickenRenderer.BELL_PLUNGER_MODEL.modelLocation());
		register.accept(AutomaticFishReleaseMachineRenderer.BLADE_CLAMP_MODEL_LOCATION);
		register.accept(HalfShaftVisual.MODEL.modelLocation());
		register.accept(CreateBiotech.asResource("block/creeper_blast_chamber/display/panel"));
		register.accept(CreateBiotech.asResource("block/creeper_blast_chamber/display/dial"));
		register.accept(CreateBiotech.asResource("block/creeper_blast_chamber/display/creeper_face"));
		register.accept(BoneRatchetRenderer.COGWHEEL_MODEL_LOCATION);
		register.accept(ExperiencePumpRenderer.COG_MODEL_LOCATION);
		register.accept(BionicMechanismItemRenderer.HALF_OPEN_MODEL_LOCATION);
		register.accept(BionicMechanismItemRenderer.HALF_OPEN_LEFT_MODEL_LOCATION);
		register.accept(BionicMechanismItemRenderer.LOOK_RIGHT_MODEL_LOCATION);
		register.accept(BionicMechanismItemRenderer.LOOK_CENTER_MODEL_LOCATION);
		register.accept(BionicMechanismItemRenderer.LOOK_LEFT_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.GEAR_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.SCOPE_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.LEFT_SCOPE_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.FOLDED_SCOPE_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.LEFT_FOLDED_SCOPE_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.COLLAR_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.WOLF_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.WOLF_ANGRY_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.SHRIEK_EYES_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.PAW_LEFT_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.PAW_RIGHT_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.PAW_LEFT_ANGRY_MODEL_LOCATION);
		register.accept(SonicDogCannonItemRenderer.PAW_RIGHT_ANGRY_MODEL_LOCATION);
		register.accept(CreateBiotech.asResource("block/schrodingers_cat/redstone_torch_on"));
		register.accept(CreateBiotech.asResource("block/schrodingers_cat/redstone_torch_off"));
		register.accept(CreateBiotech.asResource("block/spider_assembly_table/body"));
		register.accept(CreateBiotech.asResource("block/spider_assembly_table/head"));
		register.accept(CreateBiotech.asResource("block/spider_assembly_table/abdomen"));
		register.accept(CreateBiotech.asResource("block/spider_assembly_table/leg"));
		register.accept(CreateBiotech.asResource("block/ghast_helm/block_open"));
		register.accept(CreateBiotech.asResource("block/ghast_helm/train/cover"));
		register.accept(CreateBiotech.asResource("block/ghast_helm/train/lever"));
		register.accept(CreateBiotech.asResource("block/bio_packager/hatch_open"));
		register.accept(CreateBiotech.asResource("block/bio_packager/hatch_closed"));
		register.accept(CreateBiotech.asResource("block/bio_packager/tray"));
		register.accept(CreateBiotech.asResource("block/shulker_packager/hatch_open"));
		register.accept(CreateBiotech.asResource("block/shulker_packager/hatch_closed"));
		register.accept(CreateBiotech.asResource("block/shulker_packager/tray"));
		AllayPortRenderer.CURTAIN_MODEL_LOCATIONS.forEach(register);
		register.accept(CreateBiotech.asResource("item/shulker_package"));
		register.accept(CreateBiotech.asResource("item/cardboard_box"));
		register.accept(CreateBiotech.asResource("item/small_cardboard_box"));
		register.accept(CreateBiotech.asResource("item/small_cardboard_box_captured"));
		register.accept(CardboardBoxPartials.SMALL_BOX_LOGISTICS_LOCATION);
		register.accept(CreateBiotech.asResource("item/large_cardboard_box"));
		register.accept(CreateBiotech.asResource("item/large_cardboard_box_captured"));
		register.accept(CardboardBoxPartials.LARGE_BOX_LOGISTICS_LOCATION);
		register.accept(CreateBiotech.asResource("item/allay_courier_package"));
		ButterCatPartials.allModels()
			.forEach(model -> register.accept(model.modelLocation()));
	}

	static void modifyBakedModels(ModelEvent.ModifyBakingResult event) {
		ComputerModel.register(event);
		ChamberHatch.register(event);
		FrogStemDuctModel.register(event);
		var models = event.getModels();
		TextureAtlasSprite wheelParticle = event.getTextureGetter().apply(new Material(
			InventoryMenu.BLOCK_ATLAS, ResourceLocation.withDefaultNamespace("block/oak_planks")));
		// Create's invisible wheel structure uses the air model, whose particle is missing.
		for (var state : AllBlocks.WATER_WHEEL_STRUCTURAL.get().getStateDefinition().getPossibleStates()) {
			ModelResourceLocation location = BlockModelShaper.stateToModelLocation(state);
			BakedModel model = models.get(location);
			if (model != null)
				models.put(location, new BakedModelWrapper<BakedModel>(model) {
					@Override
					public TextureAtlasSprite getParticleIcon(ModelData data) {
						return wheelParticle;
					}
				});
		}
		shareSurgicalKitModel(models, ModelResourceLocation.inventory(CBItems.SURGICAL_KIT.getId()),
			ModelResourceLocation.inventory(CBItems.BORROWED_SURGICAL_TOOL.getId()));
		shareSurgicalKitModel(models, ModelResourceLocation.inventory(CBItems.CREATIVE_SURGICAL_KIT.getId()),
			ModelResourceLocation.inventory(CBItems.BORROWED_CREATIVE_SURGICAL_TOOL.getId()));

		Map<GiantFrogVariant, TextureAtlasSprite> frogTextures = Map.of(
			GiantFrogVariant.WARM, event.getTextureGetter().apply(
				new Material(InventoryMenu.BLOCK_ATLAS, GiantFrogVariant.WARM.spriteId())),
			GiantFrogVariant.COLD, event.getTextureGetter().apply(
				new Material(InventoryMenu.BLOCK_ATLAS, GiantFrogVariant.COLD.spriteId())));
		models.computeIfPresent(ModelResourceLocation.inventory(CBItems.GIANT_FROG_FACTORY.getId()),
			(location, model) -> new GiantFrogVariantModel.FactoryItem(model, frogTextures));
		models.computeIfPresent(ModelResourceLocation.inventory(CBItems.INCOMPLETE_GIANT_FROG_FACTORY.getId()),
			(location, model) -> new GiantFrogVariantModel.FactoryItem(model, frogTextures));
	}

	private static void shareSurgicalKitModel(java.util.Map<ModelResourceLocation, BakedModel> models,
		ModelResourceLocation kitLocation, ModelResourceLocation borrowedLocation) {
		BakedModel model = models.get(kitLocation);
		if (model == null)
			return;
		BakedModel kitModel = new SurgicalKitItemModel(model);
		models.put(kitLocation, kitModel);
		models.put(borrowedLocation, kitModel);
	}

	/**
	 * Create snapshots its custom block model registrations during the first model bake and does not invalidate that
	 * snapshot. This must run before the initial resource reload instead of from the parallel client setup event.
	 */
	static synchronized void registerCustomBlockModels() {
		if (customBlockModelsRegistered)
			return;

		var customBlockModels = CreateClient.MODEL_SWAPPER.getCustomBlockModels();
		customBlockModels.register(CreateBiotech.asResource("experience_pump"), PipeAttachmentModel::withAO);
		customBlockModels.register(Create.asResource("andesite_belt_funnel"), SlimeBeltFunnelModel::new);
		customBlockModels.register(Create.asResource("brass_belt_funnel"), SlimeBeltFunnelModel::new);
		customBlockModels.register(CreateBiotech.asResource("magma_belt"),
			com.simibubi.create.content.kinetics.belt.BeltModel::new);
		customBlockModels.register(CreateBiotech.asResource("power_belt"),
			com.simibubi.create.content.kinetics.belt.BeltModel::new);
		customBlockModels.register(CreateBiotech.asResource("asurine_casing"),
			model -> new CTModel(model, new EncasedCTBehaviour(CBSpriteShifts.ASURINE_CASING)));
		customBlockModels.register(CreateBiotech.asResource("asurine_scaffolding"),
			model -> new CTModel(model, new MetalScaffoldingCTBehaviour(CBSpriteShifts.ASURINE_SCAFFOLD,
				CBSpriteShifts.ASURINE_SCAFFOLD_INSIDE, CBSpriteShifts.ASURINE_CASING)));
		customBlockModels.register(CreateBiotech.asResource("biotech_casing"),
			model -> new CTModel(model, new ChamberCasingCTBehaviour(CBSpriteShifts.BIOTECH_CASING)));
		customBlockModels.register(CreateBiotech.asResource("culture_chamber_core"), ChamberCasingCTBehaviour::coreModel);
		customBlockModels.register(CreateBiotech.asResource("explosion_proof_casing"),
			model -> new CTModel(model, new CasingConnectedHorizontalCTBehaviour(
				CBSpriteShifts.EXPLOSION_PROOF_CASING_SIDE, CBSpriteShifts.EXPLOSION_PROOF_CASING)));
		customBlockModels.register(CreateBiotech.asResource("creeper_blast_chamber"),
			model -> new CTModel(model, new CasingConnectedHorizontalCTBehaviour(
				CBSpriteShifts.EXPLOSION_PROOF_CASING_SIDE, CBSpriteShifts.EXPLOSION_PROOF_CASING)));
		customBlockModels.register(CreateBiotech.asResource("explosion_proof_item_vault"),
			model -> new CTModel(model, new ExplosionProofItemVaultCTBehaviour()));
		customBlockModels.register(CreateBiotech.asResource("blast_proof_chain_drive"),
			model -> new CTModel(model, new EncasedCTBehaviour(CBSpriteShifts.EXPLOSION_PROOF_CASING_SIDE)));
		customBlockModels.register(CreateBiotech.asResource("blast_proof_framed_glass"),
			model -> new CTModel(model, new SimpleCTBehaviour(CBSpriteShifts.BLAST_PROOF_FRAMED_GLASS)));
		customBlockModels.register(CreateBiotech.asResource("asurine_table_cloth"), TableClothModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_digestive_tract"), FrogDigestiveTractModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_digestive_tract_wall"), FrogDigestiveTractWallModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_stomach_wall"), FrogStomachWallModel::new);
		customBlockModels.register(CreateBiotech.asResource("giant_frog_factory"), GiantFrogParticleModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_portal_casing"), FrogPortalModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_portal_frame"), FrogPortalModel::new);
		customBlockModels.register(CreateBiotech.asResource("frog_portal_bars"), FrogPortalModel::new);
		customBlockModels.register(CreateBiotech.asResource("surgical_table"), SurgicalTableModel::new);
		customBlockModelsRegistered = true;
	}

	static void registerCardboardBoxModelProperties() {
		ItemProperties.register(CBItems.CARDBOARD_BOX.get(), CreateBiotech.asResource("captured"),
			(stack, level, entity, seed) -> CapturedEntityBoxHelper.hasCapturedEntity(stack) ? 1.0f : 0.0f);
		ItemProperties.register(CBItems.LARGE_CARDBOARD_BOX.get(), CreateBiotech.asResource("captured"),
			(stack, level, entity, seed) -> CapturedEntityBoxHelper.hasCapturedEntity(stack) ? 1.0f : 0.0f);
	}

	static void registerGreenprintModelProperties() {
		// Ponderer's showControls supplies custom data only. The preview flag never binds a real file.
		ItemProperties.register(CBItems.GREENPRINT.get(), CreateBiotech.asResource("bound"),
			(stack, level, entity, seed) -> GreenprintItem.isBound(stack)
				|| stack.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).contains("PonderGreenprint")
				? 1.0f : 0.0f);
	}

	static void registerSurgicalKitModelProperties() {
		for (var kit : CBItems.SURGICAL_KITS)
			ItemProperties.register(kit.get(), CreateBiotech.asResource("surgical_tool"),
				(stack, level, entity, seed) -> SurgicalKitItem.modelValue(stack));
	}

	static void registerPoweredCaptureNetModelProperties() {
		ItemProperties.register(CBItems.POWERED_CAPTURE_NET.get(), CreateBiotech.asResource("mounted_net_tier"),
			(stack, level, entity, seed) -> {
				var tier = PoweredCaptureNetBlock.mountedNetTier(stack);
				return tier == null ? 0 : tier.ordinal() + 1;
			});
	}
}
