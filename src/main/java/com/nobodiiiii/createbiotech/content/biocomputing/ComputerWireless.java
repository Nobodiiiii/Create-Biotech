package com.nobodiiiii.createbiotech.content.biocomputing;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.IntPredicate;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.content.biocomputing.ComputerIO.FrequencyPair;
import com.simibubi.create.Create;
import com.simibubi.create.content.redstone.link.IRedstoneLinkable;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler;
import com.simibubi.create.content.redstone.link.RedstoneLinkNetworkHandler.Frequency;

import net.createmod.catnip.data.Couple;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

final class ComputerWireless {
	private static final ComputerRuntime.ChannelState EMPTY = new ComputerRuntime.ChannelState("", "", 0, 0);
	private final ComputerBlockEntity computer;
	private final Radio[] channelRadios;
	// Idle creative machines should not poll or publish 256 empty channels on every tick.
	private final List<Radio> bound = new ArrayList<>();

	ComputerWireless(ComputerBlockEntity computer, int slots) {
		this.computer = computer;
		channelRadios = new Radio[slots];
	}

	int read(int slot) {
		Radio radio = channelRadios[slot];
		return radio == null ? 0 : radio.input;
	}

	boolean write(int slot, int power, int pulseTicks, long now) {
		Radio radio = channelRadios[slot];
		if (radio == null)
			return false;
		// Every write replaces this channel's hold, even if it repeats the same strength.
		if (power == 0)
			return radio.setOutput(0, 0);
		radio.holdUntil = now + (pulseTicks > 0 ? pulseTicks : ComputerConfig.outputHoldTicks());
		return radio.setOutput(power, pulseTicks > 0 ? radio.holdUntil : 0);
	}

	long outputDeadline() {
		long deadline = 0;
		for (Radio radio : bound)
			deadline = Math.max(deadline, radio.holdUntil);
		return deadline;
	}

	boolean tune(int slot, FrequencyPair requested) {
		Radio radio = channelRadios[slot];
		FrequencyPair pair = new FrequencyPair(requested.first().strip(), requested.second().strip());
		if (pair.isEmpty()) {
			if (radio == null)
				return false;
			if (computer.getLevel() instanceof ServerLevel level)
				radio.disconnect(level);
			bound.remove(radio);
			channelRadios[slot] = null;
			return true;
		}
		if (radio != null && pair.equals(radio.frequency))
			return false;
		Couple<Frequency> key = networkKey(pair);
		if (key == null)
			return false;
		if (radio == null) {
			radio = new Radio();
			channelRadios[slot] = radio;
			bound.add(radio);
		}
		radio.frequency = pair;
		radio.key = key;
		radio.input = radio.sample(computer.getLevel());
		return true;
	}

	boolean tickInputs(ServerLevel level, long now) {
		boolean changed = false;
		for (Radio radio : bound)
			changed |= radio.expirePulse(level, now);
		for (Radio radio : bound)
			changed |= radio.updateInput(level);
		return changed;
	}

	boolean resetOutputs() {
		boolean changed = false;
		for (Radio radio : bound)
			changed |= radio.setOutput(0, 0);
		flushOutputs();
		return changed;
	}

	void flushOutputs() {
		if (computer.getLevel() instanceof ServerLevel level) {
			boolean receiving = false;
			boolean transmitting = false;
			for (Radio radio : bound) {
				radio.publish(level);
				receiving |= radio.externalInput;
				transmitting |= radio.publishedPower > 0;
			}
			computer.updateWirelessLights(receiving, transmitting);
		}
	}

	void disconnect() {
		if (computer.getLevel() instanceof ServerLevel level) {
			for (Radio radio : bound)
				radio.disconnect(level);
		}
	}

	boolean matches(int slot, FrequencyPair frequency) {
		return isBound(slot) && frequency.equals(channelRadios[slot].frequency);
	}

	boolean isBound(int slot) {
		return channelRadios[slot] != null;
	}

	List<ComputerRuntime.ChannelState> snapshot() {
		List<ComputerRuntime.ChannelState> states = new ArrayList<>(channelRadios.length);
		for (Radio radio : channelRadios)
			states.add(radio == null ? EMPTY : radio.state());
		return states;
	}

	ListTag save() {
		ListTag list = new ListTag();
		for (int slot = 0; slot < channelRadios.length; slot++) {
			if (!isBound(slot))
				continue;
			while (list.size() < slot)
				list.add(new CompoundTag());
			list.add(channelRadios[slot].save());
		}
		return list;
	}

	void load(ListTag list, IntPredicate hasName) {
		disconnect();
		bound.clear();
		Arrays.fill(channelRadios, null);
		for (int slot = 0; slot < Math.min(channelRadios.length, list.size()); slot++) {
			if (!hasName.test(slot))
				continue;
			CompoundTag tag = list.getCompound(slot);
			if (tune(slot, new FrequencyPair(tag.getString("First"), tag.getString("Second")))) {
				Radio radio = channelRadios[slot];
				int power = Math.clamp(tag.getInt("Power"), 0, 15);
				long pulseUntil = tag.getLong("PulseUntil");
				if (power > 0 && (pulseUntil == 0 || pulseUntil > computer.currentGameTick())) {
					radio.setOutput(power, pulseUntil);
					radio.holdUntil = pulseUntil;
				}
			}
		}
	}

	@Nullable
	private static Couple<Frequency> networkKey(FrequencyPair pair) {
		if (pair.isEmpty() || pair.first().length() > ComputerRuntime.MAX_VALUE_LENGTH
			|| pair.second().length() > ComputerRuntime.MAX_VALUE_LENGTH)
			return null;
		Frequency left = frequency(pair.first());
		Frequency right = frequency(pair.second());
		return left == null || right == null ? null : Couple.create(left, right);
	}

	@Nullable
	private static Frequency frequency(String text) {
		if (text.isEmpty())
			return Frequency.EMPTY;
		ItemStack stack = ComputerItemReference.read(text, true);
		return stack.isEmpty() ? null : Frequency.of(stack);
	}

	private final class Radio implements IRedstoneLinkable {
		private FrequencyPair frequency;
		@Nullable
		private Couple<Frequency> key;
		@Nullable
		private Couple<Frequency> publishedKey;
		private int input;
		private boolean externalInput;
		private int output;
		private int publishedPower;
		private long pulseUntil;
		private long holdUntil;

		ComputerRuntime.ChannelState state() {
			return new ComputerRuntime.ChannelState(frequency.first(), frequency.second(), input, output);
		}

		CompoundTag save() {
			CompoundTag tag = new CompoundTag();
			tag.putString("First", frequency.first());
			tag.putString("Second", frequency.second());
			tag.putInt("Power", output);
			if (pulseUntil != 0)
				tag.putLong("PulseUntil", pulseUntil);
			return tag;
		}

		boolean expirePulse(ServerLevel level, long now) {
			if (pulseUntil == 0 || now < pulseUntil)
				return false;
			setOutput(0, 0);
			publish(level);
			return true;
		}

		boolean updateInput(ServerLevel level) {
			int next = sample(level);
			if (next == input)
				return false;
			input = next;
			return true;
		}

		boolean setOutput(int power, long until) {
			if (power == 0)
				holdUntil = 0;
			if (output == power && pulseUntil == until)
				return false;
			output = power;
			pulseUntil = until;
			return true;
		}

		int sample(@Nullable Level level) {
			externalInput = false;
			if (key == null || !(level instanceof ServerLevel))
				return 0;
			Set<IRedstoneLinkable> network = Create.REDSTONE_LINK_NETWORK_HANDLER.networksIn(level).get(key);
			if (network == null)
				return 0;
			int max = 0;
			for (IRedstoneLinkable source : network) {
				if (!RedstoneLinkNetworkHandler.withinRange(this, source) || !source.isAlive())
					continue;
				int power = source.getTransmittedStrength();
				// Programs can read their own transmissions. Only other transmitters light the input tube.
				if (power > 0 && !(source instanceof Radio && source.getLocation().equals(getLocation())))
					externalInput = true;
				max = Math.max(max, power);
				if (max >= 15 && externalInput)
					return 15;
			}
			return max;
		}

		void publish(ServerLevel level) {
			if (publishedKey != null && (!Objects.equals(publishedKey, key) || output == 0))
				disconnect(level);
			if (key == null || output == 0)
				return;
			if (publishedKey == null) {
				publishedKey = key;
				publishedPower = output;
				Create.REDSTONE_LINK_NETWORK_HANDLER.addToNetwork(level, this);
			} else if (publishedPower != output) {
				publishedPower = output;
				Create.REDSTONE_LINK_NETWORK_HANDLER.updateNetworkOf(level, this);
			}
		}

		void disconnect(ServerLevel level) {
			if (publishedKey != null) {
				Create.REDSTONE_LINK_NETWORK_HANDLER.removeFromNetwork(level, this);
				publishedKey = null;
				publishedPower = 0;
			}
		}

		@Override public int getTransmittedStrength() { return publishedPower; }
		@Override public void setReceivedStrength(int power) {}
		@Override public boolean isListening() { return false; }
		@Override public boolean isAlive() { return !computer.isRemoved() && computer.hasLevel(); }
		@Override public Couple<Frequency> getNetworkKey() { return Objects.requireNonNull(publishedKey); }
		@Override public BlockPos getLocation() { return computer.getBlockPos(); }
	}
}
