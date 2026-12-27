package com.nobodiiiii.createbiotech.content.cardboardbox;

import org.jetbrains.annotations.Nullable;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.mojang.blaze3d.platform.Lighting;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.foundation.item.CBItemData;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;

/** The table and paper show the source form. The chamber grows the full 3D mimic. */
public final class GreenprintPreview {
	private static final GreenprintPreview EMPTY = new GreenprintPreview(null);
	private static final LoadingCache<CustomData, GreenprintPreview> PREVIEWS = CacheBuilder.newBuilder()
		.weakKeys().maximumSize(32)
		.build(CacheLoader.from(data -> fromBinding(CBItemData.readOnlySnapshot(data))));

	@Nullable
	private final CapturedEntityBoxHelper.CapturedEntityRenderData data;
	@Nullable
	private CapturedEntityBoxHelper.CapturedEntityRenderData body;

	private GreenprintPreview(@Nullable CapturedEntityBoxHelper.CapturedEntityRenderData data) {
		this.data = data;
	}

	public static GreenprintPreview of(ItemStack stack) {
		CustomData component = CBItemData.getReadOnlyComponent(stack);
		return component == null || !stack.is(CBItems.GREENPRINT.get()) ? EMPTY : PREVIEWS.getUnchecked(component);
	}

	public static GreenprintPreview fromBinding(CompoundTag binding) {
		CompoundTag entity = GreenprintItem.previewEntity(binding);
		if (entity == null)
			return EMPTY;
		return new GreenprintPreview(renderData(entity));
	}

	@Nullable
	private static CapturedEntityBoxHelper.CapturedEntityRenderData renderData(CompoundTag entity) {
		EntityType<?> type = EntityType.byString(entity.getString("id")).orElse(null);
		if (type == null || type == EntityType.PLAYER)
			return null;
		ItemStack box = CapturedEntityBoxHelper.createFilledBox(CBItems.LARGE_CARDBOARD_BOX.get(), type, entity);
		return CapturedEntityBoxHelper.getCapturedEntityRenderData(box);
	}

	@Nullable
	public static BakedCapturedEntityIcon growingBody(ItemStack greenprint) {
		GreenprintPreview preview = of(greenprint);
		if (preview.data == null)
			return null;
		if (preview.body == null) {
			CompoundTag snapshot = GreenprintItem.cultivationEntity(greenprint);
			if (snapshot == null)
				return null;
			snapshot.remove("Invisible");
			preview.body = renderData(snapshot);
		}
		return preview.body == null ? null : CapturedEntityRenderManager.getOrScheduleBody(preview.body);
	}

	public void renderInTable(GuiGraphics graphics, int x, int y, int size) {
		if (data == null)
			return;
		graphics.flush();
		Lighting.setupFor3DItems();
		PoseStack pose = graphics.pose();
		pose.pushPose();
		try {
			pose.translate(x, y, 120);
			pose.scale(size, -size, size);
			render(pose, graphics.bufferSource(), LightTexture.FULL_BRIGHT, CapturedEntityRenderManager.RequestPriority.GUI);
			graphics.flush();
		} finally {
			pose.popPose();
		}
	}

	public void renderOnPaper(PoseStack pose, MultiBufferSource buffer, int light) {
		render(pose, buffer, light, CapturedEntityRenderManager.RequestPriority.WORLD);
	}

	private void render(PoseStack pose, MultiBufferSource buffer, int light,
		CapturedEntityRenderManager.RequestPriority priority) {
		if (data == null)
			return;
		BakedCapturedEntityIcon icon = CapturedEntityRenderManager.getOrSchedule(data, true, priority);
		if (icon != null)
			CapturedEntityBoxIconRenderer.renderCentered(icon, pose, buffer, light);
	}
}
