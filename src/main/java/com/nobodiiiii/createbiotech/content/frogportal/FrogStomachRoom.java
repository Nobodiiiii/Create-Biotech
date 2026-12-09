package com.nobodiiiii.createbiotech.content.frogportal;

import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogVariant;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.ChunkPos;

public record FrogStomachRoom(BlockPos origin, int width, int height, boolean factory, GiantFrogVariant variant) {
	public FrogStomachRoom {
		if (origin.getY() != 0 || width < 16 || width > 256 || height < 16 || height > 256)
			throw new IllegalArgumentException("Invalid frog stomach room bounds");
		origin = origin.immutable();
	}

	public BlockPos max() {
		return origin.offset(width - 1, height - 1, width - 1);
	}

	public boolean contains(int x, int y, int z) {
		return x >= origin.getX() && x < origin.getX() + width
			&& y >= origin.getY() && y < origin.getY() + height
			&& z >= origin.getZ() && z < origin.getZ() + width;
	}

	public ChunkPos firstChunk() {
		return new ChunkPos(origin);
	}

	public ChunkPos lastChunk() {
		return new ChunkPos(max());
	}

	public int skyReduction() {
		return factory ? 2 : 8;
	}
}
