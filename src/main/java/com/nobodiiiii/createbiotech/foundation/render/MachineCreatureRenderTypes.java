package com.nobodiiiii.createbiotech.foundation.render;

import dev.engine_room.flywheel.api.model.Model;
import dev.engine_room.flywheel.lib.material.CutoutShaders;
import dev.engine_room.flywheel.lib.material.SimpleMaterial;
import dev.engine_room.flywheel.lib.model.ModelUtil;
import dev.engine_room.flywheel.lib.model.baked.BakedModelBuilder;
import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import dev.engine_room.flywheel.lib.util.RendererReloadCache;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.resources.model.BakedModel;

/** Block-atlas materials that preserve creature alpha masks and optional double-sided geometry. */
final class MachineCreatureRenderTypes {

	private static final RendererReloadCache<PartialModel, Model> CULLED_PARTIALS = partials(false);
	private static final RendererReloadCache<PartialModel, Model> DOUBLE_SIDED_PARTIALS =
		partials(true);

	private MachineCreatureRenderTypes() {}

	private static RendererReloadCache<PartialModel, Model> partials(boolean doubleSided) {
		return new RendererReloadCache<>(partial -> bake(partial.get(), doubleSided));
	}

	static Model bake(BakedModel model, boolean doubleSided) {
		return new BakedModelBuilder(model)
			.materialFunc((renderType, shaded, ao) -> {
				var material = ModelUtil.getMaterial(renderType, shaded, ao);
				if (material == null)
					return null;
				var builder = SimpleMaterial.builderOf(material)
					.backfaceCulling(!doubleSided);
				if (renderType == RenderType.translucent())
					builder.cutout(CutoutShaders.ONE_TENTH)
						.mipmap(false);
				return builder.build();
			})
			.build();
	}

	static Model partial(PartialModel partial, boolean doubleSided) {
		return (doubleSided ? DOUBLE_SIDED_PARTIALS : CULLED_PARTIALS).get(partial);
	}
}
