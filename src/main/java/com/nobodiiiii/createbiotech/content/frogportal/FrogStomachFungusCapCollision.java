package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.nobodiiiii.createbiotech.registry.CBMobEffects;
import com.simibubi.create.content.contraptions.AbstractContraptionEntity;
import com.simibubi.create.content.contraptions.Contraption;
import com.simibubi.create.content.contraptions.ContraptionHandler;
import com.simibubi.create.foundation.collision.CollisionList;
import com.simibubi.create.foundation.collision.ContinuousOBBCollider;
import com.simibubi.create.foundation.collision.Matrix3d;
import com.simibubi.create.foundation.collision.OrientedBB;

import net.createmod.catnip.data.WorldAttached;
import net.createmod.catnip.math.AngleHelper;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructureTemplate.StructureBlockInfo;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.tick.LevelTickEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStomachFungusCapCollision {

	private static final double IMPACT_EPSILON = 1.0e-4;
	private static final double CAP_RADIUS = Math.sqrt(3) / 2;
	private static final Vec3 PIVOT = Vec3.atCenterOf(BlockPos.ZERO);
	private static final CollisionList CAP_COLLIDER = new CollisionList();
	private static final WorldAttached<CollisionState> COLLISIONS = new WorldAttached<>(level -> new CollisionState());

	static {
		new CollisionList.Populate(CAP_COLLIDER).append(0, 0, 0, .5, .5, .5);
	}

	private FrogStomachFungusCapCollision() {}

	// Capture contact before Create can separate the hitboxes.
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void detectImpacts(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;

		CollisionState collisions = COLLISIONS.get(level);
		collisions.hasCaps = false;
		for (var reference : ContraptionHandler.loadedContraptions.get(level).values()) {
			AbstractContraptionEntity entity = reference.get();
			if (entity == null || !entity.isAlive() || entity.getContraption() == null
				|| level.tickRateManager().isEntityFrozen(entity))
				continue;

			TrackedCaps caps = collisions.trackedCaps.computeIfAbsent(entity, key -> new TrackedCaps(key.getContraption()));
			if (!caps.positions.isEmpty()) {
				collisions.hasCaps = true;
				caps.tick(level, entity, collisions);
			}
		}
	}

	// Apply the launch after Create's collision response has finished adjusting entity motion.
	@SubscribeEvent(priority = EventPriority.LOW)
	public static void applyImpacts(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;

		CollisionState collisions = COLLISIONS.get(level);
		collisions.impacts.forEach((target, impact) -> {
			if (target.isAlive() && target.level() == level)
				launch(level, target, impact);
		});
		collisions.impacts.clear();

		// Player movement packets can update positions between level ticks.
		collisions.previousPlayerPositions.clear();
		if (collisions.hasCaps)
			for (ServerPlayer player : level.players())
				collisions.previousPlayerPositions.put(player, player.position());
	}

	private static class CollisionState {
		private final Map<AbstractContraptionEntity, TrackedCaps> trackedCaps = new WeakHashMap<>();
		private final Map<LivingEntity, Impact> impacts = new HashMap<>();
		private final Map<ServerPlayer, Vec3> previousPlayerPositions = new HashMap<>();
		private boolean hasCaps;
	}

	private record Impact(Vec3 normal, double closingSpeed, double capApproachSpeed, AbstractContraptionEntity source) {}

	private static class TrackedCaps {
		private final List<BlockPos> positions;
		private Pose previousPose;
		private long previousTick;

		TrackedCaps(Contraption contraption) {
			positions = contraption.getBlocks().values().stream()
				.filter(info -> info.state().is(CBBlocks.FROG_STOMACH_FUNGUS_CAP.get()))
				.map(StructureBlockInfo::pos).toList();
		}

		void tick(ServerLevel level, AbstractContraptionEntity entity, CollisionState collisions) {
			Pose current = Pose.capture(entity);
			Pose previous = previousPose;
			long gameTime = level.getGameTime();
			boolean consecutive = previous != null && previousTick == gameTime - 1;
			previousPose = current;
			previousTick = gameTime;
			if (!consecutive || current.equals(previous))
				return;

			Matrix3d currentRotation = current.worldToLocalRotation();
			Matrix3d previousRotation = previous.worldToLocalRotation();
			Contraption contraption = entity.getContraption();
			CollisionList nearbyColliders = new CollisionList();
			for (BlockPos pos : positions) {
				if (contraption.isHiddenInPortal(pos))
					continue;

				Vec3 localCenter = Vec3.atCenterOf(pos);
				Vec3 currentCenter = current.toWorld(localCenter, currentRotation);
				Vec3 previousCenter = previous.toWorld(localCenter, previousRotation);
				AABB sweptBounds = new AABB(previousCenter, currentCenter).inflate(CAP_RADIUS + IMPACT_EPSILON);
				for (LivingEntity target : level.getEntitiesOfClass(LivingEntity.class, sweptBounds,
					candidate -> candidate.isAlive() && entity.canCollideWith(candidate)
						&& !level.tickRateManager().isEntityFrozen(candidate) && !collisions.impacts.containsKey(candidate))) {
					AABB body = target.getBoundingBox();
					Vec3 center = body.getCenter();
					Vec3 previousPosition = target instanceof ServerPlayer player
						? collisions.previousPlayerPositions.getOrDefault(player, player.position())
						: new Vec3(target.xo, target.yo, target.zo);
					Vec3 movement = target.position().subtract(previousPosition);
					Vec3 stationaryStart = previousRotation.transform(center.subtract(previousCenter));
					Vec3 start = stationaryStart.subtract(previousRotation.transform(movement));
					Vec3 end = currentRotation.transform(center.subtract(currentCenter));
					Vec3 normal = findImpactNormal(body, currentRotation, start, end, nearbyColliders);
					double capApproachSpeed = stationaryStart.subtract(end).dot(normal);
					if (capApproachSpeed <= IMPACT_EPSILON || isCovered(contraption, pos, Direction.getNearest(normal)))
						continue;

					double closingSpeed = start.subtract(end).dot(normal);
					Vec3 worldNormal = currentRotation.transformTransposed(normal);
					collisions.impacts.put(target, new Impact(worldNormal, closingSpeed, capApproachSpeed, entity));
				}
			}
		}
	}

	private static Vec3 findImpactNormal(AABB body, Matrix3d rotation, Vec3 start, Vec3 end, CollisionList nearby) {
		Vec3 halfSize = new Vec3(body.getXsize(), body.getYsize(), body.getZsize()).scale(.5);
		Vec3 inflatedHalfSize = halfSize.add(IMPACT_EPSILON, IMPACT_EPSILON, IMPACT_EPSILON);
		double reach = .5 + inflatedHalfSize.length();
		AABB contactRegion = new AABB(-reach, -reach, -reach, reach, reach, reach);
		Vec3 entry = contactRegion.contains(start) ? start : contactRegion.clip(start, end).orElse(null);
		Vec3 exit = contactRegion.contains(end) ? end : contactRegion.clip(end, start).orElse(null);
		if (entry == null || exit == null || entry.distanceToSqr(exit) <= IMPACT_EPSILON * IMPACT_EPSILON)
			return Vec3.ZERO;

		Vec3 travel = exit.subtract(entry);
		OrientedBB orientedBody = new OrientedBB(start, inflatedHalfSize, rotation);
		// The collider filters against each sweep endpoint. Short sweeps keep fast caps from skipping over targets.
		int steps = Math.max(1, Mth.ceil(travel.length() * 2));
		Vec3 step = travel.scale(1.0 / steps);
		for (int index = 0; index < steps; index++) {
			orientedBody.setCenter(entry.add(step.scale(index)));
			var collision = ContinuousOBBCollider.collideMany(CAP_COLLIDER, nearby, orientedBody, step, 0, false);
			if (collision.temporalResponse < 1 || !collision.collisionResponse.equals(Vec3.ZERO)) {
				Vec3 normal = collision.normal.normalize();
				if (travel.dot(normal) < -IMPACT_EPSILON)
					return normal;
			}
		}
		return Vec3.ZERO;
	}

	private static boolean isCovered(Contraption contraption, BlockPos pos, Direction face) {
		BlockPos neighborPos = pos.relative(face);
		var neighbor = contraption.getBlocks().get(neighborPos);
		return neighbor != null && !contraption.isHiddenInPortal(neighborPos)
			&& neighbor.state().isFaceSturdy(contraption.getContraptionWorld(), neighborPos, face.getOpposite());
	}

	private static void launch(ServerLevel level, LivingEntity target, Impact impact) {
		Vec3 normal = impact.normal();
		double horizontalSpeed = Mth.clamp(.65 + impact.closingSpeed() * 1.4, .75, 2.4);
		// Keep the stronger horizontal launch from multiplying the height of tilted or vertical hits.
		double verticalSpeed = Mth.clamp(.65 + impact.capApproachSpeed(), .75, 1.8);
		double lift = .40 * (1 - Math.abs(normal.y)) + .05 * Math.max(0, normal.y);
		double bouncingSeconds = Math.min(2 + impact.closingSpeed() * 2, 6);
		int bouncingTicks = Mth.floor(bouncingSeconds * 20);
		target.addEffect(new MobEffectInstance(CBMobEffects.BOUNCING, bouncingTicks), impact.source());
		target.setDeltaMovement(normal.x * horizontalSpeed, normal.y * verticalSpeed + lift, normal.z * horizontalSpeed);
		target.setOnGround(false);
		target.resetFallDistance();
		target.hasImpulse = true;
		level.getChunkSource().broadcastAndSend(target, new ClientboundSetEntityMotionPacket(target));
	}

	private record Pose(Vec3 anchor, float xRotation, float yRotation, float zRotation, float yawOffset) {
		static Pose capture(AbstractContraptionEntity entity) {
			var rotation = entity.getRotationState();
			return new Pose(entity.getAnchorVec(), rotation.xRotation, rotation.yRotation, rotation.zRotation,
				rotation.getYawOffset());
		}

		Matrix3d worldToLocalRotation() {
			return new Matrix3d().asXRotation(AngleHelper.rad(-xRotation))
				.multiply(new Matrix3d().asYRotation(AngleHelper.rad(-yRotation)))
				.multiply(new Matrix3d().asZRotation(AngleHelper.rad(-zRotation)))
				.multiply(new Matrix3d().asYRotation(AngleHelper.rad(-yawOffset)));
		}

		Vec3 toWorld(Vec3 local, Matrix3d rotation) {
			return rotation.transformTransposed(local.subtract(PIVOT)).add(PIVOT).add(anchor);
		}
	}
}
