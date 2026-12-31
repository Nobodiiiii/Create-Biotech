package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.LinkedHashSet;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.authlib.GameProfile;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.entity.PlayerMimicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.item.SpawnEggPlacement;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** A file contains one specimen. Item stacks only identify the file. */
public final class GreenprintData {
	private static final String ENTITY_DATA = "MimicEntity";

	private GreenprintData() {}

	public static CompoundTag capture(LivingEntity target) throws IOException {
		CompoundTag snapshot = snapshot(target);
		if (snapshot == null)
			throw new IOException("No recordable body");
		CompoundTag file = new CompoundTag();
		file.put(ENTITY_DATA, snapshot);
		return file;
	}

	/** Both screens and the server derive donor species from the original specimen. */
	record Specimen(CompoundTag source, EntityType<?> type, @Nullable SurgicalAssembly assembly,
		List<EntityType<?>> donors) {}

	record Upload(Specimen specimen, GreenprintModelSize size) {}

	static Upload readUpload(CompoundTag file) throws IOException {
		GreenprintModelSize size = GreenprintModelSize.read(file);
		if (size == null)
			throw new IOException("Missing or invalid Greenprint model size");
		return new Upload(readSpecimen(file.getCompound(ENTITY_DATA)), size);
	}

	@Nullable
	static Specimen mimicForView(CompoundTag file) {
		// previewEntity clears the mimic flag on its display copy. A cured body still has its assembly.
		CompoundTag source = file.getCompound(ENTITY_DATA);
		if (!source.getBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG))
			return null;
		try {
			return readSpecimen(source);
		} catch (IOException | RuntimeException ignored) {
			// A missing donor must not prevent opening an otherwise displayable Greenprint.
			return null;
		}
	}

	private static Specimen readSpecimen(CompoundTag source) throws IOException {
		EntityType<?> type = EntityType.byString(source.getString("id")).orElseThrow(IOException::new);
		if (type == EntityType.PLAYER)
			throw new IOException("Invalid Greenprint specimen");
		if (type != CBEntityTypes.SLIME_BIONIC.get())
			return new Specimen(source, type, null, List.of(type));

		SurgicalAssembly assembly = SurgicalAssembly.loadCached(source.getCompound("SurgicalAssembly"));
		if (assembly == null || !assembly.isReadyForEntity())
			throw new IOException("Incomplete assembly");
		// A donor can supply many parts, and several donors can belong to one species.
		var donors = new LinkedHashSet<EntityType<?>>();
		for (var part : assembly.sources()) {
			// Mechanical sockets have no donor species and cannot be supplied in a capture box.
			if (part.profile().isProsthetic()) continue;
			var donor = BuiltInRegistries.ENTITY_TYPE.getOptional(part.profile().entityTypeId())
				.orElseThrow(() -> new IOException("Unknown Greenprint donor"));
			donors.add(donor);
		}
		if (donors.isEmpty())
			throw new IOException("Missing biological Greenprint donor");
		return new Specimen(source, type, assembly, List.copyOf(donors));
	}

	static CompoundTag fromUpload(Upload upload, ServerLevel level) throws IOException {
		Specimen specimen = upload.specimen();
		CompoundTag validated = capture(applySpecimen(specimen, specimen.type().create(level)));
		upload.size().writeTo(validated);
		return validated;
	}

	/** Apply the recorded form after spawn-egg initialization, before the mob enters the world. */
	@Nullable
	static Entity spawn(CompoundTag file, SpawnEggPlacement placement) throws IOException {
		Specimen specimen = readSpecimen(file.getCompound(ENTITY_DATA));
		return placement.spawn(specimen.type(), entity -> {
			Mob body = applySpecimen(specimen, entity);
			body.setHealth(body.getMaxHealth());
		});
	}

	/** Rebuild a fresh body from biological fields or a validated assembly. Never load arbitrary mob NBT. */
	private static Mob applySpecimen(Specimen specimen, @Nullable Entity entity) {
		if (!(entity instanceof Mob body))
			throw new IllegalArgumentException("Not a mob");
		CompoundTag source = specimen.source();
		if (body instanceof SlimeBionicEntity bionic) {
			if (specimen.assembly() == null)
				throw new IllegalArgumentException("Missing bionic assembly");
			bionic.setAssembly(specimen.assembly().finishDevouredGrowth().unlinkedProsthetics());
		} else if (body instanceof PlayerMimicEntity mimic) {
			GameProfile profile = PlayerMimicEntity.decodePlayerProfile(source.getCompound("ImitatedPlayer"));
			if (profile == null)
				throw new IllegalArgumentException("Invalid player profile");
			mimic.setImitatedPlayer(profile);
		} else {
			MimicProfile.fromGreenprint(specimen.type(), source).apply(body);
		}
		SlimeMimicHandler.setSlimeMimic(body, source.getBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG));
		return body;
	}

	@Nullable
	public static CompoundTag readForChamber(ItemStack stack) {
		try {
			CompoundTag file = GreenprintFiles.decode(GreenprintFiles.readUploaded(stack));
			if (GreenprintModelSize.read(file) == null)
				return null;
			CompoundTag entity = file.getCompound(ENTITY_DATA);
			EntityType<?> type = EntityType.byString(entity.getString("id")).orElse(null);
			if (type == null || type == EntityType.PLAYER)
				return null;
			boolean body = entity.getBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG)
				|| entity.contains("SurgicalAssembly", Tag.TAG_COMPOUND);
			return body || SlimeMimicHandler.canBecomeSlimeMimic(type) ? file : null;
		} catch (IOException | RuntimeException e) {
			return null;
		}
	}

	@Nullable
	public static CompoundTag cultivationEntity(@Nullable CompoundTag file) {
		CompoundTag entity = specimen(file);
		if (entity == null)
			return null;
		entity.putBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG, true);
		entity.getCompound("NeoForgeData").remove(SlimeMimicHandler.HAUNTED_MIMIC_TAG);
		if (entity.contains("SurgicalAssembly", Tag.TAG_COMPOUND))
			entity.putBoolean("BionicSourceForm", false);
		return entity;
	}

	@Nullable
	private static CompoundTag specimen(@Nullable CompoundTag file) {
		if (file == null || !file.contains(ENTITY_DATA, Tag.TAG_COMPOUND))
			return null;
		CompoundTag entity = file.getCompound(ENTITY_DATA).copy();
		prepareCopy(entity);
		entity.remove("Team");
		return entity;
	}

	@Nullable
	public static CompoundTag previewEntity(CompoundTag file) {
		CompoundTag entity = specimen(file);
		if (entity == null)
			return null;
		// Devourers restore mimic form on load if the flag is absent.
		entity.putBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG, false);
		if (entity.contains("SurgicalAssembly", Tag.TAG_COMPOUND))
			entity.putBoolean("BionicSourceForm", true);
		return entity;
	}

	static boolean canRecord(LivingEntity entity) {
		if (!entity.isAlive() || entity.isSpectator())
			return false;
		// As in the dish, Mob excludes living utility entities such as Create packages.
		return isRecordedBody(entity) || entity instanceof Player
			|| entity instanceof Mob && !(entity instanceof SlimeBionicEntity);
	}

	static boolean recordingAllowed(LivingEntity entity) {
		return recordingAllowed(entity.getType(), SlimeMimicHandler.isSlimeMimic(entity));
	}

	static boolean recordingAllowed(Specimen specimen) {
		return recordingAllowed(specimen.type(), specimen.source().getBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG));
	}

	private static boolean recordingAllowed(EntityType<?> type, boolean mimic) {
		var config = CBConfigs.SERVER.greenprint;
		if ((type == EntityType.PLAYER || type == CBEntityTypes.PLAYER_MIMIC.get()) && !config.allowPlayerRecording.get())
			return false;
		if (type == CBEntityTypes.SLIME_BIONIC.get() && !config.allowBionicRecording.get())
			return false;
		return !mimic || config.allowMimicRecording.get();
	}

	@Nullable
	private static CompoundTag snapshot(LivingEntity source) {
		LivingEntity body = isRecordedBody(source) ? source : biologicalTemplate(source);
		CompoundTag tag = new CompoundTag();
		if (body == null || !body.saveAsPassenger(tag))
			return null;
		// A fresh Devourer defaults to a mimic, even when the recorded donor was cured.
		if (body != source)
			tag.putBoolean(SlimeMimicHandler.SLIME_MIMIC_TAG, false);
		prepareCopy(tag);
		return tag;
	}

	@Nullable
	private static LivingEntity biologicalTemplate(LivingEntity source) {
		// Never serialize a player's entity data or copy a donor's inventory and ownership.
		GameProfile player;
		if (source instanceof Player target)
			player = target.getGameProfile();
		else if (source instanceof PlayerMimicEntity target)
			player = target.getImitatedPlayer();
		else {
			MimicProfile profile = MimicProfile.capture(source);
			return profile == null ? null : profile.createBiologicalEntity(source.level());
		}
		if (player == null)
			return null;
		PlayerMimicEntity mimic = CBEntityTypes.PLAYER_MIMIC.get().create(source.level());
		if (mimic == null)
			return null;
		mimic.setImitatedPlayer(player);
		return mimic.getImitatedPlayer() == null ? null : mimic;
	}

	private static boolean isRecordedBody(LivingEntity entity) {
		if (entity instanceof Player)
			return false;
		// Curing changes a bionic body's mimic flag, but preserves its assembly and source form.
		return entity instanceof SlimeBionicEntity bionic
			? bionic.getAssembly() != null : SlimeMimicHandler.isSlimeMimic(entity);
	}

	private static void prepareCopy(CompoundTag data) {
		// Identity and world links belong to the original. The snapshot represents only the clicked creature.
		for (String field : List.of("UUID", "Pos", "Motion", "Passengers", "Leash", "FallDistance",
			"OnGround", "PortalCooldown"))
			data.remove(field);
		// Previews and cultivation also consume older files directly, bypassing applySpecimen.
		if (data.get("SurgicalAssembly") instanceof CompoundTag assembly)
			SurgicalAssembly.finishDevouredGrowthInCopy(assembly);
		if (data.get(SlimeBionicEntity.PENDING_GROWTH_TAG) instanceof CompoundTag pending)
			SurgicalAssembly.finishDevouredGrowthInCopy(pending);
	}
}
