package com.nobodiiiii.createbiotech.content.largeculturechamber;

import static com.nobodiiiii.createbiotech.content.largeculturechamber.ChamberDimensions.FLOOR_FILL;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.beltsurface.BeltFunnelStateExtensions;
import com.nobodiiiii.createbiotech.content.beltsurface.BeltSurface;
import com.simibubi.create.content.fluids.FluidPropagator;
import com.simibubi.create.content.fluids.pipes.FluidPipeBlock;
import com.simibubi.create.content.fluids.pump.PumpBlock;
import com.simibubi.create.content.logistics.funnel.AbstractFunnelBlock;
import com.simibubi.create.content.logistics.itemHatch.ItemHatchBlock;
import com.simibubi.create.content.logistics.packager.PackagerBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.HopperBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.capabilities.Capabilities;

enum ChamberPort implements StringRepresentable {
	CLOSED("closed"), ITEM("item"), FLUID("fluid");

	private final String name;

	ChamberPort(String name) {
		this.name = name;
	}

	@Override
	public String getSerializedName() {
		return name;
	}

	@Nullable
	static Direction outward(BlockState state) {
		return outward(state.getValue(LargeCultureChamberBlock.PART), state.getValue(LargeCultureChamberBlock.FACING));
	}

	@Nullable
	static Direction outward(int part, Direction facing) {
		return switch (part) {
		case 1, FLOOR_FILL + 1 -> facing.getOpposite();
		case 3, FLOOR_FILL + 3 -> facing.getClockWise();
		case 5, FLOOR_FILL + 5 -> facing.getCounterClockWise();
		case FLOOR_FILL + ChamberAssembly.FRONT -> facing;
		default -> null;
		};
	}

	static VoxelShape shape(Direction side) {
		return switch (side) {
		case NORTH -> Block.box(1, 1, 0, 15, 15, 4);
		case SOUTH -> Block.box(1, 1, 12, 15, 15, 16);
		case WEST -> Block.box(0, 1, 1, 4, 15, 15);
		case EAST -> Block.box(12, 1, 1, 16, 15, 15);
		default -> throw new IllegalArgumentException("Not a horizontal chamber face");
		};
	}

	static void refresh(ServerLevel level, BlockPos pos, BlockState state, Direction side) {
		BlockPos adjacent = pos.relative(side);
		if (!level.isLoaded(adjacent))
			return;
		// Recheck existing pipes once the stand has activated the ports.
		BlockState neighbor = level.getBlockState(adjacent);
		if (FluidPipeBlock.isPipe(neighbor) && !FluidPipeBlock.isOpenAt(neighbor, side.getOpposite())
			&& LargeCultureChamberBlock.controller(level, pos, state) != null)
			level.neighborShapeChanged(side.getOpposite(), state, adjacent, pos, Block.UPDATE_ALL, 512);
		ChamberPort port = detect(level, adjacent, side);
		if (port != state.getValue(LargeCultureChamberBlock.PORT))
			level.setBlock(pos, state.setValue(LargeCultureChamberBlock.PORT, port), Block.UPDATE_ALL);
	}

	static boolean funnelFaces(BlockState state, Direction side) {
		Direction facing = AbstractFunnelBlock.getFunnelFacing(state);
		Direction normal = BeltFunnelStateExtensions.tiltedOutwardNormal(state);
		return facing != null && (normal == null ? facing : BeltSurface.worldizeCanonical(facing, normal)) == side;
	}

	static boolean hatchFacesPort(BlockState state, Direction side) {
		return state.getBlock() instanceof ItemHatchBlock && state.getValue(ItemHatchBlock.FACING) == side.getOpposite();
	}

	private static ChamberPort detect(ServerLevel level, BlockPos pos, Direction side) {
		BlockState other = level.getBlockState(pos);
		Direction toward = side.getOpposite();
		if (other.isAir() || other.getBlock() instanceof LargeCultureChamberBlock)
			return CLOSED;
		if (PumpBlock.isPump(other))
			return PumpBlock.isOpenAt(other, toward) ? FLUID : CLOSED;
		if (FluidPipeBlock.isPipe(other))
			return FluidPipeBlock.isOpenAt(other, toward) ? FLUID : CLOSED;
		var transport = FluidPropagator.getPipe(level, pos);
		if (transport != null)
			return transport.canHaveFlowToward(other, toward) ? FLUID : CLOSED;
		if (AbstractFunnelBlock.isFunnel(other))
			return funnelFaces(other, side) ? ITEM : CLOSED;
		if (other.getBlock() instanceof PackagerBlock)
			return other.getValue(PackagerBlock.FACING) == side ? ITEM : CLOSED;
		if (other.getBlock() instanceof ItemHatchBlock)
			return hatchFacesPort(other, side) ? ITEM : CLOSED;
		if (other.getBlock() instanceof HopperBlock)
			return other.getValue(HopperBlock.FACING) == toward ? ITEM : CLOSED;
		if (level.getCapability(Capabilities.FluidHandler.BLOCK, pos, toward) != null)
			return FLUID;
		return level.getCapability(Capabilities.ItemHandler.BLOCK, pos, toward) != null ? ITEM : CLOSED;
	}
}
