package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.WeakHashMap;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.surgery.ProstheticPlacement;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalAssembly;
import com.nobodiiiii.createbiotech.entity.SlimeBionicEntity;
import com.nobodiiiii.createbiotech.foundation.utility.SubLevelCompat;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Server-only pairings. The joint UUID is permanent, while position and plot are addresses. */
public final class ProstheticLinks extends SavedData {
	private static final Map<ServerPlayer, Selection> SELECTIONS = new WeakHashMap<>();
	private static final Factory<ProstheticLinks> FACTORY = new Factory<>(ProstheticLinks::new, ProstheticLinks::load);
	// The index is authoritative even while the other endpoint's chunk is unloaded.
	private final Map<UUID, UUID> hosts = new HashMap<>();
	private final Map<UUID, Endpoint> byDonor = new HashMap<>();
	private final Map<UUID, UUID> byJoint = new HashMap<>();
	// One machine can only be driven from one socket. If two claimed blocks are
	// assembled together, retain both reservations but drive neither until separated.
	private final Map<UUID, Set<UUID>> bySpace = new HashMap<>();

	private record Selection(ServerLevel level, Endpoint endpoint, long expires) {}
	private record Endpoint(@Nullable UUID space, BlockPos pos, UUID joint) {
		boolean at(ServerLevel level, BlockPos address) {
			return pos.equals(address) && SubLevelCompat.matchesSpace(level, address, space);
		}

		@Nullable
		ProstheticJointBlockEntity resolve(ServerLevel level) {
			return SubLevelCompat.resolveBlockEntityFast(level, pos, space) instanceof ProstheticJointBlockEntity block
				&& !block.isRemoved() && joint.equals(block.knownJointId()) ? block : null;
		}
	}

	private static ProstheticLinks get(ServerLevel level) {
		return level.getDataStorage().computeIfAbsent(FACTORY, "create_biotech_prosthetic_links");
	}

	private static void tell(ServerPlayer player, String key) {
		player.displayClientMessage(Component.translatable("create_biotech.prosthetic_joint." + key), true);
	}

	public static void select(ServerPlayer player, ProstheticJointBlockEntity joint) {
		ServerLevel level = player.serverLevel();
		if (!joint.canEdit(player)) return;
		UUID space = SubLevelCompat.getSpaceId(level, joint.getBlockPos());
		Selection previous = SELECTIONS.remove(player);
		if (space == null) {
			tell(player, "requires_body");
			return;
		}
		var endpoint = new Endpoint(space, joint.getBlockPos().immutable(), joint.jointId());
		if (previous != null && previous.endpoint.equals(endpoint) && level.getGameTime() < previous.expires) {
			tell(player, "cancelled");
			return;
		}
		if (get(level).occupied(endpoint)) {
			tell(player, "occupied");
			return;
		}
		SELECTIONS.put(player, new Selection(level, endpoint, level.getGameTime() + 1200));
		tell(player, "selected");
	}

	private boolean occupied(Endpoint endpoint) {
		return byJoint.containsKey(endpoint.joint) || bySpace.containsKey(endpoint.space);
	}

	private boolean reserve(UUID donor, Endpoint endpoint) {
		if (byDonor.containsKey(donor) || byJoint.putIfAbsent(endpoint.joint, donor) != null) return false;
		byDonor.put(donor, endpoint);
		if (endpoint.space != null)
			bySpace.computeIfAbsent(endpoint.space, ignored -> new HashSet<>()).add(donor);
		return true;
	}

	private void unindex(UUID donor, Endpoint endpoint) {
		if (endpoint.space == null) return;
		var donors = bySpace.get(endpoint.space);
		if (donors != null && donors.remove(donor) && donors.isEmpty()) bySpace.remove(endpoint.space);
	}

	private void relocate(UUID donor, Endpoint previous, Endpoint next) {
		if (previous.equals(next)) return;
		unindex(donor, previous);
		byDonor.put(donor, next);
		if (next.space != null)
			bySpace.computeIfAbsent(next.space, ignored -> new HashSet<>()).add(donor);
		setDirty();
	}

	/** Only the callback for the exact old address may move a claim. During
	 * afterMove the original may still exist, so searching for a nearby block
	 * or waiting for the old one to disappear would be ambiguous. */
	static void afterMove(ServerLevel level, BlockPos oldPos, ProstheticJointBlockEntity moved) {
		UUID donor = moved.bindingId();
		if (donor == null) return;
		var links = get(level);
		var old = links.match(donor, moved);
		if (old == null || !old.at(level, oldPos)) return;
		links.moveTo(level, donor, old, moved);
	}

	@Nullable
	private Endpoint match(UUID donor, ProstheticJointBlockEntity joint) {
		var old = byDonor.get(donor);
		return old != null && old.joint.equals(joint.knownJointId()) && donor.equals(byJoint.get(old.joint))
			&& Objects.equals(hosts.get(donor), joint.hostId()) ? old : null;
	}

	private void moveTo(ServerLevel level, UUID donor, Endpoint old, ProstheticJointBlockEntity moved) {
		BlockPos pos = moved.getBlockPos();
		if (!SubLevelCompat.isValidSpacePosition(level, pos)) return;
		relocate(donor, old, new Endpoint(SubLevelCompat.getSpaceId(level, pos), pos.immutable(), old.joint));
	}

	/** Repair a pre-fix split once on load. A duplicate cannot steal a live or
	 * unloaded connector. Only an already-loaded, positively vacated address qualifies. */
	static void restoreAddress(ServerLevel level, ProstheticJointBlockEntity joint) {
		UUID donor = joint.bindingId();
		if (donor == null || joint.isRemoved()) return;
		var links = get(level);
		var old = links.match(donor, joint);
		if (old == null || old.at(level, joint.getBlockPos()) || !old.at(level, old.pos)
			|| !level.isLoaded(old.pos) || level.getBlockState(old.pos).is(joint.getBlockState().getBlock())
			|| SubLevelCompat.getLoadedBlockEntity(level, joint.getBlockPos()) != joint) return;
		links.moveTo(level, donor, old, joint);
	}

	public static boolean place(ServerPlayer player, BlockPos table, BlockHitResult hit) {
		Selection selection = SELECTIONS.get(player);
		if (selection == null) return false;
		ServerLevel level = player.serverLevel();
		Endpoint endpoint = selection.endpoint;
		ProstheticJointBlockEntity joint = endpoint.resolve(level);
		Vec3 point = hit.getLocation();
		double reach = player.blockInteractionRange() + 1;
		if (level != selection.level || level.getGameTime() >= selection.expires || joint == null
			|| !joint.canManage(player) || !level.mayInteract(player, table)
			|| SubLevelCompat.getSpaceId(level, table) != null
			|| player.getEyePosition().distanceToSqr(point) > reach * reach
			|| player.getEyePosition().distanceToSqr(SubLevelCompat.toWorld(level, endpoint.pos, joint.localAnchor())) > 144) {
			SELECTIONS.remove(player);
			tell(player, "expired");
			return true;
		}
		ProstheticLinks links = get(level);
		if (links.occupied(endpoint)) {
			SELECTIONS.remove(player);
			tell(player, "occupied");
			return true;
		}
		UUID donor = UUID.randomUUID();
		if (!ProstheticPlacement.place(level, table, point, donor)) {
			tell(player, "no_space");
			return true;
		}
		SELECTIONS.remove(player);
		links.reserve(donor, endpoint);
		links.setDirty();
		joint.bind(donor, null);
		level.playSound(null, table, SoundEvents.IRON_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 0.6f, 1.4f);
		tell(player, "placed");
		return true;
	}

	private void forget(UUID donor) {
		Endpoint endpoint = byDonor.remove(donor);
		if (endpoint == null) return;
		hosts.remove(donor);
		byJoint.remove(endpoint.joint, donor);
		unindex(donor, endpoint);
		setDirty();
	}

	public static void onBroken(ServerLevel level, ProstheticJointBlockEntity joint) {
		if (joint.bindingId() == null) return;
		var links = get(level);
		var endpoint = links.byDonor.get(joint.bindingId());
		if (endpoint != null && endpoint.joint.equals(joint.knownJointId()) && endpoint.at(level, joint.getBlockPos()))
			links.forget(joint.bindingId());
	}

	public static boolean detach(ServerPlayer player, ProstheticJointBlockEntity joint) {
		if (joint.bindingId() == null || !joint.canEdit(player)) return false;
		onBroken(player.serverLevel(), joint);
		joint.bind(null, null);
		tell(player, "detached");
		return true;
	}

	/** Read-only editor lookup. Never acquire a host, load chunks or follow a stale address. */
	@Nullable
	static ProstheticJointBlockEntity lookup(ServerLevel level, UUID donor) {
		var index = get(level);
		var endpoint = index.byDonor.get(donor);
		if (endpoint == null || !donor.equals(index.byJoint.get(endpoint.joint))) return null;
		var block = endpoint.resolve(level);
		return block != null && donor.equals(block.bindingId()) ? block : null;
	}

	/** Claims are made only by real, loaded hosts. Preview/pack entities cannot acquire a body. */
	@Nullable
	public static ProstheticJointBlockEntity resolve(SlimeBionicEntity host, UUID donor) {
		if (!(host.level() instanceof ServerLevel level) || !host.isAddedToLevel() || !host.isAlive()) return null;
		var links = get(level);
		Endpoint endpoint = links.byDonor.get(donor);
		if (endpoint == null || endpoint.space == null || !donor.equals(links.byJoint.get(endpoint.joint))) return null;
		var candidates = links.bySpace.get(endpoint.space);
		if (candidates == null || candidates.size() != 1 || !candidates.contains(donor)) return null;
		ProstheticJointBlockEntity joint = endpoint.resolve(level);
		UUID assigned = links.hosts.get(donor);
		if (joint == null || !donor.equals(joint.bindingId())
			|| assigned != null && !host.getUUID().equals(assigned)) return null;
		// A split may change the centre and plot identity. Distance gates acquisition only.
		if (!host.connectedProstheticDonors().contains(donor)
			&& SubLevelCompat.toWorld(level, endpoint.pos, joint.localAnchor()).distanceToSqr(host.getBoundingBox().getCenter()) > 16 * 16)
			return null;
		if (assigned == null) {
			links.hosts.put(donor, host.getUUID());
			links.setDirty();
		}
		joint.bind(donor, host.getUUID());
		return joint;
	}

	/** A packed host keeps its UUID. Editing it on a table creates a fresh host upon repacking. */
	public static void onTable(ServerLevel level, UUID hostId, SurgicalAssembly assembly) {
		for (var source : assembly.sources()) {
			if (!source.profile().isProsthetic()) continue;
			var links = get(level);
			if (!links.hosts.remove(source.donorId(), hostId)) continue;
			links.setDirty();
			var endpoint = links.byDonor.get(source.donorId());
			var joint = endpoint == null ? null : endpoint.resolve(level);
			if (joint != null && hostId.equals(joint.hostId()) && source.donorId().equals(joint.bindingId()))
				joint.bind(source.donorId(), null);
		}
	}

	/** Only destructively discarded sockets lose their reservation. Normal box moves retain it. */
	public static void discard(ServerLevel level, UUID donor) {
		var links = get(level);
		if (!links.hosts.containsKey(donor)) links.release(level, donor);
	}

	private void release(ServerLevel level, UUID donor) {
		var endpoint = byDonor.get(donor);
		var joint = endpoint == null ? null : endpoint.resolve(level);
		if (joint != null && donor.equals(joint.bindingId())) joint.bind(null, null);
		forget(donor);
	}

	public static void onDeath(ServerLevel level, SlimeBionicEntity host) {
		if (host.getAssembly() == null) return;
		for (var source : host.getAssembly().sources()) {
			if (!source.profile().isProsthetic()) continue;
			var links = get(level);
			if (host.getUUID().equals(links.hosts.get(source.donorId())))
				links.release(level, source.donorId());
		}
	}

	private static ProstheticLinks load(CompoundTag tag, HolderLookup.Provider registries) {
		var data = new ProstheticLinks();
		for (Tag entry : tag.getList("Links", Tag.TAG_COMPOUND)) {
			CompoundTag link = (CompoundTag) entry;
			if (!link.hasUUID("Donor") || !link.hasUUID("Joint") || !link.contains("Pos", Tag.TAG_LONG)
				|| !link.hasUUID("Space") && !link.getBoolean("Stationary")) continue;
			UUID donor = link.getUUID("Donor");
			UUID space = link.hasUUID("Space") ? link.getUUID("Space") : null;
			if (!data.reserve(donor, new Endpoint(space, BlockPos.of(link.getLong("Pos")), link.getUUID("Joint")))) continue;
			if (link.hasUUID("Host")) data.hosts.put(donor, link.getUUID("Host"));
		}
		return data;
	}

	@Override
	public CompoundTag save(CompoundTag tag, HolderLookup.Provider registries) {
		var list = new ListTag();
		byDonor.forEach((donor, endpoint) -> {
			var link = new CompoundTag();
			link.putUUID("Donor", donor);
			if (hosts.containsKey(donor)) link.putUUID("Host", hosts.get(donor));
			if (endpoint.space != null) link.putUUID("Space", endpoint.space);
			else link.putBoolean("Stationary", true);
			link.putLong("Pos", endpoint.pos.asLong());
			link.putUUID("Joint", endpoint.joint);
			list.add(link);
		});
		tag.put("Links", list);
		return tag;
	}
}
