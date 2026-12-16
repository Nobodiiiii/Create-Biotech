package com.nobodiiiii.createbiotech.client;

import java.util.function.BiConsumer;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.ItemTooltipEvent;

@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class CBItemSearchAliases {
	private CBItemSearchAliases() {}

	public static void forEach(BiConsumer<Item, String> consumer) {
		consumer.accept(CBItems.COMPUTER.get(), "create_biotech.alias.biocomputer");
		consumer.accept(CBItems.EMPTY_COMPUTER.get(), "create_biotech.alias.empty_biocomputer");
		consumer.accept(CBItems.CREATIVE_COMPUTER.get(), "create_biotech.alias.creative_biocomputer");
	}

	@SubscribeEvent
	public static void addCreativeSearchTerms(ItemTooltipEvent event) {
		// SessionSearchTrees requests creative tooltips without a player. Hovering supplies one.
		if (!event.getFlags().isCreative() || event.getEntity() != null)
			return;
		forEach((item, key) -> {
			if (event.getItemStack().is(item))
				event.getToolTip().add(Component.translatable(key));
		});
	}
}
