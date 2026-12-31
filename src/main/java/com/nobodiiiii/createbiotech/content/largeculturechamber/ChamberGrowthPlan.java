package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;

import org.joml.Intersectionf;
import org.joml.Vector3f;

import com.nobodiiiii.createbiotech.content.cardboardbox.BakedCapturedEntityIcon;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** A tree of visible cuboids in the baked pose. Reused on the render thread across frames. */
final class ChamberGrowthPlan implements BakedCapturedEntityIcon.Deformation {
	private static final int STEPS = 64;
	private static final float FIRST_BUD = .29f;
	private static final float LAST_BUD = .80f;
	// Allow for float rounding when two baked faces coincide.
	private static final double CONTACT_GAP_SQUARED = 1e-10;

	private final Bud[] byPart;
	private final Bud[] order;
	private final Frame[] path = new Frame[STEPS + 1];
	private final AABB fullBounds;
	private float centerX, floor, centerZ;
	private float radiusX, height, radiusZ;
	private float pressureX, pressureY, pressureZ;
	private float minY, extension;
	private boolean growing;

	ChamberGrowthPlan(BakedCapturedEntityIcon model) {
		var parts = model.parts();
		byPart = new Bud[parts.size()];
		AABB bounds = parts.getFirst().bounds();
		List<Bud> tissue = new ArrayList<>();
		for (int i = 0; i < parts.size(); i++) {
			var part = parts.get(i);
			bounds = bounds.minmax(part.bounds());
			if (!part.accessory())
				tissue.add(byPart[i] = new Bud(part.bounds(), part.growthVolume()));
		}
		// Custom renderers with no recovered cubes still grow as one coherent mass.
		if (tissue.isEmpty())
			tissue.add(new Bud(bounds, 0));
		order = connect(tissue, Math.max(model.height(), model.span()));
		projectAttachments(model);
		// Handheld items, tack and other independent material batches follow their nearest carrier.
		for (int i = 0; i < byPart.length; i++) {
			if (byPart[i] != null)
				continue;
			Vec3 center = parts.get(i).bounds().getCenter();
			Bud owner = order[0];
			for (Bud candidate : order)
				if (candidate.box.distanceToSqr(center) < owner.box.distanceToSqr(center))
					owner = candidate;
			byPart[i] = owner;
			owner.envelope = owner.envelope.minmax(parts.get(i).bounds());
		}
		fullBounds = bounds;
		buildPath((float) (bounds.getXsize() + bounds.getYsize() + bounds.getZsize()));
	}

	private void projectAttachments(BakedCapturedEntityIcon model) {
		if (order.length == 1)
			return;
		var children = new IdentityHashMap<Bud, List<Bud>>();
		for (Bud bud : order)
			if (bud.parent != null)
				children.computeIfAbsent(bud.parent, key -> new ArrayList<>()).add(bud);

		Vector3f point = new Vector3f(), closest = new Vector3f();
		model.forEachShellTriangle((id, a, b, c) -> {
			List<Bud> attached = children.get(byPart[id]);
			if (attached == null)
				return;
			for (Bud child : attached) {
				Vec3 target = child.attachmentTarget;
				point.set((float) target.x, (float) target.y, (float) target.z);
				Intersectionf.findClosestPointOnTriangle(a, b, c, point, closest);
				float distance = point.distanceSquared(closest);
				if (distance < child.surfaceDistance) {
					child.surfaceDistance = distance;
					child.ax = closest.x;
					child.ay = closest.y;
					child.az = closest.z;
				}
			}
		});
	}

	/** Start near the connected core. Detached details can still sprout from the closest surface. */
	private static Bud[] connect(List<Bud> tissue, float size) {
		Bud[] order = new Bud[tissue.size()];
		tissue.sort(Comparator.comparingDouble((Bud part) -> part.volume).reversed());
		double unit = Math.max(size * size, 1e-8);
		// Timing stays relative to the largest part even when a smaller junction grows first.
		double largest = tissue.getFirst().volume;
		double referenceVolume = largest > 0 ? largest : 1;
		order[0] = chooseRoot(tissue, largest, unit);
		tissue.remove(order[0]);
		// Use the linear dimension implied by volume. Stable size order also separates equal
		// siblings (legs, ears) without randomizing the animation across clients or reloads.
		for (int i = 0; i < tissue.size(); i++) {
			Bud bud = tissue.get(i);
			float rank = (float) i / Math.max(1, tissue.size() - 1);
			float sizeRatio = (float) Math.cbrt(bud.volume / referenceVolume);
			bud.start = FIRST_BUD + .45f * (.72f * (1 - sizeRatio) + .28f * rank);
		}
		float latest = 0;
		for (int i = 1; i < order.length; i++) {
			Bud parent = order[i - 1];
			Bud next = null;
			double best = Double.POSITIVE_INFINITY;
			for (Bud part : tissue) {
				double gap = gapSquared(parent.box, part.box);
				double score = gap / unit + .0003 * parent.depth + .0006 * (1 - parent.volume / referenceVolume)
					+ .0002 * parent.center.distanceToSqr(part.center) / unit;
				if (gap <= CONTACT_GAP_SQUARED && part.contacts > 1)
					score -= .001 * contactStrength(parent.box, part.box);
				if (score < part.cost) {
					part.parent = parent;
					part.cost = score;
				}
				double priority = part.cost - .001 * part.volume / referenceVolume;
				if (priority < best) {
					next = part;
					best = priority;
				}
			}
			tissue.remove(next);
			order[i] = next;
			next.attach();
			latest = Math.max(latest, next.start);
		}
		// Leave growing room for the very last tip, even on long segmented tails.
		if (latest > LAST_BUD) {
			float squeeze = (LAST_BUD - FIRST_BUD) / (latest - FIRST_BUD);
			for (int i = 1; i < order.length; i++)
				order[i].start = FIRST_BUD + (order[i].start - FIRST_BUD) * squeeze;
		}
		return order;
	}

	private static Bud chooseRoot(List<Bud> tissue, double largest, double unit) {
		Bud root = tissue.getFirst();
		if (tissue.size() < 3) return root;
		Vec3 center = Vec3.ZERO;
		double weight = 0;
		for (int i = 0; i < tissue.size(); i++) {
			Bud a = tissue.get(i);
			double mass = largest > 0 ? a.volume / largest : 1;
			center = center.add(a.center.scale(mass));
			weight += mass;
			for (int j = 0; j < i; j++) {
				Bud b = tissue.get(j);
				if (gapSquared(a.box, b.box) > CONTACT_GAP_SQUARED) continue;
				double support = contactStrength(a.box, b.box);
				a.contacts++;
				b.contacts++;
				a.support += support;
				b.support += support;
			}
		}
		center = center.scale(1 / weight);
		// Prefer several supporting faces near the mass center over a large terminal cube.
		// Keep the volume-sorted fallback for isolated pieces and single connections.
		double best = 0;
		for (Bud bud : tissue) {
			if (bud.contacts < 2 && bud != tissue.getFirst()) continue;
			double size = largest > 0 ? Math.cbrt(bud.volume / largest) : 1;
			double score = size * (1 + bud.support) / (1 + 4 * bud.center.distanceToSqr(center) / unit);
			if (score > best) {
				root = bud;
				best = score;
			}
		}
		return root;
	}

	/** Two shared axes form a supporting surface. Edges and corners alone score zero. */
	private static double contactStrength(AABB a, AABB b) {
		double x = coverage(a.minX, a.maxX, b.minX, b.maxX);
		double y = coverage(a.minY, a.maxY, b.minY, b.maxY);
		double z = coverage(a.minZ, a.maxZ, b.minZ, b.maxZ);
		return Math.max(x * y, Math.max(x * z, y * z));
	}

	private static double coverage(double a0, double a1, double b0, double b1) {
		double overlap = Math.min(a1, b1) - Math.max(a0, b0);
		if (overlap <= 0) return 0;
		// Equal-width supports under a long part can all fit. Prefer the one under its middle.
		double a = a1 - a0, b = b1 - b0;
		double alignment = 1 - Math.abs((a0 - b0) + (a1 - b1)) / (a + b);
		return overlap / Math.min(a, b) * alignment;
	}

	private static double gapSquared(AABB a, AABB b) {
		double x = Math.max(0, Math.max(a.minX - b.maxX, b.minX - a.maxX));
		double y = Math.max(0, Math.max(a.minY - b.maxY, b.minY - a.maxY));
		double z = Math.max(0, Math.max(a.minZ - b.maxZ, b.minZ - a.maxZ));
		return x * x + y * y + z * z;
	}

	/**
	 * Measure the expanding silhouette once. Invert that curve to find the age for each equal
	 * increment in overall size. Rescaling a live pose to fit would shrink the trunk whenever
	 * a new extremity took over the bounds.
	 */
	private void buildPath(float fullSize) {
		Frame previous = path[0] = new Frame(0, 0, 0, 0);
		float previousSize = 0;
		int next = 1;
		for (int i = 1; i <= 2 * STEPS && next < STEPS; i++) {
			float age = (float) i / (2 * STEPS);
			float size = measure(age, true) / fullSize;
			if (size <= previousSize)
				continue;
			Frame current = new Frame(age, centerX, floor, centerZ);
			while (next < STEPS && (float) next / STEPS <= size) {
				float t = ((float) next / STEPS - previousSize) / (size - previousSize);
				path[next++] = previous.lerp(t, current);
			}
			previous = current;
			previousSize = size;
		}
		// The baked mesh is already centered and grounded at full size.
		path[STEPS] = new Frame(1, 0, 0, 0);
	}

	private float measure(float age, boolean recenter) {
		float minX = Float.POSITIVE_INFINITY, maxX = Float.NEGATIVE_INFINITY;
		float minZ = minX, maxZ = maxX;
		float bottom = minX, top = maxX;
		for (Bud bud : order) {
			bud.grow(age);
			if (bud.scale == 0)
				continue;
			AABB box = bud.envelope;
			minX = Math.min(minX, (float) box.minX * bud.scale + bud.tx);
			maxX = Math.max(maxX, (float) box.maxX * bud.scale + bud.tx);
			minZ = Math.min(minZ, (float) box.minZ * bud.scale + bud.tz);
			maxZ = Math.max(maxZ, (float) box.maxZ * bud.scale + bud.tz);
			bottom = Math.min(bottom, (float) box.minY * bud.scale + bud.ty);
			top = Math.max(top, (float) box.maxY * bud.scale + bud.ty);
		}
		if (recenter) {
			centerX = (minX + maxX) * .5f;
			centerZ = (minZ + maxZ) * .5f;
			floor = bottom;
		}
		// On playback the spline supplies the origin. Include whichever side reaches farther.
		radiusX = Math.max(centerX - minX, maxX - centerX);
		radiusZ = Math.max(centerZ - minZ, maxZ - centerZ);
		height = top - floor;
		return (maxX - minX) + (top - bottom) + (maxZ - minZ);
	}

	void pose(float progress, float wallX, float ceiling, float wallZ, float minY, float extension) {
		this.minY = minY;
		this.extension = extension;
		growing = progress < 1;
		if (growing) {
			grow(progress);
		} else {
			radiusX = (float) Math.max(-fullBounds.minX, fullBounds.maxX);
			radiusZ = (float) Math.max(-fullBounds.minZ, fullBounds.maxZ);
			height = (float) fullBounds.maxY;
		}
		pressureX = ChamberSpace.pressure(radiusX, wallX);
		pressureZ = ChamberSpace.pressure(radiusZ, wallZ);
		pressureY = ChamberSpace.pressure(height, ceiling);
	}

	private void grow(float progress) {
		// A quadratic spline keeps velocity continuous when the supporting foot or widest
		// limb changes. Extrapolate the end knots so both endpoints remain exact.
		float index = progress * STEPS;
		int mid = Math.round(index);
		float t = index - mid + .5f;
		float left = .5f * (1 - t) * (1 - t);
		float right = .5f * t * t;
		if (mid == 0) {
			right = index;
			left = 0;
		} else if (mid == STEPS) {
			left = STEPS - index;
			right = 0;
		}
		Frame a = path[Math.max(0, mid - 1)], b = path[mid], c = path[Math.min(STEPS, mid + 1)];
		float middle = 1 - left - right;
		float age = left * a.age + middle * b.age + right * c.age;
		centerX = left * a.x + middle * b.x + right * c.x;
		floor = left * a.y + middle * b.y + right * c.y;
		centerZ = left * a.z + middle * b.z + right * c.z;
		measure(age, false);
	}

	private record Frame(float age, float x, float y, float z) {
		Frame lerp(float t, Frame end) {
			return new Frame(Mth.lerp(t, age, end.age), Mth.lerp(t, x, end.x),
				Mth.lerp(t, y, end.y), Mth.lerp(t, z, end.z));
		}
	}

	@Override
	public boolean visible(int part) {
		return !growing || byPart[part].scale > 0;
	}

	@Override
	public void apply(int part, Vector3f point) {
		if (growing) {
			Bud bud = byPart[part];
			point.mul(bud.scale).add(bud.tx - centerX, bud.ty - floor, bud.tz - centerZ);
		}
		point.x = ChamberSpace.press(point.x, pressureX, extension);
		point.z = ChamberSpace.press(point.z, pressureZ, extension);
		point.y = ChamberSpace.press(Math.max(minY, point.y), pressureY, extension);
	}

	private static final class Bud {
		final AABB box;
		final Vec3 center;
		final double volume;
		AABB envelope;
		Bud parent;
		int contacts;
		double support;
		Vec3 attachmentTarget;
		double cost = Double.POSITIVE_INFINITY;
		float surfaceDistance = Float.POSITIVE_INFINITY;
		int depth;
		float ax, ay, az;
		float start, scale;
		float tx, ty, tz;

		Bud(AABB box, double volume) {
			this.box = envelope = box;
			center = box.getCenter();
			this.volume = Double.isFinite(volume) && volume > 0 ? volume : 0;
		}

		void attach() {
			depth = parent.depth + 1;
			if (parent.parent != null) {
				// A branch needs a visible supporting surface before it can have buds of its own.
				float wait = Math.max(.07f, (1 - parent.start) * (.32f + .14f * start));
				start = Math.max(start, parent.start + wait);
			}
			AABB base = parent.box;
			// Aim at the middle of the shared patch, then project onto the actual parent shell.
			attachmentTarget = contacts > 1 && gapSquared(base, box) <= CONTACT_GAP_SQUARED
				? base.intersect(box).getCenter() : center;
			// Fallback for native materials that do not have gel shell triangles.
			double dx = (center.x - parent.center.x) / Math.max(1e-6, base.getXsize() + box.getXsize());
			double dy = (center.y - parent.center.y) / Math.max(1e-6, base.getYsize() + box.getYsize());
			double dz = (center.z - parent.center.z) / Math.max(1e-6, base.getZsize() + box.getZsize());
			int axis = Math.abs(dx) > Math.abs(dy) ? 0 : 1;
			if (Math.abs(dz) > Math.max(Math.abs(dx), Math.abs(dy)))
				axis = 2;
			ax = (float) (axis == 0 ? dx > 0 ? base.maxX : base.minX : Mth.clamp(attachmentTarget.x, base.minX, base.maxX));
			ay = (float) (axis == 1 ? dy > 0 ? base.maxY : base.minY : Mth.clamp(attachmentTarget.y, base.minY, base.maxY));
			az = (float) (axis == 2 ? dz > 0 ? base.maxZ : base.minZ : Mth.clamp(attachmentTarget.z, base.minZ, base.maxZ));
		}

		void grow(float age) {
			if (parent == null) {
				scale = age;
				return;
			}
			if (age <= start) {
				scale = 0;
				return;
			}
			float t = (age - start) / (1 - start);
			scale = t * t * (2 - t);
			// Grow inside the opaque core first. Carry the pivot out to the actual shell
			// while the child gains volume, leaving the last part of its growth anchored there.
			float u = Math.min(t / .85f, 1);
			float inset = .75f * (1 - u * u * (3 - 2 * u));
			float difference = parent.scale - scale;
			tx = parent.tx + Mth.lerp(inset, ax, (float) parent.center.x) * difference;
			ty = parent.ty + Mth.lerp(inset, ay, (float) parent.center.y) * difference;
			tz = parent.tz + Mth.lerp(inset, az, (float) parent.center.z) * difference;
		}
	}
}
