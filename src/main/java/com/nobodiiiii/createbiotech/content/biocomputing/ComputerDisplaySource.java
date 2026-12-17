package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.api.behaviour.display.DisplaySource;
import com.simibubi.create.content.redstone.displayLink.DisplayLinkContext;
import com.simibubi.create.content.redstone.displayLink.target.DisplayTargetStats;
import com.simibubi.create.foundation.gui.ModularGuiLineBuilder;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.level.LevelAccessor;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.api.distmarker.OnlyIn;

/** Exposes the computer's (or merged group's) output lines to Create Display Links. */
public final class ComputerDisplaySource extends DisplaySource {
	// 0-based start line index: 0 = "From line 1", 1 = "From line 2", ...
	private static final String KEY_START_LINE = "StartLine";
	// 0 = "To last line"; 1..N = "To line X" (1-based, inclusive)
	private static final String KEY_END_LINE = "EndLine";

	@Override
	public List<MutableComponent> provideText(DisplayLinkContext context, DisplayTargetStats stats) {
		ComputerBlockEntity computer = resolveComputer(context.level(), context.getSourcePos());
		if (computer == null)
			return EMPTY;

		computer.pulseDisplayLink();
		int totalLines = computer.outputLineCount();
		CompoundTag config = context.sourceConfig();
		int startIndex = config.getInt(KEY_START_LINE);
		int endOption = config.getInt(KEY_END_LINE);
		// Discard reads whose configured range is invalid or exceeds the current merged group size.
		if (startIndex < 0 || startIndex >= totalLines || endOption < 0)
			return EMPTY;

		int endExclusive = endOption == 0 ? totalLines : Math.min(endOption, totalLines);
		if (endExclusive <= startIndex)
			return EMPTY;

		int maxLines = Math.min(Math.max(1, stats.maxRows()), endExclusive - startIndex);
		List<Component> lines = computer.networkOutputLinesSnapshot();
		int end = Math.min(Math.min(lines.size(), totalLines), startIndex + maxLines);
		int lastNonEmpty = end - 1;
		while (lastNonEmpty >= startIndex && CommonComponents.EMPTY.equals(lines.get(lastNonEmpty)))
			lastNonEmpty--;
		if (lastNonEmpty < startIndex)
			return EMPTY;

		int count = lastNonEmpty - startIndex + 1;
		List<MutableComponent> components = new ArrayList<>(count);
		for (int i = startIndex; i <= lastNonEmpty; i++)
			components.add(lines.get(i).copy());
		return components;
	}

	@Override
	@OnlyIn(Dist.CLIENT)
	public void initConfigurationWidgets(DisplayLinkContext context, ModularGuiLineBuilder builder, boolean isFirstLine) {
		ComputerBlockEntity computer = resolveComputer(context.level(), context.getSourcePos());
		int totalLines = computer == null ? ComputerIO.OUTPUT_LINES : Math.max(ComputerIO.OUTPUT_LINES, computer.outputLineCount());
		if (isFirstLine) {
			builder.addScrollInput(0, 137, (si, l) -> si
					.withRange(0, totalLines)
					.withShiftStep(ComputerIO.OUTPUT_LINES)
					.inverted()
					.titled(Component.translatable("create_biotech.display_source.computer_output.start_line"))
					.format(i -> Component.translatable("create_biotech.display_source.computer_output.from_line", i + 1)),
				KEY_START_LINE);
		} else {
			builder.addScrollInput(0, 137, (si, l) -> si
					.withRange(0, totalLines + 1)
					.withShiftStep(ComputerIO.OUTPUT_LINES)
					.inverted()
					.titled(Component.translatable("create_biotech.display_source.computer_output.end_line"))
					.format(i -> i == 0
						? Component.translatable("create_biotech.display_source.computer_output.to_last_line")
						: Component.translatable("create_biotech.display_source.computer_output.to_line", i)),
				KEY_END_LINE);
		}
	}

	@Nullable
	private static ComputerBlockEntity resolveComputer(LevelAccessor level, BlockPos pos) {
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ComputerBlock computerBlock))
			return null;
		BlockPos anchor = computerBlock.getMultiBlockAnchor(pos, state);
		return level.getBlockEntity(anchor) instanceof ComputerBlockEntity computer ? computer : null;
	}
}
