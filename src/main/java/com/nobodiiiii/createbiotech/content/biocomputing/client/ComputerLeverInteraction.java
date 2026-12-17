package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlock;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLeverPacket;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLeverPacket.Action;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.AllSoundEvents;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBehaviour.ValueSettings;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsBoard;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsFormatter;
import com.simibubi.create.foundation.blockEntity.behaviour.ValueSettingsScreen;
import com.simibubi.create.foundation.gui.AllGuiTextures;

import net.createmod.catnip.gui.UIRenderHelper;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.resources.sounds.SimpleSoundInstance;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec2;

/** A single unlabelled Create slider below the crosshair. */
public final class ComputerLeverInteraction extends ValueSettingsScreen {
	private static final int TRACK_WIDTH = 72;
	private static final int TRAVEL = 51;
	private static final int CURSOR_MIDDLE_WIDTH = 8;
	private static final double END_TOLERANCE = .015;
	private static final int STEPS = 20;
	private static final ValueSettingsBoard BOARD = new ValueSettingsBoard(CommonComponents.EMPTY, STEPS, STEPS / 4,
		List.of(CommonComponents.EMPTY), new ValueSettingsFormatter(ignored -> Component.empty()));

	private final ComputerBlockEntity computer;
	private final Direction facing;
	private final boolean stopping;
	private int value;
	private boolean atEndLastTick;
	private Action action = Action.CANCEL;
	private boolean soundPlayed;

	private ComputerLeverInteraction(ComputerBlockEntity computer, int start) {
		super(computer.getBlockPos(), BOARD, new ValueSettings(0, start), ignored -> {}, 0);
		this.computer = computer;
		facing = computer.getBlockState().getValue(ComputerBlock.FACING);
		stopping = start == STEPS;
		value = start;
	}

	public static void begin(ComputerBlockEntity computer) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen == null && mc.mouseHandler.isMouseGrabbed() && mc.options.keyUse.isDown())
			mc.setScreen(new ComputerLeverInteraction(computer, computer.clientRunning() ? STEPS : 0));
	}

	public static float partialTick() {
		return Minecraft.getInstance().getTimer().getGameTimeDeltaPartialTick(false);
	}

	static float position(ComputerBlockEntity computer, float partialTick) {
		if (Minecraft.getInstance().screen instanceof ComputerLeverInteraction lever && lever.computer == computer)
			return lever.value / (float) STEPS;
		return computer.leverPosition(partialTick);
	}

	private boolean valid(Minecraft mc) {
		return mc.level != null && mc.level == computer.getLevel() && mc.player != null
			&& mc.player.isAlive() && !mc.player.isSpectator() && mc.getOverlay() == null && mc.isWindowActive()
			&& !computer.isRemoved() && computer.clientRunning() == stopping
			&& computer.getBlockState().getValue(ComputerBlock.FACING) == facing
			&& mc.player.canInteractWithBlock(computer.getBlockPos().above(), 0);
	}

	@Override
	public void tick() {
		super.tick();
		if (!valid(minecraft)) {
			onClose();
			return;
		}
		atEndLastTick = atEnd(pointerX());
		soundPlayed = false;
	}

	private double pointerX() {
		var window = minecraft.getWindow();
		return minecraft.mouseHandler.xpos() * window.getGuiScaledWidth() / window.getScreenWidth();
	}

	private boolean atEnd(double mouseX) {
		// Test the actual travel, before Create rounds the pointer to the nearest notch.
		double offset = mouseX - getCoordinateOfValue(0, 0).x;
		return stopping ? offset < TRAVEL * END_TOLERANCE : offset > TRAVEL * (1 - END_TOLERANCE);
	}

	@Override
	public Vec2 getCoordinateOfValue(int row, int column) {
		// ValueSettingsScreen positions the pointer here on open and on scroll. Keep it above the track.
		return new Vec2(width / 2 - TRAVEL / 2f + Math.round(column * TRAVEL / (float) STEPS), height / 2);
	}

	@Override
	public void renderBackground(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {}

	@Override
	protected void renderWindow(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
		int left = width / 2 - TRACK_WIDTH / 2;
		int top = height / 2 + 10;
		renderBrassFrame(graphics, left, top, TRACK_WIDTH, 16);
		UIRenderHelper.drawStretched(graphics, left + 3, top + 3, TRACK_WIDTH - 6, 10, 0, AllGuiTextures.VALUE_SETTINGS_BAR_BG);
		UIRenderHelper.drawCropped(graphics, left + 4, top + 4, TRACK_WIDTH - 8, 8, 0, AllGuiTextures.VALUE_SETTINGS_BAR);
		for (int i = 0; i <= STEPS; i += BOARD.milestoneInterval())
			AllGuiTextures.VALUE_SETTINGS_MILESTONE.render(graphics, (int) getCoordinateOfValue(0, i).x - 3, top + 4);

		int next = getClosestCoordinate(mouseX, mouseY).value();
		if (atEnd(pointerX()))
			next = stopping ? 0 : STEPS;
		else
			next = stopping ? Math.max(1, next) : Math.min(STEPS - 1, next);
		if (value != next && !soundPlayed) {
			float pitch = Mth.lerp(next / (float) STEPS, 1.15f, 1.5f);
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(AllSoundEvents.SCROLL_VALUE.getMainEvent(), pitch, .25f));
			soundPlayed = true;
		}
		value = next;
		int x = (int) getCoordinateOfValue(0, value).x - CURSOR_MIDDLE_WIDTH / 2;
		int y = top + 1;
		AllGuiTextures.VALUE_SETTINGS_CURSOR_LEFT.render(graphics, x - 3, y);
		UIRenderHelper.drawCropped(graphics, x, y, CURSOR_MIDDLE_WIDTH, 14, 0, AllGuiTextures.VALUE_SETTINGS_CURSOR);
		AllGuiTextures.VALUE_SETTINGS_CURSOR_RIGHT.render(graphics, x + CURSOR_MIDDLE_WIDTH, y);
	}

	@Override
	protected void saveAndClose(double mouseX, double mouseY) {
		// Like the physics assembler, require the end stop both on the last tick and at release.
		if (valid(minecraft) && atEndLastTick && atEnd(mouseX)) {
			action = stopping ? Action.STOP : Action.START;
			value = stopping ? 0 : STEPS;
		}
		onClose();
	}

	@Override
	public void removed() {
		super.removed();
		computer.releaseLever(value / (float) STEPS, action != Action.CANCEL);
		if (minecraft.level == computer.getLevel() && !computer.isRemoved() && minecraft.getConnection() != null)
			CBPackets.sendToServer(new ComputerLeverPacket(computer.getBlockPos(), action));
	}
}
