package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.List;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Command;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Op;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Rule;

enum JointPreset {
	HAMMER(
		new Rule(Event.WINDUP, List.of(new Command(Op.PITCH, -30))),
		new Rule(Event.STRIKE, List.of(new Command(Op.PITCH, 15), new Command(Op.SIGNAL, 15)))),
	GUARD(
		new Rule(Event.RESTING, List.of(new Command(Op.WAVE_YAW, 35, 120))),
		new Rule(Event.TARGET, List.of(new Command(Op.SIGNAL, 15)))),
	SERVO(new Rule(Event.ALWAYS, List.of(new Command(Op.BLEND, 0), new Command(Op.INPUT_PITCH, 90)))),
	CLUTCH(new Rule(Event.POWERED, List.of(new Command(Op.RELAX, 0)))),
	TOOL(new Rule(Event.ATTACK, List.of(new Command(Op.SIGNAL, 15)))),
	ROTOR(new Rule(Event.POWERED, List.of(new Command(Op.RATE_YAW, 90))),
		new Rule(Event.UNPOWERED, List.of(new Command(Op.LOCK, 0))));

	final List<Rule> rules;

	JointPreset(Rule... rules) { this.rules = List.of(rules); }
}
