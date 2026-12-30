package com.nobodiiiii.createbiotech.content.slimemimic;

import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;

import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;

/** Snapshot the killing blow before waiting for the client's posed cubes. Speeds are blocks/tick. */
record SlimeMimicDeathImpulse(Vec3 origin, Vec3 drift, double scatter, double lift, float spin) {
	static SlimeMimicDeathImpulse capture(LivingEntity victim, DamageSource damage) {
		Vec3 center = victim.getBoundingBox().getCenter();
		Vec3 source = damage.getSourcePosition();
		// Ordinary knockback is already in the victim's motion. Bound its contribution on fast mounts.
		Vec3 motion = victim.getDeltaMovement();
		Vec3 drift = horizontal(motion).scale(Math.min(0.055, motion.horizontalDistance() * 0.09));
		if (damage.is(DamageTypeTags.IS_EXPLOSION))
			return new SlimeMimicDeathImpulse(source == null ? center : source, drift, 0.225, 0.245, 0.38f);
		if (damage.is(DamageTypeTags.IS_FALL))
			return new SlimeMimicDeathImpulse(center, drift, 0.145, 0.055, 0.21f);

		if (source == null && damage.getEntity() != null)
			source = damage.getEntity().position();
		if (source != null) {
			Vec3 direction = damage.is(DamageTypeTags.IS_PROJECTILE) && damage.getDirectEntity() != null
				? damage.getDirectEntity().getDeltaMovement() : center.subtract(source);
			drift = drift.add(horizontal(direction).scale(0.044));
			return new SlimeMimicDeathImpulse(center, drift, 0.04,
				0.10 + Mth.clamp(motion.y * 0.09, -0.035, 0.035), 0.23f);
		}
		return new SlimeMimicDeathImpulse(center, drift, 0.034, 0.035, 0.105f);
	}

	void launch(SlimeMimicCubeEntity fragment, Vec3 center) {
		var random = fragment.getRandom();
		double weight = Mth.clamp(Math.cbrt(fragment.volume()), 0.0, 1.0);
		double response = (1.15 - 0.5 * weight) * (0.85 + random.nextFloat() * 0.3);
		// Separate stacked parts without losing the direction of the blast.
		float angle = random.nextFloat() * Mth.TWO_PI;
		Vec3 radial = horizontal(center.subtract(origin));
		Vec3 jitter = new Vec3(Mth.cos(angle), 0, Mth.sin(angle));
		Vec3 outward = radial.lengthSqr() == 0 ? jitter : radial.add(jitter.scale(0.36)).normalize();
		Vec3 velocity = drift.add(outward.scale(response * scatter)).add(0, lift * response, 0);
		fragment.launch(velocity, (float) (spin * response * (0.8 + random.nextFloat() * 0.4)));
	}

	private static Vec3 horizontal(Vec3 vector) {
		return new Vec3(vector.x, 0, vector.z).normalize();
	}
}
