package com.nobodiiiii.createbiotech.content.prosthetic.client;

import static com.nobodiiiii.createbiotech.content.prosthetic.client.JointProgramScreen.id;
import static com.nobodiiiii.createbiotech.content.prosthetic.client.JointProgramScreen.text;

import java.util.List;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram;
import com.nobodiiiii.createbiotech.content.biocomputing.JointPrograms;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchEditorScreen;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Input;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Phase;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.network.chat.Component;

/** Simulations use the actual joint evaluator on synthetic inputs, without touching a world or block entity. */
final class JointInspector implements ScratchEditorScreen.Inspector {
	private static final int INK = 0xfff2ecdf, ACCENT = 0xffa8e3cb;
	private static final Event[] EVENTS = Event.values();
	private static final int[] DIRECTIONS = {-1, 1};
	private static final JointPreset[] PRESETS = JointPreset.values();
	private final List<Component> tabs = List.of(text("monitor"), text("tab.presets"));

	JointProgramOpenPacket opened;
	long tick;
	private Event sample;
	private int signal = -1;
	private ComputerProgram lastProgram;
	private Input lastInput;
	private JointProgram.Output lastOutput;

	JointInspector(JointProgramOpenPacket packet) {
		opened = packet;
		sample = switch (packet.link()) {
			case SHOULDER, ELBOW, NECK, HIP, KNEE -> Event.valueOf(packet.link().name());
			default -> Event.ALWAYS;
		};
	}

	@Override public List<Component> tabs() { return tabs; }
	@Override public Component help() { return text("help"); }

	private static void center(GuiGraphics graphics, Component text, int x, int y, int color) {
		var font = Minecraft.getInstance().font;
		graphics.drawString(font, text, x - font.width(text) / 2, y, color, false);
	}

	private Input preview() {
		SurgicalLimbType type = switch (sample) {
			case HIP -> SurgicalLimbType.HIP;
			case KNEE -> SurgicalLimbType.KNEE;
			case NECK -> SurgicalLimbType.NECK;
			case ELBOW -> SurgicalLimbType.ELBOW;
			case SHOULDER, DRIVE -> SurgicalLimbType.SHOULDER;
			case ATTACK, STRIKE, WINDUP, RECOVERY -> opened.link() == JointProgramOpenPacket.LinkState.ELBOW
				? SurgicalLimbType.ELBOW : SurgicalLimbType.SHOULDER;
			default -> SurgicalLimbType.byId(opened.link().name().toLowerCase(java.util.Locale.ROOT));
		};
		Phase phase = switch (sample) {
			case ATTACK, STRIKE -> Phase.STRIKE;
			case WINDUP -> Phase.WINDUP;
			case RECOVERY -> Phase.RECOVERY;
			default -> Phase.NONE;
		};
		int redstone = signal < 0 ? opened.input() : signal;
		if (sample == Event.POWERED && redstone == 0) redstone = 15;
		if (sample == Event.UNPOWERED) redstone = 0;
		boolean moving = sample == Event.MOVING || sample == Event.HIP || sample == Event.KNEE;
		double pitch = switch (phase) {
			case WINDUP -> -45;
			case STRIKE -> 65;
			case RECOVERY -> 20;
			default -> type != null ? 25 * Math.sin(tick * Math.TAU / 40) : 0;
		};
		return new Input(type, type != null, moving, sample != Event.AIRBORNE,
			sample == Event.TARGET || phase != Phase.NONE, sample == Event.HURT, phase, redstone, tick,
			pitch, type == SurgicalLimbType.NECK ? 35 : 0, type == SurgicalLimbType.SHOULDER ? 10 : 0);
	}

	private static ScreenRectangle bar(ScreenRectangle area) {
		return new ScreenRectangle(area.left() + (area.width() - 240) / 2, area.bottom() - 11, 240, 8);
	}

	private void setSignal(int value) {
		signal = value;
		if (sample == Event.POWERED || sample == Event.UNPOWERED)
			sample = (value < 0 ? opened.input() : value) == 0 ? Event.UNPOWERED : Event.POWERED;
	}

	@Override
	public void render(GuiGraphics g, ScreenRectangle area, int page, int x, int y, ComputerProgram program,
		Consumer<Component> tooltip) {
		int cx = area.left() + area.width() / 2, top = area.top();
		if (page == 1) {
			center(g, text("insert_preset"), cx, top + 5, ACCENT);
			for (int i = 0; i < PRESETS.length; i++) {
				ScreenRectangle box = preset(area, i);
				boolean hover = box.containsPoint(x, y);
				g.fill(box.left(), box.top(), box.right(), box.bottom(), hover ? ACCENT : 0xff507395);
				g.fill(box.left() + 1, box.top() + 1, box.right() - 1, box.bottom() - 1, hover ? 0xff386257 : 0xff23364a);
				AllIcons.I_ADD.render(g, box.left() + 2, box.top() + 3);
				String key = id("preset", PRESETS[i]);
				center(g, text(key), box.left() + box.width() / 2 + 7, box.top() + 7, INK);
				if (hover) tooltip.accept(text(key + ".hint"));
			}
			return;
		}
		Input input = preview();
		if (program != lastProgram || !input.equals(lastInput)) {
			lastInput = input;
			lastProgram = program;
			lastOutput = JointPrograms.evaluate(program, input);
		}
		for (int direction : DIRECTIONS) {
			ScreenRectangle arrow = arrow(area, direction);
			boolean hover = arrow.containsPoint(x, y);
			(hover ? AllGuiTextures.BUTTON_HOVER : AllGuiTextures.BUTTON).render(g, arrow.left(), arrow.top());
			(direction < 0 ? AllIcons.I_CONFIG_PREV : AllIcons.I_CONFIG_NEXT).render(g, arrow.left() + 1, arrow.top() + 1);
			if (hover) tooltip.accept(text(direction < 0 ? "prev" : "next"));
		}
		center(g, text("preview", text(id("event", sample))), cx, top + 5, INK);
		center(g, text("preview_native", Math.round(input.nativePitch()), Math.round(input.nativeYaw()),
			Math.round(input.nativeRoll())), cx, top + 19, 0xffbad0e1);
		center(g, text("output", Math.round(lastOutput.blend() * 100), Math.round(lastOutput.power() * 100),
			input.redstone(), lastOutput.signal()), cx, top + 31, ACCENT);
		center(g, text("angles", Math.round(lastOutput.pitch()), Math.round(lastOutput.yaw()),
			Math.round(lastOutput.roll())), cx, top + 43, INK);
		center(g, text(id("link", opened.link())).copy().append("  ·  ").append(text("signals", opened.input(), opened.output())),
			cx, top + 55, 0xffbab4aa);
		ScreenRectangle bar = bar(area);
		boolean over = bar.containsPoint(x, y);
		for (int level = 0; level < 16; level++) {
			int start = bar.left() + level * 15;
			int color = level == input.redstone() ? 0xfff6ce86 : level < input.redstone() ? 0xffcc6657 : 0xff423d3a;
			if (over && x >= start && x < start + 15) color = INK;
			g.fill(start, bar.top() + 1, start + 13, bar.bottom() - 2, color);
		}
		if (over) tooltip.accept(text("simulation_input"));
	}

	private static ScreenRectangle arrow(ScreenRectangle area, int direction) {
		return new ScreenRectangle(direction < 0 ? area.left() + 4 : area.right() - 22, area.top() + 1, 18, 18);
	}

	private static ScreenRectangle preset(ScreenRectangle area, int index) {
		int width = Math.min(146, (area.width() - 12) / 3);
		int x = area.left() + (area.width() - width * 3) / 2;
		return new ScreenRectangle(x + (index % 3) * width, area.top() + 18 + (index / 3) * 27, width - 3, 23);
	}

	@Override
	public void click(ScreenRectangle area, int page, int x, int y, int button, Consumer<ComputerProgram> insert) {
		if (page == 1) {
			for (int i = 0; i < PRESETS.length; i++) {
				if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !preset(area, i).containsPoint(x, y)) continue;
				JointPreset preset = PRESETS[i];
				sample = preset.rules.getFirst().event();
				insert.accept(JointPrograms.migrate(new JointProgram(preset.rules), ComputerCatalog.client()));
				break;
			}
		} else if (button == GLFW.GLFW_MOUSE_BUTTON_RIGHT && bar(area).containsPoint(x, y)) {
			setSignal(-1);
		} else if (button == GLFW.GLFW_MOUSE_BUTTON_LEFT) {
			if (arrow(area, -1).containsPoint(x, y)) scroll(page, 1);
			if (arrow(area, 1).containsPoint(x, y)) scroll(page, -1);
		}
	}

	@Override
	public void scroll(int page, int direction) {
		if (page == 0) sample = EVENTS[Math.floorMod(sample.ordinal() - direction, EVENTS.length)];
	}

	@Override
	@Nullable
	public DoubleConsumer startDrag(ScreenRectangle area, int page, int x, int y) {
		ScreenRectangle bar = bar(area);
		if (page != 0 || !bar.containsPoint(x, y)) return null;
		DoubleConsumer move = px -> setSignal(Math.clamp((int)(px - bar.left()) / 15, 0, 15));
		move.accept(x);
		return move;
	}
}
