package com.nobodiiiii.createbiotech.content.experience;

import com.nobodiiiii.createbiotech.content.squidprinter.EnchantmentBookCopyItem;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class ExperienceHelper {

	private ExperienceHelper() {
	}

	public static int nuggetsToXp(int nuggets) {
		return Math.max(0, nuggets) * ExperienceConstants.xpPerNugget();
	}

	public static int xpToNuggets(int xp) {
		return Math.max(0, xp) / ExperienceConstants.xpPerNugget();
	}

	public static int sumStoredEnchantmentLevels(ItemStack copyStack) {
		return EnchantmentBookCopyItem.sumStoredEnchantmentLevels(copyStack);
	}

	public static int drainPlayerExperience(Player player, int maxAmount) {
		if (maxAmount <= 0 || player.isCreative() || player.isSpectator())
			return 0;
		long before = currentExperience(player);
		int requested = Math.clamp(before, 0, maxAmount);
		if (requested == 0)
			return 0;
		player.giveExperiencePoints(-requested);
		// NeoForge listeners may reduce or cancel the withdrawal.
		return Math.clamp(before - currentExperience(player), 0, requested);
	}

	private static long currentExperience(Player player) {
		// Anvils and enchanting spend levels without updating totalExperience. Sum the
		// three linear ranges of Player.getXpNeededForNextLevel, then add the partial level.
		double level = player.experienceLevel;
		double base = level >= 30 ? 1395 + (level - 30) * (112 + 4.5 * (level - 31))
			: level >= 15 ? 315 + (level - 15) * (37 + 2.5 * (level - 16))
			: level * (level + 6);
		return Math.round(base + player.experienceProgress * player.getXpNeededForNextLevel());
	}

	public static void spawnExperience(Level level, Vec3 pos, int amount) {
		if (amount <= 0 || level.isClientSide || !(level instanceof ServerLevel serverLevel))
			return;
		ExperienceOrb.award(serverLevel, pos, amount);
	}
}
