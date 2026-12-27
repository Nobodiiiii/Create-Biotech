package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.BitSet;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.IdentityHashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Random;
import java.util.UUID;
import java.util.function.IntFunction;
import java.util.regex.Pattern;
import java.util.stream.IntStream;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations;
import com.nobodiiiii.createbiotech.api.biocomputing.ComputerOperations.Value;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.FrequencyPair;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderEntry;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.OrderResult;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Block;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.DataType;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.EmptyInput;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Input;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Literal;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgram.Op;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.ListValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.MapValue;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.Missing;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerValue.Scalar;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/** Tick-driven Scratch interpreter with bounded budgets and decoupled I/O. */
public final class ComputerRuntime {
	public static final int MAX_VARIABLES = 1024;
	static final int MAX_VALUE_LENGTH = 1024;
	private static final int MAX_EXECUTION_FRAMES = 128;
	private static final int MAX_FUNCTION_DEPTH = 16;
	private static final int MAX_EVALUATION_DEPTH = 64;
	static final int MAX_ENTRIES = 1024;
	private static final int MIN_STEPS_PER_TICK = 4096;
	private static final int MIN_EVALS_PER_TICK = 16384;
	private static final int MIN_SCRIPT_STEPS_PER_TICK = 2048;
	private static final ListValue EMPTY_LIST = new ListValue(List.of());
	private static final MapValue EMPTY_MAP = new MapValue(Map.of());

	private final List<Script> scripts = new ArrayList<>();
	private final Map<String, Routine> procedures = new HashMap<>();
	private final Map<String, Routine> functions = new HashMap<>();
	private final Deque<CallScope> calls = new ArrayDeque<>();
	private int evaluationDepth;
	private final Map<String, ValueCell> variables = new LinkedHashMap<>();
	private final Map<Block, ValueCell> inlineCollections = new IdentityHashMap<>();
	private final Map<Block, Long> cooldowns = new IdentityHashMap<>();
	private final Random random = new Random();
	private int[] previousSignals = new int[0];
	private int[] sampledSignals = new int[0];
	private final BitSet changedInputPorts = new BitSet();
	private int blockLimit = ComputerCapacity.DEFAULT.stepBlocks();
	private Map<Block, Integer> blockIndices = Map.of();
	@Nullable private Block currentBlock;
	private Status status = Status.READY;
	private int nextScript;
	private int activeBlockIndex = -1;
	@Nullable private ComputerProgram executionProgram;
	@Nullable private Diagnostic diagnostic;
	private OrderResult lastOrder = OrderResult.NONE;
	@Nullable private Script activeScript;
	private long timerStartTick;
	private long finishAt;
	private int stepBudget;
	private int evalBudget;
	private long version;

	/** Refresh the physical slot map without replaying startup commands. */
	void connect(ComputerIO io) {
		blockLimit = io.capacity().stepBlocks();
		changedInputPorts.clear();
		reserveBindingNames(io);
		sampledSignals = new int[io.wirelessNames().size()];
		previousSignals = new int[sampledSignals.length];
		if (isRunning())
			sampleInitialSignals(io);
	}

	private void sampleInitialSignals(ComputerIO io) {
		for (int slot = 0; slot < sampledSignals.length; slot++) {
			sampledSignals[slot] = io.readRedstone(slot);
			previousSignals[slot] = sampledSignals[slot];
		}
	}

	void start(ComputerProgram program, ComputerIO io) {
		finishAt = 0;
		scripts.clear();
		procedures.clear();
		functions.clear();
		variables.clear();
		inlineCollections.clear();
		cooldowns.clear();
		currentBlock = null;
		executionProgram = program;
		diagnostic = null;
		nextScript = 0;
		activeBlockIndex = -1;
		lastOrder = OrderResult.NONE;
		timerStartTick = io.gameTick();
		try (var budget = io.executionBudget().begin(timerStartTick)) {
			blockIndices = program.indexBlocks();
			connect(io);
			budget.check();
			loadScripts(program, io);
		} catch (ProgramFailure failure) {
			fail(failure.status, io);
		} catch (ComputerExecutionBudget.Exceeded ignored) {
			fail(Status.EXECUTION_LIMIT, io);
		}
	}

	private void loadScripts(ComputerProgram program, ComputerIO io) {
		evalBudget = Math.max(MIN_EVALS_PER_TICK, blockLimit * 8);
		// Saved auto-starts can bypass both the editor and the manual run checks.
		var invalid = program.runIssues(io.capacity());
		if (!invalid.isEmpty()) {
			currentBlock = invalid.getFirst().block();
			report(invalid.getFirst().problem(), io);
			finish(Status.FINISHED);
			return;
		}
		// A binding or another function may call a function declared further down the canvas.
		for (Block command : program.commands()) {
			if (!command.op().isRoutineDefinition())
				continue;
			currentBlock = command;
			String name = firstName(command);
			List<String> parameters = new ArrayList<>();
			for (int i = 1; i < command.inputs().size(); i++) {
				String parameter = literalName(command.inputs().get(i));
				if (parameter.isEmpty() || parameters.contains(parameter)) {
					report(Problem.FUNCTION_PARAMETERS, io);
					finish(Status.FINISHED);
					return;
				}
				parameters.add(parameter);
			}
			boolean procedure = command.op() == Op.DEFINE_PROCEDURE;
			Map<String, Routine> definitions = procedure ? procedures : functions;
			if (name.isEmpty() || definitions.putIfAbsent(name, new Routine(command, List.copyOf(parameters))) != null) {
				report(procedure ? Problem.PROCEDURE_NAME : Problem.FUNCTION_NAME, io);
				finish(Status.FINISHED);
				return;
			}
			io.executionBudget().check();
		}
		List<Block> scriptDeclarations = new ArrayList<>();
		for (Block command : program.commands()) {
			if (command.op() == Op.STARTUP) {
				// Queue each hat before recurring scripts, with its own wait and stop state.
				List<Block> body = command.bodies().getFirst();
				if (!body.isEmpty()) {
					Script script = new Script(null, body);
					script.begin(timerStartTick);
					scripts.add(script);
				}
			} else if (command.op() == Op.DEFINE_FREQUENCY || command.op() == Op.SET_STOCK_FREQUENCY) {
				if (!loadDeclaration(command, io))
					return;
			} else if (!command.op().isRoutineDefinition())
				scriptDeclarations.add(command);
		}
		sampleInitialSignals(io);
		for (Block command : scriptDeclarations)
			if (!loadDeclaration(command, io))
				return;
		io.executionBudget().check();
		if (scripts.isEmpty()) {
			finish(Status.FINISHED);
		} else {
			status = Status.RUNNING;
			version++;
		}
	}

	private void reserveBindingNames(ComputerIO io) {
		ComputerChannelNames wirelessNames = io.wirelessNames();
		ComputerChannelNames stockNames = io.stockNames();
		wirelessNames.beginProgram();
		stockNames.beginProgram();
		for (Block block : blockIndices.keySet()) {
			Op op = block.op();
			boolean stock = op == Op.SET_STOCK_FREQUENCY || op.hasStockNetworkInput();
			if (!stock && !op.hasFrequencyInput())
				continue;
			ComputerChannelNames names = stock ? stockNames : wirelessNames;
			Input input = op.hasStockNetworkInput() ? block.inputs().getLast() : block.inputs().getFirst();
			if (input instanceof Literal)
				names.reference(literalName(input));
		}
	}

	private boolean loadDeclaration(Block command, ComputerIO io) {
		io.executionBudget().check();
		currentBlock = command;
		try {
			if (command.op() == Op.DEFINE_FREQUENCY) {
				tuneFrequency(command, io);
				return true;
			}
			if (command.op() == Op.SET_STOCK_FREQUENCY) {
				bindStockFrequency(command, io);
				return true;
			}
			List<Block> body = command.bodies().getFirst();
			if (command.op() == Op.EVERY) {
				if (!body.isEmpty()) {
					Script script = new Script(null, body);
					script.frames.push(new Frame(body, command, 0, timerStartTick));
					script.wakeTick = timerStartTick;
					scripts.add(script);
				}
			} else if (!body.isEmpty()) {
				Event event = switch (command.op()) {
					case WHEN_SIGNAL_CHANGED, WHEN_SIGNAL_RISES, WHEN_SIGNAL_FALLS, WHEN_INPUT_PORT_CHANGED -> new Event(command, "");
					case ON_BROADCAST -> new Event(command, firstName(command));
					default -> throw new IllegalStateException("Expected an event declaration");
				};
				scripts.add(new Script(event, body));
			}
		} catch (StopInvocation ignored) {
			// A function in a binding can stop that declaration before it takes effect.
		} catch (InvalidInput invalid) {
			report(invalid.problem, io);
		} catch (ComputerValue.LimitExceeded ignored) {
			fail(Status.COLLECTION_LIMIT, io);
			return false;
		}
		return true;
	}

	long finishAt() { return finishAt; }

	private void finishAfterOutputs(ComputerIO io) {
		long deadline = io.outputDeadline();
		if (deadline <= io.gameTick()) {
			stop();
			return;
		}
		// No more instructions or event handlers can run. Only the existing outputs remain live.
		scripts.clear();
		setActiveBlock(-1);
		finishAt = deadline;
		version++;
	}

	void resumeFinishing(ComputerProgram program, long deadline) {
		executionProgram = program;
		status = Status.RUNNING;
		finishAt = deadline;
	}

	void stop() {
		if (isRunning())
			finish(Status.FINISHED);
	}

	void showDefinitionChanged(ComputerProgram program, ComputerIO io) {
		executionProgram = program;
		currentBlock = null;
		fail(Status.DEFINITION_CHANGED, io);
	}

	void showUnavailable(ComputerProgram program, Block unavailable, ComputerIO io) {
		executionProgram = program;
		blockIndices = program.indexBlocks();
		currentBlock = unavailable;
		fail(unavailable.definition().missing() ? Status.MISSING_BLOCK : Status.LIBRARY_LOCKED, io);
	}

	@Nullable ComputerProgram executionProgram() {
		return executionProgram;
	}

	@Nullable CompoundTag saveError() {
		if (diagnostic == null && !status.isError())
			return null;
		CompoundTag saved = new CompoundTag();
		saved.putString("Status", status.name());
		saved.putInt("BlockIndex", diagnostic == null ? activeBlockIndex : diagnostic.blockIndex());
		if (diagnostic != null)
			saved.putString("Problem", diagnostic.problem().name());
		return saved;
	}

	void loadError(ComputerProgram program, CompoundTag saved) {
		diagnostic = null;
		variables.clear();
		finish(Status.READY);
		if (saved.isEmpty())
			return;
		try {
			Status previous = Status.valueOf(saved.getString("Status"));
			int index = saved.contains("BlockIndex") ? saved.getInt("BlockIndex") : -1;
			if (index < 0 || index >= program.indexBlocks().size())
				index = -1;
			if (previous.isError())
				activeBlockIndex = index;
			else
				diagnostic = new Diagnostic(Problem.valueOf(saved.getString("Problem")), index);
			status = previous == Status.RUNNING ? Status.FINISHED : previous;
			executionProgram = program;
		} catch (IllegalArgumentException ignored) {
			// An unknown saved error still leaves the generic marker on the outputs.
		}
	}

	boolean isRunning() {
		return status == Status.RUNNING;
	}

	boolean hasError() {
		return status.isError();
	}

	void tick(ComputerIO io) {
		if (status != Status.RUNNING)
			return;
		long now = io.gameTick();
		if (finishAt != 0) {
			if (now >= finishAt)
				stop();
			return;
		}
		stepBudget = Math.max(MIN_STEPS_PER_TICK, blockLimit * 4);
		evalBudget = Math.max(MIN_EVALS_PER_TICK, blockLimit * 8);
		try (var budget = io.executionBudget().begin(now)) {
			detectEvents(io);
			budget.check();
			tickScripts(io, now);
		} catch (ProgramFailure failure) {
			fail(failure.status, io);
		} catch (ComputerExecutionBudget.Exceeded ignored) {
			fail(Status.EXECUTION_LIMIT, io);
		} catch (ComputerValue.LimitExceeded ignored) {
			fail(Status.COLLECTION_LIMIT, io);
		} finally {
			activeScript = null;
		}
		if (isRunning() && !hasLiveScripts())
			finishAfterOutputs(io);
	}

	private void tickScripts(ComputerIO io, long now) {
		for (int i = 0; i < scripts.size() && stepBudget > 0 && evalBudget > 0 && status == Status.RUNNING; i++) {
			Script script = scripts.get(nextScript);
			nextScript = (nextScript + 1) % scripts.size();
			if (script.frames.isEmpty() && script.pending)
				script.begin(now);
			activeScript = script;
			tickScript(script, io, now);
		}
	}

	private boolean hasLiveScripts() {
		return scripts.stream().anyMatch(script -> script.event != null || !script.frames.isEmpty());
	}

	void inputPortChanged(int portIndex) {
		changedInputPorts.set(portIndex);
	}

	private void detectEvents(ComputerIO io) {
		System.arraycopy(sampledSignals, 0, previousSignals, 0, sampledSignals.length);
		for (int slot = 0; slot < sampledSignals.length; slot++)
			sampledSignals[slot] = io.readRedstone(slot);

		for (Script script : scripts) {
			Event event = script.event;
			if (event == null)
				continue;
			currentBlock = event.declaration();
			try {
				script.pending |= switch (event.op()) {
					case WHEN_SIGNAL_CHANGED -> signalChange(event.declaration(), io).changed();
					case WHEN_SIGNAL_RISES -> signalChange(event.declaration(), io).rising();
					case WHEN_SIGNAL_FALLS -> signalChange(event.declaration(), io).falling();
					case WHEN_INPUT_PORT_CHANGED -> inputPortChanged(event.declaration(), io);
					case ON_BROADCAST -> script.broadcast;
					default -> false;
				};
			} catch (StopInvocation ignored) {
				script.pending = false;
				script.stopInvocation();
			} catch (InvalidInput invalid) {
				script.pending = false;
				script.stopInvocation();
				report(invalid.problem, io);
			}
			script.broadcast = false;
			io.executionBudget().check();
		}
		changedInputPorts.clear();
	}

	private boolean inputPortChanged(Block block, ComputerIO io) {
		ComputerValue port = value(block, 0, io);
		return port != Missing.INSTANCE && changedInputPorts.get(index(port, io.capacity().inputPorts(), Problem.INPUT_PORT));
	}

	private void tickScript(Script script, ComputerIO io, long now) {
		boolean executedThisTick = false;
		Deque<Frame> frames = script.frames;
		int maxSteps = Math.max(MIN_SCRIPT_STEPS_PER_TICK, blockLimit * 2);
		for (int steps = 0; steps < maxSteps && stepBudget > 0 && evalBudget > 0
			&& !frames.isEmpty() && now >= script.wakeTick && status == Status.RUNNING; steps++, stepBudget--) {
			Frame frame = frames.getFirst();
			currentBlock = frame.loop;
			try {
				if (frame.awaitingNextIteration) {
					frame.awaitingNextIteration = false;
					if (frame.loop != null && frame.loop.op() == Op.REPEAT_UNTIL && condition(frame.loop, 0, io)) {
						frames.pop();
						continue;
					}
					frame.next = 0;
					frame.iterationStartTick = now;
				}
				if (frame.next < frame.commands.size()) {
					currentBlock = frame.commands.get(frame.next);
					setActiveBlock(blockIndices.getOrDefault(currentBlock, -1));
					executedThisTick = true;
					executeStep(currentBlock, frame, script, io, now);
				} else if (frame.loop != null && shouldContinueLoop(frame, io)) {
					long elapsed = Math.max(0L, now - frame.iterationStartTick);
					int interval = loopInterval(frame.loop, io);
					int remainingWait = (int) Math.max(0L, interval - elapsed);
					if (remainingWait == 0 && (executedThisTick || frame.commands.isEmpty()))
						remainingWait = 1;
					if (remainingWait > 0) {
						frame.awaitingNextIteration = true;
						setActiveBlock(blockIndices.getOrDefault(frame.loop, -1));
						script.wakeTick = now + remainingWait;
					} else {
						frame.next = 0;
						frame.iterationStartTick = now;
					}
				} else {
					frames.pop();
				}
			} catch (StopInvocation ignored) {
				script.stopInvocation();
				// A local stop must not cut off other scripts or event listeners sharing the outputs.
				if (!hasLiveScripts())
					stop();
			} catch (InvalidInput invalid) {
				report(invalid.problem, io);
				script.stopInvocation();
			}
			if (isRunning())
				io.executionBudget().check();
		}
	}

	private void executeStep(Block block, Frame frame, Script script, ComputerIO io, long now) {
		boolean waiting = block.op() == Op.WAIT_UNTIL || block.op() == Op.WAIT_STABLE;
		if (waiting && !waitSatisfied(block, frame, io, now)) {
			script.wakeTick = now + 1;
			return;
		}
		if (!waiting)
			execute(block, script, io, now);
		frame.next++;
	}

	private boolean waitSatisfied(Block block, Frame frame, ComputerIO io, long now) {
		if (!condition(block, 0, io)) {
			frame.stableSince = -1;
			return false;
		}
		if (block.op() == Op.WAIT_UNTIL)
			return true;
		if (frame.stableSince < 0 || frame.lastStableCheck != now - 1)
			frame.stableSince = now;
		frame.lastStableCheck = now;
		if (now - frame.stableSince < duration(block, 1, io))
			return false;
		frame.stableSince = -1;
		return true;
	}

	private boolean shouldContinueLoop(Frame frame, ComputerIO io) {
		return switch (frame.loop.op()) {
			case FOR_EACH -> frame.advanceEntry();
			case REPEAT -> --frame.remaining > 0;
			case REPEAT_UNTIL -> !condition(frame.loop, 0, io);
			case FOREVER, EVERY -> true;
			default -> false;
		};
	}

	private int loopInterval(Block loop, ComputerIO io) {
		if (loop.op() == Op.FOR_EACH)
			return 1;
		int slot = loop.op() == Op.FOREVER || loop.op() == Op.EVERY ? 0 : 1;
		return duration(loop, slot, io);
	}

	@Nullable
	private List<Block> selectedBranch(Block block, ComputerIO io, long now) {
		if (block.op() == Op.COOLDOWN) {
			if (now < cooldowns.getOrDefault(block, 0L))
				return null;
			cooldowns.put(block, now + duration(block, 0, io));
			return block.bodies().getFirst();
		}
		int body = 0;
		while (body < block.inputs().size() && !condition(block, body, io)) {
			if (!calls.isEmpty())
				chargeExpression();
			body++;
		}
		return body < block.bodies().size() ? block.bodies().get(body) : null;
	}

	private ComputerValue assignedValue(Block block, String name, ComputerIO io) {
		return switch (block.op()) {
			case DEFINE_VARIABLE, SET -> value(block, 1, io);
			case CHANGE -> numeric(variableValue(name).asNumber() + number(block, 1, io));
			case TOGGLE -> bool(!variableValue(name).asBoolean());
			default -> throw new IllegalStateException("Expected a variable assignment");
		};
	}

	private void execute(Block block, Script script, ComputerIO io, long now) {
		switch (block.op()) {
			case RETURN -> throw new InvalidInput(Problem.RETURN_SCOPE);
			case WAIT -> script.wakeTick = now + duration(block, 0, io);
			case BREAK_LOOP -> {
				Frame loop = enclosingLoop(false);
				while (script.frames.peek() != loop)
					script.frames.pop();
				script.frames.pop();
			}
			case FOR_EACH -> {
				Iterator<MapValue.Entry> entries = iterationEntries(value(block, 0, io));
				if (entries.hasNext() && !block.bodies().getFirst().isEmpty()) {
					Frame iteration = pushFrame(script, block.bodies().getFirst(), block, 0, now, io);
					if (iteration != null) {
						iteration.entries = entries;
						iteration.advanceEntry();
					}
				}
			}
			case CALL_PROCEDURE -> {
				Routine procedure = procedures.get(firstName(block));
				if (procedure == null)
					throw new InvalidInput(Problem.UNKNOWN_PROCEDURE);
				CallScope scope = arguments(block, procedure, io);
				List<Block> body = procedure.block.bodies().getFirst();
				if (!body.isEmpty()) {
					Frame call = pushFrame(script, body, null, 1, now, io);
					if (call != null) {
						call.procedure = true;
						call.scope = scope;
					}
				}
			}
			case IF, IF_ELSE, COOLDOWN -> {
				List<Block> branch = selectedBranch(block, io, now);
				if (branch != null)
					pushFrame(script, branch, null, 1, now, io);
			}
			case REPEAT -> {
				int count = Math.clamp(Math.round(number(block, 0, io)), 0, Integer.MAX_VALUE);
				if (count > 0 && !block.bodies().getFirst().isEmpty())
					pushFrame(script, block.bodies().getFirst(), block, count, now, io);
			}
			case FOREVER, REPEAT_UNTIL -> {
				if (block.op() == Op.FOREVER || !condition(block, 0, io))
					pushFrame(script, block.bodies().getFirst(), block, 0, now, io);
			}
			default -> executeImmediate(block, io, now);
		}
	}

	// Scripts and functions share the same I/O, permission checks and variable semantics.
	private void executeImmediate(Block block, ComputerIO io, long now) {
		switch (block.op()) {
			case STOP -> throw StopInvocation.INSTANCE;
			case BROADCAST -> {
				String message = firstName(block);
				for (Script listener : scripts)
					if (listener.event != null && listener.event.op() == Op.ON_BROADCAST
						&& listener.event.message().equals(message))
						listener.broadcast = true;
			}
			case DEFINE_VARIABLE, SET, CHANGE, TOGGLE -> {
				String name = firstName(block);
				ComputerValue value = assignedValue(block, name, io);
				CallScope scope = currentScope();
				// Only an explicit definition creates a shadowing local variable.
				if (scope != null && (block.op() == Op.DEFINE_VARIABLE || scope.locals.containsKey(name)))
					scope.assign(name, value);
				else
					putVariable(name, value);
			}
			case SEED_RANDOM -> random.setSeed((long) number(block, 0, io));
			case LIST_ADD -> {
				ComputerValue entry = value(block, 1, io);
				ValueCell target = collectionTarget(block, 0, Op.LIST, true, io);
				if (target != null) {
					List<ComputerValue> entries = target.value.asList();
					if (entries.size() < MAX_ENTRIES) {
						List<ComputerValue> updated = new ArrayList<>(entries);
						updated.add(entry);
						setValue(target, new ListValue(updated));
					}
				}
			}
			case LIST_REMOVE, LIST_SET -> {
				ValueCell target = collectionTarget(block, 0, Op.LIST, false, io);
				int index = listIndex(block, io);
				if (target == null)
					break;
				List<ComputerValue> entries = target.value.asList();
				if (index >= 0 && index < entries.size()) {
					List<ComputerValue> updated = new ArrayList<>(entries);
					if (block.op() == Op.LIST_REMOVE)
						updated.remove(index);
					else
						updated.set(index, value(block, 2, io));
					setValue(target, new ListValue(updated));
				}
			}
			case MAP_SET -> {
				Scalar key = value(block, 1, io).asScalar();
				ComputerValue entry = value(block, 2, io);
				ValueCell target = collectionTarget(block, 0, Op.MAP, true, io);
				if (target != null) {
					Map<String, MapValue.Entry> entries = target.value.asMap();
					if (entries.size() < MAX_ENTRIES || entries.containsKey(key.text())) {
						Map<String, MapValue.Entry> updated = new LinkedHashMap<>(entries);
						updated.put(key.text(), new MapValue.Entry(key, entry));
						setValue(target, new MapValue(updated));
					}
				}
			}
			case MAP_REMOVE -> {
				ValueCell target = collectionTarget(block, 0, Op.MAP, false, io);
				if (target != null) {
					String key = input(block, 1, io);
					Map<String, MapValue.Entry> entries = target.value.asMap();
					if (entries.containsKey(key)) {
						Map<String, MapValue.Entry> updated = new LinkedHashMap<>(entries);
						updated.remove(key);
						setValue(target, new MapValue(updated));
					}
				}
			}
			case BIND_FREQUENCY -> tuneFrequency(block, io);
			case SEND_REDSTONE -> writeRedstone(block, condition(block, 1, io) ? 15 : 0, 0, io);
			case SET_REDSTONE -> writeRedstone(block, power(block, io), 0, io);
			case PULSE_REDSTONE -> writeRedstone(block, power(block, io),
				block.definition().timeUnit().duration(requireNumber(value(block, 2, io), Problem.DURATION)), io);
			case SET_LINE -> io.setOutputLine(index(block, io, io.capacity().outputLines(), Problem.OUTPUT_LINE),
				value(block, 1, io).asDisplayLine());
			case DISPLAY -> io.appendOutput(value(block, 0, io).asDisplayLine());
			case DISPLAY_LINES, DISPLAY_ITEM_LIST -> value(block, 0, io)
				.asDisplayLines(io.capacity().outputLines(), block.op() == Op.DISPLAY_ITEM_LIST)
				.forEach(io::appendOutput);
			case CLEAR_OUTPUT -> io.clearOutput();
			case RESET_TIMER -> timerStartTick = now;
			case UPDATE_DISPLAY -> io.updateDisplay();
			case ORDER_ITEM, ORDER_BATCH -> {
				OrderResult previous = lastOrder;
				lastOrder = OrderResult.INVALID_ORDER;
				try {
					lastOrder = order(block, io);
				} finally {
					if (lastOrder != previous)
						version++;
				}
			}
			case EXTENSION -> invoke(block, io);
			default -> throw new IllegalStateException("Expected a computer command: " + block.op());
		}
	}

	private void bindStockFrequency(Block block, ComputerIO io) {
		String name = firstName(block);
		String frequency = ((Literal) block.inputs().get(1)).text();
		UUID network = frequency.isEmpty() ? null : UUID.fromString(frequency);
		ComputerChannelNames stockNames = io.stockNames();
		int slot = network == null ? stockNames.find(name) : stockNames.slotToBind(name, i -> io.matchesStockFrequency(i, network));
		if (slot < 0 && !frequency.isEmpty())
			throw new InvalidInput(Problem.STOCK_NAME_LIMIT);
		if (slot >= 0) {
			if (!io.setStockFrequency(slot, network))
				throw new InvalidInput(Problem.STOCK_NETWORK);
			stockNames.set(slot, frequency.isEmpty() ? "" : name);
		}
	}

	private String input(Block block, int index, ComputerIO io) {
		return value(block, index, io).asText();
	}

	@Nullable
	private Frame pushFrame(Script script, List<Block> body, @Nullable Block loop, int count, long now, ComputerIO io) {
		if (script.frames.size() >= MAX_EXECUTION_FRAMES) {
			fail(Status.STACK_LIMIT, io);
			return null;
		}
		Frame frame = new Frame(body, loop, count, now);
		// Branches and loops keep the enclosing invocation, including across waits.
		frame.scope = script.frames.getFirst().scope;
		script.frames.push(frame);
		return frame;
	}

	// Collection values are immutable. The iterator keeps the starting snapshot even if the variable is reassigned.
	private static Iterator<MapValue.Entry> iterationEntries(ComputerValue collection) {
		return switch (collection) {
			case MapValue map -> map.entries().values().iterator();
			case ListValue list -> IntStream.range(0, list.entries().size())
				.mapToObj(i -> new MapValue.Entry(numeric(i + 1L), list.entries().get(i))).iterator();
			default -> throw new InvalidInput(Problem.EXPECTED_COLLECTION);
		};
	}

	private Frame enclosingLoop(boolean iterationOnly) {
		if (activeScript != null && calls.isEmpty())
			for (Frame frame : activeScript.frames) {
				if (frame.procedure)
					break;
				if (frame.loop != null && (!iterationOnly || frame.loop.op() == Op.FOR_EACH))
					return frame;
			}
		throw new InvalidInput(iterationOnly ? Problem.ITERATION_SCOPE : Problem.LOOP_SCOPE);
	}

	private ListValue splitList(Block block, ComputerIO io) {
		return new ListValue(splitText(input(block, 0, io), input(block, 1, io)).stream()
			.limit(MAX_ENTRIES).<ComputerValue>map(Scalar::new).toList());
	}

	private ComputerValue value(Block block, int index, ComputerIO io) {
		return switch (block.inputs().get(index)) {
			case Literal literal -> new Scalar(literal.text(), literal.type());
			case Block reporter -> {
				Block parent = currentBlock;
				currentBlock = reporter;
				// A call can join several separately valid expression trees on the Java stack.
				if (evaluationDepth >= MAX_EVALUATION_DEPTH)
					throw new InvalidInput(Problem.FUNCTION_DEPTH);
				ComputerValue result;
				evaluationDepth++;
				try {
					result = evaluate(reporter, io);
				} finally {
					evaluationDepth--;
				}
				io.executionBudget().check();
				// On failure the diagnostic needs the innermost reporter that did not return.
				currentBlock = parent;
				yield result;
			}
			case EmptyInput ignored -> throw new IllegalStateException("Unfilled computer input in " + block.op());
		};
	}

	private ComputerValue evaluate(Block block, ComputerIO io) {
		if (evalBudget-- <= 0 && !calls.isEmpty())
			throw new InvalidInput(Problem.EXPRESSION_LIMIT);
		return switch (block.op()) {
			case CALL_FUNCTION -> callFunction(block, io);
			case FUNCTION_PARAMETER -> {
				CallScope scope = currentScope();
				ComputerValue argument = scope == null ? null : scope.parameters.get(firstName(block));
				if (argument == null)
					throw new InvalidInput(Problem.PARAMETER_SCOPE);
				yield argument;
			}
			case RANDOM -> random(value(block, 0, io), value(block, 1, io));
			case CHANCE -> bool(random.nextDouble() * 100 < number(block, 0, io));
			case PICK_TEXT -> new Scalar(pick(splitText(input(block, 0, io), input(block, 1, io))));
			case SPLIT_LIST -> splitList(block, io);
			case ITERATION_KEY -> enclosingLoop(true).entry.key();
			case ITERATION_VALUE -> enclosingLoop(true).entry.value();
			case LIST_LENGTH -> numeric(list(block, io).size());
			case LIST_JOIN -> ComputerValue.join(list(block, io), value(block, 1, io));
			case MAP_HAS -> bool(map(block, io).containsKey(input(block, 1, io)));
			case MAP_LENGTH -> numeric(map(block, io).size());
			case READ_REDSTONE -> numeric(readRedstone(block, io));
			case HAS_REDSTONE -> bool(readRedstone(block, io) > 0);
			case RISING_EDGE -> bool(signalChange(block, io).rising());
			case FALLING_EDGE -> bool(signalChange(block, io).falling());
			case READ_INPUT_PORT -> inputPort(block, io);
			case READ_INPUT_LINE -> {
				List<ComputerValue> lines = inputPort(block, io).entries();
				double row = value(block, 1, io).tryNumber(false);
				yield row >= 1 && row <= lines.size() && row == Math.rint(row) ? lines.get((int) row - 1) : new Scalar("");
			}
			case TIMER -> numeric(block.definition().timeUnit().elapsed(Math.max(0L, io.gameTick() - timerStartTick)));
			case STOCK_COUNT -> {
				int slot = stockSlot(block, io);
				List<String> filters = stockFilters(list(block, io));
				yield numeric(slot < 0 ? 0 : io.stockCount(slot, filters));
			}
			case HAS_STOCK -> {
				int slot = stockSlot(block, io);
				List<String> filters = stockFilters(list(block, io));
				yield bool(!filters.isEmpty() && (slot < 0 ? 0 : io.stockCount(slot, filters)) >= number(block, 1, io));
			}
			case STOCK_TOTAL, STOCK_TYPES -> {
				int slot = stockSlot(block, io);
				if (slot < 0)
					yield numeric(0);
				yield numeric(block.op() == Op.STOCK_TOTAL ? io.stockTotal(slot) : io.stockTypes(slot));
			}
			case STOCK_DETAILS -> stockDetails(block, io);
			case LAST_ORDER -> bool(lastOrder == OrderResult.PACKED);
			case ORDER_RESULT_IS -> bool(lastOrder.key().equals(input(block, 0, io)));
			case ORDER_RESULT -> {
				String key = lastOrder.key();
				yield new Scalar(key, DataType.TEXT, List.of(new ComputerText.Part(key, OrderResult.displayName(key))));
			}
			case VARIABLE -> variableValue(firstName(block));
			case LIST, MAP -> evaluateCollection(block, io);
			case LIST_GET -> {
				List<ComputerValue> entries = list(block, io);
				int index = listIndex(block, io);
				yield index < 0 || index >= entries.size() ? Missing.INSTANCE : entries.get(index);
			}
			case MAP_GET -> {
				MapValue.Entry entry = map(block, io).get(input(block, 1, io));
				yield entry == null ? Missing.INSTANCE : entry.value();
			}
			case PICK_LIST -> {
				List<ComputerValue> entries = list(block, io);
				yield entries.isEmpty() ? Missing.INSTANCE : entries.get(random.nextInt(entries.size()));
			}
			case TO_ITEM -> new Scalar(input(block, 0, io).strip(), DataType.ITEM);
			case ITEM_HAS_TAG -> bool(ComputerItemReference.matchesTag(input(block, 0, io), input(block, 1, io)));
			case TO_LIST -> {
				ComputerValue value = value(block, 0, io);
				yield value instanceof ListValue ? value : new ListValue(value.asList());
			}
			case TO_MAP -> {
				ComputerValue value = value(block, 0, io);
				yield value instanceof MapValue ? value : new MapValue(value.asMap());
			}
			case EXPRESSION -> block.definition().expression().evaluate(i -> value(block, i, io), this::chargeExpression);
			case EXTENSION -> invoke(block, io);
			default -> pure(block.op(), i -> value(block, i, io));
		};
	}

	private void chargeExpression() {
		if (evalBudget-- <= 0)
			throw new InvalidInput(Problem.EXPRESSION_LIMIT);
	}

	private record Routine(Block block, List<String> parameters) {}

	private static final class CallScope {
		final Map<String, ComputerValue> parameters = new HashMap<>();
		final Map<String, ValueCell> locals = new HashMap<>();
		@Nullable Map<Block, ValueCell> collections;

		void assign(String name, ComputerValue value) {
			if (name.isEmpty() || locals.size() >= MAX_VARIABLES && !locals.containsKey(name))
				throw new InvalidInput(Problem.FUNCTION_LOCAL);
			locals.put(name, new ValueCell(value));
		}
	}

	@Nullable
	private CallScope currentScope() {
		if (!calls.isEmpty())
			return calls.peek();
		return activeScript == null || activeScript.frames.isEmpty() ? null : activeScript.frames.getFirst().scope;
	}

	private CallScope arguments(Block call, Routine definition, ComputerIO io) {
		if (call.inputs().size() - 1 != definition.parameters.size())
			throw new InvalidInput(call.op() == Op.CALL_PROCEDURE ? Problem.PROCEDURE_ARITY : Problem.FUNCTION_ARITY);
		// Evaluate once in caller order before installing the callee's scope.
		CallScope scope = new CallScope();
		for (int i = 0; i < definition.parameters.size(); i++)
			scope.parameters.put(definition.parameters.get(i), value(call, i + 1, io));
		return scope;
	}

	private ComputerValue callFunction(Block call, ComputerIO io) {
		Routine definition = functions.get(firstName(call));
		if (definition == null)
			throw new InvalidInput(Problem.UNKNOWN_FUNCTION);
		if (calls.size() >= MAX_FUNCTION_DEPTH)
			throw new InvalidInput(Problem.FUNCTION_DEPTH);

		CallScope scope = arguments(call, definition, io);
		calls.push(scope);
		try {
			// A function runs to completion without yielding or changing the caller's frames.
			long now = io.gameTick();
			Deque<Iterator<Block>> bodies = new ArrayDeque<>();
			bodies.push(definition.block.bodies().getFirst().iterator());
			while (!bodies.isEmpty()) {
				if (!bodies.peek().hasNext()) {
					bodies.pop();
					continue;
				}
				Block command = bodies.peek().next();
				currentBlock = command;
				chargeExpression();
				io.executionBudget().check();
				switch (ComputerPlacementValidation.step(command.op())) {
					case RETURN -> { return value(command, 0, io); }
					case BRANCH -> {
						List<Block> branch = selectedBranch(command, io, now);
						if (branch != null)
							bodies.push(branch.iterator());
					}
					case IMMEDIATE -> {
						executeImmediate(command, io, now);
						io.executionBudget().check();
					}
					case FORBIDDEN -> throw new InvalidInput(Problem.FUNCTION_COMMAND);
				}
			}
			currentBlock = definition.block;
			throw new InvalidInput(Problem.MISSING_RETURN);
		} finally {
			calls.pop();
		}
	}

	private ComputerValue invoke(Block block, ComputerIO io) {
		ComputerOperations.Operation operation = block.definition().extension();
		List<Value> inputs = new ArrayList<>(operation.inputs().size());
		for (int i = 0; i < operation.inputs().size(); i++) {
			ComputerValue argument = value(block, i, io);
			var type = operation.inputs().get(i);
			inputs.add(switch (type) {
				case NUMBER -> Value.number(argument.asNumber());
				case BOOLEAN -> Value.bool(argument.asBoolean());
				case TEXT, ITEM, ITEM_TAG -> new Value(type, argument.asText());
			});
		}
		try {
			var result = operation.handler().apply(io.operationContext(inputs, block.definition().parameters()));
			if (operation.result() == null)
				return Missing.INSTANCE;
			if (result == null || result.type() != operation.result())
				throw new IllegalArgumentException("Unexpected computer operation result");
			return switch (result.type()) {
				case NUMBER -> numeric(result.asNumber());
				case BOOLEAN -> bool(result.asBoolean());
				case TEXT, ITEM, ITEM_TAG -> new Scalar(result.text(), DataType.valueOf(result.type().name()));
			};
		} catch (RuntimeException exception) {
			if (diagnostic == null)
				com.mojang.logging.LogUtils.getLogger().warn("Computer operation failed for {}", block.definition().id(), exception);
			throw new InvalidInput(Problem.EXTENSION);
		}
	}

	static ComputerValue pure(Op op, IntFunction<ComputerValue> args) {
		return switch (op) {
			case ADD -> add(args.apply(0), args.apply(1));
			case SUBTRACT -> numeric(args.apply(0).asNumber() - args.apply(1).asNumber());
			case MULTIPLY -> numeric(args.apply(0).asNumber() * args.apply(1).asNumber());
			case DIVIDE, MOD -> {
				double a = args.apply(0).asNumber();
				double b = args.apply(1).asNumber();
				if (b == 0)
					throw new InvalidInput(op == Op.DIVIDE ? Problem.DIVIDE_BY_ZERO : Problem.MOD_BY_ZERO);
				if (op == Op.DIVIDE)
					yield numeric(a / b);
				double remainder = a % b;
				yield numeric(remainder != 0 && (remainder < 0) != (b < 0) ? remainder + b : remainder);
			}
			case ROUND -> numeric(Math.floor(args.apply(0).asNumber() + 0.5));
			case FLOOR -> numeric(Math.floor(args.apply(0).asNumber()));
			case CEIL -> numeric(Math.ceil(args.apply(0).asNumber()));
			case ABS -> numeric(Math.abs(args.apply(0).asNumber()));
			case PI -> numeric(Math.PI);
			case E -> numeric(Math.E);
			case LERP, LERP_ANGLE -> {
				double from = args.apply(0).asNumber();
				double to = args.apply(1).asNumber();
				double t = args.apply(2).asNumber();
				yield numeric(op == Op.LERP ? lerp(from, to, t) : from + angleDelta(from, to) * t);
			}
			case MAP_RANGE -> {
				double value = args.apply(0).asNumber();
				double fromLow = args.apply(1).asNumber();
				double fromHigh = args.apply(2).asNumber();
				double toLow = args.apply(3).asNumber();
				double toHigh = args.apply(4).asNumber();
				yield numeric(fromLow == fromHigh ? toLow : lerp(toLow, toHigh, (value - fromLow) / (fromHigh - fromLow)));
			}
			case CLAMP -> {
				double value = args.apply(0).asNumber();
				double a = args.apply(1).asNumber();
				double b = args.apply(2).asNumber();
				yield numeric(Math.clamp(value, Math.min(a, b), Math.max(a, b)));
			}
			case MIN -> numeric(Math.min(args.apply(0).asNumber(), args.apply(1).asNumber()));
			case MAX -> numeric(Math.max(args.apply(0).asNumber(), args.apply(1).asNumber()));
			case POWER -> numeric(Math.pow(args.apply(0).asNumber(), args.apply(1).asNumber()));
			case SQRT -> numeric(Math.sqrt(args.apply(0).asNumber()));
			case EXP -> numeric(Math.exp(args.apply(0).asNumber()));
			case LN -> numeric(logarithm(Math.E, args.apply(0).asNumber()));
			case LOG10 -> numeric(logarithm(10, args.apply(0).asNumber()));
			case LOG2 -> numeric(logarithm(2, args.apply(0).asNumber()));
			case LOG -> numeric(logarithm(args.apply(0).asNumber(), args.apply(1).asNumber()));
			case SIN -> numeric(Math.sin(Math.toRadians(args.apply(0).asNumber())));
			case COS -> numeric(Math.cos(Math.toRadians(args.apply(0).asNumber())));
			case TAN -> numeric(Math.tan(Math.toRadians(args.apply(0).asNumber())));
			case ASIN -> numeric(Math.toDegrees(Math.asin(args.apply(0).asNumber())));
			case ACOS -> numeric(Math.toDegrees(Math.acos(args.apply(0).asNumber())));
			case ATAN -> numeric(Math.toDegrees(Math.atan(args.apply(0).asNumber())));
			case ATAN2 -> numeric(atan2Degrees(args.apply(0).asNumber(), args.apply(1).asNumber()));
			case TO_RADIANS -> numeric(Math.toRadians(args.apply(0).asNumber()));
			case TO_DEGREES -> numeric(Math.toDegrees(args.apply(0).asNumber()));
			case EQUALS -> bool(args.apply(0).equivalent(args.apply(1)));
			case NOT_EQUALS -> bool(!args.apply(0).equivalent(args.apply(1)));
			case LESS_EQUAL -> bool(compare(args.apply(0), args.apply(1)) <= 0);
			case GREATER_EQUAL -> bool(compare(args.apply(0), args.apply(1)) >= 0);
			case TEXT_EQUALS -> bool(args.apply(0).asText().equals(args.apply(1).asText()));
			case LESS -> bool(compare(args.apply(0), args.apply(1)) < 0);
			case GREATER -> bool(compare(args.apply(0), args.apply(1)) > 0);
			case AND -> bool(args.apply(0).asBoolean() && args.apply(1).asBoolean());
			case OR -> bool(args.apply(0).asBoolean() || args.apply(1).asBoolean());
			case XOR -> bool(args.apply(0).asBoolean() ^ args.apply(1).asBoolean());
			case NOT -> bool(!args.apply(0).asBoolean());
			case JOIN -> ComputerValue.join(List.of(args.apply(0), args.apply(1)), Missing.INSTANCE);
			case LENGTH -> {
				String text = args.apply(0).asText();
				yield numeric(text.codePointCount(0, text.length()));
			}
			case CONTAINS -> bool(
				args.apply(0).asText().toLowerCase(Locale.ROOT).contains(args.apply(1).asText().toLowerCase(Locale.ROOT)));
			case PARSE_NUMBER -> numeric(Scalar.extractNumber(args.apply(0).asText()));
			case SUBSTRING -> {
				String text = args.apply(0).asText();
				int length = text.codePointCount(0, text.length());
				int first = Math.clamp(Math.round(args.apply(1).asNumber()), 1, length + 1) - 1;
				int count = Math.clamp(Math.round(args.apply(2).asNumber()), 0, length - first);
				int start = text.offsetByCodePoints(0, first);
				yield new Scalar(text.substring(start, text.offsetByCodePoints(start, count)));
			}
			case REPLACE_TEXT -> {
				String text = args.apply(0).asText();
				String target = args.apply(1).asText();
				yield new Scalar(target.isEmpty() ? text : text.replace(target, args.apply(2).asText()));
			}
			case FORMAT_NUMBER -> {
				double value = args.apply(0).asNumber();
				int decimals = Math.clamp(Math.round(args.apply(1).asNumber()), 0, 16);
				yield new Scalar(String.format(Locale.ROOT, "%." + decimals + "f", value));
			}
			case PROGRESS_BAR -> {
				double value = args.apply(0).asNumber();
				double total = args.apply(1).asNumber();
				int width = Math.clamp(Math.round(args.apply(2).asNumber()), 1, 128);
				int filled = total <= 0 ? 0 : Math.clamp(Math.round(value / total * width), 0, width);
				yield new Scalar("█".repeat(filled) + "░".repeat(width - filled));
			}
			case TO_TEXT -> args.apply(0).toText();
			case TO_NUMBER -> numeric(args.apply(0).asNumber());
			case TO_BOOLEAN -> bool(args.apply(0).asBoolean());
			default -> throw new IllegalStateException("Expected a pure computer operation: " + op);
		};
	}

	@Nullable
	private ValueCell inlineCollection(Block block) {
		CallScope scope = currentScope();
		if (scope == null)
			return inlineCollections.get(block);
		return scope.collections == null ? null : scope.collections.get(block);
	}

	private ComputerValue evaluateCollection(Block block, ComputerIO io) {
		ValueCell stored = inlineCollection(block);
		if (stored != null)
			return stored.value;
		if (block.op() == Op.LIST) {
			List<ComputerValue> entries = new ArrayList<>(block.inputs().size());
			for (int i = 0; i < block.inputs().size(); i++)
				entries.add(value(block, i, io));
			return new ListValue(entries);
		}
		Map<String, MapValue.Entry> entries = new LinkedHashMap<>();
		for (int i = 0; i < block.inputs().size(); i += 2) {
			Scalar key = value(block, i, io).asScalar();
			entries.put(key.text(), new MapValue.Entry(key, value(block, i + 1, io)));
		}
		return new MapValue(entries);
	}

	private static ComputerValue add(ComputerValue first, ComputerValue second) {
		if (first instanceof MapValue left && second instanceof MapValue right) {
			Map<String, MapValue.Entry> entries = new LinkedHashMap<>(left.entries());
			entries.putAll(right.entries());
			if (entries.size() > MAX_ENTRIES)
				throw new ComputerValue.LimitExceeded();
			return new MapValue(entries);
		}
		if (first instanceof ListValue || second instanceof ListValue) {
			List<ComputerValue> entries = new ArrayList<>(first.asList());
			entries.addAll(second.asList());
			if (entries.size() > MAX_ENTRIES)
				throw new ComputerValue.LimitExceeded();
			return new ListValue(entries);
		}
		if (isNumericOperand(first) && isNumericOperand(second))
			return numeric(first.asNumber() + second.asNumber());
		return ComputerValue.join(List.of(first, second), Missing.INSTANCE);
	}

	private static boolean isNumericOperand(ComputerValue value) {
		return value == Missing.INSTANCE
			|| value instanceof Scalar scalar && (scalar.type() == DataType.NUMBER || scalar.type() == DataType.BOOLEAN);
	}

	private void tuneFrequency(Block block, ComputerIO io) {
		String name = firstName(block);
		String first = "";
		String second = "";
		if (block.inputs().get(1) instanceof Block inline && inline.op() == Op.LIST && inlineCollection(inline) == null) {
			// Evaluate only the two frequency items, even if the inline list has additional rows.
			if (!inline.inputs().isEmpty())
				first = input(inline, 0, io).strip();
			if (inline.inputs().size() >= 2)
				second = input(inline, 1, io).strip();
		} else {
			List<ComputerValue> entries = value(block, 1, io).asList();
			if (!entries.isEmpty())
				first = entries.getFirst().asText().strip();
			if (entries.size() >= 2)
				second = entries.get(1).asText().strip();
		}
		FrequencyPair pair = frequencyPair(first, second, io);
		ComputerChannelNames wirelessNames = io.wirelessNames();
		int slot = pair.isEmpty() ? wirelessNames.find(name) : wirelessNames.slotToBind(name, i -> io.matchesWirelessFrequency(i, pair));
		if (slot < 0) {
			if (pair.isEmpty())
				return;
			throw new InvalidInput(Problem.WIRELESS_NAME_LIMIT);
		}
		io.tuneRedstone(slot, pair);
		wirelessNames.set(slot, pair.isEmpty() ? "" : name);
	}

	private static List<String> stockFilters(List<ComputerValue> entries) {
		List<String> filters = new ArrayList<>(entries.size());
		for (ComputerValue entry : entries) {
			if (entry instanceof Scalar scalar && !scalar.text().isBlank())
				filters.add(scalar.text().strip());
		}
		return filters;
	}

	private int stockSlot(Block block, ComputerIO io) {
		return io.stockNames().find(literalName(block.inputs().getLast()));
	}

	private MapValue stockDetails(Block block, ComputerIO io) {
		List<String> items = new ArrayList<>();
		for (ComputerValue entry : list(block, io)) {
			String id = entry.asText().strip();
			if (!isItemOrTag(id, io))
				throw new InvalidInput(Problem.ITEM);
			items.add(id);
		}
		int slot = stockSlot(block, io);
		Map<String, Long> counts = slot < 0 ? null : io.stockDetails(slot, items);
		if (counts == null)
			throw new InvalidInput(Problem.STOCK_NETWORK);
		Map<String, MapValue.Entry> entries = new LinkedHashMap<>();
		counts.forEach((id, count) -> {
			if (entries.size() < MAX_ENTRIES)
				entries.put(id, new MapValue.Entry(new Scalar(id, DataType.ITEM), numeric(count)));
		});
		return new MapValue(entries);
	}

	private OrderResult order(Block block, ComputerIO io) {
		int slot = stockSlot(block, io);
		String address = input(block, block.op() == Op.ORDER_ITEM ? 2 : 1, io);
		if (address.isBlank())
			throw new InvalidInput(Problem.ADDRESS);
		if (block.op() == Op.ORDER_ITEM)
			return slot < 0 ? OrderResult.NETWORK_UNAVAILABLE
				: io.orderStock(slot, address, List.of(orderEntry(input(block, 0, io), value(block, 1, io), io)));

		List<OrderEntry> entries = new ArrayList<>();
		if (block.inputs().getFirst() instanceof Block inline && inline.op() == Op.MAP && inlineCollection(inline) == null) {
			// Inline orders can have repeated item rows, which the logistics layer sums.
			for (int i = 0; i < inline.inputs().size(); i += 2) {
				String item = input(inline, i, io).strip();
				if (!item.isEmpty())
					entries.add(orderEntry(item, value(inline, i + 1, io), io));
			}
		} else {
			ComputerValue items = value(block, 0, io);
			if (items instanceof Scalar item) {
				if (!item.text().isBlank())
					entries.add(orderEntry(item.text(), numeric(1), io));
			} else {
				items.asMap().forEach((key, entry) -> {
					if (!key.isBlank())
						entries.add(orderEntry(key, entry.value(), io));
				});
			}
		}
		if (entries.isEmpty())
			throw new InvalidInput(Problem.ORDER_ITEMS);
		return slot < 0 ? OrderResult.NETWORK_UNAVAILABLE : io.orderStock(slot, address, entries);
	}

	private static OrderEntry orderEntry(String reference, ComputerValue quantity, ComputerIO io) {
		String item = reference.strip();
		if (item.isEmpty() || !isItemOrTag(item, io))
			throw new InvalidInput(Problem.ITEM);
		long count = orderQuantity(quantity);
		if (count < 1)
			throw new InvalidInput(Problem.QUANTITY);
		return new OrderEntry(item, count);
	}

	static long orderQuantity(ComputerValue quantity) {
		double count = quantity.tryNumber(true);
		return Double.isFinite(count) ? Math.round(count) : 0;
	}

	private static boolean isItemOrTag(String reference, ComputerIO io) {
		return ComputerItemReference.parseTag(reference, false) != null || io.isItem(reference, false);
	}

	private boolean condition(Block block, int index, ComputerIO io) {
		return value(block, index, io).asBoolean();
	}

	private int readRedstone(Block block, ComputerIO io) {
		int slot = io.wirelessNames().find(firstName(block));
		return slot < 0 ? 0 : io.readRedstone(slot);
	}

	private static FrequencyPair frequencyPair(String first, String second, ComputerIO io) {
		if ((!first.isEmpty() && !io.isItem(first, true)) || (!second.isEmpty() && !io.isItem(second, true)))
			throw new InvalidInput(Problem.FREQUENCY);
		return new FrequencyPair(first, second);
	}

	private void writeRedstone(Block block, int power, int duration, ComputerIO io) {
		int slot = io.wirelessNames().find(firstName(block));
		if (slot >= 0)
			io.writeRedstone(slot, power, duration);
	}

	private SignalChange signalChange(Block block, ComputerIO io) {
		int slot = io.wirelessNames().find(firstName(block));
		return slot < 0 ? SignalChange.NONE : new SignalChange(previousSignals[slot], sampledSignals[slot]);
	}

	private ListValue inputPort(Block block, ComputerIO io) {
		return io.readInputPort(index(block, io, io.capacity().inputPorts(), Problem.INPUT_PORT));
	}

	private int index(Block block, ComputerIO io, int range, Problem problem) {
		return index(value(block, 0, io), range, problem);
	}

	private static int index(ComputerValue value, int range, Problem problem) {
		double number = value.tryNumber(false);
		if (!validIndex(number, range))
			throw new InvalidInput(problem);
		return (int) number - 1;
	}

	static boolean validIndex(double number, int range) {
		return number >= 1 && number <= range && number == Math.rint(number);
	}

	private int power(Block block, ComputerIO io) {
		return Math.clamp(Math.round(requireNumber(value(block, 1, io), Problem.SIGNAL_STRENGTH)), 0, 15);
	}

	private static double requireNumber(ComputerValue value, Problem problem) {
		double number = value.tryNumber(true);
		if (!Double.isFinite(number))
			throw new InvalidInput(problem);
		return number;
	}

	private double number(Block block, int index, ComputerIO io) {
		return value(block, index, io).asNumber();
	}

	private int rounded(Block block, int index, ComputerIO io, int min, int max) {
		return Math.clamp(Math.round(number(block, index, io)), min, max);
	}

	private int duration(Block block, int slot, ComputerIO io) {
		return block.definition().timeUnit().duration(number(block, slot, io));
	}

	private static double lerp(double a, double b, double share) {
		return a * (1 - share) + b * share;
	}

	private static double logarithm(double base, double value) {
		if (base <= 0 || base == 1 || value <= 0)
			throw new InvalidInput(Problem.MATH_DOMAIN);
		if (base == 10)
			return Math.log10(value);
		return base == Math.E ? Math.log(value) : Math.log(value) / Math.log(base);
	}

	private static double atan2Degrees(double y, double x) {
		// Keep the zero vector at 0 and the negative X axis at +180 even for signed zero.
		return y == 0 ? (x < 0 ? 180 : 0) : Math.toDegrees(Math.atan2(y, x));
	}

	private static double angleDelta(double from, double to) {
		return Mth.wrapDegrees(to % 360 - from % 360);
	}

	private static List<String> splitText(String text, String delimiter) {
		return delimiter.isEmpty() ? List.of(text) : List.of(text.split(Pattern.quote(delimiter), -1));
	}

	private List<ComputerValue> list(Block block, ComputerIO io) {
		return value(block, 0, io).asList();
	}

	private int listIndex(Block block, ComputerIO io) {
		return rounded(block, 1, io, 0, MAX_ENTRIES + 1) - 1;
	}

	private Map<String, MapValue.Entry> map(Block block, ComputerIO io) {
		return value(block, 0, io).asMap();
	}

	private static String firstName(Block block) {
		return literalName(block.inputs().getFirst());
	}

	private static String literalName(Input input) {
		return ((Literal) input).text().strip();
	}

	@Nullable
	private static String referencedVariableName(Input input) {
		if (input instanceof Block reporter && reporter.op() == Op.VARIABLE)
			return firstName(reporter);
		return null;
	}

	@Nullable
	private ValueCell collectionTarget(Block block, int index, Op kind, boolean create, ComputerIO io) {
		Input source = block.inputs().get(index);
		String name = referencedVariableName(source);
		if (name != null)
			return namedCollection(name, kind, create);
		ComputerValue value = value(block, index, io);
		Block owner = source instanceof Block reporter && reporter.op().isCollection() ? reporter : block;
		// Inline edits in a function or procedure live only as long as that invocation.
		CallScope scope = currentScope();
		if (scope != null) {
			if (scope.collections == null)
				scope.collections = new IdentityHashMap<>();
			return scope.collections.computeIfAbsent(owner, ignored -> new ValueCell(value));
		}
		return inlineCollections.computeIfAbsent(owner, ignored -> new ValueCell(value));
	}

	@Nullable
	private ValueCell namedCollection(String name, Op kind, boolean create) {
		ValueCell variable = variableCell(name);
		if (variable != null || !create)
			return variable;
		putVariable(name, kind == Op.LIST ? EMPTY_LIST : EMPTY_MAP);
		return variables.get(name);
	}

	@Nullable
	private ValueCell variableCell(String name) {
		CallScope scope = currentScope();
		return scope == null ? variables.get(name) : scope.locals.getOrDefault(name, variables.get(name));
	}

	private ComputerValue variableValue(String name) {
		ValueCell cell = variableCell(name);
		return cell == null ? Missing.INSTANCE : cell.value;
	}

	private String pick(List<String> values) {
		return values.isEmpty() ? "" : values.get(random.nextInt(values.size()));
	}

	private void putVariable(String name, ComputerValue value) {
		if (name.isEmpty())
			throw new ProgramFailure(Status.EMPTY_VARIABLE);
		if (variables.size() == MAX_VARIABLES && !variables.containsKey(name))
			throw new ProgramFailure(Status.VARIABLE_LIMIT);
		ValueCell cell = variables.get(name);
		if (cell == null) {
			variables.put(name, new ValueCell(value));
			version++;
		} else {
			setValue(cell, value);
		}
	}

	private void setValue(ValueCell cell, ComputerValue value) {
		ComputerValue previous = cell.value;
		cell.value = value;
		if (value != previous && (!value.equals(previous) || !value.asText().equals(previous.asText())))
			version++;
	}

	private void setActiveBlock(int index) {
		if (activeBlockIndex != index) {
			activeBlockIndex = index;
			version++;
		}
	}

	private void report(Problem problem, ComputerIO io) {
		if (diagnostic != null)
			return;
		diagnostic = new Diagnostic(problem, blockIndices.getOrDefault(currentBlock, -1));
		io.showError();
		version++;
	}

	private void fail(Status error, ComputerIO io) {
		diagnostic = null;
		finish(error);
		io.showError();
	}

	private void finish(Status result) {
		finishAt = 0;
		scripts.clear();
		procedures.clear();
		functions.clear();
		inlineCollections.clear();
		// A terminal error leaves the instruction pointer on its failing block for the editor.
		activeBlockIndex = result.isError() && currentBlock != null ? blockIndices.getOrDefault(currentBlock, -1) : -1;
		blockIndices = Map.of();
		currentBlock = null;
		if (diagnostic == null && !result.isError())
			executionProgram = null;
		status = result;
		version++;
	}

	long version() { return version; }

	Snapshot snapshot(List<Component> output, boolean liveOutput, List<ChannelState> channels, List<InputPortInfo> inputPorts,
		List<StockStatus> stockStatuses, boolean hasOperator, ComputerIO io) {
		int activeScripts = 0;
		int eventListeners = 0;
		for (Script script : scripts) {
			if (!script.frames.isEmpty())
				activeScripts++;
			if (script.event != null)
				eventListeners++;
		}
		return new Snapshot(status, activeBlockIndex, diagnostic, output, liveOutput,
			variables.entrySet().stream().map(entry -> snapshotVariable(entry.getKey(), entry.getValue().value)).toList(),
			channels, inputPorts, io.wirelessNames().snapshot(), io.stockNames().snapshot(),
			stockStatuses, lastOrder, activeScripts, eventListeners, status == Status.RUNNING && finishAt != 0, hasOperator);
	}

	private static Variable snapshotVariable(String name, ComputerValue value) {
		return switch (value) {
			case Scalar scalar -> {
				VariableKind kind = switch (scalar.type()) {
					case NUMBER -> VariableKind.NUMBER;
					case BOOLEAN -> VariableKind.BOOLEAN;
					case ITEM, ITEM_TAG -> VariableKind.ITEM;
					default -> VariableKind.TEXT;
				};
				String itemRef = kind == VariableKind.ITEM ? scalar.text() : "";
				yield new Variable(name, kind, scalar.asDisplay(), itemRef, List.of());
			}
			case ListValue list -> new Variable(name, VariableKind.LIST, list.asDisplay(), "",
				list.entries().stream().map(entry -> new VariableEntry(Component.empty(), entry.asDisplay())).toList());
			case MapValue map -> new Variable(name, VariableKind.MAP, map.asDisplay(), "",
				map.entries().values().stream().map(entry -> new VariableEntry(entry.key().asDisplay(), entry.value().asDisplay())).toList());
			case Missing ignored -> new Variable(name, VariableKind.TEXT, Component.empty(), "", List.of());
		};
	}

	static String clampValue(String value) {
		if (value == null)
			return "";
		if (value.length() <= MAX_VALUE_LENGTH)
			return value;
		int end = MAX_VALUE_LENGTH;
		if (Character.isHighSurrogate(value.charAt(end - 1)))
			end--;
		return value.substring(0, end);
	}

	private Scalar random(ComputerValue first, ComputerValue second) {
		double a = first.asNumber();
		double b = second.asNumber();
		double low = Math.min(a, b);
		double high = Math.max(a, b);
		if (low == high)
			return numeric(low);
		boolean ints = !first.asText().contains(".") && !second.asText().contains(".") && low == Math.rint(low) && high == Math.rint(high)
			&& low >= Integer.MIN_VALUE && high <= Integer.MAX_VALUE;
		if (ints) {
			long min = (long) low;
			long max = (long) high;
			return numeric(random.nextLong(min, max + 1));
		}
		return numeric(randomBetween(low, high));
	}

	private double randomBetween(double a, double b) {
		return a == b ? a : lerp(Math.min(a, b), Math.max(a, b), random.nextDouble());
	}

	private static int compare(ComputerValue first, ComputerValue second) {
		double a = first.tryNumber(true);
		double b = second.tryNumber(true);
		if (Double.isFinite(a) && Double.isFinite(b))
			return a == b ? 0 : Double.compare(a, b);
		return first.asText().compareToIgnoreCase(second.asText());
	}

	private static Scalar numeric(double number) {
		if (Double.isNaN(number))
			throw new InvalidInput(Problem.MATH_DOMAIN);
		if (Double.isInfinite(number))
			throw new InvalidInput(Problem.NUMERIC_OVERFLOW);
		if (number == 0)
			return numeric(0L);
		String value = Double.toString(number);
		return new Scalar(value.endsWith(".0") ? value.substring(0, value.length() - 2) : value, DataType.NUMBER);
	}

	private static Scalar numeric(long number) {
		return new Scalar(Long.toString(number), DataType.NUMBER);
	}

	private static Scalar bool(boolean value) {
		return new Scalar(Boolean.toString(value), DataType.BOOLEAN);
	}

	public enum Status {
		READY, RUNNING, FINISHED, EMPTY_VARIABLE, VARIABLE_LIMIT, LIBRARY_LOCKED, MISSING_BLOCK, DEFINITION_CHANGED, STACK_LIMIT, COLLECTION_LIMIT,
		EXECUTION_LIMIT;

		public boolean isError() {
			return switch (this) {
				case READY, RUNNING, FINISHED -> false;
				case EMPTY_VARIABLE, VARIABLE_LIMIT, LIBRARY_LOCKED, MISSING_BLOCK, DEFINITION_CHANGED, STACK_LIMIT, COLLECTION_LIMIT, EXECUTION_LIMIT -> true;
			};
		}
	}

	public enum Problem {
		INPUT_PORT, OUTPUT_LINE, SIGNAL_STRENGTH, DURATION, FREQUENCY, ITEM, QUANTITY, ADDRESS, ORDER_ITEMS,
		DIVIDE_BY_ZERO, MOD_BY_ZERO, MATH_DOMAIN, NUMERIC_OVERFLOW, STOCK_NETWORK, WIRELESS_NAME_LIMIT, STOCK_NAME_LIMIT, LOOP_SCOPE, ITERATION_SCOPE, EXPECTED_COLLECTION,
		EXPRESSION_LIMIT, EXTENSION,
		FUNCTION_NAME, FUNCTION_PARAMETERS, UNKNOWN_FUNCTION, FUNCTION_ARITY, FUNCTION_DEPTH,
		PARAMETER_SCOPE, RETURN_SCOPE, FUNCTION_COMMAND, FUNCTION_LOCAL, MISSING_RETURN,
		PROCEDURE_NAME, UNKNOWN_PROCEDURE, PROCEDURE_ARITY, FUNCTION_RECURSION,
		EMPTY_INPUT, EMPTY_VARIABLE, UNAVAILABLE_BLOCK;

		public String messageKey() {
			return "scratch.problem." + name().toLowerCase(Locale.ROOT);
		}

		public Component message(ComputerCapacity capacity) {
			String key = "create_biotech.biocomputing." + messageKey();
			return switch (this) {
				case INPUT_PORT -> Component.translatable(key, capacity.inputPorts());
				case OUTPUT_LINE -> Component.translatable(key, capacity.outputLines());
				case WIRELESS_NAME_LIMIT -> Component.translatable(key, capacity.wirelessChannels());
				case STOCK_NAME_LIMIT -> Component.translatable(key, capacity.stockNetworkSlots());
				default -> Component.translatable(key);
			};
		}
	}

	public record Diagnostic(Problem problem, int blockIndex) {
		public Component message(ComputerCapacity capacity) {
			return problem.message(capacity);
		}
	}

	public enum VariableKind { NUMBER, TEXT, BOOLEAN, ITEM, LIST, MAP }

	public record VariableEntry(Component key, Component value) {}

	public record Variable(String name, VariableKind kind, Component value, String itemReference, List<VariableEntry> entries) {
		public Variable {
			entries = List.copyOf(entries);
		}
	}

	public enum StockStatus { UNBOUND, AVAILABLE, LOCKED, PROTECTED, UNAVAILABLE }

	public record ChannelState(String first, String second, int input, int output) {}

	public record InputPortInfo(int number, BlockPos source, Component sourceName, List<String> lines) {
		public InputPortInfo {
			lines = List.copyOf(lines);
		}

		public int lineCount() { return lines.size(); }
	}

	public record Snapshot(
		Status status,
		int activeBlockIndex,
		@Nullable Diagnostic diagnostic,
		List<Component> output,
		boolean liveOutput,
		List<Variable> variables,
		List<ChannelState> channels,
		List<InputPortInfo> inputPorts,
		List<String> wirelessNames,
		List<String> stockNames,
		List<StockStatus> stockStatuses,
		OrderResult lastOrder,
		int activeScripts,
		int eventListeners,
		boolean holdingOutputs,
		boolean hasOperator
	) {
		static final Snapshot EMPTY = new Snapshot(
			Status.READY, -1, null, List.of(), false, List.of(), List.of(),
			List.of(), List.of(), List.of(), List.of(), OrderResult.NONE, 0, 0, false, false
		);

		public Snapshot {
			output = List.copyOf(output);
			variables = List.copyOf(variables);
			channels = List.copyOf(channels);
			inputPorts = List.copyOf(inputPorts);
			wirelessNames = List.copyOf(wirelessNames);
			stockNames = List.copyOf(stockNames);
			stockStatuses = List.copyOf(stockStatuses);
		}

		public int problemBlockIndex() {
			if (diagnostic != null)
				return diagnostic.blockIndex();
			return status.isError() ? activeBlockIndex : -1;
		}
	}

	// A stop or a hard failure must unwind nested expressions before the enclosing
	// command can use their result, including when evaluating event or binding inputs.
	private static final class StopInvocation extends RuntimeException {
		static final StopInvocation INSTANCE = new StopInvocation();
		private StopInvocation() { super(null, null, false, false); }
	}

	private static final class ProgramFailure extends RuntimeException {
		final Status status;
		ProgramFailure(Status status) {
			super(null, null, false, false);
			this.status = status;
		}
	}

	private static final class InvalidInput extends RuntimeException {
		private final Problem problem;

		private InvalidInput(Problem problem) {
			super(null, null, false, false);
			this.problem = problem;
		}
	}

	private record Event(Block declaration, String message) {
		Op op() { return declaration.op(); }
	}

	private record SignalChange(int previous, int current) {
		private static final SignalChange NONE = new SignalChange(0, 0);

		boolean changed() { return previous != current; }
		boolean rising() { return previous == 0 && current > 0; }
		boolean falling() { return previous > 0 && current == 0; }
	}

	private static final class ValueCell {
		private ComputerValue value;

		private ValueCell(ComputerValue value) {
			this.value = value;
		}
	}

	private static final class Script {
		@Nullable
		private final Event event;
		private final List<Block> commands;
		private final Deque<Frame> frames = new ArrayDeque<>();
		private boolean broadcast, pending;
		private long wakeTick;

		private Script(@Nullable Event event, List<Block> commands) {
			this.event = event;
			this.commands = commands;
		}

		private void begin(long now) {
			frames.push(new Frame(commands, null, 1, now));
			pending = false;
			wakeTick = now;
		}

		private void stopInvocation() {
			frames.clear();
		}
	}

	private static final class Frame {
		private final List<Block> commands;
		private final Block loop;
		private int remaining;
		private int next;
		private long iterationStartTick;
		private long stableSince = -1;
		private long lastStableCheck;
		private boolean awaitingNextIteration;
		private boolean procedure;
		@Nullable private CallScope scope;
		private Iterator<MapValue.Entry> entries;
		private MapValue.Entry entry;

		private boolean advanceEntry() {
			if (!entries.hasNext())
				return false;
			entry = entries.next();
			return true;
		}

		private Frame(List<Block> commands, Block loop, int remaining, long iterationStartTick) {
			this.commands = commands;
			this.loop = loop;
			this.remaining = remaining;
			this.iterationStartTick = iterationStartTick;
		}
	}
}
