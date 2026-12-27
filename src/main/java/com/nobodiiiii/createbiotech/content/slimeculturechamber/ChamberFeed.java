package com.nobodiiiii.createbiotech.content.slimeculturechamber;

import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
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
	private final SlimeCultureChamberBlockEntity owner;
	private long intakeTick = Long.MIN_VALUE;
	private int intake;
	private float maxHealth;
	private long required;
	private long consumed;

	ChamberFeed(SlimeCultureChamberBlockEntity owner) {
		this.owner = owner;
	}

	// Resolve attributes (including surgical assemblies) once, never during pipe simulation.
	void bind(ServerLevel level) {
		maxHealth = 0;
		required = 0;
		CompoundTag tag = GreenprintItem.cultivationEntity(owner.greenprint());
		if (tag == null)
			return;
		Entity entity = EntityType.loadEntityRecursive(tag, level, e -> e);
		if (!(entity instanceof LivingEntity living) || living instanceof Player || !living.isAlive()
			|| living instanceof SlimeBionicEntity bionic && bionic.getAssembly() == null)
			return;
		float health = living.getMaxHealth();
		if (!Float.isFinite(health) || health <= 0)
			return;
		maxHealth = health;
		// Use the dish's price per health point, independently of its tank capacity.
		required = (long) (Math.ceil(health) * CBConfigs.SERVER.petriDish.fluidPerHealth.get());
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

	long required() {
		return required;
	}

	long consumed() {
		return consumed;
	}

	boolean mature() {
		return required > 0 && consumed == required;
	}

	void save(CompoundTag tag) {
		tag.putLong("Consumed", consumed);
	}

	void load(CompoundTag tag) {
		reset();
		consumed = Math.max(0, tag.getLong("Consumed"));
	}

	void readClient(CompoundTag tag) {
		required = tag.getLong("Required");
		consumed = tag.getLong("Consumed");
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
		if (!(owner.getLevel() instanceof ServerLevel level) || owner.isRemoved() || owner.hasPackage()
			|| required <= consumed || !isFluidValid(0, resource))
			return 0;
		long now = level.getGameTime();
		int used = now == intakeTick ? intake : 0;
		int available = Math.min(resource.getAmount(), getTankCapacity(0) - used);
		int accepted = (int) Math.min(required - consumed, available);
		if (action.execute() && accepted > 0) {
			intakeTick = now;
			intake = used + accepted;
			consumed += accepted;
			owner.setChanged();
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
