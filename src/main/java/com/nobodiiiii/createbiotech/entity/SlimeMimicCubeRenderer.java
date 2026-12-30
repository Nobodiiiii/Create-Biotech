package com.nobodiiiii.createbiotech.entity;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalCapturedRenderPlan;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalSourceModelRenderer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Draws one released source cuboid and its shrink-or-slime morph. */
public class SlimeMimicCubeRenderer extends EntityRenderer<SlimeMimicCubeEntity> {
	private static final double AXIS_EPSILON = 1.0e-9d;
	private static final ResourceLocation SLIME_TEXTURE =
		ResourceLocation.withDefaultNamespace("textures/entity/slime/slime.png");
	private static final List<Basis> AXIS_ALIGNED_BASES = axisAlignedBases();
	private static final Map<SlimeMimicCubeEntity, CachedCube> CUBES = new WeakHashMap<>();

	public SlimeMimicCubeRenderer(EntityRendererProvider.Context context) {
		super(context);
		shadowRadius = 0.25f;
	}

	@Override
	public void render(SlimeMimicCubeEntity entity, float yaw, float partialTick, PoseStack poseStack,
		MultiBufferSource buffer, int packedLight) {
		MimicProfile profile = entity.profile();
		float morph = entity.morphProgress(partialTick);
		if (profile == null || entity.slimeSize() == 0 && morph >= 1.0f)
			return;
		CachedCube cached = CUBES.get(entity);
		SlimeMimicCubeEntity.CubeFrame initialFrame = entity.initialFrame();
		int generation = SurgicalSourceModelRenderer.resourceGeneration();
		if (cached == null || !cached.profile.equals(profile) || cached.cube != entity.cube()
			|| cached.generation != generation || cached.initialFrame != initialFrame) {
			var fragment = SurgicalSourceModelRenderer.fragment(profile, entity.cube());
			if (fragment == null)
				return;
			cached = new CachedCube(profile, entity.cube(), initialFrame, generation, fragment,
				new FragmentPose(initialFrame, sourceFrame(fragment.geometry().corners()).invert(),
					entity.getUUID().hashCode(), entity.spinSpeed()));
			CUBES.put(entity, cached);
		}

		poseStack.pushPose();
		poseStack.mulPose(cached.pose.transform(entity.flightTime(partialTick), entity.bounceTick(),
			morph, entity.slimeSize() * 0.5f));
		cached.fragment.render(poseStack, buffer, packedLight);
		poseStack.popPose();
		super.render(entity, yaw, partialTick, poseStack, buffer, packedLight);
	}

	private static Matrix4f sourceFrame(List<Vec3> corners) {
		Vec3 origin = corners.getFirst();
		Vec3 a = corners.get(1).subtract(origin);
		Vec3 b = corners.get(2).subtract(origin);
		Vec3 c = corners.get(4).subtract(origin);
		Vec3 normal = a.cross(b);
		if (normal.lengthSqr() > AXIS_EPSILON * AXIS_EPSILON)
			return frame(origin, a, b, Math.abs(normal.dot(c)) > AXIS_EPSILON ? c : Vec3.ZERO);

		double minX = Double.POSITIVE_INFINITY;
		double minY = Double.POSITIVE_INFINITY;
		double minZ = Double.POSITIVE_INFINITY;
		double maxX = Double.NEGATIVE_INFINITY;
		double maxY = Double.NEGATIVE_INFINITY;
		double maxZ = Double.NEGATIVE_INFINITY;
		for (Vec3 corner : corners) {
			minX = Math.min(minX, corner.x);
			minY = Math.min(minY, corner.y);
			minZ = Math.min(minZ, corner.z);
			maxX = Math.max(maxX, corner.x);
			maxY = Math.max(maxY, corner.y);
			maxZ = Math.max(maxZ, corner.z);
		}
		return frame(new Vec3(minX, minY, minZ),
			new Vec3(Math.max(1.0e-4d, maxX - minX), 0.0d, 0.0d),
			new Vec3(0.0d, Math.max(1.0e-4d, maxY - minY), 0.0d),
			new Vec3(0.0d, 0.0d, Math.max(1.0e-4d, maxZ - minZ)));
	}

	private static Matrix4f frame(Vec3 origin, Vec3 a, Vec3 b, Vec3 c) {
		// Captured face order and server fallback boxes can have opposite handedness.
		// Rebase both at the same end of the depth axis so replay never flips the culled gel shell.
		Vec3 normal = a.cross(b);
		if (normal.dot(c) < 0.0d) {
			origin = origin.add(c);
			c = c.scale(-1.0d);
		} else if (c.lengthSqr() == 0.0d && normal.lengthSqr() > 0.0d) {
			// Flat parts have no depth. Complete their basis for the inverse-transpose normal matrix.
			c = normal.scale(1.0e-4d / normal.length());
		}
		Matrix4f frame = new Matrix4f().identity();
		frame.m00((float) a.x).m01((float) a.y).m02((float) a.z);
		frame.m10((float) b.x).m11((float) b.y).m12((float) b.z);
		frame.m20((float) c.x).m21((float) c.y).m22((float) c.z);
		frame.m30((float) origin.x).m31((float) origin.y).m32((float) origin.z);
		return frame;
	}

	private static List<Basis> axisAlignedBases() {
		List<Vec3> directions = List.of(
			new Vec3(1.0d, 0.0d, 0.0d), new Vec3(-1.0d, 0.0d, 0.0d),
			new Vec3(0.0d, 1.0d, 0.0d), new Vec3(0.0d, -1.0d, 0.0d),
			new Vec3(0.0d, 0.0d, 1.0d), new Vec3(0.0d, 0.0d, -1.0d));
		List<Basis> bases = new ArrayList<>(24);
		for (Vec3 a : directions)
			for (Vec3 b : directions) {
				if (Math.abs(a.dot(b)) > AXIS_EPSILON)
					continue;
				bases.add(new Basis(a, b, a.cross(b)));
			}
		return List.copyOf(bases);
	}

	private static Basis closestAxisAligned(Basis source) {
		Basis closest = AXIS_ALIGNED_BASES.getFirst();
		double bestScore = Double.NEGATIVE_INFINITY;
		for (Basis candidate : AXIS_ALIGNED_BASES) {
			double score = source.a.dot(candidate.a) + source.b.dot(candidate.b)
				+ source.c.dot(candidate.c);
			if (score > bestScore) {
				bestScore = score;
				closest = candidate;
			}
		}
		return closest;
	}

	private static Quaternionf rotation(Basis basis) {
		return frame(Vec3.ZERO, basis.a, basis.b, basis.c)
			.getUnnormalizedRotation(new Quaternionf()).normalize();
	}

	private static Basis basis(Quaternionf rotation) {
		Vector3f a = rotation.transform(new Vector3f(1.0f, 0.0f, 0.0f));
		Vector3f b = rotation.transform(new Vector3f(0.0f, 1.0f, 0.0f));
		Vector3f c = rotation.transform(new Vector3f(0.0f, 0.0f, 1.0f));
		return new Basis(new Vec3(a.x, a.y, a.z), new Vec3(b.x, b.y, b.z),
			new Vec3(c.x, c.y, c.z));
	}

	private static Vec3 perpendicular(Vec3 axis) {
		Vec3 reference = Math.abs(axis.y) < 0.9d
			? new Vec3(0.0d, 1.0d, 0.0d) : new Vec3(1.0d, 0.0d, 0.0d);
		return reference.subtract(axis.scale(reference.dot(axis))).normalize();
	}

	@Override
	protected float getShadowRadius(SlimeMimicCubeEntity entity) {
		return Math.max(0.0f, Math.max(entity.visualWidth(0.0f), entity.visualDepth(0.0f)) * 0.5f);
	}

	@Override
	public ResourceLocation getTextureLocation(SlimeMimicCubeEntity entity) {
		return SLIME_TEXTURE;
	}

	private record CachedCube(MimicProfile profile, int cube,
		SlimeMimicCubeEntity.CubeFrame initialFrame, int generation,
		SurgicalCapturedRenderPlan.Fragment fragment, FragmentPose pose) {}

	private record Basis(Vec3 a, Vec3 b, Vec3 c) {}

	/** Render-thread scratch. All motion is sampled by time, including repeated Iris shadow passes. */
	private static final class FragmentPose {
		private final Matrix4f inverseSource, initial;
		private final Matrix4f result = new Matrix4f();
		private final Quaternionf start, current = new Quaternionf();
		private final Vector3f axis;
		private final Vector3f center;
		private final float spin, lengthA, lengthB, lengthC;
		private Quaternionf aligned;

		private FragmentPose(SlimeMimicCubeEntity.CubeFrame frame, Matrix4f inverseSource, int seed, float spin) {
			this.inverseSource = inverseSource;
			initial = frame(frame.origin(), frame.a(), frame.b(), frame.c()).mul(inverseSource);
			center = frame.origin().add(frame.a().add(frame.b()).add(frame.c()).scale(0.5)).toVector3f();
			this.spin = spin;
			float angle = (seed & 65535) * (Mth.TWO_PI / 65536);
			axis = new Vector3f(Mth.cos(angle), (seed >> 16) / 65536f, Mth.sin(angle)).normalize();
			lengthA = (float) frame.a().length();
			lengthB = (float) frame.b().length();
			lengthC = (float) frame.c().length();
			Vec3 a = lengthA > AXIS_EPSILON ? frame.a().scale(1.0d / lengthA)
				: new Vec3(1.0d, 0.0d, 0.0d);
			Vec3 orthogonalB = frame.b().subtract(a.scale(frame.b().dot(a)));
			Vec3 b = orthogonalB.lengthSqr() > AXIS_EPSILON * AXIS_EPSILON
				? orthogonalB.normalize() : perpendicular(a);
			start = rotation(new Basis(a, b, a.cross(b).normalize()));
		}

		private Matrix4f transform(float flight, int bounce, float morph, float side) {
			if (morph == 0 && (spin == 0 || flight == 0))
				return initial;
			float after = bounce < 0 ? 0 : Math.max(0, flight - bounce);
			float spinTime = flight - after + 0.48f * after / (1 + 0.12f * after);
			current.rotationAxis(spin * spinTime, axis).mul(start);
			float progress = morph * morph * (3 - 2 * morph);
			if (morph > 0) {
				// Flight time freezes on settling. Align from the landed orientation, not the donor pose.
				if (aligned == null)
					aligned = rotation(closestAxisAligned(basis(current)));
				current.slerp(aligned, progress).normalize();
			}
			float a = Mth.lerp(progress, lengthA, side);
			float b = Mth.lerp(progress, lengthB, side);
			float c = Mth.lerp(progress, lengthC, side);
			// Keep the normal matrix invertible for paper-thin features and the last shrink frames.
			result.rotation(current).scale(Math.max(a, 1e-5f), Math.max(b, 1e-5f), Math.max(c, 1e-4f));
			float hop = 0;
			if (spin > 0 && bounce >= 0) {
				float settled = morph * SlimeMimicCubeEntity.MORPH_TICKS;
				float contact = flight - bounce + settled;
				float height = 1 - 0.30f * pulse(contact, 2) + 0.11f * pulse(contact - 2, 3)
					- 0.14f * pulse(settled, 2);
				// A low ceiling can force the second contact into the first squash.
				height = Math.max(0.70f, height);
				float width = 1 / (float) Math.sqrt(height);
				// Compress in world Y before the view transform, keeping gel volume constant.
				result.scaleLocal(width, height, width);
				hop = 0.04f * pulse(settled - 2, 3);
			}
			float support = 0.5f * (Math.abs(result.m01()) + Math.abs(result.m11()) + Math.abs(result.m21()));
			if (spin == 0 && side > 0)
				support = Math.max(support, Mth.lerp(progress, center.y, side * 0.5f));
			return result.setTranslation(center.x * (1 - progress), support + hop, center.z * (1 - progress))
				.translate(-0.5f, -0.5f, -0.5f).mul(inverseSource);
		}

		private static float pulse(float time, float duration) {
			if (time <= 0 || time >= duration) return 0;
			float t = time / duration;
			return 4 * t * (1 - t);
		}
	}
}
