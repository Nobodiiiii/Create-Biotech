package com.nobodiiiii.createbiotech.content.largeculturechamber;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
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
	private static final int MIN_GROWTH_TICKS = 40;
	private final CultureChamberCoreBlockEntity owner;
	private long intakeTick = Long.MIN_VALUE;
	private int intake;
	private float maxHealth;
	private boolean turned;
	private boolean oversized;
	private boolean tooLarge;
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
		maxHealth = 0;
		oversized = false;
		required = 0;
		// A sheet can stay on the rack even when this shell cannot grow it. A burst already paid for its body.
		var fit = size == null ? null : ChamberSpace.fit(size, owner.dimensions());
		turned = fit != null && fit.turned();
		tooLarge = fit != null && !owner.ruptured() && fit.tooLarge();
		if (fit == null || tooLarge)
			return;
		LivingEntity living = createBody(level);
		if (living == null)
			return;
		float health = living.getMaxHealth();
		if (!Float.isFinite(health) || health <= 0)
			return;
		maxHealth = health;
		oversized = fit.oversized();
		// Use the dish's price per health point, independently of its tank capacity.
		required = (long) (Math.ceil(health) * CBConfigs.SERVER.petriDish.fluidPerHealth.get());
		if (!owner.ruptured())
			consumed = Math.min(consumed, required);
	}

	void reset() {
		consumed = 0;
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
		return tooLarge;
	}

	long required() {
		// A ruptured chamber paid in full. A price change on reload applies only to the next body.
		return owner.ruptured() && consumed > 0 && required > 0 ? consumed : required;
	}

	long consumed() {
		return consumed;
	}

	boolean mature() {
		return consumed > 0 && consumed == required();
	}

	void save(CompoundTag tag) {
		tag.putLong("Consumed", consumed);
	}

	void load(CompoundTag tag) {
		reset();
		consumed = Math.max(0, tag.getLong("Consumed"));
	}

	void writeClient(CompoundTag tag) {
		tag.putLong("Required", required());
		tag.putBoolean("Turned", turned);
		tag.putBoolean("Oversized", oversized);
		tag.putBoolean("TooLarge", tooLarge);
	}

	void readClient(CompoundTag tag) {
		required = tag.getLong("Required");
		consumed = tag.getLong("Consumed");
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
		return tank == 0 ? (int) Math.clamp(required / MIN_GROWTH_TICKS, 1, Integer.MAX_VALUE) : 0;
	}

	@Override
	public boolean isFluidValid(int tank, FluidStack stack) {
		return tank == 0 && !stack.isEmpty() && stack.getFluid() == CBFluids.LIQUID_LIVING_SLIME.get();
	}

	@Override
	public int fill(FluidStack resource, FluidAction action) {
		if (!(owner.getLevel() instanceof ServerLevel level) || !owner.itemsAvailable() || owner.hasPackage() || owner.ruptured()
			|| owner.hasPendingOccupants() || required <= consumed || !isFluidValid(0, resource))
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
			consumed += accepted;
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
