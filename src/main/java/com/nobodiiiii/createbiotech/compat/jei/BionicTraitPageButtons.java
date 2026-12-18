package com.nobodiiiii.createbiotech.compat.jei;

import java.util.function.IntConsumer;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

/** A compact pair of buttons for pages inside the recipe. EMI uses the wheel for its own pages. */
final class BionicTraitPageButtons {
	static final int SIZE = 12;
	private static final int GAP = 2;
	static final int WIDTH = SIZE * 2 + GAP;
	private final Button previous;
	private final Button next;

	BionicTraitPageButtons(int x, int y, IntConsumer turn) {
		previous = Button.builder(Component.literal("<"), button -> turn.accept(-1))
			.bounds(x, y, SIZE, SIZE).build();
		next = Button.builder(Component.literal(">"), button -> turn.accept(1))
			.bounds(x + SIZE + GAP, y, SIZE, SIZE).build();
	}

	void draw(GuiGraphics graphics, double mouseX, double mouseY, int page, int lastPage) {
		previous.active = page > 0;
		next.active = page < lastPage;
		int x = (int) Math.floor(mouseX);
		int y = (int) Math.floor(mouseY);
		previous.render(graphics, x, y, 0);
		next.render(graphics, x, y, 0);
	}

	boolean click(double mouseX, double mouseY) {
		return previous.mouseClicked(mouseX, mouseY, InputConstants.MOUSE_BUTTON_LEFT)
			|| next.mouseClicked(mouseX, mouseY, InputConstants.MOUSE_BUTTON_LEFT);
	}
}
