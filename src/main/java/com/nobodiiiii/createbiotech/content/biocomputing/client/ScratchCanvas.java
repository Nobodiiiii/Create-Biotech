package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerItemReference;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Category;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchBlockArt.Outline;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchBlockArt.Region;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.CanvasStack;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Datum;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Element;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Field;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.InputPoint;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Location;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.LooseData;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.LoosePoint;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.StackPoint;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchDraft.Tile;
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchPanelArt.Symbol;
import com.simibubi.create.AllBlocks;

import net.minecraft.Util;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.item.ItemStack;

final class ScratchCanvas {
	private static final int DATA_TEXT_INSET_X = 6;
	private static final int GLYPH_SPACING = 1;
	// The final glyph's advance already supplies one pixel of the right inset.
	private static final int LITERAL_TEXT_PADDING = 2 * DATA_TEXT_INSET_X - GLYPH_SPACING;
	private static final int MIN_LITERAL_WIDTH = 17;
	private static final int MAX_LITERAL_WIDTH = 82;
	private static final int DROPDOWN_ARROW_WIDTH = 9;
	private static final int BOOLEAN_TEXT_PADDING = 6;
	private static final int SLOT_MARGIN = 2;
	private static final int SLOT_PADDING = 2 * SLOT_MARGIN;
	private static final int NON_DATA_TEXT_INSET_X = DATA_TEXT_INSET_X + SLOT_MARGIN;
	private static final int DATUM_HEIGHT = 16;
	private static final int BLOCK_HEIGHT = DATUM_HEIGHT + SLOT_PADDING;
	// Bounds of the top notch and its dark outline in the STACK and MOUTH sprites.
	private static final Rect COMMAND_NOTCH = new Rect(8, 0, 16, 5);
	static final int COMMAND_CONNECTOR_X = COMMAND_NOTCH.x + COMMAND_NOTCH.width / 2;
	private static final int BRANCH_FOOT_HEIGHT = 12;
	private static final int BRANCH_INDENT = ScratchBlockArt.RAIL_WIDTH - 1;
	private static final int GUIDE_RADIUS = 5;
	private static final int ROOT_MARGIN = 14;
	private static final int ROOT_GAP = 18;
	private static final int HAT_RISE = 4;
	private static final int LIST_CONTROL_SIZE = 14;
	private static final int ITEM_ICON_SIZE = 12;
	private static final int ITEM_ICON_GAP = 2;
	private static final int ITEM_ICON_ADVANCE = ITEM_ICON_SIZE + ITEM_ICON_GAP;
	private static final int ITEM_TEXT_PADDING = LITERAL_TEXT_PADDING + 1;
	private static final int MAX_ITEM_WIDTH = 100;
	private static final int BLOCK_INK = 0xfff7ecd9;
	private static final int VALUE_INK = 0xff2b261e;
	private static final int LITERAL_TINT = 0xfffff4de;
	private static final int GUIDE = 0xffdfc895;
	private static final int SELECTION_EDGE = 0xffa8e3cb;
	private static final int SHADOW_FILL = 0xc0444039;
	private static final int SHADOW_EDGE = 0xb07c7465;
	private static final int SOCKET_FILL = 0xff2a2c29;
	private static final int SOCKET_EDGE = 0xff7c7465;
	private final Font font;

	ScratchCanvas(Font font) {
		this.font = font;
	}

	static final class InlineInput extends EditBox {
		private static final String END_CARET = "_";
		final Placed spot;
		private final Font font;
		private final int endCaretWidth;
		private int firstVisible;
		private int selectionAnchor;
		private long blinkStart;
		private Rect bounds;

		InlineInput(Font font, Placed spot, Datum datum) {
			// The slot grows with the text up to this width. Longer values scroll inside it.
			super(font, (datum.type == DataType.ITEM ? MAX_ITEM_WIDTH : MAX_LITERAL_WIDTH) - LITERAL_TEXT_PADDING,
				font.lineHeight, text("edit_literal"));
			this.spot = spot;
			this.font = font;
			endCaretWidth = font.width(END_CARET);
			setBordered(false);
			setMaxLength(ScratchDraft.isChannelLabel(spot.location) ? DataType.TEXT.maxLength() : datum.type.maxLength());
			setResponder(value -> blinkStart = Util.getMillis());
			setValue(datum.text);
			setHighlightPos(0);
			place(spot.bounds);
		}

		private void place(Rect bounds) {
			this.bounds = bounds;
			setPosition(bounds.x + DATA_TEXT_INSET_X, centeredY(bounds, getHeight()) + 1);
		}

		Rect bounds() { return bounds; }

		private int slotWidth() {
			String value = getValue();
			int min = value.isEmpty() && spot.location instanceof InputPoint point && point.field().value == null
				? spot.bounds.width : MIN_LITERAL_WIDTH;
			return Math.clamp(textWidth(value) + endCaretWidth + LITERAL_TEXT_PADDING, min, getWidth() + LITERAL_TEXT_PADDING);
		}

		private int textWidth(String text) {
			return font.width(FormattedCharSequence.forward(text, Style.EMPTY));
		}

		private String visibleText() {
			String value = getValue();
			int cursor = getCursorPosition();
			int endBudget = Math.max(0, getWidth() - endCaretWidth);
			int cursorBudget = cursor == value.length() ? endBudget : getWidth();
			// Keep the same first glyph while the caret is visible, and backfill the row after a deletion.
			int earliest = cursor - font.plainSubstrByWidth(value.substring(0, cursor), cursorBudget, true).length();
			int latest = value.length() - font.plainSubstrByWidth(value, endBudget, true).length();
			firstVisible = Math.clamp(firstVisible, earliest, Math.min(cursor, latest));
			if (firstVisible > 0 && firstVisible < value.length()
				&& Character.isSurrogatePair(value.charAt(firstVisible - 1), value.charAt(firstVisible)))
				firstVisible--;
			return font.plainSubstrByWidth(value.substring(firstVisible), getWidth());
		}

		@Override
		public void setHighlightPos(int position) {
			super.setHighlightPos(position);
			selectionAnchor = Math.clamp(position, 0, getValue().length());
		}

		// The screen routes clicks through the canvas viewport. This box is registered for keyboard focus.
		@Override
		public boolean isMouseOver(double screenX, double screenY) { return false; }

		@Override
		protected boolean clicked(double screenX, double screenY) { return false; }

		@Override
		public void onClick(double mouseX, double mouseY) {
			String visible = visibleText();
			int offset = Math.max(0, (int) Math.floor(mouseX - getX()));
			moveCursorTo(firstVisible + font.getSplitter().plainIndexAtWidth(visible, offset, Style.EMPTY), Screen.hasShiftDown());
		}

		@Override
		public void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			String visible = visibleText();
			int x = getX(), y = getY();
			// One text run keeps every glyph in place as the caret moves or blinks.
			graphics.drawString(font, FormattedCharSequence.forward(visible, Style.EMPTY), x, y, VALUE_INK, false);
			int cursorX = x + textWidth(visible.substring(0, getCursorPosition() - firstVisible));
			int anchor = Math.clamp(selectionAnchor - firstVisible, 0, visible.length());
			int anchorX = x + textWidth(visible.substring(0, anchor));
			if (anchorX != cursorX)
				graphics.fill(RenderType.guiTextHighlight(), Math.min(cursorX, anchorX), y - 1,
					Math.max(cursorX, anchorX), y + getHeight(), 0xff0000ff);
			if (isFocused() && (Util.getMillis() - blinkStart) / 300 % 2 == 0) {
				if (getCursorPosition() == getValue().length())
					graphics.drawString(font, END_CARET, cursorX, y, VALUE_INK, false);
				else
					graphics.fill(cursorX - 1, y - 1, cursorX, y + getHeight(), VALUE_INK);
			}
		}
	}

	Layout layout(ScratchDraft draft, @Nullable InlineInput input) {
		return layout(draft, -1, -1, null, input);
	}

	Layout layout(ScratchDraft draft, int activeCommandIndex, int problemBlockIndex, @Nullable Insertion insertion, @Nullable InlineInput input) {
		Layout layout = new Layout(draft.blockAt(activeCommandIndex), draft.blockAt(problemBlockIndex), false, insertion, input);
		int startupRight = layout.startup(draft.commands);
		layout.declarationRoots(draft.commands, startupRight + ROOT_GAP);
		for (CanvasStack stack : draft.detachedStacks) {
			// Lifting a whole floating stack also lifts its first connection point.
			if (insertion == null || !insertion.hides(stack.tiles(), 0))
				layout.stack(stack.tiles(), null, 1, stack.position().x(), stack.position().y(), ScratchBlockArt.COMMAND_WIDTH);
		}
		for (LooseData data : draft.looseData)
			if (insertion == null || !(insertion.origin instanceof LoosePoint source) || source.data() != data)
				layout.element(data.element(), new LoosePoint(draft.looseData, data), data.x(), data.y());
		return layout;
	}

	Preview preview(Placed source) {
		if (source.location instanceof StackPoint origin)
			return commandPreview(origin.tail().toList(), false);
		return preview(source.element, false);
	}

	Preview preview(Element element, boolean disabled) {
		if (element instanceof Tile tile && tile.op.shape() == Shape.COMMAND)
			return commandPreview(List.of(tile), disabled);
		Layout layout = new Layout(null, null, disabled, null, null);
		return new Preview(layout, layout.element(element, null, 0, 0), 0);
	}

	private Preview commandPreview(List<Tile> commands, boolean disabled) {
		Layout layout = new Layout(null, null, disabled, null, null);
		int width = 0, height = 0, y = 0;
		for (Tile tile : commands) {
			Rect bounds = layout.command(tile, null, 0, y, layout.measure(tile, null));
			Rect painted = paintedCommand(bounds, tile.op);
			width = Math.max(width, painted.width);
			height = painted.bottom();
			y = connectionY(bounds);
		}
		return new Preview(layout, new Rect(0, 0, width, height), y);
	}

	private static Region commandRegion(Op op) {
		if (op.isDeclaration())
			return op.bodyCount() > 0 ? Region.HAT_MOUTH : Region.HAT_CAP;
		return op.bodyCount() > 0 ? Region.MOUTH : op == Op.STOP ? Region.CAP : Region.STACK;
	}

	private static Region footRegion(Op op) { return op.isDeclaration() ? Region.CLOSED_FOOT : Region.FOOT; }

	private static Rect paintedCommand(Rect bounds, Op op) {
		return ScratchBlockArt.paintedBounds(bounds, op.bodyCount() == 0 ? commandRegion(op) : footRegion(op));
	}

	// The next block starts on the bottom body pixel, above the tab.
	private static int connectionY(Rect bounds) { return bounds.bottom() - 1; }

	private static Rect hatRow(Rect hat) {
		return new Rect(hat.x, hat.y + HAT_RISE, hat.width, hat.height - HAT_RISE);
	}

	String shorten(String label, int maxWidth) {
		return shorten(font, label, maxWidth);
	}

	static String shorten(Font font, String label, int maxWidth) {
		if (font.width(label) <= maxWidth)
			return label;
		int suffixWidth = font.width("…");
		return maxWidth < suffixWidth ? "" : font.plainSubstrByWidth(label, maxWidth - suffixWidth) + "…";
	}

	static MutableComponent text(String key) {
		return Component.translatable("create_biotech.biocomputing.scratch." + key);
	}

	static MutableComponent text(String key, Object... args) {
		return Component.translatable("create_biotech.biocomputing.scratch." + key, args);
	}

	private String dataLabel(Datum datum) {
		return switch (datum.type) {
			case BOOLEAN -> text("boolean." + datum.text).getString();
			case NUMBER, TEXT, CHANNEL_NAME -> datum.text;
			case STOCK_LINK -> datum.text.isEmpty() ? text("stock_clear").getString() : datum.text.substring(0, 8);
			case ITEM -> datum.text.isEmpty() ? text("data.item").getString() : datum.text;
		};
	}

	private int itemWidth(Datum datum) {
		ItemStack stack = itemStack(datum);
		int padding = ITEM_TEXT_PADDING + (stack.isEmpty() ? 0 : ITEM_ICON_ADVANCE);
		String label = shorten(itemLabel(datum, stack), MAX_ITEM_WIDTH - padding);
		return Math.max(MIN_LITERAL_WIDTH, font.width(label) + padding);
	}

	private String itemLabel(Datum datum, ItemStack stack) {
		return stack.isEmpty() || datum.type == DataType.STOCK_LINK ? dataLabel(datum) : stack.getHoverName().getString();
	}

	private static ItemStack itemStack(Datum datum) {
		if (datum.type != DataType.STOCK_LINK)
			return ComputerItemReference.read(datum.text, true);
		ItemStack stack = AllBlocks.STOCK_LINK.asStack();
		if (!datum.text.isEmpty())
			stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
		return stack;
	}

	private void drawItem(GuiGraphics graphics, Rect bounds, Datum datum, int ink) {
		ItemStack stack = itemStack(datum);
		int textX = bounds.x + DATA_TEXT_INSET_X;
		int available = bounds.width - ITEM_TEXT_PADDING;
		if (!stack.isEmpty()) {
			graphics.pose().pushPose();
			graphics.pose().translate(textX, centeredY(bounds, ITEM_ICON_SIZE), 0);
			graphics.pose().scale(ITEM_ICON_SIZE / 16f, ITEM_ICON_SIZE / 16f, 1);
			graphics.renderItem(stack, 0, 0);
			graphics.pose().popPose();
			textX += ITEM_ICON_ADVANCE;
			available -= ITEM_ICON_ADVANCE;
		}
		String label = shorten(itemLabel(datum, stack), available);
		graphics.drawString(font, label, textX, centeredTextY(bounds), ink, false);
	}

	private static int centeredY(Rect bounds, int height) { return bounds.y + (bounds.height - height) / 2; }

	private int centeredTextY(Rect bounds) { return centeredY(bounds, font.lineHeight) + 1; }

	static String choiceCaption(Field field) {
		String name = field.selection();
		return name.isEmpty() ? text("select_name").getString() : name;
	}

	final class Layout {
		private final Tile activeCommand;
		private final Tile problemBlock;
		private final boolean disabled;
		private final Insertion insertion;
		private final InlineInput editor;
		private final Map<Tile, Header> headers = new IdentityHashMap<>();
		private final List<Piece> pieces = new ArrayList<>();
		private final List<Placed> placed = new ArrayList<>();
		private final Map<Element, Branch> branches = new IdentityHashMap<>();
		@Nullable private Rect insertionBounds;
		private final List<Drop> drops = new ArrayList<>();
		final Map<Tile, CanvasPosition> declarationPositions = new IdentityHashMap<>();
		private final List<Placed> items = new ArrayList<>();
		private final List<Drop> emptySlots = new ArrayList<>();
		private final List<ListControl> listControls = new ArrayList<>();
		private final List<NameControl> nameControls = new ArrayList<>();
		private Layout(@Nullable Tile activeCommand, @Nullable Tile problemBlock, boolean disabled, @Nullable Insertion insertion, @Nullable InlineInput editor) {
			this.activeCommand = activeCommand;
			this.problemBlock = problemBlock;
			this.disabled = disabled;
			this.insertion = insertion;
			this.editor = editor;
		}

		private int color(int argb) {
			if (!disabled)
				return argb;
			// Desaturate and dim the preview while keeping its light and dark details distinct.
			int gray = ((argb >> 16 & 0xff) + (argb >> 8 & 0xff) + (argb & 0xff)) / 4;
			return (argb & 0xff000000) | gray * 0x010101;
		}

		void render(GuiGraphics graphics, Rect visible) {
			for (Piece piece : pieces)
				if (visible == null || piece.bounds.intersects(visible))
					piece.draw.accept(graphics);
		}

		Placed blockAt(double x, double y) {
			Rect pixel = new Rect((int) Math.floor(x), (int) Math.floor(y), 1, 1);
			for (Placed block : placed.reversed())
				if (intersectsBlock(pixel, block))
					return block;
			return null;
		}

		List<Placed> roots() {
			return placed.stream().filter(spot -> spot.location.owner() == null).toList();
		}

		List<Placed> selectionIn(Rect worldRect) {
			if (worldRect.width <= 0 || worldRect.height <= 0)
				return List.of();
			return selection(spot -> intersectsBlock(worldRect, spot));
		}

		private boolean intersectsBlock(Rect area, Placed spot) {
			Region region = spot.region();
			if (ScratchBlockArt.intersects(area, ScratchBlockArt.paintedBounds(spot.bounds, region), region))
				return true;
			Branch branch = branches.get(spot.element);
			if (branch != null)
				for (Piece part : branch.parts)
					if (ScratchBlockArt.intersects(area, part.bounds, part.commandRegion))
						return true;
			return false;
		}

		List<Placed> selected(Set<Element> identityElements) {
			return identityElements.isEmpty() ? List.of() : selection(spot -> identityElements.contains(spot.element));
		}

		private List<Placed> selection(Predicate<Placed> matches) {
			List<Placed> result = new ArrayList<>();
			Set<Element> covered = Collections.newSetFromMap(new IdentityHashMap<>());
			// Layout visits owners before their fields and bodies. Mark descendants of selected owners
			// as covered so each independently movable element is returned just once.
			for (Placed spot : placed) {
				if (spot.location instanceof InputPoint point && point.field().value != spot.element)
					continue; // An uncommitted inline editor can preview a value in an empty slot.
				if (covered.contains(spot.location.owner())) {
					covered.add(spot.element);
				} else if (matches.test(spot)) {
					covered.add(spot.element);
					result.add(spot);
				}
			}
			// Dropdowns paint one control in place of their datum or variable reporter.
			for (NameControl control : nameControls) {
				Element value = control.point.field().value;
				if (value == null || covered.contains(control.point.owner()))
					continue;
				Placed spot = new Placed(control.bounds, value, control.point, false);
				if (matches.test(spot))
					result.add(spot);
			}
			return result;
		}

		private Rect selectionBounds(Placed spot) {
			Branch branch = branches.get(spot.element);
			return branch == null ? spot.bounds : branch.bounds;
		}

		void renderSelection(GuiGraphics graphics, List<Placed> selection, Rect visible) {
			for (Placed spot : selection) {
				if (!selectionBounds(spot).inflate(ScratchBlockArt.TAB_HEIGHT).intersects(visible))
					continue;
				Region region = spot.region();
				ScratchBlockArt.drawOutline(graphics, ScratchBlockArt.paintedBounds(spot.bounds, region), region, SELECTION_EDGE);
				Branch branch = branches.get(spot.element);
				if (branch != null)
					for (Piece part : branch.parts)
						ScratchBlockArt.drawOutline(graphics, part.bounds, part.commandRegion, SELECTION_EDGE);
			}
		}

		void renderInsertionOutline(GuiGraphics graphics) {
			if (insertionBounds != null)
				insertion.preview.renderOutline(graphics, insertionBounds.x, insertionBounds.y);
		}

		Drop emptyAt(Placed picked, double x, double y) {
			if (picked != null)
				for (Drop slot : emptySlots)
					if (slot.location.owner() == picked.element() && slot.area.contains(x, y))
						return slot;
			return null;
		}

		List<Placed> items() { return items; }

		@Nullable
		NameControl nameControlAt(@Nullable Placed picked, double x, double y) {
			if (picked != null)
				for (NameControl control : nameControls)
					if (picked.element == control.point.owner() && control.bounds.contains(x, y))
						return control;
			return null;
		}

		ListControl listControlAt(Placed picked, double x, double y) {
			for (ListControl control : listControls)
				if (picked != null && control.tile == picked.element && control.bounds.contains(x, y))
					return control;
			return null;
		}

		@Nullable
		Drop itemInputAt(double x, double y) {
			Placed picked = blockAt(x, y);
			if (picked != null)
				for (Drop drop : drops.reversed()) {
					InputPoint point = drop.itemSlot();
					if (point != null && drop.area.contains(x, y)
						&& (picked.element() == point.owner() || picked.location().equals(point)))
						return drop;
				}
			return null;
		}

		List<Drop> itemInputs() {
			return drops.stream().filter(drop -> drop.itemSlot() != null).toList();
		}

		Drop stackDropAt(ScratchDraft draft, Element element, Location from, double x, double y) {
			if (element instanceof Tile tile && tile.op.isDeclaration())
				return null;
			for (Drop drop : drops.reversed())
				if (drop.location instanceof StackPoint && drop.area.contains(x, y) && draft.canDrop(element, from, drop.location))
					return drop;
			return null;
		}

		Drop inputDropAt(ScratchDraft draft, Element element, Location from, double x, double y, DragBounds bounds) {
			NameControl control = nameControlAt(blockAt(x, y), x, y);
			if (control != null && !draft.canDrop(element, from, control.point))
				return null;
			Drop name = itemInputAt(x, y);
			if (name != null && name.nameSlot() != null)
				return draft.canDrop(element, from, name.location) ? name : null;
			for (Drop drop : drops.reversed()) {
				if (!(drop.location instanceof InputPoint point) || point.isFixedName() || !drop.area.contains(x, y))
					continue;
				// Dropping back onto the original slot must not replace an enclosing reporter.
				if (point.equals(from))
					return null;
				if (!draft.canDrop(element, from, point))
					continue;
				if (point.field().value instanceof Tile child) {
					Drop nested = overlappingInput(draft, element, from, child, x, y, bounds);
					if (nested != null)
						return nested;
				}
				return drop;
			}
			return overlappingInput(draft, element, from, null, x, y, bounds);
		}

		@Nullable
		private Drop overlappingInput(ScratchDraft draft, Element element, Location from, @Nullable Tile owner,
			double x, double y, DragBounds bounds) {
			Drop best = null;
			double bestOverlap = 0;
			double bestDistance = Double.POSITIVE_INFINITY;
			for (Drop drop : drops.reversed()) {
				if (!(drop.location instanceof InputPoint point) || owner != null && point.owner() != owner)
					continue;
				double overlap = bounds.overlapFraction(drop.area);
				if (overlap == 0 || overlap < bestOverlap)
					continue;
				double distance = drop.area.distanceSquaredTo(x, y);
				if ((overlap == bestOverlap && distance >= bestDistance) || !draft.canDrop(element, from, point))
					continue;
				best = drop;
				bestOverlap = overlap;
				bestDistance = distance;
			}
			return best;
		}

		private int startup(List<Tile> commands) {
			String label = text("startup").getString();
			int iconSize = ScratchPanelArt.SYMBOL_SIZE;
			int width = Math.max(102, font.width(label) + 2 * NON_DATA_TEXT_INSET_X + iconSize + SLOT_MARGIN);
			Rect hat = new Rect(ROOT_MARGIN, ROOT_MARGIN, width, HAT_RISE + BLOCK_HEIGHT);
			Rect row = hatRow(hat);
			art(hat, Category.FLOW, Region.HAT);
			symbol(Symbol.FLAG, row.right() - NON_DATA_TEXT_INSET_X - iconSize, centeredY(row, iconSize), 0xfff4d78d);
			label(label, row.x + NON_DATA_TEXT_INSET_X, row, BLOCK_INK);
			stack(commands, null, 1, hat.x, connectionY(hat), hat.width);
			int right = pieces.stream().mapToInt(piece -> piece.bounds.right()).max().orElseThrow();
			return insertionBounds == null ? right : Math.max(right, insertionBounds.right());
		}

		private void declarationRoots(List<Tile> commands, int x) {
			int y = ROOT_MARGIN;
			for (int i = 0; i < commands.size(); i++) {
				Tile tile = commands.get(i);
				if (!tile.op.isDeclaration())
					continue;
				CanvasPosition pos = tile.position == null ? new CanvasPosition(x, y) : tile.position;
				declarationPositions.put(tile, pos);
				if (insertion != null && insertion.hides(commands, i)) {
					if (tile.position == null)
						y += insertion.preview.bounds.height + ROOT_GAP;
					continue;
				}
				StackPoint point = new StackPoint(null, commands, i, 1, true);
				Rect script = command(tile, point, pos.x(), pos.y(), measure(tile, null));
				if (tile.position == null)
					y = script.bottom() + ROOT_GAP;
			}
		}

		private int stack(List<Tile> stack, @Nullable Tile owner, int depth, int x, int y, int slotWidth) {
			int start = y;
			int lastWidth = slotWidth;
			int above = GUIDE_RADIUS;
			for (int i = 0; i <= stack.size(); i++) {
				Tile tile = i < stack.size() ? stack.get(i) : null;
				if (tile != null && (tile.op.isDeclaration() || insertion != null && insertion.hides(stack, i)))
					continue;
				StackPoint location = new StackPoint(owner, stack, i, depth, false);
				Header header = tile == null ? null : measure(tile, owner);
				int width = header == null ? lastWidth : Math.max(lastWidth, header.width);
				int below = header == null ? GUIDE_RADIUS + 1 : (header.height + 1) / 2;
				if (header == null && owner == null)
					below = ScratchBlockArt.TAB_HEIGHT + BLOCK_HEIGHT / 2 + 1;
				boolean empty = tile == null && y == start;
				if (empty)
					width = slotWidth;
				if (insertion != null && insertion.targets(stack) && !insertion.target.declarations()
					&& insertion.target.index() == i) {
					insertionBounds = new Rect(x, y, insertion.preview.bounds.width, insertion.preview.bounds.height);
					addStackDrop(insertion.target, x, y, Math.max(width, insertionBounds.width), above, insertion.preview.stackAdvance + below);
					y += insertion.preview.stackAdvance;
				} else if (empty) {
					// In a C-shaped block the next connection shares the child's last body pixel.
					int height = owner == null ? BLOCK_HEIGHT : BLOCK_HEIGHT - 1;
					if (owner == null) {
						Rect box = ScratchBlockArt.paintedBounds(new Rect(x, y, slotWidth, height), Region.STACK);
						pieces.add(new Piece(box, graphics -> drawShadow(graphics, box, Region.STACK)));
					}
					addStackDrop(location, x, y, width, above, height + (owner == null ? ScratchBlockArt.TAB_HEIGHT : 0));
					return y + height;
				} else {
					addStackDrop(location, x, y, width, above, below);
				}
				if (tile == null)
					break;
				Rect bounds = command(tile, location, x, y, header);
				y = connectionY(bounds);
				lastWidth = header.width;
				// Split adjacent blocks at their midpoints so the cursor can travel through the open gap.
				above = (tile.bodies.isEmpty() ? header.height : BRANCH_FOOT_HEIGHT) / 2;
			}
			return y;
		}

		private void addStackDrop(StackPoint location, int x, int y, int width, int above, int below) {
			Rect area = new Rect(x - 3, y - above, width + 6, above + below);
			drops.add(new Drop(area, location, null, null, false));
		}

		private Rect command(Tile tile, @Nullable StackPoint from, int x, int y, Header header) {
			Outline outline = tile == problemBlock ? Outline.PROBLEM : tile == activeCommand ? Outline.ACTIVE : Outline.NONE;
			Rect bounds = header.boundsAt(x, y);
			header(tile, from, bounds, header, outline);
			if (tile.bodies.isEmpty())
				return bounds;
			List<Piece> parts = new ArrayList<>(tile.bodies.size() * 2);
			int bottom = bodies(tile, from, bounds, outline, parts);
			Rect branch = new Rect(x, y, header.width, bottom - y);
			if (from != null)
				branches.put(tile, new Branch(branch, parts));
			return branch;
		}

		private int bodies(Tile tile, @Nullable StackPoint from, Rect edge, Outline outline, List<Piece> parts) {
			Category category = tile.op.category();
			for (int body = 0; body < tile.bodies.size(); body++) {
				int start = connectionY(edge);
				int railIndex = pieces.size();
				int end = stack(tile.bodies.get(body), tile, from == null ? 1 : from.depth() + 1,
					edge.x + BRANCH_INDENT, start, edge.width - BRANCH_INDENT);
				int railY = edge.bottom() + ScratchBlockArt.TAB_HEIGHT;
				// The inner stack and the rail share one column. Paint the rail behind the stack.
				Rect rail = new Rect(edge.x, railY, ScratchBlockArt.RAIL_WIDTH, end - railY);
				Piece railArt = blockArt(rail, category, Region.RAIL, outline);
				parts.add(railArt);
				pieces.add(railIndex, railArt);
				boolean divider = body + 1 < tile.bodies.size();
				edge = new Rect(edge.x, end, edge.width, divider ? BLOCK_HEIGHT : BRANCH_FOOT_HEIGHT);
				Piece edgeArt = blockArt(edge, category, divider ? Region.MIDDLE : footRegion(tile.op), outline);
				parts.add(edgeArt);
				pieces.add(edgeArt);
				if (divider)
					label(text("else").getString(), edge.x + NON_DATA_TEXT_INSET_X, edge, BLOCK_INK);
				else if (tile.op == Op.FOREVER || tile.op == Op.REPEAT || tile.op == Op.REPEAT_UNTIL)
					symbol(Symbol.LOOP, edge.right() - 16, centeredY(edge, ScratchPanelArt.SYMBOL_SIZE), 0xffe0b58b);
			}
			return edge.bottom();
		}

		private void header(Tile tile, @Nullable Location from, Rect bounds, Header header, Outline outline) {
			if (tile.op.shape() == Shape.COMMAND)
				art(bounds, tile.op.category(), commandRegion(tile.op), outline);
			else
				valueArt(bounds, ScratchValueShape.of(tile), ScratchBlockArt.tint(tile.op.category()), tile == problemBlock ? Outline.PROBLEM : outline);
			if (from != null)
				placed.add(new Placed(bounds, tile, from, false));
			int inputDepth = from == null ? 1 : from.depth() + 1;
			if (tile.op.isCollection()) {
				Op parent = from instanceof InputPoint point ? point.owner().op : null;
				itemList(tile, bounds, header, inputDepth, parent);
				return;
			}
			int left = bounds.x + header.inset;
			Rect row = bounds;
			if (tile.op.isDeclaration()) {
				row = hatRow(bounds);
				symbol(Symbol.GLOBALS, row.right() - header.inset - ScratchPanelArt.SYMBOL_SIZE,
					centeredY(row, ScratchPanelArt.SYMBOL_SIZE), BLOCK_INK);
			}
			for (int i = 0; i < header.spans.size(); i++) {
				String span = header.spans.get(i);
				if (!span.isEmpty())
					label(span, left, row, BLOCK_INK);
				if (i < header.sockets.size()) {
					Rect socket = header.socketAt(i, bounds);
					input(tile, tile.fields.get(i), socket, inputDepth, ScratchValueShape.forInput(tile.op, i), false);
					left = socket.right() + SLOT_MARGIN;
				}
			}
		}

		private Rect element(Element element, @Nullable Location from, int x, int y) {
			if (element instanceof Tile tile) {
				Header header = measure(tile, null);
				Rect bounds = header.boundsAt(x, y);
				header(tile, from, bounds, header, Outline.NONE);
				return bounds;
			}
			Datum datum = (Datum) element;
			Rect bounds = new Rect(x, y, dataWidth(datum), DATUM_HEIGHT);
			datum(datum, from, bounds, false, Outline.NONE);
			return bounds;
		}

		private void input(Tile tile, Field field, Rect socket, int depth, ScratchValueShape expected, boolean coloredItems) {
			InputPoint point = new InputPoint(tile, field, depth);
			Element contents = visibleValue(field);
			if (tile.showsDropdown(field)) {
				nameControls.add(new NameControl(socket, point));
				if (field.usesVariableChoice() || field.isChannel())
					drops.add(new Drop(socket, point, expected, Region.TEXT, coloredItems));
				valueArt(socket, ScratchValueShape.TEXT, LITERAL_TINT, Outline.NONE);
				label(shorten(choiceCaption(field), socket.width - LITERAL_TEXT_PADDING - DROPDOWN_ARROW_WIDTH),
					socket.x + DATA_TEXT_INSET_X, socket, VALUE_INK);
				int x = socket.right() - DATA_TEXT_INSET_X - 5;
				int y = centeredY(socket, 3);
				pieces.add(new Piece(socket, graphics -> {
					for (int i = 0; i < 3; i++)
						graphics.fill(x + i, y + i, x + 5 - i, y + i + 1, color(VALUE_INK));
				}));
				return;
			}
			ScratchValueShape actual = contents == null ? null : ScratchValueShape.of(contents);
			boolean different = expected != ScratchValueShape.ANY && actual != null && actual != expected;
			Outline outline = different && actual != ScratchValueShape.ANY ? Outline.MISMATCH : Outline.NONE;
			Drop drop = new Drop(socket, point, expected, actual == null ? expected.region : actual.region, coloredItems);
			// Register the outer slot first so drops can prefer nested slots.
			drops.add(drop);
			if (actual == null || different)
				pieces.add(new Piece(socket, graphics -> ScratchBlockArt.drawValue(graphics, socket, expected,
					color(SOCKET_FILL), color(SOCKET_EDGE))));
			switch (contents) {
				case Tile child -> header(child, point, socket, measure(child, tile), outline);
				case Datum value -> datum(value, point, socket, coloredItems, outline);
				case null -> emptySlots.add(drop);
			}
		}

		private void datum(Datum datum, @Nullable Location from, Rect bounds, boolean coloredItems, Outline outline) {
			valueArt(bounds, ScratchValueShape.of(datum), LITERAL_TINT, outline);
			if (from != null) {
				Placed placement = new Placed(bounds, datum, from, coloredItems);
				placed.add(placement);
				if (datum.type == DataType.ITEM && placement.nameSlot() == null)
					items.add(placement);
			}
			if (editor != null && editor.spot.element == datum) {
				editor.place(bounds);
				pieces.add(new Piece(bounds, graphics -> editor.renderWidget(graphics, 0, 0, 0)));
			} else if (datum.type == DataType.ITEM || datum.type == DataType.STOCK_LINK) {
				pieces.add(new Piece(bounds, graphics -> drawItem(graphics, bounds, datum, color(VALUE_INK))));
			} else {
				boolean centered = datum.type == DataType.BOOLEAN;
				int padding = centered ? BOOLEAN_TEXT_PADDING : LITERAL_TEXT_PADDING;
				String value = shorten(dataLabel(datum), bounds.width - padding);
				int x = bounds.x + (centered ? (bounds.width - font.width(value)) / 2 : DATA_TEXT_INSET_X);
				label(value, x, bounds, VALUE_INK);
			}
		}

		private void itemList(Tile tile, Rect bounds, Header header, int depth, Op parent) {
			int x = bounds.x + header.inset;
			int controlX = bounds.right() - header.inset - LIST_CONTROL_SIZE;
			boolean map = tile.op == Op.MAP;
			boolean coloredItems = parent != null && parent.hasFrequencyInput();
			boolean itemList = tile.op == Op.LIST && (coloredItems || parent == Op.STOCK_COUNT || parent == Op.HAS_STOCK);
			boolean itemMap = map && (parent == Op.ORDER_BATCH || parent == Op.DISPLAY_ITEM_LIST);
			ScratchValueShape itemShape = itemList || itemMap ? ScratchValueShape.ITEM : ScratchValueShape.ANY;
			ScratchValueShape quantityShape = itemMap ? ScratchValueShape.NUMBER : ScratchValueShape.ANY;
			Rect title = new Rect(bounds.x, bounds.y, bounds.width, BLOCK_HEIGHT);
			label(header.spans.getFirst(), x, title, BLOCK_INK);
			if (tile.fields.size() < tile.op.maxInputs())
				listControl(tile, -1, controlX, centeredY(title, LIST_CONTROL_SIZE));
			int rowSize = tile.op.slots().size();
			for (int index = 0; index < tile.fields.size(); index += rowSize) {
				Rect item = header.socketAt(index, bounds);
				input(tile, tile.fields.get(index), item, depth, itemShape, coloredItems);
				if (map) {
					label(header.spans.get(1), item.right() + SLOT_MARGIN, item, BLOCK_INK);
					input(tile, tile.fields.get(index + 1), header.socketAt(index + 1, bounds), depth, quantityShape, false);
				}
				listControl(tile, index / rowSize, controlX, centeredY(item, LIST_CONTROL_SIZE));
			}
		}

		private void listControl(Tile tile, int row, int x, int y) {
			Rect bounds = new Rect(x, y, LIST_CONTROL_SIZE, LIST_CONTROL_SIZE);
			listControls.add(new ListControl(bounds, tile, row));
			pieces.add(new Piece(bounds, graphics -> ScratchPanelArt.raisedButton(graphics, bounds, disabled)));
			String sign = row < 0 ? "+" : "−";
			label(sign, x + (LIST_CONTROL_SIZE - font.width(sign)) / 2, bounds, 0xfff1f5f8);
		}

		private Header measureCollection(Tile tile, @Nullable Tile parent, int inset) {
			String title = text("palette." + tile.op.key()).getString();
			String separator = parent != null && parent.op == Op.ORDER_BATCH ? "×" : "→";
			int separatorWidth = tile.op == Op.MAP ? font.width(separator) : 0;
			int width = 2 * inset + font.width(title);
			if (tile.fields.size() < tile.op.maxInputs())
				width += SLOT_MARGIN + LIST_CONTROL_SIZE;
			int y = BLOCK_HEIGHT;
			int rowSize = tile.op.slots().size();
			List<Rect> sockets = new ArrayList<>(tile.fields.size());
			for (int start = 0; start < tile.fields.size(); start += rowSize) {
				int end = start + rowSize;
				int height = rowHeight(tile, start, end);
				int left = inset;
				for (int i = start; i < end; i++) {
					if (i > start)
						left += separatorWidth;
					Rect socket = socketBounds(tile, tile.fields.get(i), left, y, height);
					sockets.add(socket);
					left = socket.right() + SLOT_MARGIN;
				}
				width = Math.max(width, left + LIST_CONTROL_SIZE + inset);
				y += height;
			}
			return new Header(width, y, inset, List.of(title, separator), sockets);
		}

		private Header measure(Tile tile, @Nullable Tile parent) {
			Header known = headers.get(tile);
			if (known != null)
				return known;
			boolean dataStyle = tile.op.isCollection() || (tile.op.category() == Category.DATA && tile.op.shape() != Shape.COMMAND);
			int inset = dataStyle ? DATA_TEXT_INSET_X : NON_DATA_TEXT_INSET_X;
			if (tile.op.isCollection()) {
				Header listHeader = measureCollection(tile, parent, inset);
				headers.put(tile, listHeader);
				return listHeader;
			}
			String pattern = text("block." + tile.op.key()).getString();
			List<String> spans = Arrays.stream(pattern.split("\\|", -1)).map(String::strip).toList();
			if (spans.size() != tile.fields.size() + 1) {
				// Keep all inputs available if a resource pack translates the block without its slot markers.
				spans = new ArrayList<>();
				spans.add(text("palette." + tile.op.key()).getString());
				for (int i = 0; i < tile.fields.size(); i++)
					spans.add("");
			}
			boolean command = tile.op.shape() == Shape.COMMAND;
			int minWidth = command ? ScratchBlockArt.COMMAND_WIDTH : ScratchBlockArt.MIN_VALUE_WIDTH;
			int rowHeight = rowHeight(tile, 0, tile.fields.size());
			int rise = tile.op.isDeclaration() ? HAT_RISE : 0;

			int left = inset;
			List<Rect> sockets = new ArrayList<>(tile.fields.size());
			for (int i = 0; i < tile.fields.size(); i++) {
				Field field = tile.fields.get(i);
				left += font.width(spans.get(i));
				Rect socket = socketBounds(tile, field, left, rise, rowHeight);
				if (command && !tile.op.isDeclaration() && socket.intersects(COMMAND_NOTCH))
					socket = new Rect(COMMAND_NOTCH.right() + 1, socket.y, socket.width, socket.height);
				sockets.add(socket);
				left = socket.right() + SLOT_MARGIN;
			}
			int width = left + font.width(spans.getLast()) + inset;
			if (tile.op.isDeclaration())
				width += SLOT_MARGIN + ScratchPanelArt.SYMBOL_SIZE;
			if (tile.op.bodyCount() > 0) {
				width = Math.max(BRANCH_INDENT + ScratchBlockArt.COMMAND_WIDTH, width);
				for (List<Tile> body : tile.bodies) {
					for (int i = 0; i < body.size(); i++)
						if (insertion == null || !insertion.hides(body, i))
							width = Math.max(width, BRANCH_INDENT + measure(body.get(i), tile).width);
					if (insertion != null && insertion.targets(body))
						width = Math.max(width, BRANCH_INDENT + insertion.preview.bounds.width);
				}
			}
			Header header = new Header(Math.max(width, minWidth), rise + rowHeight, inset, spans, sockets);
			headers.put(tile, header);
			return header;
		}

		private int rowHeight(Tile tile, int start, int end) {
			int height = BLOCK_HEIGHT;
			for (int i = start; i < end; i++)
				if (!tile.showsDropdown(tile.fields.get(i)) && visibleValue(tile.fields.get(i)) instanceof Tile child)
					height = Math.max(height, measure(child, tile).height + SLOT_PADDING);
			return height;
		}

		@Nullable
		private Element visibleValue(Field field) {
			// Preview an edited empty socket without inserting anything into the draft until commit.
			if (field.value == null && editor != null && editor.spot.location instanceof InputPoint point && point.field() == field)
				return editor.spot.element;
			return insertion != null && insertion.origin instanceof InputPoint source && source.field() == field ? null : field.value;
		}

		private int dataWidth(Datum datum) {
			if (editor != null && editor.spot.element == datum)
				return editor.slotWidth();
			return switch (datum.type) {
				case BOOLEAN -> Region.BOOLEAN.width();
				case ITEM, STOCK_LINK -> itemWidth(datum);
				case NUMBER, TEXT, CHANNEL_NAME -> Math.clamp(font.width(dataLabel(datum)) + LITERAL_TEXT_PADDING, MIN_LITERAL_WIDTH, MAX_LITERAL_WIDTH);
			};
		}

		private Rect socketBounds(Tile owner, Field field, int left, int y, int rowHeight) {
			int x = left + SLOT_MARGIN;
			Element value = visibleValue(field);
			if (owner.showsDropdown(field)) {
				int width = Math.clamp(font.width(choiceCaption(field)) + LITERAL_TEXT_PADDING, MIN_LITERAL_WIDTH, MAX_LITERAL_WIDTH);
				return new Rect(x, y + (rowHeight - DATUM_HEIGHT) / 2, width + DROPDOWN_ARROW_WIDTH, DATUM_HEIGHT);
			}
			if (value instanceof Tile child) {
				Header header = measure(child, owner);
				return header.boundsAt(x, y + (rowHeight - header.height) / 2);
			}
			int width = value instanceof Datum datum ? dataWidth(datum) : switch (field.slot.socket()) {
				case LIST, MAP, LIST_REFERENCE, MAP_REFERENCE, LIST_TARGET, MAP_TARGET, VARIABLE_NAME, STOCK_LINK -> 58;
				case CONDITION -> 40;
				default -> 26;
			};
			return new Rect(x, y + (rowHeight - DATUM_HEIGHT) / 2, width, DATUM_HEIGHT);
		}

		private void art(Rect bounds, Category category, Region region) {
			art(bounds, category, region, Outline.NONE);
		}

		private void art(Rect bounds, Category category, Region region, Outline outline) {
			pieces.add(blockArt(bounds, category, region, outline));
		}

		private Piece blockArt(Rect bounds, Category category, Region region, Outline outline) {
			Rect painted = ScratchBlockArt.paintedBounds(bounds, region);
			return new Piece(painted, graphics -> ScratchBlockArt.drawTinted(graphics, painted, region,
				color(ScratchBlockArt.tint(category)), color(outline.tint())), region);
		}

		private void valueArt(Rect bounds, ScratchValueShape shape, int tint, Outline outline) {
			pieces.add(new Piece(bounds, graphics -> ScratchBlockArt.drawValue(graphics, bounds, shape,
				color(tint), color(outline.tint()))));
		}

		private void label(String label, int x, Rect bounds, int ink) {
			int y = centeredTextY(bounds);
			pieces.add(new Piece(new Rect(x, y, font.width(label), font.lineHeight),
				graphics -> graphics.drawString(font, label, x, y, color(ink), ink == BLOCK_INK)));
		}

		private void symbol(Symbol symbol, int x, int y, int tint) {
			pieces.add(new Piece(new Rect(x, y, ScratchPanelArt.SYMBOL_SIZE, ScratchPanelArt.SYMBOL_SIZE),
				graphics -> symbol.draw(graphics, x, y, color(tint))));
		}
	}

	private static void drawShadow(GuiGraphics graphics, Rect bounds, Region region) {
		ScratchBlockArt.drawTinted(graphics, bounds, region, SHADOW_FILL, SHADOW_EDGE);
	}

	record Insertion(@Nullable Location origin, Preview preview, @Nullable StackPoint target) {
		boolean hides(List<Tile> stack, int index) {
			return origin instanceof StackPoint source && source.stack() == stack && (source.declarations() ? index == source.index()
				: index >= source.index() && !stack.get(index).op.isDeclaration());
		}

		// Different branches of an if/else can have equal (empty) lists.
		boolean targets(List<Tile> stack) { return target != null && target.stack() == stack; }
	}

	record Preview(Layout layout, Rect bounds, int stackAdvance) {
		void renderOutline(GuiGraphics graphics, int x, int y) {
			graphics.pose().pushPose();
			graphics.pose().translate(x, y, 0);
			for (Piece piece : layout.pieces)
				if (piece.commandRegion != null)
					ScratchBlockArt.drawOutline(graphics, piece.bounds, piece.commandRegion, GUIDE);
			graphics.pose().popPose();
		}

		void render(GuiGraphics graphics, double x, double y, float scale) {
			graphics.pose().pushPose();
			graphics.pose().translate(x - bounds.x * scale, y - bounds.y * scale, 0);
			graphics.pose().scale(scale, scale, 1);
			layout.render(graphics, null);
			graphics.pose().popPose();
		}
	}

	record DragBounds(double left, double top, double right, double bottom) {
		double overlapFraction(Rect slot) {
			double width = Math.min(right, slot.right()) - Math.max(left, slot.x);
			double height = Math.min(bottom, slot.bottom()) - Math.max(top, slot.y);
			if (width <= 0 || height <= 0)
				return 0;
			// Full containment counts equally whether the dragged value or the socket is smaller.
			return width * height / Math.min((right - left) * (bottom - top), (double) slot.width * slot.height);
		}
	}

	record Rect(int x, int y, int width, int height) {
		int right() { return x + width; }
		int bottom() { return y + height; }
		Rect inflate(int amount) { return new Rect(x - amount, y - amount, width + 2 * amount, height + 2 * amount); }
		boolean contains(double px, double py) { return px >= x && px < right() && py >= y && py < bottom(); }
		double distanceSquaredTo(double px, double py) {
			double dx = Math.max(0, Math.max(x - px, px - right()));
			double dy = Math.max(0, Math.max(y - py, py - bottom()));
			return dx * dx + dy * dy;
		}
		boolean intersects(Rect other) {
			return x < other.right() && right() > other.x && y < other.bottom() && bottom() > other.y;
		}
	}

	record Drop(Rect area, Location location, @Nullable ScratchValueShape shape, @Nullable Region outlineRegion, boolean includeItemColor) {
		@Nullable
		InputPoint itemSlot() {
			if (shape == ScratchValueShape.STOCK_LINK && location instanceof InputPoint point)
				return point;
			if (location instanceof InputPoint point && point.field().value == null
				&& (shape == ScratchValueShape.ITEM || shape == ScratchValueShape.ANY))
				return point;
			return nameSlot();
		}

		@Nullable
		InputPoint nameSlot() {
			return location instanceof InputPoint point && point.isFixedName() ? point : null;
		}

		void highlight(GuiGraphics graphics) {
			if (outlineRegion != null)
				ScratchBlockArt.drawOutline(graphics, area, outlineRegion, GUIDE);
		}
	}

	record Placed(Rect bounds, Element element, Location location, boolean includeItemColor) {
		private Region region() {
			if (location instanceof InputPoint point && point.owner().showsDropdown(point.field()))
				return Region.TEXT;
			if (element instanceof Tile tile && tile.op.shape() == Shape.COMMAND)
				return commandRegion(tile.op);
			return ScratchValueShape.of(element).region;
		}

		@Nullable
		InputPoint nameSlot() {
			return location instanceof InputPoint point && point.isFixedName() ? point : null;
		}

		Datum item() { return element instanceof Datum datum && datum.type == DataType.ITEM ? datum : null; }
	}
	record ListControl(Rect bounds, Tile tile, int row) {}
	record NameControl(Rect bounds, InputPoint point) {}
	private record Branch(Rect bounds, List<Piece> parts) {}
	private record Header(int width, int height, int inset, List<String> spans, List<Rect> sockets) {
		Rect boundsAt(int x, int y) { return new Rect(x, y, width, height); }

		Rect socketAt(int index, Rect bounds) {
			Rect socket = sockets.get(index);
			return new Rect(bounds.x + socket.x, bounds.y + socket.y, socket.width, socket.height);
		}
	}
	private record Piece(Rect bounds, Consumer<GuiGraphics> draw, @Nullable Region commandRegion) {
		Piece(Rect bounds, Consumer<GuiGraphics> draw) { this(bounds, draw, null); }
	}
}
