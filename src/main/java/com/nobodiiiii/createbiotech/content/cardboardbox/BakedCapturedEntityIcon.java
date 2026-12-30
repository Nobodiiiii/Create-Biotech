package com.nobodiiiii.createbiotech.content.cardboardbox;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector3fc;
import org.slf4j.Logger;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.logging.LogUtils;
import com.nobodiiiii.createbiotech.compat.iris.IrisRenderGroups;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicCubeGeometry;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalBodyBounds;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalSourceModelRenderer;
import com.nobodiiiii.createbiotech.entity.DevourerEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.SlimeBionicRenderer;
import com.nobodiiiii.createbiotech.foundation.render.ComponentBufferSource;
import com.nobodiiiii.createbiotech.foundation.render.EntityGeometry;
import com.nobodiiiii.createbiotech.foundation.render.EntityRenderHelper;
import com.nobodiiiii.createbiotech.foundation.render.SlimeShellRenderType;

import dev.engine_room.flywheel.lib.util.ShadersModHelper;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Baked captured entity geometry, either clipped to a box face or in full 3D.
 * <p>
 * The captured entity never ticks and renders with a pinned partial tick, so
 * the clipped vertex stream the live pipeline used to emit every frame is
 * frame-invariant in box-local space. It is captured once at bake time and
 * replayed here under the caller's current pose, which removes the per-frame
 * entity renderer traversal, clipping, and allocation churn entirely.
 * <p>
 * Vertices whose packed light equals {@link #LIGHT_SENTINEL} were lit by the
 * bake-time light argument and receive the frame's packed light on replay; any
 * other value (emissive layers using constant light) is kept as baked.
 */
public final class BakedCapturedEntityIcon {
	/**
	 * Passed as packed light while baking. Real packed light only carries
	 * multiples of 16 in its block/sky bytes, so this value cannot occur
	 * naturally and safely marks "replace with the frame's light".
	 */
	static final int LIGHT_SENTINEL = 0x00FE00FE;

	private static final Logger LOGGER = LogUtils.getLogger();
	private static final int FLOATS_PER_VERTEX = 8;
	private static final int INTS_PER_VERTEX = 3;
	// Replay only runs on the render thread, matching the rest of the icon
	// pipeline's static scratch usage.
	private static final Vector3f POSITION_SCRATCH = new Vector3f();
	private static final Vector3f NORMAL_SCRATCH = new Vector3f();

	private final RenderType[] renderTypes;
	private final int[] groupVertexEnds;
	private final float[] geometry;
	private final int[] attributes;
	@Nullable
	private int[] printColors;
	@Nullable
	private final EntityGeometry.Bounds bodyBounds;
	private final int[] quadParts;
	private final List<BodyPart> parts;

	private BakedCapturedEntityIcon(RenderType[] renderTypes, int[] groupVertexEnds, float[] geometry,
		int[] attributes, int[] quadParts, List<CapturedPart> captured) {
		this.renderTypes = renderTypes;
		this.groupVertexEnds = groupVertexEnds;
		this.geometry = geometry;
		this.attributes = attributes;
		this.quadParts = quadParts;
		this.bodyBounds = quadParts.length == 0 ? null : centerBody(geometry);
		this.parts = bodyBounds == null ? List.of() : measureParts(captured);
	}

	boolean isEmpty() {
		return renderTypes.length == 0;
	}

	/** Keep the complete model, centered horizontally with its lowest vertex on the floor. */
	public static BakedCapturedEntityIcon bakeBody(LivingEntity entity, boolean cultivation) {
		Builder builder = builder();
		try (CapturedEntityRenderTime.Scope ignored = CapturedEntityRenderTime.open()) {
			// A devourer already draws its own gel shell and never goes through mimic conversion.
			if (!cultivation || entity instanceof DevourerEntity)
				EntityRenderHelper.renderUnoriented(entity, new PoseStack(), builder, LIGHT_SENTINEL);
			else if (entity instanceof SlimeBionicEntity bionic)
				SlimeBionicRenderer.renderCultivationBody(bionic, builder, LIGHT_SENTINEL);
			else
				EntityRenderHelper.batch(() -> SurgicalSourceModelRenderer.renderCultivationBody(entity, builder, LIGHT_SENTINEL));
		}
		return builder.build(BuiltInRegistries.ENTITY_TYPE.getKey(entity.getType()).toString(), true);
	}

	/** Measure each part in the same pose as the vertices that will be replayed. */
	private List<BodyPart> measureParts(List<CapturedPart> captured) {
		int count = captured.size();
		EntityGeometry.Bounds[] bounds = new EntityGeometry.Bounds[count];
		for (int v = 0, i = 0; i < geometry.length; v++, i += FLOATS_PER_VERTEX) {
			int part = quadParts[v / 4];
			if (bounds[part] == null)
				bounds[part] = new EntityGeometry.Bounds();
			bounds[part].include(geometry[i], geometry[i + 1], geometry[i + 2]);
		}
		// Keep the quill's existing shell and envelope weights independent of growth order.
		double[] volumes = new double[count];
		BitSet shells = new BitSet(count);
		Vector3f normal = new Vector3f(), temp = new Vector3f();
		forEachShellTriangle((id, a, b, c) -> {
			var center = bounds[id];
			shells.set(id);
			normal.set(b).sub(a).cross(temp.set(c).sub(a));
			temp.set(center.centerX(), center.centerY(), center.centerZ()).sub(a);
			volumes[id] += Math.abs(normal.dot(temp)) / 6d;
		});
		// A hidden layer or the vertex limit can leave some requested streams empty.
		List<BodyPart> result = new ArrayList<>();
		int[] remap = new int[count];
		for (int i = 0; i < count; i++) {
			var b = bounds[i];
			if (b == null)
				continue;
			remap[i] = result.size();
			AABB box = new AABB(b.minX(), b.minY(), b.minZ(), b.maxX(), b.maxY(), b.maxZ());
			double volume = shells.get(i) ? volumes[i] : box.getXsize() * box.getYsize() * box.getZsize();
			CapturedPart part = captured.get(i);
			// Keep the native corner order and apply the same origin shift as centerBody.
			SlimeMimicCubeGeometry cube = part.cube < 0 ? null : new SlimeMimicCubeGeometry(part.source, part.cube,
				part.corners.stream().map(p -> p.subtract(bodyBounds.centerX(), bodyBounds.minY(), bodyBounds.centerZ())).toList());
			result.add(new BodyPart(box, part.accessory, part.accessory ? 0 : volume, part.growthVolume, cube));
		}
		for (int i = 0; i < quadParts.length; i++)
			quadParts[i] = remap[quadParts[i]];
		return List.copyOf(result);
	}

	private record CapturedPart(boolean accessory, double growthVolume, int source, int cube, List<Vec3> corners) {}

	public record BodyPart(AABB bounds, boolean accessory, double volume, double growthVolume,
		@Nullable SlimeMimicCubeGeometry cube) {}

	/** Only the quill needs effective dimensions. Growth and wall pressure retain the full mesh. */
	public GreenprintModelSize cultivationSize() {
		return new GreenprintModelSize(
			SurgicalBodyBounds.weightedSpan(parts, BodyPart::volume, p -> p.bounds.minX, p -> p.bounds.maxX, width()),
			SurgicalBodyBounds.weightedSpan(parts, BodyPart::volume, p -> p.bounds.minY, p -> p.bounds.maxY, height()),
			SurgicalBodyBounds.weightedSpan(parts, BodyPart::volume, p -> p.bounds.minZ, p -> p.bounds.maxZ, depth()));
	}

	public List<BodyPart> parts() {
		return parts;
	}

	@FunctionalInterface
	public interface ShellTriangleConsumer {
		/** Positions are reused for the next face. */
		void accept(int part, Vector3fc a, Vector3fc b, Vector3fc c);
	}

	/** Visit the actual gel surfaces in the baked pose, excluding the inner cubes and overlays. */
	public void forEachShellTriangle(ShellTriangleConsumer consumer) {
		if (bodyBounds == null)
			return;
		Vector3f a = new Vector3f(), b = new Vector3f(), c = new Vector3f(), d = new Vector3f();
		for (int group = 0; group < renderTypes.length; group++) {
			if (!SlimeShellRenderType.isShell(renderTypes[group]))
				continue;
			int start = group == 0 ? 0 : groupVertexEnds[group - 1];
			for (int v = start; v < groupVertexEnds[group]; v += 4) {
				readPosition(v, a);
				readPosition(v + 1, b);
				readPosition(v + 2, c);
				readPosition(v + 3, d);
				int part = quadParts[v / 4];
				consumer.accept(part, a, b, c);
				consumer.accept(part, a, c, d);
			}
		}
	}

	private void readPosition(int vertex, Vector3f point) {
		int i = vertex * FLOATS_PER_VERTEX;
		point.set(geometry[i], geometry[i + 1], geometry[i + 2]);
	}

	private static EntityGeometry.Bounds centerBody(float[] vertices) {
		EntityGeometry.Bounds bounds = new EntityGeometry.Bounds();
		for (int i = 0; i < vertices.length; i += FLOATS_PER_VERTEX)
			bounds.include(vertices[i], vertices[i + 1], vertices[i + 2]);
		if (!bounds.hasVertices() || !Float.isFinite(bounds.largestDimension()) || bounds.largestDimension() <= 0)
			throw new IllegalStateException("Missing or invalid captured body geometry");
		for (int i = 0; i < vertices.length; i += FLOATS_PER_VERTEX) {
			vertices[i] -= bounds.centerX();
			vertices[i + 1] -= bounds.minY();
			vertices[i + 2] -= bounds.centerZ();
		}
		return bounds;
	}

	public float span() {
		return Math.max(width(), depth());
	}

	/** Horizontal displacement removed by centerBody, in the entity's unrotated frame. */
	public Vec3 bodyCenterOffset() {
		return bodyBounds == null ? Vec3.ZERO : new Vec3(bodyBounds.centerX(), 0, bodyBounds.centerZ());
	}

	public float width() {
		return bodyBounds == null ? 0 : bodyBounds.sizeX();
	}

	public float depth() {
		return bodyBounds == null ? 0 : bodyBounds.sizeZ();
	}

	public float height() {
		return bodyBounds == null ? 0 : bodyBounds.sizeY();
	}

	EntityGeometry.Bounds projectedBounds(Matrix4f transform) {
		EntityGeometry.Bounds bounds = new EntityGeometry.Bounds();
		Vector3f point = new Vector3f();
		for (int i = 0; i < geometry.length; i += FLOATS_PER_VERTEX) {
			transform.transformPosition(geometry[i], geometry[i + 1], geometry[i + 2], point);
			bounds.include(point);
		}
		return bounds;
	}

	void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		render(poseStack, buffer, packedLight, null);
	}

	/** Only a flattened print needs its original relief when the pack lights it as a single plane. */
	void renderOnSurface(PoseStack poseStack, MultiBufferSource buffer, int packedLight) {
		boolean shadePrint = bodyBounds == null && ShadersModHelper.isShaderPackInUse()
			&& !ShadersModHelper.isRenderingShadowPass();
		render(poseStack, buffer, packedLight, null, shadePrint ? printColors() : null);
	}

	private int[] printColors() {
		if (printColors != null)
			return printColors;
		// The same cached icon can also appear in the GUI or be reused after a shader toggle.
		int[] colors = new int[attributes.length / INTS_PER_VERTEX];
		for (int v = 0; v < colors.length; v++) {
			int attr = v * INTS_PER_VERTEX;
			int normal = v * FLOATS_PER_VERTEX + 5;
			int argb = Integer.rotateRight(attributes[attr], 8);
			colors[v] = attributes[attr + 1] == LIGHT_SENTINEL
				? CapturedEntityBoxIconRenderer.shadePrint(argb, geometry[normal], geometry[normal + 1], geometry[normal + 2])
				: argb;
		}
		return printColors = colors;
	}

	@FunctionalInterface
	public interface Deformation {
		default boolean visible(int part) {
			return true;
		}

		/** The position is scratch space. Never retain it between vertices. */
		void apply(int part, Vector3f position);
	}

	public void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
		@Nullable Deformation deformation) {
		render(poseStack, buffer, packedLight, deformation, null);
	}

	private void render(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
		@Nullable Deformation deformation, @Nullable int[] surfaceColors) {
		if (isEmpty())
			return;

		// Both flattened icons and deformable bodies replay materials in capture order.
		boolean startedGroup = renderTypes.length > 1 && IrisRenderGroups.maybeStartGroup(buffer);
		try {
			replay(poseStack, buffer, packedLight, deformation, surfaceColors);
		} finally {
			if (startedGroup)
				IrisRenderGroups.endGroup(buffer);
		}
	}

	private void replay(PoseStack poseStack, MultiBufferSource buffer, int packedLight,
		@Nullable Deformation deformation, @Nullable int[] surfaceColors) {
		PoseStack.Pose pose = poseStack.last();
		Matrix4f matrix = pose.pose();
		if (surfaceColors != null) {
			// The shader should apply sunlight and received shadows to the paper, not shade the body twice.
			var face = CapturedEntityBoxIconRenderer.ICON_FACE;
			pose.transformNormal(face.getStepX(), face.getStepY(), face.getStepZ(), NORMAL_SCRATCH);
		}
		int vertex = 0;
		for (int group = 0; group < renderTypes.length; group++) {
			RenderType type = renderTypes[group];
			boolean shell = bodyBounds != null && SlimeShellRenderType.isShell(type);
			if (shell && ShadersModHelper.isRenderingShadowPass()) {
				vertex = groupVertexEnds[group];
				continue;
			}
			VertexConsumer consumer = shell ? SlimeShellRenderType.buffer(buffer, type) : buffer.getBuffer(type);
			for (int end = groupVertexEnds[group]; vertex < end; vertex++) {
				// Skip whole faces, including the core and all surface layers of a dormant part.
				if (deformation != null && (vertex & 3) == 0 && !deformation.visible(quadParts[vertex / 4])) {
					vertex += 3;
					continue;
				}
				int floatBase = vertex * FLOATS_PER_VERTEX;
				int intBase = vertex * INTS_PER_VERTEX;
				POSITION_SCRATCH.set(geometry[floatBase], geometry[floatBase + 1], geometry[floatBase + 2]);
				if (deformation != null)
					deformation.apply(quadParts[vertex / 4], POSITION_SCRATCH);
				matrix.transformPosition(POSITION_SCRATCH);
				if (surfaceColors == null)
					pose.transformNormal(geometry[floatBase + 5], geometry[floatBase + 6], geometry[floatBase + 7],
						NORMAL_SCRATCH);
				int color = surfaceColors == null ? Integer.rotateRight(attributes[intBase], 8) : surfaceColors[vertex];
				int light = attributes[intBase + 1];
				consumer.addVertex(POSITION_SCRATCH.x(), POSITION_SCRATCH.y(), POSITION_SCRATCH.z(),
					color, geometry[floatBase + 3], geometry[floatBase + 4],
					attributes[intBase + 2], light == LIGHT_SENTINEL ? packedLight : light,
					NORMAL_SCRATCH.x(), NORMAL_SCRATCH.y(), NORMAL_SCRATCH.z());
			}
		}
	}

	static Builder builder() {
		return new Builder();
	}

	static final class Builder implements ComponentBufferSource {
		private static final int MAX_VERTICES = 65_536;
		private static final int INITIAL_VERTEX_CAPACITY = 256;

		private final Map<RenderType, VertexStore> stores = new LinkedHashMap<>();
		private final List<CapturedPart> captured = new ArrayList<>();
		private int source;
		private int totalVertices;
		private boolean truncated;

		private Builder() {
		}

		@Override
		public void beginSource(int source) {
			this.source = source;
		}

		@Override
		public MultiBufferSource nextComponent(double volume, int cube, List<Vec3> corners) {
			int part = captured.size();
			captured.add(new CapturedPart(false, volume, source, cube, corners));
			return type -> partTarget(type, part);
		}

		@Override
		public VertexConsumer getBuffer(RenderType type) {
			// Standalone equipment and renderers without surgical geometry have no component id.
			int part = captured.size();
			captured.add(new CapturedPart(true, 0, source, -1, List.of()));
			return partTarget(type, part);
		}

		private VertexConsumer partTarget(RenderType type, int part) {
			VertexStore store = store(SlimeShellRenderType.baseMaterial(type));
			store.starts.add(new PartStart(store.vertices / 4, part));
			return store;
		}

		private record PartStart(int quad, int part) {}

		VertexConsumer target(RenderType renderType) {
			return store(renderType);
		}

		private VertexStore store(RenderType renderType) {
			return stores.computeIfAbsent(renderType, type -> new VertexStore());
		}

		BakedCapturedEntityIcon build(String iconId) {
			return build(iconId, false);
		}

		private BakedCapturedEntityIcon build(String iconId, boolean fullBody) {
			List<Map.Entry<RenderType, VertexStore>> groups = new ArrayList<>();
			int vertexTotal = 0;
			for (Map.Entry<RenderType, VertexStore> entry : stores.entrySet()) {
				int vertices = entry.getValue()
					.completeQuadVertices();
				if (vertices == 0)
					continue;
				groups.add(entry);
				vertexTotal += vertices;
			}

			if (fullBody && vertexTotal == 0)
				throw new IllegalStateException("Missing captured body geometry for " + iconId);
			RenderType[] renderTypes = new RenderType[groups.size()];
			int[] groupVertexEnds = new int[groups.size()];
			float[] geometry = new float[vertexTotal * FLOATS_PER_VERTEX];
			int[] attributes = new int[vertexTotal * INTS_PER_VERTEX];
			int[] parts = new int[fullBody ? vertexTotal / 4 : 0];
			int vertexOffset = 0;
			for (int group = 0; group < groups.size(); group++) {
				Map.Entry<RenderType, VertexStore> entry = groups.get(group);
				VertexStore store = entry.getValue();
				int vertices = store.completeQuadVertices();
				System.arraycopy(store.geometry, 0, geometry, vertexOffset * FLOATS_PER_VERTEX,
					vertices * FLOATS_PER_VERTEX);
				System.arraycopy(store.attributes, 0, attributes, vertexOffset * INTS_PER_VERTEX,
					vertices * INTS_PER_VERTEX);
				if (fullBody) {
					int end = vertices / 4;
					for (int i = store.starts.size() - 1; i >= 0; i--) {
						PartStart start = store.starts.get(i);
						Arrays.fill(parts, vertexOffset / 4 + start.quad(), vertexOffset / 4 + end, start.part());
						end = start.quad();
					}
				}
				vertexOffset += vertices;
				renderTypes[group] = entry.getKey();
				groupVertexEnds[group] = vertexOffset;
			}

			if (truncated)
				LOGGER.warn("Captured entity icon for {} exceeded {} vertices and was truncated", iconId, MAX_VERTICES);
			return new BakedCapturedEntityIcon(renderTypes, groupVertexEnds, geometry, attributes,
				parts, captured);
		}

		/**
		 * Records the canonical per-vertex call sequence produced by the face
		 * clipping consumer; a vertex is committed by its trailing setNormal.
		 * Truncation may strand a partial quad, so readers use
		 * {@link #completeQuadVertices()} to keep primitive alignment.
		 */
		private final class VertexStore implements VertexConsumer {
			private final List<PartStart> starts = new ArrayList<>();
			private float[] geometry = new float[INITIAL_VERTEX_CAPACITY * FLOATS_PER_VERTEX];
			private int[] attributes = new int[INITIAL_VERTEX_CAPACITY * INTS_PER_VERTEX];
			private int vertices;
			private float x;
			private float y;
			private float z;
			private float u;
			private float v;
			private int color;
			private int light;
			private int overlay;

			private int completeQuadVertices() {
				return vertices - vertices % 4;
			}

			@Override
			public VertexConsumer addVertex(float x, float y, float z) {
				this.x = x;
				this.y = y;
				this.z = z;
				u = 0.0f;
				v = 0.0f;
				color = 0xFFFFFFFF;
				light = 0;
				overlay = 0;
				return this;
			}

			@Override
			public VertexConsumer setColor(int red, int green, int blue, int alpha) {
				color = (red & 0xFF) << 24 | (green & 0xFF) << 16 | (blue & 0xFF) << 8 | alpha & 0xFF;
				return this;
			}

			@Override
			public VertexConsumer setUv(float u, float v) {
				this.u = u;
				this.v = v;
				return this;
			}

			@Override
			public VertexConsumer setUv1(int u, int v) {
				overlay = u | v << 16;
				return this;
			}

			@Override
			public VertexConsumer setUv2(int u, int v) {
				light = u | v << 16;
				return this;
			}

			@Override
			public VertexConsumer setNormal(float normalX, float normalY, float normalZ) {
				if (totalVertices >= MAX_VERTICES) {
					truncated = true;
					return this;
				}

				ensureCapacity(vertices + 1);
				int floatBase = vertices * FLOATS_PER_VERTEX;
				geometry[floatBase] = x;
				geometry[floatBase + 1] = y;
				geometry[floatBase + 2] = z;
				geometry[floatBase + 3] = u;
				geometry[floatBase + 4] = v;
				geometry[floatBase + 5] = normalX;
				geometry[floatBase + 6] = normalY;
				geometry[floatBase + 7] = normalZ;
				int intBase = vertices * INTS_PER_VERTEX;
				attributes[intBase] = color;
				attributes[intBase + 1] = light;
				attributes[intBase + 2] = overlay;
				vertices++;
				totalVertices++;
				return this;
			}

			private void ensureCapacity(int requiredVertices) {
				if (requiredVertices * FLOATS_PER_VERTEX <= geometry.length)
					return;

				int capacity = Math.min(MAX_VERTICES, Math.max(requiredVertices, vertices * 2));
				float[] expandedGeometry = new float[capacity * FLOATS_PER_VERTEX];
				System.arraycopy(geometry, 0, expandedGeometry, 0, vertices * FLOATS_PER_VERTEX);
				geometry = expandedGeometry;
				int[] expandedAttributes = new int[capacity * INTS_PER_VERTEX];
				System.arraycopy(attributes, 0, expandedAttributes, 0, vertices * INTS_PER_VERTEX);
				attributes = expandedAttributes;
			}
		}
	}
}
