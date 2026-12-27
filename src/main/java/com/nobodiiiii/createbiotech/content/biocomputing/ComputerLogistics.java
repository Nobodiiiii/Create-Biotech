package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayDeque;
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
	private final UUID[] networks;
	@Nullable
	private UUID operator;

	ComputerLogistics(int slots) {
		networks = new UUID[slots];
	}

	boolean matches(int slot, UUID frequency) {
		return frequency.equals(networks[slot]);
	}

	boolean isBound(int slot) {
		return networks[slot] != null;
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

	OrderResult order(int slot, String address, List<OrderEntry> items, Runnable onDispatch, ComputerExecutionBudget budget) {
		UUID network = networks[slot];
		if (!mayUseNetwork(network))
			return OrderResult.NETWORK_UNAVAILABLE;
		if (address.isBlank())
			return OrderResult.INVALID_ORDER;
		List<OrderEntry> concreteEntries = new ArrayList<>();
		Map<TagKey<Item>, Integer> tagEntries = new LinkedHashMap<>();
		long total = 0;
		for (OrderEntry entry : items) {
			long amount = entry.count();
			if (amount <= 0 || amount > Integer.MAX_VALUE - total)
				return OrderResult.INVALID_ORDER;
			if (entry.item().startsWith("#")) {
				TagKey<Item> tag = ComputerItemReference.parseTag(entry.item(), false);
				if (tag == null)
					return OrderResult.INVALID_ORDER;
				tagEntries.merge(tag, (int) amount, Integer::sum);
			} else {
				Item item = item(entry.item());
				if (item == null || item.getDefaultInstance().isEmpty())
					return OrderResult.INVALID_ORDER;
				concreteEntries.add(entry);
			}
			total += amount;
		}
		if (total == 0)
			return OrderResult.INVALID_ORDER;

		List<BigItemStack> stacks = tagEntries.isEmpty() ? orderItems(concreteEntries)
			: resolveOrderWithTags(network, concreteEntries, tagEntries, budget);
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
			if (item == null || item.getDefaultInstance().isEmpty() || amount <= 0 || amount > Integer.MAX_VALUE - total)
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
	private static List<BigItemStack> resolveOrderWithTags(UUID network, List<OrderEntry> concreteEntries,
		Map<TagKey<Item>, Integer> tagEntries, ComputerExecutionBudget budget) {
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

		// Concrete requests are fixed. Only stock assigned to a tag may be reassigned.
		Map<TagKey<Item>, List<Item>> options = new HashMap<>();
		Map<Item, Map<TagKey<Item>, Integer>> assigned = new HashMap<>();
		for (var demand : tagEntries.entrySet()) {
			budget.check();
			TagKey<Item> tag = demand.getKey();
			List<Item> candidates = new ArrayList<>();
			for (var entry : available.entrySet()) {
				if ((entry.getValue() > 0 || assigned.containsKey(entry.getKey()))
					&& entry.getKey().getDefaultInstance().is(tag))
					candidates.add(entry.getKey());
			}
			candidates.sort(Comparator.<Item>comparingInt(available::get).reversed()
				.thenComparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));
			options.put(tag, candidates);
			int needed = demand.getValue();
			// Keep a single linear pass for the common case, including large, broad tags.
			for (Item item : candidates) {
				int take = Math.min(needed, available.get(item));
				if (take == 0)
					break;
				available.put(item, available.get(item) - take);
				assigned.computeIfAbsent(item, ignored -> new LinkedHashMap<>()).put(tag, take);
				counts.merge(item, take, Integer::sum);
				needed -= take;
			}
			while (needed > 0) {
				int taken = reassignTag(tag, needed, options, assigned, available, counts, budget);
				if (taken == 0)
					return null;
				needed -= taken;
			}
		}

		List<BigItemStack> items = new ArrayList<>(counts.size());
		counts.forEach((item, amount) -> items.add(new BigItemStack(item.getDefaultInstance(), amount)));
		return items;
	}

	/** Find an augmenting path through earlier tag allocations, transferring whole quantities at once. */
	private static int reassignTag(TagKey<Item> tag, int needed, Map<TagKey<Item>, List<Item>> options,
		Map<Item, Map<TagKey<Item>, Integer>> assigned, Map<Item, Integer> available, Map<Item, Integer> counts,
		ComputerExecutionBudget budget) {
		record Path(TagKey<Item> tag, Path parent, Item via, int capacity) {}
		ArrayDeque<Path> queue = new ArrayDeque<>();
		Set<TagKey<Item>> visited = new HashSet<>();
		visited.add(tag);
		queue.add(new Path(tag, null, null, needed));
		while (!queue.isEmpty()) {
			budget.check();
			Path path = queue.removeFirst();
			for (Item item : options.get(path.tag())) {
				int free = available.get(item);
				if (free > 0) {
					int amount = Math.min(path.capacity(), free);
					available.put(item, free - amount);
					counts.merge(item, amount, Integer::sum);
					assigned.computeIfAbsent(item, ignored -> new LinkedHashMap<>()).merge(path.tag(), amount, Integer::sum);
					// Only the free item changes the order totals. The others change owners.
					for (Path step = path; step.parent() != null; step = step.parent()) {
						Map<TagKey<Item>, Integer> owners = assigned.get(step.via());
						owners.compute(step.tag(), (key, value) -> value == amount ? null : value - amount);
						owners.merge(step.parent().tag(), amount, Integer::sum);
					}
					return amount;
				}
				for (var owner : assigned.get(item).entrySet()) {
					if (visited.add(owner.getKey()))
						queue.addLast(new Path(owner.getKey(), path, item, Math.min(path.capacity(), owner.getValue())));
				}
			}
		}
		return 0;
	}

	CompoundTag save(boolean executionHost) {
		CompoundTag tag = new CompoundTag();
		for (int slot = 0; slot < networks.length; slot++)
			if (networks[slot] != null)
				tag.putUUID("Network" + (slot + 1), networks[slot]);
		if (executionHost && operator != null)
			tag.putUUID("Operator", operator);
		return tag;
	}

	void load(CompoundTag tag, IntPredicate hasName) {
		for (int slot = 0; slot < networks.length; slot++) {
			String key = "Network" + (slot + 1);
			networks[slot] = hasName.test(slot) && tag.hasUUID(key) ? tag.getUUID(key) : null;
		}
		operator = tag.hasUUID("Operator") ? tag.getUUID("Operator") : null;
	}
}
