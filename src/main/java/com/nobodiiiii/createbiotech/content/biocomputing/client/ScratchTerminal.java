package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.text;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerItemReference;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.UnitInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.ChannelState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.InputPortInfo;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Snapshot;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Status;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.StockStatus;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.Variable;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.VariableEntry;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerRuntime.VariableKind;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.Rect;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Scrollbar;
import com.nobodiiiii.createbiotech.registry.CBBlocks;
import com.simibubi.create.AllBlocks;

import net.minecraft.ChatFormatting;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Player-facing terminal rendered inside the biocomputer editor's lower-left console area. */
final class ScratchTerminal {
	private static final int SCROLL_STEP = 14;
	private static final int BANNER_HEIGHT = 14;
	private static final int SECTION_HEIGHT = 13;
	private static final int SECTION_GAP = 3;
	private static final int ROW_HEIGHT = 12;
	private static final int SUB_ROW_HEIGHT = 11;
	private static final int REDSTONE_ROW_HEIGHT = 14;
	private static final int PILL_HEIGHT = 11;
	private static final int PILL_ROW_STEP = 13;
	private static final int SUB_GUIDE_X = 6;
	private static final int SUB_INDENT_X = 11;
	private static final int SCROLLBAR_GUTTER = Scrollbar.WIDTH + 3;

	// Unified Create blueprint-and-brass terminal palette
	private static final int TEXT_PRIMARY = 0xffe2ecf8;
	private static final int TEXT_CYAN = 0xff78e1f6;
	private static final int TEXT_LABEL = 0xff9db8d4;
	private static final int TEXT_MUTED = 0xff6e89a6;
	private static final int TEXT_FAINT = 0xff4c6682;
	private static final int TEXT_BRASS = 0xfff2d28b;
	private static final int ACCENT_BRASS = 0xffd4ad67;
	private static final int COLOR_ERROR = 0xffff8983;
	private static final int COLOR_WARN = 0xffffd17a;
	private static final int COLOR_OK = 0xff8efc6a;
	private static final int COLOR_RS_IN = 0xffff6b6b;
	private static final int COLOR_RS_OUT = 0xffffbd59;
	private static final int COLOR_RS_OFF = 0xff5a738e;
	private static final int SECTION_FILL = 0x284e7399;
	private static final int SECTION_BORDER = 0x446889ab;
	private static final int RECESS_FILL = 0xff142030;
	private static final int RECESS_BORDER = 0xff46607b;
	private static final int GUIDE_LINE = 0x664c6884;
	private static final int DIVIDER = 0xff3b526b;
	private static final int HOVER_FILL = 0x1effffff;

	enum Mode {
		OUTPUT, VARIABLES, LINKS, INFO;

		Component title() {
			return text(name().toLowerCase(Locale.ROOT));
		}

		Component shortTitle() {
			return text("terminal.tab." + name().toLowerCase(Locale.ROOT) + ".short");
		}

		ItemStack icon() {
			return switch (this) {
				case OUTPUT -> AllBlocks.DISPLAY_BOARD.asStack();
				case VARIABLES -> AllBlocks.CLIPBOARD.asStack();
				case LINKS -> AllBlocks.REDSTONE_LINK.asStack();
				case INFO -> CBBlocks.COMPUTER.get().asItem().getDefaultInstance();
			};
		}
	}

	record Banner(Component message, boolean error, boolean locatable) {}

	record State(
		Snapshot snapshot,
		ProgramState programs,
		ComputerCatalog catalog,
		LibrarySet libraries,
		Component statusShort,
		Component statusFull,
		int statusColor,
		@Nullable Banner banner,
		boolean canLocateProblem,
		boolean allowTooltips
	) {}

	private record ClickZone(Rect bounds, Runnable action) {}

	private Mode mode = Mode.OUTPUT;
	private int scroll;
	private int lastContentHeight;
	private int lastViewportHeight = 1;
	private Rect lastScrollArea = new Rect(0, 0, 0, 0);
	private Rect statusBadge = new Rect(0, 0, 0, 0);
	private final Set<String> expandedVariables = new HashSet<>();
	private final Set<Integer> expandedPorts = new HashSet<>();
	private boolean showLockedLibraries;
	private final List<ClickZone> clickZones = new ArrayList<>();
	private Runnable locateHandler = () -> {};

	Mode mode() { return mode; }

	void select(Mode next) {
		if (mode != next) {
			mode = next;
			scroll = 0;
		}
	}

	int tabAlertColor(Mode tab, State state) {
		return switch (tab) {
			case OUTPUT -> state.banner() != null ? (state.banner().error() ? COLOR_ERROR : COLOR_WARN) : 0;
			case LINKS -> hasLinksWarning(state.snapshot()) ? COLOR_WARN : 0;
			default -> 0;
		};
	}

	private static boolean hasLinksWarning(Snapshot snapshot) {
		for (int i = 0; i < snapshot.stockNames().size() && i < snapshot.stockStatuses().size(); i++) {
			if (snapshot.stockNames().get(i).isEmpty())
				continue;
			StockStatus status = snapshot.stockStatuses().get(i);
			if (status == StockStatus.PROTECTED || status == StockStatus.UNAVAILABLE)
				return true;
		}
		OrderResult order = snapshot.lastOrder();
		return order != OrderResult.NONE && order != OrderResult.PACKED;
	}

	void renderHeaderStatus(GuiGraphics graphics, Font font, Rect area,
		State state, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		String label = ScratchCanvas.shorten(font, state.statusShort().getString(), area.width());
		int width = font.width(label);
		statusBadge = new Rect(area.right() - width, area.y(), width, area.height());
		boolean hovered = state.allowTooltips() && statusBadge.contains(mouseX, mouseY);
		if (hovered && state.canLocateProblem())
			ScratchPanelArt.fill(graphics, statusBadge.inflate(1), HOVER_FILL);
		graphics.drawString(font, label, statusBadge.x(), statusBadge.centeredTextY(font), state.statusColor(), true);
		if (hovered) {
			MutableComponent tip = state.statusFull().copy();
			if (state.canLocateProblem())
				tip.append("\n").append(text("terminal.locate_hint").withStyle(ChatFormatting.GRAY));
			if (!label.equals(state.statusFull().getString()) || state.canLocateProblem())
				setTooltip.accept(tip);
		}
	}

	void renderBody(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip, Runnable onLocateProblem) {
		clickZones.clear();
		locateHandler = onLocateProblem;
		switch (mode) {
			case OUTPUT -> renderOutput(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip, onLocateProblem);
			case VARIABLES -> renderVariables(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
			case LINKS -> renderLinks(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
			case INFO -> renderInfo(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
		}
	}

	boolean mouseClicked(double mouseX, double mouseY, State state) {
		if (state.canLocateProblem() && statusBadge.contains(mouseX, mouseY)) {
			locateHandler.run();
			return true;
		}
		for (ClickZone zone : clickZones) {
			if (zone.bounds().contains(mouseX, mouseY)) {
				zone.action().run();
				return true;
			}
		}
		return false;
	}

	boolean mouseScrolled(int direction) {
		int limit = scrollLimit();
		if (limit == 0)
			return false;
		int delta = mode == Mode.OUTPUT ? direction * SCROLL_STEP : -direction * SCROLL_STEP;
		scroll = Math.clamp(scroll + delta, 0, limit);
		return true;
	}

	@Nullable
	DoubleConsumer startScrollbarDrag(double mouseX, double mouseY) {
		Scrollbar bar = scrollbar(lastScrollArea, lastContentHeight, lastViewportHeight);
		return bar.startDrag(mouseX, mouseY, position -> scroll = mode == Mode.OUTPUT ? bar.limit() - position : position);
	}

	private int scrollLimit() {
		return Math.max(0, lastContentHeight - lastViewportHeight);
	}

	private Scrollbar scrollbar(Rect area, int contentHeight, int viewportHeight) {
		int limit = Math.max(0, contentHeight - viewportHeight);
		int first = mode == Mode.OUTPUT ? limit - scroll : scroll;
		return new Scrollbar(area.right() - Scrollbar.WIDTH - 1, area.y() + 1,
			Math.max(1, area.height() - 2), viewportHeight, contentHeight, first);
	}

	// =========================================================================
	// Tab 1: OUTPUT
	// =========================================================================

	private void renderOutput(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip, Runnable onLocateProblem) {
		int top = body.y() + 2;
		Banner banner = state.banner();
		if (banner != null && body.height() > BANNER_HEIGHT + SECTION_HEIGHT + 12) {
			Rect bar = new Rect(body.x() + 3, top, body.width() - 6, BANNER_HEIGHT);
			drawBanner(graphics, font, bar, banner, state.allowTooltips(), mouseX, mouseY, setTooltip, onLocateProblem);
			top = bar.bottom() + 2;
		}

		// Pinned section header matching all other tabs
		ProgramState programs = state.programs();
		int localFirst = programs.index() * ComputerIO.OUTPUT_LINES;
		int localLast = localFirst + ComputerIO.OUTPUT_LINES - 1;
		boolean multi = programs.computers() > 1;
		Component meta = multi
			? text("terminal.output.local_short", localFirst + 1, localLast + 1)
			: text("terminal.output.range_short", 1, ComputerIO.OUTPUT_LINES);
		Rect fullArea = new Rect(body.x() + 2, top, body.width() - 4, Math.max(1, body.bottom() - top - 2));
		int headerRight = fullArea.right() - 1;
		Rect headerRect = drawSectionHeader(graphics, font, fullArea, top, headerRight,
			AllBlocks.DISPLAY_BOARD.asStack(), text("output"), meta.getString(), multi ? TEXT_BRASS : TEXT_MUTED);
		if (state.allowTooltips() && multi && headerRect.contains(mouseX, mouseY))
			setTooltip.accept(text("terminal.output.local_range", localFirst + 1, localLast + 1));

		Rect view = new Rect(fullArea.x(), headerRect.bottom() + 1, fullArea.width(), Math.max(1, fullArea.bottom() - headerRect.bottom() - 1));
		List<Component> lines = state.snapshot().output();
		lastScrollArea = view;
		lastViewportHeight = view.height();
		if (lines.isEmpty()) {
			lastContentHeight = 0;
			scroll = 0;
			drawEmptyHint(graphics, font, view, text("no_output"), text("terminal.output_hint"));
			return;
		}

		int totalHeight = lines.size() * ROW_HEIGHT + 2;
		lastContentHeight = totalHeight;
		Scrollbar bar = scrollbar(view, totalHeight, view.height());
		scroll = Math.min(bar.limit(), scroll);
		int offsetY = Math.max(0, totalHeight - view.height()) - scroll;

		int contentRight = bar.limit() > 0 ? view.right() - SCROLLBAR_GUTTER : view.right() - 2;
		int maxDigits = Math.max(1, Integer.toString(lines.size()).length());
		int gutterWidth = 6 + font.width("9".repeat(maxDigits));
		int dividerX = view.x() + gutterWidth;
		int textX = dividerX + 5;
		int lastNonEmpty = -1;
		for (int i = lines.size() - 1; i >= 0; i--) {
			if (!lines.get(i).getString().isEmpty()) {
				lastNonEmpty = i;
				break;
			}
		}

		enableScissor.accept(view);
		if (!multi)
			graphics.fill(dividerX, view.y(), dividerX + 1, view.bottom() - 1, DIVIDER);
		for (int i = 0; i < lines.size(); i++) {
			int y = view.y() + 1 + i * ROW_HEIGHT - offsetY;
			if (y + ROW_HEIGHT < view.y() || y > view.bottom())
				continue;
			Rect fullRow = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
			boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && fullRow.contains(mouseX, mouseY);
			if (hovered)
				ScratchPanelArt.fill(graphics, fullRow, HOVER_FILL);
			boolean isLocal = i >= localFirst && i <= localLast;
			if (multi) {
				graphics.fill(dividerX, y, dividerX + (isLocal ? 2 : 1), y + ROW_HEIGHT, isLocal ? ACCENT_BRASS : DIVIDER);
				Rect gutterRect = new Rect(view.x(), y, dividerX - view.x() + 2, ROW_HEIGHT);
				if (hovered && isLocal && gutterRect.contains(mouseX, mouseY))
					setTooltip.accept(text("terminal.output.local_range", localFirst + 1, localLast + 1));
			}
			int textY = fullRow.centeredTextY(font);
			String num = Integer.toString(i + 1);
			graphics.drawString(font, num, dividerX - 3 - font.width(num), textY,
				multi && isLocal ? TEXT_BRASS : TEXT_MUTED, false);

			Component line = lines.get(i);
			String raw = line.getString();
			Rect textRow = new Rect(textX, y, Math.max(1, contentRight - textX), ROW_HEIGHT);
			if (raw.isEmpty()) {
				graphics.drawString(font, "—", textX, textY, TEXT_FAINT, false);
			} else {
				String shown = ScratchCanvas.shorten(font, raw, textRow.width());
				int color = i == lastNonEmpty ? TEXT_CYAN : TEXT_PRIMARY;
				graphics.drawString(font, shown, textX, textY, color, false);
				if (hovered && !shown.equals(raw) && textRow.contains(mouseX, mouseY))
					setTooltip.accept(line);
			}
		}
		int afterLastY = view.y() + 1 + lines.size() * ROW_HEIGHT - offsetY;
		if (scroll == 0 && afterLastY + font.lineHeight <= view.bottom()) {
			int cursorColor = state.snapshot().holdingOutputs() ? TEXT_CYAN : TEXT_LABEL;
			graphics.fill(textX, afterLastY + 2, textX + 4, afterLastY + font.lineHeight, cursorColor);
		}
		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private void drawBanner(GuiGraphics graphics, Font font, Rect bar, Banner banner, boolean allowTooltips,
		int mouseX, int mouseY, Consumer<Component> setTooltip, Runnable onLocateProblem) {
		int bg = banner.error() ? 0x458c2424 : 0x3d7d5c18;
		int border = banner.error() ? 0xbbe86560 : 0xbbd6a947;
		int textColor = banner.error() ? 0xffffc0bc : 0xffffe5a8;
		ScratchPanelArt.fill(graphics, bar, bg);
		graphics.renderOutline(bar.x(), bar.y(), bar.width(), bar.height(), border);

		int rightEdge = bar.right() - 3;
		if (banner.locatable()) {
			String locateText = text("terminal.locate").getString();
			int btnW = font.width(locateText) + 6;
			if (btnW + 24 < bar.width()) {
				Rect btn = new Rect(bar.right() - btnW - 2, bar.y() + 2, btnW, bar.height() - 4);
				boolean btnHover = allowTooltips && btn.contains(mouseX, mouseY);
				ScratchPanelArt.fill(graphics, btn, btnHover ? 0x88ffffff : 0x33ffffff);
				graphics.drawString(font, locateText, btn.x() + 3, btn.centeredTextY(font),
					btnHover ? 0xffffffff : textColor, false);
				clickZones.add(new ClickZone(btn, onLocateProblem));
				rightEdge = btn.x() - 3;
			} else {
				clickZones.add(new ClickZone(bar, onLocateProblem));
			}
		}

		int textY = bar.centeredTextY(font);
		graphics.drawString(font, "!", bar.x() + 4, textY, banner.error() ? COLOR_ERROR : COLOR_WARN, true);
		int msgX = bar.x() + 11;
		String raw = banner.message().getString();
		String shown = ScratchCanvas.shorten(font, raw, Math.max(0, rightEdge - msgX));
		graphics.drawString(font, shown, msgX, textY, textColor, false);
		if (allowTooltips && bar.contains(mouseX, mouseY)) {
			MutableComponent tip = banner.message().copy();
			if (banner.locatable())
				tip.append("\n").append(text("terminal.locate_hint").withStyle(ChatFormatting.GRAY));
			setTooltip.accept(tip);
		}
	}

	// =========================================================================
	// Tab 2: VARIABLES
	// =========================================================================

	private void renderVariables(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip) {
		Rect fullArea = new Rect(body.x() + 2, body.y() + 2, body.width() - 4, Math.max(1, body.height() - 4));
		List<Variable> variables = state.snapshot().variables();
		int count = variables.size();
		int countColor = count >= ComputerRuntime.MAX_VARIABLES ? COLOR_ERROR
			: count >= ComputerRuntime.MAX_VARIABLES - 4 ? COLOR_WARN : TEXT_MUTED;
		Rect headerRect = drawSectionHeader(graphics, font, fullArea, fullArea.y(), fullArea.right() - 1,
			AllBlocks.CLIPBOARD.asStack(), text("variables"), count + "/" + ComputerRuntime.MAX_VARIABLES, countColor);

		Rect view = new Rect(fullArea.x(), headerRect.bottom() + 1, fullArea.width(), Math.max(1, fullArea.bottom() - headerRect.bottom() - 1));
		lastScrollArea = view;
		lastViewportHeight = view.height();
		if (variables.isEmpty()) {
			lastContentHeight = 0;
			scroll = 0;
			drawEmptyHint(graphics, font, view, text("no_variables"), text("terminal.variables_hint"));
			return;
		}

		int totalHeight = 1;
		for (Variable variable : variables) {
			totalHeight += ROW_HEIGHT;
			if (isExpandable(variable) && expandedVariables.contains(variable.name()))
				totalHeight += Math.max(1, variable.entries().size()) * SUB_ROW_HEIGHT + 1;
		}
		lastContentHeight = totalHeight;
		Scrollbar bar = scrollbar(view, totalHeight, view.height());
		scroll = Math.min(bar.limit(), scroll);

		int contentRight = bar.limit() > 0 ? view.right() - SCROLLBAR_GUTTER : view.right() - 2;
		int y = view.y() + 1 - scroll;

		enableScissor.accept(view);
		for (Variable variable : variables) {
			boolean expandable = isExpandable(variable);
			boolean expanded = expandable && expandedVariables.contains(variable.name());
			Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
			if (y + ROW_HEIGHT >= view.y() && y <= view.bottom()) {
				boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
				if (hovered)
					ScratchPanelArt.fill(graphics, row, HOVER_FILL);
				if (expandable) {
					String name = variable.name();
					clickZones.add(new ClickZone(clip(row, view), () -> toggle(expandedVariables, name)));
				}

				int textY = row.centeredTextY(font);
				int x = row.x() + 3;
				if (variable.kind() == VariableKind.ITEM) {
					ItemStack stack = ComputerItemReference.read(variable.itemReference(), true);
					if (!stack.isEmpty()) {
						ScratchPanelArt.item(graphics, stack, x, y + 1, 10);
						x += 12;
					} else {
						drawAccentBar(graphics, x, row, kindColor(variable.kind()));
						x += 5;
					}
				} else {
					drawAccentBar(graphics, x, row, kindColor(variable.kind()));
					x += 5;
				}

				int rightLimit = row.right() - 2;
				if (expandable) {
					String badge = (variable.kind() == VariableKind.LIST
						? "[" + variable.entries().size() + "]"
						: "{" + variable.entries().size() + "}")
						+ (expanded ? " ▾" : " ▸");
					int badgeW = font.width(badge);
					graphics.drawString(font, badge, rightLimit - badgeW, textY, kindColor(variable.kind()), false);
					rightLimit -= badgeW + 4;
				}

				int maxNameWidth = Math.max(24, (rightLimit - x) / 2);
				String shownName = ScratchCanvas.shorten(font, variable.name(), maxNameWidth);
				graphics.drawString(font, shownName, x, textY, TEXT_PRIMARY, false);
				x += font.width(shownName);

				if (!expanded && rightLimit - x > 14) {
					graphics.drawString(font, " = ", x, textY, TEXT_MUTED, false);
					x += font.width(" = ");
					String rawVal = variable.value().getString();
					String shownVal = ScratchCanvas.shorten(font, rawVal, Math.max(0, rightLimit - x));
					graphics.drawString(font, shownVal, x, textY, variableValueColor(variable), false);
				}

				if (hovered)
					setTooltip.accept(variableTooltip(variable, expanded));
			}
			y += ROW_HEIGHT;

			if (expanded) {
				int subTop = y;
				int subCount = Math.max(1, variable.entries().size());
				int subBottom = y + subCount * SUB_ROW_HEIGHT;
				drawSubGuide(graphics, view, subTop, subBottom);
				if (variable.entries().isEmpty()) {
					drawSubEmpty(graphics, font, view, y, contentRight);
					y += SUB_ROW_HEIGHT;
				} else {
					for (int i = 0; i < variable.entries().size(); i++) {
						VariableEntry entry = variable.entries().get(i);
						Rect subRow = new Rect(view.x() + SUB_INDENT_X, y, Math.max(1, contentRight - view.x() - SUB_INDENT_X - 1), SUB_ROW_HEIGHT);
						if (y + SUB_ROW_HEIGHT >= view.y() && y <= view.bottom()) {
							boolean subHover = state.allowTooltips() && view.contains(mouseX, mouseY) && subRow.contains(mouseX, mouseY);
							if (subHover)
								ScratchPanelArt.fill(graphics, subRow, HOVER_FILL);
							String prefix = variable.kind() == VariableKind.MAP
								? entry.key().getString() + " → "
								: (i + 1) + "  ";
							String val = entry.value().getString();
							int sy = subRow.centeredTextY(font);
							int pw = font.width(prefix);
							if (pw + 12 < subRow.width()) {
								graphics.drawString(font, prefix, subRow.x() + 1, sy,
									variable.kind() == VariableKind.MAP ? TEXT_LABEL : TEXT_MUTED, false);
								String shownVal = ScratchCanvas.shorten(font, val, subRow.width() - pw - 2);
								graphics.drawString(font, shownVal, subRow.x() + 1 + pw, sy, TEXT_PRIMARY, false);
								if (subHover && !shownVal.equals(val))
									setTooltip.accept(Component.literal(prefix + val));
							} else {
								String full = prefix + val;
								String shown = ScratchCanvas.shorten(font, full, subRow.width() - 2);
								graphics.drawString(font, shown, subRow.x() + 1, sy, TEXT_PRIMARY, false);
								if (subHover && !shown.equals(full))
									setTooltip.accept(Component.literal(full));
							}
						}
						y += SUB_ROW_HEIGHT;
					}
				}
				y += 1;
			}
		}
		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private static boolean isExpandable(Variable variable) {
		return variable.kind() == VariableKind.LIST || variable.kind() == VariableKind.MAP;
	}

	private static int kindColor(VariableKind kind) {
		return switch (kind) {
			case NUMBER -> 0xff59c059;
			case TEXT -> 0xffe6a23c;
			case BOOLEAN -> 0xff5cb1d6;
			case ITEM -> 0xffc99a5b;
			case LIST -> 0xffd96b43;
			case MAP -> 0xffa370f7;
		};
	}

	private static int variableValueColor(Variable variable) {
		if (variable.kind() == VariableKind.BOOLEAN) {
			String text = variable.value().getString().strip();
			boolean isTrue = text.equalsIgnoreCase("true") || text.equals(ScratchCanvas.text("boolean.true").getString());
			return isTrue ? COLOR_OK : COLOR_ERROR;
		}
		return variable.kind() == VariableKind.NUMBER ? TEXT_CYAN : TEXT_LABEL;
	}

	private static Component variableTooltip(Variable variable, boolean expanded) {
		Component kindLabel = text("data." + variable.kind().name().toLowerCase(Locale.ROOT));
		MutableComponent tip = Component.literal(variable.name()).withStyle(ChatFormatting.WHITE)
			.append(Component.literal(" · ").withStyle(ChatFormatting.DARK_GRAY))
			.append(kindLabel.copy().withStyle(ChatFormatting.AQUA));
		if (variable.kind() == VariableKind.LIST || variable.kind() == VariableKind.MAP) {
			tip.append("\n").append(text("terminal.variables.entries", variable.entries().size()).withStyle(ChatFormatting.GRAY));
			if (!variable.value().getString().isEmpty())
				tip.append("\n").append(variable.value().copy().withStyle(ChatFormatting.WHITE));
			tip.append("\n").append(text(expanded ? "terminal.click_collapse" : "terminal.click_expand").withStyle(ChatFormatting.DARK_GRAY));
		} else {
			tip.append("\n").append(variable.value().copy().withStyle(ChatFormatting.GRAY));
			if (variable.kind() == VariableKind.ITEM && !variable.itemReference().isEmpty()
				&& !variable.itemReference().equals(variable.value().getString())) {
				tip.append("\n").append(Component.literal(variable.itemReference()).withStyle(ChatFormatting.DARK_GRAY));
			}
		}
		return tip;
	}

	// =========================================================================
	// Tab 3: LINKS
	// =========================================================================

	private void renderLinks(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip) {
		Rect view = new Rect(body.x() + 2, body.y() + 2, body.width() - 4, Math.max(1, body.height() - 4));
		Snapshot snapshot = state.snapshot();
		ProgramState programs = state.programs();
		int maxPorts = programs.computers() * ComputerIO.INPUT_PORTS;
		int maxChannels = programs.computers() * ComputerIO.Channel.VALUES.length;
		int maxStock = programs.computers() * ComputerIO.STOCK_NETWORK_SLOTS;

		List<Integer> boundChannels = new ArrayList<>();
		for (int i = 0; i < snapshot.channels().size() && i < snapshot.wirelessNames().size(); i++)
			if (!snapshot.wirelessNames().get(i).isEmpty())
				boundChannels.add(i);

		List<Integer> boundStock = new ArrayList<>();
		for (int i = 0; i < snapshot.stockNames().size(); i++)
			if (!snapshot.stockNames().get(i).isEmpty())
				boundStock.add(i);

		boolean showStockSection = state.libraries().includesLogistics() || !boundStock.isEmpty() || snapshot.lastOrder() != OrderResult.NONE;

		int totalHeight = 1;
		// 1. Display Links
		totalHeight += SECTION_HEIGHT + 1;
		if (snapshot.inputPorts().isEmpty()) {
			totalHeight += SUB_ROW_HEIGHT;
		} else {
			for (InputPortInfo port : snapshot.inputPorts()) {
				totalHeight += ROW_HEIGHT;
				if (expandedPorts.contains(port.number()))
					totalHeight += Math.max(1, port.lines().size()) * SUB_ROW_HEIGHT + 1;
			}
		}
		// 2. Redstone Links
		totalHeight += SECTION_GAP + SECTION_HEIGHT + 1;
		totalHeight += boundChannels.isEmpty() ? SUB_ROW_HEIGHT : boundChannels.size() * REDSTONE_ROW_HEIGHT;
		// 3. Logistics Networks
		if (showStockSection) {
			totalHeight += SECTION_GAP + SECTION_HEIGHT + 1;
			totalHeight += boundStock.isEmpty() ? SUB_ROW_HEIGHT : boundStock.size() * ROW_HEIGHT;
			if (!boundStock.isEmpty() || snapshot.lastOrder() != OrderResult.NONE)
				totalHeight += ROW_HEIGHT;
		}

		lastScrollArea = view;
		lastViewportHeight = view.height();
		lastContentHeight = totalHeight;
		Scrollbar bar = scrollbar(view, totalHeight, view.height());
		scroll = Math.min(bar.limit(), scroll);

		int contentRight = bar.limit() > 0 ? view.right() - SCROLLBAR_GUTTER : view.right() - 2;
		int y = view.y() - scroll;

		enableScissor.accept(view);

		// 1. Display Links (显示链接器)
		y = drawSectionHeader(graphics, font, view, y, contentRight, AllBlocks.DISPLAY_LINK.asStack(),
			Component.translatable("block.create.display_link"), snapshot.inputPorts().size() + "/" + maxPorts, TEXT_MUTED).bottom() + 1;
		if (snapshot.inputPorts().isEmpty()) {
			drawMutedRow(graphics, font, view, y, contentRight, text("terminal.links.no_display_input"), state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += SUB_ROW_HEIGHT;
		} else {
			for (InputPortInfo port : snapshot.inputPorts()) {
				boolean expanded = expandedPorts.contains(port.number());
				Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
				if (y + ROW_HEIGHT >= view.y() && y <= view.bottom()) {
					boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
					if (hovered)
						ScratchPanelArt.fill(graphics, row, HOVER_FILL);
					int portNumber = port.number();
					clickZones.add(new ClickZone(clip(row, view), () -> toggle(expandedPorts, portNumber)));

					int textY = row.centeredTextY(font);
					int x = row.x() + 3;
					drawAccentBar(graphics, x, row, ACCENT_BRASS);
					x += 5;
					String badge = "#" + portNumber;
					graphics.drawString(font, badge, x, textY, TEXT_BRASS, false);
					x += font.width(badge) + 4;

					String countLabel = text("terminal.links.lines_short", port.lineCount()).getString() + (expanded ? " ▾" : " ▸");
					int countW = font.width(countLabel);
					graphics.drawString(font, countLabel, row.right() - 2 - countW, textY, TEXT_MUTED, false);

					int previewWidth = Math.max(0, row.right() - 6 - countW - x);
					String preview = firstNonEmptyLine(port.lines());
					if (preview.isEmpty())
						graphics.drawString(font, text("terminal.empty"), x, textY, TEXT_MUTED, false);
					else
						graphics.drawString(font, ScratchCanvas.shorten(font, preview, previewWidth), x, textY, TEXT_PRIMARY, false);

					if (hovered)
						setTooltip.accept(inputPortTooltip(port, expanded));
				}
				y += ROW_HEIGHT;

				if (expanded) {
					int subTop = y;
					int subCount = Math.max(1, port.lines().size());
					drawSubGuide(graphics, view, subTop, y + subCount * SUB_ROW_HEIGHT);
					if (port.lines().isEmpty()) {
						drawSubEmpty(graphics, font, view, y, contentRight);
						y += SUB_ROW_HEIGHT;
					} else {
						for (int lineIndex = 0; lineIndex < port.lines().size(); lineIndex++) {
							Rect subRow = new Rect(view.x() + SUB_INDENT_X, y, Math.max(1, contentRight - view.x() - SUB_INDENT_X - 1), SUB_ROW_HEIGHT);
							if (y + SUB_ROW_HEIGHT >= view.y() && y <= view.bottom()) {
								boolean subHover = state.allowTooltips() && view.contains(mouseX, mouseY) && subRow.contains(mouseX, mouseY);
								if (subHover)
									ScratchPanelArt.fill(graphics, subRow, HOVER_FILL);
								String content = port.lines().get(lineIndex);
								String prefix = (lineIndex + 1) + "  ";
								int sy = subRow.centeredTextY(font);
								int pw = font.width(prefix);
								graphics.drawString(font, prefix, subRow.x() + 1, sy, TEXT_MUTED, false);
								if (content.isEmpty()) {
									graphics.drawString(font, "—", subRow.x() + 1 + pw, sy, TEXT_FAINT, false);
								} else {
									String shown = ScratchCanvas.shorten(font, content, Math.max(0, subRow.width() - pw - 2));
									graphics.drawString(font, shown, subRow.x() + 1 + pw, sy, TEXT_CYAN, false);
									if (subHover && !shown.equals(content))
										setTooltip.accept(Component.literal(content));
								}
							}
							y += SUB_ROW_HEIGHT;
						}
					}
					y += 1;
				}
			}
		}

		y += SECTION_GAP;

		// 2. Redstone Links (无线红石信号终端)
		y = drawSectionHeader(graphics, font, view, y, contentRight, AllBlocks.REDSTONE_LINK.asStack(),
			Component.translatable("block.create.redstone_link"), boundChannels.size() + "/" + maxChannels, TEXT_MUTED).bottom() + 1;
		if (boundChannels.isEmpty()) {
			drawMutedRow(graphics, font, view, y, contentRight, text("terminal.links.no_redstone"), state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += SUB_ROW_HEIGHT;
		} else {
			for (int slot : boundChannels) {
				String name = snapshot.wirelessNames().get(slot);
				ChannelState channel = snapshot.channels().get(slot);
				Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), REDSTONE_ROW_HEIGHT);
				if (y + REDSTONE_ROW_HEIGHT >= view.y() && y <= view.bottom()) {
					boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
					if (hovered)
						ScratchPanelArt.fill(graphics, row, HOVER_FILL);

					int accentColor = channel.output() > 0 ? COLOR_RS_OUT
						: channel.input() > 0 ? COLOR_RS_IN : COLOR_RS_OFF;
					drawAccentBar(graphics, row.x() + 3, row, accentColor);

					int signalX = drawSignalReadout(graphics, font, row.right() - 2, y + 1, channel.input(), channel.output());
					int slotsWidth = 27;
					int slotX = Math.max(row.x() + 26, signalX - slotsWidth - 4);
					drawFrequencySlot(graphics, font, slotX, y + 1, channel.first());
					drawFrequencySlot(graphics, font, slotX + 14, y + 1, channel.second());

					int nameX = row.x() + 8;
					int nameWidth = Math.max(0, slotX - nameX - 3);
					graphics.drawString(font, ScratchCanvas.shorten(font, name, nameWidth), nameX, row.centeredTextY(font), TEXT_PRIMARY, false);

					if (hovered)
						setTooltip.accept(redstoneTooltip(name, channel));
				}
				y += REDSTONE_ROW_HEIGHT;
			}
		}

		// 3. Logistics Networks (物流网络)
		if (showStockSection) {
			y += SECTION_GAP;
			y = drawSectionHeader(graphics, font, view, y, contentRight, AllBlocks.STOCK_LINK.asStack(),
				text("terminal.links.logistics"), boundStock.size() + "/" + maxStock, TEXT_MUTED).bottom() + 1;
			if (boundStock.isEmpty()) {
				drawMutedRow(graphics, font, view, y, contentRight, text("terminal.links.no_stock"), state.allowTooltips(), mouseX, mouseY, setTooltip);
				y += SUB_ROW_HEIGHT;
			} else {
				for (int slot : boundStock) {
					String name = snapshot.stockNames().get(slot);
					StockStatus status = slot < snapshot.stockStatuses().size() ? snapshot.stockStatuses().get(slot) : StockStatus.AVAILABLE;
					Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
					if (y + ROW_HEIGHT >= view.y() && y <= view.bottom()) {
						boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
						if (hovered)
							ScratchPanelArt.fill(graphics, row, HOVER_FILL);
						int dotColor = stockStatusColor(status);
						drawAccentBar(graphics, row.x() + 3, row, dotColor);

						int textY = row.centeredTextY(font);
						Component statusLabel = stockStatusLabel(status);
						int maxStatusW = Math.max(24, (row.width() - 16) / 2);
						String shownStatus = ScratchCanvas.shorten(font, statusLabel.getString(), maxStatusW);
						int statusW = font.width(shownStatus);
						graphics.drawString(font, shownStatus, row.right() - 2 - statusW, textY, dotColor, false);

						int nameX = row.x() + 8;
						int nameWidth = Math.max(0, row.right() - 6 - statusW - nameX);
						graphics.drawString(font, ScratchCanvas.shorten(font, name, nameWidth), nameX, textY, TEXT_PRIMARY, false);

						if (hovered)
							setTooltip.accept(stockTooltip(name, status));
					}
					y += ROW_HEIGHT;
				}
			}
			if (!boundStock.isEmpty() || snapshot.lastOrder() != OrderResult.NONE) {
				Rect orderRow = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
				if (y + ROW_HEIGHT >= view.y() && y <= view.bottom()) {
					boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && orderRow.contains(mouseX, mouseY);
					if (hovered)
						ScratchPanelArt.fill(graphics, orderRow, HOVER_FILL);
					int resultColor = orderResultColor(snapshot.lastOrder());
					drawAccentBar(graphics, orderRow.x() + 3, orderRow, resultColor);
					Component prefix = text("terminal.links.last_order");
					Component result = snapshot.lastOrder().displayName();
					int textY = orderRow.centeredTextY(font);
					int px = orderRow.x() + 8;
					graphics.drawString(font, prefix, px, textY, TEXT_LABEL, false);
					px += font.width(prefix);
					String resultStr = result.getString();
					String shown = ScratchCanvas.shorten(font, resultStr, Math.max(0, orderRow.right() - 2 - px));
					graphics.drawString(font, shown, px, textY, resultColor, false);
					if (hovered && !shown.equals(resultStr))
						setTooltip.accept(prefix.copy().append(result));
				}
				y += ROW_HEIGHT;
			}
		}

		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private void drawFrequencySlot(GuiGraphics graphics, Font font, int x, int y, String reference) {
		Rect slot = new Rect(x, y, 12, 12);
		ScratchPanelArt.fill(graphics, slot, RECESS_FILL);
		graphics.renderOutline(slot.x(), slot.y(), slot.width(), slot.height(), RECESS_BORDER);
		ItemStack stack = reference.isEmpty() ? ItemStack.EMPTY : ComputerItemReference.read(reference, true);
		if (!stack.isEmpty())
			ScratchPanelArt.item(graphics, stack, x + 1, y + 1, 10);
		else
			graphics.drawString(font, "—", x + 3, slot.centeredTextY(font), TEXT_FAINT, false);
	}

	/** Draws compact receive/transmit power indicators aligned to rightX, returning left edge. */
	private int drawSignalReadout(GuiGraphics graphics, Font font, int rightX, int y, int input, int output) {
		String outStr = "↑" + output;
		String inStr = "↓" + input;
		int outW = Math.max(16, font.width(outStr));
		int inW = Math.max(16, font.width(inStr));
		int outX = rightX - outW;
		int inX = outX - 3 - inW;

		int inColor = input > 0 ? COLOR_RS_IN : COLOR_RS_OFF;
		int outColor = output > 0 ? COLOR_RS_OUT : COLOR_RS_OFF;
		graphics.drawString(font, inStr, inX, y + 1, inColor, false);
		graphics.drawString(font, outStr, outX, y + 1, outColor, false);
		drawPowerBar(graphics, inX, y + 10, inW, input, COLOR_RS_IN);
		drawPowerBar(graphics, outX, y + 10, outW, output, COLOR_RS_OUT);
		return inX;
	}

	private static void drawPowerBar(GuiGraphics graphics, int x, int y, int width, int power, int activeColor) {
		graphics.fill(x, y, x + width, y + 2, RECESS_FILL);
		if (power > 0) {
			int filled = Math.max(1, (int) Math.round(width * (power / 15.0)));
			graphics.fill(x, y, x + filled, y + 2, activeColor);
		}
	}

	private static String firstNonEmptyLine(List<String> lines) {
		for (String line : lines) {
			String trimmed = line.strip();
			if (!trimmed.isEmpty())
				return trimmed;
		}
		return "";
	}

	private static Component inputPortTooltip(InputPortInfo port, boolean expanded) {
		MutableComponent tip = Component.translatable("create_biotech.display_target.computer_input_port", port.number())
			.withStyle(ChatFormatting.WHITE);
		MutableComponent sourceLine = Component.translatable("create.display_link.reading_from").withStyle(ChatFormatting.GRAY)
			.append(" ");
		if (!port.sourceName().getString().isEmpty())
			sourceLine.append(port.sourceName().copy().withStyle(ChatFormatting.AQUA)).append(" ");
		sourceLine.append(Component.literal("(" + port.source().toShortString() + ")").withStyle(ChatFormatting.DARK_GRAY));
		tip.append("\n").append(sourceLine);
		tip.append("\n").append(text("terminal.links.lines_count", port.lineCount()).withStyle(ChatFormatting.GRAY));
		tip.append("\n").append(text(expanded ? "terminal.click_collapse" : "terminal.click_expand").withStyle(ChatFormatting.DARK_GRAY));
		return tip;
	}

	private static Component redstoneTooltip(String name, ChannelState channel) {
		Component first = channel.first().isEmpty() ? Component.literal("—") : ComputerItemReference.displayName(channel.first());
		Component second = channel.second().isEmpty() ? Component.literal("—") : ComputerItemReference.displayName(channel.second());
		return Component.literal(name).withStyle(ChatFormatting.WHITE)
			.append("\n").append(Component.translatable("create.logistics.firstFrequency").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
			.append(first.copy().withStyle(ChatFormatting.AQUA))
			.append("\n").append(Component.translatable("create.logistics.secondFrequency").withStyle(ChatFormatting.GRAY))
			.append(Component.literal(": ").withStyle(ChatFormatting.GRAY))
			.append(second.copy().withStyle(ChatFormatting.AQUA))
			.append("\n").append(text("terminal.links.redstone_power", channel.input(), channel.output()).withStyle(ChatFormatting.GRAY));
	}

	private static Component stockStatusLabel(StockStatus status) {
		return switch (status) {
			case AVAILABLE -> text("terminal.links.stock_available");
			case LOCKED -> Component.translatable("create.gui.stock_keeper.network_locked");
			case PROTECTED -> Component.translatable("create.logistically_linked.protected");
			case UNAVAILABLE, UNBOUND -> OrderResult.NETWORK_UNAVAILABLE.displayName();
		};
	}

	private static int stockStatusColor(StockStatus status) {
		return switch (status) {
			case AVAILABLE -> COLOR_OK;
			case LOCKED -> COLOR_WARN;
			case PROTECTED, UNAVAILABLE, UNBOUND -> COLOR_ERROR;
		};
	}

	private static Component stockTooltip(String name, StockStatus status) {
		MutableComponent tip = Component.literal(name).withStyle(ChatFormatting.WHITE)
			.append("\n").append(stockStatusLabel(status).copy().withStyle(
				status == StockStatus.AVAILABLE ? ChatFormatting.GREEN
					: status == StockStatus.LOCKED ? ChatFormatting.GOLD : ChatFormatting.RED));
		if (status == StockStatus.LOCKED || status == StockStatus.PROTECTED)
			tip.append("\n").append(text("terminal.links.stock_locked_hint").withStyle(ChatFormatting.GRAY));
		return tip;
	}

	private static int orderResultColor(OrderResult result) {
		return switch (result) {
			case NONE -> TEXT_MUTED;
			case PACKED -> COLOR_OK;
			case PARTIAL, COOLDOWN, PACKAGER_BUSY -> COLOR_WARN;
			case NOT_PACKED, INSUFFICIENT_STOCK, NETWORK_UNAVAILABLE, INVALID_ORDER, ORDER_TOO_LARGE -> COLOR_ERROR;
		};
	}

	// =========================================================================
	// Tab 4: INFO
	// =========================================================================

	private void renderInfo(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip) {
		Rect view = new Rect(body.x() + 2, body.y() + 2, body.width() - 4, Math.max(1, body.height() - 4));
		Snapshot snapshot = state.snapshot();
		ProgramState programs = state.programs();
		ComputerCatalog catalog = state.catalog();
		LibrarySet libraries = state.libraries();

		List<ComputerLibrary> unlocked = new ArrayList<>();
		List<ComputerLibrary> locked = new ArrayList<>();
		if (!libraries.all()) {
			for (ComputerLibrary library : catalog.libraries()) {
				if (libraries.contains(library.id()))
					unlocked.add(library);
				else
					locked.add(library);
			}
		}

		int pillAreaWidth = Math.max(40, view.width() - SCROLLBAR_GUTTER - 6);
		int pillRows = libraries.all() ? 1 : countPillRows(font, unlocked, pillAreaWidth);
		boolean multi = programs.computers() > 1 && !programs.units().isEmpty();
		boolean showTriggerRow = snapshot.status() == Status.RUNNING;
		int unitContentHeight = multi ? 36 : 3 * ROW_HEIGHT;

		int totalHeight = 1
			+ SECTION_HEIGHT + 1 + ROW_HEIGHT + (showTriggerRow ? ROW_HEIGHT : 0)
			+ SECTION_GAP + SECTION_HEIGHT + 1 + unitContentHeight
			+ SECTION_GAP + SECTION_HEIGHT + 2 + pillRows * PILL_ROW_STEP;
		if (!locked.isEmpty()) {
			totalHeight += 1 + ROW_HEIGHT;
			if (showLockedLibraries)
				totalHeight += locked.size() * SUB_ROW_HEIGHT + 1;
		}

		lastScrollArea = view;
		lastViewportHeight = view.height();
		lastContentHeight = totalHeight;
		Scrollbar bar = scrollbar(view, totalHeight, view.height());
		scroll = Math.min(bar.limit(), scroll);

		int contentRight = bar.limit() > 0 ? view.right() - SCROLLBAR_GUTTER : view.right() - 2;
		int y = view.y() - scroll;

		enableScissor.accept(view);

		// 1. Runtime (运行状态)
		String runtimeMeta = snapshot.status() == Status.RUNNING
			? text(snapshot.hasOperator() ? "terminal.info.trigger_player" : "terminal.info.trigger_redstone_short").getString()
			: "";
		y = drawSectionHeader(graphics, font, view, y, contentRight, Items.CLOCK.getDefaultInstance(),
			text("terminal.info.runtime"), runtimeMeta, snapshot.status() == Status.RUNNING && !snapshot.hasOperator() ? COLOR_WARN : TEXT_MUTED).bottom() + 1;

		Component runtimeSummary = runtimeSummaryText(snapshot);
		int runtimeColor = snapshot.status() == Status.RUNNING ? COLOR_OK
			: snapshot.status().isError() || snapshot.diagnostic() != null ? COLOR_ERROR : TEXT_PRIMARY;
		drawInfoAccentRow(graphics, font, view, y, contentRight, runtimeColor, runtimeSummary, runtimeColor,
			state.allowTooltips(), mouseX, mouseY, setTooltip);
		y += ROW_HEIGHT;

		if (showTriggerRow) {
			Component trigger = text(snapshot.hasOperator() ? "terminal.info.trigger_player" : "terminal.info.trigger_redstone");
			int triggerColor = snapshot.hasOperator() ? TEXT_LABEL : COLOR_WARN;
			drawInfoAccentRow(graphics, font, view, y, contentRight, snapshot.hasOperator() ? TEXT_MUTED : COLOR_WARN,
				trigger, triggerColor, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += ROW_HEIGHT;
		}

		y += SECTION_GAP;

		// 2. Computer / Merged group (能工智人)
		String unitMeta = multi
			? "#" + (programs.index() + 1) + "/" + programs.computers()
			: text(programs.mergeEnabled() ? "merge_on" : "merge_off").getString();
		y = drawSectionHeader(graphics, font, view, y, contentRight, CBBlocks.COMPUTER.get().asItem().getDefaultInstance(),
			Component.translatable("block.create_biotech.biocomputer"), unitMeta, multi ? TEXT_BRASS : TEXT_MUTED).bottom() + 1;

		int firstLine = programs.index() * ComputerIO.OUTPUT_LINES + 1;
		int lastLine = firstLine + ComputerIO.OUTPUT_LINES - 1;
		if (multi) {
			int availW = Math.max(20, contentRight - view.x() - 4);
			int mapW = Math.min(44, Math.max(28, availW / 3));
			Rect mapArea = new Rect(view.x() + 3, y + 1, mapW, 34);
			drawClusterMap(graphics, font, mapArea, programs, view, state.allowTooltips(), mouseX, mouseY, setTooltip);
			int textLeft = mapArea.right() + 5;
			int rightW = Math.max(20, contentRight - textLeft);
			drawInfoLine(graphics, font, view, textLeft, y, rightW, ROW_HEIGHT,
				text("terminal.info.cluster_unit", programs.computers(), programs.index() + 1), TEXT_BRASS,
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			drawInfoLine(graphics, font, view, textLeft, y + ROW_HEIGHT, rightW, ROW_HEIGHT,
				text("terminal.info.local_output", firstLine, lastLine), TEXT_PRIMARY,
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			drawInfoLine(graphics, font, view, textLeft, y + 2 * ROW_HEIGHT, rightW, ROW_HEIGHT,
				text("terminal.info.capacity_compact", programs.blockLimit(),
					programs.computers() * ComputerIO.INPUT_PORTS,
					programs.computers() * ComputerIO.Channel.VALUES.length,
					programs.computers() * ComputerIO.STOCK_NETWORK_SLOTS),
				TEXT_LABEL, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += unitContentHeight;
		} else {
			UnitInfo unit = programs.units().isEmpty() ? null : programs.units().getFirst();
			Component occupant = unit == null ? Component.translatable("entity.minecraft.villager.none") : unitOccupantLabel(unit);
			drawInfoAccentRow(graphics, font, view, y, contentRight, ACCENT_BRASS, occupant, TEXT_PRIMARY,
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			drawInfoAccentRow(graphics, font, view, y + ROW_HEIGHT, contentRight, DIVIDER,
				text("terminal.info.local_output_blocks", firstLine, lastLine, programs.blockLimit()), TEXT_LABEL,
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			drawInfoAccentRow(graphics, font, view, y + 2 * ROW_HEIGHT, contentRight, DIVIDER,
				text("io.capacity", ComputerIO.INPUT_PORTS, ComputerIO.Channel.VALUES.length, ComputerIO.STOCK_NETWORK_SLOTS),
				TEXT_LABEL, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += unitContentHeight;
		}

		y += SECTION_GAP;

		// 3. Libraries (积木库)
		String libMeta = libraries.all()
			? text("library.all").getString()
			: unlocked.size() + "/" + catalog.libraries().size();
		y = drawSectionHeader(graphics, font, view, y, contentRight, Items.BOOK.getDefaultInstance(),
			text("terminal.info.libraries_section"), libMeta, libraries.all() ? TEXT_BRASS : TEXT_MUTED).bottom() + 2;

		if (libraries.all()) {
			drawPill(graphics, font, view, view.x() + 4, y, text("library.all"), 0xff524322, TEXT_BRASS,
				null, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += PILL_ROW_STEP;
		} else {
			int px = view.x() + 4;
			int maxX = contentRight - 2;
			for (ComputerLibrary library : unlocked) {
				int pillW = font.width(library.label()) + 6;
				if (px > view.x() + 4 && px + pillW > maxX) {
					px = view.x() + 4;
					y += PILL_ROW_STEP;
				}
				boolean core = library.id().equals(ComputerLibrary.CORE);
				MutableComponent tip = library.label().copy().withStyle(ChatFormatting.WHITE);
				MutableComponent providers = library.providersLabel();
				if (providers != null)
					tip.append("\n").append(providers.withStyle(ChatFormatting.GRAY));
				drawPill(graphics, font, view, px, y, library.label(), core ? 0xff22384e : 0xff25453d,
					core ? TEXT_PRIMARY : 0xffb7f0d2, tip, state.allowTooltips(), mouseX, mouseY, setTooltip);
				px += pillW + 3;
			}
			y += PILL_ROW_STEP;
		}

		if (!locked.isEmpty()) {
			y += 1;
			Rect toggleRow = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
			if (y + ROW_HEIGHT >= view.y() && y <= view.bottom()) {
				boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && toggleRow.contains(mouseX, mouseY);
				if (hovered)
					ScratchPanelArt.fill(graphics, toggleRow, HOVER_FILL);
				clickZones.add(new ClickZone(clip(toggleRow, view), () -> showLockedLibraries = !showLockedLibraries));
				drawAccentBar(graphics, toggleRow.x() + 3, toggleRow, TEXT_FAINT);
				int textY = toggleRow.centeredTextY(font);
				String countBadge = locked.size() + (showLockedLibraries ? " ▾" : " ▸");
				int countW = font.width(countBadge);
				graphics.drawString(font, countBadge, toggleRow.right() - 2 - countW, textY, TEXT_MUTED, false);
				Component heading = text("terminal.info.locked_section");
				graphics.drawString(font, ScratchCanvas.shorten(font, heading.getString(), Math.max(0, toggleRow.right() - 6 - countW - (toggleRow.x() + 8))),
					toggleRow.x() + 8, textY, TEXT_LABEL, false);
			}
			y += ROW_HEIGHT;

			if (showLockedLibraries) {
				int subTop = y;
				drawSubGuide(graphics, view, subTop, y + locked.size() * SUB_ROW_HEIGHT);
				for (ComputerLibrary library : locked) {
					Rect subRow = new Rect(view.x() + SUB_INDENT_X, y, Math.max(1, contentRight - view.x() - SUB_INDENT_X - 1), SUB_ROW_HEIGHT);
					if (y + SUB_ROW_HEIGHT >= view.y() && y <= view.bottom()) {
						boolean subHover = state.allowTooltips() && view.contains(mouseX, mouseY) && subRow.contains(mouseX, mouseY);
						if (subHover)
							ScratchPanelArt.fill(graphics, subRow, HOVER_FILL);
						Component line = library.labelWithProviders();
						String full = line.getString();
						String shown = ScratchCanvas.shorten(font, full, subRow.width() - 2);
						graphics.drawString(font, shown, subRow.x() + 1, subRow.centeredTextY(font), TEXT_MUTED, false);
						if (subHover && !shown.equals(full))
							setTooltip.accept(line);
					}
					y += SUB_ROW_HEIGHT;
				}
				y += 1;
			}
		}

		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private void drawClusterMap(GuiGraphics graphics, Font font, Rect area, ProgramState programs, Rect view,
		boolean allowTooltips, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		if (area.bottom() < view.y() || area.y() > view.bottom())
			return;
		ScratchPanelArt.fill(graphics, area, RECESS_FILL);
		graphics.renderOutline(area.x(), area.y(), area.width(), area.height(), RECESS_BORDER);

		List<UnitInfo> units = programs.units();
		int minX = Integer.MAX_VALUE, maxX = Integer.MIN_VALUE;
		int minZ = Integer.MAX_VALUE, maxZ = Integer.MIN_VALUE;
		for (UnitInfo unit : units) {
			minX = Math.min(minX, unit.dx());
			maxX = Math.max(maxX, unit.dx());
			minZ = Math.min(minZ, unit.dz());
			maxZ = Math.max(maxZ, unit.dz());
		}
		int cols = Math.max(1, maxX - minX + 1);
		int rows = Math.max(1, maxZ - minZ + 1);
		int innerW = area.width() - 6;
		int innerH = area.height() - 6;
		int step = Math.clamp(Math.min(innerW / cols, innerH / rows), 3, 10);
		int cellSize = Math.max(2, step - 1);
		int gridW = cols * step - 1;
		int gridH = rows * step - 1;
		int originX = area.x() + (area.width() - gridW) / 2;
		int originY = area.y() + (area.height() - gridH) / 2;

		graphics.drawString(font, "N", area.x() + 2, area.y() + 1, 0x558eaac6, false);

		for (int i = 0; i < units.size(); i++) {
			UnitInfo unit = units.get(i);
			int cx = originX + (unit.dx() - minX) * step;
			int cy = originY + (unit.dz() - minZ) * step;
			Rect cell = new Rect(cx, cy, cellSize, cellSize);
			boolean isCurrent = i == programs.index();
			int fill = isCurrent ? ACCENT_BRASS : unit.creative() ? 0xff70549e : 0xff3d6285;
			ScratchPanelArt.fill(graphics, cell, fill);
			if (isCurrent)
				graphics.renderOutline(cell.x(), cell.y(), cell.width(), cell.height(), 0xfffff0b8);
			if (allowTooltips && view.contains(mouseX, mouseY) && cell.contains(mouseX, mouseY)) {
				int lineStart = i * ComputerIO.OUTPUT_LINES + 1;
				int lineEnd = lineStart + ComputerIO.OUTPUT_LINES - 1;
				MutableComponent tip = text(isCurrent ? "terminal.info.map_current" : "terminal.info.map_member", i + 1)
					.withStyle(isCurrent ? ChatFormatting.GOLD : ChatFormatting.WHITE)
					.append("\n").append(unitOccupantLabel(unit).copy().withStyle(ChatFormatting.AQUA))
					.append("\n").append(text("terminal.info.local_output", lineStart, lineEnd).withStyle(ChatFormatting.GRAY));
				setTooltip.accept(tip);
			}
		}
	}

	// =========================================================================
	// Shared Visual Primitives
	// =========================================================================

	private Rect drawSectionHeader(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		ItemStack icon, Component title, String meta, int metaColor) {
		Rect header = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), SECTION_HEIGHT);
		if (header.bottom() >= view.y() && header.y() <= view.bottom()) {
			ScratchPanelArt.fill(graphics, header, SECTION_FILL);
			graphics.fill(header.x(), header.bottom() - 1, header.right(), header.bottom(), SECTION_BORDER);
			ScratchPanelArt.item(graphics, icon, header.x() + 2, header.y() + 1, 10);
			int textY = header.centeredTextY(font);
			int titleX = header.x() + 14;
			int rightLimit = header.right() - 2;
			if (!meta.isEmpty()) {
				int maxMetaW = Math.max(20, (header.width() - 18) / 2);
				String shownMeta = ScratchCanvas.shorten(font, meta, maxMetaW);
				int metaW = font.width(shownMeta);
				graphics.drawString(font, shownMeta, rightLimit - metaW, textY, metaColor, false);
				rightLimit -= metaW + 4;
			}
			String shownTitle = ScratchCanvas.shorten(font, title.getString(), Math.max(0, rightLimit - titleX));
			graphics.drawString(font, shownTitle, titleX, textY, TEXT_BRASS, false);
		}
		return header;
	}

	private static void drawAccentBar(GuiGraphics graphics, int x, Rect row, int color) {
		graphics.fill(x, row.y() + 2, x + 2, row.bottom() - 2, color);
	}

	private static void drawSubGuide(GuiGraphics graphics, Rect view, int top, int bottom) {
		int y1 = Math.max(top, view.y());
		int y2 = Math.min(bottom, view.bottom());
		if (y2 > y1)
			graphics.fill(view.x() + SUB_GUIDE_X, y1, view.x() + SUB_GUIDE_X + 1, y2, GUIDE_LINE);
	}

	private static void drawSubEmpty(GuiGraphics graphics, Font font, Rect view, int y, int contentRight) {
		Rect subRow = new Rect(view.x() + SUB_INDENT_X, y, Math.max(1, contentRight - view.x() - SUB_INDENT_X - 1), SUB_ROW_HEIGHT);
		if (subRow.bottom() >= view.y() && subRow.y() <= view.bottom())
			graphics.drawString(font, text("terminal.empty"), subRow.x() + 1, subRow.centeredTextY(font), TEXT_MUTED, false);
	}

	private static void drawMutedRow(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		Component message, boolean allowTooltips, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		Rect row = new Rect(view.x() + 4, y, Math.max(1, contentRight - view.x() - 6), SUB_ROW_HEIGHT);
		if (row.bottom() < view.y() || row.y() > view.bottom())
			return;
		String raw = message.getString();
		String shown = ScratchCanvas.shorten(font, raw, row.width());
		graphics.drawString(font, shown, row.x(), row.centeredTextY(font), TEXT_MUTED, false);
		if (allowTooltips && !shown.equals(raw) && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY))
			setTooltip.accept(message);
	}

	private static void drawInfoAccentRow(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		int accentColor, Component label, int textColor, boolean allowTooltips, int mouseX, int mouseY,
		Consumer<Component> setTooltip) {
		Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
		if (row.bottom() < view.y() || row.y() > view.bottom())
			return;
		boolean hovered = allowTooltips && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
		if (hovered)
			ScratchPanelArt.fill(graphics, row, HOVER_FILL);
		drawAccentBar(graphics, row.x() + 3, row, accentColor);
		String raw = label.getString();
		int textX = row.x() + 8;
		String shown = ScratchCanvas.shorten(font, raw, Math.max(0, row.right() - 2 - textX));
		graphics.drawString(font, shown, textX, row.centeredTextY(font), textColor, false);
		if (hovered && !shown.equals(raw))
			setTooltip.accept(label);
	}

	private static void drawInfoLine(GuiGraphics graphics, Font font, Rect view, int x, int y, int width, int height,
		Component text, int color, boolean allowTooltips, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		Rect rect = new Rect(x, y, width, height);
		if (rect.bottom() < view.y() || rect.y() > view.bottom())
			return;
		String raw = text.getString();
		String shown = ScratchCanvas.shorten(font, raw, width);
		graphics.drawString(font, shown, x, rect.centeredTextY(font), color, false);
		if (allowTooltips && !shown.equals(raw) && view.contains(mouseX, mouseY) && rect.contains(mouseX, mouseY))
			setTooltip.accept(text);
	}

	private static void drawPill(GuiGraphics graphics, Font font, Rect view, int x, int y, Component label,
		int bgColor, int textColor, @Nullable Component tooltip, boolean allowTooltips, int mouseX, int mouseY,
		Consumer<Component> setTooltip) {
		int width = font.width(label) + 6;
		Rect pill = new Rect(x, y, width, PILL_HEIGHT);
		if (pill.bottom() < view.y() || pill.y() > view.bottom())
			return;
		ScratchPanelArt.fill(graphics, pill, bgColor);
		graphics.renderOutline(pill.x(), pill.y(), pill.width(), pill.height(), SECTION_BORDER);
		graphics.drawString(font, label, x + 3, pill.centeredTextY(font), textColor, false);
		if (allowTooltips && tooltip != null && view.contains(mouseX, mouseY) && pill.contains(mouseX, mouseY))
			setTooltip.accept(tooltip);
	}

	private static void drawEmptyHint(GuiGraphics graphics, Font font, Rect view, Component title, Component hint) {
		int x = view.x() + 5;
		int y = view.y() + 3;
		int maxW = Math.max(20, view.width() - 10);
		graphics.drawString(font, ScratchCanvas.shorten(font, title.getString(), maxW), x, y, TEXT_LABEL, false);
		y += SUB_ROW_HEIGHT + 2;
		for (FormattedCharSequence line : font.split(hint, maxW)) {
			if (y + font.lineHeight > view.bottom())
				break;
			graphics.drawString(font, line, x, y, TEXT_MUTED, false);
			y += SUB_ROW_HEIGHT;
		}
	}

	private static int countPillRows(Font font, List<ComputerLibrary> libraries, int maxWidth) {
		if (libraries.isEmpty())
			return 1;
		int rows = 1;
		int x = 0;
		for (ComputerLibrary library : libraries) {
			int w = font.width(library.label()) + 6;
			if (x > 0 && x + w > maxWidth) {
				rows++;
				x = 0;
			}
			x += w + 3;
		}
		return rows;
	}

	private static Component runtimeSummaryText(Snapshot snapshot) {
		if (snapshot.status() == Status.RUNNING) {
			if (snapshot.holdingOutputs())
				return text("terminal.info.holding_outputs");
			if (snapshot.activeScripts() == 0 && snapshot.eventListeners() > 0)
				return text("terminal.info.listening", snapshot.eventListeners());
			if (snapshot.eventListeners() > 0)
				return text("terminal.info.running_detail", snapshot.activeScripts(), snapshot.eventListeners());
		}
		return text("status." + snapshot.status().name().toLowerCase(Locale.ROOT));
	}

	private static Component unitOccupantLabel(UnitInfo unit) {
		if (unit.creative())
			return Component.translatable("block.create_biotech.creative_biocomputer");
		String prof = unit.profession();
		if (prof.isEmpty() || prof.equals("minecraft:none"))
			return Component.translatable("entity.minecraft.villager.none");
		ResourceLocation id = ResourceLocation.tryParse(prof);
		if (id == null)
			return Component.literal(prof);
		String key = id.getNamespace().equals("minecraft") ? id.getPath() : id.getNamespace() + "." + id.getPath();
		return Component.translatableWithFallback("entity.minecraft.villager." + key, key);
	}

	private static Rect clip(Rect rect, Rect bounds) {
		int x1 = Math.max(rect.x(), bounds.x());
		int y1 = Math.max(rect.y(), bounds.y());
		int x2 = Math.min(rect.right(), bounds.right());
		int y2 = Math.min(rect.bottom(), bounds.bottom());
		return new Rect(x1, y1, Math.max(0, x2 - x1), Math.max(0, y2 - y1));
	}

	private static <T> void toggle(Set<T> set, T key) {
		if (!set.remove(key))
			set.add(key);
	}
}
