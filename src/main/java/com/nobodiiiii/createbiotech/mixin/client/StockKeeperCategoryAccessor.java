package com.nobodiiiii.createbiotech.mixin.client;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import com.simibubi.create.content.logistics.stockTicker.StockKeeperRequestScreen;

@Mixin(StockKeeperRequestScreen.CategoryEntry.class)
public interface StockKeeperCategoryAccessor {
	@Accessor("hidden")
	boolean createBiotech$isHidden();

	@Accessor("y")
	int createBiotech$getY();

	@Accessor("y")
	void createBiotech$setY(int y);
}
