package com.nobodiiiii.createbiotech.content.slimemimic;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberDeathPacket;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberSlimeBatch;
import com.nobodiiiii.createbiotech.content.largeculturechamber.CultureChamberCoreBlockEntity;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.entity.DevourerEntity;
import com.nobodiiiii.createbiotech.entity.DevourGrowth;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.network.CBPackets;

import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingDropsEvent;
import net.neoforged.neoforge.event.level.LevelEvent;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

/** Captures pre-loot death state and coordinates carried drops and mimic fragments. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class SlimeMimicDeathHandler {
	private static final int GEOMETRY_WAIT_TICKS = 8;
	private static final double MAX_REPORT_DISTANCE_SQR = 128.0d * 128.0d;
	// Even a detached chamber body has a unique entity ID for its one geometry report.
	private static final Map<Integer, PendingDeath> PENDING = new HashMap<>();

	private SlimeMimicDeathHandler() {}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void onLivingDeath(LivingDeathEvent event) {
		LivingEntity entity = event.getEntity();
		if (!(entity.level() instanceof ServerLevel level))
			return;
		boolean spawnsFragments = SlimeMimicHandler.usesMimicDeath(entity);
		if (spawnsFragments || entity instanceof SlimeBionicEntity)
			SlimeMimicCarriedDrops.snapshot(entity);
		if (!spawnsFragments)
			return;
		PendingDeath earlier = PENDING.get(entity.getId());
		if (earlier != null && !earlier.canceled())
			return;

		List<MimicProfile> profiles = profiles(entity);
		if (profiles.isEmpty())
			return;
		PENDING.put(entity.getId(), new PendingDeath(event, level, entity.position(),
			entity instanceof SlimeBionicEntity bionic ? bionic.getBoundingBoxForCulling() : entity.getBoundingBox(), profiles,
			fallbackGeometry(entity), SlimeMimicDeathImpulse.capture(entity, event.getSource()),
			level.getGameTime(), SlimeCompanionHandler.ownerOf(entity), SlimeCompanionHandler.isLivestock(entity), entity.getUUID()));
	}

	/** The chamber must use the death location even if the corpse moves while waiting for geometry. */
	@Nullable
	public static Vec3 pendingDeathPosition(ServerLevel level, UUID mimic) {
		for (PendingDeath pending : PENDING.values())
			if (pending.level == level && !pending.canceled() && mimic.equals(pending.mimic))
				return pending.deathPosition;
		return null;
	}

	/** Only the growing mesh existed. Never spawn a full donor or roll its loot to break it apart. */
	public static void chamberDeath(ServerLevel level, LivingEntity body, BlockPos core, AABB bounds,
		float growth, float motion) {
		List<MimicProfile> profiles = profiles(body);
		if (profiles.isEmpty())
			return;
		var impulse = SlimeMimicDeathImpulse.capture(body, level.damageSources().generic());
		// The devourer's native inner cube and shell grow as one mass without surgical render streams.
		boolean devourer = body instanceof DevourerEntity;
		var fallback = devourer ? List.of(boxCube(0, 0, bounds.deflate(bounds.getXsize() / 8,
			bounds.getYsize() / 8, bounds.getZsize() / 8)), boxCube(0, 1, bounds)) : List.of(fallbackCube(body, bounds));
		PendingDeath death = new PendingDeath(null, level, body.position(), bounds, profiles, fallback, impulse,
			level.getGameTime(), SlimeCompanionHandler.ownerOf(body), SlimeCompanionHandler.isLivestock(body), body.getUUID());
		if (devourer) {
			spawn(death, fallback, profiles);
		} else {
			PENDING.put(body.getId(), death);
			CBPackets.sendToTrackingChunk(new ChamberDeathPacket(core, body.getId(), growth, motion), level, core);
		}
		boolean large = Math.max(bounds.getXsize(), Math.max(bounds.getYsize(), bounds.getZsize())) > .75;
		level.playSound(null, body.getX(), body.getY(), body.getZ(), large ? SoundEvents.SLIME_DEATH
			: SoundEvents.SLIME_DEATH_SMALL, SoundSource.BLOCKS, 1, 1);
	}

	@SubscribeEvent(priority = EventPriority.LOWEST, receiveCanceled = true)
	public static void onLivingDrops(LivingDropsEvent event) {
		SlimeMimicCarriedDrops.handleDeathDrops(event);
		DevourGrowth.handleDeathDrops(event);
	}

	@SubscribeEvent
	public static void onLevelTick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level) || PENDING.isEmpty())
			return;
		long now = level.getGameTime();
		List<PendingDeath> expired = new ArrayList<>();
		for (var iterator = PENDING.values().iterator(); iterator.hasNext();) {
			PendingDeath pending = iterator.next();
			if (pending.level != level)
				continue;
			// Another LOWEST listener can still cancel the death after the snapshot.
			if (pending.canceled()) {
				iterator.remove();
			} else if (now - pending.createdTick >= GEOMETRY_WAIT_TICKS) {
				iterator.remove();
				expired.add(pending);
			}
		}
		for (PendingDeath pending : expired)
			spawn(pending, pending.fallback, pending.profiles);
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		if (event.getLevel() instanceof ServerLevel level)
			PENDING.values().removeIf(pending -> pending.level == level);
	}

	static void acceptGeometry(ServerPlayer player, int entityId, List<SlimeMimicCubeGeometry> reported) {
		if (player == null || reported == null || reported.isEmpty()
			|| reported.size() > SurgicalAssembly.MAX_CUBES)
			return;
		PendingDeath pending = PENDING.get(entityId);
		if (pending == null || pending.level != player.level() || pending.canceled())
			return;
		if (pending.deathEvent != null) {
			LivingEntity dying = pending.deathEvent.getEntity();
			if (player.level().getEntity(entityId) != dying || !dying.isDeadOrDying()
				|| !SlimeMimicHandler.usesMimicDeath(dying) || player.distanceToSqr(dying) > MAX_REPORT_DISTANCE_SQR)
				return;
		} else if (player.distanceToSqr(pending.bounds.getCenter()) > MAX_REPORT_DISTANCE_SQR)
			return;
		List<SlimeMimicCubeGeometry> validated = validate(pending, reported);
		if (validated.isEmpty())
			return;
		PENDING.remove(entityId);
		// Client death reports identify the native cubes, including those of still-intact prey.
		spawn(pending, validated, pending.profiles.stream().map(MimicProfile::withNativePreyCubes).toList());
	}

	private static List<SlimeMimicCubeGeometry> validate(PendingDeath pending,
		List<SlimeMimicCubeGeometry> reported) {
		Set<Long> identities = new HashSet<>();
		List<SlimeMimicCubeGeometry> validated = new ArrayList<>(reported.size());
		double totalVolume = 0.0d;
		double authoritativeVolume = Math.max(SlimeMimicFragmentSpawner.SMALL_SLIME_VOLUME,
			pending.bounds.getXsize() * pending.bounds.getYsize() * pending.bounds.getZsize());
		double positionAllowance = Math.max(4.0d, Math.max(pending.bounds.getXsize(),
			Math.max(pending.bounds.getYsize(), pending.bounds.getZsize())) * 2.0d);
		AABB allowed = pending.bounds.inflate(positionAllowance);
		for (SlimeMimicCubeGeometry geometry : reported) {
			if (geometry.source() < 0 || geometry.source() >= pending.profiles.size()
				|| geometry.cube() < 0 || geometry.cube() >= SurgicalAssembly.MAX_CUBES)
				return List.of();
			long identity = (long) geometry.source() << 32 | geometry.cube() & 0xffffffffL;
			if (!identities.add(identity)
				|| !SlimeMimicFragmentSpawner.cornersInside(geometry.corners(), allowed))
				return List.of();
			SlimeMimicFragmentSpawner.Measure measure =
				SlimeMimicFragmentSpawner.measure(geometry.corners());
			if (measure == null)
				return List.of();
			totalVolume += measure.volume();
			if (totalVolume > authoritativeVolume * 8.0d + 1.0d)
				return List.of();
			validated.add(geometry);
		}
		return List.copyOf(validated);
	}

	private static void spawn(PendingDeath pending, List<SlimeMimicCubeGeometry> cubes, List<MimicProfile> profiles) {
		// Resolve the owner at the original death position only once death is confirmed.
		// The shell may have been removed or rebuilt while the geometry report was in flight.
		ChamberSlimeBatch batch = CultureChamberCoreBlockEntity.beginMimicDeath(pending.level,
			pending.mimic, pending.deathPosition);
		for (SlimeMimicCubeGeometry geometry : cubes) {
			if (geometry.source() < 0 || geometry.source() >= pending.profiles.size())
				continue;
			SlimeMimicFragmentSpawner.spawn(pending.level, profiles.get(geometry.source()),
				geometry.cube(), geometry.corners(), pending.owner, pending.livestock, pending.impulse, batch);
		}
		if (batch != null)
			batch.finishSpawning(pending.level);
	}

	private static List<MimicProfile> profiles(LivingEntity entity) {
		if (entity instanceof SlimeBionicEntity bionic) {
			SurgicalAssembly assembly = bionic.getAssembly();
			if (assembly != null && !assembly.sources().isEmpty())
				return assembly.sources().stream().map(SurgicalAssembly.Source::profile).toList();
		}
		MimicProfile profile = MimicProfile.capture(entity);
		return profile == null ? List.of() : List.of(profile);
	}

	/** Without a tracking renderer, devourers still have server-known shell and attachment geometry. */
	private static List<SlimeMimicCubeGeometry> fallbackGeometry(LivingEntity entity) {
		if (entity instanceof DevourerEntity slime) {
			double edge = slime.getSize() * slime.getScale() / 2d;
			return List.of(new SlimeMimicCubeGeometry(0, 0, DevourGrowth.corners(edge * 0.75, edge / 8, edge * 0.75)
					.stream().map(entity.position()::add).toList()),
				new SlimeMimicCubeGeometry(0, 1, DevourGrowth.corners(edge, 0, edge)
					.stream().map(entity.position()::add).toList()));
		}
		if (entity instanceof SlimeBionicEntity bionic && bionic.getAssembly() != null) {
			var assembly = bionic.getAssembly();
			var geometry = assembly.attackGeometry();
			if (geometry != null && (bionic.wildSlimeSize() > 0 || assembly.sources().stream().anyMatch(s -> s.profile().needsPreyTopology()))) {
				var result = new ArrayList<SlimeMimicCubeGeometry>();
				geometry.carrierCubes().forEach((member, points) -> result.add(new SlimeMimicCubeGeometry(member.source(),
					member.cube(), points.stream().map(bionic::bodyToWorld).toList())));
				if (!result.isEmpty()) return List.copyOf(result);
			}
		}
		return List.of(fallbackCube(entity, entity.getBoundingBox()));
	}

	private static SlimeMimicCubeGeometry fallbackCube(LivingEntity entity, AABB box) {
		int source = 0;
		int cube = 0;
		if (entity instanceof SlimeBionicEntity bionic && bionic.getAssembly() != null) {
			List<SurgicalAssembly.Source> sources = bionic.getAssembly().sources();
			for (int index = 0; index < sources.size(); index++) {
				if (sources.get(index).profile().isProsthetic())
					continue;
				int first = sources.get(index).presentCubes().nextSetBit(0);
				if (first >= 0) {
					source = index;
					cube = first;
					break;
				}
			}
		}
		return boxCube(source, cube, box);
	}

	private static SlimeMimicCubeGeometry boxCube(int source, int cube, AABB box) {
		return new SlimeMimicCubeGeometry(source, cube, List.of(
			new Vec3(box.minX, box.minY, box.minZ), new Vec3(box.maxX, box.minY, box.minZ),
			new Vec3(box.minX, box.maxY, box.minZ), new Vec3(box.maxX, box.maxY, box.minZ),
			new Vec3(box.minX, box.minY, box.maxZ), new Vec3(box.maxX, box.minY, box.maxZ),
			new Vec3(box.minX, box.maxY, box.maxZ), new Vec3(box.maxX, box.maxY, box.maxZ)));
	}

	private record PendingDeath(@Nullable LivingDeathEvent deathEvent, ServerLevel level, Vec3 deathPosition, AABB bounds,
		List<MimicProfile> profiles, List<SlimeMimicCubeGeometry> fallback, SlimeMimicDeathImpulse impulse,
		long createdTick, UUID owner, boolean livestock, UUID mimic) {
		private PendingDeath {
			profiles = List.copyOf(profiles);
		}

		boolean canceled() {
			return deathEvent != null && deathEvent.isCanceled();
		}
	}

}
