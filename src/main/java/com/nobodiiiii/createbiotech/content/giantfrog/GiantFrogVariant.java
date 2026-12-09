package com.nobodiiiii.createbiotech.content.giantfrog;

import java.util.Objects;
import java.util.function.Function;

import javax.annotation.Nullable;

import com.mojang.serialization.Codec;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.registry.CBDataComponents;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.animal.FrogVariant;
import net.minecraft.world.entity.animal.frog.Frog;
import net.minecraft.world.item.ItemStack;

public enum GiantFrogVariant implements StringRepresentable {
	TEMPERATE(FrogVariant.TEMPERATE.location(), 0xFFCB935D),
	WARM(FrogVariant.WARM.location(), 0xFFD9CEB3),
	COLD(FrogVariant.COLD.location(), 0xFF638247);

	private static final Function<String, GiantFrogVariant> BY_NAME =
		StringRepresentable.createNameLookup(values(), Function.identity());
	public static final Codec<GiantFrogVariant> CODEC = Codec.stringResolver(GiantFrogVariant::getSerializedName, BY_NAME);
	public static final StreamCodec<FriendlyByteBuf, GiantFrogVariant> STREAM_CODEC =
		StreamCodec.of(FriendlyByteBuf::writeEnum, buffer -> buffer.readEnum(GiantFrogVariant.class));

	private final ResourceLocation entityVariantId;
	private final ResourceLocation spriteId;
	private final int fallbackColor;

	GiantFrogVariant(ResourceLocation id, int fallbackColor) {
		this.entityVariantId = id;
		this.spriteId = id.withPath(path -> "entity/frog/" + path + "_frog");
		this.fallbackColor = fallbackColor;
	}

	@Override
	public String getSerializedName() {
		return entityVariantId.getPath();
	}

	public ResourceLocation entityVariantId() {
		return entityVariantId;
	}

	public ResourceLocation spriteId() {
		return spriteId;
	}

	public int fallbackColor() {
		return fallbackColor;
	}

	public static GiantFrogVariant fromName(String name) {
		return Objects.requireNonNullElse(BY_NAME.apply(name), TEMPERATE);
	}

	@Nullable
	public static GiantFrogVariant fromCapturedFrog(ItemStack stack) {
		CompoundTag frog = CapturedEntityBoxHelper.getCapturedEntityData(stack, EntityType.FROG);
		if (frog == null)
			return null;
		ResourceLocation variant = ResourceLocation.tryParse(frog.getString(Frog.VARIANT_KEY));
		return variant != null && variant.getNamespace().equals(ResourceLocation.DEFAULT_NAMESPACE)
			? fromName(variant.getPath())
			: TEMPERATE;
	}

	public static GiantFrogVariant fromStack(ItemStack stack) {
		return stack.getOrDefault(CBDataComponents.GIANT_FROG_VARIANT.get(), TEMPERATE);
	}

	public void applyTo(ItemStack stack) {
		if (this == TEMPERATE)
			stack.remove(CBDataComponents.GIANT_FROG_VARIANT.get());
		else
			stack.set(CBDataComponents.GIANT_FROG_VARIANT.get(), this);
	}
}
