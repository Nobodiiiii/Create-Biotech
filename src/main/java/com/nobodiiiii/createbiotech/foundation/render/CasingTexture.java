package com.nobodiiiii.createbiotech.foundation.render;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.client.CBSpriteShifts;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllSpriteShifts;
import com.simibubi.create.CreateClient;
import com.simibubi.create.content.decoration.encasing.CasingConnectivity;
import com.simibubi.create.foundation.block.connected.CTSpriteShiftEntry;
import com.simibubi.create.foundation.block.connected.CTType;
import com.simibubi.create.foundation.model.BakedQuadHelper;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.client.model.data.ModelData;

/** A casing's connected atlas sheet, or its particle sprite when it has no registered sheet. */
public record CasingTexture(TextureAtlasSprite sprite, @Nullable CTType type) {

	public static CasingTexture of(Block casing, Direction face) {
		CTSpriteShiftEntry shift = shift(casing, face);
		if (shift != null)
			return new CasingTexture(shift.getTarget(), shift.getType());
		TextureAtlasSprite particle = Minecraft.getInstance().getBlockRenderer()
			.getBlockModel(casing.defaultBlockState()).getParticleIcon(ModelData.EMPTY);
		return new CasingTexture(particle, null);
	}

	@Nullable
	private static CTSpriteShiftEntry shift(Block casing, Direction face) {
		if (casing == AllBlocks.ITEM_VAULT.get()) {
			return switch (face) {
				case UP -> AllSpriteShifts.VAULT_TOP.get(false);
				case DOWN -> AllSpriteShifts.VAULT_BOTTOM.get(false);
				case NORTH, SOUTH -> AllSpriteShifts.VAULT_FRONT.get(false);
				case EAST, WEST -> AllSpriteShifts.VAULT_SIDE.get(false);
			};
		}
		boolean side = face.getAxis().isHorizontal();
		if (casing == CBBlocks.EXPLOSION_PROOF_CASING.get())
			return side ? CBSpriteShifts.EXPLOSION_PROOF_CASING_SIDE : CBSpriteShifts.EXPLOSION_PROOF_CASING;
		if (casing == AllBlocks.RAILWAY_CASING.get())
			return side ? AllSpriteShifts.RAILWAY_CASING_SIDE : AllSpriteShifts.RAILWAY_CASING;
		CasingConnectivity.Entry entry = CreateClient.CASING_CONNECTIVITY.get(casing.defaultBlockState());
		return entry == null ? null : entry.getCasing();
	}

	/** Converts coordinates in a single 16px tile to FaceBakery's 0–16 sprite coordinates. */
	float[] atlasUv(int tile, float u0, float v0, float u1, float v1) {
		int sheet = type == null ? 1 : type.getSheetSize();
		int x = tile % sheet * 16;
		int y = tile / sheet * 16;
		return new float[] { (x + u0) / sheet, (y + v0) / sheet, (x + u1) / sheet, (y + v1) / sheet };
	}

	/** Maps the original face's UV orientation onto one casing tile. */
	public BakedQuad retexture(BakedQuad quad, int tile) {
		int[] vertices = quad.getVertices().clone();
		float minU = Float.POSITIVE_INFINITY, minV = Float.POSITIVE_INFINITY;
		float maxU = Float.NEGATIVE_INFINITY, maxV = Float.NEGATIVE_INFINITY;
		for (int vertex = 0; vertex < 4; vertex++) {
			float u = BakedQuadHelper.getU(vertices, vertex);
			float v = BakedQuadHelper.getV(vertices, vertex);
			minU = Math.min(minU, u);
			minV = Math.min(minV, v);
			maxU = Math.max(maxU, u);
			maxV = Math.max(maxV, v);
		}
		if (minU == maxU || minV == maxV)
			return quad;

		int sheet = type == null ? 1 : type.getSheetSize();
		for (int vertex = 0; vertex < 4; vertex++) {
			float u = (BakedQuadHelper.getU(vertices, vertex) - minU) / (maxU - minU);
			float v = (BakedQuadHelper.getV(vertices, vertex) - minV) / (maxV - minV);
			// Keep sampling just inside the selected tile.
			u = (tile % sheet + 0.001f + u * 0.998f) / sheet;
			v = (tile / sheet + 0.001f + v * 0.998f) / sheet;
			BakedQuadHelper.setU(vertices, vertex, sprite.getU(u));
			BakedQuadHelper.setV(vertices, vertex, sprite.getV(v));
		}
		return new BakedQuad(vertices, -1, quad.getDirection(), sprite, quad.isShade(), quad.hasAmbientOcclusion());
	}
}
