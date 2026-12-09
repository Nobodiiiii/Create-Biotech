package com.nobodiiiii.createbiotech.client.particle;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.client.FrogStomachWallColors;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.PortalParticle;
import net.minecraft.client.particle.SpriteSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.SimpleParticleType;
import net.minecraft.util.FastColor;

/**
 * Keeps the vanilla portal particle movement with the Frog Stomach portal's palette.
 */
public class FrogPortalParticle extends PortalParticle {

	private FrogPortalParticle(ClientLevel level, double x, double y, double z, double xSpeed, double ySpeed,
		double zSpeed) {
		super(level, x, y, z, xSpeed, ySpeed, zSpeed);
		int color = FrogStomachWallColors.portalParticleColor(level, BlockPos.containing(x, y, z));
		float shade = (0.8f + random.nextFloat() * 0.2f) / 255.0f;
		setColor(FastColor.ARGB32.red(color) * shade, FastColor.ARGB32.green(color) * shade,
			FastColor.ARGB32.blue(color) * shade);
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
