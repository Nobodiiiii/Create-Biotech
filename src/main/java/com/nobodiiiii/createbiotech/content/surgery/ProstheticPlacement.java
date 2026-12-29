package com.nobodiiiii.createbiotech.content.surgery;

import java.lang.ref.WeakReference;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.entity.trait.BionicAnatomySnapshot;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-measured connector. Its donor id is the only reference to the dimension's physical binding. */
public final class ProstheticPlacement {
	public static final float SIZE = 6 / 16f;
	private static final Map<ServerLevel, Map<UUID, TableSocket>> TABLES = new WeakHashMap<>();
	private record TableSocket(WeakReference<SurgicalTableBlockEntity> table, int subjectId) {}

	private ProstheticPlacement() {}

	static void track(SurgicalTableBlockEntity table, SurgicalSubject subject) {
		if (subject.profile().isProsthetic() && table.getLevel() instanceof ServerLevel level)
			TABLES.computeIfAbsent(level, ignored -> new HashMap<>())
				.put(subject.donorId(), new TableSocket(new WeakReference<>(table), subject.id()));
	}

	static void untrack(SurgicalTableBlockEntity table, SurgicalSubject subject) {
		if (!subject.profile().isProsthetic() || !(table.getLevel() instanceof ServerLevel level)) return;
		var sockets = TABLES.get(level);
		if (sockets == null) return;
		var entry = sockets.get(subject.donorId());
		if (entry != null && entry.table().get() == table && entry.subjectId() == subject.id())
			sockets.remove(subject.donorId());
	}

	/** Resolve the current connected component on demand, without packing it or loading chunks. */
	@Nullable
	public static SurgicalAssembly tableAssembly(ServerLevel level, UUID donor) {
		var sockets = TABLES.get(level);
		var entry = sockets == null ? null : sockets.get(donor);
		if (entry == null) return null;
		var table = entry.table().get();
		if (table == null || table.isRemoved() || table.getLevel() != level
			|| SubLevelCompat.getLoadedBlockEntity(level, table.getBlockPos()) != table) return null;
		var subject = table.getSubject(entry.subjectId());
		if (subject == null || !subject.profile().isProsthetic() || !donor.equals(subject.donorId()))
			return null;
		return table.previewPackedAssembly(subject.id(), 0, subject.cubeCount(), subject.seams());
	}

	public static boolean place(ServerLevel level, BlockPos pos, Vec3 hit, UUID id) {
		var plane = SurgicalTablePlane.scan(level, pos);
		var table = SurgicalTableBlockEntity.controller(level, plane);
		if (table == null || table.getSubjects().size() >= SurgicalTableBlockEntity.MAX_SUBJECTS)
			return false;
		var occupied = table.occupiedForValidation(plane, -1);
		if (occupied == null) return false;

		// Snap to the nearest free grid point on the clicked tile. Never move a different subject.
		double best = Double.POSITIVE_INFINITY;
		SurgicalTableLayout.Footprint selected = null;
		int steps = SurgicalTableLayout.SUBDIVISIONS;
		for (int i = 0; i < steps; i++) {
			for (int j = 0; j < steps; j++) {
				int gx = pos.getX() * steps + i, gz = pos.getZ() * steps + j;
				double x = SurgicalTableLayout.gridCenter(gx), z = SurgicalTableLayout.gridCenter(gz);
				double distance = Math.hypot(x - hit.x, z - hit.z);
				if (distance >= best) continue;
				var bounds = new SurgicalTableLayout.Footprint(-1, x - SIZE / 2, z - SIZE / 2,
					x + SIZE / 2, z + SIZE / 2, gx, gz);
				var layout = new SurgicalTableLayout.Proposal(List.of(), List.of(bounds));
				if (!SurgicalTableLayout.validatePlacement(plane, x - plane.source().getX(), z - plane.source().getZ(),
					layout, occupied)) continue;
				selected = bounds;
				best = distance;
			}
		}
		if (selected == null) return false;

		var part = new SurgicalTableLayout.Footprint(0, selected.minX(), selected.minZ(), selected.maxX(),
			selected.maxZ(), SurgicalTableLayout.UNSNAPPED, SurgicalTableLayout.UNSNAPPED);
		var anatomy = BionicAnatomySnapshot.ofParts(Map.of(0, Set.of("prosthetic_joint")), 1)
			.withVolumes(new float[]{ SIZE * SIZE * SIZE });
		BitSet present = new BitSet(1);
		present.set(0);
		table.addSubject(new SurgicalSubject(table.allocateSubjectId(), UUID.randomUUID(), id, anatomy,
			MimicProfile.prosthetic(), Direction.NORTH, new SurgicalLayPose(SurgicalLayPose.RotationAxis.NONE, 0,
				new Vec3(0, SurgicalTablePlane.SURFACE_HEIGHT + SurgicalWrenchRotation.TABLE_CLEARANCE, 0)), 1, present, List.of(),
			new BitSet(), List.of(), SurgicalTableLayout.gridCenter(selected.gridX()) - plane.source().getX(),
			SurgicalTableLayout.gridCenter(selected.gridZ()) - plane.source().getZ(), Map.of(), Map.of(),
			List.of(part), List.of(), List.of(), List.of()));
		table.clientRenderBounds = null;
		table.setChangedAndSync();
		return true;
	}
}
