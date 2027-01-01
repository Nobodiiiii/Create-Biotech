package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace.PortalType;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogBlock;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Portal;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.portal.DimensionTransition;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

/**
 * The Frog Digestive Tract (青蛙消化道) — the indestructible return portal placed inside every Frog Stomach
 * room. It sends entities to the matching mouth or tail of the bound Giant Frog.
 */
public class FrogDigestiveTractBlock extends Block implements EntityBlock, Portal {

	public FrogDigestiveTractBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(FrogDigestiveTractBehaviour.AXIS, Direction.Axis.X));
	}

	@Override
	public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
		return new FrogDigestiveTractBlockEntity(pos, state);
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return FrogDigestiveTractBehaviour.getShape(state, level, pos, context);
	}

	@Nullable
	@Override
	public BlockState getStateForPlacement(BlockPlaceContext context) {
		return FrogDigestiveTractBehaviour.getStateForPlacement(defaultBlockState(), context);
	}

	@Override
	public void setPlacedBy(Level level, BlockPos pos, BlockState state, @Nullable LivingEntity placer, ItemStack stack) {
		super.setPlacedBy(level, pos, state, placer, stack);
		// Creative pick-block can copy a generated portal's binding into the placed item.
		if (level instanceof ServerLevel server && server.dimension().equals(FrogStomachDimensions.FROG_STOMACH)
			&& server.getBlockEntity(pos) instanceof FrogDigestiveTractBlockEntity portal && portal.getSpaceIndex() >= 0)
			portal.setBinding(-1L, null);
	}

	@Override
	protected void entityInside(BlockState state, Level level, BlockPos pos, Entity entity) {
		FrogDigestiveTractBehaviour.entityInside(this, state, level, pos, entity);
	}

	@Override
	public int getPortalTransitionTime(ServerLevel level, Entity entity) {
		return FrogDigestiveTractBehaviour.getPortalTransitionTime(level, entity);
	}

	@Nullable
	@Override
	public DimensionTransition getPortalDestination(ServerLevel level, Entity entity, BlockPos pos) {
		FrogDigestiveTractBlockEntity portal = level.getBlockEntity(pos) instanceof FrogDigestiveTractBlockEntity tract
			? tract : null;
		long spaceIndex = portal == null ? -1L : portal.getSpaceIndex();
		PortalType portalType = portal == null ? null : portal.getPortalType();
		if ((spaceIndex < 0 || portalType == null) && level.dimension().equals(FrogStomachDimensions.FROG_STOMACH)) {
			spaceIndex = FrogStomachSpace.spaceIndexAt(level, pos);
			portalType = PortalType.MOUTH;
		}
		FrogStomachSavedData data = FrogStomachSavedData.get(level.getServer());
		FrogStomachSavedData.FrogLocation frog = spaceIndex >= 0 && portalType != null
			? data.getFrogLocation(spaceIndex) : null;

		ServerLevel dest = frog == null ? null : frog.resolveExterior(level.getServer(), spaceIndex);
		if (dest != null) {
			boolean atTail = portalType == PortalType.TAIL;
			Vec3 target = null;
			if (atTail) {
				FrogPortalBeltTransfer.BeltOutput output = FrogPortalBeltTransfer.getTailOutput(level, spaceIndex);
				if (output != null)
					target = output.passengerLanding(entity, 0.0d);
			}
			if (target == null) {
				BlockPos exitPos = atTail ? GiantFrogBlock.getTailExitPos(frog.pos(), frog.facing())
					: GiantFrogBlock.getMouthExitPos(frog.pos(), frog.facing());
				target = SubLevelCompat.toWorld(dest, frog.pos(), Vec3.atBottomCenterOf(exitPos));
			}
			if (!SubLevelCompat.isInPlotGrid(dest, BlockPos.containing(target)))
				return FrogDigestiveTractBehaviour.transitionTo(dest, entity, target, Vec3.ZERO);
		}

		FrogStomachSavedData.Location entry = spaceIndex >= 0 ? data.getReturn(entity.getUUID(), spaceIndex) : null;
		if (entry != null) {
			dest = level.getServer().getLevel(entry.dimension());
			if (dest != null && !SubLevelCompat.isInPlotGrid(dest, BlockPos.containing(entry.pos())))
				return FrogDigestiveTractBehaviour.transitionTo(dest, entity, entry.pos(), Vec3.ZERO);
		}
		dest = level.getServer().overworld();
		return FrogDigestiveTractBehaviour.transitionTo(dest, entity, Vec3.atBottomCenterOf(dest.getSharedSpawnPos()),
			Vec3.ZERO);
	}

	@Override
	public Transition getLocalTransition() {
		return FrogDigestiveTractBehaviour.getLocalTransition();
	}

	@Override
	public void animateTick(BlockState state, Level level, BlockPos pos, RandomSource random) {
		FrogDigestiveTractBehaviour.animateTick(state, level, pos, random);
	}

	@Override
	protected BlockState rotate(BlockState state, Rotation rotation) {
		return FrogDigestiveTractBehaviour.rotate(state, rotation);
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(FrogDigestiveTractBehaviour.AXIS);
	}
}
