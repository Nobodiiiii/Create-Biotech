package com.nobodiiiii.createbiotech.entity.animation;

import static com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.BODY_SPACE;

import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalConnectionGraph;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalClientTopology;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalModelRenderContext;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalSourceModelRenderer;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Arm;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Bone;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Context;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Pose;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimations.Rotation;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.CubeBox;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Member;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.ResolvedLimb;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Rig;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.SourceState;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.Transform;
import com.nobodiiiii.createbiotech.entity.animation.SlimeBionicAnimator.WingHinge;

import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Renderer-only inputs for the shared joint solver. Dedicated servers never instantiate this rig. */
public final class BionicAnimatorClient {
	@Nullable
	private static HumanoidModel<LivingEntity> humanoidModel;

	private BionicAnimatorClient() {}

	public static void clearCache() {
		humanoidModel = null;
	}

	private static Pose sampleModel(Context context) {
		HumanoidModel<LivingEntity> model = humanoidModel();

		boolean articulatedAttack = context.attackAnimationTick() > 0
			&& context.attackArm() != Arm.NONE;
		model.attackTime = articulatedAttack ? 0.0f : context.attackTime();
		model.riding = context.riding();
		model.young = false;
		model.crouching = false;
		// The assembled body uses its own paddling/hovering channels below, not the
		// humanoid crawl cycle (whose phase is tied to walking distance).
		model.swimAmount = 0.0f;
		model.leftArmPose = HumanoidModel.ArmPose.EMPTY;
		model.rightArmPose = HumanoidModel.ArmPose.EMPTY;
		// Stop at the shared humanoid pass: AbstractZombieModel's raised-arm layer would erase the
		// walking shoulder swing and force a non-neutral rest pose onto every installed arm.
		model.setupAnim(context.entity(), context.limbSwing(), context.limbSwingAmount(),
			context.ageInTicks(), context.netHeadYaw(), context.headPitch());

		EnumMap<Bone, Rotation> rotations = new EnumMap<>(Bone.class);
		rotations.put(Bone.HEAD, of(model.head));
		rotations.put(Bone.RIGHT_SHOULDER, of(model.rightArm));
		rotations.put(Bone.LEFT_SHOULDER, of(model.leftArm));
		return SlimeBionicAnimations.animate(context, rotations);
	}

	private static HumanoidModel<LivingEntity> humanoidModel() {
		if (humanoidModel == null)
			humanoidModel = new HumanoidModel<>(
				Minecraft.getInstance().getEntityModels().bakeLayer(ModelLayers.ZOMBIE));
		return humanoidModel;
	}

	private static Rotation of(ModelPart part) {
		return new Rotation(part.xRot, part.yRot, part.zRot);
	}

	/**
	 * Reduces one source's captured cubes to what the joint maths needs.
	 *
	 * <p>Snapshots are measured in the body's yaw-zero render frame. Keeping this rest geometry out
	 * of world space makes the selected side, hinge and animation axes stable while the creature
	 * turns.</p>
	 */
	public static Map<Integer, CubeBox> measure(SurgicalModelRenderContext.Snapshot snapshot) {
		Map<Integer, CubeBox> boxes = new HashMap<>();
		for (SurgicalModelRenderContext.CubeGeometry cube : snapshot.cubes())
			boxes.put(cube.cubeId(), CubeBox.of(cube.corners(), BODY_SPACE));
		return Map.copyOf(boxes);
	}

	/** Bakes immutable dimensions for every articulated or single-piece arm. */
	@Nullable
	public static SurgicalAssembly.AttackGeometry bakeAttackGeometry(SurgicalAssembly assembly,
		List<SourceState> sources, Vec3 bodyOrigin) {
		return BionicAttackGeometryBaker.bakeAttackGeometry(assembly, sources, bodyOrigin);
	}

	/** All native renderer data is frozen by the client before this worker-safe calculation. */
	@Nullable
	public static SurgicalAssembly.AttackGeometry bakeAttackGeometry(SurgicalAssembly assembly,
		List<SourceState> sources, Vec3 bodyOrigin, List<SurgicalSourceModelRenderer.DonorGeometry> donors) {
		return BionicAttackGeometryBaker.bakeAttackGeometry(assembly, sources, bodyOrigin, donors);
	}

	/** Translate an already baked rest frame without repeating limb/volume or accessory measurements. */
	@Nullable
	public static SurgicalAssembly.AttackGeometry rebaseAttackGeometry(SurgicalAssembly.AttackGeometry geometry,
		Vec3 bodyOrigin) {
		return BionicAttackGeometryBaker.rebaseAttackGeometry(geometry, bodyOrigin);
	}

	public static Rig rig(SurgicalAssembly assembly, List<SourceState> sources) {
		return new ClientRig(assembly, sources);
	}

	static final class ClientRig extends Rig {
		final BionicNativePose.Attachments nativeAttachments;
		private final Map<Integer, WingHinge> wingHinges = new HashMap<>();

		ClientRig(SurgicalAssembly assembly, List<SourceState> sources) {
			super(assembly, sources, BionicRigBuilder.resolveLimbs(assembly, sources));
			nativeAttachments = new BionicNativePose.Attachments(assembly, limbs);
		}

		@Override Pose sample(Context context) {
			return sampleModel(context);
		}

		@Override void applyNative(SlimeBionicEntity entity, float partialTick, Map<Integer, Map<Integer, Vec3>> offsets,
			Map<Integer, Map<Integer, SurgicalCubeRotation>> rotations) {
			BionicNativePose.apply(entity, partialTick, this, offsets, rotations);
		}

		@Override Transform wingTransform(int index, ResolvedLimb limb, Member wing, Context context, Transform parent) {
			var source = assembly.sources().get(wing.source());
			SlimeBionicAnimator.WingHinge hinge = wingHinges.computeIfAbsent(index, ignored -> wingHinge(this, limb, wing));
			Rotation flight = BionicWingAnimation.sample(source.profile(),
				source.anatomy().parts().getOrDefault(wing.cube(), Set.of()), limb.arm().left(), context.ageInTicks());
			Vec3 channel = BionicWingAnimation.flapAxis(source.profile());
			double angle = flight.x() * channel.x + flight.y() * channel.y + flight.z() * channel.z;
			SurgicalCubeRotation delta = SurgicalCubeRotation.around(hinge.end().subtract(hinge.start()),
				Math.toDegrees(angle));
			SlimeBionicAnimator.Transform resolved = parent.rotateAround(parent.apply(hinge.start()), BionicPoseSolver.conjugate(parent.rotation(), delta));
			return resolved;
		}
	}

	/** Measures the actual seam endpoints once, retaining source-axis direction after surgical placement. */
	static SlimeBionicAnimator.WingHinge wingHinge(SlimeBionicAnimator.Rig rig, SlimeBionicAnimator.ResolvedLimb limb, SlimeBionicAnimator.Member wing) {
		var profile = rig.assembly.sources().get(wing.source()).profile();
		Vec3 channel = BionicWingAnimation.flapAxis(profile);
		Vec3 axis = SlimeBionicAnimator.BODY_SPACE.point(channel.x, channel.y, channel.z);
		SlimeBionicAnimator.CubeBox wingBox = BionicRigBuilder.box(rig.sources, wing);
		var original = SurgicalSourceModelRenderer.singleCubeGeometry(profile, wing.cube());
		if (original != null && wingBox != null) {
			Vec3 origin = BionicAttackGeometryBaker.transformCubePoint(Vec3.ZERO, original.corners(), wingBox.points());
			Vec3 installedAxis = BionicAttackGeometryBaker.transformCubePoint(axis, original.corners(), wingBox.points()).subtract(origin);
			if (installedAxis.lengthSqr() > SlimeBionicAnimator.GEOMETRY_EPSILON)
				axis = installedAxis.normalize();
		}
		SurgicalConnectionGraph<Integer> graph = BionicRigBuilder.connectionGraph(rig.assembly);
		SlimeBionicAnimator.Connection connection = graph == null ? null : BionicRigBuilder.connection(graph, limb.anchor(), limb.parent(),
			limb.members(), BionicRigBuilder.group(rig.assembly, limb.parent().source(), limb.parent().cube()));
		SlimeBionicAnimator.CubeBox child = BionicRigBuilder.box(rig.sources, connection == null ? limb.anchor() : connection.child());
		SlimeBionicAnimator.CubeBox parent = BionicRigBuilder.box(rig.sources, connection == null ? limb.parent() : connection.parent());
		return child == null || parent == null ? new SlimeBionicAnimator.WingHinge(limb.pivot(), limb.pivot().add(axis))
			: wingHinge(child, parent, axis, limb.pivot());
	}

	/**
	 * Uses an edge of the clipped contact boundary as a fixed hinge line. Native-channel alignment
	 * selects the span; proximity to the exposed wing selects the body's exit edge when cubes overlap.
	 * Both endpoints then remain on the parent throughout the flap, including for tilted/flat wings.
	 */
	static SlimeBionicAnimator.WingHinge wingHinge(SlimeBionicAnimator.CubeBox child, SlimeBionicAnimator.CubeBox parent, Vec3 nativeAxis, Vec3 restPivot) {
		var edges = SurgicalClientTopology.intersectionEdges(
			new SurgicalModelRenderContext.CubeGeometry(0, child.points()),
			new SurgicalModelRenderContext.CubeGeometry(1, parent.points()));
		SlimeBionicAnimator.WingHinge best = null;
		double bestAlignment = -1.0d;
		double bestWingDistance = Double.POSITIVE_INFINITY;
		double bestPivotDistance = Double.POSITIVE_INFINITY;
		for (var edge : edges) {
			Vec3 span = edge.end().subtract(edge.start());
			if (span.lengthSqr() <= SlimeBionicAnimator.GEOMETRY_EPSILON)
				continue;
			Vec3 axis = span.normalize();
			double alignment = Math.abs(axis.dot(nativeAxis));
			double wingDistance = distanceToLineSqr(child.center(), edge.start(), axis);
			double pivotDistance = distanceToLineSqr(restPivot, edge.start(), axis);
			if (alignment > bestAlignment + SlimeBionicAnimator.GEOMETRY_EPSILON
				|| Math.abs(alignment - bestAlignment) <= SlimeBionicAnimator.GEOMETRY_EPSILON
					&& (wingDistance < bestWingDistance - SlimeBionicAnimator.GEOMETRY_EPSILON
						|| Math.abs(wingDistance - bestWingDistance) <= SlimeBionicAnimator.GEOMETRY_EPSILON
							&& pivotDistance < bestPivotDistance - SlimeBionicAnimator.GEOMETRY_EPSILON)) {
				best = axis.dot(nativeAxis) >= 0 ? new SlimeBionicAnimator.WingHinge(edge.start(), edge.end())
					: new SlimeBionicAnimator.WingHinge(edge.end(), edge.start());
				bestAlignment = alignment;
				bestWingDistance = wingDistance;
				bestPivotDistance = pivotDistance;
			}
		}
		if (best != null)
			return best;
		// Legacy glue gaps have no shared boundary. Keep a line through the connecting region.
		Vec3 center = child.contactCenter(parent, SlimeBionicAnimator.BODY_SPACE);
		return new SlimeBionicAnimator.WingHinge(center, center.add(nativeAxis));
	}

	static double distanceToLineSqr(Vec3 point, Vec3 origin, Vec3 unitAxis) {
		Vec3 relative = point.subtract(origin);
		return relative.subtract(unitAxis.scale(relative.dot(unitAxis))).lengthSqr();
	}

}
