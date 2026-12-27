package com.nobodiiiii.createbiotech.foundation.block;

import java.util.function.Function;

import javax.annotation.Nullable;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;

/** Square chambers have a floor, two wall layers and a roof. Origins are the floor's northwest corner. */
public final class ChamberLayout {
	public static final int HEIGHT = 4;

	private ChamberLayout() {}

	public enum CorePosition {
		PERIMETER, EDGE_CENTER;

		public boolean accepts(int x, int z, int size) {
			if (x < 0 || x >= size || z < 0 || z >= size)
				return false;
			boolean xEdge = x == 0 || x == size - 1;
			boolean zEdge = z == 0 || z == size - 1;
			if (this == PERIMETER)
				return xEdge || zEdge;
			return size >= 3 && size % 2 == 1 && (xEdge && z == size / 2 || zEdge && x == size / 2);
		}
	}

	/** Only call the machine-specific scan for possible, fully loaded footprints. */
	@Nullable
	public static <T> T find(Level level, BlockPos core, int size, CorePosition position, Function<BlockPos, T> scan) {
		for (int x = 0; x < size; x++) {
			for (int z = 0; z < size; z++) {
				if (!position.accepts(x, z, size))
					continue;
				BlockPos origin = core.offset(-x, 0, -z);
				if (!isLoaded(level, origin, size))
					continue;
				T result = scan.apply(origin);
				if (result != null)
					return result;
			}
		}
		return null;
	}

	public static boolean isLoaded(Level level, BlockPos origin, int size) {
		int maxChunkX = (origin.getX() + size - 1) >> 4;
		int maxChunkZ = (origin.getZ() + size - 1) >> 4;
		for (int x = origin.getX() >> 4; x <= maxChunkX; x++)
			for (int z = origin.getZ() >> 4; z <= maxChunkZ; z++)
				if (!level.getChunkSource().hasChunk(x, z))
					return false;
		return true;
	}
}
