package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ComputerVillagerModel.Skin;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.block.model.FaceBakery;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.model.IQuadTransformer;

/** A fixed villager pose split between the two independently compiled block sections. */
record VillagerMesh(List<BakedQuad> lower, List<BakedQuad> upper) {
	private static final double SCALE = 0.9 * 0.9375;
	private static final double BASE = 4;
	private static final double HOOD = 23;

	static VillagerMesh bake(List<BakedQuad> body, List<BakedQuad> arms, Skin skin, Direction facing, boolean baby) {
		Builder builder = new Builder(skin, facing, baby);
		body.forEach(quad -> builder.addFace(quad, false));
		arms.forEach(quad -> builder.addFace(quad, true));
		return new VillagerMesh(List.copyOf(builder.lower), List.copyOf(builder.upper));
	}

	private static final class Builder {
		private final List<BakedQuad> lower = new ArrayList<>();
		private final List<BakedQuad> upper = new ArrayList<>();
		private final Skin skin;
		private final Direction facing;
		private final double scale;
		private final double pivotY;

		Builder(Skin skin, Direction facing, boolean baby) {
			this.skin = skin;
			this.facing = facing;
			scale = baby ? SCALE / 2 : SCALE;
			// The nose starts 3 model pixels above the head pivot. Keep vanilla's foot offset for babies.
			pivotY = HOOD - 3 * SCALE - (SCALE - scale) * 1.501 * 16;
		}

		private Vec3 position(int[] data, int index, boolean arm) {
			Vec3 point = BakedQuadHelper.getXYZ(data, index).scale(16).subtract(8, 16, 8);
			if (arm)
				point = point.xRot(-0.75f).add(0, -3, -1);
			Vec3 oriented = switch (facing) {
				case EAST -> new Vec3(-point.z, point.y, point.x);
				case SOUTH -> new Vec3(-point.x, point.y, -point.z);
				case WEST -> new Vec3(point.z, point.y, -point.x);
				default -> point;
			};
			return oriented.scale(scale).add(8, pivotY, 8);
		}

		private void addFace(BakedQuad quad, boolean arm) {
			int[] data = quad.getVertices();
			TextureAtlasSprite sprite = quad.getSprite();
			// Undo the block atlas inset on vanilla's 64x64 UV grid. Start on an edge of constant U.
			int first = u(sprite, data, 0) == u(sprite, data, 1) ? 0 : 1;
			int u0 = u(sprite, data, first);
			int v0 = v(sprite, data, first);
			int du = u(sprite, data, first + 2) - u0;
			int dv = v(sprite, data, first + 2) - v0;
			int w = Math.abs(du);
			int h = Math.abs(dv);
			if (w == 0 || h == 0)
				return;

			Vec3 origin = position(data, first, arm);
			Vec3 across = position(data, (first + 3) % 4, arm).subtract(origin).scale(1d / w);
			Vec3 down = position(data, first + 1, arm).subtract(origin).scale(1d / h);
			Face face = new Face(origin, across, down, u0, v0, Integer.signum(du), Integer.signum(dv), 64 * skin.scale);
			TextureAtlasSprite[] pixels = new TextureAtlasSprite[w * h];
			for (int y = 0; y < h; y++)
				for (int x = 0; x < w; x++)
					pixels[y * w + x] = skin.visible(du < 0 ? u0 - x - 1 : u0 + x, dv < 0 ? v0 - y - 1 : v0 + y);

			// Merge adjacent pixels belonging to one layer, preserving the original sprite and its UVs.
			for (int y = 0; y < h; y++) {
				for (int x = 0; x < w; x++) {
					TextureAtlasSprite layer = pixels[y * w + x];
					if (layer == null)
						continue;
					int endX = x + 1;
					while (endX < w && pixels[y * w + endX] == layer)
						endX++;
					int endY = y + 1;
					rows: while (endY < h) {
						for (int col = x; col < endX; col++)
							if (pixels[endY * w + col] != layer)
								break rows;
						endY++;
					}
					for (int row = y; row < endY; row++)
						Arrays.fill(pixels, row * w + x, row * w + endX, null);
					addRect(face, layer, x, y, endX, endY);
					x = endX - 1;
				}
			}
		}

		private int u(TextureAtlasSprite sprite, int[] data, int i) {
			return Math.round(sprite.getUOffset(BakedQuadHelper.getU(data, i)) * 64) * skin.scale;
		}

		private int v(TextureAtlasSprite sprite, int[] data, int i) {
			return Math.round(sprite.getVOffset(BakedQuadHelper.getV(data, i)) * 64) * skin.scale;
		}

		private void addRect(Face face, TextureAtlasSprite sprite, int x, int y, int endX, int endY) {
			List<Vertex> rect = List.of(face.vertex(x, y), face.vertex(x, endY),
				face.vertex(endX, endY), face.vertex(endX, y));
			List<Vertex> visible = clip(clip(rect, BASE, true), HOOD, false);
			emit(lower, sprite, clip(visible, 16, false), 0);
			emit(upper, sprite, clip(visible, 16, true), 16);
		}
	}

	private record Face(Vec3 origin, Vec3 across, Vec3 down, int u, int v, int stepU, int stepV, float size) {
		Vertex vertex(int x, int y) {
			return new Vertex(origin.add(across.scale(x)).add(down.scale(y)), (u + x * stepU) / size, (v + y * stepV) / size);
		}
	}

	private record Vertex(Vec3 point, float u, float v) {
		Vertex atHeight(Vertex other, double y) {
			double t = (y - point.y) / (other.point.y - point.y);
			return new Vertex(point.lerp(other.point, t), Mth.lerp((float) t, u, other.u), Mth.lerp((float) t, v, other.v));
		}

		void write(int[] data, int i, TextureAtlasSprite sprite, int offset) {
			BakedQuadHelper.setXYZ(data, i, point.subtract(0, offset, 0).scale(1d / 16));
			BakedQuadHelper.setU(data, i, sprite.getU(u));
			BakedQuadHelper.setV(data, i, sprite.getV(v));
			data[i * IQuadTransformer.STRIDE + IQuadTransformer.COLOR] = -1;
			data[i * IQuadTransformer.STRIDE + IQuadTransformer.UV2] = LightTexture.FULL_BRIGHT;
		}
	}

	// Interpolate UVs on the actual edge, including the tilted sides of the sleeves.
	private static List<Vertex> clip(List<Vertex> polygon, double y, boolean above) {
		if (polygon.isEmpty())
			return polygon;
		List<Vertex> result = new ArrayList<>(polygon.size() + 1);
		Vertex previous = polygon.getLast();
		for (Vertex vertex : polygon) {
			double a = previous.point.y - y;
			double b = vertex.point.y - y;
			if (a * b < 0)
				result.add(previous.atHeight(vertex, y));
			if (above ? b >= 0 : b <= 0)
				result.add(vertex);
			previous = vertex;
		}
		return result;
	}

	private static void emit(List<BakedQuad> output, TextureAtlasSprite sprite, List<Vertex> polygon, int offset) {
		for (int i = 1; i + 1 < polygon.size(); i += 2) {
			int[] data = new int[4 * IQuadTransformer.STRIDE];
			polygon.getFirst().write(data, 0, sprite, offset);
			polygon.get(i).write(data, 1, sprite, offset);
			polygon.get(i + 1).write(data, 2, sprite, offset);
			polygon.get(Math.min(i + 2, polygon.size() - 1)).write(data, 3, sprite, offset);
			Direction normal = FaceBakery.calculateFacing(data);
			ClientHooks.fillNormal(data, normal);
			output.add(new BakedQuad(data, -1, normal, sprite, true, false));
		}
	}
}
