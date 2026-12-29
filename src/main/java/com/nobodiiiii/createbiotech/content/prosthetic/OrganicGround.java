package com.nobodiiiii.createbiotech.content.prosthetic;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import dev.ryanhcode.sable.companion.SubLevelAccess;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Support probes for organic box colliders, which do not appear in plot contact reports. */
final class OrganicGround {
	private static final double SKIN = 0.06;
	private static final int MAX_EXTERNAL_PLOTS = 4;

	private OrganicGround() {}

	@Nullable
	static Vec3 contact(SlimeBionicEntity host, SkeletonPlan.Body body, SkeletonPose.Bone bone) {
		AABB box = body.bounds();
		// Pick the actual downward face in the rotated box. In particular, an empty corner
		// of its world AABB must never support a tilted shin hanging over a ledge.
		Vec3 x = bone.rotation().rotate(new Vec3(1, 0, 0));
		Vec3 y = bone.rotation().rotate(new Vec3(0, 1, 0));
		Vec3 z = bone.rotation().rotate(new Vec3(0, 0, 1));
		Vec3 right = x.scale(Math.copySign(box.getXsize() * 0.5, x.y));
		Vec3 up = y.scale(Math.copySign(box.getYsize() * 0.5, y.y));
		Vec3 forward = z.scale(Math.copySign(box.getZsize() * 0.5, z.y));
		Vec3 a, b;
		if (Math.abs(x.y) >= Math.max(Math.abs(y.y), Math.abs(z.y))) {
			a = up;
			b = forward;
		} else {
			a = right;
			b = Math.abs(y.y) > Math.abs(z.y) ? forward : up;
		}
		Vec3 low = bone.apply(box.getCenter()).subtract(right).subtract(up).subtract(forward);
		// Inset the corner rays by at most a millimetre so merely touching the side of a
		// wall cannot count as stepping on it. Probe the middle of a flat face/edge first.
		Vec3 da = a.normalize().scale(0.001), db = b.normalize().scale(0.001);
		Vec3 corner = low.add(da).add(db);
		a = a.subtract(da);
		b = b.subtract(db);
		Vec3 first = corner.add(a.y < SKIN * 0.5 ? a : Vec3.ZERO).add(b.y < SKIN * 0.5 ? b : Vec3.ZERO);
		Vec3 farA = corner.add(a.scale(2)), farB = corner.add(b.scale(2));
		Vec3[] samples = {first, corner, farA, farB, farA.add(b.scale(2))};
		int start = first.equals(corner) ? 1 : 0;
		Level level = host.level();
		AABB area = new AABB(first, first);
		for (int i = start; i < samples.length; i++) {
			Vec3 sample = samples[i];
			if (sample.y > low.y + SKIN) continue;
			Vec3 hit = probe(level, null, sample);
			if (hit != null) return hit;
			area = area.minmax(new AABB(sample, sample));
		}
		// A leaning torso may be resting on a step halfway across its downward
		// face. The lowest corner can hang well below that step in open air.
		if (body.id() == 0 && Math.abs(y.y) < 0.85 && host.getLocomotionLegCount() >= 2) {
			Vec3 ledge = ledgeContact(level, corner.add(a).add(b), a, b);
			if (ledge != null) return ledge;
		}
		int remaining = MAX_EXTERNAL_PLOTS;
		for (var plot : SubLevelCompat.getAllIntersecting(level, area.inflate(SKIN))) {
			if (host.ownsProstheticSpace(plot.getUniqueId())) continue;
			if (remaining-- <= 0) break;
			for (int i = start; i < samples.length; i++) {
				Vec3 sample = samples[i];
				if (sample.y > low.y + SKIN) continue;
				Vec3 hit = probe(level, plot, sample);
				if (hit != null) return hit;
			}
		}
		return null;
	}

	/** Project nearby block corners onto the actual tilted face. Probe only
	 * inside the face and require a real, upward-facing collision surface. */
	@Nullable
	private static Vec3 ledgeContact(Level level, Vec3 center, Vec3 a, Vec3 b) {
		double det = a.x * b.z - a.z * b.x;
		if (Math.abs(det) < 1e-8) return null;
		// Bound work even on oversized bodies. Each grid corner can have up to
		// four different surface heights on its adjacent tiles.
		double rx = Math.min(2, Math.abs(a.x) + Math.abs(b.x));
		double rz = Math.min(2, Math.abs(a.z) + Math.abs(b.z));
		for (double x = Math.ceil(center.x - rx); x <= center.x + rx; x++) {
			for (double z = Math.ceil(center.z - rz); z <= center.z + rz; z++) {
				for (int quadrant = 0; quadrant < 4; quadrant++) {
					double dx = x - center.x + ((quadrant & 1) == 0 ? -0.001 : 0.001);
					double dz = z - center.z + ((quadrant & 2) == 0 ? -0.001 : 0.001);
					double u = (dx * b.z - dz * b.x) / det;
					double v = (dz * a.x - dx * a.z) / det;
					if (Math.abs(u) > 1 || Math.abs(v) > 1) continue;
					Vec3 hit = probe(level, null, center.add(dx, u * a.y + v * b.y, dz));
					if (hit != null) return hit;
				}
			}
		}
		return null;
	}

	@Nullable
	private static Vec3 probe(Level level, @Nullable SubLevelAccess plot, Vec3 point) {
		Vec3 from = SubLevelCompat.toLocal(plot, point.add(0, SKIN, 0));
		Vec3 to = SubLevelCompat.toLocal(plot, point.add(0, -SKIN, 0));
		// Vanilla level.clip can request unloaded chunks. Traverse only this short segment
		// and look up existing chunks explicitly, including within a moving plot's grid.
		return BlockGetter.traverseBlocks(from, to, level, (world, pos) -> {
			if (!SubLevelCompat.matchesSpace(world, pos, plot == null ? null : plot.getUniqueId())) return null;
			var chunk = world.getChunkSource().getChunkNow(SectionPos.blockToSectionCoord(pos.getX()),
				SectionPos.blockToSectionCoord(pos.getZ()));
			if (chunk == null) return null;
			Vec3 hit = surface(chunk, pos, plot, from, to);
			// Fences and walls can extend half a block above the cell holding their shape.
			return hit == null && Math.min(from.y, to.y) <= pos.getY() + 0.5
				? surface(chunk, pos.below(), plot, from, to) : hit;
		}, world -> null);
	}

	@Nullable
	private static Vec3 surface(LevelChunk chunk, BlockPos pos, @Nullable SubLevelAccess plot, Vec3 from, Vec3 to) {
		var state = chunk.getBlockState(pos);
		if (state.isAir()) return null;
		var hit = state.getCollisionShape(chunk, pos).clip(from, to, pos);
		if (hit == null || hit.isInside()) return null;
		Vec3 normal = Vec3.atLowerCornerOf(hit.getDirection().getNormal());
		return SubLevelCompat.localNormalToWorld(plot, normal).y > 0.5
			? SubLevelCompat.toWorld(plot, hit.getLocation()) : null;
	}
}
