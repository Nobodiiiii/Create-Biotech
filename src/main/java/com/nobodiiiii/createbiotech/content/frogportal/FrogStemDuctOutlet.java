package com.nobodiiiii.createbiotech.content.frogportal;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.content.kinetics.fan.AirCurrent;
import com.simibubi.create.content.kinetics.fan.EncasedFanBlockEntity;
import com.simibubi.create.content.kinetics.fan.IAirCurrentSource;
import com.simibubi.create.content.kinetics.fan.processing.FanProcessingType;
import com.simibubi.create.infrastructure.config.AllConfigs;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A transient Create air source at one open face of a stem. */
final class FrogStemDuctOutlet implements IAirCurrentSource {
	private final EncasedFanBlockEntity fan;
	private final BlockPos pos;
	private final Direction side;
	private final FrogStemDuctParticleOption particle;
	private final OutletAirCurrent current = new OutletAirCurrent();
	private float range;
	private float speed;
	private boolean outward;
	private boolean closed;
	@Nullable
	private FanProcessingType inheritedType;

	FrogStemDuctOutlet(EncasedFanBlockEntity fan, BlockPos pos, Direction side) {
		this.fan = fan;
		this.pos = pos;
		this.side = side;
		particle = new FrogStemDuctParticleOption(fan.getBlockPos(), pos, side);
	}

	void rebuild(float range, float speed, boolean pushing, @Nullable FanProcessingType inheritedType) {
		this.range = range;
		this.speed = speed;
		this.outward = pushing;
		this.inheritedType = inheritedType;
		boolean firstBuild = current.direction == null;
		current.rebuild();
		if (firstBuild)
			current.findEntities();
	}

	boolean isOwnedBy(EncasedFanBlockEntity fan) {
		return this.fan == fan;
	}

	void tick(Level level, boolean findEntities) {
		if (current.maxDistance == 0)
			return;
		if (findEntities)
			current.findEntities();
		current.tickOutlet(level);
	}

	void close() {
		closed = true;
	}

	@Override
	public AirCurrent getAirCurrent() {
		return current;
	}

	@Override
	@Nullable
	public Level getAirCurrentWorld() {
		return fan.getAirCurrentWorld();
	}

	@Override
	public BlockPos getAirCurrentPos() {
		return pos;
	}

	@Override
	public Direction getAirflowOriginSide() {
		return side;
	}

	@Override
	public Direction getAirFlowDirection() {
		return outward ? side : side.getOpposite();
	}

	@Override
	public float getSpeed() {
		return Math.copySign(speed, fan.getSpeed());
	}

	@Override
	public float getMaxDistance() {
		return range;
	}

	@Override
	public boolean isSourceRemoved() {
		return closed || fan.isRemoved() || fan.getSpeed() == 0;
	}

	private final class OutletAirCurrent extends AirCurrent {
		private OutletAirCurrent() {
			super(FrogStemDuctOutlet.this);
		}

		@Override
		@Nullable
		public FanProcessingType getTypeAt(float offset) {
			FanProcessingType local = super.getTypeAt(offset);
			if (local != null)
				return local;
			return offset >= 0 && offset <= maxDistance ? inheritedType : null;
		}

		void tickOutlet(Level level) {
			// Compatibility hooks can initialize airflow state in AirCurrent.tick().
			super.tick();

			// The stock particle factory looks for a block entity at the outlet position.
			if (level.isClientSide && level.random.nextFloat() < AllConfigs.client().fanParticleDensity.get()) {
				float offset = pushing ? 0.5f : maxDistance + 0.5f;
				Vec3 spawn = Vec3.atCenterOf(pos).add(Vec3.atLowerCornerOf(side.getNormal()).scale(offset));
				level.addParticle(particle, spawn.x, spawn.y, spawn.z, 0, 0, 0);
			}
		}
	}
}
