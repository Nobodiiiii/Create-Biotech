package com.nobodiiiii.createbiotech.client.particle;

import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.Camera;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.ParticleRenderType;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.client.particle.TextureSheetParticle;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;

public class FrogSecretionBubbleParticle extends TextureSheetParticle {

	// Each variant has a 1x1 seed, a 2x2 patch and a hollow 4x4 rim on the same texel grid.
	private static final int FRAMES_PER_BUBBLE = 3;
	private static final int FRAME_COUNT = 2 * FRAMES_PER_BUBBLE;

	private final Direction face;
	private final Quaternionf rotation;
	private final int firstFrame;
	private int frame;

	private FrogSecretionBubbleParticle(ClientLevel level, double x, double y, double z, Direction face,
		SpriteSet sprites) {
		super(level, x, y, z);
		this.face = face;
		// The particle quad's normal is +Z, while Direction's rotation starts at +Y.
		rotation = face.getRotation().rotateX(-Mth.HALF_PI);
		hasPhysics = false;
		lifetime = 12 + random.nextInt(6);
		quadSize = 2.0f / 16.0f;
		firstFrame = random.nextInt(2) * FRAMES_PER_BUBBLE;
		pickSprite(sprites);
	}

	@Override
	public ParticleRenderType getRenderType() {
		return ParticleRenderType.PARTICLE_SHEET_TRANSLUCENT;
	}

	@Override
	protected float getV0() {
		return sprite.getV((float) frame / FRAME_COUNT);
	}

	@Override
	protected float getV1() {
		return sprite.getV((float) (frame + 1) / FRAME_COUNT);
	}

	@Override
	public void render(VertexConsumer buffer, Camera camera, float partialTick) {
		Vec3 cameraPos = camera.getPosition();
		double facing = (cameraPos.x - x) * face.getStepX() + (cameraPos.y - y) * face.getStepY()
			+ (cameraPos.z - z) * face.getStepZ();
		if (facing <= 0.0)
			return;

		// Hold the full rim for the second half of the particle's lifetime.
		frame = firstFrame + Math.min(4 * age / lifetime, FRAMES_PER_BUBBLE - 1);
		renderRotatedQuad(buffer, camera, rotation, partialTick);
	}

	public static class Provider implements ParticleProvider<SimpleParticleType> {
		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
			double normalX, double normalY, double normalZ) {
			Direction face = Direction.getNearest(normalX, normalY, normalZ);
			return new FrogSecretionBubbleParticle(level, x, y, z, face, sprites);
		}
	}
}
