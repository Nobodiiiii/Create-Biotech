package com.nobodiiiii.createbiotech.content.capturenet;

import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;
import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.registry.CBIngredients;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

public record CapturedEntityNetIngredient(EntityType<?> entityType) implements ICustomIngredient {
	public static final MapCodec<CapturedEntityNetIngredient> CODEC = BuiltInRegistries.ENTITY_TYPE.byNameCodec()
		.fieldOf("entity").xmap(CapturedEntityNetIngredient::new, CapturedEntityNetIngredient::entityType);
	private static final TagKey<Item> NETS = ItemTags.create(CreateBiotech.asResource("capture_nets"));

	@Override
	public boolean test(ItemStack stack) {
		return stack.getItem() instanceof CaptureNetItem && stack.is(NETS)
			&& CapturedEntityBoxHelper.containsEntityType(stack, entityType);
	}

	@Override
	public Stream<ItemStack> getItems() {
		return BuiltInRegistries.ITEM.getTag(NETS).stream()
			.flatMap(nets -> nets.stream())
			.map(holder -> holder.value())
			.filter(CaptureNetItem.class::isInstance)
			.map(item -> CapturedEntityBoxHelper.createFilledNet((CaptureNetItem) item, entityType));
	}

	@Override
	public boolean isSimple() {
		return false;
	}

	@Override
	public IngredientType<?> getType() {
		return CBIngredients.CAPTURED_ENTITY_NET.get();
	}
}
