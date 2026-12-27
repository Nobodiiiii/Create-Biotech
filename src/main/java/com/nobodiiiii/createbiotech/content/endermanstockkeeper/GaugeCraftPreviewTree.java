package com.nobodiiiii.createbiotech.content.endermanstockkeeper;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftPlan.Line;
import com.nobodiiiii.createbiotech.content.endermanstockkeeper.GaugeCraftTreeCompaction.Material;

/** Converts a preview into a display tree without consulting live gauges or creating a job. */
final class GaugeCraftPreviewTree {
	private GaugeCraftPreviewTree() {}

	static List<Line> materials(List<Line> lines, int requested) {
		record Source(Material item, boolean stocked, boolean missing) {}
		Map<Source, Line> totals = new LinkedHashMap<>();
		for (Line line : lines) {
			// The header already shows the requested output. Preserve a shortage
			// or a larger, whole-batch output instead of silently dropping it.
			if (line.depth() == 0 && !line.missing() && line.count() == requested && lines.size() > 1)
				continue;
			Source key = new Source(new Material(line.stack()), line.stocked(), line.missing());
			totals.merge(key, line, (a, b) -> new Line(0, a.stack(), a.count() + b.count(), a.missing(), a.stocked()));
		}
		return List.copyOf(totals.values());
	}

	static GaugeCraftTree build(List<Line> lines, String status) {
		int size = lines.size();
		if (size > GaugeCraftTree.MAX_NODES)
			return GaugeCraftTree.unavailable();

		// The plan lists parents first. Close each branch on the next sibling or
		// ancestor, giving every input a lower node index than its consumer.
		int[] path = new int[size];
		int[] nodeIndex = new int[size];
		int open = 0;
		int next = 0;
		for (int i = 0; i <= size; i++) {
			int depth = i == size ? 0 : lines.get(i).depth();
			if (depth < 0 || depth > open)
				return GaugeCraftTree.unavailable();
			while (open > depth)
				nodeIndex[path[--open]] = next++;
			if (i < size)
				path[open++] = i;
		}

		// Keep siblings in list order, including separate stock and shortage
		// lines for the same item. Counts already include whole-batch rounding.
		GaugeCraftTree.Node[] nodes = new GaugeCraftTree.Node[size];
		List<GaugeCraftTree.Edge> edges = new ArrayList<>(size);
		for (int i = 0; i < size; i++) {
			Line line = lines.get(i);
			if (line.stack().isEmpty() || line.count() <= 0 || line.count() > GaugeCraftPlan.MAX_REQUEST)
				return GaugeCraftTree.unavailable();
			GaugeCraftTree.State state = line.missing() ? GaugeCraftTree.State.MISSING
				: line.stocked() ? GaugeCraftTree.State.STOCKED : GaugeCraftTree.State.WAITING;
			int node = nodeIndex[i];
			nodes[node] = new GaugeCraftTree.Node(line.stack(), line.count(), 0, 0, state);
			path[line.depth()] = node;
			if (line.depth() > 0)
				edges.add(new GaugeCraftTree.Edge(node, path[line.depth() - 1], line.count(), 0));
		}
		return new GaugeCraftTree(status, true, List.of(nodes), List.copyOf(edges));
	}
}
