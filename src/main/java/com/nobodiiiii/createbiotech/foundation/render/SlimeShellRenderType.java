package com.nobodiiiii.createbiotech.foundation.render;

import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

import org.lwjgl.opengl.GL11;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.VertexBuffer;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.nobodiiiii.createbiotech.CreateBiotech;

import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.Util;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.ShaderInstance;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.RegisterRenderBuffersEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;

/** Translucent gel materials for surgical components and the devourer's native outer layer. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class SlimeShellRenderType {
	public static final ResourceLocation TEXTURE = ResourceLocation.withDefaultNamespace("textures/entity/slime/slime.png");
	private static final Map<RenderType, ShaderShell> SHADER_SHELLS = new ConcurrentHashMap<>();
	private static final Function<ResourceLocation, RenderType> TYPES = Util.memoize(texture -> {
		RenderType material = RenderType.create("create_biotech_slime_shell", DefaultVertexFormat.NEW_ENTITY, VertexFormat.Mode.QUADS,
			RenderType.TRANSIENT_BUFFER_SIZE, true, true, RenderType.CompositeState.builder()
				// Match SlimeOuterLayer's entityTranslucent shader. The cull variant ignores the overlay in 1.21.1.
				.setShaderState(RenderStateShard.RENDERTYPE_ENTITY_TRANSLUCENT_SHADER)
				.setTextureState(new RenderStateShard.TextureStateShard(texture, false, false))
				.setTransparencyState(RenderStateShard.TRANSLUCENT_TRANSPARENCY)
				.setCullState(RenderStateShard.CULL)
				.setWriteMaskState(RenderStateShard.COLOR_WRITE)
				.setLightmapState(RenderStateShard.LIGHTMAP)
				.setOverlayState(RenderStateShard.OVERLAY)
				.createCompositeState(true));
		SHADER_SHELLS.put(material, new ShaderShell(material));
		return material;
	});
	public static final RenderType SHELL = TYPES.apply(TEXTURE);
	private static boolean shellRequested;
	private static boolean submittingShaderWorld;

	private SlimeShellRenderType() {}

	public static VertexConsumer buffer(MultiBufferSource buffers, ResourceLocation texture) {
		return buffer(buffers, TYPES.apply(texture));
	}

	public static VertexConsumer buffer(MultiBufferSource buffers) {
		return buffer(buffers, SHELL);
	}

	public static VertexConsumer buffer(MultiBufferSource buffers, RenderType material) {
		if (material == SHELL)
			shellRequested = true;
		if (submittingShaderWorld) {
			ShaderShell shell = SHADER_SHELLS.get(material);
			if (shell != null && !ShadersModHelper.isRenderingShadowPass())
				return buffers.getBuffer(shell);
		}
		return buffers.getBuffer(material);
	}

	/** Captures and placement previews retain the source texture and ordinary alpha blending. */
	public static RenderType baseMaterial(RenderType type) {
		return type instanceof ShaderShell shell ? shell.material : type;
	}

	public static boolean isShell(RenderType material) {
		return SHADER_SHELLS.containsKey(material);
	}

	@SubscribeEvent
	public static void registerBuffer(RegisterRenderBuffersEvent event) {
		// Keep shells from all donors in one sorted batch while the remaining opaque parts draw.
		event.registerRenderBuffer(SHELL);
		event.registerRenderBuffer(SHADER_SHELLS.get(SHELL));
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void finishWorldBatch(RenderLevelStageEvent event) {
		if (event.getStage() == RenderLevelStageEvent.Stage.AFTER_SKY) {
			shellRequested = false;
			submittingShaderWorld = ShadersModHelper.isShaderPackInUse();
			return;
		}
		if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_BLOCK_ENTITIES)
			return;
		boolean flushVanilla = shellRequested && !submittingShaderWorld;
		submittingShaderWorld = false;
		shellRequested = false;
		// Shader packs flush their own entity and block-entity passes. Vanilla's final flush
		// comes after translucent terrain on Fancy, so finish this batch before water draws.
		if (flushVanilla) {
			MultiBufferSource.BufferSource buffers = Minecraft.getInstance().renderBuffers().bufferSource();
			buffers.endLastBatch();
			buffers.endBatch(SHELL);
		}
	}

	private static final class ShaderShell extends RenderType {
		private final RenderType material;
		private boolean stateActive;

		private ShaderShell(RenderType material) {
			super("create_biotech_shader_slime_shell", material.format(), material.mode(), material.bufferSize(),
				material.affectsCrumbling(), false, material::setupRenderState, material::clearRenderState);
			this.material = material;
		}

		@Override
		public void setupRenderState() {
			super.setupRenderState();
			stateActive = true;
		}

		@Override
		public void clearRenderState() {
			stateActive = false;
			super.clearRenderState();
		}

		@Override
		public Optional<RenderType> outline() {
			return material.outline();
		}

		@Override
		public void draw(MeshData mesh) {
			if (!RenderSystem.isOnRenderThread()) {
				RenderSystem.recordRenderCall(() -> draw(mesh));
				return;
			}
			// Use the submitted format: Iris may have added entity IDs, normals and tangents.
			VertexBuffer vertices = mesh.drawState().format().getImmediateDrawVertexBuffer();
			vertices.bind();
			try {
				vertices.upload(mesh);
				// Iris can bind the material once for several mesh segments. Only the owner
				// of that binding may tear down the overlay texture.
				boolean bindHere = !stateActive;
				if (bindHere)
					setupRenderState();
				try {
					drawNearestSurface(vertices);
				} finally {
					if (bindHere)
						clearRenderState();
				}
			} finally {
				VertexBuffer.unbind();
			}
		}

		private void drawNearestSurface(VertexBuffer vertices) {
			ShaderInstance shader = RenderSystem.getShader();
			shader.setDefaultUniforms(mode(), RenderSystem.getModelViewMatrix(), RenderSystem.getProjectionMatrix(),
				Minecraft.getInstance().getWindow());
			shader.apply();
			try {
				// Quad centers can swap order as the camera moves even when the same face stays in front.
				// Resolve the depth per pixel, then blend the pack's lighting and surface data at that depth.
				RenderSystem.depthMask(true);
				RenderSystem.colorMask(false, false, false, false);
				vertices.draw();
				RenderSystem.colorMask(true, true, true, true);
				RenderSystem.depthMask(false);
				RenderSystem.depthFunc(GL11.GL_EQUAL);
				vertices.draw();
			} finally {
				RenderSystem.colorMask(true, true, true, true);
				RenderSystem.depthMask(false);
				RenderSystem.depthFunc(GL11.GL_LEQUAL);
				shader.clear();
			}
		}
	}
}
