package com.nobodiiiii.createbiotech.entity.animation;

import java.util.EnumMap;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalGait;

import net.minecraft.util.Mth;
import net.minecraft.world.entity.LivingEntity;

/**
 * Samples the joint pose for a bionic slime.
 *
 * <p>This module deliberately knows nothing about surgical cubes, connections, pivots or rendering.
 * Its sole contract is an animation context in and one local rotation per anatomical bone out. The
 * solver can therefore keep using these poses if the animation catalogue later grows into state
 * machines or authored keyframes.</p>
 *
	 * <p>The two-level arm and leg layout models each lower limb as a child of its corresponding upper
	 * limb. The lightweight bend curves below preserve that hierarchy. Authored attacks live beside
	 * this sampler in their own catalogue class so adding more of them does not grow the geometry
	 * solver or its integration contract.</p>
 */
public final class SlimeBionicAnimations {
	private static final float WALK_PHASE_SCALE = 0.6662f;
	public static final float WALK_CYCLE = Mth.TWO_PI / WALK_PHASE_SCALE;

	/** Two swing radii per half-cycle. At low speed both radius and cadence
	 * shrink, so planted-foot travel scales roughly quadratically. */
	public static float groundCadence(float distance, double legLength) {
		double stride = 4 * SurgicalGait.VILLAGER_LEG_LENGTH * Math.sin(SurgicalGait.VILLAGER_MAX_LEG_SWING);
		double cadence = distance * WALK_CYCLE / stride;
		double maxSwing = SurgicalGait.maximumHumanoidSwingAmount(legLength);
		return (float) Math.max(cadence, Math.sqrt(cadence * maxSwing));
	}

	/** Start from intent even at rest. Limit the product of swing and cadence
	 * on long shafts so the moving foot cannot outrun the weight transfer. */
	public static float physicalCadence(float intent, double legLength) {
		double length = Math.max(legLength, SurgicalGait.ENDERMAN_LEG_LENGTH);
		double limit = 0.32 * Math.sqrt(SurgicalGait.ENDERMAN_LEG_LENGTH / length);
		return (float) Math.min(limit, Math.sqrt(0.29 * Math.abs(intent)));
	}

	/** Lift the straight mechanical foot on the return sweep. Opposite rigid legs otherwise
	 * touch down at the same height and cancel each other's traction. */
	static double recoveryLift(Context context, float phaseOffset) {
		float recovery = Math.max(0, Mth.sin(context.limbSwing() * WALK_PHASE_SCALE + phaseOffset));
		return 0.125 * context.walkWeight() * recovery * recovery;
	}
	private static final float MIN_WALK_ELBOW_DEGREES = 15.0f;
	private static final float MAX_WALK_ELBOW_DEGREES = 37.5f;
	private static final float MIN_WALK_KNEE_DEGREES = 3.0f;
	private static final float MAX_WALK_KNEE_DEGREES = 51.0f;
	/** The dynamic yaw and lift amplitudes used by Minecraft's 1.21.1 SpiderModel. */
	private static final float SPIDER_LEG_SWING = 0.4f;
	private static final float SPIDER_LEG_LIFT = 0.4f;
	/** Counter-rotating the lower leg twice keeps a two-segment M leg from folding upward. */
	private static final float SPIDER_KNEE_COUNTER_ROTATION = 2.0f;
	private SlimeBionicAnimations() {}

	/** Server counterpart of the empty-handed HumanoidModel walk, with no client model dependency. */
	static Pose sample(Context context) {
		float phase = context.limbSwing() * WALK_PHASE_SCALE;
		float swing = Mth.cos(phase) * context.limbSwingAmount();
		float roll = Mth.cos(context.ageInTicks() * 0.09f) * 0.05f + 0.05f;
		float bob = Mth.sin(context.ageInTicks() * 0.067f) * 0.05f;
		float riding = context.riding() ? -Mth.PI / 5 : 0;
		var rotations = new EnumMap<Bone, Rotation>(Bone.class);
		rotations.put(Bone.HEAD, Rotation.degrees(context.headPitch(), context.netHeadYaw(), 0));
		rotations.put(Bone.RIGHT_SHOULDER, new Rotation(riding - swing + bob, 0, roll));
		rotations.put(Bone.LEFT_SHOULDER, new Rotation(riding + swing - bob, 0, -roll));
		return animate(context, rotations);
	}

	static Pose animate(Context context, EnumMap<Bone, Rotation> rotations) {
		addElbowPose(rotations, context);
		addArticulatedAttackPose(rotations, context);
		return new Pose(rotations);
	}

	/** Alternating arm flexion, expressed locally beneath each upper arm. */
	private static void addElbowPose(EnumMap<Bone, Rotation> rotations, Context context) {
		float weight = Mth.clamp(context.walkWeight(), 0.0f, 1.0f);
		if (weight <= 0.0f) {
			rotations.put(Bone.RIGHT_ELBOW, Rotation.IDENTITY);
			rotations.put(Bone.LEFT_ELBOW, Rotation.IDENTITY);
			return;
		}

		float phase = context.limbSwing() * WALK_PHASE_SCALE;
		float alternating = Mth.cos(phase);
		float rightElbowDegrees = Mth.lerp((1.0f - alternating) * 0.5f,
			MIN_WALK_ELBOW_DEGREES, MAX_WALK_ELBOW_DEGREES);
		float leftElbowDegrees = Mth.lerp((1.0f + alternating) * 0.5f,
			MIN_WALK_ELBOW_DEGREES, MAX_WALK_ELBOW_DEGREES);

		rotations.put(Bone.RIGHT_ELBOW, Rotation.x(-rightElbowDegrees * Mth.DEG_TO_RAD * weight));
		rotations.put(Bone.LEFT_ELBOW, Rotation.x(-leftElbowDegrees * Mth.DEG_TO_RAD * weight));
	}

	/** Samples one dynamically assigned humanoid or spider leg channel. */
	public static Rotation sampleLeg(Context context, boolean knee, LegStyle style, boolean left,
		float phaseOffset) {
		return sampleLeg(context, knee, style, left, phaseOffset, false);
	}

	static Rotation sampleLeg(Context context, boolean knee, LegStyle style, boolean left,
		float phaseOffset, boolean mechanical) {
		float weight = Mth.clamp(context.walkWeight(), 0.0f, 1.0f);
		Rotation walking = style == LegStyle.SPIDER ? sampleSpiderLeg(context, knee, left, phaseOffset, mechanical)
			: weight <= 0.0f ? Rotation.IDENTITY : sampleHumanoidLeg(context, knee, phaseOffset, weight);
		// A zero-weight blend returns its first operand, so a body on land skips the stroke entirely.
		return context.swimAmount() <= 0.0f ? walking
			: blend(walking, swimmingLimb(context, knee, false, left, phaseOffset), context.swimAmount());
	}

	/** Samples one of as many as eight independently phased shoulder/elbow chains. */
	public static Rotation sampleArm(Context context, Rotation sampled, boolean elbow, boolean left,
		int slot, float phaseOffset, boolean mirrorAttackAcrossHorizontal) {
		Rotation result = sampled;
		float phase = context.limbSwing() * WALK_PHASE_SCALE;
		if (context.walkWeight() > 0.0f) {
			if (elbow) {
				float canonicalOffset = left ? Mth.PI : 0.0f;
				float desiredOffset = phaseOffset + Mth.PI;
				float canonicalDegrees = elbowDegrees(phase + canonicalOffset);
				float desiredDegrees = elbowDegrees(phase + desiredOffset);
				result = result.plus(Rotation.x((canonicalDegrees - desiredDegrees)
					* Mth.DEG_TO_RAD * Mth.clamp(context.walkWeight(), 0.0f, 1.0f)));
			} else {
				float canonicalOffset = left ? 0.0f : Mth.PI;
				float delta = (Mth.cos(phase + phaseOffset) - Mth.cos(phase + canonicalOffset))
					* context.limbSwingAmount();
				result = result.plus(Rotation.x(delta));
			}
		}

		Rotation attack = armAttackRotation(context, elbow, left);
		// Keep authored attacks at full strength while the locomotion pose blends.
		Rotation locomotion = attack == null ? result : result.minus(attack);
		if (context.swimAmount() > 0.0f)
			locomotion = blend(locomotion, swimmingLimb(context, elbow, true, left, phaseOffset),
				context.swimAmount());
		result = attack == null ? locomotion : locomotion.plus(attack);
		if (attack == null)
			return result;
		// The shared pose initially contains the attack channel. Retain it only on the selected arm,
		// plus one balancing arm on the opposite side.
		result = result.minus(attack);
		boolean attackingSide = (context.attackArm() == Arm.LEFT) == left;
		if (attackingSide && slot == context.attackArmSlot()) {
			result = result.plus(attack);
			if (!elbow)
				result = result.plus(attackDirectionBias(context, mirrorAttackAcrossHorizontal));
			return result;
		}
		return !attackingSide && slot == 0 ? result.plus(attack) : result;
	}

	/** Retargeted aquatic strokes: slow, open hovering limbs and faster swimming strokes. */
	public static Rotation swimmingLimb(Context context, boolean lower, boolean front, boolean left,
		float phaseOffset) {
		float moving = context.swimMotion();
		float hover = Mth.cos(context.ageInTicks() * 0.075f + phaseOffset);
		float stroke = Mth.sin(context.ageInTicks() * 0.33f + phaseOffset);
		float side = left ? -1.0f : 1.0f;
		if (lower)
			return Rotation.x((front ? -1.0f : 1.0f) * (0.35f + 0.15f
				* Mth.lerp(moving, hover, stroke)));
		return new Rotation(Mth.lerp(moving, 0.2f + 0.08f * hover, 0.35f * stroke),
			side * moving * 0.2f * stroke,
			side * Mth.lerp(moving, front ? 1.0f : 0.55f, front ? 0.45f : 0.2f));
	}

	private static Rotation blend(Rotation from, Rotation to, float amount) {
		float weight = Mth.clamp(amount, 0.0f, 1.0f);
		return new Rotation(Mth.lerp(weight, from.x(), to.x()), Mth.lerp(weight, from.y(), to.y()),
			Mth.lerp(weight, from.z(), to.z()));
	}

	/** Coarsely turns the authored shoulder swing toward the selected attack sector's midpoint. */
	private static Rotation attackDirectionBias(Context context, boolean mirrorAcrossHorizontal) {
		float duration = Math.max(1.0f, context.attackAnimationDuration());
		float remaining = Mth.clamp(context.attackAnimationTick() - context.partialTick(), 0.0f, duration);
		float elapsed = duration - remaining;
		// Presentation-only blending; changing this envelope cannot move the server's contact window.
		float activeStart = duration / 3.0f;
		float activeEnd = duration * 0.6f;
		float weight;
		if (elapsed < activeStart) {
			weight = smoothStep(activeStart <= 0.0f ? 1.0f : elapsed / activeStart);
		} else if (elapsed < activeEnd) {
			weight = 1.0f;
		} else {
			float recovery = duration - activeEnd;
			weight = 1.0f - smoothStep(recovery <= 0.0f ? 1.0f : (elapsed - activeEnd) / recovery);
		}
		float relativeYaw = Mth.clamp(Mth.wrapDegrees(context.attackRangeCenterYaw() - context.bodyYaw()),
			-80.0f, 80.0f);
		// An upward arm is animated as the horizontal reflection of a hanging reference arm. Feed
		// that reference the reflected target pitch before its complete motion is mirrored by the rig.
		float targetPitch = mirrorAcrossHorizontal
			? -context.attackRangeCenterPitch() : context.attackRangeCenterPitch();
		float pitch = Mth.clamp(targetPitch - context.attackReferencePitch(),
			-75.0f, 60.0f);
		return new Rotation(pitch * 0.75f * Mth.DEG_TO_RAD * weight,
			relativeYaw * 0.6f * Mth.DEG_TO_RAD * weight, 0.0f);
	}

	private static float smoothStep(float value) {
		float clamped = Mth.clamp(value, 0.0f, 1.0f);
		return clamped * clamped * (3.0f - 2.0f * clamped);
	}

	private static float elbowDegrees(float phase) {
		return Mth.lerp((1.0f - Mth.cos(phase)) * 0.5f,
			MIN_WALK_ELBOW_DEGREES, MAX_WALK_ELBOW_DEGREES);
	}

	@Nullable
	private static Rotation armAttackRotation(Context context, boolean elbow, boolean left) {
		if (context.attackArm() == Arm.NONE || context.attackAnimationTick() <= 0)
			return null;
		float duration = Math.max(1.0f, context.attackAnimationDuration());
		float remainingTicks = Mth.clamp(context.attackAnimationTick() - context.partialTick(),
			0.0f, duration);
		float progress = 1.0f - remainingTicks / duration;
		SlimeBionicAttackAnimations.AttackPose attack = attackPose(progress,
			context.attackStyle(), context.attackArmHasElbow());
		boolean attackingSide = (context.attackArm() == Arm.LEFT) == left;
		Rotation rotation = attackingSide
			? elbow ? attack.attackingElbow() : attack.attackingShoulder()
			: elbow ? attack.oppositeElbow() : attack.oppositeShoulder();
		return context.attackArm() == Arm.LEFT ? rotation.mirrorLeft() : rotation;
	}

	/** Preserves the original pendulum-and-knee gait for downward, humanoid-like legs. */
	private static Rotation sampleHumanoidLeg(Context context, boolean knee, float phaseOffset,
		float weight) {
		float phase = context.limbSwing() * WALK_PHASE_SCALE + phaseOffset;
		if (!knee) {
			float swing = Mth.cos(phase) * 1.4f * context.limbSwingAmount();
			return Rotation.x(swing);
		}
		float bend = Math.max(0.0f, Mth.sin(phase));
		float degrees = Mth.lerp(bend, MIN_WALK_KNEE_DEGREES, MAX_WALK_KNEE_DEGREES);
		return Rotation.x(degrees * Mth.DEG_TO_RAD * weight);
	}

	/**
	 * Reproduces SpiderModel's horizontal sweep and mirrored lift as deltas from the installed rest
	 * pose. An articulated lower leg counter-rotates in the radial plane, so an M-shaped leg flexes
	 * at its knee instead of making its complete lower half follow the hip as one rigid bar.
	 */
	private static Rotation sampleSpiderLeg(Context context, boolean knee, boolean left,
		float phaseOffset, boolean mechanical) {
		float amount = Mth.clamp(context.vanillaLimbSwingAmount(), 0.0f, 1.0f);
		if (amount <= 0.0f)
			return Rotation.IDENTITY;
		float phase = context.vanillaLimbSwing() * WALK_PHASE_SCALE;
		float mirror = left ? -1.0f : 1.0f;
		// On a rigid side leg, one backward sweep stays planted and the return clears the floor.
		float sine = Mth.sin(phase + phaseOffset);
		float lift = (mechanical ? Math.max(0, sine) : Math.abs(sine)) * SPIDER_LEG_LIFT * amount * mirror;
		if (knee)
			return Rotation.z(-lift * SPIDER_KNEE_COUNTER_ROTATION);
		float sweep = (mechanical ? Mth.cos(phase + phaseOffset) : -Mth.cos(phase * 2.0f + phaseOffset))
			* SPIDER_LEG_SWING * amount * mirror;
		return new Rotation(0.0f, sweep, lift);
	}

	/** Retimes the selected authored attack to the entity's synced attack-cadence window. */
	private static void addArticulatedAttackPose(EnumMap<Bone, Rotation> rotations,
		Context context) {
		if (context.attackArm() == Arm.NONE || context.attackAnimationTick() <= 0)
			return;
		float duration = Math.max(1.0f, context.attackAnimationDuration());
		float remainingTicks = Mth.clamp(context.attackAnimationTick() - context.partialTick(),
			0.0f, duration);
		float progress = 1.0f - remainingTicks / duration;
		addArticulatedAttackPose(rotations, context.attackArm(), context.attackStyle(),
			context.attackArmHasElbow(), progress);
	}

	private static void addArticulatedAttackPose(EnumMap<Bone, Rotation> rotations,
		Arm arm, AttackStyle style, boolean attackArmHasElbow, float progress) {
		SlimeBionicAttackAnimations.AttackPose attack = attackPose(progress, style,
			attackArmHasElbow);
		Rotation body = attack.body();
		Rotation attackingShoulder = attack.attackingShoulder();
		Rotation attackingElbow = attack.attackingElbow();
		Rotation oppositeShoulder = attack.oppositeShoulder();
		Rotation oppositeElbow = attack.oppositeElbow();
		Bone attackingShoulderBone = Bone.RIGHT_SHOULDER;
		Bone attackingElbowBone = Bone.RIGHT_ELBOW;
		Bone oppositeShoulderBone = Bone.LEFT_SHOULDER;
		Bone oppositeElbowBone = Bone.LEFT_ELBOW;
		if (arm == Arm.LEFT) {
			body = body.mirrorLeft();
			attackingShoulder = attackingShoulder.mirrorLeft();
			attackingElbow = attackingElbow.mirrorLeft();
			oppositeShoulder = oppositeShoulder.mirrorLeft();
			oppositeElbow = oppositeElbow.mirrorLeft();
			attackingShoulderBone = Bone.LEFT_SHOULDER;
			attackingElbowBone = Bone.LEFT_ELBOW;
			oppositeShoulderBone = Bone.RIGHT_SHOULDER;
			oppositeElbowBone = Bone.RIGHT_ELBOW;
		}
		rotations.merge(Bone.BODY, body, Rotation::plus);
		rotations.merge(attackingShoulderBone, attackingShoulder, Rotation::plus);
		rotations.merge(attackingElbowBone, attackingElbow, Rotation::plus);
		// A body without the opposite elbow still consumes its shoulder channel, making the
		// complete rigid arm follow the authored upper-arm pose instead of remaining static.
		rotations.merge(oppositeShoulderBone, oppositeShoulder, Rotation::plus);
		rotations.merge(oppositeElbowBone, oppositeElbow, Rotation::plus);
	}

	private static SlimeBionicAttackAnimations.AttackPose attackPose(float progress,
		AttackStyle style, boolean attackArmHasElbow) {
		if (!attackArmHasElbow)
			return SlimeBionicAttackAnimations.rigidArmSwing(progress);
		return style == AttackStyle.WEAPON
			? SlimeBionicAttackAnimations.weaponSwing(progress)
			: SlimeBionicAttackAnimations.articulatedEmptyHandSwing(progress);
	}

	public enum Bone {
		BODY,
		HEAD,
		RIGHT_SHOULDER,
		LEFT_SHOULDER,
		RIGHT_ELBOW,
		LEFT_ELBOW
	}

	/** Which installed articulated arm performs the current one-handed attack. */
	public enum Arm {
		NONE,
		RIGHT,
		LEFT
	}

	public enum AttackStyle {
		EMPTY_HAND,
		WEAPON
	}

	/** Geometry-selected walking style. Each installed hip owns one independent value. */
	public enum LegStyle {
		HUMANOID,
		SPIDER
	}

	/** All time-varying inputs needed to sample one pose; no assembly or renderer state leaks in. */
	public record Context(LivingEntity entity, float limbSwing, float limbSwingAmount,
		float walkWeight, float vanillaLimbSwing, float vanillaLimbSwingAmount, float ageInTicks,
		float netHeadYaw, float headPitch, float attackTime, boolean riding, float swimAmount,
		int attackAnimationTick, int attackAnimationDuration, float partialTick, float bodyYaw,
		float attackRangeCenterYaw, float attackRangeCenterPitch, float attackReferencePitch,
		Arm attackArm, int attackArmSlot,
		boolean attackArmHasElbow, AttackStyle attackStyle) {
		public Context {
			attackArm = attackArm == null ? Arm.NONE : attackArm;
			attackArmSlot = Math.max(0, attackArmSlot);
			attackStyle = attackStyle == null ? AttackStyle.EMPTY_HAND : attackStyle;
		}

		/** Axolotl-style water activity: translation or turning distinguishes swimming from hovering. */
		public float swimMotion() {
			double distance = Mth.length(entity.getX() - entity.xo, entity.getY() - entity.yo,
				entity.getZ() - entity.zo);
			float turning = Math.abs(Mth.wrapDegrees(entity.getYRot() - entity.yRotO))
				+ Math.abs(entity.getXRot() - entity.xRotO);
			return Mth.clamp(Math.max((float) distance * 8.0f, turning / 10.0f), 0.0f, 1.0f);
		}
	}

	/** Euler rotation in the same Z-Y-X order used by vanilla model parts. */
	public record Rotation(float x, float y, float z) {
		public static final Rotation IDENTITY = new Rotation(0.0f, 0.0f, 0.0f);

		private static Rotation x(float radians) {
			return new Rotation(radians, 0.0f, 0.0f);
		}

		private static Rotation z(float radians) {
			return new Rotation(0.0f, 0.0f, radians);
		}

		static Rotation degrees(float x, float y, float z) {
			return new Rotation(x * Mth.DEG_TO_RAD, y * Mth.DEG_TO_RAD, z * Mth.DEG_TO_RAD);
		}

		private Rotation plus(Rotation other) {
			return new Rotation(x + other.x, y + other.y, z + other.z);
		}

		private Rotation minus(Rotation other) {
			return new Rotation(x - other.x, y - other.y, z - other.z);
		}

		public Rotation scale(float weight) {
			return new Rotation(x * weight, y * weight, z * weight);
		}

		/** Mirrors a right-arm rotation across the body's sagittal plane. */
		Rotation mirrorLeft() {
			return new Rotation(x, -y, -z);
		}
	}

	/** One frame's bone rotations. The sampler builds the map for this pose alone and hands it over. */
	public record Pose(Map<Bone, Rotation> rotations) {
		public Rotation rotation(@Nullable Bone bone) {
			return bone == null ? Rotation.IDENTITY : rotations.getOrDefault(bone, Rotation.IDENTITY);
		}
	}
}
