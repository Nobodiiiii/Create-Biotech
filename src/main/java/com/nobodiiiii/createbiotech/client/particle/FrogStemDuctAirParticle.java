package com.nobodiiiii.createbiotech.client.particle;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctBehaviour;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctParticleOption;
import com.simibubi.create.content.kinetics.fan.AirFlowParticle;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.Particle;
import net.minecraft.client.particle.ParticleProvider;
import net.minecraft.client.particle.SpriteSet;

public final class FrogStemDuctAirParticle extends AirFlowParticle {
	private FrogStemDuctAirParticle(ClientLevel level, IAirCurrentSource source, double x, double y, double z, SpriteSet sprites) {
		super(level, source, x, y, z, sprites);
	}

	public record Provider(SpriteSet sprites) implements ParticleProvider<FrogStemDuctParticleOption> {
		@Override
		@Nullable
		public Particle createParticle(FrogStemDuctParticleOption data, ClientLevel level, double x, double y, double z,
			double xSpeed, double ySpeed, double zSpeed) {
			IAirCurrentSource outlet = FrogStemDuctBehaviour.getOutlet(level, data.fanPos(), data.stemPos(), data.side());
			return outlet == null ? null : new FrogStemDuctAirParticle(level, outlet, x, y, z, sprites);
		}
	}
}
