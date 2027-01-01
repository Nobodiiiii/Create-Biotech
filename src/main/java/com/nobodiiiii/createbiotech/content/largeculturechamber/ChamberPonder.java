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
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicCubeGeometry;
import com.nobodiiiii.createbiotech.content.slimemimic.SlimeMimicFragmentSpawner;
import com.nobodiiiii.createbiotech.content.surgery.client.SurgicalCapturedRenderPlan;
import com.nobodiiiii.createbiotech.entity.SlimeMimicCubeEntity;
import com.nobodiiiii.createbiotech.registry.CBFluids;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.content.fluids.pump.PumpBlockEntity;
import com.simibubi.create.content.fluids.tank.FluidTankBlockEntity;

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
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.animal.Sheep;
import net.minecraft.world.entity.monster.Slime;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.fluids.capability.IFluidHandler.FluidAction;

/** Supply the server side of the cultivation cycle to a scene-local chamber. */
public final class ChamberPonder {
	private static final BlockPos ITEM_PORT = new BlockPos(3, 1, 4);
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
			if (!isComplete())
				return;
			var world = scene.getWorld();
			var core = core(world);
			if (core != null && core.ruptured()) {
				emerge(world, core);
				clearGreenprint(world, core);
			}
		}
	}

	/** Use the same entity, heading and hatch-relative placement as a real chamber. */
	private static void emerge(PonderLevel world, CultureChamberCoreBlockEntity core) {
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

	/** Both the chamber and the haunting lesson use the real falling cubes and their landing times. */
	private abstract static class FragmentAnimation extends PonderInstruction {
		private final List<SlimeMimicCubeEntity> falling = new ArrayList<>();
		private boolean started;

		abstract void start(PonderScene scene);

		final void shatter(LivingEntity body, List<SlimeMimicCubeGeometry> cubes, @Nullable BlockPos chamber) {
			var profile = MimicProfile.capture(body);
			if (profile == null)
				return;
			profile = profile.withNativePreyCubes();
			for (var cube : cubes) {
				var fragment = SlimeMimicFragmentSpawner.chamberFragment(body, profile, cube);
				if (fragment == null)
					continue;
				if (chamber != null)
					fragment.setChamberCore(chamber);
				fragment.setOldPosAndRot();
				if (body.level().addFreshEntity(fragment))
					falling.add(fragment);
			}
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
			if (!started) {
				started = true;
				start(scene);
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
					if (fragment.chamberCore() != null
						&& world.getBlockEntity(fragment.chamberCore()) instanceof CultureChamberCoreBlockEntity core)
						core.occupants.residents.add(slime.getUUID());
				}
				fragment.discard();
				world.getEntityList().remove(fragment);
				it.remove();
			}
		}
	}

	public static PonderInstruction splitMimic(EntityType<? extends Mob> type) {
		return new FragmentAnimation() {
			@Override
			void start(PonderScene scene) {
				var entities = scene.getWorld().getEntityList();
				var target = entities.stream().filter(entity -> entity.getType() == type && entity.isAlive())
					.findFirst().orElse(null);
				if (!(target instanceof Mob body))
					return;
				shatter(body, SurgicalCapturedRenderPlan.deathGeometry(body), null);
				body.discard();
				entities.remove(body);
			}
		};
	}

	/** Resolve the previous body before changing the paper, then let its fragments finish morphing. */
	public static final class Exchange extends FragmentAnimation {
		@Nullable
		private final EntityType<? extends Mob> replacement;

		public Exchange(@Nullable EntityType<? extends Mob> replacement) {
			this.replacement = replacement;
		}

		@Override
		void start(PonderScene scene) {
			var world = scene.getWorld();
			var core = core(world);
			if (core == null)
				return;
			if (core.fluids().mature())
				emerge(world, core);
			else if (core.fluids().consumed() > 0) {
				var body = core.prepareBody(world);
				var mesh = model(world, core);
				if (body != null && mesh != null) {
					var pose = new PoseStack();
					LargeCultureChamberRenderer.orient(pose, core.facing());
					var request = new ChamberDeathPacket(core.getBlockPos(), body.getId(),
						core.growth(0), core.growthMotionTime(0));
					shatter(body, ChamberGrowthRenderer.deathGeometry(core, mesh, pose, request), core.getBlockPos());
				}
			}
			changeGreenprint(world, core, replacement);
		}
	}

	/** The same curved exit and final pose are used on playback, rewind and seek. */
	public static final class SheepWalk extends TickingInstruction {
		private static final int WALK_TICKS = 20;
		private static final Vec3 END = new Vec3(6.28, 1, 1.23);
		private static final float END_YAW = 256;
		private static final Vec3 BEND = END.subtract(Vec3.directionFromRotation(0, END_YAW).scale(1.83));
		private Sheep sheep;
		private Vec3 start;

		public SheepWalk() {
			super(false, WALK_TICKS + 1);
		}

		@Override
		protected void firstTick(PonderScene scene) {
			sheep = scene.getWorld().getEntityList().stream().filter(Sheep.class::isInstance)
				.map(Sheep.class::cast).filter(Sheep::isAlive).findFirst().orElse(null);
			if (sheep != null)
				start = sheep.position();
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			if (sheep == null || !sheep.isAlive())
				return;
			// Ponder updates xOld/zOld, but vanilla keeps measuring strides from xo/zo.
			// Sync once more at the destination so the legs stay still after this instruction ends.
			sheep.setOldPosAndRot();
			sheep.setDeltaMovement(Vec3.ZERO);
			if (isComplete()) {
				sheep.walkAnimation.update(0, 1);
				sheep = null;
				return;
			}
			double progress = (double) (totalTicks - remainingTicks) / WALK_TICKS;
			double t = progress * (2 - progress);
			var from = start.lerp(BEND, t);
			var to = BEND.lerp(END, t);
			var tangent = to.subtract(from);
			float yaw = remainingTicks == 1 ? END_YAW : 180 + (float) Math.toDegrees(Math.atan2(tangent.x, -tangent.z));
			sheep.setPos(from.lerp(to, t));
			sheep.setYRot(yaw);
			sheep.setYBodyRot(yaw);
			sheep.setYHeadRot(yaw);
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

	public static void depositBox(PonderScene scene) {
		if (scene.getWorld().getBlockEntity(ITEM_PORT) instanceof LargeCultureChamberBlockEntity port) {
			var items = port.items(null);
			if (items != null)
				items.insertItem(ChamberInventory.INPUT, new ItemStack(CBItems.EMPTY_LARGE_CARDBOARD_BOX.get()), false);
		}
	}

	/** The inventory builds the payload from the installed Greenprint before the funnel extracts it. */
	public static final class BoxOutput extends TickingInstruction {
		public BoxOutput() {
			super(false, CultureChamberCoreBlockEntity.RELEASE_TICKS + 1);
		}

		@Override
		protected void firstTick(PonderScene scene) {
			var core = core(scene.getWorld());
			if (core == null)
				return;
			core.items().extractItem(ChamberInventory.OUTPUT, 1, true);
			if (core.items().takeRequest() && core.items().pack(null))
				hatch(scene, core, null);
		}

		@Override
		public void tick(PonderScene scene) {
			super.tick(scene);
			if (!isComplete())
				return;
			var world = scene.getWorld();
			var core = core(world);
			if (core == null)
				return;
			scene.forEach(WorldSectionElement.class, WorldSectionElement::queueRedraw);
			var outlets = ChamberSlimeOutlet.find(world, core);
			if (outlets.isEmpty())
				return;
			var stack = core.items().extractItem(ChamberInventory.OUTPUT, 1, false);
			if (stack.isEmpty())
				return;
			var outlet = outlets.getFirst();
			var end = Vec3.atBottomCenterOf(outlet.funnel().getBlockPos()).relative(outlet.facing(), 1.2);
			world.addFreshEntity(new OutputBox(world, outlet.position(), end, stack));
			outlet.funnel().flap(false);
		}
	}

	/** Create adds gravity and predicts package motion even in Ponder. Give this scene's box a single path. */
	private static final class OutputBox extends CardboardBoxEntity {
		private static final int TRAVEL = 12;
		private final Vec3 start;
		private final Vec3 end;

		OutputBox(PonderLevel world, Vec3 start, Vec3 end, ItemStack stack) {
			super(world, start.x, start.y, start.z);
			this.start = start;
			this.end = end;
			setBox(stack);
			moveTo(start.x, start.y, start.z, Direction.NORTH.toYRot(), 0);
		}

		@Override
		public void tick() {
			// PonderLevel advances tickCount and snapshots the previous position before calling tick.
			// Once delivered, leave the position alone so the scene can animate the box out.
			if (tickCount <= TRAVEL)
				setPos(start.lerp(end, (double) tickCount / TRAVEL));
		}
	}
}
