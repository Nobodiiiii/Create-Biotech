package com.nobodiiiii.createbiotech.entity;

import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;

import org.joml.Matrix4f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberSlimeRenderer;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalCapturedRenderPlan;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalSourceModelRenderer;

import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Draws one released source cuboid and its shrink-or-slime morph. */
public class SlimeMimicCubeRenderer extends EntityRenderer<SlimeMimicCubeEntity> {
	private static final double AXIS_EPSILON = 1.0e-9d;
	private static final ResourceLocation SLIME_TEXTURE =
		ResourceLocation.withDefaultNamespace("textures/entity/slime/slime.png");
	private static final Map<SlimeMimicCubeEntity, CachedCube> CUBES = new WeakHashMap<>();
	private static final float FACE_START = SlimeMimicCubeEntity.MORPH_TICKS - 10;
	private final SlimeFace face;

	public SlimeMimicCubeRenderer(EntityRendererProvider.Context context) {
		super(context);
		face = new SlimeFace(context.bakeLayer(ModelLayers.SLIME));
		shadowRadius = 0.25f;
	}

	@Override
	public void render(SlimeMimicCubeEntity entity, float yaw, float partialTick, PoseStack poseStack,
		MultiBufferSource buffer, int packedLight) {
		MimicProfile profile = entity.profile();
		float morph = entity.morphProgress(partialTick);
		if (profile == null || entity.slimeSize() == 0 && morph >= 1.0f)
			return;
		if (morph >= 1 && entity.chamberAnchor() != null
			&& ChamberSlimeRenderer.render(entity, partialTick, poseStack, buffer, packedLight))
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

		Matrix4f transform = cached.pose.transform(entity.animationTime(partialTick), entity.bounceTick(),
			entity.landingTick(), morph, entity.slimeSize() * 0.5f, entity.getYRot());
		// Submit the opaque features with the core, before the translucent gel shell.
		if (cached.pose.faceTime > 0 && cached.pose.facePose != null) {
			poseStack.pushPose();
			poseStack.mulPose(cached.pose.facePose);
			face.render(poseStack, buffer.getBuffer(RenderType.entityCutoutNoCull(SLIME_TEXTURE)),
				packedLight, cached.pose.faceTime, cached.pose.leftFirst);
			poseStack.popPose();
		}
		poseStack.pushPose();
		poseStack.mulPose(transform);
		cached.fragment.render(poseStack, buffer, packedLight);
		poseStack.popPose();
		super.render(entity, yaw, partialTick, poseStack, buffer, packedLight);
	}

	private record SlimeFace(ModelPart root) {
		private void render(PoseStack stack, VertexConsumer vertices, int light, float time, boolean leftFirst) {
			reveal(stack, vertices, light, "left_eye", 2.25f, 19, time - (leftFirst ? 0 : 1.25f));
			reveal(stack, vertices, light, "right_eye", -2.25f, 19, time - (leftFirst ? 1.25f : 0));
			reveal(stack, vertices, light, "mouth", 0.5f, 21.5f, time - 2.5f);
		}

		private void reveal(PoseStack stack, VertexConsumer vertices, int light, String name,
			float x, float y, float time) {
			if (time <= 0 || !root.hasChild(name)) return;
			float amount = FragmentPose.ease(time / 6);
			if (amount < 0.001f) return;
			// Grow from the inner cube's front surface in SlimeModel pixels. A small depth
			// offset keeps the first visible pixels clear of the core without alpha sorting.
			if (amount < 1) {
				stack.pushPose();
				stack.translate(x / 16, y / 16, -3f / 16);
				stack.scale(amount, amount, Math.max(0.06f, amount));
				stack.translate(-x / 16, -y / 16, 3f / 16);
			}
			root.getChild(name).render(stack, vertices, light, OverlayTexture.NO_OVERLAY);
			if (amount < 1) stack.popPose();
		}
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

	@Override
	protected float getShadowRadius(SlimeMimicCubeEntity entity) {
		if (entity.chamberAnchor() != null && entity.fullyMorphed())
			return 0;
		// The dispatcher draws this ground decal after the model. Follow the same squeeze
		// and recovery instead of retaining the original limb's footprint until it stops.
		if (entity.bounceTick() >= 0) {
			if (entity.slimeSize() == 0 && entity.morphProgress(0) >= 1) return 0;
			CachedCube cached = CUBES.get(entity);
			if (cached != null) return cached.pose.footprintRadius;
		}
		return Math.max(0.0f, Math.max(entity.visualWidth(0.0f), entity.visualDepth(0.0f)) * 0.5f);
	}

	@Override
	public ResourceLocation getTextureLocation(SlimeMimicCubeEntity entity) {
		return SLIME_TEXTURE;
	}

	private record CachedCube(MimicProfile profile, int cube,
		SlimeMimicCubeEntity.CubeFrame initialFrame, int generation,
		SurgicalCapturedRenderPlan.Fragment fragment, FragmentPose pose) {}

	/** Render-thread scratch. All motion is sampled by time, including repeated Iris shadow passes. */
	private static final class FragmentPose {
		private final Matrix4f inverseSource, initial;
		private final Matrix4f result = new Matrix4f();
		private final SlimeMimicCubeRotation rotation;
		private final Quaternionf current = new Quaternionf();
		private final Vector3f center;
		private final float spin, lengthA, lengthB, lengthC, equalSide;
		private Quaternionf resting;
		private float restingYaw;
		private Matrix4f faceLocal, facePose;
		private final boolean leftFirst;
		private final float faceStart;
		private float faceYaw, faceTime;
		private float footprintRadius;

		private FragmentPose(SlimeMimicCubeEntity.CubeFrame frame, Matrix4f inverseSource, int seed, float spin) {
			this.inverseSource = inverseSource;
			initial = frame(frame.origin(), frame.a(), frame.b(), frame.c()).mul(inverseSource);
			center = frame.origin().add(frame.a().add(frame.b()).add(frame.c()).scale(0.5)).toVector3f();
			this.spin = spin;
			// Stagger nearby faces deterministically across frames and shadow passes.
			leftFirst = (seed & 1) == 0;
			faceStart = FACE_START + ((seed >>> 1) & 3) * 0.25f;
			rotation = new SlimeMimicCubeRotation(frame, seed, spin);
			lengthA = (float) frame.a().length();
			lengthB = (float) frame.b().length();
			lengthC = (float) frame.c().length();
			equalSide = (float) Math.cbrt(lengthA * lengthB * lengthC);
		}

		private Matrix4f transform(float time, int bounce, int landing, float morph, float side, float spawnYaw) {
			faceTime = side > 0 ? morph * SlimeMimicCubeEntity.MORPH_TICKS - faceStart : 0;
			if (morph == 0 && (spin == 0 || time == 0))
				return initial;
			float flight = landing < 0 ? time : Math.min(time, landing);
			rotation.sample(flight, bounce, current);

			float progress = ease(morph);
			float tilt = progress;
			float height = 1, hop = 0;
			float a = lengthA, b = lengthB, c = lengthC;
			if (spin > 0 && bounce >= 0) {
				float first = time - bounce;
				float second = landing < 0 ? -1 : time - landing;
				// The collision tick interpolates from -1 to 0. Peak compression belongs at
				// contact, and the gel recovers its height as the actual rebound lifts it.
				float press = ease(first + 1);
				float release = ease(first / 2.75f);
				float land = ease(second + 1);
				float recover = ease(second / 3.5f);
				height = 1 - 0.30f * press * (1 - ease(first / 1.5f))
					+ 0.11f * pulse(first - 0.75f, 3) * (1 - land)
					- 0.16f * land * (1 - ease(second / 1.5f))
					+ 0.055f * pulse(second - 1, 3);
				height = Math.max(0.70f, height);
				hop = 0.04f * pulse(second - 1, 3);
				tilt = ease(second / 4.5f);

				// Each squeeze and release permanently redistributes some gel. Keep volume
				// independent of the later shrink, including for pieces too small to spawn a slime.
				if (equalSide > 0) {
					float shape = 0.24f * press + 0.48f * release + 0.16f * land + 0.12f * recover;
					if (shape >= 1) {
						a = b = c = equalSide;
					} else if (shape > 0) {
						a = Mth.lerp(shape, lengthA, equalSide);
						b = Mth.lerp(shape, lengthB, equalSide);
						c = Mth.lerp(shape, lengthC, equalSide);
						float scale = equalSide / (float) Math.cbrt(a * b * c);
						a *= scale;
						b *= scale;
						c *= scale;
					}
				}
			}
			if (tilt > 0) {
				if (resting == null) {
					resting = SlimeMimicCubeRotation.restOnFace(current);
					restingYaw = SlimeMimicCubeRotation.yaw(resting);
				}
				current.slerp(resting, tilt).normalize();
				if (side > 0 && morph > 0) {
					// Prediction can differ by a tick. Ease to the nearest equivalent square
					// footprint before the server replaces this fragment with the living slime.
					float correction = restingYaw - spawnYaw;
					correction -= 90 * Math.round(correction / 90);
					current.rotateLocalY(correction * Mth.DEG_TO_RAD * ease(morph * 2));
					if (faceTime > 0 && (faceLocal == null || faceYaw != spawnYaw))
						prepareFace(spawnYaw, correction, side);
				}
			}
			a = Mth.lerp(progress, a, side);
			b = Mth.lerp(progress, b, side);
			c = Mth.lerp(progress, c, side);
			// Keep the normal matrix invertible for paper-thin features and the last shrink frames.
			result.rotation(current).scale(Math.max(a, 1e-5f), Math.max(b, 1e-5f), Math.max(c, 1e-4f));
			if (height != 1) {
				float width = 1 / (float) Math.sqrt(height);
				result.scaleLocal(width, height, width);
			}
			if (bounce >= 0)
				footprintRadius = 0.5f * Math.max(
					Math.abs(result.m00()) + Math.abs(result.m10()) + Math.abs(result.m20()),
					Math.abs(result.m02()) + Math.abs(result.m12()) + Math.abs(result.m22()));
			float support = 0.5f * (Math.abs(result.m01()) + Math.abs(result.m11()) + Math.abs(result.m21()));
			if (spin == 0 && side > 0)
				support = Math.max(support, Mth.lerp(progress, center.y, side * 0.5f));
			result.setTranslation(center.x * (1 - progress), support + hop, center.z * (1 - progress));
			if (faceTime > 0 && facePose != null)
				facePose.set(result).mul(faceLocal);
			return result.translate(-0.5f, -0.5f, -0.5f).mul(inverseSource);
		}

		private void prepareFace(float spawnYaw, float correction, float side) {
			// Any of six faces may be down. Undo the final cube orientation once, then
			// apply SlimeRenderer's yaw, scale and vertical offset in the unit cube.
			faceYaw = spawnYaw;
			faceLocal = new Matrix4f().rotation(resting).rotateLocalY(correction * Mth.DEG_TO_RAD)
				.invert().rotateY((180 - spawnYaw) * Mth.DEG_TO_RAD).translate(0, -0.5f, 0)
				.scale(-2, -2, 2).scale(0.999f).translate(0, 0.001f / (2 * side) - 1.501f, 0);
			facePose = new Matrix4f();
		}

		private static float ease(float time) {
			float t = Mth.clamp(time, 0, 1);
			return t * t * (3 - 2 * t);
		}

		private static float pulse(float time, float duration) {
			if (time <= 0 || time >= duration) return 0;
			float t = time / duration;
			return 4 * t * (1 - t);
		}
	}
}
