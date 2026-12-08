package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;

import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** A permanent reservation until the tail opens, then an invisible, solid animation placeholder. */
public class FrogStomachSealedMucosaBlock extends Block {

	public static final MapCodec<FrogStomachSealedMucosaBlock> CODEC = simpleCodec(FrogStomachSealedMucosaBlock::new);
	static final EnumProperty<Mode> MODE = EnumProperty.create("mode", Mode.class);

	public FrogStomachSealedMucosaBlock(Properties properties) {
		super(properties);
		registerDefaultState(stateDefinition.any().setValue(MODE, Mode.SEALED));
	}

	@Override
	protected MapCodec<FrogStomachSealedMucosaBlock> codec() {
		return CODEC;
	}

	@Override
	protected RenderShape getRenderShape(BlockState state) {
		return state.getValue(MODE) == Mode.SEALED ? RenderShape.MODEL : RenderShape.INVISIBLE;
	}

	@Override
	protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
		return state.getValue(MODE) == Mode.OPENING_VALVE ? FrogDigestiveTractBehaviour.X_AXIS_AABB : Shapes.block();
	}

	@Override
	protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
		return state.getValue(MODE) == Mode.SEALED ? Shapes.block() : Shapes.empty();
	}

	@Override
	public boolean canEntityDestroy(BlockState state, BlockGetter level, BlockPos pos, Entity entity) {
		return false;
	}

	@Override
	public void fallOn(Level level, BlockState state, BlockPos pos, Entity entity, float fallDistance) {
		entity.causeFallDamage(fallDistance, 0.0f, level.damageSources().fall());
	}

	@Override
	protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
		builder.add(MODE);
	}

	enum Mode implements StringRepresentable {
		SEALED("sealed"), OPENING("opening"), OPENING_VALVE("opening_valve");

		private final String name;

		Mode(String name) {
			this.name = name;
		}

		@Override
		public String getSerializedName() {
			return name;
		}
	}
}
