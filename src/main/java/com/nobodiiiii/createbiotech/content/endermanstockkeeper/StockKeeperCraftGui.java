package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.AllKeys;
import com.simibubi.create.foundation.gui.AllGuiTextures;
import com.simibubi.create.foundation.gui.AllIcons;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** The same sheets as the Stock Keeper, Requester and Clipboard, at native GUI scale. */
final class StockKeeperCraftGui {
	private static final ResourceLocation DETAIL = CreateBiotech.asResource("textures/gui/stock_keeper_craft.png");
	private static final ResourceLocation STOCK = AllGuiTextures.STOCK_KEEPER_REQUEST_HEADER.location;
	private static final ResourceLocation REQUESTER = AllGuiTextures.REDSTONE_REQUESTER.location;
	private static final ResourceLocation CATEGORIES = AllGuiTextures.STOCK_KEEPER_CATEGORY_FOOTER.location;
	static final int INK = 0x4A2D31;
	static final int LABEL = 0x714A40;
	static final int GREEN = 0x28704B;
	static final int RED = 0xAB382F;
	static final int PURPLE = 0x774990;

	private StockKeeperCraftGui() {}

	// Only repeat one plain column. This keeps the corners intact and skips baked-in
	// controls (search field, clipboard clip, and footer confirmation button).
	private static void strip(GuiGraphics graphics, ResourceLocation sheet, int x, int y, int width, int height,
		int u, int v, int sourceWidth, int left, int right) {
		graphics.blit(sheet, x, y, u, v, left, height);
		graphics.blit(sheet, x + left, y, width - left - right, height, u + left, v, 1, height, 256, 256);
		graphics.blit(sheet, x + width - right, y, u + sourceWidth - right, v, right, height);
	}

	static void frame(GuiGraphics graphics, int x, int y, int width, int height, Component title) {
		strip(graphics, STOCK, x, y, width, 20, 16, 0, 224, 24, 24);
		for (int row = 20; row < height - 32; row += 20)
			strip(graphics, STOCK, x + 8, y + row, width - 16, Math.min(20, height - 32 - row), 24, 48, 208, 13, 13);
		strip(graphics, CATEGORIES, x + 8, y + height - 32, width - 16, 32, 32, 80, 192, 4, 4);
		graphics.blit(DETAIL, x + 23, y, 0, 64, 22, 18, 64, 84);
		Font font = Minecraft.getInstance().font;
		String label = font.plainSubstrByWidth(title.getString(), width - 96);
		graphics.drawString(font, label, x + (width - font.width(label)) / 2, y + 4, LABEL, false);
	}

	static void paper(GuiGraphics graphics, int x, int y, int width, int height) {
		// Use the worn paper edges without the metal clip at the top.
		ResourceLocation sheet = AllGuiTextures.CLIPBOARD.location;
		strip(graphics, sheet, x, y, width, 18, 31, 26, 193, 40, 42);
		strip(graphics, sheet, x, y + 18, width, height - 36, 31, 54, 193, 40, 42);
		strip(graphics, sheet, x, y + height - 18, width, 18, 31, 229, 193, 40, 42);
	}

	// Apply the same vertical correction to the requester's field surrounds
	// and to the corresponding mouse hit areas.
	static int fieldTop(int y) {
		return y - 2;
	}

	static void slot(GuiGraphics graphics, int x, int y, ItemStack stack) {
		int top = fieldTop(y);
		graphics.blit(REQUESTER, x, top, 39, 43, 18, 18);
		graphics.renderItem(stack, x + 1, top + 1);
	}

	static void quantity(GuiGraphics graphics, int x, int y, int width) {
		strip(graphics, REQUESTER, x, fieldTop(y), width, 18, 39, 43, 18, 2, 2);
	}

	static void address(GuiGraphics graphics, int x, int y, int width) {
		strip(graphics, REQUESTER, x, fieldTop(y), width, 25, 42, 74, 159, 26, 4);
	}

	static void parcel(GuiGraphics graphics, int x, int y, ItemStack box) {
		graphics.blit(DETAIL, x, y, 0, 0, 64, 64, 64, 84);
		graphics.pose().pushPose();
		graphics.pose().translate(x + 16, y + 16, 0);
		graphics.pose().scale(2, 2, 1);
		graphics.renderItem(box, 0, 0);
		graphics.pose().popPose();
	}

	static void source(GuiGraphics graphics, int x, int y, GaugeCraftPreviewTree.Row line) {
		graphics.blit(DETAIL, x, y, line.missing() ? 40 : line.stocked() ? 32 : 24, 64, 8, 8, 64, 84);
	}

	static void progress(GuiGraphics graphics, int x, int y, int width, int completed, int total) {
		AllGuiTextures bg = AllGuiTextures.TRAIN_HUD_SPEED_BG;
		AllGuiTextures fg = AllGuiTextures.TRAIN_HUD_SPEED;
		graphics.blit(bg.location, x, y, bg.getStartX(), bg.getStartY(), width, bg.getHeight());
		int amount = total <= 0 ? 0 : Mth.clamp((int) ((long) width * completed / total), 0, width);
		if (amount > 0)
			graphics.blit(fg.location, x, y, fg.getStartX(), fg.getStartY(), amount, fg.getHeight());
	}

	record ScrollBar(int x, int y, int height, int offset, int visible, int size) {
		private int length() {
			return Math.max(10, height * visible / size);
		}

		private int top() {
			return y + (height - length()) * offset / (size - visible);
		}

		void render(GuiGraphics graphics) {
			if (size <= visible)
				return;
			int top = top(), length = length();
			AllGuiTextures pad = AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_PAD;
			graphics.fill(x, y, x + 5, y + height, 0x66301A13);
			graphics.blit(pad.location, x, top, 5, length, pad.getStartX(), pad.getStartY(), 5, 1, 256, 256);
			AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_TOP.render(graphics, x, top);
			if (length > 16)
				AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_MID.render(graphics, x, top + length / 2 - 4);
			AllGuiTextures.STOCK_KEEPER_REQUEST_SCROLL_BOT.render(graphics, x, top + length - 5);
		}

		boolean contains(double mouseX, double mouseY) {
			return size > visible && mouseX >= x - 1 && mouseX < x + 6 && mouseY >= y && mouseY < y + height;
		}

		double anchor(double mouseY) {
			double scale = (height - length()) / (double) (size - visible);
			return mouseY >= top() && mouseY < top() + length() ? mouseY - y - offset * scale : length() / 2.0;
		}

		int position(double mouseY, double anchor) {
			if (size <= visible)
				return 0;
			double fraction = (mouseY - y - anchor) / (height - length());
			return (int) Math.round(Mth.clamp(fraction, 0, 1) * (size - visible));
		}
	}

	/** Retain vanilla keyboard and narration behaviour with Create's 18px button faces. */
	static final class CraftButton extends Button {
		private final AllIcons icon;
		boolean selected;

		CraftButton(int x, int y, int width, Component label, AllIcons icon, Runnable action) {
			super(x, y, width, 18, label, button -> action.run(), DEFAULT_NARRATION);
			this.icon = icon;
		}

		@Override
		protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float partialTick) {
			AllGuiTextures bg = selected ? AllGuiTextures.BUTTON_DOWN
				: !active ? AllGuiTextures.BUTTON_DISABLED
				: isHovered() && AllKeys.isMouseButtonDown(0) ? AllGuiTextures.BUTTON_DOWN
				: isHoveredOrFocused() ? AllGuiTextures.BUTTON_HOVER
				: icon == AllIcons.I_CONFIRM ? AllGuiTextures.BUTTON_GREEN : AllGuiTextures.BUTTON;
			int x = getX(), y = getY();
			strip(graphics, bg.location, x, y, width, height, bg.getStartX(), bg.getStartY(), 18, 2, 2);
			Font font = Minecraft.getInstance().font;
			boolean iconOnly = width == 18;
			boolean showIcon = iconOnly || icon != null && font.width(getMessage()) + 20 <= width;
			if (showIcon) {
				if (icon == null)
					graphics.blit(AllIcons.ICON_ATLAS, x + 4, y + 8, 3, 7, 10, 2); // minus from I_ADD
				else
					icon.render(graphics, x + 1, y + 1);
			}
			if (!iconOnly)
				renderScrollingString(graphics, font, getMessage(), x + (showIcon ? 17 : 2), y, x + width - 2,
					y + height, active || selected ? 0xFFFFFF : 0xAAAAAA);
		}
	}
}
