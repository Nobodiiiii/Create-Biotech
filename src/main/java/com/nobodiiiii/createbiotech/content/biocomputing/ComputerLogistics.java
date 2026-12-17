package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.IntPredicate;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderEntry;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.simibubi.create.Create;
import com.simibubi.create.content.logistics.BigItemStack;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.InventorySummary;
import com.simibubi.create.content.logistics.packager.PackagingRequest;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.packagerLink.LogisticsNetwork;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

final class ComputerLogistics {
	private static final int ORDER_COOLDOWN = 20;
	private static final int MAX_ORDER_ITEMS = PackageItem.SLOTS * 64;
	// Create's performPackageRequests calls each packager at most this many times.
	private static final int MAX_PACKAGES_PER_PACKAGER = 100;

	private final UUID[] networks = new UUID[ComputerIO.STOCK_NETWORK_SLOTS];
	@Nullable
	private UUID operator;
	private long nextOrderTick;

	boolean matches(int slot, UUID frequency) {
		return frequency.equals(networks[slot]);
	}

	int boundSlots() {
		int mask = 0;
		for (int slot = 0; slot < networks.length; slot++)
			if (networks[slot] != null)
				mask |= 1 << slot;
		return mask;
	}

	ComputerRuntime.StockStatus status(int slot, boolean running) {
		UUID network = networks[slot];
		if (network == null)
			return ComputerRuntime.StockStatus.UNBOUND;
		LogisticsNetwork linked = Create.LOGISTICS.logisticsNetworks.get(network);
		if (linked == null)
			return ComputerRuntime.StockStatus.UNAVAILABLE;
		if (!linked.locked)
			return ComputerRuntime.StockStatus.AVAILABLE;
		return running && !mayInteract(linked)
			? ComputerRuntime.StockStatus.PROTECTED
			: ComputerRuntime.StockStatus.LOCKED;
	}

	boolean mayEdit(Player player) {
		for (UUID network : networks)
			if (network != null && !Create.LOGISTICS.mayInteract(network, player))
				return false;
		return true;
	}

	boolean bind(int slot, @Nullable UUID network, Runnable markChanged) {
		LogisticsNetwork previous = Create.LOGISTICS.logisticsNetworks.get(networks[slot]);
		if ((previous != null && !mayInteract(previous)) || (network != null && !mayUseNetwork(network)))
			return false;
		if (!Objects.equals(networks[slot], network)) {
			networks[slot] = network;
			markChanged.run();
		}
		return true;
	}

	@Nullable UUID operator() { return operator; }

	void setOperator(@Nullable UUID operator) {
		this.operator = operator;
	}

	long count(int slot, List<String> filters) {
		Set<Item> items = new HashSet<>();
		Set<TagKey<Item>> tags = new HashSet<>();
		for (String filter : filters) {
			if (filter.startsWith("#")) {
				ResourceLocation id = ResourceLocation.tryParse(filter.substring(1));
				if (id != null)
					tags.add(TagKey.create(Registries.ITEM, id));
			} else {
				Item item = item(filter);
				if (item != null)
					items.add(item);
			}
		}
		if (items.isEmpty() && tags.isEmpty())
			return 0;
		var stock = summary(slot).getItemMap();
		if (tags.isEmpty())
			return items.stream().flatMap(item -> stock.getOrDefault(item, List.of()).stream())
				.mapToLong(ComputerLogistics::count).sum();
		return stock.values().stream().flatMap(List::stream)
			.filter(entry -> items.contains(entry.stack.getItem()) || tags.stream().anyMatch(entry.stack::is))
			.mapToLong(ComputerLogistics::count).sum();
	}

	@Nullable
	Map<String, Long> details(int slot, List<String> items) {
		if (!mayUseNetwork(networks[slot]))
			return null;
		var stock = LogisticsManager.getSummaryOfNetwork(networks[slot], true).getItemMap();
		Map<String, Long> counts = new LinkedHashMap<>();
		for (String id : items) {
			if (id.startsWith("#")) {
				TagKey<Item> tag = ComputerItemReference.parseTag(id, false);
				if (tag == null)
					continue;
				List<Map.Entry<String, Long>> matched = new ArrayList<>();
				for (var entry : stock.entrySet()) {
					long amount = entry.getValue().stream()
						.filter(stack -> stack.stack.is(tag))
						.mapToLong(ComputerLogistics::count).sum();
					if (amount > 0)
						matched.add(Map.entry(BuiltInRegistries.ITEM.getKey(entry.getKey()).toString(), amount));
				}
				matched.sort(Map.Entry.comparingByKey());
				for (var entry : matched) {
					if (counts.size() >= ComputerRuntime.MAX_ENTRIES)
						return counts;
					counts.putIfAbsent(entry.getKey(), entry.getValue());
				}
			} else {
				if (counts.size() >= ComputerRuntime.MAX_ENTRIES)
					return counts;
				counts.computeIfAbsent(id, key -> stock.getOrDefault(item(key), List.of()).stream()
					.mapToLong(ComputerLogistics::count).sum());
			}
		}
		return counts;
	}

	long total(int slot) {
		return summary(slot).getItemMap().values().stream().flatMap(List::stream)
			.mapToLong(ComputerLogistics::count).sum();
	}

	int types(int slot) {
		return (int) summary(slot).getItemMap().values().stream()
			.filter(entries -> entries.stream().anyMatch(entry -> entry.count > 0)).count();
	}

	OrderResult order(int slot, String address, List<OrderEntry> items, long now, Runnable markChanged, Runnable onDispatch) {
		UUID network = networks[slot];
		if (!mayUseNetwork(network))
			return OrderResult.NETWORK_UNAVAILABLE;
		if (now < nextOrderTick)
			return OrderResult.COOLDOWN;
		if (address.isBlank())
			return OrderResult.INVALID_ORDER;
		List<OrderEntry> concreteEntries = new ArrayList<>();
		List<TagOrder> tagEntries = new ArrayList<>();
		int total = 0;
		for (OrderEntry entry : items) {
			long amount = entry.count();
			if (amount <= 0 || amount > MAX_ORDER_ITEMS - total)
				return OrderResult.INVALID_ORDER;
			if (entry.item().startsWith("#")) {
				TagKey<Item> tag = ComputerItemReference.parseTag(entry.item(), false);
				if (tag == null)
					return OrderResult.INVALID_ORDER;
				tagEntries.add(new TagOrder(tag, (int) amount));
			} else {
				Item item = item(entry.item());
				if (item == null || item.getDefaultInstance().isEmpty())
					return OrderResult.INVALID_ORDER;
				concreteEntries.add(entry);
			}
			total += (int) amount;
		}
		if (total == 0)
			return OrderResult.INVALID_ORDER;

		nextOrderTick = now + ORDER_COOLDOWN;
		markChanged.run();
		List<BigItemStack> stacks = tagEntries.isEmpty() ? orderItems(concreteEntries)
			: resolveOrderWithTags(network, concreteEntries, tagEntries);
		if (stacks == null)
			return OrderResult.INSUFFICIENT_STOCK;
		if (stacks.isEmpty())
			return OrderResult.INVALID_ORDER;

		var requests = LogisticsManager.findPackagersForRequest(network, PackageOrderWithCrafts.simple(stacks), null, address);
		int requested = stacks.stream().mapToInt(entry -> entry.count).sum();
		int available = requests.values().stream().mapToInt(PackagingRequest::getCount).sum();
		if (available != requested)
			return OrderResult.INSUFFICIENT_STOCK;
		if (requests.keySet().stream().anyMatch(packager -> packager.isTooBusyFor(RequestType.REDSTONE)))
			return OrderResult.PACKAGER_BUSY;
		for (var requestsAtPackager : requests.asMap().values()) {
			int packages = 0;
			for (PackagingRequest request : requestsAtPackager) {
				int itemsPerPackage = request.item().canFitInsideContainerItems() ? PackageItem.SLOTS : 1;
				packages += Math.ceilDiv(request.getCount(), itemsPerPackage);
			}
			if (packages > MAX_PACKAGES_PER_PACKAGER)
				return OrderResult.ORDER_TOO_LARGE;
		}
		onDispatch.run();
		LogisticsManager.performPackageRequests(requests);
		int remaining = requests.values().stream().mapToInt(PackagingRequest::getCount).sum();
		if (remaining == 0)
			return OrderResult.PACKED;
		return remaining == requested ? OrderResult.NOT_PACKED : OrderResult.PARTIAL;
	}

	private InventorySummary summary(int slot) {
		UUID network = networks[slot];
		return mayUseNetwork(network) ? LogisticsManager.getSummaryOfNetwork(network, true) : InventorySummary.EMPTY;
	}

	private boolean mayUseNetwork(@Nullable UUID network) {
		LogisticsNetwork linked = network == null ? null : Create.LOGISTICS.logisticsNetworks.get(network);
		return linked != null && mayInteract(linked);
	}

	private boolean mayInteract(LogisticsNetwork linked) {
		return !linked.locked || linked.owner == null || linked.owner.equals(operator);
	}

	private static long count(BigItemStack entry) {
		return Math.max(0, entry.count);
	}

	@Nullable
	private static Item item(String text) {
		ResourceLocation id = ComputerItemReference.parseId(text);
		return id == null ? null : BuiltInRegistries.ITEM.getOptional(id).orElse(null);
	}

	private static List<BigItemStack> orderItems(List<OrderEntry> entries) {
		Map<Item, Integer> counts = new LinkedHashMap<>();
		int total = 0;
		for (OrderEntry entry : entries) {
			Item item = item(entry.item());
			long amount = entry.count();
			if (item == null || item.getDefaultInstance().isEmpty() || amount <= 0 || amount > MAX_ORDER_ITEMS - total)
				return List.of();
			int count = (int) amount;
			total += count;
			counts.merge(item, count, Integer::sum);
		}
		List<BigItemStack> items = new ArrayList<>(counts.size());
		counts.forEach((item, amount) -> items.add(new BigItemStack(item.getDefaultInstance(), amount)));
		return items;
	}

	@Nullable
	private static List<BigItemStack> resolveOrderWithTags(UUID network, List<OrderEntry> concreteEntries, List<TagOrder> tagEntries) {
		var stock = LogisticsManager.getSummaryOfNetwork(network, true).getItemMap();
		Map<Item, Integer> available = new HashMap<>();
		for (var entry : stock.entrySet()) {
			Item item = entry.getKey();
			ItemStack defaultStack = item.getDefaultInstance();
			if (defaultStack.isEmpty())
				continue;
			long count = 0;
			for (BigItemStack big : entry.getValue()) {
				if (ItemStack.isSameItemSameComponents(big.stack, defaultStack))
					count += count(big);
			}
			if (count > 0)
				available.put(item, (int) Math.min(Integer.MAX_VALUE, count));
		}

		Map<Item, Integer> counts = new LinkedHashMap<>();
		for (OrderEntry entry : concreteEntries) {
			Item item = item(entry.item());
			int amount = (int) entry.count();
			int have = available.getOrDefault(item, 0);
			if (have < amount)
				return null;
			available.put(item, have - amount);
			counts.merge(item, amount, Integer::sum);
		}

		for (TagOrder tagOrder : tagEntries) {
			int needed = tagOrder.count();
			List<Item> candidates = new ArrayList<>();
			for (var entry : available.entrySet()) {
				if (entry.getValue() > 0 && entry.getKey().getDefaultInstance().is(tagOrder.tag()))
					candidates.add(entry.getKey());
			}
			candidates.sort(Comparator.<Item>comparingInt(item -> available.getOrDefault(item, 0)).reversed()
				.thenComparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));
			for (Item candidate : candidates) {
				if (needed <= 0)
					break;
				int have = available.getOrDefault(candidate, 0);
				int take = Math.min(have, needed);
				if (take > 0) {
					available.put(candidate, have - take);
					counts.merge(candidate, take, Integer::sum);
					needed -= take;
				}
			}
			if (needed > 0)
				return null;
		}

		List<BigItemStack> items = new ArrayList<>(counts.size());
		counts.forEach((item, amount) -> items.add(new BigItemStack(item.getDefaultInstance(), amount)));
		return items;
	}

	private record TagOrder(TagKey<Item> tag, int count) {}

	CompoundTag save(boolean executionHost) {
		CompoundTag tag = new CompoundTag();
		for (int slot = 0; slot < networks.length; slot++)
			if (networks[slot] != null)
				tag.putUUID("Network" + (slot + 1), networks[slot]);
		if (executionHost && operator != null)
			tag.putUUID("Operator", operator);
		tag.putLong("NextOrderTick", nextOrderTick);
		return tag;
	}

	void load(CompoundTag tag, IntPredicate hasName) {
		for (int slot = 0; slot < networks.length; slot++) {
			String key = "Network" + (slot + 1);
			networks[slot] = hasName.test(slot) && tag.hasUUID(key) ? tag.getUUID(key) : null;
		}
		operator = tag.hasUUID("Operator") ? tag.getUUID("Operator") : null;
		nextOrderTick = tag.getLong("NextOrderTick");
	}
}
