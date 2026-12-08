package com.nobodiiiii.createbiotech.content.giantfrog;

import java.util.function.Consumer;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.client.render.CBBeltRenderState;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.magmabelt.MagmaBeltRenderer;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltBlockEntity;
import com.nobodiiiii.createbiotech.content.slimebelt.SlimeBeltRenderer;
import com.nobodiiiii.createbiotech.foundation.render.BlockEntityModelElement;
import com.nobodiiiii.createbiotech.foundation.render.GiantFrogCasingModel;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltBlock;
import com.simibubi.create.content.kinetics.belt.BeltBlockEntity;
import com.simibubi.create.content.kinetics.belt.BeltPart;
import com.simibubi.create.content.kinetics.belt.BeltRenderer;
import com.simibubi.create.content.kinetics.belt.BeltSlope;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.transform.TransformStack;
import net.createmod.catnip.animation.AnimationTickHolder;
import net.createmod.catnip.math.AngleHelper;
import net.createmod.catnip.render.CachedBuffers;
import net.createmod.catnip.render.SpriteShiftEntry;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;

/** Draws the front item belt through the cased frog's mouth. The input still handles the items. */
public final class GiantFrogBeltExtension {
	private static final PartialModel MOUTH_START = PartialModel.of(
		CreateBiotech.asResource("block/machine_creature/frog_casing/belt_mouth_start"));
	private static final PartialModel MOUTH_END = PartialModel.of(
		CreateBiotech.asResource("block/machine_creature/frog_casing/belt_mouth_end"));
	private static final PartialModel START_LINK = PartialModel.of(
		CreateBiotech.asResource("block/machine_creature/frog_casing/belt_start_link"));
	private static final PartialModel END_LINK = PartialModel.of(
		CreateBiotech.asResource("block/machine_creature/frog_casing/belt_end_link"));

	private GiantFrogBeltExtension() {}

	public static void registerModels(Consumer<ResourceLocation> register) {
		register.accept(GiantFrogCasingModel.BELT_SUPPORT.modelLocation());
		register.accept(MOUTH_START.modelLocation());
		register.accept(MOUTH_END.modelLocation());
		register.accept(START_LINK.modelLocation());
		register.accept(END_LINK.modelLocation());
	}

	@Nullable
	static Connection find(GiantFrogBlockEntity frog, Direction mouthFacing) {
		Block casing = frog.getCasing();
		var level = frog.getLevel();
		if (casing == null || level == null)
			return null;
		BlockPos beltPos = GiantFrogBlock.getMouthExitPos(frog.getBlockPos(), mouthFacing);
		if (!(SubLevelCompat.getLoadedBlockEntity(level, beltPos) instanceof KineticBlockEntity belt))
			return null;
		BlockState state = belt.getBlockState();
		if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)
			|| state.getValue(BlockStateProperties.HORIZONTAL_FACING).getAxis() != mouthFacing.getAxis())
			return null;
		boolean horizontal = switch (belt) {
		case BeltBlockEntity createBelt -> BeltBlock.canTransportObjects(state)
			&& state.getValue(BeltBlock.SLOPE) == BeltSlope.HORIZONTAL;
		case SlimeBeltBlockEntity slime -> slime.createBiotech$isHorizontalItemPort();
		case MagmaBeltBlockEntity magma -> magma.createBiotech$isHorizontalItemPort();
		default -> false;
		};
		return horizontal ? new Connection(casing, belt) : null;
	}

	record Connection(Block casing, KineticBlockEntity belt) {
		void render(GiantFrogBlockEntity frog, Direction mouthFacing, PoseStack pose, MultiBufferSource buffer,
			int light) {
			BlockPos mouth = GiantFrogBlock.getMouthInputPos(frog.getBlockPos(), frog.getBlockState())
				.subtract(frog.getBlockPos());
			BlockEntityModelElement.builder()
				.atLocal(mouth.getX(), mouth.getY(), mouth.getZ())
				.rotateCentered(0, AngleHelper.horizontalAngle(mouthFacing), 0)
				.packedLight(light)
				.render(pose, buffer, (stack, buffers, packedLight) ->
					GiantFrogCasingModel.renderBeltSupport(casing, stack, buffers, packedLight));

			BlockState state = belt.getBlockState();
			CBBeltRenderState renderState = belt instanceof BeltBlockEntity
				? new CBBeltRenderState(BeltSlope.HORIZONTAL, state.getValue(BeltBlock.PART),
					state.getValue(BlockStateProperties.HORIZONTAL_FACING))
				: CBBeltRenderState.of(state);
			SpriteShiftEntry shift = beltSprite();
			var target = shift == null ? null : shift.getTarget();
			float offset = 0;
			if (target != null) {
				double scroll = renderState.bufferedScroll(belt.getSpeed(),
					AnimationTickHolder.getRenderTime(belt.getLevel()), false);
				offset = (float) ((scroll - Math.floor(scroll)) * (target.getV1() - target.getV0()) * .5f);
			} else {
				shift = null;
			}
			boolean startAtMouth = renderState.facing() == mouthFacing;
			PartialModel mouthEnd = startAtMouth ? MOUTH_START : MOUTH_END;
			renderTop(mouthEnd, mouth, state, renderState, shift, offset, pose, buffer, light);

			// Create leaves one pixel before the flat belt on the roller end of a terminal segment.
			if (renderState.part() == (startAtMouth ? BeltPart.START : BeltPart.END))
				renderTop(startAtMouth ? START_LINK : END_LINK, belt.getBlockPos().subtract(frog.getBlockPos()),
					state, renderState, shift, offset, pose, buffer, light);
		}

		@Nullable
		private SpriteShiftEntry beltSprite() {
			if (belt instanceof BeltBlockEntity createBelt)
				return belt.getSpeed() == 0 && createBelt.color.isEmpty() ? null
					: BeltRenderer.getSpriteShiftEntry(createBelt.color.orElse(null), false, false);
			return belt instanceof SlimeBeltBlockEntity ? SlimeBeltRenderer.getSpriteShiftEntry(false, false)
				: MagmaBeltRenderer.getSpriteShiftEntry(false, false);
		}

		private static void renderTop(PartialModel model, BlockPos pos, BlockState beltState, CBBeltRenderState state,
			@Nullable SpriteShiftEntry shift, float offset, PoseStack pose, MultiBufferSource buffer, int light) {
			PoseStack placement = new PoseStack();
			placement.translate(pos.getX(), pos.getY(), pos.getZ());
			state.transformBufferedModel(TransformStack.of(placement));
			var surface = CachedBuffers.partial(model, beltState).light(light);
			if (shift != null)
				surface.shiftUVScrolling(shift, offset);
			surface.transform(placement).renderInto(pose, buffer.getBuffer(RenderType.solid()));
		}
	}
}
