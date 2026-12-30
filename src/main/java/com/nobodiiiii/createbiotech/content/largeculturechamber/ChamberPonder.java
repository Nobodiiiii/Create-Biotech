package com.nobodiiiii.createbiotech.content.largeculturechamber;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.mojang.blaze3d.vertex.PoseStack;
import com.nobodiiiii.createbiotech.content.cardboardbox.BakedCapturedEntityIcon;
import com.nobodiiiii.createbiotech.content.cardboardbox.CardboardBoxEntity;
import com.nobodiiiii.createbiotech.content.cardboardbox.GreenprintPreview;
import com.nobodiiiii.createbiotech.content.processing.basin.CapturedSmallSlimeItem;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintData;
import com.nobodiiiii.createbiotech.content.slimemimic.GreenprintItem;
import com.nobodiiiii.createbiotech.content.slimemimic.MimicProfile;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicFragmentSpawner;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.nobodiiiii.createbiotech.registry.CBFluids;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;
import com.simibubi.create.content.logistics.funnel.FunnelBlockEntity;

import net.createmod.ponder.api.element.WorldSectionElement;
import net.createmod.ponder.api.level.PonderLevel;
import net.createmod.ponder.foundation.PonderScene;
import net.createmod.ponder.foundation.instruction.PonderInstruction;
import net.createmod.ponder.foundation.instruction.TickingInstruction;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Supply the server side of the cultivation cycle to a scene-local chamber. */
public final class ChamberPonder {
	private static final BlockPos FUNNEL = new BlockPos(2, 1, 4);
	private static final BlockPos PUMP = new BlockPos(6, 1, 4);
	private static final BlockPos INLET = PUMP.west();
	private static final BlockPos TANK = new BlockPos(7, 1, 3);

	private ChamberPonder() {}

	private static CultureChamberCoreBlockEntity core(PonderLevel world) {
		// All chamber sizes meet the same pump, even when the holder moves.
		return LargeCultureChamberBlock.controller(world, INLET, world.getBlockState(INLET));
	}

	private static CompoundTag newCycle(CultureChamberCoreBlockEntity core) {
		CompoundTag tag = new CompoundTag();
		core.dimensions().write(tag);
		return tag;
	}

	// Gathering and ejecting the previous body's slimes must keep the new Greenprint's feed binding.
	private static CompoundTag progress(CultureChamberCoreBlockEntity core) {
		var tag = newCycle(core);
		core.fluids().writeClient(tag);
		return tag;
	}

	private static void clearGreenprint(PonderLevel world, CultureChamberCoreBlockEntity core) {
		var tag = newCycle(core);
		tag.put("Greenprint", new CompoundTag());
		core.readClient(tag, world.registryAccess());
	}

	private static void changeGreenprint(PonderLevel world, CultureChamberCoreBlockEntity core,
		@Nullable EntityType<? extends Mob> type) {
		if (type == null) {
			clearGreenprint(world, core);
			return;
		}
		// The introduction records the animal shown beside the chamber. Other chapters start independently.
		var donor = world.getEntityList().stream().filter(Mob.class::isInstance).map(Mob.class::cast)
			.filter(mob -> mob.getType() == type && mob.isAlive()).findFirst().orElseGet(() -> type.create(world));
		if (donor == null)
			return;
		var paper = GreenprintItem.create("Ponder", EntityType.getKey(type).getPath() + ".nbt");
		var tag = newCycle(core);
		tag.put("Greenprint", paper.save(world.registryAccess()));
		try {
			tag.put("Specimen", GreenprintData.capture(donor));
		} catch (IOException error) {
			throw new UncheckedIOException(error);
		}
		core.readClient(tag, world.registryAccess());
		// Check the actual mesh at insertion, before the pump can consume any fluid.
		var body = model(world, core);
		if (body != null)
			core.fluids().bind(world, body.cultivationSize());
		if (core.fluids().tooLarge())
			clearGreenprint(world, core);
	}

	private static BakedCapturedEntityIcon model(PonderLevel world, CultureChamberCoreBlockEntity core) {
		var mesh = GreenprintPreview.growingBody(core.specimen());
		if (mesh != null)
			return mesh;
		// Seeking across keyframes may skip all render frames that would normally prepare the mesh.
		var body = core.fluids().createBody(world);
		return body == null ? null : BakedCapturedEntityIcon.bakeBody(body, true);
	}

	/** Four beats of supply. The interruption example stops after the third beat. */
	public static final class Growth extends TickingInstruction {
		private static final int FILL_TICKS = 4 * ChamberGrowthPulse.INTERVAL;
		private final ChamberGrowthPulse pulse = new ChamberGrowthPulse();
		private final boolean partial;
		private int drawn;

		public Growth(boolean partial) {
			super(false, partial ? FILL_TICKS - 1 : FILL_TICKS + ChamberGrowthPulse.READY_AT);
			this.partial = partial;
		}

		@Override
		protected void firstTick(PonderScene scene) {
			pulse.reset();
			drawn = 0;
			if (scene.getWorld().getBlockEntity(TANK) instanceof FluidTankBlockEntity tank)
				tank.markVirtual();
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			var world = scene.getWorld();
			var core = core(world);
			if (core == null || core.ruptured() || !(world.getBlockEntity(TANK) instanceof FluidTankBlockEntity tank)
				|| !(world.getBlockEntity(PUMP) instanceof PumpBlockEntity pump) || pump.getSpeed() == 0)
				return;
			var feed = core.fluids();
			long required = feed.required();
			if (required == 0)
				return;
			int elapsed = Math.min(totalTicks - remainingTicks, partial ? 3 * ChamberGrowthPulse.INTERVAL : FILL_TICKS);
			long consumed = Math.min(Math.ceilDiv(required * elapsed, FILL_TICKS), (long) feed.getTankCapacity(0) * elapsed);
			// Cap unusually expensive recipes at half the stock at the start of this cycle.
			var inventory = tank.getTankInventory();
			long dose = Math.min(required, (inventory.getFluidAmount() + drawn) / 2);
			int target = (int) Math.ceilDiv(dose * elapsed, FILL_TICKS);
			if (target > drawn) {
				if (inventory.getFluid().getFluid() != CBFluids.LIQUID_LIVING_SLIME.get())
					return;
				drawn += inventory.drain(target - drawn, FluidAction.EXECUTE).getAmount();
				if (drawn < target)
					return;
			}
			var event = pulse.tick(consumed, required);
			if (event == ChamberGrowthPulse.Event.EXPANDING)
				Minecraft.getInstance().getSoundManager().play(SimpleSoundInstance.forUI(SoundEvents.SLIME_SQUISH_SMALL,
					1.05f, ChamberGrowthPulse.volume(consumed, required)));
			if (event != ChamberGrowthPulse.Event.STARTED && event != ChamberGrowthPulse.Event.SETTLED
				&& event != ChamberGrowthPulse.Event.READY)
				return;
			var tag = progress(core);
			tag.putLong("Consumed", consumed);
			pulse.write(tag);
			core.readClient(tag, world.registryAccess());
		}
	}

	/** The storyboard holds the compressed pose until the walls actually break. */
	public static final class Burst extends TickingInstruction {
		public Burst() {
			super(false, ChamberGrowthPulse.EXTENSION_TICKS + 1);
		}

		@Override
		protected void firstTick(PonderScene scene) {
			var core = core(scene.getWorld());
			if (core != null && core.fluids().mature())
				core.beginBurst();
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			if (isComplete())
				emerge(scene);
		}
	}

	/** Use the same entity, heading and hatch-relative placement as a real chamber. */
	private static void emerge(PonderScene scene) {
		var world = scene.getWorld();
		var core = core(world);
		if (core == null || !core.fluids().mature())
			return;
		var body = core.prepareBody(world);
		if (body == null)
			return;
		// Keep the emerging body centered even when the model extends farther forward than back.
		var mesh = model(world, core);
		if (mesh != null)
			body.setPos(body.position().subtract(mesh.bodyCenterOffset().yRot(-body.getYRot() * Mth.DEG_TO_RAD)));
		if (body instanceof Mob mob)
			mob.setNoAi(true);
		body.setOldPosAndRot();
		world.addFreshEntity(body);
	}

	/** Resolve the previous body before changing the paper, then let its fragments finish morphing. */
	public static final class Exchange extends PonderInstruction {
		@Nullable
		private final EntityType<? extends Mob> replacement;
		private final List<SlimeMimicCubeEntity> falling = new ArrayList<>();
		private boolean started;

		public Exchange(@Nullable EntityType<? extends Mob> replacement) {
			this.replacement = replacement;
		}

		@Override
		public void reset(PonderScene scene) {
			falling.clear();
			started = false;
		}

		@Override
		public boolean isComplete() {
			return started && falling.isEmpty();
		}

		@Override
		public void tick(PonderScene scene) {
			var world = scene.getWorld();
			var core = core(world);
			if (core == null) {
				started = true;
				falling.clear();
				return;
			}
			if (!started) {
				started = true;
				if (core.fluids().mature())
					emerge(scene);
				else if (core.fluids().consumed() > 0)
					shatter(world, core, falling);
				changeGreenprint(world, core, replacement);
			}
			for (var it = falling.iterator(); it.hasNext();) {
				var fragment = it.next();
				if (fragment.isRemoved()) {
					it.remove();
					continue;
				}
				if (!fragment.fullyMorphed())
					continue;
				var slime = fragment.finishedSlime();
				if (slime != null) {
					slime.moveTo(fragment.getX(), fragment.getY(), fragment.getZ(), fragment.getYRot(), 0);
					slime.setNoAi(true);
					world.addFreshEntity(slime);
					core.occupants.residents.add(slime.getUUID());
				}
				fragment.discard();
				it.remove();
			}
		}
	}

	private static void shatter(PonderLevel world, CultureChamberCoreBlockEntity core, List<SlimeMimicCubeEntity> falling) {
		var body = core.prepareBody(world);
		var mesh = model(world, core);
		var profile = body == null ? null : MimicProfile.capture(body);
		if (mesh == null || profile == null)
			return;
		profile = profile.withNativePreyCubes();
		var pose = new PoseStack();
		LargeCultureChamberRenderer.orient(pose, core.facing());
		var request = new ChamberDeathPacket(core.getBlockPos(), body.getId(), core.growth(0), core.growthMotionTime(0));
		for (var cube : ChamberGrowthRenderer.deathGeometry(core, mesh, pose, request)) {
			var fragment = SlimeMimicFragmentSpawner.chamberFragment(body, profile, cube);
			if (fragment == null)
				continue;
			fragment.setChamberCore(core.getBlockPos());
			fragment.setOldPosAndRot();
			world.addFreshEntity(fragment);
			falling.add(fragment);
		}
	}

	private static void hatch(PonderScene scene, CultureChamberCoreBlockEntity core, ChamberSlimeBatch batch) {
		var tag = progress(core);
		if (batch != null)
			batch.write(tag);
		tag.putInt("ReleaseTicks", CultureChamberCoreBlockEntity.RELEASE_TICKS);
		core.readClient(tag, scene.getWorld().registryAccess());
		scene.forEach(WorldSectionElement.class, WorldSectionElement::queueRedraw);
	}

	/** The chamber's resident renderer handles alignment, hops, compression and descent. */
	public static final class Collect extends TickingInstruction {
		private List<Slime> residents;

		public Collect() {
			super(false, ChamberSlimeBatch.GATHER_TICKS + CultureChamberCoreBlockEntity.RELEASE_TICKS + 1);
		}

		@Override
		protected void firstTick(PonderScene scene) {
			var world = scene.getWorld();
			var core = core(world);
			residents = List.of();
			if (core == null || core.occupants.residents.isEmpty() || ChamberSlimeOutlet.find(world, core).isEmpty())
				return;
			var batch = ChamberSlimeBatch.gatherResidents(core.getBlockPos(), core.occupants.residents);
			residents = world.getEntityList().stream().filter(Slime.class::isInstance).map(Slime.class::cast)
				.filter(slime -> batch.index(slime.getUUID()) >= 0).toList();
			if (residents.isEmpty())
				return;
			var tag = progress(core);
			batch.write(tag);
			core.readClient(tag, world.registryAccess());
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			var world = scene.getWorld();
			var core = core(world);
			if (core == null || residents.isEmpty())
				return;
			if (remainingTicks == CultureChamberCoreBlockEntity.RELEASE_TICKS)
				hatch(scene, core, core.slimeBatch());
			if (!isComplete())
				return;
			core.readClient(progress(core), world.registryAccess());
			scene.forEach(WorldSectionElement.class, WorldSectionElement::queueRedraw);
			var outlets = ChamberSlimeOutlet.find(world, core);
			if (outlets.isEmpty())
				return;
			var outlet = outlets.getFirst();
			for (int i = 0; i < residents.size(); i++) {
				var slime = residents.get(i);
				var target = outlet.target(slime).add(CapturedSmallSlimeItem.getDropSpread(i, residents.size()));
				slime.moveTo(target.x, target.y, target.z, slime.getYRot(), 0);
				slime.setDeltaMovement(Vec3.ZERO);
			}
			outlet.funnel().flap(false);
			residents = List.of();
		}
	}

	/** One transfer through the west funnel. The inventory builds the payload from the installed Greenprint. */
	public static final class BoxTransfer extends TickingInstruction {
		private static final int TRAVEL = 12;
		private final boolean input;
		private CardboardBoxEntity box;
		private Vec3 start;
		private Vec3 end;

		public BoxTransfer(boolean input) {
			super(false, TRAVEL + 1 + (input ? 0 : CultureChamberCoreBlockEntity.RELEASE_TICKS));
			this.input = input;
		}

		@Override
		protected void firstTick(PonderScene scene) {
			box = null;
			var world = scene.getWorld();
			var core = core(world);
			if (core == null)
				return;
			if (input) {
				start = Vec3.atBottomCenterOf(FUNNEL).relative(Direction.WEST, 1.2);
				end = Vec3.atBottomCenterOf(FUNNEL).relative(Direction.EAST, .125);
				spawn(world, new ItemStack(CBItems.LARGE_CARDBOARD_BOX.get()));
			} else {
				core.items().extractItem(ChamberInventory.OUTPUT, 1, true);
				if (core.items().takeRequest() && core.items().pack(null))
					hatch(scene, core, null);
			}
		}

		private void spawn(PonderLevel world, ItemStack stack) {
			if (stack.isEmpty())
				return;
			box = CardboardBoxEntity.fromItemStack(world, start, stack);
			if (box != null) {
				box.moveTo(start.x, start.y, start.z, Direction.NORTH.toYRot(), 0);
				box.setNoGravity(true);
				world.addFreshEntity(box);
			}
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			var world = scene.getWorld();
			var core = core(world);
			if (core == null || remainingTicks > TRAVEL)
				return;
			if (!input && remainingTicks == TRAVEL) {
				scene.forEach(WorldSectionElement.class, WorldSectionElement::queueRedraw);
				var outlets = ChamberSlimeOutlet.find(world, core);
				if (outlets.isEmpty())
					return;
				var outlet = outlets.getFirst();
				start = outlet.position();
				end = Vec3.atBottomCenterOf(FUNNEL).relative(outlet.facing(), 1.2);
				spawn(world, core.items().extractItem(ChamberInventory.OUTPUT, 1, false));
				outlet.funnel().flap(false);
			}
			if (box == null)
				return;
			double t = 1 - (double) remainingTicks / TRAVEL;
			box.setPos(start.lerp(end, Math.max(0, t - 1d / TRAVEL)));
			box.setYRot(Direction.NORTH.toYRot());
			box.setOldPosAndRot();
			box.setPos(start.lerp(end, t));
			box.setDeltaMovement(Vec3.ZERO);
			if (!isComplete())
				return;
			if (input) {
				core.items().insertItem(ChamberInventory.INPUT, new ItemStack(CBItems.EMPTY_LARGE_CARDBOARD_BOX.get()), false);
				if (world.getBlockEntity(FUNNEL) instanceof FunnelBlockEntity funnel)
					funnel.flap(true);
				box.discard();
			}
			box = null;
		}
	}
}
