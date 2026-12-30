package com.nobodiiiii.createbiotech.client;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.client.InteractionOverlay.InteractionPrompt;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxHelper;
import com.nobodiiiii.createbiotech.content.cardboardbox.CapturedEntityBoxStatsTooltip;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitResolver;
import com.nobodiiiii.createbiotech.entity.trait.BionicTraitSet;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.foundation.utility.CreateLang;

import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.EntityHitResult;

/** Keep the expanded box text for one target without retaining its world or probing donors every frame. */
final class MonocleInspection {
	@Nullable private static MonocleInspection cached;

	private final WeakReference<LivingEntity> target;
	@Nullable private final Component customName;
	private final boolean baby;
	private final int size;
	private final BionicTraitResolver.Revision revision;
	@Nullable private final BionicTraitSet assemblyTraits;
	@Nullable private final InteractionPrompt prompt;

	@Nullable
	static InteractionPrompt prompt(Minecraft minecraft) {
		if (!(minecraft.hitResult instanceof EntityHitResult hit) || minecraft.player.isSpectator()
			|| !CBItems.isWearingMonocle(minecraft.player))
			return null;
		LivingEntity living = CapturedEntityBoxHelper.resolveLivingTarget(hit.getEntity());
		if (living == null || !living.isAlive() || living instanceof Player || living instanceof ArmorStand
			|| living.isInvisibleTo(minecraft.player))
			return null;

		// The entity already invalidates this immutable set on assembly, rule and stat changes.
		BionicTraitSet traits = living instanceof SlimeBionicEntity bionic ? bionic.getBionicTraits() : null;
		int size = living instanceof Slime slime ? slime.getSize() : 0;
		if (cached == null || cached.target.get() != living || cached.assemblyTraits != traits
			|| cached.baby != living.isBaby() || cached.size != size || !Objects.equals(cached.customName, living.getCustomName())
			|| !cached.revision.equals(BionicTraitResolver.revision(living.level())))
			cached = new MonocleInspection(living, traits, size);
		return cached.prompt;
	}

	private MonocleInspection(LivingEntity living, @Nullable BionicTraitSet traits, int size) {
		target = new WeakReference<>(living);
		customName = living.getCustomName();
		baby = living.isBaby();
		this.size = size;
		revision = BionicTraitResolver.revision(living.level());
		assemblyTraits = traits;

		List<Component> tooltip = new ArrayList<>();
		CreateLang.builder().add(living.getName()).forGoggles(tooltip);
		CapturedEntityBoxStatsTooltip.appendExpanded(living, tooltip);
		prompt = tooltip.size() > 1 ? new InteractionPrompt(CBItems.MONOCLE.get().getDefaultInstance(), tooltip) : null;
	}
}
