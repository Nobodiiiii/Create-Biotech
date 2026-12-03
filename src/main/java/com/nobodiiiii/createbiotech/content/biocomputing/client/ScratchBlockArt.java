package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.BitSet;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.BufferUploader;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.Tesselator;
import com.mojang.blaze3d.vertex.VertexFormat;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;

/** Stretches the centers of the shared grayscale sprites and tints them when drawn. */
public final class ScratchBlockArt {
	private static final ResourceLocation TEXTURE = CreateBiotech.asResource("textures/gui/biocomputing/scratch_blocks.png");
	private static final int TEXTURE_WIDTH = 512;
	private static final int TEXTURE_HEIGHT = 256;
	private static final int OUTLINE_V = 128;
	static final int COMMAND_WIDTH = 64;
	static final int MIN_VALUE_WIDTH = 16;
	static final int TAB_HEIGHT = 4;
	static final int RAIL_WIDTH = 16;
	private static final int COMMAND_SLICE_X = 61;
	private static final int COMMAND_SLICE_Y = 15;
	private static final int VALUE_SLICE_X = 15;
	private static final int VALUE_SLICE_Y = 7;
	private static final int UNSLICED = -1;
	@Nullable private static volatile HitMask hitMask;

	enum Outline {
		NONE(0), ACTIVE(0xffc9ab74), PROBLEM(0xffff5555), MISMATCH(0xffffc084);

		private final int tint;

		Outline(int tint) { this.tint = tint; }

		int tint() { return tint; }
	}

	enum Region {
		HAT(0, 24, COMMAND_SLICE_Y, TAB_HEIGHT),
		STACK(80, 24, COMMAND_SLICE_Y, TAB_HEIGHT),
		MOUTH(160, 24, COMMAND_SLICE_Y, TAB_HEIGHT),
		FOOT(240, 16, UNSLICED, TAB_HEIGHT),
		CAP(320, 20, COMMAND_SLICE_Y, 0),
		MIDDLE(400, 24, COMMAND_SLICE_Y, TAB_HEIGHT),
		RAIL(480, 0, RAIL_WIDTH, 1, UNSLICED, UNSLICED, 0),
		HAT_MOUTH(0, 80, COMMAND_WIDTH, 24, COMMAND_SLICE_X, COMMAND_SLICE_Y, TAB_HEIGHT),
		HAT_CAP(80, 80, COMMAND_WIDTH, 20, COMMAND_SLICE_X, COMMAND_SLICE_Y, 0),
		CLOSED_FOOT(160, 80, COMMAND_WIDTH, 12, COMMAND_SLICE_X, UNSLICED, 0),

		ANY(0, 20),
		NUMBER(48, 16),
		TEXT(96, 16),
		BOOLEAN(144, 16),
		ITEM(192, 16),
		LIST(240, 20),
		MAP(288, 20),
		MODE_TEXT(336, 16),
		ROW_BUTTON(384, 48, 3, 3, 1, 1, 0);

		private final Axis x, y;
		private final int tab;

		Region(int u, int height) {
			this(u, 48, 32, height, VALUE_SLICE_X, VALUE_SLICE_Y, 0);
		}

		Region(int u, int height, int sliceY, int tab) {
			this(u, 0, COMMAND_WIDTH, height, COMMAND_SLICE_X, sliceY, tab);
		}

		Region(int u, int v, int width, int height, int sliceX, int sliceY, int tab) {
			this.x = new Axis(u, width, sliceX);
			this.y = new Axis(v, height, sliceY);
			this.tab = tab;
		}

		int width() { return x.size(); }
	}

	private ScratchBlockArt() {}

	public static void reloadHitMask(ResourceManager resources) {
		try (InputStream stream = resources.open(TEXTURE); NativeImage image = NativeImage.read(stream)) {
			int width = image.getWidth(), height = image.getHeight();
			// Only the upper half contains the filled sprites. The overlay shares their UV layout.
			BitSet[] rows = new BitSet[Math.ceilDiv(height, 2)];
			for (int y = 0; y < rows.length; y++) {
				BitSet row = new BitSet(width);
				for (int x = 0; x < width; x++)
					if ((image.getPixelRGBA(x, y) >>> 24) != 0)
						row.set(x);
				rows[y] = row;
			}
			hitMask = new HitMask(width, height, rows);
		} catch (IOException | RuntimeException unavailable) {
			hitMask = null;
		}
	}

	static boolean intersects(Rect area, Rect painted, Region region) {
		if (area.width() <= 0 || area.height() <= 0 || painted.width() <= 0 || painted.height() <= 0
			|| !area.intersects(painted))
			return false;
		HitMask mask = hitMask;
		if (mask == null)
			return true;
		Slice[] columns = region.x.slices(painted.x(), painted.width());
		for (Slice row : region.y.slices(painted.y(), painted.height())) {
			Texels ys = row.texels(area.y(), area.bottom(), mask.height, TEXTURE_HEIGHT);
			if (ys == null)
				continue;
			for (Slice column : columns) {
				Texels xs = column.texels(area.x(), area.right(), mask.width, TEXTURE_WIDTH);
				if (xs != null && mask.containsPixel(xs, ys))
					return true;
			}
		}
		return false;
	}

	private record HitMask(int width, int height, BitSet[] rows) {
		boolean containsPixel(Texels xs, Texels ys) {
			for (int y = ys.start; y < ys.end; y++) {
				int x = rows[y].nextSetBit(xs.start);
				if (x >= 0 && x < xs.end)
					return true;
			}
			return false;
		}
	}

	private record Texels(int start, int end) {}

	static int tint(Op op) {
		return switch (op.operation()) {
			case DEFINE_VARIABLE, VARIABLE, SET -> 0xff90748d;
			case CHANGE, TOGGLE -> 0xff829669;
			case LIST, MAP -> 0xff666666;
			default -> tint(op.category());
		};
	}

	static int tint(Category category) {
		return switch (category) {
			case FLOW -> 0xffac8750;
			case DATA -> 0xff486854;
			case OPERATORS -> 0xff77875e;
			case TEXT, COLLECTIONS -> 0xff5e7d6d;
			case REDSTONE -> 0xffa55f57;
			case DISPLAY -> 0xff627d8e;
			case LOGISTICS -> 0xffa46b49;
		};
	}

	static Rect paintedBounds(Rect box, Region region) {
		return region.tab == 0 ? box : new Rect(box.x(), box.y(), box.width(), box.height() + region.tab);
	}

	static void drawOutline(GuiGraphics graphics, Rect bounds, Region region, int tint) {
		drawTinted(graphics, bounds, region, 0, tint);
	}

	static void drawTinted(GuiGraphics graphics, Rect bounds, Region region, int tint, int outline) {
		if (bounds.width() <= 0 || bounds.height() <= 0 || (tint == 0 && outline == 0))
			return;
		graphics.flush(); // Submit buffered labels before drawing the next sprite immediately.
		Slice[] columns = region.x.slices(bounds.x(), bounds.width());
		Slice[] rows = region.y.slices(bounds.y(), bounds.height());
		Matrix4f pose = graphics.pose().last().pose();
		BufferBuilder buffer = Tesselator.getInstance().begin(VertexFormat.Mode.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
		if (tint != 0)
			addSlices(buffer, pose, columns, rows, 0, tint);
		if (outline != 0)
			addSlices(buffer, pose, columns, rows, OUTLINE_V, outline);
		RenderSystem.setShaderTexture(0, TEXTURE);
		RenderSystem.setShader(GameRenderer::getPositionTexColorShader);
		RenderSystem.enableBlend();
		BufferUploader.drawWithShader(buffer.buildOrThrow());
		RenderSystem.disableBlend();
	}

	private record Axis(int start, int size, int stretch) {
		Slice[] slices(int origin, int length) {
			if (stretch == UNSLICED || size == length)
				return new Slice[] {new Slice(origin, origin + length, start, start + size)};

			// Trim identical texels on both sides of the stretch strip to preserve the edges of small values.
			int trim = Math.max(0, size - length);
			int trimLeading = trim / 2;
			int trimTrailing = trim - trimLeading;
			int leading = stretch - trimLeading;
			int trailing = size - stretch - 1 - trimTrailing;
			int centerStart = origin + leading;
			int centerEnd = origin + length - trailing;
			return new Slice[] {
				new Slice(origin, centerStart, start, start + leading),
				new Slice(centerStart, centerEnd, start + stretch, start + stretch + 1),
				new Slice(centerEnd, origin + length, start + size - trailing, start + size)
			};
		}
	}

	private record Slice(int start, int end, int textureStart, int textureEnd) {
		@Nullable
		Texels texels(int from, int to, int imageSize, int atlasSize) {
			int left = Math.max(start, from), right = Math.min(end, to);
			if (left >= right || textureStart >= textureEnd)
				return null;
			// Map the clipped, half-open screen interval through this quad's UVs to the actual pack resolution.
			long length = (long) end - start;
			long base = textureStart * length;
			int span = textureEnd - textureStart;
			long denominator = length * atlasSize;
			long first = (base + ((long) left - start) * span) * imageSize;
			long limit = (base + ((long) right - start) * span) * imageSize;
			return new Texels((int) (first / denominator), (int) Math.ceilDiv(limit, denominator));
		}
	}

	private static void addSlices(BufferBuilder buffer, Matrix4f pose, Slice[] columns, Slice[] rows, int offsetV, int tint) {
		for (Slice row : rows) {
			float v0 = (row.textureStart + offsetV) / (float) TEXTURE_HEIGHT;
			float v1 = (row.textureEnd + offsetV) / (float) TEXTURE_HEIGHT;
			for (Slice column : columns) {
				float u0 = column.textureStart / (float) TEXTURE_WIDTH;
				float u1 = column.textureEnd / (float) TEXTURE_WIDTH;
				buffer.addVertex(pose, column.start, row.start, 0).setUv(u0, v0).setColor(tint);
				buffer.addVertex(pose, column.start, row.end, 0).setUv(u0, v1).setColor(tint);
				buffer.addVertex(pose, column.end, row.end, 0).setUv(u1, v1).setColor(tint);
				buffer.addVertex(pose, column.end, row.start, 0).setUv(u1, v0).setColor(tint);
			}
		}
	}
}
