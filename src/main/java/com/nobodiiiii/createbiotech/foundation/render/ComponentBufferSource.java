package com.nobodiiiii.createbiotech.foundation.render;

import java.util.function.UnaryOperator;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nobodiiiii.createbiotech.compat.iris.IrisRenderGroups;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;

/** Optional mesh capture that keeps a visible component together across material passes. */
public interface ComponentBufferSource extends MultiBufferSource {
	/** Volume from the captured cuboid's own edges, before gel inset. A sheet has zero volume. */
	MultiBufferSource nextComponent(double volume);

	/** Keep component boundaries when a renderer wraps the outgoing vertex stream. */
	static MultiBufferSource wrap(MultiBufferSource source, UnaryOperator<VertexConsumer> transform) {
		if (!(source instanceof ComponentBufferSource parts)) {
			record Transformed(MultiBufferSource delegate, UnaryOperator<VertexConsumer> transform)
				implements IrisRenderGroups.WrappedBuffer {
				@Override
				public VertexConsumer getBuffer(RenderType type) {
					return transform.apply(delegate.getBuffer(type));
				}
			}
			return new Transformed(source, transform);
		}
		return new ComponentBufferSource() {
			@Override
			public MultiBufferSource nextComponent(double volume) {
				MultiBufferSource component = parts.nextComponent(volume);
				return type -> transform.apply(component.getBuffer(type));
			}

			@Override
			public VertexConsumer getBuffer(RenderType type) {
				return transform.apply(source.getBuffer(type));
			}
		};
	}
}
