package com.nobodiiiii.createbiotech.content.prosthetic;

import org.jetbrains.annotations.Nullable;
import org.joml.Intersectiond;
import org.joml.Vector3d;

import dev.ryanhcode.sable.companion.math.BoundingBox3d;
import dev.ryanhcode.sable.companion.math.Pose3d;
import dev.ryanhcode.sable.companion.math.Pose3dc;
import dev.ryanhcode.sable.sublevel.ServerSubLevel;

import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Last simulated arc of an attacking arm. Only a live attack retains substep poses.
 * All block reads are deferred to a melee contact query and confined to loaded plot chunks.
 */
final class ProstheticSweep {
	private static final int MAX_SAMPLES = 16;
	private static final int MAX_BLOCK_LOOKUPS = 4096;

	private final Pose3d[] samples = new Pose3d[MAX_SAMPLES];
	private int count, sequence;
	private long tick = Long.MIN_VALUE;

	/** Captured before integration. The sublevel's current pose supplies the final endpoint. */
	void record(long time, int action, Pose3dc pose) {
		if (time != tick || sequence != action) {
			tick = time;
			sequence = action;
			count = 0;
		}
		if (count == samples.length) return;
		if (samples[count] == null) samples[count] = new Pose3d();
		samples[count++].set(pose);
	}

	boolean intersects(ServerSubLevel body, int action, AABB target, Vector3d contact) {
		Query query = new Query(body, target, contact);
		Pose3dc end = body.logicalPose();
		if (query.hits(end)) return true;
		if (action != sequence || body.getLevel().getGameTime() - tick > 1) return false;
		Vec3 center = target.getCenter();
		Pose3d intermediate = new Pose3d();
		for (int i = count - 1; i >= 0 && query.budget > 0; i--) {
			Pose3dc start = samples[i];
			// Refine according to motion relative to the victim, including turns around a remote pivot.
			double travel = start.transformPositionInverse(center).distanceTo(end.transformPositionInverse(center));
			if (!(travel < 8)) break; // A teleport must not sweep a corridor through the world.
			int steps = Math.clamp(Mth.ceil(travel * 8), 1, 16);
			for (int j = 1; j < steps && query.budget > 0; j++)
				if (query.hits(end.lerp(start, (double) j / steps, intermediate))) return true;
			if (query.hits(start)) return true;
			end = start;
		}
		return false;
	}

	// Even a dynamic collision shape querying its neighbours gets this non-loading plot view.
	private static final class Query implements BlockGetter {
		private static final Vector3d X = new Vector3d(1, 0, 0), Y = new Vector3d(0, 1, 0), Z = new Vector3d(0, 0, 1);
		private final ServerSubLevel body;
		private final AABB target;
		private final Vector3d targetCenter, targetHalf, contact;
		private final Vector3d right = new Vector3d(), up = new Vector3d(), front = new Vector3d();
		private final Vector3d center = new Vector3d(), half = new Vector3d();
		private int budget = MAX_BLOCK_LOOKUPS;
		private long lastChunk = Long.MIN_VALUE;
		@Nullable private LevelChunk cachedChunk;

		Query(ServerSubLevel body, AABB target, Vector3d contact) {
			this.body = body;
			this.target = target;
			this.contact = contact;
			Vec3 c = target.getCenter();
			targetCenter = new Vector3d(c.x, c.y, c.z);
			targetHalf = new Vector3d(target.getXsize(), target.getYsize(), target.getZsize()).mul(0.5);
		}

		@Nullable
		private LevelChunk loaded(int x, int z) {
			long key = ChunkPos.asLong(x >> 4, z >> 4);
			if (key != lastChunk) {
				lastChunk = key;
				var plot = body.getPlot();
				cachedChunk = plot.getChunk(plot.toLocal(new ChunkPos(key)));
			}
			return cachedChunk;
		}

		@Override
		public @Nullable BlockEntity getBlockEntity(BlockPos pos) {
			LevelChunk chunk = loaded(pos.getX(), pos.getZ());
			return chunk == null ? null : chunk.getBlockEntity(pos, LevelChunk.EntityCreationType.CHECK);
		}

		@Override
		public BlockState getBlockState(BlockPos pos) {
			LevelChunk chunk = loaded(pos.getX(), pos.getZ());
			return chunk == null ? Blocks.AIR.defaultBlockState() : chunk.getBlockState(pos);
		}

		@Override public FluidState getFluidState(BlockPos pos) { return getBlockState(pos).getFluidState(); }
		@Override public int getHeight() { return body.getLevel().getHeight(); }
		@Override public int getMinBuildHeight() { return body.getLevel().getMinBuildHeight(); }

		boolean hits(Pose3dc pose) {
			pose.transformPosition(contact, center);
			if (target.distanceToSqr(new Vec3(center.x, center.y, center.z))
				> SableProstheticPhysics.MAX_REACH * SableProstheticPhysics.MAX_REACH) return false;
			var bounds = body.getPlot().getBoundingBox();
			AABB local = new BoundingBox3d(target).transformInverse(pose).toMojang();
			int x0 = Math.max(bounds.minX(), Mth.floor(local.minX));
			int x1 = Math.min(bounds.maxX(), Mth.floor(local.maxX));
			int y0 = Math.max(bounds.minY(), Mth.floor(local.minY) - 1); // Tall walls and fences.
			int y1 = Math.min(bounds.maxY(), Mth.floor(local.maxY));
			int z0 = Math.max(bounds.minZ(), Mth.floor(local.minZ));
			int z1 = Math.min(bounds.maxZ(), Mth.floor(local.maxZ));
			if (x0 > x1 || y0 > y1 || z0 > z1 || budget <= 0) return false;

			pose.orientation().transformPositiveX(right);
			pose.orientation().transformPositiveY(up);
			pose.orientation().transformPositiveZ(front);
			BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
			for (int x = x0; x <= x1; x++) {
				for (int z = z0; z <= z1; z++) {
					if (--budget < 0) return false;
					LevelChunk chunk = loaded(x, z);
					if (chunk == null) continue;
					for (int y = y0; y <= y1; y++) {
						if (--budget < 0) return false;
						var state = chunk.getBlockState(pos.set(x, y, z));
						if (state.isAir()) continue;
						var shape = state.getCollisionShape(this, pos);
						if (shape.isEmpty()) continue;
						for (AABB part : shape.toAabbs()) {
							if (--budget < 0) return false;
							Vec3 c = part.getCenter();
							pose.transformPosition(center.set(x + c.x, y + c.y, z + c.z));
							half.set(part.getXsize(), part.getYsize(), part.getZsize()).mul(0.5).mul(pose.scale());
							if (Intersectiond.testObOb(targetCenter, X, Y, Z, targetHalf,
								center, right, up, front, half)) return true;
						}
					}
				}
			}
			return false;
		}
	}
}
