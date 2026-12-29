package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.DoubleConsumer;

import org.jetbrains.annotations.Nullable;
import org.lwjgl.glfw.GLFW;

import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchArtwork;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchArtwork.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchArtwork.Track;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Command;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Input;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Op;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Phase;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Rule;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramOpenPacket.Result;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgramSavePacket;
import com.nobodiiiii.createbiotech.content.prosthetic.client.JointDraft.Preset;
import com.nobodiiiii.createbiotech.content.prosthetic.client.JointDraft.Slot;
import com.nobodiiiii.createbiotech.content.surgery.SurgicalLimbType;
import com.nobodiiiii.createbiotech.network.CBPackets;
import com.simibubi.create.foundation.gui.AllIcons;

import net.createmod.catnip.gui.ScreenOpener;
import net.createmod.catnip.gui.element.ScreenElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.navigation.ScreenRectangle;
import net.minecraft.client.gui.screens.ConfirmScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/** One event per stack. Clicking a palette block is an alternative to dragging it onto the canvas. */
public final class JointProgramScreen extends Screen {
	private static final int WIDTH = 468, SIDEBAR = 164, CANVAS_X = SIDEBAR + 14;
	private static final int ROW = 20, STACK_GAP = 14, PALETTE_STEP = 29, NUMBER_WIDTH = 38;
	private static final int INK = ScratchArtwork.INK, ACCENT = 0xffa8e3cb;
	private static final Event[] EVENTS = Event.values();

	private enum Tab { EVENTS, ACTIONS, PRESETS }

	private record Tile(ScreenRectangle box, @Nullable Slot slot, @Nullable Event event,
		@Nullable Command command, @Nullable Preset preset) {
		boolean header() { return command == null; }

		String key() {
			if (event != null) return id("event", event);
			if (preset != null) return id("preset", preset);
			return id("op", command.op());
		}

		ScreenRectangle field(boolean period) {
			int x = box.right() - 8 - NUMBER_WIDTH;
			if (!period && command.op().wave()) x -= NUMBER_WIDTH + 25;
			return new ScreenRectangle(x, box.top() + 3, NUMBER_WIDTH, 15);
		}

		int tint() {
			if (preset != null) return 0xff9273a9;
			if (event != null) return switch (event) {
				case ATTACK, WINDUP, STRIKE, RECOVERY -> 0xffd56542;
				case POWERED, UNPOWERED -> 0xffb84e57;
				default -> 0xffbe892d;
			};
			return switch (command.op()) {
				case SIGNAL, INPUT_PITCH, INPUT_YAW, INPUT_ROLL -> 0xffb84e57;
				case POWER, BLEND -> 0xff459975;
				case WAVE_PITCH, WAVE_YAW, WAVE_ROLL -> 0xff8370ba;
				default -> 0xff477eaf;
			};
		}
	}

	private record Drop(Slot dest, int y) {}
	private record Grab(Tile tile, int x, int y) {}
	private record Field(Slot slot, boolean period, EditBox box) {}

	private final JointDraft draft;
	private final Button[] tabs = new Button[Tab.values().length];
	private final List<Tile> paletteTiles = new ArrayList<>(), tiles = new ArrayList<>();
	private JointProgramOpenPacket opened;
	private Button undo, redo, clear, save, revert;
	private Tab tab = Tab.EVENTS;
	private float scale;
	private int left, top, panelHeight;
	private ScreenRectangle palette, workspace, console, library, canvas;
	private int paletteScroll, scroll, paletteTotal, total;
	private int ticks, pendingUntil, messageUntil, hoverStart, previewSignal = -1;
	@Nullable private Tile hovered;
	private Component message;
	private Event sample = Event.ALWAYS;
	@Nullable private Grab grab;
	@Nullable private Field editing;
	@Nullable private DoubleConsumer scrollbar;
	private boolean dragging, settingSignal;

	private JointProgramScreen(JointProgramOpenPacket packet) {
		super(text("title"));
		opened = packet;
		draft = new JointDraft(packet.program());
		sample = switch (packet.link()) {
			case SHOULDER, ELBOW, NECK, HIP, KNEE -> Event.valueOf(packet.link().name());
			default -> Event.ALWAYS;
		};
	}

	public static void open(JointProgramOpenPacket packet) {
		if (packet.result() == Result.OPEN) {
			ScreenOpener.open(new JointProgramScreen(packet));
		} else if (Minecraft.getInstance().screen instanceof JointProgramScreen screen
			&& screen.opened.pos().equals(packet.pos()) && screen.opened.jointId().equals(packet.jointId())
			&& screen.opened.dimension().equals(packet.dimension())
			&& Objects.equals(screen.opened.spaceId(), packet.spaceId())) {
			screen.pendingUntil = 0;
			if (packet.result() != Result.UNAVAILABLE) screen.opened = packet;
			screen.show(id("result", packet.result()));
		}
	}

	private static Component text(String key, Object... args) {
		return Component.translatable("gui.create_biotech.joint_program." + key, args);
	}

	private static String id(String prefix, Enum<?> value) {
		return prefix + "." + value.name().toLowerCase(Locale.ROOT);
	}

	@Override public boolean isPauseScreen() { return false; }

	@Override
	protected void init() {
		finishEdit();
		grab = null;
		dragging = settingSignal = false;
		scrollbar = null;
		scale = Math.min(1f, Math.min((width - 8f) / WIDTH, (height - 10f) / 292));
		panelHeight = Math.clamp((int)((height - 10) / scale), 292, 430);
		left = Math.round((width - WIDTH * scale) / 2);
		top = Math.round((height - panelHeight * scale) / 2);
		palette = new ScreenRectangle(8, 46, SIDEBAR, panelHeight - 83);
		workspace = new ScreenRectangle(CANVAS_X, 25, WIDTH - CANVAS_X - 8, panelHeight - 127);
		console = new ScreenRectangle(CANVAS_X, workspace.bottom() + 5, workspace.width(), 60);
		library = inner(palette, 2);
		canvas = inner(workspace, 21);
		for (Tab category : Tab.values()) {
			int index = category.ordinal();
			tabs[index] = addRenderableWidget(ScratchArtwork.control(left, top, scale,
				new ScreenRectangle(8 + index * 55, 25, 54, 18), text(id("tab", category)),
				null, () -> showTab(category)));
		}
		int y = panelHeight - 25;
		icon(8, y, ScratchArtwork.HELP, "help", () -> show("short_help"));
		undo = icon(32, y, AllIcons.I_CONFIG_PREV, "undo", () -> history(true));
		redo = icon(54, y, AllIcons.I_CONFIG_NEXT, "redo", () -> history(false));
		clear = icon(80, y, AllIcons.I_TRASH, "clear", () -> replace(JointProgram.EMPTY));
		revert = icon(102, y, AllIcons.I_REFRESH, "revert", () -> replace(opened.program()));
		save = icon(WIDTH - 26, y, AllIcons.I_CONFIRM, "save", this::save);
		icon(console.left() + 5, console.top() + 3, AllIcons.I_CONFIG_PREV, "prev", () -> sample(-1));
		icon(console.right() - 23, console.top() + 3, AllIcons.I_CONFIG_NEXT, "next", () -> sample(1));
		layout();
	}

	private ScreenRectangle inner(ScreenRectangle box, int offset) {
		return new ScreenRectangle(box.left() + 2, box.top() + offset, box.width() - 4, box.height() - offset - 2);
	}

	private Button icon(int x, int y, ScreenElement icon, String key, Runnable action) {
		return addRenderableWidget(ScratchArtwork.control(left, top, scale, new ScreenRectangle(x, y, 18, 18),
			text(key), icon, action));
	}

	private void sample(int delta) {
		sample = EVENTS[Math.floorMod(sample.ordinal() + delta, EVENTS.length)];
	}

	private void showTab(Tab next) {
		tab = next;
		paletteScroll = 0;
		layout();
	}

	private void layout() {
		for (int i = 0; i < tabs.length; i++) ScratchArtwork.select(tabs[i], i == tab.ordinal());
		paletteTiles.clear();
		tiles.clear();

		int count = switch (tab) {
			case EVENTS -> EVENTS.length;
			case ACTIONS -> Op.values().length;
			case PRESETS -> Preset.values().length;
		};
		paletteTotal = count * PALETTE_STEP + 6;
		paletteScroll = Math.clamp(paletteScroll, 0, Math.max(0, paletteTotal - library.height()));
		for (int i = 0; i < count; i++) {
			int y = library.top() + 5 + i * PALETTE_STEP - paletteScroll;
			ScreenRectangle box = new ScreenRectangle(library.left() + 4, y, library.width() - 14, ROW);
			switch (tab) {
				case EVENTS -> paletteTiles.add(new Tile(box, null, EVENTS[i], null, null));
				case ACTIONS -> {
					Op op = Op.values()[i];
					paletteTiles.add(new Tile(box, null, null, new Command(op, op.initial), null));
				}
				case PRESETS -> paletteTiles.add(new Tile(box, null, null, null, Preset.values()[i]));
			}
		}

		total = draft.program.rules().size() * (ROW + STACK_GAP) + draft.program.commandCount() * ROW + 8;
		scroll = Math.clamp(scroll, 0, Math.max(0, total - canvas.height()));
		int y = canvas.top() + 8 - scroll;
		for (int i = 0; i < draft.program.rules().size(); i++) {
			Rule rule = draft.program.rules().get(i);
			tiles.add(new Tile(row(y), Slot.header(i), rule.event(), null, null));
			y += ROW;
			for (int j = 0; j < rule.commands().size(); j++) {
				tiles.add(new Tile(row(y), new Slot(i, j), null, rule.commands().get(j), null));
				y += ROW;
			}
			y += STACK_GAP;
		}
	}

	private ScreenRectangle row(int y) {
		return new ScreenRectangle(canvas.left() + 16, y, canvas.width() - 32, ROW);
	}

	private Track libraryTrack() { return new Track(library, paletteTotal, paletteScroll); }
	private Track canvasTrack() { return new Track(canvas, total, scroll); }
	private int mx(double screenX) { return (int)Math.floor((screenX - left) / scale); }
	private int my(double screenY) { return (int)Math.floor((screenY - top) / scale); }

	private void scissor(GuiGraphics graphics, ScreenRectangle area) {
		graphics.enableScissor(left + Math.round(area.left() * scale), top + Math.round(area.top() * scale),
			left + Math.round(area.right() * scale), top + Math.round(area.bottom() * scale));
	}

	@Override
	public void tick() {
		ticks++;
		if (pendingUntil == ticks) show("timeout");
		if (dragging && grab != null) {
			var mouse = minecraft.mouseHandler;
			int x = mx(mouse.xpos() * width / minecraft.getWindow().getScreenWidth());
			int y = my(mouse.ypos() * height / minecraft.getWindow().getScreenHeight());
			if (canvas.containsPoint(x, y) && (y < canvas.top() + 12 || y > canvas.bottom() - 12)) {
				scroll += y < canvas.top() + 12 ? -7 : 7;
				layout();
			}
		}
	}

	private boolean dirty() { return !draft.program.equals(opened.program()); }

	@Override
	public void renderBackground(GuiGraphics graphics, int screenX, int screenY, float partialTick) {
		super.renderBackground(graphics, screenX, screenY, partialTick);
		int x = mx(screenX), y = my(screenY);
		Tile next = dragging || grab != null || editing != null ? null : find(x, y);
		if (hovered != next) {
			hovered = next;
			hoverStart = ticks;
		}
		undo.active = draft.canUndo();
		redo.active = draft.canRedo();
		clear.active = !draft.program.rules().isEmpty();
		revert.active = dirty();
		save.active = pendingUntil <= ticks;
		ScratchArtwork.select(save, dirty());
		graphics.pose().pushPose();
		graphics.pose().translate(left, top, 0);
		graphics.pose().scale(scale, scale, 1);
		ScratchArtwork.panels(graphics, WIDTH, panelHeight, palette, workspace, console);
		center(graphics, title.getString() + "  ·  " + text(id("link", opened.link())).getString() + (dirty() ? " *" : ""), WIDTH / 2, 5, INK);
		graphics.drawString(font, text("stacks"), workspace.left() + 8, workspace.top() + 7, INK);
		String counts = text("counts", draft.program.rules().size(), JointProgram.MAX_RULES,
			draft.program.commandCount(), JointProgram.MAX_COMMANDS).getString();
		graphics.drawString(font, counts, workspace.right() - 8 - font.width(counts), workspace.top() + 7, 0xffddcda9, false);
		Component info = pendingUntil > ticks ? text("saving") : ticks < messageUntil ? message
			: text("signals", opened.input(), opened.output());
		graphics.drawString(font, font.plainSubstrByWidth(info.getString(), WIDTH - 166), 130, panelHeight - 20,
			0xff44372d, false);
		if (ticks < messageUntil && font.width(info) > WIDTH - 166)
			setTooltipForNextRenderPass(info);

		scissor(graphics, library);
		for (Tile tile : paletteTiles)
			if (tile.box.overlaps(library)) drawTile(graphics, tile, x, y, library.containsPoint(x, y), partialTick);
		graphics.disableScissor();
		libraryTrack().render(graphics, x, y);
		Input preview = preview();
		scissor(graphics, canvas);
		if (tiles.isEmpty()) {
			int cx = canvas.left() + canvas.width() / 2, cy = canvas.top() + canvas.height() / 2;
			center(graphics, text("native").getString(), cx, cy - 17, ACCENT);
			center(graphics, text("empty").getString(), cx, cy, INK);
			center(graphics, text("short_help").getString(), cx, cy + 15, 0xffc8b99c);
		}
		for (Tile tile : tiles) {
			if (!tile.box.overlaps(canvas)) continue;
			if (tile.event != null && tile.event.matches(preview))
				graphics.fill(tile.box.left() - 9, tile.box.top() + 7, tile.box.left() - 5, tile.box.top() + 13, ACCENT);
			drawTile(graphics, tile, x, y, canvas.containsPoint(x, y), partialTick);
		}
		if (dragging && canvas.containsPoint(x, y)) {
			int dropY = dropAt(y).y();
			graphics.fill(canvas.left() + 9, dropY - 1, canvas.right() - 9, dropY + 1, 0xffffdc74);
		}
		graphics.disableScissor();
		canvasTrack().render(graphics, x, y);
		drawPreview(graphics, preview, x, y);
		if (dragging) {
			Tile tile = grab.tile;
			graphics.pose().translate(0, 0, 200);
			drawTile(graphics, new Tile(new ScreenRectangle(x - 12, y - 8, tile.box.width(), ROW), tile.slot,
				tile.event, tile.command, tile.preset), x, y, false, partialTick);
		}
		graphics.pose().popPose();
	}

	private void center(GuiGraphics graphics, String label, int x, int y, int color) {
		graphics.drawString(font, label, x - font.width(label) / 2, y, color, false);
	}

	private Input preview() {
		SurgicalLimbType type = switch (sample) {
			case HIP -> SurgicalLimbType.HIP;
			case KNEE -> SurgicalLimbType.KNEE;
			case NECK -> SurgicalLimbType.NECK;
			case ELBOW -> SurgicalLimbType.ELBOW;
			case ALWAYS -> null;
			default -> SurgicalLimbType.SHOULDER;
		};
		Phase phase = switch (sample) {
			case ATTACK, STRIKE -> Phase.STRIKE;
			case WINDUP -> Phase.WINDUP;
			case RECOVERY -> Phase.RECOVERY;
			default -> Phase.NONE;
		};
		int redstone = previewSignal < 0 ? opened.input() : previewSignal;
		if (sample == Event.POWERED && redstone == 0) redstone = 15;
		if (sample == Event.UNPOWERED) redstone = 0;
		return new Input(type, type != null, sample == Event.MOVING || sample == Event.HIP || sample == Event.KNEE,
			sample != Event.AIRBORNE, sample == Event.TARGET || phase != Phase.NONE, sample == Event.HURT,
			phase, redstone, ticks);
	}

	private ScreenRectangle signalBar() {
		return new ScreenRectangle(console.left() + (console.width() - 240) / 2, console.bottom() - 11, 240, 8);
	}

	private void setSignal(int x) {
		previewSignal = Math.clamp((x - signalBar().left()) / 15, 0, 15);
		if (sample == Event.POWERED || sample == Event.UNPOWERED)
			sample = previewSignal == 0 ? Event.UNPOWERED : Event.POWERED;
	}

	private void drawPreview(GuiGraphics graphics, Input input, int x, int y) {
		var value = draft.program.evaluate(input);
		int cx = console.left() + console.width() / 2;
		center(graphics, text("preview", text(id("event", sample))).getString(), cx, console.top() + 8, INK);
		center(graphics, text("output", Math.round(value.blend() * 100), Math.round(value.power() * 100),
			input.redstone(), value.signal()).getString(), cx, console.top() + 24, ACCENT);
		center(graphics, text("angles", Math.round(value.pitch()), Math.round(value.yaw()), Math.round(value.roll())).getString(),
			cx, console.top() + 37, INK);
		ScreenRectangle bar = signalBar();
		boolean over = bar.containsPoint(x, y);
		for (int level = 0; level < 16; level++) {
			int start = bar.left() + level * 15;
			int color = level == input.redstone() ? 0xfff6ce86 : level < input.redstone() ? 0xffcc6657 : 0xff423d3a;
			if (over && x >= start && x < start + 15) color = INK;
			graphics.fill(start, bar.top() + 1, start + 13, bar.bottom() - 2, color);
		}
		if (over && grab == null) setTooltipForNextRenderPass(text("simulation_input"));
	}

	private void drawTile(GuiGraphics g, Tile tile, int x, int y, boolean inPane, float partialTick) {
		boolean paletteItem = tile.slot == null;
		boolean active = !paletteItem && tile.slot.equals(draft.selected);
		boolean hover = !dragging && inPane && tile.box.containsPoint(x, y);
		boolean last = !paletteItem && !tile.header() && tile.slot.command() + 1 == draft.rule(tile.slot).commands().size();
		Shape shape = tile.header() ? Shape.EVENT : last ? Shape.LAST : Shape.COMMAND;
		ScratchArtwork.tile(g, shape, tile.box, tile.tint(), active ? ACCENT : hover ? 0xffffdc74 : 0);
		int end = tile.box.right() - 6;
		boolean fieldHover = false;
		if (tile.command != null && !paletteItem) {
			fieldHover = drawField(g, tile, false, x, y, hover, partialTick);
			end = tile.field(false).left() - 4;
			if (tile.command.op().wave()) {
				fieldHover |= drawField(g, tile, true, x, y, hover, partialTick);
				center(g, text("period").getString(), tile.field(false).right() + 12, tile.box.top() + 6, INK);
			}
		}
		int start = tile.box.left() + 8;
		String title = text(tile.key()).getString();
		g.drawString(font, font.plainSubstrByWidth(title, end - start), start, tile.box.top() + 6, INK);
		if (hover && !fieldHover && tile == hovered && ticks - hoverStart >= 8) {
			String key = tile.preset != null ? tile.key() + ".hint" : tile.command == null ? "event_hint"
				: switch (tile.command.op()) {
					case SIGNAL -> "signal_hint";
					case POWER -> "power_hint";
					case BLEND -> "blend_hint";
					case WAVE_PITCH, WAVE_YAW, WAVE_ROLL -> "wave_hint";
					case INPUT_PITCH, INPUT_YAW, INPUT_ROLL -> "input_hint";
					default -> "rotation_hint";
				};
			Component detail = text(key);
			if (!paletteItem) detail = detail.copy().append("\n").append(text("remove_hint"));
			setTooltipForNextRenderPass(font.split(detail, Math.min(240, width / 2)));
		}
	}

	private boolean drawField(GuiGraphics g, Tile tile, boolean period, int x, int y, boolean hover, float partialTick) {
		ScreenRectangle box = tile.field(period);
		boolean over = hover && box.containsPoint(x, y);
		boolean focus = editing != null && tile.slot.equals(editing.slot) && editing.period == period && !dragging;
		ScratchArtwork.tile(g, Shape.NUMBER, box, 0xfffff4de, focus || over ? 0xfff6b856 : 0);
		Op op = tile.command.op();
		if (focus) editing.box.render(g, x, y, partialTick);
		else {
			String unit = op == Op.SIGNAL ? "" : op == Op.BLEND || op == Op.POWER ? "%" : "°";
			String label = period ? tile.command.period() + "t" : tile.command.value() + unit;
			center(g, label, box.left() + box.width() / 2, box.top() + 3, 0xff302821);
		}
		if (over && !focus && tile == hovered && ticks - hoverStart >= 8)
			setTooltipForNextRenderPass(text("edit_hint", period ? JointProgram.MIN_PERIOD : op.min,
				period ? JointProgram.MAX_PERIOD : op.max));
		return over;
	}

	@Nullable
	private Tile find(int x, int y) {
		if (library.containsPoint(x, y))
			for (Tile tile : paletteTiles) if (tile.box.containsPoint(x, y)) return tile;
		if (canvas.containsPoint(x, y))
			for (Tile tile : tiles) if (tile.box.containsPoint(x, y)) return tile;
		return null;
	}

	private Drop dropAt(int y) {
		int end = canvas.top() + 8;
		boolean header = grab.tile.header();
		for (Tile tile : tiles) {
			if (header && tile.header() && y < tile.box.top() + ROW / 2)
				return new Drop(tile.slot, tile.box.top());
			if (!header && y < tile.box.top() + ROW / 2) {
				if (!tile.header()) return new Drop(tile.slot, tile.box.top());
				int previous = tile.slot.rule() - 1;
				if (previous < 0) return new Drop(new Slot(0, 0), tile.box.bottom());
				return new Drop(new Slot(previous, draft.program.rules().get(previous).commands().size()), end);
			}
			end = tile.box.bottom();
		}
		int last = draft.program.rules().size() - 1;
		if (header) return new Drop(Slot.header(last + 1), end + (last >= 0 ? STACK_GAP / 2 : 0));
		return last < 0 ? new Drop(new Slot(0, 0), end)
			: new Drop(new Slot(last, draft.program.rules().get(last).commands().size()), end);
	}

	@Override
	public boolean mouseClicked(double screenX, double screenY, int button) {
		int x = mx(screenX), y = my(screenY);
		if (grab != null || scrollbar != null || settingSignal) return true;
		if (editing != null && button == 0 && editing.box.mouseClicked(x, y, button)) return true;
		finishEdit();
		if (super.mouseClicked(screenX, screenY, button)) return true;
		if (signalBar().containsPoint(x, y)) {
			if (button == 0) {
				settingSignal = true;
				setSignal(x);
			} else if (button == 1) previewSignal = -1;
			return true;
		}
		if (button == 0) {
			scrollbar = libraryTrack().drag(x, y, value -> { paletteScroll = value; layout(); });
			if (scrollbar == null) scrollbar = canvasTrack().drag(x, y, value -> { scroll = value; layout(); });
			if (scrollbar != null) return true;
		}
		Tile tile = find(x, y);
		if (tile == null) return false;
		setFocused(null);
		if (button == 1 && tile.slot != null) {
			draft.remove(tile.slot);
			layout();
			return true;
		}
		if (button != 0) return false;
		if (tile.slot != null) {
			draft.selected = tile.slot;
			sample = draft.rule(tile.slot).event();
			if (tile.command != null) {
				if (tile.field(false).containsPoint(x, y)) return beginEdit(tile, false);
				if (tile.command.op().wave() && tile.field(true).containsPoint(x, y)) return beginEdit(tile, true);
			}
		}
		grab = new Grab(tile, x, y);
		return true;
	}

	@Override
	public boolean mouseDragged(double screenX, double screenY, int button, double dx, double dy) {
		if (button == 0 && settingSignal) {
			setSignal(mx(screenX));
			return true;
		}
		if (button == 0 && scrollbar != null) {
			scrollbar.accept(my(screenY));
			return true;
		}
		if (button != 0 || grab == null) return super.mouseDragged(screenX, screenY, button, dx, dy);
		if (Math.abs(mx(screenX) - grab.x) + Math.abs(my(screenY) - grab.y) > 3) dragging = true;
		return true;
	}

	@Override
	public boolean mouseReleased(double screenX, double screenY, int button) {
		if (button == 0 && (scrollbar != null || settingSignal)) {
			settingSignal = false;
			scrollbar = null;
			return true;
		}
		if (button != 0 || grab == null) return super.mouseReleased(screenX, screenY, button);
		Tile tile = grab.tile;
		int x = mx(screenX), y = my(screenY);
		if (dragging && library.containsPoint(x, y) && tile.slot != null) {
			draft.remove(tile.slot);
			layout();
		} else if (dragging ? canvas.containsPoint(x, y) : tile.slot == null) {
			Slot dest = dragging ? dropAt(y).dest : draft.appendSlot(tile.header());
			List<Rule> group = tile.preset != null ? tile.preset.rules : tile.event == null ? List.of()
				: List.of(tile.slot == null ? new Rule(tile.event, List.of()) : draft.rule(tile.slot));
			if (draft.insert(group, tile.command, tile.slot, dest)) {
				if (!dragging && tile.event != null) showTab(Tab.ACTIONS);
				revealSelection();
			} else show("limit");
		}
		grab = null;
		dragging = false;
		return true;
	}

	private void revealSelection() {
		layout();
		for (Tile tile : tiles) {
			if (!tile.slot.equals(draft.selected)) continue;
			sample = draft.rule(tile.slot).event();
			scroll += Math.min(0, tile.box.top() - canvas.top() - 6)
				+ Math.max(0, tile.box.bottom() - canvas.bottom() + 6);
			break;
		}
		layout();
	}

	@Override
	public boolean mouseScrolled(double screenX, double screenY, double horizontal, double vertical) {
		int x = mx(screenX), y = my(screenY);
		if (vertical == 0) return false;
		finishEdit();
		Tile tile = find(x, y);
		if (grab == null && tile != null && tile.command != null && tile.slot != null) {
			int delta = (vertical > 0 ? 1 : -1) * (hasShiftDown() ? 10 : 1);
			Command command = tile.command;
			Op op = command.op();
			if (tile.field(false).containsPoint(x, y)) {
				draft.edit(tile.slot, false, Math.clamp(command.value() + delta, op.min, op.max));
				layout();
				return true;
			}
			if (op.wave() && tile.field(true).containsPoint(x, y)) {
				draft.edit(tile.slot, true, Math.clamp(command.period() + delta, JointProgram.MIN_PERIOD, JointProgram.MAX_PERIOD));
				layout();
				return true;
			}
		}
		if (library.containsPoint(x, y)) paletteScroll -= (int)Math.round(vertical * PALETTE_STEP);
		else if (canvas.containsPoint(x, y)) scroll -= (int)Math.round(vertical * ROW);
		else if (console.containsPoint(x, y)) sample(vertical > 0 ? -1 : 1);
		else return super.mouseScrolled(screenX, screenY, horizontal, vertical);
		layout();
		return true;
	}

	private boolean beginEdit(Tile tile, boolean period) {
		ScreenRectangle box = tile.field(period);
		EditBox input = new EditBox(font, box.left() + 5, box.top() + 3, box.width() - 9, 10, text(tile.key()));
		input.setBordered(false);
		input.setTextColor(0xff302821);
		input.setMaxLength(4);
		input.setFilter(value -> value.matches("-?[0-9]{0,3}"));
		input.setValue(Integer.toString(period ? tile.command.period() : tile.command.value()));
		input.setFocused(true);
		input.setHighlightPos(0);
		editing = new Field(tile.slot, period, input);
		return true;
	}

	private void finishEdit() {
		if (editing == null) return;
		Field field = editing;
		editing = null;
		String raw = field.box.getValue();
		if (raw.isEmpty() || raw.equals("-")) return;
		int value = Integer.parseInt(raw);
		Op op = draft.command(field.slot).op();
		int min = field.period ? JointProgram.MIN_PERIOD : op.min;
		int max = field.period ? JointProgram.MAX_PERIOD : op.max;
		draft.edit(field.slot, field.period, Math.clamp(value, min, max));
		if (value < min || value > max) show("clamped");
		layout();
	}

	@Override
	public boolean charTyped(char ch, int modifiers) {
		return editing != null ? editing.box.charTyped(ch, modifiers) : super.charTyped(ch, modifiers);
	}

	@Override
	public boolean keyPressed(int key, int scan, int mods) {
		if (editing != null) {
			if (key == GLFW.GLFW_KEY_ESCAPE) editing = null;
			else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) finishEdit();
			else if (hasControlDown() && key == GLFW.GLFW_KEY_S) save();
			else editing.box.keyPressed(key, scan, mods);
			return true;
		}
		if (grab != null || scrollbar != null || settingSignal) {
			if (key == GLFW.GLFW_KEY_ESCAPE) {
				grab = null;
				dragging = settingSignal = false;
				scrollbar = null;
			}
			return true;
		}
		if (hasControlDown()) {
			if (key == GLFW.GLFW_KEY_S) { save(); return true; }
			if (key == GLFW.GLFW_KEY_Z) { history(!hasShiftDown()); return true; }
			if (key == GLFW.GLFW_KEY_Y) { history(false); return true; }
			if (key == GLFW.GLFW_KEY_D && draft.selected != null) {
				if (draft.duplicate(draft.selected)) revealSelection();
				else show("limit");
				return true;
			}
		}
		if (key == GLFW.GLFW_KEY_DELETE && draft.selected != null) {
			draft.remove(draft.selected);
			layout();
			return true;
		}
		return super.keyPressed(key, scan, mods);
	}

	private void show(String key) {
		message = text(key);
		messageUntil = ticks + 100;
	}

	private void replace(JointProgram program) {
		draft.set(program, null);
		scroll = 0;
		layout();
	}

	private void history(boolean backwards) {
		draft.history(backwards);
		layout();
	}

	private void save() {
		if (pendingUntil > ticks) return;
		finishEdit();
		pendingUntil = ticks + 120;
		CBPackets.sendToServer(new JointProgramSavePacket(opened, draft.program));
	}

	@Override
	public void onClose() {
		finishEdit();
		if (!dirty()) super.onClose();
		else minecraft.setScreen(new ConfirmScreen(discard -> minecraft.setScreen(discard ? null : this),
			text("discard"), text("unsaved")));
	}
}
