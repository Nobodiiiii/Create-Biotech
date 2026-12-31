package com.nobodiiiii.createbiotech.compat.factorylogistics;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBItems;
import com.simibubi.create.content.logistics.box.PackageItem;
import com.simibubi.create.content.logistics.packager.IdentifiedInventory;
import com.simibubi.create.content.logistics.packager.PackagerItemHandler;
import com.simibubi.create.content.logistics.stockTicker.PackageOrderWithCrafts;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

import ru.zznty.create_factory_abstractions.api.generic.AbstractionsCapabilities;
import ru.zznty.create_factory_abstractions.api.generic.capability.PackageBuilder;
import ru.zznty.create_factory_abstractions.api.generic.capability.PackagerAttachedHandler;
import ru.zznty.create_factory_abstractions.api.generic.key.GenericKeyRegistration;
import ru.zznty.create_factory_abstractions.api.generic.stack.GenericStack;
import ru.zznty.create_factory_abstractions.generic.impl.BuiltInPackageBuilder;
import ru.zznty.create_factory_abstractions.generic.impl.BuiltInPackagerAttachedHandler;
import ru.zznty.create_factory_abstractions.generic.key.item.ItemKey;

/** Generic orders bypass ShulkerPackagerBlockEntity.attemptToSend. Let CFL own the order metadata. */
public record ShulkerPackagerHandler(BuiltInPackagerAttachedHandler delegate) implements PackagerAttachedHandler {
	public static void register(RegisterCapabilitiesEvent event) {
		event.registerBlockEntity(AbstractionsCapabilities.PACKAGER_ATTACHED, CBBlockEntityTypes.SHULKER_PACKAGER.get(),
			(be, context) -> new ShulkerPackagerHandler(new BuiltInPackagerAttachedHandler(be)));
	}

	@Override
	public int slotCount() {
		return delegate.packagerBE().targetInventory.getInventory() instanceof PackagerItemHandler
			? 0 : delegate.slotCount();
	}

	@Override
	public GenericStack extract(int slot, int amount, boolean simulate) {
		return delegate.extract(slot, amount, simulate);
	}

	@Override
	public boolean unwrap(Level level, BlockPos pos, BlockState state, Direction side,
		@Nullable PackageOrderWithCrafts order, ItemStack box, boolean simulate) {
		return delegate.unwrap(level, pos, state, side, order, box, simulate);
	}

	@Override
	public GenericKeyRegistration supportedKey() {
		return delegate.supportedKey();
	}

	@Override
	public Block supportedGauge() {
		return delegate.supportedGauge();
	}

	@Override
	@Nullable
	public IdentifiedInventory identifiedInventory() {
		return delegate.identifiedInventory();
	}

	@Override
	public PackageBuilder newPackage() {
		return new ShulkerBuilder();
	}

	private static final class ShulkerBuilder extends BuiltInPackageBuilder {
		private ItemStack existingBox = ItemStack.EMPTY;

		@Override
		public int add(GenericStack stack) {
			if (!existingBox.isEmpty())
				return -1;
			// Pass through a prepacked box (including its components) as one bulky item.
			if (stack.key() instanceof ItemKey item && PackageItem.isPackage(item.stack())) {
				if (!super.content().isEmpty())
					return -1;
				existingBox = item.stack().copyWithCount(1);
				return stack.amount() - 1;
			}
			return super.add(stack);
		}

		@Override
		public boolean isFull() {
			return !existingBox.isEmpty() || super.isFull();
		}

		@Override
		public List<GenericStack> content() {
			return existingBox.isEmpty() ? super.content() : List.of(GenericStack.wrap(existingBox));
		}

		@Override
		public ItemStack build() {
			return existingBox.isEmpty() ? super.build().transmuteCopy(CBItems.SHULKER_PACKAGE.get()) : existingBox;
		}
	}
}
