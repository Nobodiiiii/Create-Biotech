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
import com.nobodiiiii.createbiotech.content.prosthetic.JointTelemetry;
import com.nobodiiiii.createbiotech.content.prosthetic.ProstheticRole;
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
	private static final int ROLES = 0, PREVIEW = 1, TEMPLATES = 2, LIVE = 3;
	private static final List<ProstheticRole> OPTIONS = List.of(
		ProstheticRole.ATTACH, ProstheticRole.SHOULDER, ProstheticRole.HIP,
		ProstheticRole.NECK, ProstheticRole.ELBOW, ProstheticRole.KNEE);
	private final List<Component> tabs = List.of(text("tab.limb"), text("monitor"), text("tab.presets"), text("tab.actual"));

	JointProgramOpenPacket opened;
	private JointProgramOpenPacket latest;
	private ProstheticRole role;
	private long revision;
	private int allowedRoles;
	private long lastVisible = -1, observed, lastRead;
	private int readInterval;
	long tick;
	private Event sample;
	private int signal = -1;
	private ComputerProgram lastProgram;
	private Input lastInput;
	private JointProgram.Output lastOutput;

	JointInspector(JointProgramOpenPacket packet) {
		opened = packet;
		observe(packet);
		reload();
	}

	void observe(JointProgramOpenPacket packet) {
		latest = packet;
		observed = tick;
		if (packet.result() != JointProgramOpenPacket.Result.OUT_OF_RANGE)
			allowedRoles = packet.allowedRoles();
	}

	ProstheticRole role() { return role; }
	boolean allowed(ProstheticRole choice) { return (allowedRoles & choice.bit()) != 0; }

	@Override public boolean isDirty() { return role != opened.role(); }
	@Override public long revision() { return revision; }
	@Override public void reload() { select(opened.role()); }

	private void select(ProstheticRole choice) {
		if (role != choice) revision++;
		role = choice;
		sample = role == ProstheticRole.ATTACH || !allowed(role) ? Event.ALWAYS : Event.valueOf(role.name());
	}

	boolean wantsReading() {
		if (lastVisible != tick || tick - lastRead < readInterval) return false;
		lastRead = tick;
		return true;
	}

	@Override public List<Component> tabs() { return tabs; }
	@Override public Component help() { return text("help"); }

	private static void center(GuiGraphics graphics, Component text, int x, int y, int color) {
		var font = Minecraft.getInstance().font;
		graphics.drawString(font, text, x - font.width(text) / 2, y, color, false);
	}

	private Input preview() {
		SurgicalLimbType drive = allowed(role) ? role.type() : null;
		SurgicalLimbType type = switch (sample) {
			case HIP -> SurgicalLimbType.HIP;
			case KNEE -> SurgicalLimbType.KNEE;
			case NECK -> SurgicalLimbType.NECK;
			case ELBOW -> SurgicalLimbType.ELBOW;
			case SHOULDER -> SurgicalLimbType.SHOULDER;
			case DRIVE -> drive == null ? SurgicalLimbType.SHOULDER : drive;
			case ATTACK, STRIKE, WINDUP, RECOVERY -> drive == SurgicalLimbType.ELBOW
				? SurgicalLimbType.ELBOW : SurgicalLimbType.SHOULDER;
			default -> drive;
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
		var simulated = new JointTelemetry(pitch, 0, 0, foot ? 0.65 : 0.35, foot,
			sample == Event.SLIPPING ? 0.6 : 0, fallen ? 85 : sample == Event.TILTED ? 25 : 0, 0, fallen);
		return new Input(type, moving, sample != Event.AIRBORNE,
			sample == Event.TARGET || phase != Phase.NONE, sample == Event.HURT, phase, redstone, tick,
			pitch, type == SurgicalLimbType.NECK ? 35 : 0, type == SurgicalLimbType.SHOULDER ? 10 : 0, simulated);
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
		if (page == ROLES || page == LIVE) {
			lastVisible = tick;
			readInterval = page == LIVE ? 10 : 40;
			if (page == ROLES) roles(g, area, x, y, tooltip);
			else instruments(g, area);
			return;
		}
		if (page == TEMPLATES) {
			center(g, text("insert_preset"), cx, top + 2, ACCENT);
			for (int i = 0; i < PRESETS.length; i++) {
				ScreenRectangle box = cell(area, i);
				boolean hover = box.containsPoint(x, y);
				g.fill(box.left(), box.top(), box.right(), box.bottom(), hover ? ACCENT : 0xff507395);
				g.fill(box.left() + 1, box.top() + 1, box.right() - 1, box.bottom() - 1, hover ? 0xff386257 : 0xff23364a);
				AllIcons.I_ADD.render(g, box.left() + 2, box.top() + 1);
				String key = id("preset", PRESETS[i]);
				center(g, text(key), box.left() + box.width() / 2 + 7, box.top() + 5, INK);
				if (hover) tooltip.accept(text(key + ".hint"));
			}
			center(g, text("native"), cx, top + 60, 0xffbad0e1);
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
		var action = text(id("mode", lastOutput.mode())).copy();
		switch (lastOutput.mode()) {
			case VELOCITY -> action.append("  ·  ").append(text("rates", Math.round(lastOutput.pitchRate()),
				Math.round(lastOutput.yawRate()), Math.round(lastOutput.rollRate())));
			case POSE -> {
				if (lastOutput.blend() != 1)
					action.append("  ·  ").append(text("blend", Math.round(lastOutput.blend() * 100)));
				if (lastOutput.pitch() != 0 || lastOutput.yaw() != 0 || lastOutput.roll() != 0)
					action.append("  ·  ").append(text("offset", Math.round(lastOutput.pitch()),
						Math.round(lastOutput.yaw()), Math.round(lastOutput.roll())));
			}
			case ANGLE -> action.append("  ·  ").append(angles(lastOutput.pitch(), lastOutput.yaw(), lastOutput.roll()));
			case LOCK, RELAX -> {}
		}
		center(g, action, cx, top + 33, ACCENT);
		center(g, text("signals", input.redstone(), lastOutput.signal()), cx, top + 48, INK);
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

	private static Component name(ProstheticRole role) {
		return text(role == ProstheticRole.ATTACH ? "role.attach" : "link." + role.id());
	}

	private void roles(GuiGraphics g, ScreenRectangle area, int x, int y, Consumer<Component> tooltip) {
		int cx = area.left() + area.width() / 2;
		String header = !allowed(role) ? isDirty() ? "role.reselect" : "role.inactive"
			: isDirty() ? "role.draft" : "role.current";
		center(g, text(header, name(role)), cx, area.top() + 2, allowed(role) ? ACCENT : 0xffffae7d);
		for (int i = 0; i < OPTIONS.size(); i++) {
			ProstheticRole option = OPTIONS.get(i);
			ScreenRectangle box = cell(area, i);
			boolean hover = box.containsPoint(x, y), enabled = allowed(option), selected = option == role;
			int frame = !enabled ? 0xff454c55 : selected ? ACCENT : hover ? INK : 0xff507395;
			int fill = !enabled ? 0xff22282f : selected ? 0xff285347 : hover ? 0xff344f67 : 0xff23364a;
			g.fill(box.left(), box.top(), box.right(), box.bottom(), frame);
			g.fill(box.left() + 1, box.top() + 1, box.right() - 1, box.bottom() - 1, fill);
			if (selected && enabled) AllIcons.I_CONFIRM.render(g, box.left() + 1, box.top() + 1);
			center(g, name(option), box.left() + box.width() / 2 + (selected && enabled ? 6 : 0),
				box.top() + 5, enabled ? INK : 0xff9399a2);
			if (hover) tooltip.accept(text(enabled ? "role." + option.id() + ".hint" : "role.locked"));
		}
		String rule = allowedRoles == ProstheticRole.ALL ? "free" : allowed(ProstheticRole.ELBOW) ? "arm"
			: allowed(ProstheticRole.KNEE) ? "leg" : "fixed";
		center(g, text("role.rule." + rule), cx, area.top() + 60, 0xffbad0e1);
	}

	private static Component angles(double pitch, double yaw, double roll) {
		return text("angles", Math.round(pitch), Math.round(yaw), Math.round(roll));
	}

	/** Live readings describe the saved program, independently of the local draft. */
	private void instruments(GuiGraphics g, ScreenRectangle box) {
		int top = box.top() + 7, mid = box.left() + box.width() / 2;
		if (tick - observed > 40 || latest.result() == JointProgramOpenPacket.Result.OUT_OF_RANGE) {
			center(g, text("result.unavailable"), mid, top + 29, 0xffffa09c);
			return;
		}
		var title = text(id("link", latest.link())).copy();
		switch (latest.link()) {
			case STATIONARY, AVAILABLE, RESERVED, SUSPENDED -> {
				center(g, title, mid, top + 10, INK);
				center(g, text("live.waiting"), mid, top + 25, 0xffbad0e1);
				center(g, text("signals", latest.input(), latest.output()), mid, top + 45, ACCENT);
				return;
			}
			default -> {}
		}
		var status = latest.status();
		var t = status.physical();
		title.append("  ·  ").append(text(id("mode", status.mode())));
		if (t.fallen()) title.append("  ·  ").append(text("input.fallen"));
		center(g, title, mid, top, t.fallen() ? 0xffffae7d : ACCENT);
		center(g, angles(t.pitch(), t.yaw(), t.roll()), mid, top + 16, INK);
		boolean slipping = t.grounded() && t.slip() >= 0.2;
		Component support = text(slipping ? "input.slipping" : t.grounded() ? "live.contact" : "live.free");
		center(g, text("live.support", support, Math.round(t.load() * 100)), mid, top + 32, slipping ? 0xffffae7d : INK);
		center(g, text("signals", latest.input(), latest.output()), mid, top + 48, 0xffbad0e1);
	}

	private static ScreenRectangle arrow(ScreenRectangle area, int direction) {
		return new ScreenRectangle(direction < 0 ? area.left() + 4 : area.right() - 22, area.top() + 1, 18, 18);
	}

	private static ScreenRectangle cell(ScreenRectangle area, int index) {
		int width = Math.min(146, (area.width() - 12) / 3);
		int x = area.left() + (area.width() - width * 3) / 2;
		return new ScreenRectangle(x + (index % 3) * width, area.top() + 14 + (index / 3) * 20, width - 3, 18);
	}

	@Override
	public void click(ScreenRectangle area, int page, int x, int y, int button, Consumer<ComputerProgram> insert) {
		if (page == LIVE) return;
		if (page == ROLES) {
			if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT) return;
			for (int i = 0; i < OPTIONS.size(); i++) {
				ProstheticRole option = OPTIONS.get(i);
				if (allowed(option) && cell(area, i).containsPoint(x, y)) select(option);
			}
		} else if (page == TEMPLATES) {
			for (int i = 0; i < PRESETS.length; i++) {
				if (button != GLFW.GLFW_MOUSE_BUTTON_LEFT || !cell(area, i).containsPoint(x, y)) continue;
				JointPreset preset = PRESETS[i];
				sample = preset.rules.getFirst().event();
				insert.accept(JointPrograms.preset(preset.rules, ComputerCatalog.client()));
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
		if (page == PREVIEW) sample = EVENTS[Math.floorMod(sample.ordinal() - direction, EVENTS.length)];
	}

	@Override
	@Nullable
	public DoubleConsumer startDrag(ScreenRectangle area, int page, int x, int y) {
		ScreenRectangle bar = bar(area);
		if (page != PREVIEW || !bar.containsPoint(x, y)) return null;
		DoubleConsumer move = px -> setSignal(Math.clamp((int)(px - bar.left()) / 15, 0, 15));
		move.accept(x);
		return move;
	}
}
