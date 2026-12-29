package com.nobodiiiii.createbiotech.content.prosthetic.client;

import static com.nobodiiiii.createbiotech.content.prosthetic.client.JointProgramScreen.id;
import static com.nobodiiiii.createbiotech.content.prosthetic.client.JointProgramScreen.text;

import java.util.List;
import java.util.Locale;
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
import com.nobodiiiii.createbiotech.content.prosthetic.JointTelemetry;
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
	private final List<Component> tabs = List.of(text("monitor"), text("tab.presets"), text("tab.actual"));

	JointProgramOpenPacket opened;
	private JointProgramOpenPacket latest;
	private long lastVisible = -1, observed, nextRead;
	long tick;
	private Event sample;
	private int signal = -1;
	private ComputerProgram lastProgram;
	private Input lastInput;
	private JointProgram.Output lastOutput;

	JointInspector(JointProgramOpenPacket packet) {
		opened = packet;
		observe(packet);
		sample = switch (packet.link()) {
			case SHOULDER, ELBOW, NECK, HIP, KNEE -> Event.valueOf(packet.link().name());
			default -> Event.ALWAYS;
		};
	}

	void observe(JointProgramOpenPacket packet) {
		latest = packet;
		observed = tick;
	}

	boolean wantsReading() {
		if (lastVisible != tick || tick < nextRead) return false;
		nextRead = tick + 10;
		return true;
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
			default -> SurgicalLimbType.byId(opened.link().name().toLowerCase(Locale.ROOT));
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
		boolean foot = sample == Event.SUPPORT || sample == Event.SLIPPING;
		boolean fallen = sample == Event.FALLEN;
		boolean tired = sample == Event.EXHAUSTED;
		var simulated = new JointTelemetry(pitch, 0, 0, moving ? 90 : 0, 0, 0,
			sample == Event.OVERLOADED ? 1.3 : 0.35, 75, foot, foot ? 110 : 0,
			sample == Event.SLIPPING ? 0.6 : 0, fallen ? 85 : sample == Event.TILTED ? 25 : 0, 0,
			moving ? 2 : 0, 0, foot ? 0.1 : 0, fallen);
		return new Input(type, type != null, moving, sample != Event.AIRBORNE,
			sample == Event.TARGET || phase != Phase.NONE, sample == Event.HURT, phase, redstone, tick,
			pitch, type == SurgicalLimbType.NECK ? 35 : 0, type == SurgicalLimbType.SHOULDER ? 10 : 0,
			simulated, tired ? 0 : sample == Event.LOW_ENERGY ? 10 : 100,
			sample == Event.BROKEN ? 100 : sample == Event.DAMAGED ? 80 : 0, 0.35, tired);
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
		if (page == 2) {
			lastVisible = tick;
			instruments(g, area, x, y, tooltip);
			return;
		}
		if (page == 1) {
			center(g, text("insert_preset"), cx, top + 2, ACCENT);
			for (int i = 0; i < PRESETS.length; i++) {
				ScreenRectangle box = preset(area, i);
				boolean hover = box.containsPoint(x, y);
				g.fill(box.left(), box.top(), box.right(), box.bottom(), hover ? ACCENT : 0xff507395);
				g.fill(box.left() + 1, box.top() + 1, box.right() - 1, box.bottom() - 1, hover ? 0xff386257 : 0xff23364a);
				AllIcons.I_ADD.render(g, box.left() + 2, box.top() + 1);
				String key = id("preset", PRESETS[i]);
				center(g, text(key), box.left() + box.width() / 2 + 7, box.top() + 5, INK);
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
		Component target = lastOutput.mode() == JointProgram.Mode.VELOCITY
			? text("rates", Math.round(lastOutput.pitchRate()), Math.round(lastOutput.yawRate()), Math.round(lastOutput.rollRate()))
			: text("angles", Math.round(lastOutput.pitch()), Math.round(lastOutput.yaw()), Math.round(lastOutput.roll()));
		center(g, text(id("mode", lastOutput.mode())).copy().append("  ·  ").append(target), cx, top + 43, INK);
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

	/** Readouts come from the server. Previewing a draft never spends energy or changes this snapshot. */
	private void instruments(GuiGraphics g, ScreenRectangle box, int x, int y, Consumer<Component> tooltip) {
		int left = box.left() + 6, top = box.top() + 3, mid = box.left() + box.width() / 2;
		if (tick - observed > 40 || latest.result() == JointProgramOpenPacket.Result.OUT_OF_RANGE) {
			center(g, text("result.unavailable"), mid, top + 29, 0xffffa09c);
			return;
		}
		var status = latest.status();
		var t = status.physical();
		String warning = status.wear() >= 100 ? "broken" : status.exhausted() ? "exhausted" :
			t.fallen() ? "fallen" : t.load() > 1 ? "overloaded" : status.energy() < 20 ? "low_energy" : "";
		var title = text(id("link", latest.link())).copy().append("  ·  ").append(text(id("mode", status.mode())));
		if (!warning.isEmpty()) title.append("  ·  ").append(text("input." + warning));
		center(g, title, mid, top, warning.isEmpty() ? INK : 0xffffae7d);
		int width = box.width() / 2 - 10;
		meter(g, left, top + 12, width, "energy", status.energy(), status.energy() < 20 ? 0xffee9456 : 0xff74d8ad);
		meter(g, mid + 4, top + 12, width, "wear", status.wear(), status.wear() >= 70 ? 0xffec7463 : 0xffddb568);
		if (y >= top + 11 && y < top + 22 && box.containsPoint(x, y)) tooltip.accept(text("maintenance"));
		line(g, left, top + 25, width, text("live.angles", Math.round(t.pitch()), Math.round(t.yaw()), Math.round(t.roll())));
		line(g, left, top + 37, width, text("live.rates", Math.round(t.pitchRate()), Math.round(t.yawRate()), Math.round(t.rollRate())));
		line(g, left, top + 49, width, text("live.drive", Math.round(t.load() * 100), Math.round(status.effort() * 100)));
		line(g, left, top + 61, width, text("live.force", Math.round(t.force()), Math.round(t.pressure())));
		line(g, mid + 4, top + 25, width, text("live.slip", text(t.grounded() ? "live.contact" : "live.free"), decimal(t.slip())));
		line(g, mid + 4, top + 37, width, text("live.tilt", Math.round(t.tiltPitch()), Math.round(t.tiltRoll())));
		line(g, mid + 4, top + 49, width, text("live.offset", decimal(t.centerX()), decimal(t.centerZ())));
		line(g, mid + 4, top + 61, width, text("live.speed", decimal(t.speed()), latest.input(), latest.output()));
	}

	private static String decimal(double value) {
		return String.format(Locale.ROOT, "%.2f", value);
	}

	private static void line(GuiGraphics g, int x, int y, int width, Component message) {
		var font = Minecraft.getInstance().font;
		g.drawString(font, font.plainSubstrByWidth(message.getString(), width), x, y, 0xffc5deed, false);
	}

	private static void meter(GuiGraphics g, int x, int y, int width, String key, double percent, int color) {
		var font = Minecraft.getInstance().font;
		Component label = text("live." + key, Math.round(percent));
		g.drawString(font, label, x, y, color, false);
		int start = x + font.width(label) + 5, end = x + width;
		if (start >= end) return;
		g.fill(start, y + 2, end, y + 7, 0xff27313e);
		g.fill(start, y + 2, start + (int)Math.round((end - start) * percent / 100), y + 7, color);
	}

	private static ScreenRectangle arrow(ScreenRectangle area, int direction) {
		return new ScreenRectangle(direction < 0 ? area.left() + 4 : area.right() - 22, area.top() + 1, 18, 18);
	}

	private static ScreenRectangle preset(ScreenRectangle area, int index) {
		int width = Math.min(146, (area.width() - 12) / 3);
		int x = area.left() + (area.width() - width * 3) / 2;
		return new ScreenRectangle(x + (index % 3) * width, area.top() + 14 + (index / 3) * 20, width - 3, 18);
	}

	@Override
	public void click(ScreenRectangle area, int page, int x, int y, int button, Consumer<ComputerProgram> insert) {
		if (page == 2) return;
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
