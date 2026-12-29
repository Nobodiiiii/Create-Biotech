package com.nobodiiiii.createbiotech.content.prosthetic;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

/** The drive chosen on the physical joint. Sharing an anatomical name never installs a surgical joint. */
public enum ProstheticRole {
	ATTACH(null),
	NECK(SurgicalLimbType.NECK),
	SHOULDER(SurgicalLimbType.SHOULDER),
	HIP(SurgicalLimbType.HIP),
	ELBOW(SurgicalLimbType.ELBOW),
	KNEE(SurgicalLimbType.KNEE);

	public static final int ALL = (1 << values().length) - 1;
	private final @Nullable SurgicalLimbType type;

	ProstheticRole(@Nullable SurgicalLimbType type) {
		this.type = type;
	}

	public String id() {
		return type == null ? "attach" : type.id();
	}

	public @Nullable SurgicalLimbType type() {
		return type;
	}

	public int bit() {
		return 1 << ordinal();
	}

	public static ProstheticRole byId(String id) {
		return of(SurgicalLimbType.byId(id));
	}

	public static ProstheticRole of(@Nullable SurgicalLimbType type) {
		return type == null ? ATTACH : switch (type) {
			case NECK -> NECK;
			case SHOULDER -> SHOULDER;
			case HIP -> HIP;
			case ELBOW -> ELBOW;
			case KNEE -> KNEE;
		};
	}
}
