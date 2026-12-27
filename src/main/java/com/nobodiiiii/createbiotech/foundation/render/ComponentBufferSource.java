package com.nobodiiiii.createbiotech.foundation.render;

import java.util.function.UnaryOperator;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Optional mesh capture that keeps a visible component together across material passes. */
public interface ComponentBufferSource extends MultiBufferSource {
	MultiBufferSource nextComponent();

	/** Keep component boundaries when a renderer wraps the outgoing vertex stream. */
	static MultiBufferSource wrap(MultiBufferSource source, UnaryOperator<VertexConsumer> transform) {
		if (!(source instanceof ComponentBufferSource parts))
			return type -> transform.apply(source.getBuffer(type));
		return new ComponentBufferSource() {
			@Override
			public MultiBufferSource nextComponent() {
				MultiBufferSource component = parts.nextComponent();
				return type -> transform.apply(component.getBuffer(type));
			}

			@Override
			public VertexConsumer getBuffer(RenderType type) {
				return transform.apply(source.getBuffer(type));
			}
		};
	}
}
