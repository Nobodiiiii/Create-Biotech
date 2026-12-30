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

/** Greenprint previews show the source form. Only the growing body shows the mimic. */
public final class GreenprintPreview {
	private static final GreenprintPreview EMPTY = new GreenprintPreview(null);
	private static final LoadingCache<CompoundTag, GreenprintPreview> PREVIEWS = CacheBuilder.newBuilder()
		.weakKeys().maximumSize(32)
		.build(CacheLoader.from(GreenprintPreview::fromBinding));

	@Nullable
	private final CapturedEntityBoxHelper.CapturedEntityRenderData data;
	@Nullable
	private CapturedEntityBoxHelper.CapturedEntityRenderData body;
	@Nullable
	private CapturedEntityBoxIconRenderer.GuiBodyView view;

	private GreenprintPreview(@Nullable CapturedEntityBoxHelper.CapturedEntityRenderData data) {
		this.data = data;
	}

	public static GreenprintPreview of(@Nullable CompoundTag file) {
		return file == null ? EMPTY : PREVIEWS.getUnchecked(file);
	}

	/** Species-only icons share the inventory's prototype cache and per-frame preparation budget. */
	public static GreenprintPreview forDonor(EntityType<?> type) {
		ItemStack box = CapturedEntityBoxHelper.createFilledBox(CBItems.LARGE_CARDBOARD_BOX.get(), type);
		return new GreenprintPreview(CapturedEntityBoxHelper.getCapturedEntityRenderData(box));
	}

	@Nullable
	public static GreenprintPreview forDisplay(CompoundTag file) {
		CompoundTag entity = GreenprintData.previewEntity(file);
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
		var model = CapturedEntityRenderManager.getOrScheduleBody(data);
		if (model == null || model.parts().isEmpty())
			return;
		if (view == null || view.body() != model)
			view = CapturedEntityBoxIconRenderer.GuiBodyView.fit(model);
		view.render(graphics, x, y, size, yawOffset, pitchOffset);
	}

	private static GreenprintPreview fromBinding(CompoundTag binding) {
		CompoundTag entity = GreenprintData.previewEntity(binding);
		if (entity == null)
			return EMPTY;
		return new GreenprintPreview(renderData(entity));
	}

	@Nullable
	private static CapturedEntityBoxHelper.CapturedEntityRenderData renderData(CompoundTag entity) {
		return CapturedEntityBoxHelper.getCapturedEntityRenderData(previewBox(entity));
	}

	/** Wrap a detached Greenprint snapshot for the same client-side readers as a filled box. */
	public static ItemStack previewBox(CompoundTag entity) {
		EntityType<?> type = EntityType.byString(entity.getString("id")).orElse(null);
		if (type == null || type == EntityType.PLAYER)
			return ItemStack.EMPTY;
		return CapturedEntityBoxHelper.createFilledBox(CBItems.LARGE_CARDBOARD_BOX.get(), type, entity);
	}

	@Nullable
	public static BakedCapturedEntityIcon packedBody(ItemStack box) {
		var data = CapturedEntityBoxHelper.getCapturedEntityRenderData(box);
		return data == null ? null : CapturedEntityRenderManager.getOrScheduleCultivation(data);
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
		return preview.body == null ? null : CapturedEntityRenderManager.getOrScheduleCultivation(preview.body);
	}

	public void renderOnPaper(PoseStack pose, MultiBufferSource buffer, int light) {
		if (data == null)
			return;
		var icon = CapturedEntityRenderManager.getOrSchedule(data, true, CapturedEntityRenderManager.RequestPriority.WORLD);
		if (icon != null)
			CapturedEntityBoxIconRenderer.renderOnPaper(icon, pose, buffer, light);
	}
}
