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
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;

/** A consuming endpoint. Only the work already done on the current body survives a pause. */
final class ChamberFeed implements IFluidHandler {
	private static final int MIN_GROWTH_TICKS = 40;
	private static final int RESTART_DELAY = 10;
	private final LargeCultureChamberBlockEntity owner;
	private long nextGrowthTick;
	private long intakeTick = Long.MIN_VALUE;
	private int intake;
	private float maxHealth;
	private boolean oversized;
	private boolean tooLarge;
	private long required;
	private long consumed;

	ChamberFeed(LargeCultureChamberBlockEntity owner) {
		this.owner = owner;
	}

	@Nullable
	LivingEntity createBody(ServerLevel level) {
		CompoundTag tag = GreenprintData.cultivationEntity(owner.specimen());
		if (tag == null)
			return null;
		Entity entity = EntityType.loadEntityRecursive(tag, level, e -> e);
		if (!(entity instanceof LivingEntity living) || living instanceof Player || !living.isAlive()
			|| living instanceof SlimeBionicEntity bionic && bionic.getAssembly() == null)
			return null;
		return living;
	}

	// Resolve attributes (including surgical assemblies) once, never during pipe simulation.
	void bind(ServerLevel level, @Nullable GreenprintModelSize size) {
		maxHealth = 0;
		oversized = false;
		required = 0;
		// A rebuilt chamber can inherit a Greenprint from a larger one. A burst already paid for its body.
		tooLarge = size != null && !owner.ruptured() && ChamberSpace.tooLarge(size, owner.dimensions());
		if (size == null || tooLarge)
			return;
		LivingEntity living = createBody(level);
		if (living == null)
			return;
		float health = living.getMaxHealth();
		if (!Float.isFinite(health) || health <= 0)
			return;
		maxHealth = health;
		oversized = ChamberSpace.oversized(size, owner.dimensions());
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

	void finishedPacking(long now) {
		nextGrowthTick = now + RESTART_DELAY;
	}

	float maxHealth() {
		return maxHealth;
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
		if (nextGrowthTick > 0)
			tag.putLong("NextGrowthTick", nextGrowthTick);
	}

	void load(CompoundTag tag) {
		reset();
		consumed = Math.max(0, tag.getLong("Consumed"));
		nextGrowthTick = tag.getLong("NextGrowthTick");
	}

	void readClient(CompoundTag tag) {
		required = tag.getLong("Required");
		consumed = tag.getLong("Consumed");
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
			|| owner.slimeBatch() != null || required <= consumed || !isFluidValid(0, resource))
			return 0;
		long now = level.getGameTime();
		if (now < nextGrowthTick)
			return 0;
		int used = now == intakeTick ? intake : 0;
		int available = Math.min(resource.getAmount(), getTankCapacity(0) - used);
		int accepted = (int) Math.min(required - consumed, available);
		if (action.execute() && accepted > 0) {
			intakeTick = now;
			intake = used + accepted;
			consumed += accepted;
			owner.onFluidAccepted(nextGrowthTick > 0);
			nextGrowthTick = 0;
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
