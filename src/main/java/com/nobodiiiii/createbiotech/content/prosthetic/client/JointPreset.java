package com.nobodiiiii.createbiotech.content.prosthetic.client;

import java.util.List;

import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Command;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Event;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Op;
import com.nobodiiiii.createbiotech.content.prosthetic.JointProgram.Rule;

enum JointPreset {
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
	TOOL(new Rule(Event.ATTACK, List.of(new Command(Op.SIGNAL, 15)))),
	STANCE(new Rule(Event.SUPPORT, List.of(new Command(Op.LOCK, 0))),
		new Rule(Event.SLIPPING, List.of(new Command(Op.DAMPING, 160), new Command(Op.SIGNAL, 8)))),
	LIMITER(new Rule(Event.OVERLOADED, List.of(new Command(Op.TORQUE, 65), new Command(Op.SIGNAL, 10))),
		new Rule(Event.LOW_ENERGY, List.of(new Command(Op.RELAX, 0))),
		new Rule(Event.BROKEN, List.of(new Command(Op.SIGNAL, 15)))),
	ROTOR(new Rule(Event.POWERED, List.of(new Command(Op.RATE_YAW, 90))),
		new Rule(Event.UNPOWERED, List.of(new Command(Op.LOCK, 0))));

	final List<Rule> rules;

	JointPreset(Rule... rules) { this.rules = List.of(rules); }
}
