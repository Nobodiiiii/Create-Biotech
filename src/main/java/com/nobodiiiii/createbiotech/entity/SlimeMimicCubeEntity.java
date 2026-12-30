package com.nobodiiiii.createbiotech.entity;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.registry.CBEntityTypes;

import net.createmod.ponder.api.level.PonderLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.entity.IEntityWithComplexSpawn;

/** One physical source cuboid that falls and then morphs into a slime. */
public class SlimeMimicCubeEntity extends Entity implements IEntityWithComplexSpawn {
	public static final int MORPH_TICKS = 20;
	private static final int MAX_FALL_TICKS = 1200;
	private static final double GRAVITY = 0.04d;
	private static final double AIR_DRAG = 0.98d;
	private static final int MAX_PARTICLES_PER_TICK = 24;
	private static long particleTick;
	private static int emittedParticles;
	private static final float MIN_COLLISION_SIZE = 1.0f / 32.0f;
	private static final EntityDataAccessor<Boolean> MORPHING = SynchedEntityData.defineId(
		SlimeMimicCubeEntity.class, EntityDataSerializers.BOOLEAN);
	private static final String PROFILE_TAG = "MimicProfile";
	private static final String CUBE_TAG = "Cube";
	private static final String WIDTH_TAG = "Width";
	private static final String HEIGHT_TAG = "Height";
	private static final String DEPTH_TAG = "Depth";
	private static final String VOLUME_TAG = "Volume";
	private static final String SLIME_SIZE_TAG = "SlimeSize";
	private static final String MORPH_TAG = "MorphTicks";
	private static final String FALL_TAG = "FallTicks";
	private static final String FRAME_TAG = "InitialFrame";

	@Nullable
	private MimicProfile profile;
	private int cube;
	@Nullable private java.util.UUID slimeOwner;
	private boolean slimeLivestock;
	public void setSlimeOwner(@Nullable java.util.UUID owner, boolean livestock) {
		slimeOwner = owner;
		slimeLivestock = livestock;
	}
	private float initialWidth = 0.5f;
	private float initialHeight = 0.5f;
	private float initialDepth = 0.5f;
	private double volume;
	private int slimeSize;
	@Nullable private BlockPos chamberCore;
	// Held off-world until the entire batch is ready. Size, heading and ownership are saved on this fragment.
	@Nullable private Slime finishedSlime;
	private int morphTicks = -1;
	private int fallTicks;
	// Only death fragments have spin. Surgical drops and older saves keep their direct fall.
	private float spinSpeed;
	private int bounceTick = -1;
	// Visual timing only. Sliding can delay the server's morph by several ticks after touchdown.
	private int landingTick = -1;
	private CubeFrame initialFrame = axisAlignedFrame(0.5f, 0.5f, 0.5f);

	public SlimeMimicCubeEntity(EntityType<?> type, Level level) {
		super(type, level);
	}

	@Nullable
	public static SlimeMimicCubeEntity create(Level level, MimicProfile profile, int cube,
		Vec3 center, float width, float height, float depth, double volume, int slimeSize,
		List<Vec3> corners) {
		SlimeMimicCubeEntity fragment = CBEntityTypes.SLIME_MIMIC_CUBE.get().create(level);
		if (fragment == null || profile == null || cube < 0 || corners == null || corners.size() != 8)
			return null;
		fragment.profile = profile;
		fragment.cube = cube;
		fragment.initialWidth = sanitizeDimension(width);
		fragment.initialHeight = sanitizeDimension(height);
		fragment.initialDepth = sanitizeDimension(depth);
		fragment.volume = Math.max(0.0d, volume);
		fragment.slimeSize = Mth.clamp(slimeSize, 0, 127);
		fragment.refreshDimensions();
		Vec3 entityOrigin = new Vec3(center.x, center.y - fragment.initialHeight * 0.5d, center.z);
		fragment.setPos(entityOrigin);
		fragment.initialFrame = new CubeFrame(corners.get(0).subtract(entityOrigin),
			corners.get(1).subtract(corners.get(0)), corners.get(2).subtract(corners.get(0)),
			corners.get(4).subtract(corners.get(0)));
		return fragment;
	}

	public void launch(Vec3 velocity, float radiansPerTick) {
		setDeltaMovement(velocity);
		spinSpeed = radiansPerTick;
	}

	@Override
	protected void defineSynchedData(SynchedEntityData.Builder builder) {
		builder.define(MORPHING, false);
	}

	@Override
	public EntityDimensions getDimensions(Pose pose) {
		return EntityDimensions.fixed(Math.max(initialWidth, initialDepth), initialHeight);
	}

	@Override
	protected AABB makeBoundingBox() {
		double halfWidth = Math.max(MIN_COLLISION_SIZE, initialWidth) * 0.5d;
		double halfDepth = Math.max(MIN_COLLISION_SIZE, initialDepth) * 0.5d;
		double height = Math.max(MIN_COLLISION_SIZE, initialHeight);
		return new AABB(getX() - halfWidth, getY(), getZ() - halfDepth,
			getX() + halfWidth, getY() + height, getZ() + halfDepth);
	}

	@Override
	public AABB getBoundingBoxForCulling() {
		float targetSide = slimeSize > 0 ? slimeSize * 0.5f : 0.0f;
		double radius = Math.max(targetSide * Math.sqrt(3.0d) * 0.5d,
			Math.sqrt(initialWidth * initialWidth + initialHeight * initialHeight
				+ initialDepth * initialDepth) * 0.5d);
		// Rotation can stand a long part on end. A 30% squash expands its footprint by 20%.
		if (spinSpeed > 0) {
			double reach = radius * 1.2;
			AABB bounds = new AABB(getX() - reach, getY(), getZ() - reach,
				getX() + reach, getY() + radius * 2.4 + 0.05, getZ() + reach);
			if (chamberCore != null && fullyMorphed() && level().isLoaded(chamberCore)
				&& level().getBlockEntity(chamberCore) instanceof CultureChamberCoreBlockEntity chamber)
				return bounds.minmax(new AABB(chamber.anchor()).expandTowards(0, 2, 0));
			return bounds;
		}
		double initialCenterY = getY() + initialHeight * 0.5d;
		return new AABB(getX() - radius, Math.min(getY(), initialCenterY - radius), getZ() - radius,
			getX() + radius, Math.max(getY() + targetSide, initialCenterY + radius), getZ() + radius);
	}

	@Override
	public void tick() {
		super.tick();
		if (entityData.get(MORPHING) && morphTicks < 0)
			morphTicks = 0;
		if (profile == null) {
			if (!level().isClientSide)
				discard();
			return;
		}

		if (morphTicks >= 0) {
			setDeltaMovement(Vec3.ZERO);
			morphTicks++;
			if (level().isClientSide && spinSpeed > 0 && slimeSize == 0 && morphTicks == MORPH_TICKS - 2)
				emitSlimeDrops();
			if (!level().isClientSide && morphTicks > MORPH_TICKS)
				finishMorph();
			return;
		}

		fallTicks++;
		if (fallTicks > MAX_FALL_TICKS || getY() < level().getMinBuildHeight() - 64) {
			if (!level().isClientSide)
				discard();
			return;
		}

		Vec3 motion = getDeltaMovement();
		// A tracking client can receive the ground correction and rebound velocity before
		// predicting the first contact itself.
		if (level().isClientSide && spinSpeed > 0 && bounceTick < 0 && onGround() && motion.y > 0)
			bounceTick = fallTicks - 1;
		if (!isNoGravity())
			motion = motion.add(0.0d, -GRAVITY, 0.0d);
		move(MoverType.SELF, motion);
		// move() has already removed the blocked horizontal components.
		Vec3 moved = getDeltaMovement();
		if (onGround()) {
			if (spinSpeed > 0 && bounceTick < 0) {
				bounceTick = fallTicks;
				double rebound = Mth.clamp(-motion.y * 0.48, 0.09, 0.165);
				setDeltaMovement(moved.x * 0.54, rebound, moved.z * 0.54);
				hasImpulse = true;
				return;
			}
			if (spinSpeed > 0 && landingTick < 0)
				landingTick = fallTicks;
			if (spinSpeed > 0 && fallTicks - bounceTick < 10 && moved.horizontalDistanceSqr() > 0.0004) {
				setDeltaMovement(moved.x * 0.32, 0, moved.z * 0.32);
				return;
			}
			setDeltaMovement(Vec3.ZERO);
			// A Ponder world has no server to send the landing and morph transition.
			if (!level().isClientSide || level() instanceof PonderLevel) {
				morphTicks = 0;
				// Use the ordinary entity rotation update and save data for the settled heading.
				if (slimeSize > 0)
					setYRot(new SlimeMimicCubeRotation(initialFrame, getUUID().hashCode(), spinSpeed)
						.spawnYaw(landingTick(), bounceTick));
				entityData.set(MORPHING, true);
			}
		} else {
			setDeltaMovement(moved.x * AIR_DRAG, verticalCollision ? 0 : motion.y * AIR_DRAG, moved.z * AIR_DRAG);
		}
	}

	private void emitSlimeDrops() {
		long now = level().getGameTime();
		if (particleTick != now) {
			particleTick = now;
			emittedParticles = 0;
		}
		for (int i = 0; i < 2 && emittedParticles < MAX_PARTICLES_PER_TICK; i++, emittedParticles++)
			level().addParticle(ParticleTypes.ITEM_SLIME, getX(), getY() + 0.05, getZ(),
				(random.nextDouble() - 0.5) * 0.09, 0.035 + random.nextDouble() * 0.045,
				(random.nextDouble() - 0.5) * 0.09);
	}

	float spinSpeed() {
		return spinSpeed;
	}

	int bounceTick() {
		return bounceTick;
	}

	int landingTick() {
		// A late tracker can first see the fragment during the final morph.
		return landingTick < 0 && morphTicks >= 0 ? fallTicks : landingTick;
	}

	float animationTime(float partialTick) {
		return Math.max(0, fallTicks + Math.max(0, morphTicks) - 1 + partialTick);
	}

	public void setChamberCore(BlockPos core) {
		chamberCore = core.immutable();
	}

	@Nullable
	public BlockPos chamberCore() {
		return chamberCore;
	}

	public boolean fullyMorphed() {
		return morphTicks >= MORPH_TICKS;
	}

	private void finishMorph() {
		if (slimeSize > 0) {
			// The stand and the fragment can straddle a chunk boundary. Wait for the owner
			// before handing off the fragment UUID, without loading a chunk from an entity tick.
			if (chamberCore != null && !level().isLoaded(chamberCore)) {
				morphTicks = MORPH_TICKS;
				return;
			}
			Slime slime = finishedSlime();
			// Keep this exact, fully transformed slime at its landing spot until the batch is ready.
			// Losing the chamber or its outlets returns it to normal in-place spawning.
			if (slime != null && chamberCore != null
				&& level().getBlockEntity(chamberCore) instanceof CultureChamberCoreBlockEntity chamber
				&& chamber.holdsSlime(getUUID())) {
				morphTicks = MORPH_TICKS;
				return;
			}
			if (slime != null) {
				slime.moveTo(getX(), getY(), getZ(), getYRot(), 0);
				if (level().addFreshEntity(slime) && chamberCore != null && level().isLoaded(chamberCore)
					&& level().getBlockEntity(chamberCore) instanceof CultureChamberCoreBlockEntity chamber)
					chamber.slimeFormed(getUUID(), slime);
			}
		}
		discard();
	}

	@Nullable
	public Slime finishedSlime() {
		if (slimeSize <= 0 || !fullyMorphed() || level().isClientSide && !(level() instanceof PonderLevel))
			return null;
		if (finishedSlime != null)
			return finishedSlime;
		Slime slime = EntityType.SLIME.create(level());
		if (slime == null)
			return null;
		slime.setSize(slimeSize, true);
		com.nobodiiiii.createbiotech.content.slimemimic.SlimeCompanionHandler.tame(slime, slimeOwner, slimeLivestock);
		float yaw = getYRot();
		slime.setYRot(yaw);
		slime.setYHeadRot(yaw);
		slime.setYBodyRot(yaw);
		slime.yHeadRotO = slime.yBodyRotO = yaw;
		if (slime.getMoveControl() instanceof Slime.SlimeMoveControl control)
			control.setDirection(yaw, false);
		// Vanilla decrements before checking for zero. Keep the first idle jump's
		// heading, then let the next direction choice and all attack goals run normally.
		for (var wrapped : slime.goalSelector.getAvailableGoals())
			if (wrapped.getGoal() instanceof Slime.SlimeRandomDirectionGoal idle) {
				idle.chosenDegrees = yaw;
				idle.nextRandomizeTime = 2;
			}
		slime.setDeltaMovement(Vec3.ZERO);
		finishedSlime = slime;
		return slime;
	}

	public float morphProgress(float partialTick) {
		return morphTicks < 0 ? 0.0f : Mth.clamp((morphTicks + partialTick) / MORPH_TICKS, 0.0f, 1.0f);
	}

	public float visualWidth(float partialTick) {
		return visualDimension(initialWidth, partialTick);
	}

	public float visualHeight(float partialTick) {
		return visualDimension(initialHeight, partialTick);
	}

	public float visualDepth(float partialTick) {
		return visualDimension(initialDepth, partialTick);
	}

	public CubeFrame initialFrame() {
		return initialFrame;
	}

	private float visualDimension(float initial, float partialTick) {
		float target = slimeSize > 0 ? slimeSize * 0.5f : 0.0f;
		return Mth.lerp(morphProgress(partialTick), initial, target);
	}

	@Nullable
	public MimicProfile profile() {
		return profile;
	}

	public int cube() {
		return cube;
	}

	public double volume() {
		return volume;
	}

	public int slimeSize() {
		return slimeSize;
	}

	public float initialWidth() {
		return initialWidth;
	}

	public float initialHeight() {
		return initialHeight;
	}

	public float initialDepth() {
		return initialDepth;
	}

	@Override
	public void writeSpawnData(RegistryFriendlyByteBuf buffer) {
		buffer.writeNbt(saveFragmentData());
	}

	@Override
	public void readSpawnData(RegistryFriendlyByteBuf buffer) {
		CompoundTag tag = buffer.readNbt();
		if (tag != null)
			loadFragmentData(tag);
	}

	@Override
	protected void readAdditionalSaveData(CompoundTag tag) {
		loadFragmentData(tag);
	}

	@Override
	protected void addAdditionalSaveData(CompoundTag tag) {
		tag.merge(saveFragmentData());
	}

	private CompoundTag saveFragmentData() {
		CompoundTag tag = new CompoundTag();
		if (profile != null)
			tag.put(PROFILE_TAG, profile.save());
		if (slimeOwner != null) tag.putUUID("SlimeOwner", slimeOwner);
		tag.putBoolean("SlimeLivestock", slimeLivestock);
		tag.putInt(CUBE_TAG, cube);
		tag.putFloat(WIDTH_TAG, initialWidth);
		tag.putFloat(HEIGHT_TAG, initialHeight);
		tag.putFloat(DEPTH_TAG, initialDepth);
		tag.putDouble(VOLUME_TAG, volume);
		tag.putInt(SLIME_SIZE_TAG, slimeSize);
		if (chamberCore != null)
			tag.putLong("ChamberCore", chamberCore.asLong());
		tag.putInt(MORPH_TAG, morphTicks);
		tag.putInt(FALL_TAG, fallTicks);
		if (spinSpeed > 0) {
			tag.putFloat("SpinSpeed", spinSpeed);
			tag.putInt("BounceTick", bounceTick);
		}
		tag.put(FRAME_TAG, initialFrame.save());
		return tag;
	}

	private void loadFragmentData(CompoundTag tag) {
		finishedSlime = null;
		profile = tag.contains(PROFILE_TAG, Tag.TAG_COMPOUND)
			? MimicProfile.load(tag.getCompound(PROFILE_TAG)) : null;
		slimeOwner = tag.hasUUID("SlimeOwner") ? tag.getUUID("SlimeOwner") : null;
		slimeLivestock = tag.getBoolean("SlimeLivestock");
		cube = Math.max(0, tag.getInt(CUBE_TAG));
		initialWidth = sanitizeDimension(tag.getFloat(WIDTH_TAG));
		initialHeight = sanitizeDimension(tag.getFloat(HEIGHT_TAG));
		initialDepth = sanitizeDimension(tag.getFloat(DEPTH_TAG));
		volume = Math.max(0.0d, tag.getDouble(VOLUME_TAG));
		slimeSize = Mth.clamp(tag.getInt(SLIME_SIZE_TAG), 0, 127);
		chamberCore = tag.contains("ChamberCore", Tag.TAG_LONG) ? BlockPos.of(tag.getLong("ChamberCore")) : null;
		morphTicks = Math.max(-1, tag.getInt(MORPH_TAG));
		if (morphTicks >= 0)
			entityData.set(MORPHING, true);
		fallTicks = Math.max(0, tag.getInt(FALL_TAG));
		float spin = tag.getFloat("SpinSpeed");
		spinSpeed = Float.isFinite(spin) ? Mth.clamp(spin, 0, 0.7f) : 0;
		bounceTick = tag.contains("BounceTick") ? Mth.clamp(tag.getInt("BounceTick"), -1, fallTicks) : -1;
		initialFrame = tag.contains(FRAME_TAG, Tag.TAG_COMPOUND)
			? CubeFrame.load(tag.getCompound(FRAME_TAG), axisAlignedFrame(initialWidth, initialHeight, initialDepth))
			: axisAlignedFrame(initialWidth, initialHeight, initialDepth);
		refreshDimensions();
	}

	private static float sanitizeDimension(float value) {
		return Float.isFinite(value) ? Mth.clamp(value, MIN_COLLISION_SIZE, 64.0f) : 0.5f;
	}

	private static CubeFrame axisAlignedFrame(float width, float height, float depth) {
		return new CubeFrame(new Vec3(-width * 0.5d, 0.0d, -depth * 0.5d),
			new Vec3(width, 0.0d, 0.0d), new Vec3(0.0d, height, 0.0d),
			new Vec3(0.0d, 0.0d, depth));
	}

	public record CubeFrame(Vec3 origin, Vec3 a, Vec3 b, Vec3 c) {
		private static final double MAX_COMPONENT = 64.0d;

		public CubeFrame {
			origin = sanitize(origin, Vec3.ZERO);
			a = sanitize(a, new Vec3(0.5d, 0.0d, 0.0d));
			b = sanitize(b, new Vec3(0.0d, 0.5d, 0.0d));
			c = sanitize(c, new Vec3(0.0d, 0.0d, 0.5d));
		}

		private CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			put(tag, "Origin", origin);
			put(tag, "A", a);
			put(tag, "B", b);
			put(tag, "C", c);
			return tag;
		}

		private static CubeFrame load(CompoundTag tag, CubeFrame fallback) {
			return new CubeFrame(get(tag, "Origin", fallback.origin), get(tag, "A", fallback.a),
				get(tag, "B", fallback.b), get(tag, "C", fallback.c));
		}

		private static void put(CompoundTag tag, String prefix, Vec3 value) {
			tag.putDouble(prefix + "X", value.x);
			tag.putDouble(prefix + "Y", value.y);
			tag.putDouble(prefix + "Z", value.z);
		}

		private static Vec3 get(CompoundTag tag, String prefix, Vec3 fallback) {
			if (!tag.contains(prefix + "X", Tag.TAG_ANY_NUMERIC)
				|| !tag.contains(prefix + "Y", Tag.TAG_ANY_NUMERIC)
				|| !tag.contains(prefix + "Z", Tag.TAG_ANY_NUMERIC))
				return fallback;
			return sanitize(new Vec3(tag.getDouble(prefix + "X"), tag.getDouble(prefix + "Y"),
				tag.getDouble(prefix + "Z")), fallback);
		}

		private static Vec3 sanitize(Vec3 value, Vec3 fallback) {
			if (value == null || !Double.isFinite(value.x) || !Double.isFinite(value.y)
				|| !Double.isFinite(value.z))
				return fallback;
			return new Vec3(Mth.clamp(value.x, -MAX_COMPONENT, MAX_COMPONENT),
				Mth.clamp(value.y, -MAX_COMPONENT, MAX_COMPONENT),
				Mth.clamp(value.z, -MAX_COMPONENT, MAX_COMPONENT));
		}
	}
}
