package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftPlan.Line;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftPlan.Material;

import net.minecraft.util.Mth;
import net.minecraft.world.item.ItemStack;

/** Two views of a single server preview, each with its own scroll position. */
final class GaugeCraftPreviewTree {
	private static final int MAX_INDENT = 8;
	private final List<Row> branches;
	private final List<Row> materials;
	private final int[] continuations;
	private boolean showingTree;
	private int treeScroll;
	private int listScroll;

	record Row(ItemStack stack, int depth, int count, boolean stocked, int shortage, long surplus) {
		Row(Line line) {
			this(line.stack(), line.depth(), line.count(), line.stocked(), line.missing() ? line.count() : 0,
				line.surplusStock());
		}

		boolean missing() {
			return shortage > 0;
		}

		long available() {
			// Leftovers on another network cannot cover an unsatisfied branch.
			return missing() ? count - shortage : count + surplus;
		}

		Row merge(Row other) {
			return new Row(stack, 0, count + other.count, stocked || other.stocked,
				shortage + other.shortage, surplus + other.surplus);
		}
	}

	GaugeCraftPreviewTree(List<Line> lines) {
		branches = lines.stream().map(Row::new).toList();
		Map<Material, Row> totals = new LinkedHashMap<>();
		for (Row row : branches) {
			// Only real warehouse inputs and unmet needs belong in the checklist.
			// Planned outputs (including reused batch surplus) stay in the tree.
			if (row.depth() <= 0 || !row.stocked() && !row.missing())
				continue;
			totals.merge(new Material(row.stack()), row, Row::merge);
		}
		materials = List.copyOf(totals.values());

		// A set bit keeps the corresponding branch open for a later sibling.
		// Compute before clipping to the six rows displayed on screen.
		continuations = new int[lines.size()];
		int pending = 0;
		for (int i = lines.size() - 1; i >= 0; i--) {
			int depth = Mth.clamp(lines.get(i).depth(), 0, MAX_INDENT);
			pending &= (1 << depth) - 1;
			continuations[i] = pending;
			if (depth > 0)
				pending |= 1 << (depth - 1);
		}
	}

	boolean hasTree() {
		return !branches.isEmpty();
	}

	boolean showingTree() {
		return showingTree;
	}

	void toggle() {
		showingTree = !showingTree;
	}

	List<Row> rows() {
		return showingTree ? branches : materials;
	}

	int scroll() {
		return showingTree ? treeScroll : listScroll;
	}

	void setScroll(int offset) {
		if (showingTree)
			treeScroll = offset;
		else
			listScroll = offset;
	}

	int indent(int index) {
		return showingTree ? Mth.clamp(branches.get(index).depth(), 0, MAX_INDENT) : 0;
	}

	boolean continues(int index, int column) {
		return (continuations[index] & (1 << (column - 1))) != 0;
	}
}
