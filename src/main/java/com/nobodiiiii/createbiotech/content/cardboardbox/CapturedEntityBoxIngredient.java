package com.nobodiiiii.createbiotech.content.cardboardbox;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.nobodiiiii.createbiotech.content.giantfrog.GiantFrogVariant;
import com.nobodiiiii.createbiotech.registry.CBIngredients;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.common.crafting.ICustomIngredient;
import net.neoforged.neoforge.common.crafting.IngredientType;

public class CapturedEntityBoxIngredient implements ICustomIngredient {
	public static final MapCodec<CapturedEntityBoxIngredient> CODEC = RecordCodecBuilder.mapCodec(instance ->
		instance.group(
			BuiltInRegistries.ENTITY_TYPE.byNameCodec().fieldOf("entity")
				.forGetter(CapturedEntityBoxIngredient::getEntityType),
			BuiltInRegistries.ITEM.byNameCodec().optionalFieldOf("item")
				.forGetter(ingredient -> ingredient.items.size() == 1
					? Optional.of(ingredient.items.iterator().next()) : Optional.empty()),
			BuiltInRegistries.ITEM.byNameCodec().listOf().optionalFieldOf("items", List.of())
				.forGetter(ingredient -> ingredient.items.size() > 1 ? List.copyOf(ingredient.items) : List.of()),
			GiantFrogVariant.CODEC.optionalFieldOf("frog_variant").forGetter(ingredient -> ingredient.frogVariant)
		).apply(instance, CapturedEntityBoxIngredient::decode));

	private final Set<Item> items;
	private final EntityType<?> entityType;
	private final Optional<GiantFrogVariant> frogVariant;

	private CapturedEntityBoxIngredient(Set<Item> items, EntityType<?> entityType,
		Optional<GiantFrogVariant> frogVariant) {
		if (frogVariant.isPresent() && entityType != EntityType.FROG)
			throw new IllegalArgumentException("frog_variant requires entity minecraft:frog");
		this.items = Collections.unmodifiableSet(items);
		this.entityType = entityType;
		this.frogVariant = frogVariant;
		for (Item item : items)
			requireBoxItem(item);
	}

	private static CapturedEntityBoxIngredient decode(EntityType<?> entityType, Optional<Item> item,
		List<Item> items, Optional<GiantFrogVariant> frogVariant) {
		Set<Item> decodedItems = item.map(Set::of)
			.orElseGet(() -> items.isEmpty() ? defaultItems() : Set.copyOf(items));
		return new CapturedEntityBoxIngredient(decodedItems, entityType, frogVariant);
	}

	public static CapturedEntityBoxIngredient of(EntityType<?> entityType) {
		return new CapturedEntityBoxIngredient(defaultItems(), entityType, Optional.empty());
	}

	public static CapturedEntityBoxIngredient of(EntityType<?> entityType, Item... items) {
		return new CapturedEntityBoxIngredient(Arrays.stream(items).collect(Collectors.toSet()), entityType,
			Optional.empty());
	}

	public EntityType<?> getEntityType() {
		return entityType;
	}

	private static Set<Item> defaultItems() {
		return Set.of(CBItems.CARDBOARD_BOX.get(), CBItems.LARGE_CARDBOARD_BOX.get());
	}

	@Override
	public Stream<ItemStack> getItems() {
		return items.stream().map(this::createExample);
	}

	private ItemStack createExample(Item item) {
		CompoundTag entityData = new CompoundTag();
		frogVariant.ifPresent(variant -> entityData.putString(Frog.VARIANT_KEY, variant.entityVariantId().toString()));
		return CapturedEntityBoxHelper.createFilledBox(item, entityType, entityData);
	}

	@Override
	public boolean test(ItemStack stack) {
		if (stack.isEmpty() || !items.contains(stack.getItem()))
			return false;
		return frogVariant.isPresent()
			? GiantFrogVariant.fromCapturedFrog(stack) == frogVariant.get()
			: CapturedEntityBoxHelper.containsEntityType(stack, entityType);
	}

	@Override
	public boolean isSimple() {
		return false;
	}

	@Override
	public IngredientType<?> getType() {
		return CBIngredients.CAPTURED_ENTITY_BOX.get();
	}

	private static Item requireBoxItem(Item item) {
		if (!(item instanceof CapturedEntityBoxItem))
			throw new IllegalArgumentException("Item " + BuiltInRegistries.ITEM.getKey(item)
				+ " is not a captured entity box item");
		return item;
	}

	@Override
	public boolean equals(Object object) {
		return this == object || object instanceof CapturedEntityBoxIngredient other
			&& entityType == other.entityType
			&& items.equals(other.items)
			&& frogVariant.equals(other.frogVariant);
	}

	@Override
	public int hashCode() {
		return Objects.hash(items, entityType, frogVariant);
	}
}
