package com.nobodiiiii.createbiotech.content.prosthetic;

import net.minecraft.network.FriendlyByteBuf;

/** One joint's latest solved state. Angles in degrees, rates in degrees/s, forces in N.
 * Contact slip and center speed are in blocks/s, center offsets are in the host's horizontal frame. */
public record JointTelemetry(double pitch, double yaw, double roll,
	double pitchRate, double yawRate, double rollRate, double load, double force,
	boolean grounded, double pressure, double slip, double tiltPitch, double tiltRoll, double speed,
	double centerX, double centerZ, boolean fallen) {

	public static final JointTelemetry EMPTY = new JointTelemetry(0, 0, 0, 0, 0, 0, 0, 0,
		false, 0, 0, 0, 0, 0, 0, 0, false);

	public JointTelemetry {
		pitch = finite(pitch);
		yaw = finite(yaw);
		roll = finite(roll);
		pitchRate = finite(pitchRate);
		yawRate = finite(yawRate);
		rollRate = finite(rollRate);
		load = Math.max(0, finite(load));
		force = Math.max(0, finite(force));
		pressure = Math.max(0, finite(pressure));
		slip = Math.max(0, finite(slip));
		tiltPitch = finite(tiltPitch);
		tiltRoll = finite(tiltRoll);
		speed = Math.max(0, finite(speed));
		centerX = finite(centerX);
		centerZ = finite(centerZ);
	}

	private static double finite(double value) {
		return Double.isFinite(value) ? value : 0;
	}

	void write(FriendlyByteBuf out) {
		out.writeFloat((float) pitch).writeFloat((float) yaw).writeFloat((float) roll);
		out.writeFloat((float) pitchRate).writeFloat((float) yawRate).writeFloat((float) rollRate);
		out.writeFloat((float) load).writeFloat((float) force).writeBoolean(grounded);
		out.writeFloat((float) pressure).writeFloat((float) slip);
		out.writeFloat((float) tiltPitch).writeFloat((float) tiltRoll).writeFloat((float) speed);
		out.writeFloat((float) centerX).writeFloat((float) centerZ).writeBoolean(fallen);
	}

	static JointTelemetry read(FriendlyByteBuf in) {
		return new JointTelemetry(in.readFloat(), in.readFloat(), in.readFloat(),
			in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readBoolean(),
			in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
			in.readFloat(), in.readFloat(), in.readBoolean());
	}
}
