package com.nobodiiiii.createbiotech.content.frogportal;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.nobodiiiii.createbiotech.registry.CBParticleTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleType;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;

public record FrogStemDuctParticleOption(BlockPos fanPos, BlockPos stemPos, Direction side) implements ParticleOptions {
	public static final MapCodec<FrogStemDuctParticleOption> CODEC = RecordCodecBuilder.mapCodec(instance -> instance.group(
		BlockPos.CODEC.fieldOf("fan_pos").forGetter(FrogStemDuctParticleOption::fanPos),
		BlockPos.CODEC.fieldOf("stem_pos").forGetter(FrogStemDuctParticleOption::stemPos),
		Direction.CODEC.fieldOf("side").forGetter(FrogStemDuctParticleOption::side)
	).apply(instance, FrogStemDuctParticleOption::new));

	public static final StreamCodec<RegistryFriendlyByteBuf, FrogStemDuctParticleOption> STREAM_CODEC = StreamCodec.composite(
		BlockPos.STREAM_CODEC, FrogStemDuctParticleOption::fanPos,
		BlockPos.STREAM_CODEC, FrogStemDuctParticleOption::stemPos,
		Direction.STREAM_CODEC, FrogStemDuctParticleOption::side,
		FrogStemDuctParticleOption::new
	);

	@Override
	public ParticleType<?> getType() {
		return CBParticleTypes.FROG_STEM_DUCT_AIR.get();
	}
}
