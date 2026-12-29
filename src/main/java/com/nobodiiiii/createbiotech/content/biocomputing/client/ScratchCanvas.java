package com.nobodiiiii.createbiotech.content.biocomputing.client;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerBlockDefinition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerItemReference;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.CanvasPosition;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Hint;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Shape;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Socket;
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
import com.nobodiiiii.createbiotech.content.biocomputing.client.ScratchNameDropdown.Option;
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
	private static final int MAX_LITERAL_WIDTH = 180;
	private static final int DROPDOWN_ARROW_WIDTH = 9;
	private static final Pattern HEADER_MARKER = Pattern.compile("\\{([0-9]+|mode)\\}");
	private static final String ITEM_LIST_MARKER = "{item_list}";
	private static final int MODE_FIELD = -1;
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
	private static final int ROW_CONTROL_SIZE = 14;
	private static final int ROW_SIGN_LENGTH = 6;
	static final int ITEM_ICON_SIZE = 12;
	private static final int ITEM_ICON_GAP = 2;
	static final int ITEM_ICON_ADVANCE = ITEM_ICON_SIZE + ITEM_ICON_GAP;
	private static final int ITEM_TEXT_PADDING = LITERAL_TEXT_PADDING + 1;
	private static final int MAX_ITEM_WIDTH = 180;
	private static final int BLOCK_INK = 0xfff7ecd9;
	private static final int VALUE_INK = 0xff2b261e;
	private static final int LITERAL_TINT = 0xfffff4de;
	private static final int GUIDE = 0xffdfc895;
	private static final int SELECTION_EDGE = 0xffa8e3cb;
	private static final int SHADOW_FILL = 0xc0444039;
	private static final int SHADOW_EDGE = 0xb07c7465;
	private static final int SOCKET_FILL = 0xff2a2c29;
	private static final int SOCKET_EDGE = 0xff7c7465;
	private static final float LAYOUT_DEPTH = 48;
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
			super(font, (datum.type == DataType.ITEM || datum.type == DataType.ITEM_TAG ? MAX_ITEM_WIDTH : MAX_LITERAL_WIDTH) - LITERAL_TEXT_PADDING,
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
			setPosition(bounds.x + DATA_TEXT_INSET_X, bounds.centeredTextY(font));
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
		Layout layout = new Layout(draft.blockAt(activeCommandIndex), draft.blockAt(problemBlockIndex), false, false, insertion, input);
		layout.declarationRoots(draft);
		for (CanvasStack stack : draft.detachedStacks) {
			layout.startLayer(draft.layer(stack.tiles()));
			if (insertion != null && insertion.hidesStack(stack.tiles())) {
				if (insertion.selection == null)
					layout.sourceOutline();
				continue;
			}
			layout.stack(stack.tiles(), null, 1, stack.position().x(), stack.position().y(), ScratchBlockArt.COMMAND_WIDTH);
		}
		for (LooseData data : draft.looseData) {
			if (insertion != null && insertion.lifts(data.element()))
				continue;
			layout.startLayer(draft.layer(data));
			if (insertion != null && insertion.origin() instanceof LoosePoint source && source.data() == data)
				layout.sourceOutline();
			else
				layout.element(data.element(), new LoosePoint(draft.looseData, data), data.x(), data.y());
		}
		layout.orderLayers();
		return layout;
	}

	Preview preview(Placed source) {
		if (source.location instanceof StackPoint origin)
			return commandPreview(origin.tail().toList(), false, false);
		return preview(source.element, false, false);
	}

	Preview preview(Element element, boolean disabled) {
		return preview(element, disabled, false);
	}

	Preview preview(Element element, boolean disabled, boolean palettePreview) {
		if (element instanceof Tile tile && tile.definition.shape() == Shape.COMMAND)
			return commandPreview(List.of(tile), disabled, palettePreview);
		Layout layout = new Layout(null, null, disabled, palettePreview, null, null);
		return new Preview(layout, layout.element(element, null, 0, 0), 0);
	}

	Preview previewItem(Datum datum, String caption) {
		ItemStack stack = itemStack(datum);
		Rect bounds = new Rect(0, 0, itemWidth(stack, caption), DATUM_HEIGHT);
		Layout layout = new Layout(null, null, false, true, null, null);
		layout.sprite(bounds, Region.ITEM, LITERAL_TINT, 0);
		layout.itemContent(bounds, datum, stack, caption);
		return new Preview(layout, bounds, 0);
	}

	private Preview commandPreview(List<Tile> commands, boolean disabled, boolean palettePreview) {
		Layout layout = new Layout(null, null, disabled, palettePreview, null, null);
		// A startup hat connects directly to its steps, without a surrounding branch.
		if (commands.size() == 1 && commands.getFirst().definition.isStartupHat()) {
			commands = new ArrayList<>(commands);
			commands.addAll(commands.getFirst().bodies.getFirst());
		}
		int width = 0, height = 0, y = 0;
		for (Tile tile : commands) {
			Rect bounds = layout.command(tile, null, 0, y, layout.measure(tile, null));
			Rect painted = paintedCommand(bounds, tile.definition);
			width = Math.max(width, painted.width);
			height = painted.bottom();
			y = connectionY(bounds);
		}
		return new Preview(layout, new Rect(0, 0, width, height), y);
	}

	private static Region commandRegion(ComputerBlockDefinition definition) {
		if (definition.isStartupHat())
			return Region.HAT;
		if (definition.isDeclaration())
			return definition.bodyCount() > 0 ? Region.HAT_MOUTH : Region.HAT_CAP;
		if (definition.bodyCount() > 0)
			return Region.MOUTH;
		return switch (definition.op()) {
			case STOP, BREAK_LOOP, RETURN -> Region.CAP;
			default -> Region.STACK;
		};
	}

	private static Region footRegion(ComputerBlockDefinition definition) { return definition.isDeclaration() ? Region.CLOSED_FOOT : Region.FOOT; }

	private static Rect paintedCommand(Rect bounds, ComputerBlockDefinition definition) {
		return ScratchBlockArt.paintedBounds(bounds, definition.bodyCount() == 0 || definition.isStartupHat()
			? commandRegion(definition) : footRegion(definition));
	}

	// The next block starts on the bottom body pixel, above the tab.
	private static int connectionY(Rect bounds) { return bounds.bottom() - 1; }

	private static Rect hatRow(Rect hat) {
		return new Rect(hat.x, hat.y + HAT_RISE, hat.width, hat.height - HAT_RISE);
	}

	String shorten(String label, int maxWidth) {
		return shorten(font, label, maxWidth);
	}

	@Nullable
	String truncatedDatumText(Placed placed) {
		if (!(placed.element instanceof Datum datum) || datum.type == DataType.ITEM || datum.type == DataType.STOCK_LINK
			|| datum.type == DataType.BOOLEAN)
			return null;
		if (datum.type == DataType.ITEM_TAG) {
			if (datum.text.isEmpty())
				return null;
			int padding = ITEM_TEXT_PADDING + (itemStack(datum).isEmpty() ? 0 : ITEM_ICON_ADVANCE);
			return shorten(datum.text, placed.bounds.width - padding).equals(datum.text) ? null : datum.text;
		}
		String full = dataLabel(datum);
		return shorten(full, placed.bounds.width - LITERAL_TEXT_PADDING).equals(full) ? null : full;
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

	private static boolean showsItemListTitle(Op op, @Nullable Socket socket) {
		return socket != null && socket.isItemCollection() && socket.defaultStructure() == op;
	}

	private static List<String> elseIfSpans() {
		String caption = text("else_if").getString();
		HeaderPattern pattern = HeaderPattern.parse(caption, 1, false);
		return pattern == null ? List.of(caption, "") : pattern.spans;
	}

	private String dataLabel(Datum datum) {
		return switch (datum.type) {
			case BOOLEAN -> text("boolean." + datum.text).getString();
			case NUMBER, TEXT, CHANNEL_NAME -> datum.text;
			case STOCK_LINK -> datum.text.isEmpty() ? text("stock_clear").getString() : datum.text.substring(0, 8);
			case ITEM -> datum.text.isEmpty() ? text("data.item").getString() : datum.text;
			case ITEM_TAG -> datum.text.isEmpty() ? text("data.item_tag").getString() : datum.text;
		};
	}

	private int itemWidth(ItemStack stack, String caption) {
		int padding = ITEM_TEXT_PADDING + (stack.isEmpty() ? 0 : ITEM_ICON_ADVANCE);
		String label = shorten(caption, MAX_ITEM_WIDTH - padding);
		return Math.max(MIN_LITERAL_WIDTH, font.width(label) + padding);
	}

	private String itemLabel(Datum datum, ItemStack stack) {
		return stack.isEmpty() || datum.type == DataType.STOCK_LINK || isTagDatum(datum)
			? dataLabel(datum) : stack.getHoverName().getString();
	}

	private static boolean isTagDatum(Datum datum) {
		return datum.type == DataType.ITEM_TAG || (datum.type == DataType.ITEM && datum.text.strip().startsWith("#"));
	}

	private static ItemStack itemStack(Datum datum) {
		if (datum.type == DataType.STOCK_LINK) {
			ItemStack stack = AllBlocks.STOCK_LINK.asStack();
			if (!datum.text.isEmpty())
				stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
			return stack;
		}
		if (isTagDatum(datum))
			return ComputerItemReference.cyclingTagStack(datum.text);
		return ComputerItemReference.read(datum.text, true);
	}

	static void drawItemIcon(GuiGraphics graphics, ItemStack stack, int x, int y) {
		graphics.pose().pushPose();
		graphics.pose().translate(x, y, 0);
		graphics.pose().scale(ITEM_ICON_SIZE / 16f, ITEM_ICON_SIZE / 16f, 1);
		// Keep item depth within the control's layer without changing lighting normals.
		graphics.pose().last().pose().scale(1, 1, 1 / 256f);
		graphics.renderItem(stack, 0, 0);
		graphics.pose().popPose();
	}

	private void drawItem(GuiGraphics graphics, Rect bounds, ItemStack stack, String caption, int ink) {
		int textX = bounds.x + DATA_TEXT_INSET_X;
		int available = bounds.width - ITEM_TEXT_PADDING;
		if (!stack.isEmpty()) {
			drawItemIcon(graphics, stack, textX, bounds.centeredY(ITEM_ICON_SIZE));
			textX += ITEM_ICON_ADVANCE;
			available -= ITEM_ICON_ADVANCE;
		}
		String label = shorten(caption, available);
		graphics.drawString(font, label, textX, bounds.centeredTextY(font), ink, false);
	}

	static String choiceCaption(Tile owner, Field field) {
		if (field.isOrderResult())
			return OrderResult.displayName(field.selection()).getString();
		String name = field.selection();
		if (!name.isEmpty())
			return name;
		if (field.usesVariableChoice() || owner.referenceDefinition(field) == Op.DEFINE_VARIABLE)
			return text("default_variable_name").getString();
		return text("select_name").getString();
	}

	final class Layout {
		private final Tile activeCommand;
		private final Tile problemBlock;
		private final boolean disabled;
		private final boolean palettePreview;
		private final Insertion insertion;
		private final InlineInput editor;
		private final Map<Tile, Header> headers = new IdentityHashMap<>();
		private final Map<ScratchDraft.Signature, Tile> routines = new HashMap<>();
		private final Map<String, Option> nameLabels = new HashMap<>();
		private final List<Layer> layers = new ArrayList<>();
		private Layer layer;
		private final List<Placed> placed = new ArrayList<>();
		private final Map<Element, Sprite> blockSprites = new IdentityHashMap<>();
		private final Map<Field, Sprite> inputSprites = new IdentityHashMap<>();
		private final Map<Element, List<Sprite>> branches = new IdentityHashMap<>();
		private final List<Drop> drops = new ArrayList<>();
		final Map<Tile, CanvasPosition> declarationPositions = new IdentityHashMap<>();
		private final List<Placed> items = new ArrayList<>();
		private final List<Drop> emptySlots = new ArrayList<>();
		private final List<RowControl> rowControls = new ArrayList<>();
		private final Map<Tile, Rect> modeControls = new IdentityHashMap<>();
		private final List<NameControl> nameControls = new ArrayList<>();
		private Layout(@Nullable Tile activeCommand, @Nullable Tile problemBlock, boolean disabled, boolean palettePreview,
			@Nullable Insertion insertion, @Nullable InlineInput editor) {
			this.activeCommand = activeCommand;
			this.problemBlock = problemBlock;
			this.disabled = disabled;
			this.palettePreview = palettePreview;
			this.insertion = insertion;
			this.editor = editor;
			startLayer(0);
		}

		private void startLayer(long z) {
			layer = new Layer(z);
			layers.add(layer);
		}

		private void orderLayers() {
			layers.sort(Comparator.comparingLong(group -> group.z));
			for (Layer group : layers) {
				placed.addAll(group.placed);
				drops.addAll(group.drops);
			}
		}

		private Option choiceCaption(Tile owner, Field field) {
			if (palettePreview && field.isChannel() && field.selection().isEmpty())
				return Option.plain(text(field.slot.socket() == Socket.REDSTONE_CHANNEL ? "default_channel_name" : "default_network_name").getString());
			if (isSourceField(field))
				return Option.plain(text("select_name").getString());
			if (!field.isOrderResult() && !field.selection().isEmpty())
				return nameLabels.computeIfAbsent(field.selection(), Option::name);
			return Option.plain(ScratchCanvas.choiceCaption(owner, field));
		}

		private int color(int argb) {
			if (!disabled)
				return argb;
			// Desaturate and dim the preview while keeping its light and dark details distinct.
			int gray = ((argb >> 16 & 0xff) + (argb >> 8 & 0xff) + (argb & 0xff)) / 4;
			return (argb & 0xff000000) | gray * 0x010101;
		}

		void render(GuiGraphics graphics, @Nullable Rect visible) {
			graphics.pose().pushPose();
			// Vanilla moves shadowed text forward in Z. Leave room for each piece's depth before the next one.
			int depthSteps = layers.stream().mapToInt(group -> group.pieces.size() + 1).sum();
			graphics.pose().last().pose().scale(1, 1, LAYOUT_DEPTH / depthSteps);
			for (Layer group : layers) {
				for (Piece piece : group.pieces) {
					if (visible == null || piece.bounds().intersects(visible))
						piece.draw(graphics);
					graphics.pose().translate(0, 0, 1);
				}
				// Connected blocks share pixels. Keep their highlights above the faces within this layer.
				for (Piece piece : group.pieces)
					if (piece instanceof Sprite sprite && sprite.commandPart && sprite.outline != 0
						&& (visible == null || sprite.bounds.intersects(visible)))
						ScratchBlockArt.drawOutline(graphics, sprite.bounds, sprite.region, sprite.outline);
				graphics.pose().translate(0, 0, 1);
			}
			graphics.flush();
			graphics.pose().popPose();
		}

		@Nullable
		Rect problemBounds(@Nullable Field field) {
			Sprite sprite = field == null ? null : inputSprites.get(field);
			if (sprite == null && problemBlock != null)
				sprite = blockSprites.get(problemBlock);
			return sprite == null ? null : sprite.bounds;
		}

		Placed blockAt(double x, double y) {
			Rect pixel = new Rect((int) Math.floor(x), (int) Math.floor(y), 1, 1);
			for (Placed block : placed.reversed())
				if (intersectsBlock(pixel, block))
					return block;
			return null;
		}

		int contentBottom() {
			return placed.stream().mapToInt(p -> p.bounds.bottom()).max().orElse(-16);
		}

		List<Placed> roots() {
			return placed.stream().filter(spot -> spot.location.owner() == null).toList();
		}

		@Nullable
		MovingSelection movingSelection(Set<Element> elements) {
			List<Placed> blocks = selected(elements);
			if (blocks.isEmpty())
				return null;
			Layout preview = new Layout(null, null, false, false, null, null);
			for (Placed block : blocks) {
				int x = block.bounds.x, y = block.bounds.y;
				if (block.location instanceof StackPoint point)
					preview.script((Tile) block.element, point, x, y);
				else
					preview.element(block.element, block.location, x, y);
			}
			preview.highlightSelection(blocks);
			return new MovingSelection(blocks, Set.copyOf(elements), declarationPositions, preview);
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
			for (Sprite part : branches.getOrDefault(spot.element, List.of()))
				if (ScratchBlockArt.intersects(area, part.bounds, part.region))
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
				if (value == null || control.point.field().isOrderResult() || covered.contains(control.point.owner()))
					continue;
				Placed spot = new Placed(control.bounds, value, control.point, false, null, false);
				if (matches.test(spot))
					result.add(spot);
			}
			return result;
		}

		void highlightSelection(List<Placed> selection) {
			for (Placed spot : selection) {
				highlightBlock(spot.element);
				// Startup steps have no enclosing branch outline.
				if (spot.element instanceof Tile tile && tile.definition.isStartupHat())
					tile.bodies.getFirst().forEach(this::highlightBlock);
			}
		}

		private void highlightBlock(Element element) {
			outlineBlock(element, SELECTION_EDGE);
		}

		void highlightPlacementIssues(ScratchDraft.PlacementIssues issues) {
			for (Tile tile : issues.problems().keySet())
				outlineBlock(tile, Outline.PROBLEM.tint());
			for (Field field : issues.fields().keySet()) {
				Sprite sprite = inputSprites.get(field);
				if (sprite != null)
					sprite.outline = Outline.PROBLEM.tint();
			}
		}

		@Nullable
		Field fieldAt(@Nullable Placed placed, double x, double y) {
			if (placed == null)
				return null;
			if (placed.element instanceof Tile tile) {
				for (Field field : tile.fields) {
					Sprite sprite = inputSprites.get(field);
					if (sprite != null && sprite.bounds.contains(x, y))
						return field.usesVariableChoice() && field.value instanceof Tile variable ? variable.fields.getFirst() : field;
				}
			}
			return placed.location instanceof InputPoint point ? point.field() : null;
		}

		private void outlineBlock(Element element, int tint) {
			Sprite face = blockSprites.get(element);
			if (face == null)
				return; // The drag preview can temporarily hide this tile.
			face.outline = tint;
			for (Sprite part : branches.getOrDefault(element, List.of()))
				part.outline = tint;
		}

		void highlightItemTargets(boolean stockLink) {
			for (Placed spot : items)
				blockSprites.get(spot.element).outline = GUIDE;
			for (Drop slot : itemInputs())
				if (slot.shape != ScratchValueShape.STOCK_LINK || stockLink)
					highlightInput(slot);
		}

		void highlightInput(Drop target) {
			if (target.location instanceof InputPoint point) {
				Sprite sprite = inputSprites.get(point.field());
				if (sprite != null)
					sprite.outline = GUIDE;
			}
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

		@Nullable
		Rect modeAt(@Nullable Placed placed, double x, double y) {
			Rect field = placed == null ? null : modeControls.get(placed.element);
			return field != null && field.contains(x, y) ? field : null;
		}

		RowControl rowControlAt(Placed picked, double x, double y) {
			for (RowControl control : rowControls)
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
			if (element instanceof Tile tile && tile.definition.isDeclaration())
				return null;
			for (Drop drop : drops.reversed())
				if (drop.location instanceof StackPoint && drop.area.contains(x, y) && draft.canDrop(element, from, drop.location))
					return drop;
			return null;
		}

		Drop inputDropAt(ScratchDraft draft, Element element, Location from, double x, double y, DragBounds bounds) {
			NameControl control = nameControlAt(blockAt(x, y), x, y);
			if (control != null && control.point.isNameChoice() && element instanceof Datum item && item.type == DataType.ITEM)
				return new Drop(control.bounds, control.point, ScratchValueShape.ITEM, false, false);
			if (control != null && !draft.canDrop(element, from, control.point, true))
				return null;
			Drop name = itemInputAt(x, y);
			if (name != null && name.nameSlot() != null)
				return draft.canDrop(element, from, name.location, true) ? name : null;
			for (Drop drop : drops.reversed()) {
				if (!(drop.location instanceof InputPoint point) || point.isFixedName() || !drop.area.contains(x, y))
					continue;
				// Dropping back onto the original slot must not replace an enclosing reporter.
				if (point.equals(from))
					return null;
				if (!draft.canDrop(element, from, point, true))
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
				if ((overlap == bestOverlap && distance >= bestDistance) || !draft.canDrop(element, from, point, true))
					continue;
				best = drop;
				bestOverlap = overlap;
				bestDistance = distance;
			}
			return best;
		}

		private void declarationRoots(ScratchDraft draft) {
			List<Tile> commands = draft.commands;
			for (Tile tile : commands)
				if (tile.op().isRoutineDefinition() && !tile.fields.getFirst().name().isEmpty())
					routines.putIfAbsent(tile.signature(), tile);
			MovingSelection moving = insertion == null ? null : insertion.selection;
			int y = ROOT_MARGIN;
			for (int i = 0; i < commands.size(); i++) {
				Tile tile = commands.get(i);
				startLayer(draft.layer(tile));
				CanvasPosition pos = moving == null ? tile.position : moving.declarationPositions.get(tile);
				if (pos == null)
					pos = new CanvasPosition(ROOT_MARGIN, y);
				declarationPositions.put(tile, pos);
				if (insertion != null && insertion.hides(commands, i)) {
					if (moving != null)
						continue;
					sourceOutline();
					if (tile.position == null)
						y += insertion.preview.bounds.height + ROOT_GAP;
					continue;
				}
				StackPoint point = new StackPoint(null, commands, i, 1, true);
				int bottom = script(tile, point, pos.x(), pos.y());
				if (tile.position == null)
					y = bottom + ROOT_GAP;
			}
		}

		private int script(Tile tile, StackPoint point, int x, int y) {
			Rect script = command(tile, point, x, y, measure(tile, null));
			return tile.definition.isStartupHat()
				? stack(tile.bodies.getFirst(), tile, 1, script.x, connectionY(script), script.width)
				: script.bottom();
		}

		private int stack(List<Tile> stack, @Nullable Tile owner, int depth, int x, int y, int slotWidth) {
			int start = y;
			int lastWidth = slotWidth;
			int above = GUIDE_RADIUS;
			boolean openEnd = owner == null || owner.definition.isStartupHat();
			boolean showSource = insertion != null && insertion.origin() instanceof StackPoint source
				&& !source.declarations() && source.stack() == stack;
			for (int i = 0; i <= stack.size(); i++) {
				Tile tile = i < stack.size() ? stack.get(i) : null;
				if (tile != null && insertion != null && insertion.hides(stack, i))
					continue;
				StackPoint location = new StackPoint(owner, stack, i, depth, false);
				Header header = tile == null ? null : measure(tile, null);
				int width = header == null ? lastWidth : Math.max(lastWidth, header.width);
				int below = header == null ? GUIDE_RADIUS + 1 : (header.height + 1) / 2;
				if (header == null && openEnd)
					below = ScratchBlockArt.TAB_HEIGHT + BLOCK_HEIGHT / 2 + 1;
				boolean empty = tile == null && y == start;
				if (empty)
					width = slotWidth;
				if (insertion != null && insertion.targets(stack) && !insertion.target.declarations()
					&& insertion.target.index() == i) {
					layer.pieces.add(stackGuide(insertion.preview, x, y));
					addStackDrop(insertion.target, x, y, Math.max(width, insertion.preview.bounds.width), above, insertion.preview.stackAdvance + below);
					y += insertion.preview.stackAdvance;
				} else if (empty) {
					// In a C-shaped block the next connection shares the child's last body pixel.
					int height = openEnd ? BLOCK_HEIGHT : BLOCK_HEIGHT - 1;
					if (openEnd) {
						Rect box = ScratchBlockArt.paintedBounds(new Rect(x, y, slotWidth, height), Region.STACK);
						sprite(box, Region.STACK, SHADOW_FILL, SHADOW_EDGE);
					}
					addStackDrop(location, x, y, width, above, height + (openEnd ? ScratchBlockArt.TAB_HEIGHT : 0));
					if (showSource)
						sourceOutline();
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
			if (showSource)
				sourceOutline();
			return y;
		}

		private void sourceOutline() {
			Placed source = insertion.source;
			Rect bounds = source.bounds;
			Piece sourceGuide = source.element.isValue()
				? new Drawing(bounds, graphics -> ScratchBlockArt.drawOutline(graphics, bounds, source.region(), GUIDE))
				: stackGuide(insertion.preview, bounds.x, bounds.y);
			layer.pieces.add(sourceGuide);
		}

		private Piece stackGuide(Preview preview, int x, int y) {
			Rect bounds = new Rect(x, y, preview.bounds.width, preview.bounds.height);
			return new Drawing(bounds, graphics -> preview.renderOutline(graphics, x, y));
		}

		private void addStackDrop(StackPoint location, int x, int y, int width, int above, int below) {
			Rect area = new Rect(x - 3, y - above, width + 6, above + below);
			layer.drops.add(new Drop(area, location, null, false, false));
		}

		private Rect command(Tile tile, @Nullable StackPoint from, int x, int y, Header header) {
			Outline outline = tile == problemBlock ? Outline.PROBLEM : tile == activeCommand ? Outline.ACTIVE : Outline.NONE;
			Rect bounds = header.boundsAt(x, y);
			header(tile, from, bounds, header, outline);
			if (tile.bodies.isEmpty() || tile.definition.isStartupHat())
				return bounds;
			List<Sprite> parts = new ArrayList<>(tile.bodies.size() * 2);
			int bottom = bodies(tile, from, bounds, outline, parts);
			Rect branch = new Rect(x, y, header.width, bottom - y);
			if (from != null)
				branches.put(tile, parts);
			return branch;
		}

		private int bodies(Tile tile, @Nullable StackPoint from, Rect edge, Outline outline, List<Sprite> parts) {
			int tint = tile.definition.color();
			for (int body = 0; body < tile.bodies.size(); body++) {
				int start = connectionY(edge);
				int railIndex = layer.pieces.size();
				int end = stack(tile.bodies.get(body), tile, from == null ? 1 : from.depth() + 1,
					edge.x + BRANCH_INDENT, start, edge.width - BRANCH_INDENT);
				int railY = edge.bottom() + ScratchBlockArt.TAB_HEIGHT;
				// The inner stack and the rail share one column. Paint the rail behind the stack.
				Rect rail = new Rect(edge.x, railY, ScratchBlockArt.RAIL_WIDTH, end - railY);
				Sprite railArt = blockArt(rail, tint, Region.RAIL, outline);
				parts.add(railArt);
				layer.pieces.add(railIndex, railArt);
				boolean divider = body + 1 < tile.bodies.size();
				int next = body + 1;
				boolean elseIf = tile.op() == Op.IF_ELSE && next < tile.fields.size();
				int height = elseIf ? rowHeight(tile, next, next + 1) : BLOCK_HEIGHT;
				edge = new Rect(edge.x, end, edge.width, divider ? height : BRANCH_FOOT_HEIGHT);
				Sprite edgeArt = blockArt(edge, tint, divider ? Region.MIDDLE : footRegion(tile.definition), outline);
				parts.add(edgeArt);
				layer.pieces.add(edgeArt);
				if (divider) {
					int left = edge.x + NON_DATA_TEXT_INSET_X;
					if (elseIf) {
						List<String> spans = elseIfSpans();
						String prefix = spans.getFirst();
						String suffix = spans.getLast();
						if (!prefix.isEmpty())
							label(prefix, left, edge, BLOCK_INK);
						Rect socket = socketBounds(tile, tile.fields.get(next), left + font.width(prefix), edge.y, height);
						input(tile, tile.fields.get(next), socket, from == null ? 1 : from.depth() + 1, ScratchValueShape.BOOLEAN, false, false);
						if (!suffix.isEmpty())
							label(suffix, socket.right() + SLOT_MARGIN, edge, BLOCK_INK);
					} else {
						label(text("else").getString(), left, edge, BLOCK_INK);
					}
					if (tile.op() == Op.IF_ELSE && (elseIf || tile.fields.size() < tile.op().maxInputs()))
						rowControl(tile, elseIf ? next : -1, edge.right() - NON_DATA_TEXT_INSET_X - ROW_CONTROL_SIZE,
							edge.centeredY(ROW_CONTROL_SIZE));
				}
			}
			return edge.bottom();
		}

		private static int blockInk(int tint) {
			int brightness = 299 * (tint >> 16 & 255) + 587 * (tint >> 8 & 255) + 114 * (tint & 255);
			return brightness >= 170_000 ? VALUE_INK : BLOCK_INK;
		}

		private Sprite header(Tile tile, @Nullable Location from, Rect bounds, Header header, Outline outline) {
			int tint = tile.definition.color();
			Sprite face = tile.definition.shape() == Shape.COMMAND
				? art(bounds, tint, commandRegion(tile.definition), outline)
				: sprite(bounds, ScratchValueShape.of(tile).region, tint,
					tile == problemBlock ? Outline.PROBLEM.tint() : outline.tint());
			if (from != null) {
				layer.placed.add(new Placed(bounds, tile, from, false, null, false));
				blockSprites.put(tile, face);
			}
			int inputDepth = from == null ? 1 : from.depth() + 1;
			if (tile.op().isCollection()) {
				InputPoint parent = from instanceof InputPoint point ? point : null;
				itemList(tile, bounds, header, inputDepth, parent);
				return face;
			}
			int left = bounds.x + header.inset;
			Rect row = tile.definition.isDeclaration() ? hatRow(bounds) : bounds;
			int ink = blockInk(tint);
			for (int i = 0; i < header.spans.size(); i++) {
				String span = header.spans.get(i);
				if (!span.isEmpty())
					label(span, left, row, ink);
				if (i < header.sockets.size()) {
					Rect socket = header.socketAt(i, bounds);
					int fieldIndex = header.sockets.get(i).fieldIndex;
					if (fieldIndex == MODE_FIELD) {
						modeControls.put(tile, socket);
						controlArt(tile, socket, Region.MODE_TEXT);
						label(tile.definition.caption().getString(), socket.x + DATA_TEXT_INSET_X, socket, ink);
						dropdownArrow(socket, ink);
					} else {
						Field field = tile.fields.get(fieldIndex);
						ScratchValueShape expected = ScratchValueShape.forInput(tile, fieldIndex);
						boolean allowsItemTag = expected == ScratchValueShape.ITEM_TAG
							|| field.slot.socket().isItemCollection()
							|| (expected == ScratchValueShape.ITEM && tile.op() == Op.ORDER_ITEM);
						input(tile, field, socket, inputDepth, expected, false, allowsItemTag);
					}
					left = socket.right() + SLOT_MARGIN;
				}
			}
			if (tile.op().hasParameters()) {
				int x = bounds.right() - header.inset - ROW_CONTROL_SIZE;
				int y = row.centeredY(ROW_CONTROL_SIZE);
				if (canAddParameter(tile)) {
					rowControl(tile, -1, x, y);
					x -= ROW_CONTROL_SIZE + SLOT_MARGIN;
				}
				if (canRemoveParameter(tile))
					rowControl(tile, tile.fields.size() - 1, x, y);
			}
			return face;
		}

		private Rect element(Element element, @Nullable Location from, int x, int y) {
			if (element instanceof Tile tile) {
				Header header = measure(tile, null);
				Rect bounds = header.boundsAt(x, y);
				header(tile, from, bounds, header, Outline.NONE);
				return bounds;
			}
			Datum datum = (Datum) element;
			Rect bounds = new Rect(x, y, dataWidth(datum, false), DATUM_HEIGHT);
			datum(datum, from, bounds, false, null, false, Outline.NONE);
			return bounds;
		}

		private void input(Tile tile, Field field, Rect socket, int depth, ScratchValueShape expected, boolean coloredItems,
			boolean allowsItemTag) {
			InputPoint point = new InputPoint(tile, field, depth);
			Element contents = visibleValue(field);
			if (tile.showsDropdown(field)) {
				nameControls.add(new NameControl(socket, point));
				if (point.isNameChoice())
					layer.drops.add(new Drop(socket, point, expected, coloredItems, allowsItemTag));
				Sprite face = dropdown(socket, choiceCaption(tile, field), isSourceField(field) ? GUIDE : 0);
				inputSprites.put(field, face);
				if (field.usesVariableChoice() && field.value instanceof Tile variable)
					inputSprites.put(variable.fields.getFirst(), face);
				if (field.value != null)
					blockSprites.put(field.value, face);
				return;
			}
			Drop drop = new Drop(socket, point, expected, coloredItems, allowsItemTag);
			// Register the outer slot first so drops can prefer nested slots.
			layer.drops.add(drop);
			if (contents == null) {
				inputSprites.put(field, sprite(socket, expected.region, SOCKET_FILL, isSourceField(field) ? GUIDE : SOCKET_EDGE));
				emptySlots.add(drop);
				return;
			}
			ScratchValueShape actual = ScratchValueShape.of(contents);
			boolean singleItem = field.slot.socket().isItemCollection()
				&& (actual == ScratchValueShape.ITEM || actual == ScratchValueShape.ITEM_TAG || actual == ScratchValueShape.TEXT);
			boolean tagInItem = actual == ScratchValueShape.ITEM_TAG && expected == ScratchValueShape.ITEM && allowsItemTag;
			boolean different = expected != ScratchValueShape.ANY && actual != expected && !singleItem && !tagInItem
				&& !(point.isFixedName() && actual == ScratchValueShape.ITEM);
			Outline outline = different && actual != ScratchValueShape.ANY ? Outline.MISMATCH : Outline.NONE;
			if (different)
				sprite(socket, expected.region, SOCKET_FILL, SOCKET_EDGE);
			Sprite face = contents instanceof Tile child ? header(child, point, socket, measure(child, field.slot.socket()), outline)
				: datum((Datum) contents, point, socket, coloredItems, expected, allowsItemTag, outline);
			inputSprites.put(field, face);
		}

		private Sprite dropdown(Rect bounds, Option option, int outline) {
			Sprite face = sprite(bounds, Region.TEXT, LITERAL_TINT, outline);
			int x = bounds.x + DATA_TEXT_INSET_X;
			if (option.icon() != null)
				layer.pieces.add(new Drawing(bounds, graphics -> drawItemIcon(graphics, option.icon(), x, bounds.centeredY(ITEM_ICON_SIZE))));
			label(option.label(), x + option.iconWidth(), bounds, VALUE_INK);
			dropdownArrow(bounds, VALUE_INK);
			return face;
		}

		private void dropdownArrow(Rect bounds, int ink) {
			int x = bounds.right() - DATA_TEXT_INSET_X - 5;
			int y = bounds.centeredY(3);
			layer.pieces.add(new Drawing(bounds, graphics -> {
				for (int i = 0; i < 3; i++)
					graphics.fill(x + i, y + i, x + 5 - i, y + i + 1, color(ink));
			}));
		}

		private Sprite datum(Datum datum, @Nullable Location from, Rect bounds, boolean coloredItems,
			@Nullable ScratchValueShape expected, boolean allowsItemTag, Outline outline) {
			Sprite face = sprite(bounds, ScratchValueShape.of(datum).region, LITERAL_TINT, outline.tint());
			if (from != null) {
				Placed placement = new Placed(bounds, datum, from, coloredItems, expected, allowsItemTag);
				layer.placed.add(placement);
				blockSprites.put(datum, face);
				if (datum.type == DataType.ITEM && placement.nameSlot() == null)
					items.add(placement);
			}
			Option name = from instanceof InputPoint point && point.isFixedName() ? itemName(datum) : null;
			if (editor != null && editor.spot.element == datum) {
				editor.place(bounds);
				layer.pieces.add(new Drawing(bounds, graphics -> editor.renderWidget(graphics, 0, 0, 0)));
			} else if (name != null && name.icon() != null) {
				itemContent(bounds, datum, name.icon(), name.label());
			} else if (datum.type == DataType.ITEM || datum.type == DataType.ITEM_TAG || datum.type == DataType.STOCK_LINK) {
				ItemStack stack = itemStack(datum);
				itemContent(bounds, datum, stack, itemLabel(datum, stack));
			} else {
				boolean centered = datum.type == DataType.BOOLEAN;
				int padding = centered ? BOOLEAN_TEXT_PADDING : LITERAL_TEXT_PADDING;
				String value = shorten(dataLabel(datum), bounds.width - padding);
				int x = bounds.x + (centered ? (bounds.width - font.width(value)) / 2 : DATA_TEXT_INSET_X);
				label(value, x, bounds, VALUE_INK);
			}
			return face;
		}

		private void itemContent(Rect bounds, Datum datum, ItemStack initialStack, String caption) {
			boolean dynamic = isTagDatum(datum);
			layer.pieces.add(new Drawing(bounds, graphics -> {
				ItemStack stack = dynamic ? itemStack(datum) : initialStack;
				drawItem(graphics, bounds, stack, caption, color(VALUE_INK));
			}));
		}

		private void itemList(Tile tile, Rect bounds, Header header, int depth, @Nullable InputPoint parent) {
			int x = bounds.x + header.inset;
			int controlX = bounds.right() - header.inset - ROW_CONTROL_SIZE;
			boolean map = tile.op() == Op.MAP;
			Socket parentSocket = parent == null ? null : parent.field().slot.socket();
			Op parentOp = parent == null ? null : parent.owner().op();
			boolean coloredItems = parentOp != null && parentOp.hasFrequencyInput();
			boolean itemList = !map && (coloredItems || parentSocket == Socket.STOCK_ITEMS);
			boolean itemMap = map && parentSocket == Socket.ORDER_ITEMS;
			boolean itemTagsAllowed = (!map && parentSocket == Socket.STOCK_ITEMS) || itemMap;
			ScratchValueShape itemShape = itemList || itemMap ? ScratchValueShape.ITEM : ScratchValueShape.ANY;
			ScratchValueShape quantityShape = itemMap ? ScratchValueShape.NUMBER : ScratchValueShape.ANY;
			Rect title = new Rect(bounds.x, bounds.y, bounds.width, BLOCK_HEIGHT);
			int ink = blockInk(tile.definition.color());
			label(header.spans.getFirst(), x, title, ink);
			if (tile.fields.size() < tile.op().maxInputs())
				rowControl(tile, -1, controlX, title.centeredY(ROW_CONTROL_SIZE));
			int rowSize = tile.definition.slots().size();
			for (int index = 0; index < tile.fields.size(); index += rowSize) {
				Rect item = header.socketAt(index, bounds);
				input(tile, tile.fields.get(index), item, depth, itemShape, coloredItems, itemTagsAllowed);
				if (map) {
					label(header.spans.get(1), item.right() + SLOT_MARGIN, item, ink);
					input(tile, tile.fields.get(index + 1), header.socketAt(index + 1, bounds), depth, quantityShape, false, false);
				}
				rowControl(tile, index / rowSize, controlX, item.centeredY(ROW_CONTROL_SIZE));
			}
		}

		private void rowControl(Tile tile, int row, int x, int y) {
			Rect bounds = new Rect(x, y, ROW_CONTROL_SIZE, ROW_CONTROL_SIZE);
			rowControls.add(new RowControl(bounds, tile, row));
			controlArt(tile, bounds, Region.ROW_BUTTON);
			int centerX = x + ROW_CONTROL_SIZE / 2;
			int centerY = y + ROW_CONTROL_SIZE / 2;
			int ink = color(blockInk(tile.definition.color()));
			layer.pieces.add(new Drawing(bounds, graphics -> {
				graphics.pose().pushPose();
				graphics.pose().translate(centerX, centerY, 0);
				// Half-pixel coordinates center a one-pixel stroke in the even-sized button.
				graphics.pose().scale(0.5f, 0.5f, 1);
				graphics.fill(-ROW_SIGN_LENGTH, -1, ROW_SIGN_LENGTH, 1, ink);
				if (row < 0)
					graphics.fill(-1, -ROW_SIGN_LENGTH, 1, ROW_SIGN_LENGTH, ink);
				graphics.pose().popPose();
			}));
		}

		private Header measureCollection(Tile tile, @Nullable Socket parentSocket, int inset) {
			String title = (showsItemListTitle(tile.op(), parentSocket) ? text("item_list") : tile.definition.name()).getString();
			String separator = parentSocket == Socket.ORDER_ITEMS ? "×" : "→";
			int separatorWidth = tile.op() == Op.MAP ? font.width(separator) : 0;
			int width = 2 * inset + font.width(title);
			if (tile.fields.size() < tile.op().maxInputs())
				width += SLOT_MARGIN + ROW_CONTROL_SIZE;
			int y = BLOCK_HEIGHT;
			int rowSize = tile.definition.slots().size();
			List<HeaderSocket> sockets = new ArrayList<>(tile.fields.size());
			for (int start = 0; start < tile.fields.size(); start += rowSize) {
				int end = start + rowSize;
				int height = rowHeight(tile, start, end);
				int left = inset;
				for (int i = start; i < end; i++) {
					if (i > start)
						left += separatorWidth;
					Rect socket = socketBounds(tile, tile.fields.get(i), left, y, height);
					sockets.add(new HeaderSocket(socket, i));
					left = socket.right() + SLOT_MARGIN;
				}
				width = Math.max(width, left + ROW_CONTROL_SIZE + inset);
				y += height;
			}
			return new Header(width, y, inset, List.of(title, separator), sockets);
		}

		private String resolveItemListTitle(Tile tile, String template) {
			if (!template.contains(ITEM_LIST_MARKER))
				return template;
			boolean inlineTitle = tile.fields.stream().anyMatch(field ->
				visibleValue(field) instanceof Tile child && showsItemListTitle(child.op(), field.slot.socket()));
			return template.replace(ITEM_LIST_MARKER, inlineTitle ? "" : text("item_list").getString());
		}

		private boolean canAddParameter(Tile tile) {
			if (tile.op().isRoutineDefinition())
				return tile.fields.size() < tile.op().maxInputs();
			Tile routine = routines.get(tile.signature());
			return routine != null && tile.fields.size() < routine.fields.size();
		}

		private boolean canRemoveParameter(Tile tile) {
			if (tile.op().isRoutineDefinition())
				return tile.fields.size() > 1;
			Tile routine = routines.get(tile.signature());
			return routine != null && tile.fields.size() > routine.fields.size();
		}

		private Header measure(Tile tile, @Nullable Socket parentSocket) {
			Header known = headers.get(tile);
			if (known != null)
				return known;
			boolean dataStyle = tile.op().isCollection() || tile.definition.compact();
			int inset = dataStyle ? DATA_TEXT_INSET_X : NON_DATA_TEXT_INSET_X;
			if (tile.op().isCollection()) {
				Header listHeader = measureCollection(tile, parentSocket, inset);
				headers.put(tile, listHeader);
				return listHeader;
			}
			// Subsequent conditions have their own headers between branch bodies.
			int headerFields = tile.op() == Op.IF_ELSE ? 1 : tile.fields.size();
			boolean hasMode = !tile.definition.saved().mode().isEmpty() && !tile.definition.missing();
			String template = resolveItemListTitle(tile, tile.definition.label().getString());
			if (tile.op().hasParameters()) {
				String arguments = IntStream.rangeClosed(2, headerFields).mapToObj(i -> "{" + i + "}")
					.collect(Collectors.joining(", "));
				template = template.replace("{2}", arguments);
			}
			HeaderPattern pattern = HeaderPattern.parse(template, headerFields, hasMode);
			if (pattern == null)
				pattern = HeaderPattern.fallback(tile.definition.name().getString(), headerFields, hasMode);
			List<String> spans = pattern.spans;
			if (tile.op().isRoutineCall()) {
				Tile routine = routines.get(tile.signature());
				if (routine != null) {
					for (int i = 0; i < pattern.fieldOrder.size(); i++) {
						int index = pattern.fieldOrder.get(i);
						if (index > 0 && index < routine.fields.size())
							spans.set(i, spans.get(i) + " " + shorten(nameLabels.computeIfAbsent(
								routine.fields.get(index).name(), Option::name).label(), 54));
					}
				}
			}
			boolean command = tile.definition.shape() == Shape.COMMAND;
			int minWidth = command ? ScratchBlockArt.COMMAND_WIDTH : ScratchBlockArt.MIN_VALUE_WIDTH;
			int rowHeight = rowHeight(tile, 0, headerFields);
			int rise = tile.definition.isDeclaration() ? HAT_RISE : 0;

			int left = inset;
			List<HeaderSocket> sockets = new ArrayList<>(pattern.fieldOrder.size());
			for (int i = 0; i < pattern.fieldOrder.size(); i++) {
				left += font.width(spans.get(i));
				int fieldIndex = pattern.fieldOrder.get(i);
				Rect socket = fieldIndex == MODE_FIELD ? dropdownBounds(tile.definition.caption().getString(), left, rise, rowHeight)
					: socketBounds(tile, tile.fields.get(fieldIndex), left, rise, rowHeight);
				if (command && !tile.definition.isDeclaration() && socket.intersects(COMMAND_NOTCH))
					socket = new Rect(COMMAND_NOTCH.right() + 1, socket.y, socket.width, socket.height);
				sockets.add(new HeaderSocket(socket, fieldIndex));
				left = socket.right() + SLOT_MARGIN;
			}
			int width = left + font.width(spans.getLast()) + inset;
			if (tile.op().hasParameters()) {
				if (canAddParameter(tile))
					width += ROW_CONTROL_SIZE + SLOT_MARGIN;
				if (canRemoveParameter(tile))
					width += ROW_CONTROL_SIZE + SLOT_MARGIN;
			}
			if (tile.op() == Op.IF_ELSE) {
				List<String> divider = elseIfSpans();
				int labelEnd = inset + font.width(divider.getFirst());
				int suffixWidth = font.width(divider.getLast());
				width = Math.max(width, 2 * inset + font.width(text("else").getString()) + SLOT_MARGIN + ROW_CONTROL_SIZE);
				for (int i = 1; i < tile.fields.size(); i++) {
					Rect condition = socketBounds(tile, tile.fields.get(i), labelEnd, 0, rowHeight(tile, i, i + 1));
					width = Math.max(width, condition.right() + SLOT_MARGIN + suffixWidth + ROW_CONTROL_SIZE + inset);
				}
			}
			if (tile.definition.isStartupHat()) {
				width = Math.max(102, width);
			} else if (tile.definition.bodyCount() > 0) {
				width = Math.max(BRANCH_INDENT + ScratchBlockArt.COMMAND_WIDTH, width);
				for (List<Tile> body : tile.bodies) {
					for (int i = 0; i < body.size(); i++)
						if (insertion == null || !insertion.hides(body, i))
							width = Math.max(width, BRANCH_INDENT + measure(body.get(i), null).width);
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
			for (int i = start; i < end; i++) {
				Field field = tile.fields.get(i);
				if (!tile.showsDropdown(field) && visibleValue(field) instanceof Tile child)
					height = Math.max(height, measure(child, field.slot.socket()).height + SLOT_PADDING);
			}
			return height;
		}

		@Nullable
		private Element visibleValue(Field field) {
			// Preview an edited empty socket without inserting anything into the draft until commit.
			if (field.value == null && editor != null && editor.spot.location instanceof InputPoint point && point.field() == field)
				return editor.spot.element;
			return isSourceField(field) ? null : field.value;
		}

		private boolean isSourceField(Field field) {
			return insertion != null && (insertion.origin() instanceof InputPoint source && source.field() == field
				|| field.value != null && insertion.lifts(field.value));
		}

		@Nullable
		private Option itemName(Datum datum) {
			// Channel labels and names from older programs may store an item ID as plain text.
			return datum.type == DataType.TEXT && datum.text.indexOf(':') > 0
				? nameLabels.computeIfAbsent(datum.text.strip(), Option::name) : null;
		}

		private int dataWidth(Datum datum, boolean fixedName) {
			if (editor != null && editor.spot.element == datum)
				return editor.slotWidth();
			Option name = fixedName ? itemName(datum) : null;
			if (name != null && name.icon() != null)
				return itemWidth(name.icon(), name.label());
			return switch (datum.type) {
				case BOOLEAN -> Region.BOOLEAN.width();
				case ITEM, ITEM_TAG, STOCK_LINK -> {
					ItemStack stack = itemStack(datum);
					yield itemWidth(stack, itemLabel(datum, stack));
				}
				case NUMBER, TEXT, CHANNEL_NAME -> Math.clamp(font.width(dataLabel(datum)) + LITERAL_TEXT_PADDING, MIN_LITERAL_WIDTH, MAX_LITERAL_WIDTH);
			};
		}

		private Rect socketBounds(Tile owner, Field field, int left, int y, int rowHeight) {
			if (owner.showsDropdown(field)) {
				Option option = choiceCaption(owner, field);
				Rect text = dropdownBounds(option.label(), left, y, rowHeight);
				return new Rect(text.x, text.y, text.width + option.iconWidth(), text.height);
			}
			int x = left + SLOT_MARGIN;
			Element value = visibleValue(field);
			if (value instanceof Tile child) {
				Header header = measure(child, field.slot.socket());
				return header.boundsAt(x, y + (rowHeight - header.height) / 2);
			}
			int width = value instanceof Datum datum
				? dataWidth(datum, field.slot.isFixedName() || field.slot.socket() == Socket.CHANNEL_LABEL) : switch (field.slot.socket()) {
				case LIST, MAP, LIST_REFERENCE, MAP_REFERENCE, LIST_TARGET, MAP_TARGET, STOCK_ITEMS, ORDER_ITEMS, VARIABLE_NAME, STOCK_LINK -> 58;
				default -> field.slot.hint() == Hint.BOOLEAN ? Region.BOOLEAN.width() : 26;
			};
			return new Rect(x, y + (rowHeight - DATUM_HEIGHT) / 2, width, DATUM_HEIGHT);
		}

		private Rect dropdownBounds(String caption, int left, int y, int rowHeight) {
			int width = Math.max(MIN_LITERAL_WIDTH, font.width(caption) + LITERAL_TEXT_PADDING) + DROPDOWN_ARROW_WIDTH;
			return new Rect(left + SLOT_MARGIN, y + (rowHeight - DATUM_HEIGHT) / 2, width, DATUM_HEIGHT);
		}

		private Sprite art(Rect bounds, int tint, Region region, Outline outline) {
			Sprite sprite = blockArt(bounds, tint, region, outline);
			layer.pieces.add(sprite);
			return sprite;
		}

		private Sprite blockArt(Rect bounds, int tint, Region region, Outline outline) {
			Rect painted = ScratchBlockArt.paintedBounds(bounds, region);
			return new Sprite(painted, region, color(tint), color(outline.tint()), true);
		}

		private void controlArt(Tile tile, Rect bounds, Region region) {
			sprite(bounds, region, tile.definition.color(), 0);
		}

		private Sprite sprite(Rect bounds, Region region, int tint, int outline) {
			Sprite sprite = new Sprite(bounds, region, color(tint), color(outline), false);
			layer.pieces.add(sprite);
			return sprite;
		}

		private void label(String label, int x, Rect bounds, int ink) {
			int y = bounds.centeredTextY(font);
			layer.pieces.add(new Drawing(new Rect(x, y, font.width(label), font.lineHeight),
				graphics -> graphics.drawString(font, label, x, y, color(ink), ink == BLOCK_INK)));
		}
	}

	private static final class Layer {
		private final long z;
		private final List<Piece> pieces = new ArrayList<>();
		private final List<Placed> placed = new ArrayList<>();
		private final List<Drop> drops = new ArrayList<>();

		private Layer(long z) {
			this.z = z;
		}
	}

	record MovingSelection(List<Placed> blocks, Set<Element> elements, Map<Tile, CanvasPosition> declarationPositions, Layout preview) {}

	record Insertion(@Nullable Placed source, @Nullable Preview preview, @Nullable StackPoint target, @Nullable MovingSelection selection) {
		@Nullable Location origin() { return source == null ? null : source.location; }

		boolean lifts(Element element) { return selection != null && selection.elements.contains(element); }

		// A selection can lift the first command and leave the rest of the stack behind.
		boolean hidesStack(List<Tile> stack) {
			return selection == null ? hides(stack, 0) : stack.stream().allMatch(this::lifts);
		}

		boolean hides(List<Tile> stack, int index) {
			if (selection != null)
				return lifts(stack.get(index));
			return origin() instanceof StackPoint source && source.stack() == stack
				&& (source.declarations() ? index == source.index() : index >= source.index());
		}

		// Different branches of an if/else can have equal (empty) lists.
		boolean targets(List<Tile> stack) { return target != null && target.stack() == stack; }
	}

	record Preview(Layout layout, Rect bounds, int stackAdvance) {
		@Nullable
		Rect modeAt(double x, double y) {
			for (Rect area : layout.modeControls.values())
				if (area.contains(x, y))
					return area;
			return null;
		}

		void renderOutline(GuiGraphics graphics, int x, int y) {
			graphics.pose().pushPose();
			graphics.pose().translate(x, y, 0);
			for (Piece piece : layout.layer.pieces)
				if (piece instanceof Sprite sprite && sprite.commandPart)
					ScratchBlockArt.drawOutline(graphics, sprite.bounds, sprite.region, GUIDE);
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
		int centeredY(int contentHeight) { return y + (height - contentHeight) / 2; }
		// Match AbstractWidget's one-pixel baseline adjustment for button labels.
		int centeredTextY(Font font) { return centeredY(font.lineHeight) + 1; }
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

	record Drop(Rect area, Location location, @Nullable ScratchValueShape shape, boolean includeItemColor, boolean allowsItemTag) {
		@Nullable
		InputPoint itemSlot() {
			if (location instanceof InputPoint point && (shape == ScratchValueShape.STOCK_LINK || point.isNameChoice()))
				return point;
			if (location instanceof InputPoint point && point.field().value == null
				&& (shape == ScratchValueShape.ITEM || shape == ScratchValueShape.ANY || point.field().slot.socket().isItemCollection()))
				return point;
			return nameSlot();
		}

		@Nullable
		InputPoint nameSlot() {
			return location instanceof InputPoint point && point.isFixedName() ? point : null;
		}
	}

	record Placed(Rect bounds, Element element, Location location, boolean includeItemColor, @Nullable ScratchValueShape expected,
		boolean allowsItemTag) {
		private Region region() {
			if (location instanceof InputPoint point && point.owner().showsDropdown(point.field()))
				return Region.TEXT;
			if (element instanceof Tile tile && tile.definition.shape() == Shape.COMMAND)
				return commandRegion(tile.definition);
			return ScratchValueShape.of(element).region;
		}

		@Nullable
		InputPoint nameSlot() {
			return location instanceof InputPoint point && point.isFixedName() ? point : null;
		}

		Datum item() { return element instanceof Datum datum && datum.type == DataType.ITEM ? datum : null; }
	}
	record RowControl(Rect bounds, Tile tile, int row) {}
	record NameControl(Rect bounds, InputPoint point) {}
	private record HeaderSocket(Rect bounds, int fieldIndex) {}

	private record Header(int width, int height, int inset, List<String> spans, List<HeaderSocket> sockets) {
		Rect boundsAt(int x, int y) { return new Rect(x, y, width, height); }

		Rect socketAt(int index, Rect bounds) {
			Rect socket = sockets.get(index).bounds;
			return new Rect(bounds.x + socket.x, bounds.y + socket.y, socket.width, socket.height);
		}
	}

	private record HeaderPattern(List<String> spans, List<Integer> fieldOrder) {
		@Nullable
		static HeaderPattern parse(String pattern, int fieldCount, boolean hasMode) {
			int controlCount = fieldCount + (hasMode ? 1 : 0);
			List<String> spans = new ArrayList<>(controlCount + 1);
			List<Integer> fieldOrder = new ArrayList<>(controlCount);
			boolean[] seen = new boolean[fieldCount];
			boolean modeSeen = false;
			int inputs = 0;
			int end = 0;
			Matcher marker = HEADER_MARKER.matcher(pattern);
			while (marker.find()) {
				String token = marker.group(1);
				int fieldIndex;
				if ("mode".equals(token)) {
					if (!hasMode || modeSeen)
						return null;
					modeSeen = true;
					fieldIndex = MODE_FIELD;
				} else {
					try {
						fieldIndex = Integer.parseInt(token) - 1;
					} catch (NumberFormatException invalid) {
						return null;
					}
					if (fieldIndex < 0 || fieldIndex >= fieldCount || seen[fieldIndex])
						return null;
					seen[fieldIndex] = true;
					inputs++;
				}
				spans.add(pattern.substring(end, marker.start()).strip());
				fieldOrder.add(fieldIndex);
				end = marker.end();
			}
			if (inputs != fieldCount)
				return null;
			spans.add(pattern.substring(end).strip());
			if (hasMode && !modeSeen) {
				fieldOrder.add(MODE_FIELD);
				spans.add("");
			}
			return new HeaderPattern(spans, fieldOrder);
		}

		static HeaderPattern fallback(String caption, int fieldCount, boolean hasMode) {
			List<Integer> fieldOrder = new ArrayList<>(fieldCount + (hasMode ? 1 : 0));
			for (int i = 0; i < fieldCount; i++)
				fieldOrder.add(i);
			if (hasMode)
				fieldOrder.add(MODE_FIELD);
			List<String> spans = new ArrayList<>(Collections.nCopies(fieldOrder.size() + 1, ""));
			spans.set(0, caption.strip());
			return new HeaderPattern(spans, fieldOrder);
		}
	}
	private sealed interface Piece permits Sprite, Drawing {
		Rect bounds();
		void draw(GuiGraphics graphics);
	}

	private record Drawing(Rect bounds, Consumer<GuiGraphics> render) implements Piece {
		@Override public void draw(GuiGraphics graphics) { render.accept(graphics); }
	}

	private static final class Sprite implements Piece {
		private final Rect bounds;
		private final Region region;
		private final int tint;
		private final boolean commandPart;
		private int outline;

		private Sprite(Rect bounds, Region region, int tint, int outline, boolean commandPart) {
			this.bounds = bounds;
			this.region = region;
			this.tint = tint;
			this.outline = outline;
			this.commandPart = commandPart;
		}

		@Override public Rect bounds() { return bounds; }
		@Override public void draw(GuiGraphics graphics) {
			ScratchBlockArt.drawTinted(graphics, bounds, region, tint, commandPart ? 0 : outline);
		}
	}
}
