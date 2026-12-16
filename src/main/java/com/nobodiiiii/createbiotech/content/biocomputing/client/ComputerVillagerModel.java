package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.io.IOException;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.jetbrains.annotations.Nullable;

import com.google.common.cache.Cache;
import com.google.common.cache.CacheBuilder;
import com.google.gson.JsonParseException;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity.VillagerAppearance;

import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.metadata.animation.VillagerMetaDataSection;
import net.minecraft.client.resources.metadata.animation.VillagerMetaDataSection.Hat;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.neoforged.neoforge.client.model.data.ModelData;

/** One set of templates and shared appearance meshes per resource reload. */
final class ComputerVillagerModel {
	private static final String ROOT = "entity/villager/";
	private static final ResourceLocation BASE = ResourceLocation.withDefaultNamespace(ROOT + "villager");
	private static final String[] BADGES = { "stone", "iron", "gold", "emerald", "diamond" };

	private final List<BakedQuad> body;
	private final List<BakedQuad> arms;
	private final Map<ResourceLocation, Layer> layers = new HashMap<>();
	private final Cache<Key, VillagerMesh> meshes = CacheBuilder.newBuilder().maximumSize(256).build();

	ComputerVillagerModel(BakedModel body, BakedModel arms, Map<ResourceLocation, TextureAtlasSprite> sprites,
		ResourceManager resources) {
		this.body = body.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null);
		this.arms = arms.getQuads(null, null, RandomSource.create(0), ModelData.EMPTY, null);
		sprites.forEach((id, sprite) -> {
			if (id.getPath().startsWith(ROOT))
				layers.put(id, Layer.read(sprite, hat(resources, id)));
		});
	}

	List<BakedQuad> quads(VillagerAppearance appearance, Direction facing, DoubleBlockHalf half) {
		VillagerMesh mesh = meshes.asMap().computeIfAbsent(new Key(appearance, facing), this::bake);
		return half == DoubleBlockHalf.LOWER ? mesh.lower() : mesh.upper();
	}

	private VillagerMesh bake(Key key) {
		VillagerAppearance appearance = key.appearance();
		Layer base = layers.get(BASE);
		if (base == null)
			return new VillagerMesh(List.of(), List.of());

		// VillagerProfessionLayer keeps the registry namespace when resolving modded skins.
		Layer type = layers.get(appearance.type().withPrefix(ROOT + "type/"));
		if (type == null)
			type = layers.get(ResourceLocation.withDefaultNamespace(ROOT + "type/plains"));
		Layer profession = appearance.profession() == null ? null
			: layers.get(appearance.profession().withPrefix(ROOT + "profession/"));

		List<Layer> stack = new ArrayList<>(4);
		stack.add(base);
		if (type != null)
			stack.add(type);
		if (profession != null) {
			stack.add(profession);
			if (appearance.level() > 0) {
				Layer level = layers.get(ResourceLocation.withDefaultNamespace(
					ROOT + "profession_level/" + BADGES[appearance.level() - 1]));
				if (level != null)
					stack.add(level);
			}
		}
		boolean hideTypeHead = profession != null && type != null && (profession.hat == Hat.FULL
			|| profession.hat == Hat.PARTIAL && type.hat == Hat.FULL);
		return VillagerMesh.bake(body, arms, new Skin(stack, hideTypeHead ? type : null),
			key.facing(), appearance.baby());
	}

	private static Hat hat(ResourceManager resources, ResourceLocation id) {
		var file = resources.getResource(id.withPath(path -> "textures/" + path + ".png"));
		if (file.isPresent()) {
			try {
				return file.get().metadata().getSection(VillagerMetaDataSection.SERIALIZER)
					.map(VillagerMetaDataSection::getHat).orElse(Hat.NONE);
			} catch (IOException | JsonParseException ignored) {
				// Missing or unreadable hat metadata has vanilla's default visibility.
			}
		}
		return Hat.NONE;
	}

	private record Key(VillagerAppearance appearance, Direction facing) {}

	// Snapshot coverage before workers start. A reload may close the original native images.
	private record Layer(TextureAtlasSprite sprite, Hat hat, BitSet opaque) {
		static Layer read(TextureAtlasSprite sprite, Hat hat) {
			int width = sprite.contents().width();
			int height = sprite.contents().height();
			BitSet opaque = new BitSet(width * height);
			for (int y = 0; y < height; y++)
				for (int x = 0; x < width; x++)
					if ((sprite.getPixelRGBA(0, x, y) >>> 24) >= 26) // cutout shader threshold
						opaque.set(y * width + x);
			return new Layer(sprite, hat, opaque);
		}

		boolean covers(int u, int v, int size) {
			int w = sprite.contents().width();
			int h = sprite.contents().height();
			return opaque.get(((2 * v + 1) * h / (2 * size)) * w + (2 * u + 1) * w / (2 * size));
		}
	}

	/** Select one visible sprite per texel, so clothing and badges never share coplanar faces. */
	static final class Skin {
		final int scale;
		private final List<Layer> stack;
		@Nullable
		private final Layer hidden;

		Skin(List<Layer> stack, @Nullable Layer hidden) {
			this.stack = stack;
			this.hidden = hidden;
			// Keep coverage work bounded for very large packs. UVs always sample the full sprite.
			int width = stack.stream().mapToInt(layer -> layer.sprite.contents().width()).max().orElse(64);
			scale = Math.clamp(width / 64, 1, 8);
		}

		@Nullable
		TextureAtlasSprite visible(int u, int v) {
			boolean head = v < 18 * scale || (u >= 30 * scale && v >= 47 * scale);
			for (int i = stack.size() - 1; i >= 0; i--) {
				Layer layer = stack.get(i);
				if ((!head || layer != hidden) && layer.covers(u, v, 64 * scale))
					return layer.sprite;
			}
			return null;
		}
	}
}
