package com.nobodiiiii.createbiotech.content.prosthetic;

import net.minecraft.network.FriendlyByteBuf;

/** The latest measured pose and support state. Angles are in degrees, slip in blocks/s. */
public record JointTelemetry(double pitch, double yaw, double roll, double load,
	boolean grounded, double slip, double tiltPitch, double tiltRoll, boolean fallen) {
	public static final JointTelemetry EMPTY = new JointTelemetry(0, 0, 0, 0, false, 0, 0, 0, false);

	public JointTelemetry {
		pitch = finite(pitch);
		yaw = finite(yaw);
		roll = finite(roll);
		load = Math.max(0, finite(load));
		slip = Math.max(0, finite(slip));
		tiltPitch = finite(tiltPitch);
		tiltRoll = finite(tiltRoll);
	}

	private static double finite(double value) {
		return Double.isFinite(value) ? value : 0;
	}

	void write(FriendlyByteBuf out) {
		out.writeFloat((float) pitch).writeFloat((float) yaw).writeFloat((float) roll);
		out.writeFloat((float) load).writeBoolean(grounded).writeFloat((float) slip);
		out.writeFloat((float) tiltPitch).writeFloat((float) tiltRoll).writeBoolean(fallen);
	}

	static JointTelemetry read(FriendlyByteBuf in) {
		return new JointTelemetry(in.readFloat(), in.readFloat(), in.readFloat(), in.readFloat(),
			in.readBoolean(), in.readFloat(), in.readFloat(), in.readFloat(), in.readBoolean());
	}
}
