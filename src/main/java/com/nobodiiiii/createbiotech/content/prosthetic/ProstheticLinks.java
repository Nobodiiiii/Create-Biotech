package com.nobodiiiii.createbiotech.content.prosthetic;

import java.util.HashMap;
import java.util.Map;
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

/** Server-only index. Physical blocks and inventories never leave their plot, even while boxed. */
public final class ProstheticLinks extends SavedData {
	private static final Map<ServerPlayer, Selection> SELECTIONS = new WeakHashMap<>();
	private static final Factory<ProstheticLinks> FACTORY = new Factory<>(ProstheticLinks::new, ProstheticLinks::load);
	// The index is authoritative even while the other endpoint's chunk is unloaded.
	private final Map<UUID, UUID> hosts = new HashMap<>();
	private final Map<UUID, Endpoint> byDonor = new HashMap<>();
	private final Map<UUID, UUID> bySpace = new HashMap<>();

	private record Selection(ServerLevel level, Endpoint endpoint, long expires) {}
	private record Endpoint(UUID space, BlockPos pos, UUID joint) {
		@Nullable
		ProstheticJointBlockEntity resolve(ServerLevel level) {
			return SubLevelCompat.resolveBlockEntityFast(level, pos, space) instanceof ProstheticJointBlockEntity block
				&& joint.equals(block.jointId()) ? block : null;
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
		if (get(level).occupied(level, endpoint)) {
			tell(player, "occupied");
			return;
		}
		SELECTIONS.put(player, new Selection(level, endpoint, level.getGameTime() + 1200));
		tell(player, "selected");
	}

	/** A loaded, positively missing connector can be replaced. An unloaded one still owns its plot. */
	private boolean occupied(ServerLevel level, Endpoint endpoint) {
		UUID donor = bySpace.get(endpoint.space);
		if (donor == null) return false;
		Endpoint old = byDonor.get(donor);
		if (!level.isLoaded(old.pos)) return true;
		ProstheticJointBlockEntity joint = old.resolve(level);
		if (joint != null && donor.equals(joint.bindingId())) return true;
		forget(donor);
		return false;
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
		if (links.occupied(level, endpoint)) {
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
		links.byDonor.put(donor, endpoint);
		links.bySpace.put(endpoint.space, donor);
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
		bySpace.remove(endpoint.space, donor);
		setDirty();
	}

	public static void onBroken(ServerLevel level, ProstheticJointBlockEntity joint) {
		if (joint.bindingId() == null) return;
		var links = get(level);
		var endpoint = links.byDonor.get(joint.bindingId());
		if (endpoint != null && endpoint.joint.equals(joint.jointId()) && endpoint.pos.equals(joint.getBlockPos()))
			links.forget(joint.bindingId());
	}

	public static boolean detach(ServerPlayer player, ProstheticJointBlockEntity joint) {
		if (joint.bindingId() == null || !joint.canEdit(player)) return false;
		onBroken(player.serverLevel(), joint);
		joint.bind(null, null);
		tell(player, "detached");
		return true;
	}

	/** Claims are made only by real, loaded hosts. Preview/pack entities cannot acquire a body. */
	@Nullable
	public static ProstheticJointBlockEntity resolve(SlimeBionicEntity host, UUID donor) {
		if (!(host.level() instanceof ServerLevel level) || !host.isAddedToLevel() || !host.isAlive()) return null;
		var links = get(level);
		Endpoint endpoint = links.byDonor.get(donor);
		if (endpoint == null) return null;
		ProstheticJointBlockEntity joint = endpoint.resolve(level);
		UUID assigned = links.hosts.get(donor);
		if (joint == null || !donor.equals(joint.bindingId())
			|| assigned != null && !host.getUUID().equals(assigned)) return null;
		if (SubLevelCompat.toWorld(level, endpoint.pos, joint.localAnchor()).distanceToSqr(host.getBoundingBox().getCenter()) > 16 * 16)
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
			if (!link.hasUUID("Donor") || !link.hasUUID("Space") || !link.hasUUID("Joint")
				|| !link.contains("Pos", Tag.TAG_LONG)) continue;
			UUID donor = link.getUUID("Donor"), space = link.getUUID("Space");
			if (data.byDonor.containsKey(donor) || data.bySpace.putIfAbsent(space, donor) != null) continue;
			if (link.hasUUID("Host")) data.hosts.put(donor, link.getUUID("Host"));
			data.byDonor.put(donor, new Endpoint(space, BlockPos.of(link.getLong("Pos")), link.getUUID("Joint")));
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
			link.putUUID("Space", endpoint.space);
			link.putLong("Pos", endpoint.pos.asLong());
			link.putUUID("Joint", endpoint.joint);
			list.add(link);
		});
		tag.put("Links", list);
		return tag;
	}
}
