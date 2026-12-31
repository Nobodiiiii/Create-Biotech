package com.nobodiiiii.createbiotech.compat.factorylogistics;

import java.util.UUID;

import com.google.common.collect.Multimap;
import com.nobodiiiii.createbiotech.foundation.logistics.PackageDispatch;
import com.simibubi.create.content.logistics.packagerLink.LogisticallyLinkedBehaviour.RequestType;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.world.item.ItemStack;

import ru.zznty.create_factory_abstractions.api.generic.stack.GenericStack;
import ru.zznty.create_factory_abstractions.generic.support.GenericLogisticsManager;
import ru.zznty.create_factory_abstractions.generic.support.GenericOrder;
import ru.zznty.create_factory_abstractions.generic.support.GenericPackageTarget;
import ru.zznty.create_factory_abstractions.generic.support.GenericRequest;

/** Loaded only with Factory Logistics, which replaces the native non-empty request path. */
public record FactoryLogisticsDispatch(Multimap<GenericPackageTarget, GenericRequest> requests)
	implements PackageDispatch {

	public static PackageDispatch prepare(UUID network, PackageOrderWithCrafts order, String address) {
		return new FactoryLogisticsDispatch(GenericLogisticsManager.findPackagersForRequest(
			network, GenericOrder.of(order), null, address));
	}

	@Override
	public int remaining() {
		return requests.values().stream().mapToInt(GenericRequest::getCount).sum();
	}

	@Override
	public int remaining(ItemStack item) {
		GenericStack stack = GenericStack.wrap(item);
		return requests.values().stream().filter(request -> request.stack().canStack(stack))
			.mapToInt(GenericRequest::getCount).sum();
	}

	@Override
	public boolean isBusy(RequestType type) {
		return requests.keySet().stream().anyMatch(target -> target.isTooBusyFor(type));
	}

	@Override
	public void send() {
		GenericLogisticsManager.performPackageRequests(requests);
	}
}
