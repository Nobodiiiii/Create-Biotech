package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramMenu;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.EditResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramUpdate;
import com.nobodiiiii.createbiotech.content.biocomputing.JointPrograms;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchEditorScreen;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket.Result;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramSavePacket;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.nobodiiiii.createbiotech.registry.CBItems;

import net.createmod.catnip.gui.ScreenOpener;
import net.minecraft.client.Minecraft;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;

/** A local display menu only. The server validates the actual block identity on every save. */
public final class JointProgramScreen extends ScratchEditorScreen {
	private final JointInspector inspector;
	private int remaining;
	private Component error;

	private JointProgramScreen(Inventory inventory, JointInspector inspector) {
		super(ComputerProgramMenu.preview(inventory, state(inspector.opened)), inventory,
			text("title"), catalog(), CBItems.PROSTHETIC_JOINT.get().getDefaultInstance(), inspector);
		this.inspector = inspector;
	}

	static Component text(String key, Object... args) {
		return Component.translatable("gui.create_biotech.joint_program." + key, args);
	}

	static String id(String prefix, Enum<?> value) {
		return prefix + "." + value.name().toLowerCase(Locale.ROOT);
	}

	private static ComputerCatalog catalog() {
		return JointPrograms.catalog(ComputerCatalog.client());
	}

	private static ProgramState state(JointProgramOpenPacket packet) {
		return new ProgramState(packet.revision(), packet.catalogRevision(), packet.program().rebind(catalog()),
			null, LibrarySet.ALL, 1, 0, false, false, List.of(), JointPrograms.CAPACITY);
	}

	public static void open(JointProgramOpenPacket packet) {
		var client = Minecraft.getInstance();
		if (client.player == null || !client.player.level().dimension().location().equals(packet.dimension())) return;
		if (packet.result() == Result.OPEN)
			ScreenOpener.open(new JointProgramScreen(client.player.getInventory(), new JointInspector(packet)));
		else if (client.screen instanceof JointProgramScreen screen)
			screen.acknowledge(packet);
	}

	private void acknowledge(JointProgramOpenPacket packet) {
		var opened = inspector.opened;
		if (!opened.pos().equals(packet.pos()) || !opened.jointId().equals(packet.jointId())
			|| !opened.dimension().equals(packet.dimension()) || !Objects.equals(opened.spaceId(), packet.spaceId())) return;
		// Inspection never replaces the saved canvas, baseline revision or pending edit.
		if (packet.result() == Result.SAMPLE || packet.result() == Result.OUT_OF_RANGE) {
			inspector.observe(packet);
			return;
		}
		if (remaining == 0) return;
		remaining = 0;
		if (packet.result() != Result.UNAVAILABLE) {
			inspector.opened = packet;
			inspector.observe(packet);
		}
		EditResult result = switch (packet.result()) {
			case SAVED -> EditResult.ACCEPTED;
			case CONFLICT -> EditResult.CONFLICT;
			default -> EditResult.REJECTED;
		};
		error = result == EditResult.REJECTED ? text(id("result", packet.result())) : null;
		menu.receivePreview(new ProgramUpdate(menu.containerId, result, state(inspector.opened)));
	}

	@Override
	protected ComputerCatalog currentCatalog() { return catalog(); }

	@Override
	protected int clipboardNodeLimit() { return JointPrograms.MAX_NODES; }

	@Override
	protected boolean allowed(ComputerProgram program) { return JointPrograms.valid(program); }

	@Override
	protected String extraCount(ComputerProgram program) {
		int nodes = JointPrograms.nodeCount(program);
		String count = nodes > JointPrograms.MAX_NODES ? ">" + JointPrograms.MAX_NODES : Integer.toString(nodes);
		return text("nodes", count, JointPrograms.MAX_NODES).getString() + "    ";
	}

	@Override
	protected Component invalidDraft() { return text("result.invalid"); }

	@Override
	protected Component rejection() { return error == null ? invalidDraft() : error; }

	@Override
	protected void send(Action action, long revision, long catalogRevision, Optional<ComputerProgram> program) {
		if (action != Action.SAVE || program.isEmpty()) return;
		if (inspector.isDirty() && !inspector.allowed(inspector.role())) {
			reject("result.role_restricted");
			return;
		}
		if (!JointProgramSavePacket.fits(program.get())) {
			reject("result.too_large");
			return;
		}
		error = null;
		remaining = 120;
		var endpoint = inspector.opened;
		CBPackets.sendToServer(new JointProgramSavePacket(endpoint.dimension(), endpoint.pos(), endpoint.spaceId(),
			endpoint.jointId(), revision, catalogRevision, inspector.role(), program.get()));
	}

	private void reject(String key) {
		error = text(key);
		menu.receivePreview(new ProgramUpdate(menu.containerId, EditResult.REJECTED, menu.programState()));
	}

	@Override
	protected void containerTick() {
		if (inspector.wantsReading() && remaining == 0)
			CBPackets.sendToServer(new JointProgramSavePacket(inspector.opened, null));
		inspector.tick++;
		if (remaining > 0 && --remaining == 0) reject("timeout");
		super.containerTick();
	}
}
