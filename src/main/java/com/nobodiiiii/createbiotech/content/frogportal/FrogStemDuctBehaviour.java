package com.nobodiiiii.createbiotech.content.frogportal;

import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctNetwork.Flow;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctNetwork.Intake;
import com.nobodiiiii.createbiotech.content.frogportal.FrogStemDuctNetwork.Port;
import com.simibubi.create.AllBlockEntityTypes;
import com.simibubi.create.api.event.BlockEntityBehaviourEvent;
import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.foundation.blockEntity.behaviour.BehaviourType;
import com.simibubi.create.foundation.blockEntity.behaviour.BlockEntityBehaviour;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.EventBusSubscriber;

/** Relays a fan's airflow through connected fungus stems without storing anything in the stems. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class FrogStemDuctBehaviour extends BlockEntityBehaviour {

	private static final BehaviourType<FrogStemDuctBehaviour> TYPE = new BehaviourType<>();
	private static final int INLET_CHECK_INTERVAL = 6;
	private static final int DUCT_RECHECK_INTERVAL = 10;
	private static boolean propulsionEnabled;

	private final EncasedFanBlockEntity fan;
	private final int checkPhase;
	private Map<BlockPos, BlockState> watchedBlocks = Map.of();
	@Nullable
	private Intake intake;
	@Nullable
	private Flow flow;
	@Nullable
	private Direction lastFacing;
	private float lastSpeed;
	private float lastRange;

	private FrogStemDuctBehaviour(EncasedFanBlockEntity fan) {
		super(fan);
		this.fan = fan;
		checkPhase = Long.hashCode(fan.getBlockPos().asLong());
	}

	public static void registerPropulsion() {
		if (ModList.get().isLoaded("sable"))
			propulsionEnabled = FrogStemDuctPropulsion.register();
	}

	@SubscribeEvent
	public static void attachToFan(BlockEntityBehaviourEvent event) {
		event.forType(AllBlockEntityTypes.ENCASED_FAN.get(), fan -> event.attach(new FrogStemDuctBehaviour(fan)));
	}

	@Override
	public BehaviourType<?> getType() {
		return TYPE;
	}

	@Override
	public void tick() {
		Level level = getWorld();
		float speed = fan.getSpeed();
		if (level == null || fan.isVirtual() || !Float.isFinite(speed) || speed == 0) {
			if (lastFacing != null || intake != null)
				unload();
			return;
		}

		Direction facing = fan.getAirflowOriginSide();
		float range = fan.getMaxDistance();
		long tick = level.getGameTime() + checkPhase;
		int interval = watchedBlocks.isEmpty() ? INLET_CHECK_INTERVAL : DUCT_RECHECK_INTERVAL;
		if (facing != lastFacing || speed != lastSpeed || range != lastRange || tick % interval == 0
			|| watchedBlocksChanged(level)) {
			updateIntake(level, findIntake(level, facing, range, speed));
			lastFacing = facing;
			lastSpeed = speed;
			lastRange = range;
		}
	}

	@Override
	public void unload() {
		Level level = getWorld();
		if (intake != null && level != null) {
			updateIntake(level, null);
		} else {
			intake = null;
			setFlow(null);
		}
		watchedBlocks = Map.of();
		lastFacing = null;
	}

	EncasedFanBlockEntity getFan() {
		return fan;
	}

	boolean matchesFanState() {
		return lastFacing != null && !fan.isRemoved() && fan.getSpeed() == lastSpeed
			&& fan.getAirflowOriginSide() == lastFacing && fan.getMaxDistance() == lastRange;
	}

	Collection<FrogStemDuctOutlet> getCurrentOutlets(ServerLevel level) {
		if (flow == null || flow.outlets().isEmpty() || !flow.isCurrent(level))
			return List.of();
		return flow.outlets().values();
	}

	double getDuctFanRange() {
		return flow == null ? 0 : flow.fanRange();
	}

	boolean contributesToFlow() {
		return flow != null && intake != null && intake.pushing() == flow.pushing();
	}

	void setFlow(@Nullable Flow flow) {
		this.flow = flow;
		if (propulsionEnabled && getWorld() instanceof ServerLevel serverLevel)
			FrogStemDuctPropulsion.track(serverLevel, this, flow != null && !flow.outlets().isEmpty());
	}

	boolean hasIntake(Level level, Intake intake) {
		return this.intake == intake && matchesFanState() && !watchedBlocksChanged(level);
	}

	private void updateIntake(Level level, @Nullable Intake updated) {
		if (Objects.equals(intake, updated))
			return;
		intake = updated;
		FrogStemDuctNetwork.update(level, this, updated);
	}

	@Nullable
	public static IAirCurrentSource getOutlet(Level level, BlockPos fanPos, BlockPos stemPos, Direction side) {
		if (!level.isLoaded(fanPos))
			return null;
		FrogStemDuctBehaviour behaviour = BlockEntityBehaviour.get(level, fanPos, TYPE);
		return behaviour == null || behaviour.flow == null ? null : behaviour.flow.outlets().get(new Port(stemPos, side));
	}

	@Nullable
	private Intake findIntake(Level level, Direction facing, float range, float speed) {
		watchedBlocks = Map.of();
		if (!Float.isFinite(range) || range <= 0)
			return null;
		BlockPos fanPos = getPos();
		float straightRange = AirCurrent.getFlowLimit(level, fanPos, range, facing);
		int gap = (int) straightRange;
		float remaining = range - gap;
		if (straightRange != gap || remaining <= 0)
			return null;

		BlockPos inlet = fanPos.relative(facing, gap + 1);
		BlockState inletState = FrogStemDuctNetwork.loadedState(level, inlet);
		Direction inletSide = facing.getOpposite();
		if (!FrogStomachFungusStemBlock.hasOpenEnd(inletState, inletSide)) {
			// Reopening a capped intake should register the fan on the next tick.
			if (FrogStomachFungusStemBlock.stemAxis(inletState) == facing.getAxis())
				watchedBlocks = Map.of(inlet, inletState);
			return null;
		}

		boolean pushing = fan.getAirFlowDirection() == facing;
		Map<BlockPos, BlockState> watched = new HashMap<>();
		watched.put(inlet, inletState);
		FanProcessingType inheritedType = null;
		// Walk the gap in Create's processing order so the last catalyst in the flow wins.
		for (int distance = 1; distance <= gap; distance++) {
			int offset = pushing ? distance : gap + 1 - distance;
			BlockPos pos = fanPos.relative(facing, offset);
			watched.put(pos, level.getBlockState(pos));
			FanProcessingType type = FanProcessingType.getAt(level, pos);
			if (type != null)
				inheritedType = type;
		}

		watchedBlocks = watched;
		return new Intake(this, new Port(inlet, inletSide), range, remaining, Math.abs(speed), pushing, inheritedType);
	}

	private boolean watchedBlocksChanged(Level level) {
		for (var entry : watchedBlocks.entrySet()) {
			if (FrogStemDuctNetwork.loadedState(level, entry.getKey()) != entry.getValue())
				return true;
		}
		return false;
	}
}
