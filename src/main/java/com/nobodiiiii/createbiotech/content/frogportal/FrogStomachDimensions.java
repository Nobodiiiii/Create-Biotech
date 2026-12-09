package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.Arrays;

import com.nobodiiiii.createbiotech.CreateBiotech;

import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.level.ChunkEvent;

/**
 * Holds the {@link ResourceKey} for the Frog Stomach (青蛙胃袋) dimension. The dimension itself is
 * defined by datapack JSON under {@code data/create_biotech/dimension[_type]/frog_stomach.json} and
 * is loaded automatically at server start; this key is used to resolve the {@code ServerLevel} at
 * runtime via {@code server.getLevel(FROG_STOMACH)}.
 */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStomachDimensions {

	public static final ResourceKey<Level> FROG_STOMACH =
		ResourceKey.create(Registries.DIMENSION, CreateBiotech.asResource("frog_stomach"));
	private static final ResourceKey<Biome> FROG_STOMACH_BIOME =
		ResourceKey.create(Registries.BIOME, FROG_STOMACH.location());

	private FrogStomachDimensions() {}

	@SubscribeEvent
	public static void migrateLegacyBiome(ChunkEvent.Load event) {
		if (!(event.getLevel() instanceof ServerLevel level) || !level.dimension().equals(FROG_STOMACH))
			return;

		var chunk = event.getChunk();
		if (Arrays.stream(chunk.getSections()).noneMatch(section -> section.getBiomes().maybeHas(biome -> biome.is(Biomes.THE_VOID))))
			return;

		var chunkSource = level.getChunkSource();
		Holder<Biome> stomach = level.registryAccess().registryOrThrow(Registries.BIOME).getHolderOrThrow(FROG_STOMACH_BIOME);
		if (!chunkSource.getGenerator().getBiomeSource().possibleBiomes().contains(stomach))
			return;

		// The generator supplies the new biome for fresh chunks. Update saved biome palettes on load.
		chunk.fillBiomesFromNoise((x, y, z, sampler) -> {
			Holder<Biome> saved = chunk.getNoiseBiome(x, y, z);
			return saved.is(Biomes.THE_VOID) ? stomach : saved;
		}, chunkSource.randomState().sampler());
		chunk.setUnsaved(true);
	}
}
