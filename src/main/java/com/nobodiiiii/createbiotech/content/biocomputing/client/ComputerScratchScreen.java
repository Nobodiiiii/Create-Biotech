package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;
import java.util.Optional;
import java.util.function.Consumer;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramMenu;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Computer menu transport, machine preview and JEI inventory integration. */
public final class ComputerScratchScreen extends ScratchEditorScreen {
	public ComputerScratchScreen(ComputerProgramMenu menu, Inventory inventory, Component title) {
		super(menu, inventory, title, ComputerCatalog.client(), previewStack(menu.programState()), null);
	}

	@Override
	protected void send(Action action, long revision, long catalogRevision, Optional<ComputerProgram> program) {
		CBPackets.sendToServer(new ComputerProgramPacket(menu.containerId, action, revision, catalogRevision, program));
	}

	public record ItemDropTarget(Rect2i area, Consumer<ItemStack> accept) {}

	public List<ItemDropTarget> itemDropTargets() {
		return itemDropTargets(ItemDropTarget::new);
	}

	private static ItemStack previewStack(ProgramState programs) {
		if (programs.index() < 0 || programs.index() >= programs.units().size())
			return CBItems.COMPUTER.get().getDefaultInstance();
		var unit = programs.units().get(programs.index());
		if (unit.creative())
			return CBItems.CREATIVE_COMPUTER.get().getDefaultInstance();
		ResourceLocation profession = ResourceLocation.tryParse(unit.profession());
		return ComputerBlockEntity.createItemWithProfession(BuiltInRegistries.VILLAGER_PROFESSION.get(profession));
	}
}
