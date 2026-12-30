package com.nobodiiiii.createbiotech.compat.curios;

import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.world.entity.player.Player;
import top.theillusivec4.curios.api.CuriosCapability;

public final class MonocleCurios {
	private MonocleCurios() {}

	public static boolean isEquipped(Player player) {
		var inventory = player.getCapability(CuriosCapability.INVENTORY);
		if (inventory == null)
			return false;

		// Like Create goggles, hidden equipment works, but cosmetic copies grant no abilities.
		for (var handler : inventory.getCurios().values()) {
			var stacks = handler.getStacks();
			for (int i = 0; i < stacks.getSlots(); i++)
				if (stacks.getStackInSlot(i).is(CBItems.MONOCLE.get()))
					return true;
		}
		return false;
	}
}
