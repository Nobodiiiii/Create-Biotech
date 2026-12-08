package com.nobodiiiii.createbiotech.client;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachCasingPacket;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachDimensions;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachRoom;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStomachSpace;
import com.nobodiiiii.createbiotech.foundation.render.CasingTexture;
import com.simibubi.create.foundation.block.connected.CTType;
import com.simibubi.create.foundation.block.connected.SimpleCTBehaviour;

import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.SectionPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.BlockAndTintGetter;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.model.BakedModelWrapper;
import net.neoforged.neoforge.client.model.data.ModelData;
import net.neoforged.neoforge.client.model.data.ModelProperty;
import net.neoforged.neoforge.event.level.LevelEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class FrogStomachWallModel extends BakedModelWrapper<BakedModel> {
	private static final ModelProperty<WallFace> WALL_FACE = new ModelProperty<>();
	private static final SimpleCTBehaviour CONNECTIONS = new SimpleCTBehaviour(null);
	private static volatile RoomCasings roomCasings;

	private final Map<CasingFace, CasingTexture> textures = new ConcurrentHashMap<>();
	private final Map<WallFace, List<BakedQuad>> faces = new ConcurrentHashMap<>();

	public FrogStomachWallModel(BakedModel originalModel) {
		super(originalModel);
	}

	@Override
	public ModelData getModelData(BlockAndTintGetter view, BlockPos pos, BlockState state, ModelData data) {
		RoomCasings casings = roomCasings;
		if (casings == null || (view instanceof Level level && level != casings.level()))
			return data;
		FrogStomachRoom room = findRoom(casings, pos);
		int width = room == null ? casings.width() : room.width();
		Block casing = casings.blocks().get(FrogStomachSpace.spaceIndexAt(pos, width));
		if (casing == null)
			return data;
		int height = room == null ? casings.height() : room.height();
		BlockPos local = room == null ? FrogStomachSpace.localPos(pos, width, height) : pos.subtract(room.origin());
		Direction face = insideFace(local, width - 1, height - 1);
		if (face == null)
			return data;

		CasingFace material = new CasingFace(casing, face);
		CTType type = texture(material).type();
		int tile = type == null ? 0 : type.getTextureIndex(
			CONNECTIONS.buildContext(view, pos, state, face, type.getContextRequirement()));
		return data.derive().with(WALL_FACE, new WallFace(material, tile)).build();
	}

	@Nullable
	public static Block casingAt(BlockGetter view, BlockPos pos) {
		RoomCasings casings = roomCasings;
		if (casings == null || (view instanceof Level level && level != casings.level()))
			return null;
		FrogStomachRoom room = findRoom(casings, pos);
		int width = room == null ? casings.width() : room.width();
		return casings.blocks().get(FrogStomachSpace.spaceIndexAt(pos, width));
	}

	@Nullable
	private static FrogStomachRoom findRoom(RoomCasings casings, BlockPos pos) {
		FrogStomachClientLighting lighting = FrogStomachClientLighting.forLevel(casings.level());
		return lighting == null ? null : lighting.roomAt(pos);
	}

	@Override
	public TextureAtlasSprite getParticleIcon(ModelData data) {
		WallFace face = data.get(WALL_FACE);
		if (face == null)
			return super.getParticleIcon(data);
		return Minecraft.getInstance().getBlockRenderer().getBlockModel(face.material().casing().defaultBlockState())
			.getParticleIcon(ModelData.EMPTY);
	}

	@Override
	public List<BakedQuad> getQuads(@Nullable BlockState state, @Nullable Direction side, RandomSource random,
		ModelData data, @Nullable RenderType renderType) {
		List<BakedQuad> quads = super.getQuads(state, side, random, data, renderType);
		WallFace face = data.get(WALL_FACE);
		if (face == null || face.material().direction() != side || quads.isEmpty())
			return quads;
		return faces.computeIfAbsent(face, key -> quads.stream()
			.map(quad -> texture(key.material()).retexture(quad, key.tile())).toList());
	}

	private CasingTexture texture(CasingFace face) {
		return textures.computeIfAbsent(face, key -> CasingTexture.of(key.casing(), key.direction()));
	}

	@Nullable
	private static Direction insideFace(@Nullable BlockPos local, int edge, int top) {
		if (local == null)
			return null;
		int x = local.getX();
		int y = local.getY();
		int z = local.getZ();
		if (y == 0 || y == top)
			return x > 0 && x < edge && z > 0 && z < edge ? (y == 0 ? Direction.UP : Direction.DOWN) : null;
		if (x > 0 && x < edge) {
			if (z == 0)
				return Direction.SOUTH;
			if (z == edge)
				return Direction.NORTH;
		}
		if (z > 0 && z < edge) {
			if (x == 0)
				return Direction.EAST;
			if (x == edge)
				return Direction.WEST;
		}
		return null;
	}

	public static void update(ClientLevel level, FrogStomachCasingPacket packet) {
		if (!level.dimension().equals(FrogStomachDimensions.FROG_STOMACH))
			return;
		RoomCasings casings = roomCasings;
		if (casings == null || casings.level() != level) {
			casings = new RoomCasings(level, FrogStomachSpace.width(), FrogStomachSpace.height(),
				new ConcurrentHashMap<>());
			roomCasings = casings;
		}
		Block casing = packet.casing() == null ? null : BuiltInRegistries.BLOCK.getOptional(packet.casing()).orElse(null);
		Block previous = casing == null ? casings.blocks().remove(packet.room())
			: casings.blocks().put(packet.room(), casing);
		if (previous == casing)
			return;

		FrogStomachClientLighting lighting = FrogStomachClientLighting.forLevel(level);
		FrogStomachRoom room = lighting == null ? null : lighting.room(packet.room());
		BlockPos origin = room == null ? FrogStomachSpace.origin(packet.room()) : room.origin();
		int minX = origin.getX(), minY = origin.getY(), minZ = origin.getZ();
		int width = room == null ? casings.width() : room.width();
		int height = room == null ? casings.height() : room.height();
		int maxX = minX + width - 1, maxY = minY + height - 1;
		int maxZ = minZ + width - 1;
		LevelRenderer renderer = Minecraft.getInstance().levelRenderer;
		markSectionsDirty(renderer, minX, minY, minZ, minX, maxY, maxZ);
		markSectionsDirty(renderer, maxX, minY, minZ, maxX, maxY, maxZ);
		markSectionsDirty(renderer, minX, minY, minZ, maxX, maxY, minZ + 4);
		markSectionsDirty(renderer, minX, minY, maxZ - 7, maxX, maxY, maxZ);
		markSectionsDirty(renderer, minX, minY, minZ, maxX, minY, maxZ);
		markSectionsDirty(renderer, minX, maxY, minZ, maxX, maxY, maxZ);
	}

	private static void markSectionsDirty(LevelRenderer renderer, int minX, int minY, int minZ,
		int maxX, int maxY, int maxZ) {
		// Connected faces read one block beyond the rendered section.
		int lastX = SectionPos.blockToSectionCoord(maxX + 1);
		int lastY = SectionPos.blockToSectionCoord(maxY + 1);
		int lastZ = SectionPos.blockToSectionCoord(maxZ + 1);
		for (int x = SectionPos.blockToSectionCoord(minX - 1); x <= lastX; x++)
			for (int y = SectionPos.blockToSectionCoord(minY - 1); y <= lastY; y++)
				for (int z = SectionPos.blockToSectionCoord(minZ - 1); z <= lastZ; z++)
					renderer.setSectionDirty(x, y, z);
	}

	@SubscribeEvent
	public static void onLevelUnload(LevelEvent.Unload event) {
		RoomCasings casings = roomCasings;
		if (casings != null && event.getLevel() == casings.level())
			roomCasings = null;
	}

	private record RoomCasings(ClientLevel level, int width, int height, Map<Long, Block> blocks) {}

	private record CasingFace(Block casing, Direction direction) {}

	private record WallFace(CasingFace material, int tile) {}
}
