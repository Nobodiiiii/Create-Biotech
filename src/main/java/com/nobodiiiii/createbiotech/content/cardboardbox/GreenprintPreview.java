package com.nobodiiiii.createbiotech.content.cardboardbox;

import org.jetbrains.annotations.Nullable;

import com.google.common.cache.CacheBuilder;
import com.google.common.cache.CacheLoader;
import com.google.common.cache.LoadingCache;
import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.ItemStack;

/** The chamber paper shows the source form. The chamber grows the full 3D mimic. */
public final class GreenprintPreview {
	private static final GreenprintPreview EMPTY = new GreenprintPreview(null);
	private static final LoadingCache<CompoundTag, GreenprintPreview> PREVIEWS = CacheBuilder.newBuilder()
		.weakKeys().maximumSize(32)
		.build(CacheLoader.from(GreenprintPreview::fromBinding));

	@Nullable
	private final CapturedEntityBoxHelper.CapturedEntityRenderData data;
	@Nullable
	private CapturedEntityBoxHelper.CapturedEntityRenderData body;

	private GreenprintPreview(@Nullable CapturedEntityBoxHelper.CapturedEntityRenderData data) {
		this.data = data;
	}

	public static GreenprintPreview of(@Nullable CompoundTag file) {
		return file == null ? EMPTY : PREVIEWS.getUnchecked(file);
	}

	@Nullable
	public static GreenprintPreview forDisplay(CompoundTag file) {
		CompoundTag entity = GreenprintData.specimen(file);
		if (entity == null)
			return null;
		entity.remove("Invisible");
		var renderData = renderData(entity);
		return renderData == null ? null : new GreenprintPreview(renderData);
	}

	public void renderInTable(GuiGraphics graphics, int x, int y, int size) {
		if (data == null)
			return;
		var icon = CapturedEntityRenderManager.getOrSchedule(data, true, CapturedEntityRenderManager.RequestPriority.GUI);
		if (icon != null && !icon.isEmpty())
			CapturedEntityBoxIconRenderer.renderGuiIcon(graphics, icon, x, y, size);
	}

	public void renderModel(GuiGraphics graphics, int x, int y, float size, float yawOffset, float pitchOffset) {
		if (data == null)
			return;
		var model = CapturedEntityRenderManager.getOrScheduleBody(data, CapturedEntityRenderManager.RequestPriority.GUI);
		if (model != null && !model.parts().isEmpty())
			CapturedEntityBoxIconRenderer.renderGuiBody(graphics, model, x, y, size, yawOffset, pitchOffset);
	}

	private static GreenprintPreview fromBinding(CompoundTag binding) {
		CompoundTag entity = GreenprintData.previewEntity(binding);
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
	public static BakedCapturedEntityIcon growingBody(@Nullable CompoundTag greenprint) {
		GreenprintPreview preview = of(greenprint);
		if (preview.data == null)
			return null;
		if (preview.body == null) {
			CompoundTag snapshot = GreenprintData.cultivationEntity(greenprint);
			if (snapshot == null)
				return null;
			snapshot.remove("Invisible");
			preview.body = renderData(snapshot);
		}
		return preview.body == null ? null
			: CapturedEntityRenderManager.getOrScheduleBody(preview.body, CapturedEntityRenderManager.RequestPriority.WORLD);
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
