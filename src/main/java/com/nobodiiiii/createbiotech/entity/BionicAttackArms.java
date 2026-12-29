package com.nobodiiiii.createbiotech.entity;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticMounts.Mount;
import com.nobodiiiii.createbiotech.content.prosthetic.SkeletonPlan;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.ArmAttackGeometry;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCombatCalibration;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;

/** Runtime combat channels. The surgical arm list and its original slot budget stay immutable. */
final class BionicAttackArms {
	static final int NATIVE_SLOTS = SurgicalLimbType.SHOULDER.maxPerBody();
	static final int MAX_SLOTS = NATIVE_SLOTS + SurgicalAssembly.MAX_SOURCES;
	record Channel(boolean left, int slot, ArmAttackGeometry arm) {}

	@Nullable private final SurgicalAssembly assembly;
	@Nullable private final SkeletonPlan plan;
	private final Map<UUID, Mount> mounts;
	private final Map<Integer, Channel> physical;
	final List<Channel> channels;
	final int slotCount;

	BionicAttackArms(SlimeBionicEntity host, @Nullable SurgicalAssembly assembly, @Nullable SkeletonPlan plan,
		@Nullable BionicAttackArms previous) {
		this.assembly = assembly;
		this.plan = plan;
		mounts = host.prostheticSnapshot();
		var result = new ArrayList<Channel>();
		int slots = NATIVE_SLOTS;
		if (assembly != null && assembly.attackGeometry() != null) {
			// Old saves can still contain a baked arm for a now-inactive direct socket joint.
			boolean legacy = assembly.limbs().stream().anyMatch(limb -> limb.type() == SurgicalLimbType.SHOULDER
				&& (assembly.sources().get(limb.childSource()).profile().isProsthetic()
					|| assembly.sources().get(limb.parentSource()).profile().isProsthetic()));
			addNative(result, assembly, false, legacy);
			addNative(result, assembly, true, legacy);
		}
		if (plan == null || mounts.isEmpty()) {
			physical = Map.of();
		} else {
			physical = new HashMap<>();
			var elbows = new HashMap<Integer, Mount>();
			for (var mount : mounts.values())
				if (mount.powered() && mount.type() == SurgicalLimbType.ELBOW && mount.parentSource() >= 0)
					elbows.put(mount.parentSource(), mount);
			for (var socket : plan.sockets()) {
				var mount = mounts.get(socket.donor());
				if (mount == null || mount.source() != socket.source() || !mount.powered()
					|| mount.type() != SurgicalLimbType.SHOULDER) continue;
				var elbow = elbows.get(socket.source());
				// Preserve a pending swing across changes to unrelated limbs. Losing this
				// particular shoulder or changing its chain invalidates its old geometry.
				var old = previous == null || previous.assembly != assembly ? null : previous.physical.get(socket.source());
				Channel channel = old != null && mount.equals(previous.mounts.get(socket.donor()))
					&& old.arm().hasElbow() == (elbow != null)
					&& (elbow == null || elbow.equals(previous.mounts.get(elbow.donor())))
					? old : shoulder(socket, mount, plan.bodies().getFirst().bounds().getCenter().x, elbow);
				physical.put(socket.source(), channel);
				result.add(channel);
				slots = Math.max(slots, channel.slot() + 1);
			}
		}
		channels = List.copyOf(result);
		slotCount = slots;
	}

	boolean current(SlimeBionicEntity host, @Nullable SurgicalAssembly body, @Nullable SkeletonPlan layout) {
		return assembly == body && plan == layout && mounts == host.prostheticSnapshot();
	}

	private static void addNative(List<Channel> result, SurgicalAssembly body, boolean left, boolean legacy) {
		var geometry = body.attackGeometry();
		int slot = 0;
		for (var arm : left ? geometry.left() : geometry.right()) {
			if (legacy && arm.sourceId() >= 0 && body.mountOf(arm.sourceId(), arm.cubeId()) != SurgicalLimbType.SHOULDER)
				continue;
			result.add(new Channel(left, slot++, arm));
		}
	}

	/** Use the installed shaft for the attack sector and preview, never the tiny
	 * surgical connector. Only a swept machine collider can land a physical strike. */
	private static Channel shoulder(SkeletonPlan.Socket socket, Mount shoulder, double centerX, @Nullable Mount elbow) {
		var origin = socket.contact();
		var direction = shoulder.direction();
		if (direction.lengthSqr() < 1.0e-8) direction = origin.subtract(socket.center());
		float length = (float) Math.clamp(direction.length() + (elbow == null ? 0 : elbow.direction().length()), 0.25, 8);
		float radius = (float) SurgicalCombatCalibration.ZOMBIE_ARM_THICKNESS / 2;
		var arm = new ArmAttackGeometry(origin, length, (float) origin.y - length,
			(float) origin.y + length, radius, (float) SurgicalCombatCalibration.ZOMBIE_ARM_VOLUME,
			direction, elbow != null, socket.source(), 0);
		return new Channel(socket.center().x > centerX, SlimeBionicEntity.physicalArmSlot(socket.source()), arm);
	}

	/** A mechanical elbow under a tissue shoulder shares its native arm and contact clock. */
	boolean hasElbow(ArmAttackGeometry arm) {
		if (assembly == null || arm.sourceId() < 0 || arm.sourceId() >= assembly.sources().size()) return arm.hasElbow();
		var channel = physical.get(arm.sourceId());
		if (channel != null && channel.arm() == arm) return arm.hasElbow();
		// A baked elbow that directly drove an old socket must now be confirmed by its live mount.
		if (arm.hasElbow() && !assembly.sources().get(arm.sourceId()).profile().isProsthetic()) return true;
		if (mounts.isEmpty()) return false;
		var owner = assembly.primaryLimbOf(arm.sourceId(), arm.cubeId());
		if (owner == null || owner.type() != SurgicalLimbType.SHOULDER) return false;
		for (var child : mounts.values())
			if (child.powered() && child.parentSource() < 0 && child.type() == SurgicalLimbType.ELBOW
				&& owner.equals(assembly.primaryLimbOf(child.source(), 0))) return true;
		return false;
	}

	@Nullable Channel physical(int source) { return physical.get(source); }

	/** A missing slot must never fall back to another arm or wrap to the opposite side. */
	@Nullable ArmAttackGeometry exact(boolean left, int slot) {
		if (slot >= NATIVE_SLOTS) {
			var channel = physical.get(slot - NATIVE_SLOTS);
			return channel != null && left == channel.left() ? channel.arm() : null;
		}
		for (var channel : channels)
			if (channel.left() == left && channel.slot() == slot) return channel.arm();
		return null;
	}
}
