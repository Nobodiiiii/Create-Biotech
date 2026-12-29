package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.ProstheticPlacement;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly.CombinationMember;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;

import net.minecraft.server.level.ServerLevel;

/** Physical ownership follows glue from tissue outwards. Neither source order nor the
 * currently loaded subset of machines may turn a sibling into a replacement parent. */
public final class ProstheticTree {
	private ProstheticTree() {}

	public record Node(int source, int parentSource, CombinationMember carrier) {}

	public static List<Node> build(SurgicalAssembly assembly) {
		var sockets = new HashMap<Integer, List<CombinationMember>>();
		for (int i = 0; i < assembly.sources().size(); i++)
			if (assembly.sources().get(i).profile().isProsthetic()) sockets.put(i, new ArrayList<>());
		for (var joint : assembly.joints()) {
			connect(sockets, joint.firstSource(), joint.secondSource(), joint.secondCube());
			connect(sockets, joint.secondSource(), joint.firstSource(), joint.firstCube());
		}
		for (var group : assembly.combinations()) {
			var first = group.members().stream().filter(m -> !sockets.containsKey(m.source()))
				.findFirst().orElse(group.members().getFirst());
			for (var member : group.members()) {
				if (member.equals(first)) continue;
				connect(sockets, member.source(), first.source(), first.cube());
				connect(sockets, first.source(), member.source(), member.cube());
			}
		}
		// Breadth first from all tissue anchors. Cycles are broken deterministically
		// by the shortest path to tissue, then by stable source and cube ids.
		var pending = new ArrayDeque<Node>();
		var seen = new java.util.HashSet<Integer>();
		var order = java.util.Comparator.comparingInt(CombinationMember::source)
			.thenComparingInt(CombinationMember::cube);
		for (int i = 0; i < assembly.sources().size(); i++) {
			var neighbors = sockets.get(i);
			if (neighbors == null) continue;
			neighbors.sort(order);
			for (var key : neighbors) {
				if (sockets.containsKey(key.source())) continue;
				pending.add(new Node(i, -1, key));
				seen.add(i);
				break;
			}
		}
		var result = new ArrayList<Node>();
		while (!pending.isEmpty()) {
			var parent = pending.remove();
			result.add(parent);
			for (var key : sockets.get(parent.source()))
				if (sockets.containsKey(key.source()) && seen.add(key.source()))
					pending.add(new Node(key.source(), parent.source(), parent.carrier()));
		}
		return List.copyOf(result);
	}

	private static void connect(Map<Integer, List<CombinationMember>> sockets, int from, int to, int cube) {
		var links = sockets.get(from);
		if (links != null) links.add(new CombinationMember(to, cube));
	}

	public static int allowed(@Nullable SurgicalLimbType parent) {
		if (parent == null) return ProstheticRole.ALL;
		return ProstheticRole.ATTACH.bit() | switch (parent) {
			case SHOULDER -> ProstheticRole.ELBOW.bit();
			case HIP -> ProstheticRole.KNEE.bit();
			default -> 0;
		};
	}

	public static ProstheticRole effective(ProstheticRole selected, int mask) {
		return (mask & selected.bit()) != 0 ? selected : ProstheticRole.ATTACH;
	}

	/** The editor and server-side save re-read the authoritative parent chain. Inactive
	 * attachments pass through their carrier's restrictions, never resetting to torso. */
	static int choices(ServerLevel level, UUID donor, @Nullable UUID hostId) {
		var assembly = hostId == null ? ProstheticPlacement.tableAssembly(level, donor)
			: level.getEntity(hostId) instanceof SlimeBionicEntity host ? host.getAssembly() : null;
		if (assembly == null) return hostId == null ? ProstheticRole.ALL : ProstheticRole.ATTACH.bit();
		var children = new HashMap<Integer, Integer>();
		for (var node : build(assembly)) {
			var carrier = node.carrier();
			var owner = assembly.limbOf(carrier.source(), carrier.cube());
			int mask = node.parentSource() < 0 ? allowed(owner == null ? null : owner.type())
				: children.get(node.parentSource());
			var id = assembly.sources().get(node.source()).donorId();
			var parent = ProstheticLinks.lookup(level, id);
			if (donor.equals(id)) {
				if (parent != null) parent.configuredRole(assembly, node.source());
				return mask;
			}
			if (parent == null) {
				children.put(node.source(), ProstheticRole.ATTACH.bit());
				continue;
			}
			var role = effective(parent.configuredRole(assembly, node.source()), mask);
			children.put(node.source(), role == ProstheticRole.ATTACH ? mask : allowed(role.type()));
		}
		return hostId == null ? ProstheticRole.ALL : ProstheticRole.ATTACH.bit();
	}
}
