package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.content.decoration.encasing.CasingBlock;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Explosion;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RotatedPillarBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.phys.HitResult;

public final class FrogPortalCasingBlock extends CasingBlock {
	static final EnumProperty<Material> MATERIAL = EnumProperty.create("material", Material.class);

	private final boolean frame;

	public FrogPortalCasingBlock(Properties properties, boolean frame) {
		super(properties);
		this.frame = frame;
		registerDefaultState(defaultBlockState().setValue(MATERIAL, Material.CASING));
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		super.createBlockStateDefinition(builder);
		builder.add(MATERIAL);
	}

	@Override
	public ItemStack getCloneItemStack(BlockState state, HitResult target, LevelReader level, BlockPos pos,
		Player player) {
		return materialState(state, level, pos).getCloneItemStack(target, level, pos, player);
	}

	@Override
	public BlockState getAppearance(BlockState state, BlockAndTintGetter level, BlockPos pos, Direction side,
		@Nullable BlockState queryState, @Nullable BlockPos queryPos) {
		return materialState(state, level, pos);
	}

	@Override
	public SoundType getSoundType(BlockState state, LevelReader level, BlockPos pos, @Nullable Entity entity) {
		return materialState(state, level, pos).getSoundType(level, pos, entity);
	}

	@Override
	protected float getDestroyProgress(BlockState state, Player player, BlockGetter level, BlockPos pos) {
		return frame ? 0 : materialState(state, level, pos).getDestroyProgress(player, level, pos);
	}

	@Override
	public float getExplosionResistance(BlockState state, BlockGetter level, BlockPos pos, Explosion explosion) {
		return frame ? super.getExplosionResistance(state, level, pos, explosion)
			: materialState(state, level, pos).getExplosionResistance(level, pos, explosion);
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		if (frame || state.getValue(MATERIAL) == Material.CASING) {
			super.fallOn(level, state, pos, entity, fallDistance);
			return;
		}
		BlockState material = materialState(state, level, pos);
		material.getBlock().fallOn(level, material, pos, entity, fallDistance);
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

	private BlockState materialState(BlockState state, BlockGetter level, BlockPos pos) {
		return (frame ? Material.CASING : state.getValue(MATERIAL)).state(level, pos);
	}

	enum Material implements StringRepresentable {
		CASING("casing"), MUCOSA("mucosa"), FOLD_X("fold_x"), FOLD_Z("fold_z");

		private final String name;

		Material(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}

		BlockState state(BlockGetter level, BlockPos pos) {
			return switch (this) {
				case CASING -> FrogStomachMaterials.casingState(level, pos);
				case MUCOSA -> CBBlocks.FROG_STOMACH_MUCOSA.get().defaultBlockState();
				case FOLD_X -> CBBlocks.FROG_STOMACH_FOLD.get().defaultBlockState()
					.setValue(RotatedPillarBlock.AXIS, Direction.Axis.X);
				case FOLD_Z -> CBBlocks.FROG_STOMACH_FOLD.get().defaultBlockState()
					.setValue(RotatedPillarBlock.AXIS, Direction.Axis.Z);
			};
		}
	}
}
