package com.nobodiiiii.createbiotech.entity;

import org.joml.Matrix3f;
import org.joml.Quaternionf;
import org.joml.Vector3f;

import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

/** Shared by the animated fragment and the server's one-time choice of slime heading. */
final class SlimeMimicCubeRotation {
	private final Quaternionf start;
	private final Vector3f axis;
	private final float spin;

	SlimeMimicCubeRotation(SlimeMimicCubeEntity.CubeFrame frame, int seed, float spin) {
		this.spin = spin;
		float angle = (seed & 65535) * (Mth.TWO_PI / 65536);
		axis = new Vector3f(Mth.cos(angle), (seed >> 16) / 65536f, Mth.sin(angle)).normalize();
		Vec3 a = frame.a().lengthSqr() > 1.0e-8 ? frame.a().normalize() : new Vec3(1, 0, 0);
		Vec3 b = frame.b().subtract(a.scale(frame.b().dot(a)));
		if (b.lengthSqr() < 1.0e-8) {
			Vec3 reference = Math.abs(a.y) < 0.9 ? new Vec3(0, 1, 0) : new Vec3(1, 0, 0);
			b = reference.subtract(a.scale(reference.dot(a)));
		}
		b = b.normalize();
		start = new Matrix3f(a.toVector3f(), b.toVector3f(), a.cross(b).toVector3f())
			.getNormalizedRotation(new Quaternionf()).normalize();
	}

	Quaternionf sample(float flight, int bounce, Quaternionf result) {
		float after = bounce < 0 ? 0 : Math.max(0, flight - bounce);
		float spinTime = flight - after + 0.48f * after / (1 + 0.12f * after);
		return result.rotationAxis(spin * spinTime, axis).mul(start);
	}

	/** Tip the nearest face onto the floor with the shortest rotation, leaving yaw unconstrained. */
	static Quaternionf restOnFace(Quaternionf rotation) {
		Vector3f up = rotation.transformInverse(new Vector3f(0, 1, 0));
		float x = Math.abs(up.x), y = Math.abs(up.y), z = Math.abs(up.z);
		Vector3f face = new Vector3f();
		if (x >= y && x >= z)
			face.x = Math.signum(up.x);
		else if (y >= z)
			face.y = Math.signum(up.y);
		else
			face.z = Math.signum(up.z);
		return new Quaternionf(rotation).rotateTo(face, up).normalize();
	}

	static float yaw(Quaternionf resting) {
		// Minecraft yaw zero faces +Z. If that face landed vertically, use the horizontal X edge.
		Vector3f forward = resting.transformPositiveZ(new Vector3f());
		if (Math.abs(forward.y) < 0.5f)
			return (float) Math.toDegrees(Math.atan2(-forward.x, forward.z));
		Vector3f right = resting.transformPositiveX(forward);
		return (float) Math.toDegrees(Math.atan2(right.z, right.x));
	}

	float spawnYaw(int landing, int bounce) {
		float degrees = yaw(restOnFace(sample(landing, bounce, new Quaternionf())));
		// Both movement and spawn packets carry a byte angle. Choose the same nearest step once.
		return Math.round(degrees * (256f / 360f)) * (360f / 256f);
	}
}
