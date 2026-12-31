package com.nobodiiiii.createbiotech.foundation.logistics;

import java.util.UUID;

import com.google.common.collect.Multimap;
import com.nobodiiiii.createbiotech.compat.factorylogistics.FactoryLogisticsDispatch;
import com.simibubi.create.content.logistics.packager.PackagerBlockEntity;
import com.simibubi.create.content.logistics.packager.PackagingRequest;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType;
import com.simibubi.create.content.logistics.packagerLink.LogisticsManager;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.world.item.ItemStack;
import net.neoforged.fml.ModList;

/** One prepared order. Check every network before committing any of its ingredients. */
public interface PackageDispatch {
	static PackageDispatch prepare(UUID network, PackageOrderWithCrafts order, String address) {
		if (ModList.get().isLoaded("create_factory_logistics"))
			return FactoryLogisticsDispatch.prepare(network, order, address);
		return new CreateDispatch(LogisticsManager.findPackagersForRequest(network, order, null, address));
	}

	/** The unfulfilled amount changes as the packagers consume the requests. */
	int remaining();

	int remaining(ItemStack item);

	boolean isBusy(RequestType type);

	void send();
}

record CreateDispatch(Multimap<PackagerBlockEntity, PackagingRequest> requests) implements PackageDispatch {
	@Override
	public int remaining() {
		return requests.values().stream().mapToInt(PackagingRequest::getCount).sum();
	}

	@Override
	public int remaining(ItemStack item) {
		return requests.values().stream()
			.filter(request -> ItemStack.isSameItemSameComponents(request.item(), item))
			.mapToInt(PackagingRequest::getCount).sum();
	}

	@Override
	public boolean isBusy(RequestType type) {
		return requests.keySet().stream().anyMatch(packager -> packager.isTooBusyFor(type));
	}

	@Override
	public void send() {
		LogisticsManager.performPackageRequests(requests);
	}
}
