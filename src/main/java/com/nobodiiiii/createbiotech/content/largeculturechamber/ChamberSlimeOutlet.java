package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.beltsurface.BeltFunnelStateExtensions;
import com.nobodiiiii.createbiotech.content.beltsurface.BeltSurface;
import com.nobodiiiii.createbiotech.content.beltsurface.BeltSurfaceResolver;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltHelper;
import com.nobodiiiii.createbiotech.content.processing.basin.CapturedSmallSlimeItem;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.simibubi.create.content.kinetics.belt.BeltHelper;
import com.simibubi.create.content.logistics.funnel.AbstractFunnelBlock;
import com.simibubi.create.content.logistics.funnel.BeltFunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlock;
import com.simibubi.create.content.logistics.funnel.FunnelBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** Only the four box outputs can discharge slimes. The front is reserved for Greenprints. */
record ChamberSlimeOutlet(FunnelBlockEntity funnel, Direction facing, Vec3 position) {
	static List<ChamberSlimeOutlet> find(Level level, CultureChamberCoreBlockEntity chamber) {
		List<ChamberSlimeOutlet> outlets = new ArrayList<>(4);
		BlockPos anchor = chamber.anchor();
		Direction front = chamber.getBlockState().getValue(LargeCultureChamberBlock.FACING);
		for (Direction side : Direction.Plane.HORIZONTAL) {
			if (side == front)
				continue;
			BlockPos port = chamber.dimensions().port(anchor, front, side);
			check(level, port.relative(side), side, outlets);
		}
		check(level, anchor.below(), Direction.DOWN, outlets);
		return outlets;
	}

	private static void check(Level level, BlockPos pos, Direction side, List<ChamberSlimeOutlet> outlets) {
		if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof FunnelBlockEntity funnel))
			return;
		BlockState state = funnel.getBlockState();
		Direction facing = AbstractFunnelBlock.getFunnelFacing(state);
		if (facing == null || state.getOptionalValue(AbstractFunnelBlock.POWERED).orElse(false))
			return;
		Vec3 center = Vec3.atCenterOf(pos);
		Vec3 output;
		if (state.getBlock() instanceof FunnelBlock) {
			if (facing != side || !state.getValue(FunnelBlock.EXTRACTING))
				return;
			// Match Create's world extractor and the basin's belt-surface materialization.
			output = side == Direction.DOWN ? center.subtract(0, .5, 0)
				: center.relative(side, .25).subtract(0, .45, 0);
		} else if (state.getBlock() instanceof BeltFunnelBlock) {
			Direction normal = BeltFunnelStateExtensions.tiltedOutwardNormal(state);
			if (normal != null)
				facing = BeltSurface.worldizeCanonical(facing, normal);
			if (facing != side || !pushesToBelt(level, pos, state, side))
				return;
			var attachment = state.getOptionalValue(BeltFunnelStateExtensions.ATTACHMENT_SURFACE).orElse(Direction.DOWN);
			output = center.relative(attachment, .5);
		} else
			return;
		outlets.add(new ChamberSlimeOutlet(funnel, side, output));
	}

	private static boolean pushesToBelt(Level level, BlockPos pos, BlockState state, Direction side) {
		var shape = state.getValue(BeltFunnelBlock.SHAPE);
		if (shape == BeltFunnelBlock.Shape.PUSHING || shape == BeltFunnelBlock.Shape.PULLING)
			return shape == BeltFunnelBlock.Shape.PUSHING;
		var surface = BeltSurfaceResolver.resolve(level, pos, state);
		if (surface != null)
			return surface.movementFacing() == side;
		var belt = BeltHelper.getSegmentBE(level, pos.below());
		if (belt != null)
			return belt.getMovementFacing() == side;
		var magma = MagmaBeltHelper.getSegmentBE(level, pos.below());
		return magma != null && magma.getMovementFacing() == side;
	}

	record Passenger(Slime slime, @Nullable SlimeMimicCubeEntity fragment) {}

	Vec3 target(Slime slime) {
		// Restore full size outside the machine, keeping larger bodies clear of the base.
		double extra = facing == Direction.DOWN ? slime.getBbHeight() - 1 : (slime.getBbWidth() - 1) / 2;
		return position.relative(facing, Math.max(0, extra));
	}

	void release(ServerLevel level, List<Passenger> group, Set<UUID> remaining) {
		boolean emitted = false;
		for (int i = 0; i < group.size(); i++) {
			var fragment = group.get(i).fragment();
			Slime slime = group.get(i).slime();
			if (!slime.isAlive() || fragment != null && fragment.isRemoved())
				continue;
			if (CapturedSmallSlimeItem.materializeSlime(level, target(slime), slime, i, group.size())) {
				remaining.remove(fragment == null ? slime.getUUID() : fragment.getUUID());
				if (fragment != null)
					fragment.discard();
				emitted = true;
			}
		}
		if (emitted)
			funnel.flap(false);
	}
}
