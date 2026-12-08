package com.nobodiiiii.createbiotech.client;

import java.io.IOException;
import java.io.InputStream;

import javax.annotation.Nullable;

import org.slf4j.Logger;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachDimensions;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.FastColor;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.Level;

final class FrogStomachWallColors {

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final ResourceLocation TEXTURE =
		ResourceLocation.withDefaultNamespace("textures/entity/frog/temperate_frog.png");
	private static final int TEXTURE_SIZE = 48;
	private static final int DEFAULT_COLOR = 0xFFCB935D;
	private static final Palette DEFAULT_PALETTE = new Palette(DEFAULT_COLOR, new FaceColors[0]);

	// Ordered by model tint index (Direction.get3DDataValue). Endpoints are along increasing
	// room X/Z on horizontal faces, X/down on end faces, and Z/down on side faces.
	// The north-facing GiantFrogRenderer flips model X and Y, so model east lies at room west.
	private static final FaceUv[] BODY_UVS = {
		new FaceUv(39, 31, 32, 22), // down: body_1 down (belly)
		new FaceUv(26, 10, 19, 1),  // up: body_0 up (back)
		new FaceUv(19, 10, 12, 13), // north: body_0 north
		new FaceUv(28, 10, 35, 13), // south: body_0 south
		new FaceUv(19, 10, 28, 13), // west: body_0 east
		new FaceUv(12, 10, 3, 13)   // east: body_0 west
	};
	private static final Direction[] SHELL_FACE_ORDER = {
		Direction.UP, Direction.DOWN, Direction.NORTH, Direction.SOUTH, Direction.WEST, Direction.EAST
	};

	private static volatile Palette palette = DEFAULT_PALETTE;

	private FrogStomachWallColors() {}

	static void reload(ResourceManager resources) {
		try (InputStream stream = resources.open(TEXTURE); NativeImage image = NativeImage.read(stream)) {
			FaceColors[] faces = new FaceColors[BODY_UVS.length];
			int backIndex = Direction.UP.get3DDataValue();
			FaceColors back = BODY_UVS[backIndex].read(image);
			int fallback = back.averageColor();
			for (int i = 0; i < faces.length; i++) {
				FaceColors face = i == backIndex ? back : BODY_UVS[i].read(image);
				faces[i] = face.fillTransparent(fallback);
			}
			palette = new Palette(fallback, faces);
		} catch (IOException | RuntimeException exception) {
			palette = DEFAULT_PALETTE;
			LOGGER.warn("Could not load frog stomach wall colors from {}", TEXTURE, exception);
		}
	}

	static int itemColor() {
		return palette.fallback();
	}

	static int blockColor(@Nullable BlockAndTintGetter view, @Nullable BlockPos pos, int tintIndex) {
		Palette colors = palette;
		if (pos == null || view == null || tintIndex < 0 || tintIndex >= colors.faces().length)
			return colors.fallback();

		// Section mesh builders pass a render-region view, which has no public dimension key.
		Level level = view instanceof Level actualLevel ? actualLevel : Minecraft.getInstance().level;
		if (!(level instanceof ClientLevel clientLevel) || !level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return colors.fallback();

		int width;
		int height;
		BlockPos local;
		FrogStomachClientLighting lighting = FrogStomachClientLighting.forLevel(clientLevel);
		var room = lighting == null ? null : lighting.roomAt(pos);
		if (room != null) {
			width = room.width();
			height = room.height();
			local = pos.subtract(room.origin());
		} else {
			if (!CBConfigs.SERVER_SPEC.isLoaded())
				return colors.fallback();
			try {
				width = FrogStomachSpace.width();
				height = FrogStomachSpace.height();
			} catch (IllegalStateException unloadedConfig) {
				// The server config can unload while a background mesh is still being built.
				return colors.fallback();
			}
			local = FrogStomachSpace.localPos(pos, width, height);
		}
		if (local == null)
			return colors.fallback();

		Direction face = shellFace(Direction.from3DDataValue(tintIndex), local, width - 1, height - 1);
		if (face == null)
			return colors.fallback();
		FaceColors surface = colors.faces()[face.get3DDataValue()];
		int down = height - 1 - local.getY();
		return switch (face.getAxis()) {
			case X -> surface.sample(local.getZ(), down, width, height);
			case Y -> surface.sample(local.getX(), local.getZ(), width, width);
			case Z -> surface.sample(local.getX(), down, width, height);
		};
	}

	@Nullable
	private static Direction shellFace(Direction face, BlockPos local, int edge, int top) {
		if (isOnFace(face, local, edge, top))
			return face;
		Direction opposite = face.getOpposite();
		if (isOnFace(opposite, local, edge, top))
			return opposite;
		for (Direction wall : SHELL_FACE_ORDER)
			if (isOnFace(wall, local, edge, top))
				return wall;
		return null;
	}

	private static boolean isOnFace(Direction face, BlockPos local, int edge, int top) {
		return switch (face) {
			case DOWN -> local.getY() == 0;
			case UP -> local.getY() == top;
			case NORTH -> local.getZ() == 0;
			case SOUTH -> local.getZ() == edge;
			case WEST -> local.getX() == 0;
			case EAST -> local.getX() == edge;
		};
	}

	private record FaceUv(int uStart, int vStart, int uEnd, int vEnd) {
		FaceColors read(NativeImage image) {
			int width = Math.abs(uEnd - uStart);
			int height = Math.abs(vEnd - vStart);
			int[] pixels = new int[width * height];
			for (int y = 0; y < height; y++) {
				int v = texturePixel(vStart, vEnd, y, image.getHeight());
				for (int x = 0; x < width; x++) {
					int u = texturePixel(uStart, uEnd, x, image.getWidth());
					int pixel = image.getPixelRGBA(u, v);
					if (FastColor.ABGR32.alpha(pixel) > 0)
						pixels[y * width + x] = FastColor.ARGB32.color(FastColor.ABGR32.red(pixel),
							FastColor.ABGR32.green(pixel), FastColor.ABGR32.blue(pixel));
				}
			}
			return new FaceColors(width, height, pixels);
		}

		private static int texturePixel(int start, int end, int offset, int imageSize) {
			int texel = start < end ? start + offset : start - 1 - offset;
			return (2 * texel + 1) * imageSize / (2 * TEXTURE_SIZE);
		}
	}

	// These arrays are built once per reload and are never mutated after the volatile publication.
	private record Palette(int fallback, FaceColors[] faces) {}

	private record FaceColors(int width, int height, int[] pixels) {
		int sample(int u, int v, int spanU, int spanV) {
			int x = (2 * u + 1) * width / (2 * spanU);
			int y = (2 * v + 1) * height / (2 * spanV);
			return pixels[y * width + x];
		}

		int averageColor() {
			int red = 0;
			int green = 0;
			int blue = 0;
			int count = 0;
			for (int pixel : pixels) {
				if (pixel == 0)
					continue;
				red += FastColor.ARGB32.red(pixel);
				green += FastColor.ARGB32.green(pixel);
				blue += FastColor.ARGB32.blue(pixel);
				count++;
			}
			if (count == 0)
				return DEFAULT_COLOR;
			return FastColor.ARGB32.color((red + count / 2) / count, (green + count / 2) / count,
				(blue + count / 2) / count);
		}

		FaceColors fillTransparent(int fallback) {
			int[] filled = pixels.clone();
			for (int i = 0; i < filled.length; i++)
				if (filled[i] == 0)
					filled[i] = nearestColor(i % width, i / width, fallback);
			return new FaceColors(width, height, filled);
		}

		private int nearestColor(int x, int y, int fallback) {
			int closest = Integer.MAX_VALUE;
			int color = fallback;
			for (int i = 0; i < pixels.length; i++) {
				if (pixels[i] == 0)
					continue;
				int dx = x - i % width;
				int dy = y - i / width;
				int distance = dx * dx + dy * dy;
				if (distance < closest) {
					closest = distance;
					color = pixels[i];
				}
			}
			return color;
		}
	}
}
