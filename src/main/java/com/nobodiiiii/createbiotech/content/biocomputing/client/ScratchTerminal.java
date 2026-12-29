package com.nobodiiiii.createbiotech.content.biocomputing.client;

import static com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchCanvas.text;
import static com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.CONSOLE_ICON_SIZE;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerCatalog;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerItemReference;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerLibrary.LibrarySet;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.ProgramState;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.UnitInfo;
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
import net.minecraft.Util;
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
	private static final int MIN_STATUS_CHARACTERS = 4;
	private static final int SCROLL_STEP = 14;
	private static final int BANNER_HEIGHT = 14;
	private static final int ROW_HEIGHT = 12;
	private static final int SECTION_HEIGHT = ROW_HEIGHT + 1; // Bottom divider is outside the content row.
	private static final int SECTION_GAP = 3;
	private static final int SUB_ROW_HEIGHT = 11;
	private static final int REDSTONE_ROW_HEIGHT = 14;
	private static final int FREQUENCY_SLOT_SIZE = CONSOLE_ICON_SIZE + 2;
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
				case VARIABLES -> Items.PAPER.getDefaultInstance();
				case LINKS -> AllBlocks.REDSTONE_LINK.asStack();
				case INFO -> CBBlocks.COMPUTER.get().asItem().getDefaultInstance();
			};
		}
	}

	record Banner(Component message, boolean error, boolean locatable, int index, int count) {
		Banner(Component message, boolean error, boolean locatable) {
			this(message, error, locatable, 0, 1);
		}
	}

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
	private boolean showClusterUnits;
	private boolean showLockedLibraries;
	private final List<ClickZone> clickZones = new ArrayList<>();
	private IntConsumer locateHandler = direction -> {};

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
		String raw = state.statusShort().getString();
		String label = ScratchCanvas.shorten(font, raw, area.width());
		// The ellipsis added by shorten does not count toward the four visible characters.
		if (!label.equals(raw) && label.codePointCount(0, label.length()) <= MIN_STATUS_CHARACTERS) {
			int end = Util.offsetByCodepoints(raw, 0, MIN_STATUS_CHARACTERS);
			label = end == raw.length() ? raw : raw.substring(0, end) + "…";
		}
		int textWidth = font.width(label);
		int width = Math.min(area.width(), textWidth);
		statusBadge = new Rect(area.right() - width, area.y(), width, area.height());
		boolean hovered = state.allowTooltips() && statusBadge.contains(mouseX, mouseY);
		if (hovered && state.canLocateProblem())
			ScratchPanelArt.fill(graphics, statusBadge.inflate(1), HOVER_FILL);
		graphics.pose().pushPose();
		graphics.pose().translate(statusBadge.x(), statusBadge.centeredTextY(font), 0);
		if (textWidth > width)
			graphics.pose().scale(width / (float) textWidth, 1, 1);
		graphics.drawString(font, label, 0, 0, state.statusColor(), true);
		graphics.pose().popPose();
		if (hovered) {
			MutableComponent tip = state.statusFull().copy();
			if (state.canLocateProblem())
				tip.append("\n").append(text("terminal.locate_hint").withStyle(ChatFormatting.GRAY));
			if (!label.equals(state.statusFull().getString()) || state.canLocateProblem())
				setTooltip.accept(tip);
		}
	}

	void renderBody(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip, IntConsumer onLocateProblem) {
		clickZones.clear();
		locateHandler = onLocateProblem;
		switch (mode) {
			case OUTPUT -> renderOutput(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
			case VARIABLES -> renderVariables(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
			case LINKS -> renderLinks(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
			case INFO -> renderInfo(graphics, font, body, state, mouseX, mouseY, enableScissor, disableScissor, setTooltip);
		}
	}

	boolean mouseClicked(double mouseX, double mouseY, State state) {
		if (state.canLocateProblem() && statusBadge.contains(mouseX, mouseY)) {
			locateHandler.accept(0);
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
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip) {
		int top = body.y() + 2;
		Banner banner = state.banner();
		if (banner != null && body.height() > BANNER_HEIGHT + SECTION_HEIGHT + 12) {
			Rect bar = new Rect(body.x() + 3, top, body.width() - 6, BANNER_HEIGHT);
			drawBanner(graphics, font, bar, banner, state.allowTooltips(), mouseX, mouseY, setTooltip);
			top = bar.bottom() + 2;
		}

		// Pinned section header matching all other tabs
		ProgramState programs = state.programs();
		List<Component> lines = state.snapshot().output();
		boolean liveOutput = state.snapshot().liveOutput();
		int maxLines = programs.capacity().outputLines();
		// An inspector without output ports borrows just the shared diagnostics and navigation.
		if (maxLines == 0) return;
		Rect fullArea = new Rect(body.x() + 2, top, body.width() - 4, Math.max(1, body.bottom() - top - 2));
		int headerRight = fullArea.right() - 1;
		Rect headerRect = drawSectionHeader(graphics, font, fullArea, top, headerRight,
			AllBlocks.DISPLAY_BOARD.asStack(), text(liveOutput ? "terminal.output.current" : "terminal.output.last"),
			lines.size() + "/" + maxLines, TEXT_MUTED);

		Rect view = new Rect(fullArea.x(), headerRect.bottom() + 1, fullArea.width(), Math.max(1, fullArea.bottom() - headerRect.bottom() - 1));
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
		graphics.fill(dividerX, view.y(), dividerX + 1, view.bottom() - 1, DIVIDER);
		for (int i = 0; i < lines.size(); i++) {
			int y = view.y() + 1 + i * ROW_HEIGHT - offsetY;
			if (y + ROW_HEIGHT < view.y() || y > view.bottom())
				continue;
			Rect fullRow = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
			boolean hovered = state.allowTooltips() && view.contains(mouseX, mouseY) && fullRow.contains(mouseX, mouseY);
			if (hovered)
				ScratchPanelArt.fill(graphics, fullRow, HOVER_FILL);
			int textY = fullRow.centeredTextY(font);
			String num = Integer.toString(i + 1);
			graphics.drawString(font, num, dividerX - 3 - font.width(num), textY, TEXT_MUTED, false);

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
		if (liveOutput && scroll == 0 && afterLastY + font.lineHeight <= view.bottom()) {
			int cursorColor = state.snapshot().holdingOutputs() ? TEXT_CYAN : TEXT_LABEL;
			graphics.fill(textX, afterLastY + 2, textX + 4, afterLastY + font.lineHeight, cursorColor);
		}
		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private void drawBanner(GuiGraphics graphics, Font font, Rect bar, Banner banner, boolean allowTooltips,
		int mouseX, int mouseY, Consumer<Component> setTooltip) {
		int bg = banner.error() ? 0x458c2424 : 0x3d7d5c18;
		int border = banner.error() ? 0xbbe86560 : 0xbbd6a947;
		int textColor = banner.error() ? 0xffffc0bc : 0xffffe5a8;
		ScratchPanelArt.fill(graphics, bar, bg);
		graphics.renderOutline(bar.x(), bar.y(), bar.width(), bar.height(), border);

		int rightEdge = bar.right() - 3;
		boolean hovered = allowTooltips && bar.contains(mouseX, mouseY);
		if (banner.locatable()) {
			if (banner.count() > 1) {
				String position = (banner.index() + 1) + "/" + banner.count();
				// Keep both arrows stationary when the current position changes digit count.
				int width = font.width(banner.count() + "/" + banner.count());
				Rect next = new Rect(rightEdge - 13, bar.y() + 1, 13, bar.height() - 2);
				Rect previous = new Rect(next.x() - width - 19, next.y(), 13, next.height());
				graphics.drawString(font, position, next.x() - 3 - font.width(position), bar.centeredTextY(font), textColor, false);
				for (int direction = -1; direction <= 1; direction += 2) {
					Rect button = direction < 0 ? previous : next;
					boolean over = hovered && button.contains(mouseX, mouseY);
					locateButton(graphics, font, button, direction < 0 ? "<" : ">", over, textColor, direction);
					if (over) {
						setTooltip.accept(text(direction < 0 ? "terminal.previous_error" : "terminal.next_error"));
						hovered = false;
					}
				}
				rightEdge = previous.x() - 3;
			} else {
				String label = text("terminal.locate").getString();
				int width = font.width(label) + 6;
				if (width + 24 < bar.width()) {
					Rect button = new Rect(rightEdge - width, bar.y() + 1, width, bar.height() - 2);
					locateButton(graphics, font, button, label, hovered && button.contains(mouseX, mouseY), textColor, 0);
					rightEdge = button.x() - 3;
				}
			}
			// The arrows take precedence, and the message or counter re-centers the current target.
			clickZones.add(new ClickZone(bar, () -> locateHandler.accept(0)));
		}

		int textY = bar.centeredTextY(font);
		graphics.drawString(font, "!", bar.x() + 4, textY, banner.error() ? COLOR_ERROR : COLOR_WARN, true);
		int msgX = bar.x() + 11;
		String raw = banner.message().getString();
		String shown = ScratchCanvas.shorten(font, raw, Math.max(0, rightEdge - msgX));
		graphics.drawString(font, shown, msgX, textY, textColor, false);
		if (hovered) {
			MutableComponent tip = banner.message().copy();
			if (banner.locatable())
				tip.append("\n").append(text("terminal.locate_hint").withStyle(ChatFormatting.GRAY));
			setTooltip.accept(tip);
		}
	}

	private void locateButton(GuiGraphics graphics, Font font, Rect button, String label, boolean hovered, int color, int direction) {
		ScratchPanelArt.fill(graphics, button, hovered ? 0x88ffffff : 0x33ffffff);
		graphics.drawString(font, label, button.x() + (button.width() - font.width(label)) / 2, button.centeredTextY(font),
			hovered ? 0xffffffff : color, false);
		clickZones.add(new ClickZone(button, () -> locateHandler.accept(direction)));
	}

	// =========================================================================
	// Tab 2: VARIABLES
	// =========================================================================

	private void renderVariables(GuiGraphics graphics, Font font, Rect body, State state, int mouseX, int mouseY,
		Consumer<Rect> enableScissor, Runnable disableScissor, Consumer<Component> setTooltip) {
		Rect fullArea = new Rect(body.x() + 2, body.y() + 2, body.width() - 4, Math.max(1, body.height() - 4));
		List<Variable> variables = state.snapshot().variables();
		int count = variables.size();
		Rect headerRect = drawSectionHeader(graphics, font, fullArea, fullArea.y(), fullArea.right() - 1,
			Mode.VARIABLES.icon(), text("variables"), Integer.toString(count), TEXT_MUTED);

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
						ScratchPanelArt.rowItem(graphics, stack, row, x, CONSOLE_ICON_SIZE);
						x += CONSOLE_ICON_SIZE + 2;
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
		int maxPorts = programs.capacity().inputPorts();
		int maxChannels = programs.capacity().wirelessChannels();
		int maxStock = programs.capacity().stockNetworkSlots();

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
					String portName = Integer.toString(portNumber);
					String countLabel = text("terminal.links.lines_short", port.lineCount()).getString() + (expanded ? " ▾" : " ▸");
					int countW = font.width(countLabel);
					int rightLimit = row.right() - 2 - countW;
					graphics.drawString(font, countLabel, rightLimit, textY, TEXT_MUTED, false);
					rightLimit -= 4;

					int nameW = font.width(portName);
					String shownName = ScratchCanvas.shorten(font, portName, Math.max(0, rightLimit - x));
					graphics.drawString(font, shownName, x, textY, TEXT_PRIMARY, false);
					int previewX = x + Math.min(nameW, rightLimit - x);
					if (!expanded && rightLimit - previewX > 16) {
						String preview = firstNonEmptyLine(port.lines());
						String sep = " · ";
						graphics.drawString(font, sep, previewX, textY, TEXT_MUTED, false);
						previewX += font.width(sep);
						if (preview.isEmpty())
							graphics.drawString(font, text("terminal.empty"), previewX, textY, TEXT_MUTED, false);
						else
							graphics.drawString(font, ScratchCanvas.shorten(font, preview, Math.max(0, rightLimit - previewX)),
								previewX, textY, TEXT_LABEL, false);
					}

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

					int textY = row.centeredTextY(font);
					int signalX = drawSignalReadout(graphics, font, row.right() - 2, textY, channel.input(), channel.output());
					int slotStep = FREQUENCY_SLOT_SIZE + 2;
					int slotX = Math.max(row.x() + 26, signalX - slotStep - FREQUENCY_SLOT_SIZE - 5);
					drawFrequencySlot(graphics, font, row, slotX, channel.first());
					drawFrequencySlot(graphics, font, row, slotX + slotStep, channel.second());

					int nameX = row.x() + 8;
					int nameWidth = Math.max(0, slotX - nameX - 3);
					graphics.drawString(font, ScratchCanvas.shorten(font, name, nameWidth), nameX, textY, TEXT_PRIMARY, false);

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
				int resultColor = orderResultColor(snapshot.lastOrder());
				drawKeyValueRow(graphics, font, view, y, contentRight, resultColor,
					text("terminal.links.last_order"), TEXT_LABEL,
					snapshot.lastOrder().displayName(), resultColor,
					null, state.allowTooltips(), mouseX, mouseY, setTooltip);
				y += ROW_HEIGHT;
			}
		}

		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	private void drawFrequencySlot(GuiGraphics graphics, Font font, Rect row, int x, String reference) {
		Rect slot = new Rect(x, row.centeredY(FREQUENCY_SLOT_SIZE), FREQUENCY_SLOT_SIZE, FREQUENCY_SLOT_SIZE);
		ScratchPanelArt.fill(graphics, slot, RECESS_FILL);
		graphics.renderOutline(slot.x(), slot.y(), slot.width(), slot.height(), RECESS_BORDER);
		ItemStack stack = reference.isEmpty() ? ItemStack.EMPTY : ComputerItemReference.read(reference, true);
		if (!stack.isEmpty()) {
			ScratchPanelArt.rowItem(graphics, stack, slot, slot.x() + (slot.width() - CONSOLE_ICON_SIZE) / 2, CONSOLE_ICON_SIZE);
		} else {
			int dashX = slot.x() + (slot.width() - font.width("—")) / 2;
			graphics.drawString(font, "—", dashX, slot.centeredTextY(font), TEXT_FAINT, false);
		}
	}

	/** Draws compact receive/transmit power indicators aligned to rightX, returning left edge. */
	private int drawSignalReadout(GuiGraphics graphics, Font font, int rightX, int textY, int input, int output) {
		String outStr = "↑" + output;
		String inStr = "↓" + input;
		int outW = Math.max(16, font.width(outStr));
		int inW = Math.max(16, font.width(inStr));
		int outX = rightX - outW;
		int inX = outX - 3 - inW;

		int inColor = input > 0 ? COLOR_RS_IN : COLOR_RS_OFF;
		int outColor = output > 0 ? COLOR_RS_OUT : COLOR_RS_OFF;
		graphics.drawString(font, inStr, inX, textY, inColor, false);
		graphics.drawString(font, outStr, outX, textY, outColor, false);
		int barY = textY + font.lineHeight;
		drawPowerBar(graphics, inX, barY, inW, input, COLOR_RS_IN);
		drawPowerBar(graphics, outX, barY, outW, output, COLOR_RS_OUT);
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
			case PARTIAL, PACKAGER_BUSY -> COLOR_WARN;
			case NOT_PACKED, INSUFFICIENT_STOCK, NETWORK_UNAVAILABLE, INVALID_ORDER -> COLOR_ERROR;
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

		boolean multi = programs.computers() > 1 && !programs.units().isEmpty();
		boolean showRunningRow = snapshot.status() == Status.RUNNING;
		int unitRows = 3 + (showRunningRow ? 1 : 0);
		int unitSubHeight = multi && showClusterUnits ? programs.units().size() * SUB_ROW_HEIGHT + 1 : 0;
		int libRows = libraries.all() ? 1 : unlocked.size();

		int totalHeight = 1
			+ SECTION_HEIGHT + 1 + unitRows * ROW_HEIGHT + unitSubHeight
			+ SECTION_GAP + SECTION_HEIGHT + 1 + libRows * ROW_HEIGHT;
		if (!locked.isEmpty()) {
			totalHeight += ROW_HEIGHT;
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

		// 1. Intelligent Artificer (能工智人)
		String modeMeta = text(programs.mergeEnabled() ? "merge_on" : "merge_off").getString();
		y = drawSectionHeader(graphics, font, view, y, contentRight, CBBlocks.COMPUTER.get().asItem().getDefaultInstance(),
			Component.translatable("block.create_biotech.biocomputer"), modeMeta,
			programs.mergeEnabled() ? TEXT_BRASS : TEXT_MUTED).bottom() + 1;

		// Row 1: Villager (single) or Merged Units (multi, expandable)
		if (multi) {
			Component unitVal = text("terminal.info.unit_position", programs.index() + 1, programs.computers())
				.append(showClusterUnits ? " ▾" : " ▸");
			Rect row = drawKeyValueRow(graphics, font, view, y, contentRight, ACCENT_BRASS,
				text("terminal.info.units"), TEXT_LABEL, unitVal, TEXT_BRASS,
				text(showClusterUnits ? "terminal.click_collapse" : "terminal.click_expand"),
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			if (row.bottom() >= view.y() && row.y() <= view.bottom())
				clickZones.add(new ClickZone(clip(row, view), () -> showClusterUnits = !showClusterUnits));
			y += ROW_HEIGHT;

			if (showClusterUnits) {
				List<UnitInfo> units = programs.units();
				drawSubGuide(graphics, view, y, y + units.size() * SUB_ROW_HEIGHT);
				for (int i = 0; i < units.size(); i++) {
					UnitInfo unit = units.get(i);
					boolean isCurrent = i == programs.index();
					Component left = Component.literal((i + 1) + "  ").append(unitOccupantLabel(unit));
					Component right = isCurrent ? text("terminal.info.this_unit") : Component.empty();
					MutableComponent tip = text(isCurrent ? "terminal.info.map_current" : "terminal.info.map_member", i + 1)
						.withStyle(isCurrent ? ChatFormatting.GOLD : ChatFormatting.WHITE)
						.append("\n").append(unitOccupantLabel(unit).copy().withStyle(ChatFormatting.AQUA));
					drawSubKeyValueRow(graphics, font, view, y, contentRight,
						left, isCurrent ? TEXT_BRASS : TEXT_PRIMARY,
						right, TEXT_BRASS,
						tip, state.allowTooltips(), mouseX, mouseY, setTooltip);
					y += SUB_ROW_HEIGHT;
				}
				y += 1;
			}
		} else {
			UnitInfo unit = programs.units().isEmpty() ? null : programs.units().getFirst();
			Component occupant = unit == null ? Component.translatable("entity.minecraft.villager.none") : unitOccupantLabel(unit);
			drawKeyValueRow(graphics, font, view, y, contentRight, ACCENT_BRASS,
				text("terminal.info.villager"), TEXT_LABEL, occupant, TEXT_PRIMARY,
				null, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += ROW_HEIGHT;
		}

		// Row 2: Block limit
		drawKeyValueRow(graphics, font, view, y, contentRight, DIVIDER,
			text("terminal.info.block_limit"), TEXT_LABEL,
			Component.literal(Integer.toString(programs.blockLimit())), TEXT_PRIMARY,
			null, state.allowTooltips(), mouseX, mouseY, setTooltip);
		y += ROW_HEIGHT;

		// Row 3: Port / output / link slot capacity
		int portCap = programs.capacity().inputPorts();
		int outputCap = programs.capacity().outputLines();
		int channelCap = programs.capacity().wirelessChannels();
		int stockCap = programs.capacity().stockNetworkSlots();
		int totalCap = portCap + outputCap + channelCap + stockCap;
		drawKeyValueRow(graphics, font, view, y, contentRight, DIVIDER,
			text("terminal.info.io_limit"), TEXT_LABEL,
			Component.literal(Integer.toString(totalCap)), TEXT_PRIMARY,
			text("terminal.info.io_limit_tooltip", portCap, outputCap, channelCap, stockCap),
			state.allowTooltips(), mouseX, mouseY, setTooltip);
		y += ROW_HEIGHT;

		// Row 5 (running only): runtime activity & trigger source
		if (showRunningRow) {
			boolean redstone = !snapshot.hasOperator();
			Component runVal = redstone
				? text("terminal.info.trigger_redstone_short")
				: runtimeSummaryText(snapshot);
			MutableComponent runTip = runtimeSummaryText(snapshot).copy().withStyle(ChatFormatting.WHITE)
				.append("\n").append(text(redstone ? "terminal.info.trigger_redstone" : "terminal.info.trigger_player")
					.withStyle(redstone ? ChatFormatting.GOLD : ChatFormatting.GRAY));
			drawKeyValueRow(graphics, font, view, y, contentRight, redstone ? COLOR_WARN : COLOR_OK,
				text("terminal.info.runtime"), TEXT_LABEL,
				runVal, redstone ? COLOR_WARN : COLOR_OK,
				runTip, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += ROW_HEIGHT;
		}

		y += SECTION_GAP;

		// 2. Libraries (积木库)
		String libMeta = libraries.all()
			? text("library.all").getString()
			: unlocked.size() + "/" + catalog.libraries().size();
		y = drawSectionHeader(graphics, font, view, y, contentRight, Items.BOOK.getDefaultInstance(),
			text("terminal.info.libraries_section"), libMeta, libraries.all() ? TEXT_BRASS : TEXT_MUTED).bottom() + 1;

		if (libraries.all()) {
			drawKeyValueRow(graphics, font, view, y, contentRight, ACCENT_BRASS,
				text("library.all"), TEXT_BRASS,
				Component.translatable("block.create_biotech.creative_biocomputer"), TEXT_MUTED,
				null, state.allowTooltips(), mouseX, mouseY, setTooltip);
			y += ROW_HEIGHT;
		} else {
			for (ComputerLibrary library : unlocked) {
				boolean core = library.id().equals(ComputerLibrary.CORE);
				MutableComponent providers = library.providersLabel();
				Component right = providers == null ? Component.empty() : providers;
				MutableComponent tip = library.label().copy().withStyle(ChatFormatting.WHITE);
				if (providers != null)
					tip.append("\n").append(providers.copy().withStyle(ChatFormatting.GRAY));
				drawKeyValueRow(graphics, font, view, y, contentRight, core ? TEXT_LABEL : COLOR_OK,
					library.label(), TEXT_PRIMARY, right, TEXT_MUTED,
					providers == null ? null : tip, state.allowTooltips(), mouseX, mouseY, setTooltip);
				y += ROW_HEIGHT;
			}
		}

		if (!locked.isEmpty()) {
			String countBadge = locked.size() + (showLockedLibraries ? " ▾" : " ▸");
			Rect toggleRow = drawKeyValueRow(graphics, font, view, y, contentRight, TEXT_FAINT,
				text("terminal.info.locked_section"), TEXT_LABEL,
				Component.literal(countBadge), TEXT_MUTED,
				text(showLockedLibraries ? "terminal.click_collapse" : "terminal.click_expand"),
				state.allowTooltips(), mouseX, mouseY, setTooltip);
			if (toggleRow.bottom() >= view.y() && toggleRow.y() <= view.bottom())
				clickZones.add(new ClickZone(clip(toggleRow, view), () -> showLockedLibraries = !showLockedLibraries));
			y += ROW_HEIGHT;

			if (showLockedLibraries) {
				drawSubGuide(graphics, view, y, y + locked.size() * SUB_ROW_HEIGHT);
				for (ComputerLibrary library : locked) {
					MutableComponent providers = library.providersLabel();
					Component right = providers == null ? Component.empty() : providers;
					drawSubKeyValueRow(graphics, font, view, y, contentRight,
						library.label(), TEXT_LABEL, right, TEXT_MUTED,
						library.labelWithProviders(), state.allowTooltips(), mouseX, mouseY, setTooltip);
					y += SUB_ROW_HEIGHT;
				}
				y += 1;
			}
		}

		disableScissor.run();
		bar.render(graphics, mouseX, mouseY);
	}

	// =========================================================================
	// Shared Visual Primitives
	// =========================================================================

	private Rect drawSectionHeader(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		ItemStack icon, Component title, String meta, int metaColor) {
		Rect header = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), SECTION_HEIGHT);
		if (header.bottom() >= view.y() && header.y() <= view.bottom()) {
			ScratchPanelArt.fill(graphics, header, SECTION_FILL);
			Rect row = new Rect(header.x(), header.y(), header.width(), ROW_HEIGHT);
			graphics.fill(header.x(), row.bottom(), header.right(), header.bottom(), SECTION_BORDER);
			ScratchPanelArt.rowItem(graphics, icon, row, row.x() + 2, CONSOLE_ICON_SIZE);
			int textY = row.centeredTextY(font);
			int titleX = row.x() + CONSOLE_ICON_SIZE + 4;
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

	private static Rect drawKeyValueRow(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		int accentColor, Component left, int leftColor, Component right, int rightColor,
		@Nullable Component tooltip, boolean allowTooltips, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		Rect row = new Rect(view.x() + 1, y, Math.max(1, contentRight - view.x() - 1), ROW_HEIGHT);
		if (row.bottom() < view.y() || row.y() > view.bottom())
			return row;
		boolean hovered = allowTooltips && view.contains(mouseX, mouseY) && row.contains(mouseX, mouseY);
		if (hovered)
			ScratchPanelArt.fill(graphics, row, HOVER_FILL);
		drawAccentBar(graphics, row.x() + 3, row, accentColor);

		int textY = row.centeredTextY(font);
		int leftX = row.x() + 8;
		String rawLeft = left.getString();
		String rawRight = right.getString();
		int rightLimit = row.right() - 2;
		boolean truncated = false;
		if (!rawRight.isEmpty()) {
			int maxRightW = Math.max(24, (row.width() - 14) * 3 / 5);
			String shownRight = ScratchCanvas.shorten(font, rawRight, maxRightW);
			truncated |= !shownRight.equals(rawRight);
			int rightW = font.width(shownRight);
			graphics.drawString(font, shownRight, rightLimit - rightW, textY, rightColor, false);
			rightLimit -= rightW + 4;
		}
		String shownLeft = ScratchCanvas.shorten(font, rawLeft, Math.max(0, rightLimit - leftX));
		truncated |= !shownLeft.equals(rawLeft);
		graphics.drawString(font, shownLeft, leftX, textY, leftColor, false);
		if (hovered) {
			if (tooltip != null)
				setTooltip.accept(tooltip);
			else if (truncated)
				setTooltip.accept(rawRight.isEmpty() ? left : left.copy().append(" · ").append(right));
		}
		return row;
	}

	private static void drawSubKeyValueRow(GuiGraphics graphics, Font font, Rect view, int y, int contentRight,
		Component left, int leftColor, Component right, int rightColor, @Nullable Component tooltip,
		boolean allowTooltips, int mouseX, int mouseY, Consumer<Component> setTooltip) {
		Rect subRow = new Rect(view.x() + SUB_INDENT_X, y, Math.max(1, contentRight - view.x() - SUB_INDENT_X - 1), SUB_ROW_HEIGHT);
		if (subRow.bottom() < view.y() || subRow.y() > view.bottom())
			return;
		boolean hovered = allowTooltips && view.contains(mouseX, mouseY) && subRow.contains(mouseX, mouseY);
		if (hovered)
			ScratchPanelArt.fill(graphics, subRow, HOVER_FILL);
		int sy = subRow.centeredTextY(font);
		String rawLeft = left.getString();
		String rawRight = right.getString();
		int rightLimit = subRow.right() - 2;
		boolean truncated = false;
		if (!rawRight.isEmpty()) {
			int maxRightW = Math.max(20, subRow.width() / 2);
			String shownRight = ScratchCanvas.shorten(font, rawRight, maxRightW);
			truncated |= !shownRight.equals(rawRight);
			int rightW = font.width(shownRight);
			graphics.drawString(font, shownRight, rightLimit - rightW, sy, rightColor, false);
			rightLimit -= rightW + 4;
		}
		String shownLeft = ScratchCanvas.shorten(font, rawLeft, Math.max(0, rightLimit - (subRow.x() + 1)));
		truncated |= !shownLeft.equals(rawLeft);
		graphics.drawString(font, shownLeft, subRow.x() + 1, sy, leftColor, false);
		if (hovered) {
			if (tooltip != null && (truncated || !rawRight.isEmpty()))
				setTooltip.accept(tooltip);
			else if (truncated)
				setTooltip.accept(rawRight.isEmpty() ? left : left.copy().append(" · ").append(right));
		}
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
		return ComputerLibrary.professionLabel(id);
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
