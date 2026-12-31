package com.nobodiiiii.createbiotech.registry;

import static com.nobodiiiii.createbiotech.registry.CBConfigs.*;

import java.util.List;

import net.minecraft.world.entity.EntityType;
import net.neoforged.neoforge.common.ModConfigSpec;

/** Feature configuration definitions; CBConfigs retains its public section types. */
public final class CBMachineConfigSections {
	private CBMachineConfigSections() {}


	public static class ExperiencePump {
		public final ModConfigSpec.BooleanValue allowPlayerXpDrain;
		public final ModConfigSpec.BooleanValue allowOrbDrain;
		public final ModConfigSpec.BooleanValue allowItemXpDrain;
		public final ModConfigSpec.IntValue maxTransferPerTick;
		public final ModConfigSpec.DoubleValue nozzleAttractionRangeAt256Rpm;
		public final ModConfigSpec.BooleanValue emitOrbsFromOpenPipes;

		ExperiencePump(ModConfigSpec.Builder builder) {
			builder.push("experiencePump");
			allowPlayerXpDrain = builder
				.comment("Allow an open experience pump input to drain experience from players.")
				.define("allowPlayerXpDrain", true);
			allowOrbDrain = builder
				.comment("Allow an open experience pump input to drain and attract experience orbs.")
				.define("allowOrbDrain", true);
			allowItemXpDrain = builder
				.comment("Allow experience pumps to consume supported experience items from inventories.")
				.define("allowItemXpDrain", true);
			maxTransferPerTick = builder
				.comment("Maximum experience points transferred by one pump per tick. 0 keeps the RPM-derived rate unlimited.")
				.defineInRange("maxTransferPerTick", 0, 0, Integer.MAX_VALUE);
			nozzleAttractionRangeAt256Rpm = builder
				.comment("Experience-orb attraction radius, in blocks, for an input nozzle at 256 RPM.")
				.defineInRange("nozzleAttractionRangeAt256Rpm", 16.5d, 0.0d, 128.0d);
			emitOrbsFromOpenPipes = builder
				.comment("Convert experience fluid leaving open pipe ends back into experience orbs.")
				.define("emitOrbsFromOpenPipes", true);
			builder.pop();
		}
	}

	public static class BioPackager {
		public final ModConfigSpec.BooleanValue enableContraptionLethalCapture;
		public final ModConfigSpec.IntValue cycleTicks;

		BioPackager(ModConfigSpec.Builder builder) {
			builder.push("bioPackager");
			enableContraptionLethalCapture = builder
				.comment("Allow moving bio-packagers to replace a contraption's lethal mob hit with capture.")
				.define("enableContraptionLethalCapture", true);
			cycleTicks = builder
				.comment("Duration of one tray movement for biological capture, release, or blast chamber operations.")
				.defineInRange("cycleTicks", 20, 6, 1200);
			builder.pop();
		}
	}

	public static class PetriDish {
		public final ModConfigSpec.IntValue configVersion;
		public final ModConfigSpec.IntValue scanInterval;
		public final ModConfigSpec.IntValue scanRadius;
		public final ModConfigSpec.IntValue fluidPerHealth;
		public final ModConfigSpec.IntValue tankCapacity;
		public final ModConfigSpec.BooleanValue requireNearbyMatchingEntity;

		PetriDish(ModConfigSpec.Builder builder) {
			builder.push("petriDish");
			configVersion = builder
				.comment("Internal migration marker. Do not edit.")
				.defineInRange("configVersion", 0, 0, PETRI_DISH_CONFIG_VERSION);
			scanInterval = builder.defineInRange("scanInterval", 20, 1, Integer.MAX_VALUE);
			scanRadius = builder.defineInRange("scanRadius", 2, 0, 64);
			fluidPerHealth = builder.defineInRange("fluidPerHealth", PETRI_DISH_DEFAULT_FLUID_PER_HEALTH, 1, Integer.MAX_VALUE);
			tankCapacity = builder
				.comment("Petri Dish capacity in mB. One tank must cover the full cost (50 HP at default settings).")
				.defineInRange("tankCapacity", PETRI_DISH_DEFAULT_TANK_CAPACITY, 1, Integer.MAX_VALUE);
			requireNearbyMatchingEntity = builder.define("requireNearbyMatchingEntity", true);
			builder.pop();
		}
	}

	public static final class LargeCultureChamber {
		// Loaded cores recheck their cached specimen once when the server config changes.
		public volatile int revision;
		public final ModConfigSpec.IntValue fluidPerHealth;
		public final ModConfigSpec.IntValue minGrowthTicks;
		public final ModConfigSpec.IntValue maxFluidPerTick;
		public final ModConfigSpec.IntValue restartDelay;
		public final ModConfigSpec.DoubleValue burstRatio;
		public final ModConfigSpec.DoubleValue maxGrowthRatio;
		public final ModConfigSpec.DoubleValue maxHealth;
		public final ModConfigSpec.IntValue maxChamberSize;
		public final ModConfigSpec.BooleanValue allowBurstDamage;
		public final ModConfigSpec.EnumValue<EntityListMode> entityListMode;
		public final ModConfigSpec.ConfigValue<List<? extends String>> entityAllowlist;
		public final ModConfigSpec.ConfigValue<List<? extends String>> entityDenylist;

		LargeCultureChamber(ModConfigSpec.Builder builder) {
			builder.translation("create_biotech.configuration.largeCultureChamber").push("largeCultureChamber");
			fluidPerHealth = builder.comment("Liquid Living Slime in mB per rounded-up maximum HP. 0 inherits petriDish.fluidPerHealth.")
				.translation("create_biotech.configuration.largeCultureChamber.fluidPerHealth")
				.defineInRange("fluidPerHealth", 0, 0, 10000);
			minGrowthTicks = builder.comment("Minimum feeding time in ticks, excluding growth animation and packing.")
				.translation("create_biotech.configuration.largeCultureChamber.minGrowthTicks")
				.defineInRange("minGrowthTicks", 40, 1, 12000);
			maxFluidPerTick = builder.comment("Additional intake limit in mB/t shared by all ports. 0 disables this limit.")
				.translation("create_biotech.configuration.largeCultureChamber.maxFluidPerTick")
				.defineInRange("maxFluidPerTick", 0, 0, Integer.MAX_VALUE);
			restartDelay = builder.comment("Ticks to wait after the hatch closes or the last occupant leaves.")
				.translation("create_biotech.configuration.largeCultureChamber.restartDelay")
				.defineInRange("restartDelay", 10, 0, 1200);
			burstRatio = builder.comment("Largest ratio of body size to interior size on any axis that still allows packing.")
				.translation("create_biotech.configuration.largeCultureChamber.burstRatio")
				.defineInRange("burstRatio", 1.25, 1.0, 4.0);
			maxGrowthRatio = builder.comment("Larger bodies cannot grow. Values at or below burstRatio disable bursting.")
				.translation("create_biotech.configuration.largeCultureChamber.maxGrowthRatio")
				.defineInRange("maxGrowthRatio", 2.0, 1.0, 8.0);
			maxHealth = builder.comment("Maximum HP of a creature that can be grown. 0 allows any health.")
				.translation("create_biotech.configuration.largeCultureChamber.maxHealth")
				.defineInRange("maxHealth", 0.0, 0.0, Double.MAX_VALUE);
			maxChamberSize = builder.comment("Maximum exterior width, height and depth in blocks for new chambers.")
				.translation("create_biotech.configuration.largeCultureChamber.maxChamberSize")
				.defineInRange("maxChamberSize", 32, 4, 32);
			allowBurstDamage = builder.comment("Break the walls and lid when an oversized creature emerges. Otherwise release it inside.")
				.translation("create_biotech.configuration.largeCultureChamber.allowBurstDamage")
				.define("allowBurstDamage", true);
			entityListMode = builder.comment("Additional restriction on the entity type grown by the chamber, including mimics.")
				.translation("create_biotech.configuration.largeCultureChamber.entityListMode")
				.defineEnum("entityListMode", EntityListMode.ALLOW_ALL);
			entityAllowlist = defineResourceLocationList(
				builder.translation("create_biotech.configuration.largeCultureChamber.entityAllowlist"), "entityAllowlist", List.of());
			entityDenylist = defineResourceLocationList(
				builder.translation("create_biotech.configuration.largeCultureChamber.entityDenylist"), "entityDenylist", List.of());
			builder.pop();
		}

		public boolean allows(EntityType<?> type) {
			return isEntityTypeAllowed(type, entityListMode.get(), entityAllowlist.get(), entityDenylist.get());
		}
	}

	public static final class Greenprint {
		public final ModConfigSpec.IntValue maxGreenprintsPerPlayer;
		public final ModConfigSpec.IntValue maxUploadSize;
		public final ModConfigSpec.IntValue uploadTimeout;
		public final ModConfigSpec.IntValue greenprintUses;
		public final ModConfigSpec.BooleanValue requireDonors;
		public final ModConfigSpec.BooleanValue consumeDonors;
		public final ModConfigSpec.BooleanValue allowPlayerRecording;
		public final ModConfigSpec.BooleanValue allowBionicRecording;
		public final ModConfigSpec.BooleanValue allowMimicRecording;
		public final ModConfigSpec.BooleanValue allowCreativeRelease;
		public final ModConfigSpec.BooleanValue allowSurvivalImport;

		Greenprint(ModConfigSpec.Builder builder) {
			builder.translation("create_biotech.configuration.greenprint").push("greenprint");
			maxGreenprintsPerPlayer = builder.comment("Server files per player. Refuse new files at the limit without removing old ones. 0 is unlimited.")
				.translation("create_biotech.configuration.greenprint.maxGreenprintsPerPlayer")
				.defineInRange("maxGreenprintsPerPlayer", 100, 0, Integer.MAX_VALUE);
			maxUploadSize = builder.comment("Maximum compressed upload size in decimal KB, within the packet limit.")
				.translation("create_biotech.configuration.greenprint.maxUploadSize")
				.defineInRange("maxUploadSize", 256, 1, 1040);
			uploadTimeout = builder.comment("Cancel a table upload after this many ticks without a packet.")
				.translation("create_biotech.configuration.greenprint.uploadTimeout")
				.defineInRange("uploadTimeout", 600, 1, 72000);
			greenprintUses = builder.comment("Completed chamber cultivations per sheet. 0 allows unlimited uses.")
				.translation("create_biotech.configuration.greenprint.greenprintUses")
				.defineInRange("greenprintUses", 0, 0, Integer.MAX_VALUE);
			requireDonors = builder.comment("Require the donor species in boxes or capture nets for survival table imports.")
				.translation("create_biotech.configuration.greenprint.requireDonors")
				.define("requireDonors", true);
			consumeDonors = builder.comment("Consume the required creatures after a successful import, keeping their containers. Ignored when requireDonors is off.")
				.translation("create_biotech.configuration.greenprint.consumeDonors")
				.define("consumeDonors", false);
			allowPlayerRecording = builder.comment("Allow recording players and player mimics and importing their files.")
				.translation("create_biotech.configuration.greenprint.allowPlayerRecording")
				.define("allowPlayerRecording", true);
			allowBionicRecording = builder.comment("Allow recording and importing assembled bionic creatures.")
				.translation("create_biotech.configuration.greenprint.allowBionicRecording")
				.define("allowBionicRecording", true);
			allowMimicRecording = builder.comment("Allow recording and importing creatures in mimic form.")
				.translation("create_biotech.configuration.greenprint.allowMimicRecording")
				.define("allowMimicRecording", true);
			allowCreativeRelease = builder.comment("Allow creative players to sneak-use a Greenprint to release the creature.")
				.translation("create_biotech.configuration.greenprint.allowCreativeRelease")
				.define("allowCreativeRelease", true);
			allowSurvivalImport = builder.comment("Allow non-creative players to upload files at the Greenprint Table.")
				.translation("create_biotech.configuration.greenprint.allowSurvivalImport")
				.define("allowSurvivalImport", true);
			builder.pop();
		}
	}

	public static class SpiderAssemblyTable {
		public final ModConfigSpec.IntValue fluidCapacityPerLeg;
		public final ModConfigSpec.DoubleValue deployerBaseDuration;
		public final ModConfigSpec.IntValue sawFallbackDuration;
		public final ModConfigSpec.DoubleValue sawSpeedDivisor;

		SpiderAssemblyTable(ModConfigSpec.Builder builder) {
			builder.push("spiderAssemblyTable");
			fluidCapacityPerLeg = builder.defineInRange("fluidCapacityPerLeg", 1000, 1, Integer.MAX_VALUE);
			deployerBaseDuration = builder.defineInRange("deployerBaseDuration", 2000.0d, 1.0d, Double.MAX_VALUE);
			sawFallbackDuration = builder.defineInRange("sawFallbackDuration", 50, 1, Integer.MAX_VALUE);
			sawSpeedDivisor = builder.defineInRange("sawSpeedDivisor", 24.0d, 0.0001d, Double.MAX_VALUE);
			builder.pop();
		}
	}

	public static class SurgicalTable {
		public final ModConfigSpec.BooleanValue consumeInteractionItems;

		SurgicalTable(ModConfigSpec.Builder builder) {
			builder.push("surgicalTable");
			consumeInteractionItems = builder
				.comment("Whether successful surgical-table interactions consume held materials or damage tools. "
					+ "Anatomical joints are always consumed; cardboard boxes still change between their empty "
					+ "and filled states.")
				.define("consumeInteractionItems", false);
			builder.pop();
		}
	}

	public static class SquidPrinter {
		public final ModConfigSpec.IntValue tankCapacity;
		public final ModConfigSpec.IntValue finishingTicks;
		public final ModConfigSpec.BooleanValue dehydrationKillsSquid;

		SquidPrinter(ModConfigSpec.Builder builder) {
			builder.push("squidPrinter");
			tankCapacity = builder.defineInRange("tankCapacity", 1000, 1, Integer.MAX_VALUE);
			finishingTicks = builder.defineInRange("finishingTicks", 5, 0, Integer.MAX_VALUE);
			dehydrationKillsSquid = builder
				.comment("Whether squid printers warn and eventually lose their squid after running out of water. "
					+ "Disabling this also resets dehydration progress and hides the dehydration Ponder demonstration.")
				.translation("create_biotech.configuration.dehydrationKillsSquid")
				.define("dehydrationKillsSquid", true);
			builder.pop();
		}
	}

	public static class EvokerEnchantingChamber {
		public final ModConfigSpec.IntValue castDurationTicksPerLevel;
		public final ModConfigSpec.IntValue fluidPerLevel;
		public final ModConfigSpec.IntValue cacheCapacity;

		EvokerEnchantingChamber(ModConfigSpec.Builder builder) {
			builder.push("evokerEnchantingChamber");
			castDurationTicksPerLevel = builder.defineInRange("castDurationTicksPerLevel", 40, 1, Integer.MAX_VALUE);
			fluidPerLevel = builder.defineInRange("fluidPerLevel", 1000, 1, Integer.MAX_VALUE);
			cacheCapacity = builder.defineInRange("cacheCapacity", 4000, 1, Integer.MAX_VALUE);
			builder.pop();
		}
	}
}
