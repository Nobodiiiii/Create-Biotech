package com.nobodiiiii.createbiotech.content.largeculturechamber;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;
import com.nobodiiiii.createbiotech.registry.CBConfigs;

import net.minecraft.ChatFormatting;
import net.minecraft.core.Vec3i;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Interior dimensions in blocks, measured from the rendered glass, deck and lid. */
public final class ChamberSpace {
	// Each pane is seven pixels in from the footprint. The lid starts ten pixels below the top.
	private static final float PANE_INSET = 7 / 16f;
	private static final float LID_INSET = 10 / 16f;
	private static final float DECK_HEIGHT = 1;
	static final float CLEARANCE = 1 / 512f;
	static final float FLOOR = DECK_HEIGHT + CLEARANCE;
	// The 2 px panels slide 1 px below the deck, leaving 7 px above the lining of part_4.
	static final float WELL_FLOOR = 6 / 16f + CLEARANCE;
	static final float WELL_HEIGHT = 13 / 16f - CLEARANCE - WELL_FLOOR;

	private ChamberSpace() {}

	static boolean contains(AABB shell, Vec3 feet) {
		return feet.x >= shell.minX + PANE_INSET && feet.x <= shell.maxX - PANE_INSET
			&& feet.z >= shell.minZ + PANE_INSET && feet.z <= shell.maxZ - PANE_INSET
			&& feet.y >= shell.minY + DECK_HEIGHT - CLEARANCE && feet.y < shell.maxY - LID_INSET;
	}

	/** Preserve every axis that already fits. Leave a small gap around compressed axes. */
	static float packingScale(float extent) {
		return extent > 1 ? (1 - 2 * CLEARANCE) / extent : 1;
	}

	record Fit(boolean turned, boolean oversized, boolean tooLarge) {}

	/** Prefer the holder. Only turn when a horizontal limit is exceeded and the other pose reduces pressure. */
	static Fit fit(GreenprintModelSize size, ChamberDimensions chamber, boolean demonstration) {
		float width = chamber.width() - 2 * PANE_INSET;
		float depth = chamber.depth() - 2 * PANE_INSET;
		float height = chamber.height() - DECK_HEIGHT - LID_INSET;
		double forward = Math.max(size.width() / (double) width, size.depth() / (double) depth);
		double sideways = Math.max(size.depth() / (double) width, size.width() / (double) depth);
		boolean turned = forward > 1 && sideways < forward;
		double ratio = Math.max(turned ? sideways : forward, size.height() / (double) height);
		var config = CBConfigs.SERVER.largeCultureChamber;
		double burst = demonstration ? config.burstRatio.getDefault() : config.burstRatio.get();
		double limit = demonstration ? config.maxGrowthRatio.getDefault() : config.maxGrowthRatio.get();
		return new Fit(turned, ratio > burst, ratio > Math.max(burst, limit));
	}

	public static MutableComponent safeSizeHint(@Nullable GreenprintModelSize size) {
		String key = "create_biotech.tooltip.greenprint.";
		if (size == null)
			return Component.translatable(key + "missing_size").withStyle(ChatFormatting.YELLOW);
		Vec3i min = minimumSafeSize(size);
		if (min == null)
			return Component.translatable(key + "no_safe_size").withStyle(ChatFormatting.RED);
		Component value = Component.literal(min.getX() + "×" + min.getY() + "×" + min.getZ()).withStyle(ChatFormatting.AQUA);
		return Component.translatable(key + "safe_size", value).withStyle(ChatFormatting.GRAY);
	}

	/** Smallest buildable exterior that can box this body, in width, height, depth order. */
	@Nullable
	public static Vec3i minimumSafeSize(GreenprintModelSize size) {
		ChamberDimensions min = ChamberDimensions.STANDARD;
		var config = CBConfigs.SERVER.largeCultureChamber;
		boolean loaded = CBConfigs.SERVER_SPEC.isLoaded();
		double burst = loaded ? config.burstRatio.get() : config.burstRatio.getDefault();
		int limit = loaded ? config.maxChamberSize.get() : config.maxChamberSize.getDefault();
		int width = safeSpan(size.width(), 2 * PANE_INSET, min.width(), burst);
		int height = safeSpan(size.height(), DECK_HEIGHT + LID_INSET, min.height(), burst);
		int depth = safeSpan(size.depth(), 2 * PANE_INSET, min.depth(), burst);
		if (Math.max(height, Math.max(width, depth)) > limit)
			return null;
		return new Vec3i(width, height, depth);
	}

	private static int safeSpan(float extent, float inset, int minimum, double burst) {
		return Math.max(minimum, (int) Math.ceil(extent / burst + inset));
	}

	/** While packing, measure to the nearer pane as the body slides toward the hatch. */
	static float wall(int blocks, float shift) {
		return blocks * .5f - PANE_INSET - CLEARANCE - Math.abs(shift);
	}

	static float maxHeight(ChamberDimensions chamber) {
		return chamber.height() - DECK_HEIGHT - LID_INSET - 2 * CLEARANCE;
	}

	/** Solve d / sqrt(1 + k*d²) at the outermost point of the current pose, once per axis. */
	static float pressure(float extent, float limit) {
		if (extent <= limit)
			return 0;
		return (float) (1 / ((double) limit * limit) - 1 / ((double) extent * extent));
	}

	/** Every layer shares the same curve. Its slope decreases with distance from the center or floor. */
	static float press(float coordinate, float pressure, float extension) {
		if (pressure == 0 || extension >= 1)
			return coordinate;
		double d = coordinate;
		double pressed = d / Math.sqrt(1 + pressure * d * d);
		return (float) (pressed + (d - pressed) * extension);
	}
}
