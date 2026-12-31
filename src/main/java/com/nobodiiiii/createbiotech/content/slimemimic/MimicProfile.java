package com.nobodiiiii.createbiotech.content.slimemimic;

import static java.util.Map.entry;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.google.common.collect.Interner;
import com.google.common.collect.Interners;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;

import net.minecraft.core.registries.BuiltInRegistries;
import com.nobodiiiii.createbiotech.registry.CBAttachmentTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.AgeableMob;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/**
 * Stable biological data plus an immutable render-only snapshot. Gameplay entities
 * receive only the small stable-data whitelist; preview entities may additionally load
 * the sanitized snapshot so paper boxes and surgical parts retain their exact appearance.
 */
public final class MimicProfile {
	private static final ResourceLocation PROSTHETIC = ResourceLocation.fromNamespaceAndPath("create_biotech", "prosthetic_joint");

	/** A mechanical socket has a fixed surgical mesh and no biological donor entity. */
	public static MimicProfile prosthetic() {
		return POOL.intern(new MimicProfile(PROSTHETIC, new CompoundTag(), new CompoundTag(), null));
	}

	public boolean isProsthetic() {
		return PROSTHETIC.equals(entityTypeId);
	}

	private static final int CURRENT_VERSION = 2;
	private static final String VERSION_TAG = "Version";
	private static final String ENTITY_TYPE_TAG = "EntityType";
	private static final String STABLE_DATA_TAG = "StableData";
	private static final String PREVIEW_DATA_TAG = "PreviewData";
	private static final String BABY_TAG = "Baby";
	private static final String ATTRIBUTES_TAG = "attributes";
	private static final String DEVOURED_ANCHOR_TAG = "DevouredAnchor";
	private static final String DEVOURED_NORMAL_TAG = "DevouredSurfaceNormal";
	private static final String DEVOURED_SLIDE_TAG = "DevouredSlide";
	private static final String VILLAGER_DATA_TAG = "VillagerData";
	private static final String VILLAGER_TYPE_TAG = "type";

	private static final Map<EntityType<?>, List<String>> STABLE_FIELDS = Map.ofEntries(
		entry(EntityType.AXOLOTL, List.of("Variant")),
		entry(EntityType.BOGGED, List.of("sheared")),
		entry(EntityType.CAT, List.of("variant")),
		entry(EntityType.FOX, List.of("Type")),
		entry(EntityType.FROG, List.of("variant")),
		entry(EntityType.GOAT, List.of("IsScreamingGoat", "HasLeftHorn", "HasRightHorn")),
		entry(EntityType.HORSE, List.of("Variant")),
		entry(EntityType.LLAMA, List.of("Variant", "Strength")),
		entry(EntityType.TRADER_LLAMA, List.of("Variant", "Strength")),
		entry(EntityType.MAGMA_CUBE, List.of("Size")),
		entry(EntityType.MOOSHROOM, List.of("Type")),
		entry(EntityType.PANDA, List.of("MainGene", "HiddenGene")),
		entry(EntityType.PARROT, List.of("Variant")),
		entry(EntityType.PHANTOM, List.of("Size")),
		entry(EntityType.RABBIT, List.of("RabbitType")),
		entry(EntityType.SHEEP, List.of("Color")),
		entry(EntityType.SHULKER, List.of("Color")),
		entry(EntityType.SLIME, List.of("Size")),
		entry(EntityType.SNOW_GOLEM, List.of("Pumpkin")),
		entry(EntityType.TADPOLE, List.of("Age")),
		entry(EntityType.TROPICAL_FISH, List.of("Variant")),
		entry(EntityType.WOLF, List.of("variant"))
	);

	/**
	 * Canonical pool for decoded profiles.
	 *
	 * <p>Every surgical subject decodes its own profile, so the parts cut from one creature end up
	 * holding equal but distinct instances. That matters because a profile is a render-cache key:
	 * {@code equals} short-circuits on identity, but across two instances it has to walk the entire
	 * preview NBT, and the shared render-plan cache is looked up several times per subject per frame.
	 * Interning on decode makes all of them the same object, turning those comparisons into pointer
	 * checks and collapsing the duplicated tags to one copy.
	 *
	 * <p>Weak, so a profile is collected as soon as nothing references it; equal profiles are
	 * interchangeable by definition, since this type is immutable and compares by full content.
	 */
	private static final Interner<MimicProfile> POOL = Interners.newWeakInterner();

	private final ResourceLocation entityTypeId;	private final CompoundTag stableData;
	private final CompoundTag previewData;
	@Nullable private transient MimicProfile nativeRenderProfile;
	@Nullable private final Vec3 devouredAnchor;
	@Nullable private final Vec3 devouredSurfaceNormal;
	private final Vec3 devouredSlide;
	@Nullable
	private final Boolean baby;
	private final BiologicalKey biologicalKey;
	/**
	 * Profiles are immutable and are used as render-cache keys several times per subject per frame,
	 * so the recursive tag hash is paid once here instead of on every lookup.
	 */
	private final int hash;

	private MimicProfile(ResourceLocation entityTypeId, CompoundTag stableData, CompoundTag previewData,
		@Nullable Boolean baby) {
		this.entityTypeId = entityTypeId;
		// Both callers hand over tags they just built: sanitizeSavedData starts from a new CompoundTag
		// and sanitizePreviewData from source.copy(). Copying again duplicated the whole entity NBT -
		// kilobytes for a villager - on every profile, including one per fragment on a mimic's death.
		this.stableData = stableData;
		this.previewData = previewData;
		var anchor = previewData.get(DEVOURED_ANCHOR_TAG);
		this.devouredAnchor = anchor == null ? null : Vec3.CODEC.parse(NbtOps.INSTANCE, anchor).result()
			.filter(p -> Math.abs(p.x) <= devouredWidth() / 2d && Math.abs(p.y) <= devouredHeight() / 2d
				&& Math.abs(p.z) <= devouredWidth() / 2d).orElse(null);
		var normal = previewData.get(DEVOURED_NORMAL_TAG);
		devouredSurfaceNormal = normal == null ? null : Vec3.CODEC.parse(NbtOps.INSTANCE, normal).result()
			.filter(n -> Math.abs(n.lengthSqr() - 1) < 1e-6).orElse(null);
		var slide = previewData.get(DEVOURED_SLIDE_TAG);
		devouredSlide = slide == null ? Vec3.ZERO : Vec3.CODEC.parse(NbtOps.INSTANCE, slide).result()
			.filter(v -> v.lengthSqr() <= 16 * SurgicalAssembly.MAX_BODY_SIZE * SurgicalAssembly.MAX_BODY_SIZE).orElse(Vec3.ZERO);
		this.baby = baby;
		this.biologicalKey = new BiologicalKey(entityTypeId, stableData, baby);
		this.hash = Objects.hash(entityTypeId, this.stableData, this.previewData, baby);
	}

	@Nullable
	public static MimicProfile capture(LivingEntity entity) {
		ResourceLocation entityTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		if (entityTypeId == null)
			return null;

		CompoundTag completeData = entity.saveWithoutId(new CompoundTag());
		CompoundTag stableData = new CompoundTag();

		if (entity instanceof AgeableMob) {
			copyField(completeData, stableData, "Age");
			copyField(completeData, stableData, "ForcedAge");
		}

		for (String field : stableFields(entity.getType()))
			copyField(completeData, stableData, field);

		if (entity.getType() == EntityType.VILLAGER || entity.getType() == EntityType.ZOMBIE_VILLAGER)
			copyVillagerType(completeData, stableData);

		Boolean baby = entity instanceof Mob && !(entity instanceof AgeableMob) ? entity.isBaby() : null;
		return POOL.intern(new MimicProfile(entityTypeId, stableData, sanitizePreviewData(completeData), baby));
	}

	static MimicProfile fromGreenprint(EntityType<?> type, CompoundTag entity) {
		Boolean baby = entity.contains("IsBaby", Tag.TAG_BYTE) ? entity.getBoolean("IsBaby") : null;
		return POOL.intern(new MimicProfile(BuiltInRegistries.ENTITY_TYPE.getKey(type),
			sanitizeSavedData(type, entity), new CompoundTag(), baby));
	}

	@Nullable
	public static MimicProfile load(CompoundTag tag) {
		int version = tag.getInt(VERSION_TAG);
		if ((version != 1 && version != CURRENT_VERSION)
			|| !tag.contains(ENTITY_TYPE_TAG, Tag.TAG_STRING))
			return null;

		ResourceLocation entityTypeId = ResourceLocation.tryParse(tag.getString(ENTITY_TYPE_TAG));
		if (entityTypeId == null)
			return null;

		if (PROSTHETIC.equals(entityTypeId)) return prosthetic();

		CompoundTag savedStableData = tag.contains(STABLE_DATA_TAG, Tag.TAG_COMPOUND)
			? tag.getCompound(STABLE_DATA_TAG) : new CompoundTag();
		EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(entityTypeId)
			.orElse(null);
		CompoundTag stableData = sanitizeSavedData(entityType, savedStableData);
		CompoundTag previewData = version >= 2 && tag.contains(PREVIEW_DATA_TAG, Tag.TAG_COMPOUND)
			? sanitizePreviewData(tag.getCompound(PREVIEW_DATA_TAG)) : new CompoundTag();
		Boolean baby = tag.contains(BABY_TAG, Tag.TAG_BYTE) ? tag.getBoolean(BABY_TAG) : null;
		return POOL.intern(new MimicProfile(entityTypeId, stableData, previewData, baby));
	}

	/** Retain the intact donor until its native cuboids and seams are measured for surgery. */
	public MimicProfile asDevouredForm(float width, float height, long gameTime) {
		return asDevouredForm(width, height, gameTime, 0);
	}

	public MimicProfile asDevouredForm(float width, float height, long gameTime, double burial) {
		return asDevouredForm(width, height, gameTime, burial, null);
	}

	public MimicProfile asDevouredForm(float width, float height, long gameTime, double burial, @Nullable Vec3 localAnchor) {
		return asDevouredForm(width, height, gameTime, burial, localAnchor, null, Vec3.ZERO);
	}

	public MimicProfile asDevouredForm(float width, float height, long gameTime, double burial, @Nullable Vec3 localAnchor,
		@Nullable Vec3 surfaceNormal, Vec3 localSlide) {
		CompoundTag data = previewData.copy();
		data.putFloat("DevouredWidth", width);
		data.putFloat("DevouredHeight", height);
		data.putLong("DevouredAt", gameTime);
		data.putDouble("DevouredBurial", burial);
		if (localAnchor == null) data.remove(DEVOURED_ANCHOR_TAG);
		else data.put(DEVOURED_ANCHOR_TAG, Vec3.CODEC.encodeStart(NbtOps.INSTANCE, localAnchor).getOrThrow());
		if (surfaceNormal == null) data.remove(DEVOURED_NORMAL_TAG);
		else data.put(DEVOURED_NORMAL_TAG, Vec3.CODEC.encodeStart(NbtOps.INSTANCE, surfaceNormal).getOrThrow());
		if (localSlide.equals(Vec3.ZERO)) data.remove(DEVOURED_SLIDE_TAG);
		else data.put(DEVOURED_SLIDE_TAG, Vec3.CODEC.encodeStart(NbtOps.INSTANCE, localSlide).getOrThrow());
		return POOL.intern(new MimicProfile(entityTypeId, stableData, data, baby));
	}

	/** A measured donor uses its ordinary model and cube IDs in the world and on the surgical table. */
	public MimicProfile withNativePreyCubes() {
		if (!isDevouredForm() || hasNativePreyCubes()) return this;
		var data = previewData.copy();
		data.putBoolean("DevouredNativeCubes", true);
		return POOL.intern(new MimicProfile(entityTypeId, stableData, data, baby));
	}

	public boolean hasNativePreyCubes() { return previewData.getBoolean("DevouredNativeCubes"); }

	private static boolean hasInstalledGrowthClock(CompoundTag data) {
		return data.getBoolean("DevouredNativeCubes") && data.contains("DevouredAt", Tag.TAG_LONG);
	}

	/** Edit only the detached snapshot of installed prey. Pending donors get their clock at installation. */
	public static void finishDevouredGrowthInCopy(CompoundTag profile) {
		if (profile.get(PREVIEW_DATA_TAG) instanceof CompoundTag data && hasInstalledGrowthClock(data))
			data.putLong("DevouredAt", -SurgicalAssembly.DEVOUR_GROWTH_TICKS);
	}

	public MimicProfile withGrowthStart(long gameTime) {
		if (!hasInstalledGrowthClock(previewData) || devouredAt() == gameTime) return this;
		var data = previewData.copy();
		data.putLong("DevouredAt", gameTime);
		return POOL.intern(new MimicProfile(entityTypeId, stableData, data, baby));
	}

	/** The native model captured for measurement is also the model drawn when the growth clock starts. */
	public MimicProfile renderProfile() {
		if (!hasNativePreyCubes()) return this;
		if (nativeRenderProfile == null) {
			var data = previewData.copy();
			for (var key : List.of("DevouredNativeCubes", "DevouredWidth", "DevouredHeight", "DevouredAt",
				"DevouredBurial", DEVOURED_ANCHOR_TAG, DEVOURED_NORMAL_TAG, DEVOURED_SLIDE_TAG)) data.remove(key);
			nativeRenderProfile = POOL.intern(new MimicProfile(entityTypeId, stableData, data, baby));
		}
		return nativeRenderProfile;
	}
	public boolean needsPreyTopology() { return isDevouredForm() && !hasNativePreyCubes(); }

	public boolean isDevouredForm() {
		return previewData.contains("DevouredAt", Tag.TAG_LONG) && devouredWidth() > 0 && devouredHeight() > 0
			&& devouredWidth() <= SurgicalAssembly.MAX_BODY_SIZE && devouredHeight() <= SurgicalAssembly.MAX_BODY_SIZE;
	}
	public float devouredWidth() { return previewData.getFloat("DevouredWidth"); }
	public float devouredHeight() { return previewData.getFloat("DevouredHeight"); }
	public long devouredAt() { return previewData.getLong("DevouredAt"); }
	@Nullable public Vec3 devouredSurfaceNormal() { return devouredSurfaceNormal; }
	public Vec3 devouredSlide() { return devouredSlide; }
	public double devouredBurial() {
		double depth = previewData.getDouble("DevouredBurial");
		double limit = devouredAnchor == null ? devouredHeight() / 2d
			: Math.hypot(devouredHeight(), Math.sqrt(2) * devouredWidth()) / 2d;
		return Double.isFinite(depth) ? Math.clamp(depth, 0, limit) : 0;
	}

	/** Point on the attachment face, in the prey's unrotated coordinates relative to its center. */
	public Vec3 devouredAnchor() {
		return devouredAnchor != null ? devouredAnchor : new Vec3(0, devouredBurial() - devouredHeight() / 2d, 0);
	}

	public int stableInt(String field) {
		return stableData.getInt(field);
	}

	public CompoundTag save() {
		CompoundTag tag = new CompoundTag();
		tag.putInt(VERSION_TAG, CURRENT_VERSION);
		tag.putString(ENTITY_TYPE_TAG, entityTypeId.toString());
		if (!stableData.isEmpty())
			tag.put(STABLE_DATA_TAG, stableData.copy());
		if (!previewData.isEmpty())
			tag.put(PREVIEW_DATA_TAG, previewData.copy());
		if (baby != null)
			tag.putBoolean(BABY_TAG, baby);
		return tag;
	}

	public ResourceLocation entityTypeId() {
		return entityTypeId;
	}

	@Nullable
	public Boolean baby() {
		return baby;
	}

	/** Cache key containing only stable biological state, never the potentially large preview NBT. */
	public BiologicalKey biologicalKey() {
		return biologicalKey;
	}

	@Override
	public boolean equals(Object other) {
		if (this == other)
			return true;
		if (!(other instanceof MimicProfile profile))
			return false;
		return hash == profile.hash
			&& entityTypeId.equals(profile.entityTypeId)
			&& stableData.equals(profile.stableData)
			&& previewData.equals(profile.previewData)
			&& Objects.equals(baby, profile.baby);
	}

	@Override
	public int hashCode() {
		return hash;
	}

	/**
	 * Creates the source-model adapter used by client renderers. The returned entity is
	 * deliberately not added to the level and contains only the stable appearance data
	 * captured by this profile.
	 */
	@Nullable
	public LivingEntity createPreviewEntity(Level level) {
		// Only a key for the normal surgical preview cache. No donor model or entity NBT is read.
		if (isProsthetic()) return EntityType.ARMOR_STAND.create(level);
		EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(entityTypeId)
			.orElse(null);
		if (entityType == null)
			return null;

		net.minecraft.world.entity.Entity created = entityType.create(level);
		if (!(created instanceof LivingEntity living))
			return null;

		if (!previewData.isEmpty())
			living.load(previewData.copy());
		// Never the source creature's UUID, but not a fresh random one either: renderers and texture
		// mods seed per-entity animation or variants from the UUID, so a preview rebuilt after a reload
		// or re-placement must present the same one. Keyed by type only, so it survives NBT drift.
		living.setUUID(UUID.nameUUIDFromBytes(("create_biotech:mimic_preview/" + entityTypeId)
			.getBytes(StandardCharsets.UTF_8)));
		apply(living);
		// Some donors restore a visible name themselves when their appearance data is loaded.
		living.setCustomName(null);
		living.setCustomNameVisible(false);
		SlimeMimicHandler.setSlimeMimic(living, true);
		living.setYRot(0.0f);
		living.setXRot(0.0f);
		living.yRotO = 0.0f;
		living.xRotO = 0.0f;
		living.yBodyRot = 0.0f;
		living.yBodyRotO = 0.0f;
		living.yHeadRot = 0.0f;
		living.yHeadRotO = 0.0f;
		living.tickCount = 0;
		return living;
	}

	/**
	 * Creates a clean, unspawned donor used by biological feature probes. Unlike a preview entity,
	 * this deliberately ignores render-only NBT, equipment, effects and other transient state.
	 */
	@Nullable
	public LivingEntity createBiologicalEntity(Level level) {
		EntityType<?> entityType = BuiltInRegistries.ENTITY_TYPE.getOptional(entityTypeId)
			.orElse(null);
		if (entityType == null)
			return null;
		net.minecraft.world.entity.Entity created = entityType.create(level);
		if (!(created instanceof LivingEntity living))
			return null;
		apply(living);
		return living;
	}

	public boolean matches(@Nullable ResourceLocation expectedEntityTypeId) {
		return entityTypeId.equals(expectedEntityTypeId);
	}

	public void apply(LivingEntity entity) {
		ResourceLocation targetTypeId = BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType());
		if (!matches(targetTypeId))
			return;

		if (!stableData.isEmpty()) {
			CompoundTag mergedData = entity.saveWithoutId(new CompoundTag());
			UUID originalUuid = entity.getUUID();

			// Do not reload the pre-profile attribute snapshot. Some stable features,
			// notably slime size, intentionally recalculate their base attributes.
			mergedData.remove(ATTRIBUTES_TAG);
			mergedData.merge(stableData);
			entity.load(mergedData);
			entity.setUUID(originalUuid);
		}

		if (baby != null && entity instanceof Mob mob && !(entity instanceof AgeableMob))
			mob.setBaby(baby);

		// A cultivated entity is new life, not a copy of the source's injuries.
		entity.setHealth(entity.getMaxHealth());
	}

	private static List<String> stableFields(EntityType<?> type) {
		return CBEntityTypes.DEVOURER.getId().equals(BuiltInRegistries.ENTITY_TYPE.getKey(type)) ? List.of("Size") : STABLE_FIELDS.getOrDefault(type, List.of());
	}

	private static void copyField(CompoundTag source, CompoundTag target, String field) {
		Tag value = source.get(field);
		if (value != null)
			target.put(field, value.copy());
	}

	private static void copyVillagerType(CompoundTag source, CompoundTag target) {
		if (!source.contains(VILLAGER_DATA_TAG, Tag.TAG_COMPOUND))
			return;
		CompoundTag sourceVillagerData = source.getCompound(VILLAGER_DATA_TAG);
		Tag villagerType = sourceVillagerData.get(VILLAGER_TYPE_TAG);
		if (villagerType == null)
			return;
		CompoundTag stableVillagerData = new CompoundTag();
		stableVillagerData.put(VILLAGER_TYPE_TAG, villagerType.copy());
		target.put(VILLAGER_DATA_TAG, stableVillagerData);
	}

	private static CompoundTag sanitizeSavedData(@Nullable EntityType<?> entityType, CompoundTag savedData) {
		CompoundTag sanitizedData = new CompoundTag();
		if (entityType == null)
			return sanitizedData;

		// Age is shared by AgeableMob and tadpoles. Unsupported entity classes
		// simply ignore these keys when the filtered data is merged back in.
		copyField(savedData, sanitizedData, "Age");
		copyField(savedData, sanitizedData, "ForcedAge");
		for (String field : stableFields(entityType))
			copyField(savedData, sanitizedData, field);

		if (entityType == EntityType.VILLAGER || entityType == EntityType.ZOMBIE_VILLAGER)
			copyVillagerType(savedData, sanitizedData);
		return sanitizedData;
	}

	private static CompoundTag sanitizePreviewData(CompoundTag source) {
		CompoundTag preview = source.copy();
		String key = net.neoforged.neoforge.attachment.AttachmentHolder.ATTACHMENTS_NBT_KEY;
		if (preview.contains(key, Tag.TAG_COMPOUND)) {
			var attachments = preview.getCompound(key);
			attachments.remove(CBAttachmentTypes.DEVOURER_INVENTORY.getId().toString());
			if (attachments.isEmpty()) preview.remove(key);
		}
		// Donkey, mule and llama cargo belongs to the installed chest, never to surgical tissue.
		if (source.contains("ChestedHorse"))
			preview.remove("Items");
		// Equipment is an external render attachment, not part of the biological source model.
		// Keeping it here would replay the same held/armor model for every separately packed part.
		// Names belong to the donor entity rather than its anatomy. In particular, retaining
		// CustomNameVisible lets the full source renderer bake a floating name plate into the
		// surgical render plan, which can then reappear on a table or assembled creature from
		// camera angles where the cached text quad faces the viewer.
		for (String field : List.of("UUID", "Pos", "Motion", "Rotation", "FallDistance", "Fire", "Air",
			"OnGround", "Invulnerable", "PortalCooldown", "Passengers", "Leash", "Health",
			"AbsorptionAmount", "HurtTime", "DeathTime", "HurtByTimestamp", "Brain", "attributes",
			"Attributes", "SleepingX", "SleepingY", "SleepingZ", "HandItems", "HandDropChances",
			"ArmorItems", "ArmorDropChances", "body_armor_item", "body_armor_drop_chance",
			"CustomName", "CustomNameVisible", "Saddle", "SaddleItem", "ChestedHorse"))
			preview.remove(field);
		return preview;
	}

	/** Immutable equality key for cached donor facts. */
	public static final class BiologicalKey {
		private final ResourceLocation entityTypeId;
		private final CompoundTag stableData;
		@Nullable
		private final Boolean baby;
		private final int hash;

		private BiologicalKey(ResourceLocation entityTypeId, CompoundTag stableData,
			@Nullable Boolean baby) {
			this.entityTypeId = entityTypeId;
			this.stableData = stableData.copy();
			this.baby = baby;
			this.hash = Objects.hash(entityTypeId, this.stableData, baby);
		}

		@Override
		public boolean equals(Object other) {
			if (this == other)
				return true;
			if (!(other instanceof BiologicalKey key))
				return false;
			return hash == key.hash && entityTypeId.equals(key.entityTypeId)
				&& stableData.equals(key.stableData) && Objects.equals(baby, key.baby);
		}

		@Override
		public int hashCode() {
			return hash;
		}
	}
}
