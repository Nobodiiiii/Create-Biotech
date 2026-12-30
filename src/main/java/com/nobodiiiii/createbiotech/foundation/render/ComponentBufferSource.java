package com.nobodiiiii.createbiotech.foundation.render;

import java.util.List;
import java.util.function.UnaryOperator;

import com.mojang.blaze3d.vertex.VertexConsumer;
import com.nobodiiiii.createbiotech.compat.iris.IrisRenderGroups;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.phys.Vec3;

/** Optional mesh capture that keeps a visible component together across material passes. */
public interface ComponentBufferSource extends MultiBufferSource {
	/** A composite can contain the same native cube id from more than one donor. */
	void beginSource(int source);

	/** Volume from the captured cuboid's own edges, before gel inset. A sheet has zero volume. */
	MultiBufferSource nextComponent(double volume, int cube, List<Vec3> corners);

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
			public void beginSource(int sourceIndex) {
				parts.beginSource(sourceIndex);
			}

			@Override
			public MultiBufferSource nextComponent(double volume, int cube, List<Vec3> corners) {
				MultiBufferSource component = parts.nextComponent(volume, cube, corners);
				return type -> transform.apply(component.getBuffer(type));
			}

			@Override
			public VertexConsumer getBuffer(RenderType type) {
				return transform.apply(source.getBuffer(type));
			}
		};
	}
}
