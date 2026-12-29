package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalCubeRotation;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Immutable rest geometry shared by a creature's native animator and physics backend.
 * All points are in the same upright, zero-yaw frame as the assembly's carrier cubes.
 * A plan contains no world references. Live block entities occur only in a bound Link.
 */
public record SkeletonPlan(List<Body> bodies, List<Socket> sockets) {
	public static final int MAX_BODIES = 48;

	public SkeletonPlan {
		bodies = List.copyOf(bodies);
		sockets = List.copyOf(sockets);
		if (bodies.isEmpty() || bodies.size() + sockets.size() > MAX_BODIES)
			throw new IllegalArgumentException("Invalid skeleton body count");
		for (int i = 0; i < bodies.size(); i++) {
			Body body = bodies.get(i);
			if (body.id != i || body.parent >= i || body.parent < (i == 0 ? -1 : 0))
				throw new IllegalArgumentException("Skeleton bodies must follow their parent");
		}
		for (Socket socket : sockets)
			if (socket.parent < 0 || socket.parent >= bodies.size())
				throw new IllegalArgumentException("Missing socket parent");
	}

	/** Body zero is the torso. Limb indices refer to the native rig, with -1 for the torso.
	 * The hinge frame maps positive X to positive flexion for an elbow or knee. */
	public record Body(int id, int parent, int limbIndex, @Nullable SurgicalLimbType type, Vec3 pivot,
		AABB bounds, double mass, List<CombinationMember> members, SurgicalCubeRotation hingeFrame) {
		public Body {
			members = List.copyOf(members);
			if (!Double.isFinite(mass) || mass <= 0)
				throw new IllegalArgumentException("Invalid skeleton body mass");
		}
	}

	/** Every socket has a dedicated pose index after the native limbs. parent is its
	 * organic carrier. A non-negative parentSource requires that exact machine too. */
	public record Socket(int source, UUID donor, int parent, int limbIndex, int parentSource,
		Vec3 center, Vec3 contact, SurgicalCubeRotation basis) {}

	/** Live physical edges are parent-first. tip is the distal point in absolute plot coordinates. */
	public record Link(Socket socket, ProstheticJointBlockEntity joint, UUID jointId, SurgicalCubeRotation rest,
		@Nullable Link parent, ProstheticRole role, Vec3 tip, SurgicalCubeRotation hingeFrame) {
		public Vec3 direction() {
			return rest.rotate(tip.subtract(joint.localAnchor()));
		}

		public boolean bound() {
			return !joint.isRemoved() && jointId.equals(joint.knownJointId()) && socket.donor().equals(joint.bindingId());
		}

		public boolean matches(SlimeBionicEntity host) {
			return bound() && host.level() == joint.getLevel() && host.getUUID().equals(joint.hostId());
		}
	}

	/** Both motor types express rest-relative angular deltas in the parent body's axes.
	 * Stance is the desired fraction of support, with zero for a recovering foot or a non-leg. */
	public record Motor(int body, SurgicalCubeRotation rotation, double stance) {}
	public record Target(Link link, SurgicalCubeRotation rotation, JointProgram.Output output, double stance) {
		public double power() { return output.power(); }
	}

	/** Build once alongside the cached rendering or hit-part rig. Includes connector cubes. */
	public Map<CombinationMember, Integer> limbIndices() {
		Map<CombinationMember, Integer> indices = new HashMap<>();
		for (Body body : bodies)
			for (var member : body.members)
				indices.put(member, body.limbIndex);
		for (Socket socket : sockets)
			indices.put(new CombinationMember(socket.source, 0), socket.limbIndex);
		return Map.copyOf(indices);
	}
}
