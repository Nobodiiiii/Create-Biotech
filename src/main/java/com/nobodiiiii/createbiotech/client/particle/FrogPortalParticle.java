package com.nobodiiiii.createbiotech.client.particle;

import org.jetbrains.annotations.Nullable;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.PortalParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.Mth;

/**
 * Keeps the vanilla portal particle movement with the Frog Stomach portal's palette.
 */
public class FrogPortalParticle extends PortalParticle {

	private FrogPortalParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed,
		double zSpeed) {
		super(level, x, y, z, xSpeed, ySpeed, zSpeed);
		// Blend between two common shades in block/frog_digestive_tract.png.
		float shade = random.nextFloat();
		setColor(Mth.lerp(shade, 123.0f, 162.0f) / 255.0f,
			Mth.lerp(shade, 192.0f, 216.0f) / 255.0f,
			Mth.lerp(shade, 144.0f, 151.0f) / 255.0f);
	}

	public static class Provider implements ParticleProvider<SimpleParticleType> {

		private final SpriteSet sprites;

		public Provider(SpriteSet sprites) {
			this.sprites = sprites;
		}

		@Nullable
		@Override
		public Particle createParticle(SimpleParticleType type, ClientLevel level, double x, double y, double z,
			double xSpeed, double ySpeed, double zSpeed) {
			FrogPortalParticle particle =
				new FrogPortalParticle(level, x, y, z, xSpeed, ySpeed, zSpeed);
			particle.pickSprite(sprites);
			return particle;
		}
	}
}
