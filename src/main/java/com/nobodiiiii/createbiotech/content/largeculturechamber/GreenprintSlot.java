package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.util.List;

import javax.annotation.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.simibubi.create.AllDataComponents;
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
	// Cancel ValueBox's 2.01 scale at half size so dots and corners both use one voxel per pixel.
	private static final float OUTLINE_SCALE = 2f / 2.01f;
	private static final GreenprintSlot EMPTY = new GreenprintSlot(GreenprintHolder.BACKING);
	private static final GreenprintSlot OCCUPIED = new GreenprintSlot(GreenprintHolder.PAPER);
	private static final AllIcons DOTS = new SlotOutline(3); // VALUE_BOX_HOVER_4PX
	private static final AllIcons CORNERS = new SlotOutline(2); // VALUE_BOX_HOVER_6PX
	@Nullable
	private static BlockPos highlighted;

	private final Vec3 center;

	private GreenprintSlot(Vec3 center) {
		this.center = center;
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
				String name = stack.getOrDefault(AllDataComponents.SCHEMATIC_FILE, "");
				var label = name.isBlank() ? Component.translatable(TIP + "label") : Component.literal(name);
				ValueBox box = new ValueBox.ItemValueBox(label, BOUNDS, highlighted, stack, null) {
					@Override
					public AllIcons getOutline() {
						return slot == EMPTY ? DOTS : CORNERS;
					}
				};
				Outliner.getInstance().showOutline(GreenprintSlot.class, box.transform(slot));
				var action = Component.translatable(TIP + (stack.isEmpty() ? "insert" : "replace"));
				var hint = controller.greenprintSizeHint();
				CreateClient.VALUE_SETTINGS_HANDLER.showHoverTip(hint == null ? List.of(label, action) : List.of(label, hint, action));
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
	private static CultureChamberCoreBlockEntity target(Minecraft mc, BlockHitResult hit) {
		if (mc.level == null || mc.player == null || hit.getType() != HitResult.Type.BLOCK)
			return null;
		BlockPos pos = hit.getBlockPos();
		BlockState state = mc.level.getBlockState(pos);
		if (!(state.getBlock() instanceof CultureChamberCoreBlock))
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
		pose.scale(OUTLINE_SCALE, OUTLINE_SCALE, 1 / 16f);
	}

	/** Move each 2x2 corner of Create's icon out by one pixel without stretching it. */
	private static final class SlotOutline extends AllIcons {
		private static final int ROW = 8;
		private final int column;

		private SlotOutline(int column) {
			super(column, ROW);
			this.column = column;
		}

		@Override
		public void render(PoseStack pose, MultiBufferSource buffer, int color) {
			var vertices = buffer.getBuffer(RenderType.text(ICON_ATLAS));
			var matrix = pose.last().pose();
			int argb = 0xff000000 | color;
			for (int i = 0; i < 4; i++) {
				int col = i & 1, row = i >> 1;
				// The dots occupy only the inner pixel, so they stay at 1 and 6 on the 8x8 sheet.
				float u = (column * 16 + 5 + col * 4) / (float) ICON_ATLAS_SIZE;
				float v = (ROW * 16 + 5 + row * 4) / (float) ICON_ATLAS_SIZE;
				float endU = u + 2f / ICON_ATLAS_SIZE, endV = v + 2f / ICON_ATLAS_SIZE;
				float x = (4 + col * 6) / 16f, y = (4 + row * 6) / 16f;
				float right = x + 2 / 16f, bottom = y + 2 / 16f;
				vertices.addVertex(matrix, x, y, 0).setColor(argb).setUv(u, v).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, x, bottom, 0).setColor(argb).setUv(u, endV).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, right, bottom, 0).setColor(argb).setUv(endU, endV).setLight(LightTexture.FULL_BRIGHT);
				vertices.addVertex(matrix, right, y, 0).setColor(argb).setUv(endU, v).setLight(LightTexture.FULL_BRIGHT);
			}
		}
	}
}
