package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.simibubi.create.AllBlocks;
import com.simibubi.create.content.decoration.encasing.CasingBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

public final class FrogPortalCasingBlock extends CasingBlock {
	private final boolean frame;

	public FrogPortalCasingBlock(Properties properties, boolean frame) {
		super(properties);
		this.frame = frame;
	}

	@Override
	public String getDescriptionId() {
		return AllBlocks.ANDESITE_CASING.get().getDescriptionId();
	}

	@Override
	public BlockState getAppearance(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side,
		@Nullable BlockState queryState, @Nullable BlockPos queryPos) {
		return FrogStomachMaterials.casingState(level, pos);
	}

	@Override
	public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
		return FrogStomachMaterials.casingState(level, pos).getSoundType(level, pos, entity);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return frame ? 0 : FrogStomachMaterials.casingState(level, pos).getDestroyProgress(player, level, pos);
	}

	@Override
	public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
		return frame ? super.getExplosionResistance(state, level, pos, explosion)
			: FrogStomachMaterials.casingState(level, pos).getExplosionResistance(level, pos, explosion);
	}

	@Override
	public void onBlockExploded(BlockState state, Level level, BlockPos pos, Explosion explosion) {
		if (!frame)
			super.onBlockExploded(state, level, pos, explosion);
	}

	@Override
	public BlockState playerWillDestroy(Level level, BlockPos pos, BlockState state, Player player) {
		return frame ? state : super.playerWillDestroy(level, pos, state, player);
	}

	@Override
	public boolean onDestroyedByPlayer(BlockState state, Level level, BlockPos pos, Player player,
		boolean willHarvest, FluidState fluid) {
		return !frame && super.onDestroyedByPlayer(state, level, pos, player, willHarvest, fluid);
	}

	@Override
	public InteractionResult onSneakWrenched(BlockState state, UseOnContext context) {
		return frame ? InteractionResult.FAIL : super.onSneakWrenched(state, context);
	}
}
