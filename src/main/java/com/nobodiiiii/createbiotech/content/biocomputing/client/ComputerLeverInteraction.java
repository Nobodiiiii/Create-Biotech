package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlock;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockEntity;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLeverPacket;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec2;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.event.level.LevelEvent;

/** Create's hold-to-adjust interaction with a single compact row below the crosshair. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID, value = Dist.CLIENT)
public final class ComputerLeverInteraction extends ValueSettingsScreen {
	private static final int HOLD_TICKS = 5;
	private static final int TRACK_WIDTH = 72;
	private static final int TRAVEL = 51;
	private static final int STEPS = 20;
	private static final ValueSettingsBoard BOARD = new ValueSettingsBoard(
		Component.translatable("create_biotech.biocomputing.scratch.run"), STEPS, STEPS / 4,
		List.of(CommonComponents.EMPTY), new ValueSettingsFormatter(v -> Component.literal(v.value() * 100 / STEPS + "%")));

	@Nullable
	private static ComputerLeverInteraction pending;
	private final ComputerBlockEntity computer;
	private final Direction facing;
	private int ticksHeld;
	private int value;
	private boolean ready;
	private boolean submitted;
	private boolean soundPlayed;

	private ComputerLeverInteraction(ComputerBlockEntity computer) {
		super(computer.getBlockPos(), BOARD, new ValueSettings(0, 0), ignored -> {}, 0);
		this.computer = computer;
		facing = computer.getBlockState().getValue(ComputerBlock.FACING);
	}

	public static void begin(ComputerBlockEntity computer) {
		Minecraft mc = Minecraft.getInstance();
		if (pending == null && mc.screen == null && mc.options.keyUse.isDown() && !computer.clientRunning())
			pending = new ComputerLeverInteraction(computer);
	}

	static float position(ComputerBlockEntity computer, float partialTick) {
		if (Minecraft.getInstance().screen instanceof ComputerLeverInteraction lever && lever.computer == computer)
			return lever.value / (float) STEPS;
		return computer.leverPosition(partialTick);
	}

	@SubscribeEvent
	public static void onInput(InputEvent.InteractionKeyMappingTriggered event) {
		if (pending != null && (event.isUseItem() || event.isAttack())) {
			event.setSwingHand(false);
			event.setCanceled(true);
		}
	}

	@SubscribeEvent
	public static void onClientTick(ClientTickEvent.Post event) {
		ComputerLeverInteraction lever = pending;
		if (lever == null)
			return;
		Minecraft mc = Minecraft.getInstance();
		if (mc.screen != null || !mc.mouseHandler.isMouseGrabbed() || !mc.options.keyUse.isDown() || !lever.valid(mc)
			|| !(mc.hitResult instanceof BlockHitResult hit)
			|| !hit.getBlockPos().equals(lever.computer.getBlockPos().above())
			|| !ComputerBlock.hitsLeverBase(lever.facing, hit)) {
			pending = null;
			lever.finish(mc);
			return;
		}
		if (lever.ticksHeld++ < HOLD_TICKS)
			return;
		pending = null;
		mc.player.swinging = false;
		mc.setScreen(lever);
	}

	@SubscribeEvent
	public static void onUnload(LevelEvent.Unload event) {
		if (pending != null && event.getLevel() == pending.computer.getLevel())
			pending = null;
	}

	private boolean valid(Minecraft mc) {
		return mc.level != null && mc.level == computer.getLevel() && mc.player != null
			&& mc.player.isAlive() && !mc.player.isSpectator() && mc.getOverlay() == null && mc.isWindowActive()
			&& !computer.isRemoved() && !computer.clientRunning()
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
		ready = true;
		soundPlayed = false;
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

		ValueSettings selected = ready ? getClosestCoordinate(mouseX, mouseY) : new ValueSettings(0, 0);
		if (value != selected.value() && !soundPlayed) {
			float pitch = Mth.lerp(selected.value() / (float) STEPS, 1.15f, 1.5f);
			minecraft.getSoundManager().play(SimpleSoundInstance.forUI(AllSoundEvents.SCROLL_VALUE.getMainEvent(), pitch, .25f));
			soundPlayed = true;
		}
		value = selected.value();
		Component text = BOARD.formatter().format(selected);
		int cursorWidth = font.width(text) / 2 * 2 + 3;
		int x = (int) getCoordinateOfValue(0, value).x - cursorWidth / 2;
		int y = top + 1;
		AllGuiTextures.VALUE_SETTINGS_CURSOR_LEFT.render(graphics, x - 3, y);
		UIRenderHelper.drawCropped(graphics, x, y, cursorWidth, 14, 0, AllGuiTextures.VALUE_SETTINGS_CURSOR);
		AllGuiTextures.VALUE_SETTINGS_CURSOR_RIGHT.render(graphics, x + cursorWidth, y);
		graphics.drawString(font, text, x + 2, y + 3, 0x442000, false);
	}

	@Override
	protected void saveAndClose(double mouseX, double mouseY) {
		// The native screen handles mouse and key releases. Only a full pull starts the saved script.
		value = getClosestCoordinate((int) mouseX, (int) mouseY).value();
		submitted = valid(minecraft) && value == STEPS;
		onClose();
	}

	@Override
	public void removed() {
		super.removed();
		finish(minecraft);
	}

	private void finish(Minecraft mc) {
		computer.releaseLever(value / (float) STEPS, submitted);
		if (mc.level == computer.getLevel() && !computer.isRemoved() && mc.getConnection() != null)
			CBPackets.sendToServer(new ComputerLeverPacket(computer.getBlockPos(), submitted));
	}
}
