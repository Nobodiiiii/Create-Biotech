package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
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

	private static final int BOUNCING_DURATION = 2 * 20;
	private static final double IMPACT_EPSILON = 1.0e-4;
	private static final double CAP_RADIUS = Math.sqrt(3) / 2;
	private static final Vec3 PIVOT = Vec3.atCenterOf(BlockPos.ZERO);
	private static final CollisionList CAP_COLLIDER = new CollisionList();
	private static final WorldAttached<Map<AbstractContraptionEntity, TrackedCaps>> TRACKED_CAPS =
		new WorldAttached<>(level -> new WeakHashMap<>());

	static {
		new CollisionList.Populate(CAP_COLLIDER).append(0, 0, 0, .5, .5, .5);
	}

	private FrogStomachFungusCapCollision() {}

	// Check before Create resolves contact. Its server-side collider skips players.
	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void onLevelTick(LevelTickEvent.Post event) {
		if (!(event.getLevel() instanceof ServerLevel level))
			return;

		Map<AbstractContraptionEntity, TrackedCaps> tracked = TRACKED_CAPS.get(level);
		Set<LivingEntity> launched = new HashSet<>();
		for (var reference : ContraptionHandler.loadedContraptions.get(level).values()) {
			AbstractContraptionEntity entity = reference.get();
			if (entity == null || !entity.isAlive() || entity.getContraption() == null
				|| level.tickRateManager().isEntityFrozen(entity))
				continue;

			TrackedCaps caps = tracked.computeIfAbsent(entity, key -> new TrackedCaps(key.getContraption()));
			if (!caps.positions.isEmpty())
				caps.tick(level, entity, launched);
		}
	}

	private static class TrackedCaps {
		private final List<BlockPos> positions;
		private Pose previousPose;
		private long previousTick;

		TrackedCaps(Contraption contraption) {
			positions = contraption.getBlocks().values().stream()
				.filter(info -> info.state().is(CBBlocks.FROG_STOMACH_FUNGUS_CAP.get()))
				.map(StructureBlockInfo::pos).toList();
		}

		void tick(ServerLevel level, AbstractContraptionEntity entity, Set<LivingEntity> launched) {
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
						&& !level.tickRateManager().isEntityFrozen(candidate) && !launched.contains(candidate))) {
					AABB body = target.getBoundingBox();
					Vec3 center = body.getCenter();
					Vec3 start = previousRotation.transform(center.subtract(previousCenter));
					Vec3 end = currentRotation.transform(center.subtract(currentCenter));
					Vec3 normal = findImpactNormal(body, currentRotation, start, end, nearbyColliders);
					double impact = start.subtract(end).dot(normal);
					if (impact <= IMPACT_EPSILON || isCovered(contraption, pos, Direction.getNearest(normal)))
						continue;

					Vec3 worldNormal = currentRotation.transformTransposed(normal);
					if (target.getDeltaMovement().dot(worldNormal) >= impact)
						continue;
					launch(level, target, worldNormal, impact, entity);
					launched.add(target);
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

	private static void launch(ServerLevel level, LivingEntity target, Vec3 normal, double impact,
		AbstractContraptionEntity source) {
		double speed = Mth.clamp(.65 + impact, .75, 1.8);
		double lift = .35 * (1 - Math.abs(normal.y));
		target.addEffect(new MobEffectInstance(CBMobEffects.BOUNCING, BOUNCING_DURATION), source);
		target.setDeltaMovement(normal.scale(speed).add(0, lift, 0));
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
