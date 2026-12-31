package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintModelSize;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.nobodiiiii.createbiotech.registry.CBFluids;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** A consuming endpoint. Only the work already done on the current body survives a pause. */
final class ChamberFeed implements IFluidHandler {
	private final CultureChamberCoreBlockEntity owner;
	private long intakeTick = Long.MIN_VALUE;
	private int intake;
	private float maxHealth;
	private boolean turned;
	private boolean oversized;
	private boolean tooLarge;
	private boolean restricted;
	private boolean exhausted;
	private boolean completed;
	private long finishAt;
	private int minTicks;
	private int intakeLimit;
	private int revision;
	private long required;
	private long consumed;

	ChamberFeed(CultureChamberCoreBlockEntity owner) {
		this.owner = owner;
	}

	@Nullable
	LivingEntity createBody(Level level) {
		CompoundTag tag = GreenprintData.cultivationEntity(owner.specimen());
		if (tag == null)
			return null;
		Entity entity = EntityType.loadEntityRecursive(tag, level, e -> e);
		if (!(entity instanceof LivingEntity living) || living instanceof Player || !living.isAlive()
			|| living instanceof SlimeBionicEntity bionic && bionic.getAssembly() == null)
			return null;
		return living;
	}

	// Resolve attributes on assembly, load or a Greenprint change, never during pipe simulation.
	void bind(Level level, @Nullable GreenprintModelSize size) {
		var config = CBConfigs.SERVER.largeCultureChamber;
		revision = config.revision;
		// The only client-side binding is the scripted Ponder scene. Its timing and examples are fixed.
		boolean demo = level.isClientSide;
		minTicks = demo ? config.minGrowthTicks.getDefault() : config.minGrowthTicks.get();
		intakeLimit = demo ? 0 : config.maxFluidPerTick.get();
		exhausted = !demo && GreenprintItem.exhausted(owner.greenprint());
		restricted = false;
		maxHealth = 0;
		oversized = false;
		required = 0;
		// A sheet can stay on the rack even when this shell cannot grow it. A burst already paid for its body.
		var fit = size == null ? null : ChamberSpace.fit(size, owner.dimensions(), demo);
		turned = fit != null && fit.turned();
		tooLarge = fit != null && !owner.ruptured() && fit.tooLarge();
		if (fit == null || tooLarge && !completed)
			return;
		LivingEntity living = createBody(level);
		if (living == null)
			return;
		float health = living.getMaxHealth();
		if (!Float.isFinite(health) || health <= 0)
			return;
		maxHealth = health;
		oversized = fit.oversized();
		if (!demo)
			restricted = !config.allows(living.getType()) || config.maxHealth.get() > 0 && health > config.maxHealth.get();
		int price = demo ? CBConfigs.SERVER.petriDish.fluidPerHealth.getDefault() : config.fluidPerHealth.get();
		required = (long) (Math.ceil(health) * (price == 0 ? CBConfigs.SERVER.petriDish.fluidPerHealth.get() : price));
		if (!completed && !restricted && !exhausted) {
			consumed = Math.min(consumed, required);
			if (level instanceof ServerLevel server)
				finishIfReady(server.getGameTime());
		}
	}

	boolean needsRefresh() {
		return revision != CBConfigs.SERVER.largeCultureChamber.revision;
	}

	boolean restricted() {
		return restricted && !completed;
	}

	boolean exhausted() {
		return exhausted && !completed;
	}

	// A 1 mB minimum transfer would otherwise finish very cheap bodies ahead of schedule.
	boolean finishIfReady(long now) {
		if (completed || consumed == 0 || consumed != required() || now < finishAt)
			return false;
		finishAt = 0;
		completed = true;
		if (CBConfigs.SERVER.greenprint.greenprintUses.get() > 0)
			exhausted = owner.recordCultivation();
		return true;
	}

	long visibleGrowth(long now) {
		if (finishAt <= now)
			return consumed;
		return Math.min(consumed, required * Math.max(0, minTicks - (finishAt - now)) / minTicks);
	}

	void reset() {
		consumed = 0;
		completed = false;
		finishAt = 0;
		intake = 0;
		intakeTick = Long.MIN_VALUE;
	}

	float maxHealth() {
		return maxHealth;
	}

	boolean turned() {
		return turned;
	}

	boolean oversized() {
		return oversized;
	}

	boolean tooLarge() {
		return tooLarge && !completed;
	}

	long required() {
		// A completed body is paid for, including the last allowed use, even after a reload.
		if (completed && required > 0)
			return consumed;
		return exhausted || restricted || tooLarge ? 0 : required;
	}

	long consumed() {
		return consumed;
	}

	boolean mature() {
		return consumed > 0 && consumed == required() && finishAt == 0;
	}

	void save(CompoundTag tag) {
		tag.putLong("Consumed", consumed);
		if (completed)
			tag.putBoolean("GrowthComplete", true);
		if (finishAt > 0)
			tag.putLong("GrowthFinishAt", finishAt);
	}

	void load(CompoundTag tag) {
		reset();
		consumed = Math.max(0, tag.getLong("Consumed"));
		completed = consumed > 0 && (tag.getBoolean("GrowthComplete") || tag.getBoolean("Ruptured"));
		finishAt = tag.getLong("GrowthFinishAt");
	}

	void writeClient(CompoundTag tag) {
		tag.putLong("Required", required());
		tag.putBoolean("Turned", turned);
		tag.putBoolean("Oversized", oversized);
		tag.putBoolean("TooLarge", tooLarge());
		tag.putBoolean("Restricted", restricted());
		tag.putBoolean("Exhausted", exhausted());
	}

	void readClient(CompoundTag tag) {
		required = tag.getLong("Required");
		consumed = tag.getLong("Consumed");
		finishAt = tag.getLong("GrowthFinishAt");
		restricted = tag.getBoolean("Restricted");
		exhausted = tag.getBoolean("Exhausted");
		turned = tag.getBoolean("Turned");
		oversized = tag.getBoolean("Oversized");
		tooLarge = tag.getBoolean("TooLarge");
	}

	@Override
	public int getTanks() {
		return 1;
	}

	@Override
	public FluidStack getFluidInTank(int tank) {
		return FluidStack.EMPTY;
	}

	@Override
	public int getTankCapacity(int tank) {
		// Even an unlimited source must feed the body over time. All pipes share this allowance.
		int limit = intakeLimit > 0 ? intakeLimit : Integer.MAX_VALUE;
		return tank == 0 ? (int) Math.clamp(required / Math.max(1, minTicks), 1, limit) : 0;
	}

	@Override
	public boolean isFluidValid(int tank, FluidStack stack) {
		return tank == 0 && !stack.isEmpty() && stack.getFluid() == CBFluids.LIQUID_LIVING_SLIME.get();
	}

	@Override
	public int fill(FluidStack resource, FluidAction action) {
		if (!(owner.getLevel() instanceof ServerLevel level) || !owner.itemsAvailable() || owner.hasPackage() || owner.ruptured()
			|| owner.hasPendingOccupants() || needsRefresh() || required() <= consumed || !isFluidValid(0, resource))
			return 0;
		long now = level.getGameTime();
		if (owner.occupants.waitingToRestart(now))
			return 0;
		int used = now == intakeTick ? intake : 0;
		int available = Math.min(resource.getAmount(), getTankCapacity(0) - used);
		int accepted = (int) Math.min(required - consumed, available);
		if (action.execute() && accepted > 0) {
			intakeTick = now;
			intake = used + accepted;
			if (consumed == 0 && required < minTicks)
				finishAt = now + minTicks - 1;
			consumed += accepted;
			finishIfReady(now);
			owner.onFluidAccepted(owner.occupants.nextGrowthTick > 0 && consumed == accepted);
			owner.occupants.nextGrowthTick = 0;
		}
		return accepted;
	}

	@Override
	public FluidStack drain(FluidStack resource, FluidAction action) {
		return FluidStack.EMPTY;
	}

	@Override
	public FluidStack drain(int maxDrain, FluidAction action) {
		return FluidStack.EMPTY;
	}
}
