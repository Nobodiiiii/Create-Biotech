package com.nobodiiiii.createbiotech.entity.ai;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathFinder;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public class SlimeBionicGroundNavigation extends GroundPathNavigation {
	private static final double COLLISION_STEP = 0.5d;
	private static final double COLLISION_EPSILON = 1.0e-7d;
	private final BionicWallClimbing wallClimbing;

	public SlimeBionicGroundNavigation(Mob mob, Level level) {
		super(mob, level);
		wallClimbing = new BionicWallClimbing(mob, this);
	}

	public boolean hasWallClimbingTarget() {
		return wallClimbing.hasTarget();
	}

	@Override
	public boolean moveTo(Entity target, double speed) {
		return wallClimbing.canUse() ? wallClimbing.moveTo(target, speed) : super.moveTo(target, speed);
	}

	@Override
	public boolean moveTo(double x, double y, double z, double speed) {
		return moveTo(x, y, z, 1, speed);
	}

	@Override
	public boolean moveTo(double x, double y, double z, int accuracy, double speed) {
		return wallClimbing.canUse()
			? wallClimbing.moveTo(BlockPos.containing(x, y, z), accuracy, speed)
			: super.moveTo(x, y, z, accuracy, speed);
	}

	@Override
	public boolean moveTo(@Nullable Path path, double speed) {
		wallClimbing.setPath(path);
		return super.moveTo(path, speed);
	}

	/** Physical feet can support the torso several blocks above a level path.
	 * Keep the entity and its collision box at their measured height. */
	private double supportY() {
		return mob instanceof SlimeBionicEntity bionic && bionic.hasPhysicalSkeleton() && !mob.isInLiquid() && !mob.isPassenger()
			? bionic.prostheticGroundY() : Double.NaN;
	}

	/** Match the rounding of grounded nodes even when the sole dips slightly below a block face. */
	private double pathY(double fallback) {
		double ground = supportY();
		return Double.isFinite(ground) ? Mth.floor(ground + 0.5) : fallback;
	}

	@Override
	protected boolean canUpdatePath() {
		return super.canUpdatePath() || Double.isFinite(supportY());
	}

	@Override
	protected Vec3 getTempMobPos() {
		double y = pathY(Double.NaN);
		return Double.isFinite(y) ? new Vec3(mob.getX(), y, mob.getZ()) : super.getTempMobPos();
	}

	@Override
	protected double getGroundY(Vec3 waypoint) {
		// MoveControl compares this target to the torso when deciding whether to jump.
		double ground = supportY();
		double target = super.getGroundY(waypoint);
		return Double.isFinite(ground) ? target + (mob.getY() - ground) : target;
	}

	@Override
	public void tick() {
		boolean wasDone = isDone();
		super.tick();
		if (wasDone && isDone())
			wallClimbing.tick(speedModifier);
	}

	@Override
	public void stop() {
		super.stop();
		wallClimbing.stop();
	}

	@Override
	protected PathFinder createPathFinder(int visitedNodes) {
		nodeEvaluator = new WalkNodeEvaluator() {
			// Keep the ordinary center and corner checks, but sample each candidate at
			// the loaded sole. Otherwise the first flat step looks like a long fall.
			private BlockPos startAtFeet(BlockPos pos) {
				int y = (int) pathY(pos.getY());
				return y == pos.getY() ? pos : pos.atY(y);
			}

			@Override protected boolean canStartAt(BlockPos pos) {
				return super.canStartAt(startAtFeet(pos));
			}

			@Override protected Node getStartNode(BlockPos pos) {
				return super.getStartNode(startAtFeet(pos));
			}

			@Override public int getNeighbors(Node[] neighbors, Node node) {
				if (!(mob instanceof SlimeBionicEntity bionic))
					return super.getNeighbors(neighbors, node);
				bionic.setEvaluatingJumpPath(true);
				try { return super.getNeighbors(neighbors, node); }
				finally { bionic.setEvaluatingJumpPath(false); }
			}
		};
		nodeEvaluator.setCanPassDoors(true);
		return new PathFinder(nodeEvaluator, visitedNodes);
	}

	@Override
	protected boolean hasValidPathType(PathType type) {
		// StriderPathNavigation permits lava and its surrounding fire nodes.
		if (mob.canStandOnFluid(Fluids.LAVA.defaultFluidState())
			&& (type == PathType.LAVA || type == PathType.DAMAGE_FIRE || type == PathType.DANGER_FIRE))
			return true;
		return super.hasValidPathType(type);
	}

	@Override
	public boolean isStableDestination(BlockPos pos) {
		return mob.canStandOnFluid(Fluids.LAVA.defaultFluidState()) && level.getBlockState(pos).is(Blocks.LAVA)
			|| super.isStableDestination(pos);
	}

	@Override
	protected void followThePath() {
		// Strider uses the ordinary ground navigator's waypoint advancement and
		// corner handling. Its lava nodes need not share getTempMobPos's rounded Y;
		// do not feed them through our equal-elevation shortcut logic, even when
		// the destination is on land. Keep this choice stable across the shoreline.
		if (mob.canStandOnFluid(Fluids.LAVA.defaultFluidState())) {
			super.followThePath();
			return;
		}

		Path currentPath = path;
		if (currentPath == null)
			return;

		Vec3 mobPos = getTempMobPos();
		int shortcutLimit = firstNodeAfterCurrentElevation(currentPath, mobPos);
		if (!tryShortcutToLaterNode(currentPath, shortcutLimit)) {
			if (isAt(currentPath, 0.5f)
				|| atElevationChange(currentPath) && isAt(currentPath, mob.getBbWidth() * 0.5f)) {
				currentPath.advance();
			}
		}

		doStuckDetection(mobPos);
	}

	private int firstNodeAfterCurrentElevation(Path currentPath, Vec3 mobPos) {
		int currentY = Mth.floor(mobPos.y);
		for (int i = currentPath.getNextNodeIndex(); i < currentPath.getNodeCount(); i++) {
			if (currentPath.getNode(i).y != currentY)
				return i;
		}
		return currentPath.getNodeCount();
	}

	private boolean tryShortcutToLaterNode(Path currentPath, int limit) {
		int currentIndex = currentPath.getNextNodeIndex();
		Vec3 from = mob.position();
		for (int i = Math.min(limit, currentPath.getNodeCount()) - 1; i > currentIndex; i--) {
			if (!hasValidPathType(currentPath.getNode(i).type))
				continue;

			Vec3 nodePos = currentPath.getEntityPosAtNode(mob, i);
			Vec3 target = new Vec3(nodePos.x, from.y, nodePos.z);
			if (canMoveStraightTo(from, target)) {
				currentPath.setNextNodeIndex(i);
				return true;
			}
		}
		return false;
	}

	private boolean isAt(Path currentPath, float horizontalDistance) {
		Vec3 next = currentPath.getNextEntityPos(mob);
		return Math.abs(mob.getX() - next.x) < horizontalDistance
			&& Math.abs(mob.getZ() - next.z) < horizontalDistance
			&& Math.abs(pathY(mob.getY()) - next.y) < 1.0d;
	}

	private boolean atElevationChange(Path currentPath) {
		int currentIndex = currentPath.getNextNodeIndex();
		if (currentIndex >= currentPath.getNodeCount())
			return false;

		int limit = Math.min(currentPath.getNodeCount(), currentIndex + Mth.ceil(mob.getBbWidth() * 0.5f) + 1);
		int currentY = currentPath.getNode(currentIndex).y;
		for (int i = currentIndex + 1; i < limit; i++) {
			if (currentPath.getNode(i).y != currentY)
				return true;
		}
		return false;
	}

	private boolean canMoveStraightTo(Vec3 from, Vec3 target) {
		double dx = target.x - from.x;
		double dz = target.z - from.z;
		double distance = Math.sqrt(dx * dx + dz * dz);
		if (distance < 1.0e-8d)
			return true;

		AABB baseBox = mob.getBoundingBox();
		double sampleY = pathY(mob.getY());
		int steps = Math.max(1, Mth.ceil(distance / COLLISION_STEP));
		for (int step = 1; step <= steps; step++) {
			double t = (double) step / steps;
			double x = from.x + dx * t;
			double z = from.z + dz * t;
			if (!hasValidSamplePathType(x, sampleY, z))
				return false;

			AABB movedBox = baseBox.move(x - mob.getX(), 0.0d, z - mob.getZ()).deflate(COLLISION_EPSILON);
			if (!level.noCollision(mob, movedBox))
				return false;
		}
		return true;
	}

	private boolean hasValidSamplePathType(double x, double y, double z) {
		if (nodeEvaluator == null)
			return true;
		return hasValidPathType(nodeEvaluator.getPathType(mob, BlockPos.containing(x, y, z)));
	}
}
