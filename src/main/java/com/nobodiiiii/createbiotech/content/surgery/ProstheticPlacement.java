package com.nobodiiiii.createbiotech.content.surgery;

import java.util.BitSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.entity.trait.BionicAnatomySnapshot;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/** Server-measured connector. Its donor id is the only reference to the dimension's physical binding. */
public final class ProstheticPlacement {
	public static final float SIZE = 6 / 16f;

	private ProstheticPlacement() {}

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
