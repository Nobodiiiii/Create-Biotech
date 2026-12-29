package com.nobodiiiii.createbiotech.content.prosthetic;

import org.joml.Vector3dc;

import net.minecraft.world.phys.Vec3;

/** A single velocity correction for all of a host's external contacts, in blocks per game tick. */
public final class ProstheticReaction {
	private double x, y, z, compression;
	private boolean supported;

	public void clear() {
		x = y = z = compression = 0;
		supported = false;
	}

	void add(Vector3dc collisionVelocity, double bodyMass, double size, boolean ground, double padError) {
		// The solver treats the animated socket as an infinitely heavy driver. Share the
		// resulting change of momentum with a finite host, retaining tangential friction.
		double hostMass = Math.max(1, size * size * size);
		double share = bodyMass / (bodyMass + hostMass) / 20;
		x += collisionVelocity.x() * share;
		y += collisionVelocity.y() * share;
		z += collisionVelocity.z() * share;
		if (ground && collisionVelocity.y() > 0.015) {
			supported = true;
			compression = Math.max(compression, padError);
		}
	}

	public boolean supported() { return supported; }

	public Vec3 impulse() {
		// Bound the combined effect even if many machines stall at once.
		double scale = 0.14 / Math.max(0.14, Math.hypot(x, z));
		if (x * x + z * z + y * y < 1e-8) return Vec3.ZERO;
		return new Vec3(x * scale, Math.clamp(y, -0.14, 0.14), z * scale);
	}

	public double lift() { return Math.min(0.12, compression * 0.55); }

	public Vec3 velocityChange(Vec3 motion) {
		return limitLift(impulse(), motion, supported, lift());
	}

	/** Arrest descent and relieve compression without turning sustained ground pressure into a jump. */
	public static Vec3 limitLift(Vec3 impulse, Vec3 motion, boolean supported, double lift) {
		if (!supported || impulse.y <= 0) return impulse;
		return new Vec3(impulse.x, Math.min(impulse.y, Math.max(0, lift - motion.y)), impulse.z);
	}
}
