package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.simibubi.create.CreateClient;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBox;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueBoxTransform;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.outliner.Outliner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class GreenprintSlot extends ValueBoxTransform {
	private static final String TIP = "create_biotech.large_culture_chamber.greenprint_slot.";
	private static final AABB BOUNDS = new AABB(Vec3.ZERO, Vec3.ZERO).inflate(GreenprintHolder.HALF_SIZE);
	// Cancel ValueBox's 2.01 scale at half size for pixel-aligned dots. Keep the filled outline at eight pixels.
	private static final GreenprintSlot EMPTY = new GreenprintSlot(2f / 2.01f, GreenprintHolder.BACKING);
	private static final GreenprintSlot OCCUPIED = new GreenprintSlot(8f / 6, GreenprintHolder.PAPER);
	private static final AllIcons DOTS = new InsetDots();
	@Nullable
	private static BlockPos highlighted;

	private final Vec3 center;
	private final float outlineScale;

	private GreenprintSlot(float outlineScale, Vec3 center) {
		this.center = center;
		this.outlineScale = outlineScale;
	}

	@SubscribeEvent(priority = EventPriority.HIGH)
	public static void tick(ClientTickEvent.Post event) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen == null && !mc.options.hideGui && mc.hitResult instanceof BlockHitResult hit) {
			var controller = target(mc, hit);
			if (controller != null) {
				highlighted = hit.getBlockPos();
				ItemStack stack = controller.greenprint();
				GreenprintSlot slot = stack.isEmpty() ? EMPTY : OCCUPIED;
				var label = Component.translatable(TIP + "label");
				ValueBox box = new ValueBox.ItemValueBox(label, BOUNDS, highlighted, stack, null) {
					@Override
					public AllIcons getOutline() {
						return slot == EMPTY ? DOTS : super.getOutline();
					}
				};
				Outliner.getInstance().showOutline(GreenprintSlot.class, box.transform(slot));
				Component use = Component.keybind("key.use");
				CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(stack.isEmpty()
					? List.of(label, Component.translatable(TIP + "insert", use))
					: List.of(label, Component.translatable(TIP + "remove", use), Component.translatable(TIP + "replace", use)));
				return;
			}
		}
		highlighted = null;
		Outliner.getInstance().remove(GreenprintSlot.class);
	}

	// Block use packets are sent even on a client-side miss. Stop an unlit click before that point.
	@SubscribeEvent
	public static void onUse(InputEvent.InteractionKeyMappingTriggered event) {
		Minecraft mc = Minecraft.getInstance();
		if (!event.isUseItem() || mc.player == null || !(mc.hitResult instanceof BlockHitResult hit)
			|| mc.screen == null && !mc.options.hideGui && hit.getBlockPos().equals(highlighted))
			return;
		ItemStack held = mc.player.getItemInHand(event.getHand());
		boolean remove = event.getHand() == InteractionHand.MAIN_HAND && held.isEmpty();
		if (!remove && !GreenprintItem.isBound(held))
			return;
		var controller = target(mc, hit);
		if (controller == null || remove && controller.greenprint().isEmpty())
			return;
		event.setSwingHand(false);
		event.setCanceled(true);
	}

	@Nullable
	private static LargeCultureChamberBlockEntity target(Minecraft mc, BlockHitResult hit) {
		if (mc.level == null || mc.player == null || hit.getType() != HitResult.Type.BLOCK)
			return null;
		BlockPos pos = hit.getBlockPos();
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof LargeCultureChamberBlock)
			|| state.getValue(LargeCultureChamberBlock.PART) != ChamberAssembly.FRONT)
			return null;
		var controller = LargeCultureChamberBlock.controller(mc.level, pos, state);
		return controller != null && GreenprintHolder.isTargeted(state, mc.player, hit, controller) ? controller : null;
	}

	@Override
	public Vec3 getLocalOffset(LevelAccessor level, BlockPos pos, BlockState state) {
		return rotateHorizontally(state, center);
	}

	@Override
	public void rotate(LevelAccessor level, BlockPos pos, BlockState state, PoseStack pose) {
		pose.mulPose(Axis.YP.rotationDegrees(180 - state.getValue(LargeCultureChamberBlock.FACING).toYRot()));
		pose.mulPose(Axis.XP.rotationDegrees(GreenprintHolder.TILT));
		// Reduce ValueBox's half-pixel lift to a small bias against z-fighting.
		pose.scale(outlineScale, outlineScale, 1 / 16f);
	}

	/** Sample Create's VALUE_BOX_HOVER_4PX dots individually so only their spacing changes. */
	private static final class InsetDots extends AllIcons {
		private static final int COLUMN = 3, ROW = 8;

		private InsetDots() {
			super(COLUMN, ROW);
		}

		@Override
		public void render(PoseStack pose, MultiBufferSource buffer, int color) {
			var vertices = buffer.getBuffer(RenderType.text(ICON_ATLAS));
			var matrix = pose.last().pose();
			int argb = 0xff000000 | color;
			for (int i = 0; i < 4; i++) {
				int col = i & 1, row = i >> 1;
				// Atlas pixels 6 and 9 land on pixels 1 and 6 of the 8x8 backing.
				float u = (COLUMN * 16 + 6.5f + col * 3) / ICON_ATLAS_SIZE;
				float v = (ROW * 16 + 6.5f + row * 3) / ICON_ATLAS_SIZE;
				float x = (5 + col * 5) / 16f, y = (5 + row * 5) / 16f;
				float right = x + 1 / 16f, bottom = y + 1 / 16f;
				vertices.addVertex(matrix, x, y, 0).setColor(argb).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, x, bottom, 0).setColor(argb).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, right, bottom, 0).setColor(argb).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, right, y, 0).setColor(argb).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
			}
		}
	}
}
