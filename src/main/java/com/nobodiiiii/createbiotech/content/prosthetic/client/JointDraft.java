package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Command;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Op;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Rule;

/** Only immutable programs enter history. A drag is committed in one step on release. */
final class JointDraft {
	private static final int HISTORY_LIMIT = 64;

	record Slot(int rule, int command) {
		static Slot header(int rule) { return new Slot(rule, -1); }
		boolean header() { return command == -1; }
	}

	enum Preset {
		HAMMER(
			new Rule(Event.WINDUP, List.of(new Command(Op.PITCH, -30))),
			new Rule(Event.STRIKE, List.of(new Command(Op.POWER, 170), new Command(Op.SIGNAL, 15))),
			new Rule(Event.RECOVERY, List.of(new Command(Op.POWER, 75)))),
		GUARD(
			new Rule(Event.RESTING, List.of(new Command(Op.WAVE_YAW, 35, 120))),
			new Rule(Event.TARGET, List.of(new Command(Op.SIGNAL, 15)))),
		GAIT(new Rule(Event.MOVING, List.of(new Command(Op.BLEND, 70), new Command(Op.WAVE_PITCH, 20, 16)))),
		SERVO(new Rule(Event.ALWAYS, List.of(new Command(Op.BLEND, 0), new Command(Op.INPUT_PITCH, 90)))),
		CLUTCH(new Rule(Event.POWERED, List.of(new Command(Op.POWER, 0)))),
		TOOL(new Rule(Event.ATTACK, List.of(new Command(Op.SIGNAL, 15))));

		final List<Rule> rules;

		Preset(Rule... rules) { this.rules = List.of(rules); }
	}

	private final Deque<JointProgram> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();
	JointProgram program;
	@Nullable Slot selected;

	JointDraft(JointProgram original) {
		this.program = original;
	}

	boolean canUndo() { return !undo.isEmpty(); }
	boolean canRedo() { return !redo.isEmpty(); }

	void history(boolean backwards) {
		Deque<JointProgram> from = backwards ? undo : redo;
		if (from.isEmpty()) return;
		(backwards ? redo : undo).push(program);
		program = from.pop();
		selected = null;
	}

	void set(JointProgram updated, @Nullable Slot selection) {
		if (!updated.equals(program)) {
			if (undo.size() == HISTORY_LIMIT) undo.removeLast();
			undo.push(program);
			redo.clear();
			program = updated;
		}
		selected = selection;
	}

	Rule rule(Slot slot) {
		return program.rules().get(slot.rule);
	}

	Command command(Slot slot) {
		return rule(slot).commands().get(slot.command);
	}

	void remove(Slot slot) {
		List<Rule> rules = new ArrayList<>(program.rules());
		remove(rules, slot);
		set(new JointProgram(rules), slot.header() ? null : Slot.header(slot.rule));
	}

	private static void remove(List<Rule> rules, Slot slot) {
		if (slot.header()) {
			rules.remove(slot.rule);
		} else {
			Rule rule = rules.get(slot.rule);
			List<Command> list = new ArrayList<>(rule.commands());
			list.remove(slot.command);
			rules.set(slot.rule, new Rule(rule.event(), list));
		}
	}

	void edit(Slot slot, boolean period, int value) {
		List<Rule> rules = new ArrayList<>(program.rules());
		Rule rule = rule(slot);
		List<Command> commands = new ArrayList<>(rule.commands());
		Command old = command(slot);
		commands.set(slot.command, period ? new Command(old.op(), old.value(), value)
			: new Command(old.op(), value, old.period()));
		rules.set(slot.rule, new Rule(rule.event(), commands));
		set(new JointProgram(rules), slot);
	}

	Slot appendSlot(boolean header) {
		if (header) return Slot.header(program.rules().size());
		if (program.rules().isEmpty()) return new Slot(0, 0);
		int index = selected == null ? program.rules().size() - 1 : selected.rule;
		return new Slot(index, program.rules().get(index).commands().size());
	}

	/** Null source means a new palette block or a duplicate. A header carries all of its commands. */
	boolean insert(List<Rule> group, @Nullable Command command, @Nullable Slot source, Slot dest) {
		List<Rule> rules = new ArrayList<>(program.rules());
		int index = dest.rule, position = dest.command;
		if (source != null) {
			remove(rules, source);
			if (source.header() && source.rule < index) index--;
			if (!source.header() && source.rule == index && source.command < position) position--;
		}
		if (command != null) {
			if (rules.isEmpty()) rules.add(new Rule(Event.ALWAYS, List.of()));
			Rule rule = rules.get(index);
			List<Command> list = new ArrayList<>(rule.commands());
			list.add(position, command);
			rules.set(index, new Rule(rule.event(), list));
		} else {
			rules.addAll(index, group);
		}
		if (rules.size() > JointProgram.MAX_RULES ||
			rules.stream().mapToInt(rule -> rule.commands().size()).sum() > JointProgram.MAX_COMMANDS)
			return false;
		set(new JointProgram(rules), new Slot(index, position));
		return true;
	}

	boolean duplicate(Slot slot) {
		return slot.header() ? insert(List.of(rule(slot)), null, null, Slot.header(slot.rule + 1))
			: insert(List.of(), command(slot), null, new Slot(slot.rule, slot.command + 1));
	}
}
