package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.Objects;
import java.util.UUID;
import java.util.function.Supplier;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramNbt;
import com.nobodiiiii.createbiotech.content.biocomputing.JointPrograms;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;
import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

public final class ProstheticJointBlockEntity extends BlockEntity {
	static final String PROGRAM = "MotionProgram";
	static final String ROLE = "PhysicalRole";
	private static final String JOINT_ID = "JointId";
	private static final String BINDING = "BindingId";
	private static final String HOST = "HostId";
	private static final String OWNER = "Owner";
	private static final Direction[] SIDES = Direction.values();

	private ComputerProgram program = ComputerProgram.EMPTY;
	@Nullable private ComputerCatalog boundTo;
	private boolean executable;
	private long revision;
	private ProstheticRole role = ProstheticRole.ATTACH;
	@Nullable private UUID jointId;
	@Nullable private UUID bindingId;
	@Nullable private UUID hostId;
	@Nullable private UUID owner;
	private long outputExpires;
	private long lastProgramTick = Long.MIN_VALUE;
	private JointTelemetry physical = JointTelemetry.EMPTY;
	private JointProgram.Output output = JointProgram.NATIVE;
	@Nullable private JointProgram.Output lock;
	@Nullable private SurgicalLimbType channel;

	public ProstheticJointBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.PROSTHETIC_JOINT.get(), pos, state);
	}

	/** A fresh item placement may restore the script but never a copied claim on a creature. */
	void placedFromItem(@Nullable UUID placingPlayer) {
		owner = placingPlayer;
		resetDrive();
		jointId = UUID.randomUUID();
		bindingId = null;
		hostId = null;
		setOutputSignal(0);
		setChanged();
		syncIdentity();
	}

	private void syncIdentity() {
		if (level instanceof ServerLevel server)
			server.sendBlockUpdated(worldPosition, getBlockState(), getBlockState(), Block.UPDATE_CLIENTS);
	}

	/** Rendering must never invent a block identity or request the editor's private data. */
	public @Nullable UUID knownJointId() {
		return jointId;
	}

	@Override
	public CompoundTag getUpdateTag(HolderLookup.Provider registries) {
		CompoundTag tag = new CompoundTag();
		if (jointId != null) tag.putUUID(JOINT_ID, jointId);
		return tag;
	}

	@Override
	public ClientboundBlockEntityDataPacket getUpdatePacket() {
		return ClientboundBlockEntityDataPacket.create(this);
	}

	@Override
	public void handleUpdateTag(CompoundTag tag, HolderLookup.Provider registries) {
		jointId = tag.hasUUID(JOINT_ID) ? tag.getUUID(JOINT_ID) : null;
	}

	@Override
	public void onDataPacket(Connection connection, ClientboundBlockEntityDataPacket packet, HolderLookup.Provider registries) {
		handleUpdateTag(packet.getTag(), registries);
	}

	@Override
	public void onLoad() {
		super.onLoad();
		if (level instanceof ServerLevel server && bindingId != null)
			ProstheticLinks.restoreAddress(server, this);
	}

	/** Called on the server. Also covers /setblock and structures without an item placement. */
	public UUID jointId() {
		if (jointId == null) {
			jointId = UUID.randomUUID();
			setChanged();
			syncIdentity();
		}
		return jointId;
	}

	public @Nullable UUID bindingId() {
		return bindingId;
	}

	public @Nullable UUID hostId() {
		return hostId;
	}

	public void bind(@Nullable UUID binding, @Nullable UUID host) {
		if (binding == null)
			host = null;
		if (Objects.equals(bindingId, binding) && Objects.equals(hostId, host))
			return;
		if (hostId != null) {
			ProstheticPhysics.stop(this);
			setOutputSignal(0);
		}
		resetDrive();
		bindingId = binding;
		hostId = host;
		setChanged();
	}

	JointProgramOpenPacket.LinkState linkState() {
		if (level == null || SubLevelCompat.getSpaceId(level, worldPosition) == null)
			return JointProgramOpenPacket.LinkState.STATIONARY;
		if (bindingId == null) return JointProgramOpenPacket.LinkState.AVAILABLE;
		if (hostId == null) return JointProgramOpenPacket.LinkState.RESERVED;
		if (lastProgramTick < level.getGameTime() - 2) return JointProgramOpenPacket.LinkState.SUSPENDED;
		return channel == null ? JointProgramOpenPacket.LinkState.FIXED
			: JointProgramOpenPacket.LinkState.valueOf(channel.name());
	}

	public ComputerProgram program() {
		ComputerCatalog base = ComputerCatalog.server();
		if (boundTo != base) {
			boundTo = base;
			program = program.rebind(JointPrograms.catalog(base));
			executable = JointPrograms.valid(program);
		}
		return program;
	}

	private void resetDrive() {
		lastProgramTick = Long.MIN_VALUE;
		physical = JointTelemetry.EMPTY;
		output = JointProgram.NATIVE;
		lock = null;
		channel = null;
	}

	/** Unprogrammed joints need only the native pose. Sample script inputs lazily so
	 * normal locomotion never scans redstone neighbours or converts rotations to Euler angles. */
	public JointProgram.Output drive(@Nullable SurgicalLimbType type, JointTelemetry telemetry,
		Supplier<JointProgram.Input> inputs) {
		if (!(level instanceof ServerLevel server)) return JointProgram.NATIVE;
		long now = server.getGameTime();
		if (lastProgramTick == now) return output;
		ComputerProgram current = program();
		var request = !executable || current.commands().isEmpty() ? JointProgram.NATIVE
			: JointPrograms.evaluate(current, inputs.get());
		if (lastProgramTick != now - 1 || request.mode() != JointProgram.Mode.LOCK) lock = null;
		if (request.mode() == JointProgram.Mode.LOCK && lock == null && telemetry != JointTelemetry.EMPTY)
			lock = request;
		physical = telemetry;
		lastProgramTick = now;
		channel = type;
		output = lock == null ? request : request.withLock(lock);
		setOutputSignal(output.signal());
		return output;
	}

	JointProgramOpenPacket.Status status() {
		return physical == JointTelemetry.EMPTY || level == null || lastProgramTick < level.getGameTime() - 1
			? JointProgramOpenPacket.Status.EMPTY : new JointProgramOpenPacket.Status(physical, output.mode());
	}

	long revision() { return revision; }

	public ProstheticRole role() { return role; }

	int allowedRoles() {
		return bindingId == null || !(level instanceof ServerLevel server) ? ProstheticRole.ALL
			: ProstheticTree.choices(server, bindingId, hostId);
	}

	boolean setProgram(ComputerProgram replacement, ProstheticRole selected) {
		if (selected == null || !JointPrograms.valid(replacement)) return false;
		if (role != selected && (allowedRoles() & selected.bit()) == 0) return false;
		if (program().equals(replacement) && role == selected) return true;
		resetDrive();
		if (role != selected) setOutputSignal(0);
		role = selected;
		program = replacement;
		executable = true;
		revision++;
		setChanged();
		return true;
	}

	/** Face centre in raw plot coordinates. The outer pad ends twelve pixels above the mounting surface. */
	public Vec3 localAnchor() {
		return Vec3.atCenterOf(worldPosition).relative(getBlockState().getValue(ProstheticJointBlock.FACING), 0.25);
	}

	public boolean canManage(Player player) {
		if (!(level instanceof ServerLevel server) || player.level() != server || !player.isAlive()
			|| (owner != null && !owner.equals(player.getUUID()) && !player.hasPermissions(2))
			|| player.isSpectator() || !player.mayBuild() || isRemoved()
			|| !SubLevelCompat.isValidSpacePosition(server, worldPosition)
			|| SubLevelCompat.getLoadedBlockEntity(server, worldPosition) != this
			|| !server.mayInteract(player, worldPosition))
			return false;

		var space = SubLevelCompat.getContaining(server, worldPosition);
		return space == null || server.mayInteract(player, BlockPos.containing(SubLevelCompat.toWorld(space, localAnchor())));
	}

	public boolean canEdit(Player player) {
		if (!canManage(player))
			return false;
		var space = SubLevelCompat.getContaining(player.level(), worldPosition);
		double range = player.blockInteractionRange() + 1;
		Vec3 eye = SubLevelCompat.toLocal(space, player.getEyePosition());
		return new AABB(worldPosition).distanceToSqr(eye) <= range * range;
	}

	/** The four rim inputs intentionally exclude our strongly powered rear support. */
	public int inputSignal() {
		if (level == null || isRemoved())
			return 0;
		Direction.Axis axis = getBlockState().getValue(ProstheticJointBlock.FACING).getAxis();
		int signal = 0;
		for (Direction side : SIDES) {
			if (side.getAxis() == axis)
				continue;
			BlockPos neighbor = worldPosition.relative(side);
			if (level.isLoaded(neighbor))
				signal = Math.max(signal, level.getSignal(neighbor, side));
			if (signal == 15)
				break;
		}
		return signal;
	}

	public int outputSignal() {
		return getBlockState().getValue(ProstheticJointBlock.POWER);
	}

	/** Renewed by the host every game tick. Never latch a stale output across unload or lost bindings. */
	public void setOutputSignal(int value) {
		if (!(level instanceof ServerLevel server) || isRemoved())
			return;
		value = Mth.clamp(value, 0, 15);
		outputExpires = server.getGameTime() + 3;
		if (outputSignal() == value || server.getBlockState(worldPosition) != getBlockState())
			return;
		BlockState next = getBlockState().setValue(ProstheticJointBlock.POWER, value);
		if (server.setBlock(worldPosition, next, Block.UPDATE_CLIENTS))
			ProstheticJointBlock.notifyOutput(server, worldPosition, next);
	}

	void expireOutput() {
		if (!(level instanceof ServerLevel server)) return;
		if (outputSignal() > 0 && server.getGameTime() >= outputExpires) setOutputSignal(0);
	}

	@Override
	public void setRemoved() {
		if (level instanceof ServerLevel)
			ProstheticPhysics.stop(this);
		super.setRemoved();
	}

	@Override
	public void saveToItem(ItemStack stack, HolderLookup.Provider registries) {
		copyProgramTo(stack);
	}

	void copyProgramTo(ItemStack stack) {
		CompoundTag data = new CompoundTag();
		if (role != ProstheticRole.ATTACH) data.putString(ROLE, role.id());
		if (!program.equals(ComputerProgram.EMPTY)) data.put(PROGRAM, ComputerProgramNbt.write(program));
		if (!data.isEmpty()) BlockItem.setBlockEntityData(stack, getType(), data);
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.putString(ROLE, role.id());
		if (jointId != null) tag.putUUID(JOINT_ID, jointId);
		if (bindingId != null) tag.putUUID(BINDING, bindingId);
		if (hostId != null) tag.putUUID(HOST, hostId);
		if (owner != null) tag.putUUID(OWNER, owner);
		if (revision != 0) tag.putLong("ProgramRevision", revision);
		if (!program.equals(ComputerProgram.EMPTY)) tag.put(PROGRAM, ComputerProgramNbt.write(program));
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		resetDrive();
		jointId = tag.hasUUID(JOINT_ID) ? tag.getUUID(JOINT_ID) : null;
		bindingId = jointId != null && tag.hasUUID(BINDING) ? tag.getUUID(BINDING) : null;
		hostId = bindingId != null && tag.hasUUID(HOST) ? tag.getUUID(HOST) : null;
		owner = tag.hasUUID(OWNER) ? tag.getUUID(OWNER) : null;
		revision = tag.getLong("ProgramRevision");
		role = ProstheticRole.byId(tag.getString(ROLE));
		boundTo = ComputerCatalog.server();
		// A shared calculation block may be unavailable until its catalog finishes reloading.
		program = ComputerProgramNbt.read(tag.getCompound(PROGRAM), JointPrograms.catalog(boundTo),
			JointPrograms.MAX_NODES);
		if (!JointPrograms.bounded(program)) program = ComputerProgram.EMPTY;
		executable = JointPrograms.valid(program);
		outputExpires = 0;
	}
}
