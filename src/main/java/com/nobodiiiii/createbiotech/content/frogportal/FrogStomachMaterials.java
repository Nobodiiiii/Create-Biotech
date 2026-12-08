package com.nobodiiiii.createbiotech.content.frogportal;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.client.FrogStomachWallModel;
import com.simibubi.create.AllBlocks;

import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.fml.loading.FMLEnvironment;

/** The fake portal blocks use the same room material as the stomach shell. */
public final class FrogStomachMaterials {
	private FrogStomachMaterials() {}

	@Nullable
	public static Block casingAt(BlockGetter level, BlockPos pos) {
		if (level instanceof ServerLevel server) {
			if (!server.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
				return null;
			long index = FrogStomachSpace.spaceIndexAt(server, pos);
			ResourceLocation id = FrogStomachSavedData.get(server.getServer()).getCasing(index);
			return id == null ? null : BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
		}
		return FMLEnvironment.dist.isClient() ? FrogStomachWallModel.casingAt(level, pos) : null;
	}

	static BlockState casingState(BlockGetter level, BlockPos pos) {
		Block casing = casingAt(level, pos);
		return (casing == null ? AllBlocks.ANDESITE_CASING.get() : casing).defaultBlockState();
	}

	static BlockState barsState(BlockState state, BlockGetter level, BlockPos pos) {
		ResourceLocation casing = BuiltInRegistries.BLOCK.getKey(casingState(level, pos).getBlock());
		String path = casing.getPath();
		Block bars = AllBlocks.ANDESITE_BARS.get();
		if (path.endsWith("_casing")) {
			ResourceLocation id = casing.withPath(path.substring(0, path.length() - "_casing".length()) + "_bars");
			Block match = BuiltInRegistries.BLOCK.getOptional(id).orElse(null);
			if (match instanceof IronBarsBlock)
				bars = match;
		}
		return bars.withPropertiesOf(state);
	}
}
