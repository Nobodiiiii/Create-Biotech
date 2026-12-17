package com.nobodiiiii.createbiotech.content.biocomputing;

import java.io.BufferedInputStream;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.util.zip.GZIPInputStream;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.nobodiiiii.createbiotech.content.biocomputing.ComputerProgramPacket.Action;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;

import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.Tag;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

/** Create's built-in clipboard handler only visits SmartBlockEntities at the clicked position. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class ComputerClipboardHandler {
	private static final String PROGRAM = CreateBiotech.MOD_ID + ":computer_program";
	// A full workspace can exceed the clipboard component's 2 MiB NBT budget before compression.
	private static final int MAX_COMPRESSED_BYTES = 512 * 1024;
	private static final int MAX_NBT_BYTES = 16 * 1024 * 1024;

	private ComputerClipboardHandler() {}

	@Nullable
	public static ComputerBlockEntity target(Player player, ItemStack held, BlockPos pos) {
		if (!AllBlocks.CLIPBOARD.isIn(held) || player.isSpectator() || player.isShiftKeyDown())
			return null;
		Level level = player.level();
		// LeftClickBlock fires before the server's normal reach check.
		if (!level.isLoaded(pos) || !player.canInteractWithBlock(pos, 1))
			return null;
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ComputerBlock block))
			return null;
		return ComputerNetwork.at(level, block.getMultiBlockAnchor(pos, state));
	}

	private static boolean canAccess(Player player, ComputerBlockEntity computer) {
		if (!player.level().mayInteract(player, computer.getBlockPos().above()))
			return false;
		if (computer.mayEdit(player))
			return true;
		computer.showInteractionMessage(player, "stock_protected");
		return false;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void copy(RightClickBlock event) {
		if (event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE)
			return;
		Player player = event.getEntity();
		ItemStack clipboard = event.getItemStack();
		ComputerBlockEntity computer = target(player, clipboard, event.getPos());
		if (computer == null)
			return;
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);
		if (event.getLevel().isClientSide() || !canAccess(player, computer))
			return;
		ComputerProgram program = computer.program();
		if (!program.hasCommands() && program.detachedStacks().isEmpty() && program.detachedValues().isEmpty()) {
			computer.showInteractionMessage(player, "no_program");
			return;
		}

		byte[] data = encode(program);
		if (data == null) {
			computer.showInteractionMessage(player, "clipboard.too_large");
			return;
		}
		CompoundTag values = new CompoundTag();
		values.putByteArray(PROGRAM, data);
		ClipboardContent content = clipboard.getOrDefault(AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
		clipboard.set(AllDataComponents.CLIPBOARD_CONTENT, content.setType(ClipboardType.WRITTEN).setCopiedValues(values));
		computer.showInteractionMessage(player, "clipboard.copied");
	}

	public static boolean hasProgram(ItemStack clipboard) {
		return programData(clipboard) != null;
	}

	@Nullable
	private static byte[] programData(ItemStack clipboard) {
		ClipboardContent content = clipboard.getOrDefault(AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
		CompoundTag values = content.copiedValues().orElse(null);
		return values != null && values.contains(PROGRAM, Tag.TAG_BYTE_ARRAY) ? values.getByteArray(PROGRAM) : null;
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void paste(LeftClickBlock event) {
		if (event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE)
			return;
		Player player = event.getEntity();
		ItemStack clipboard = event.getItemStack();
		ComputerBlockEntity computer = target(player, clipboard, event.getPos());
		if (computer == null)
			return;
		byte[] data = programData(clipboard);
		if (data == null)
			return;
		event.setCanceled(true);
		if (event.getLevel().isClientSide() || event.getAction() != LeftClickBlock.Action.START || !canAccess(player, computer))
			return;

		ComputerProgram program = decode(data);
		if (program.equals(ComputerProgram.EMPTY)) {
			computer.showInteractionMessage(player, "clipboard.invalid");
			return;
		}
		ComputerNetwork network = computer.network();
		String message = switch (network.submit(computer, player, program, Action.SAVE)) {
			case ACCEPTED -> network.computerCount() > 1 ? "clipboard.pasted_group" : "clipboard.pasted";
			case BLOCK_LIMIT -> "scratch.block_limit";
			case LIBRARY_LOCKED -> "scratch.status.library_locked";
			case STOCK_LINK_REQUIRED -> "scratch.stock_link_required";
			default -> "scratch.edit_rejected";
		};
		computer.showInteractionMessage(player, message);
	}

	@Nullable
	private static byte[] encode(ComputerProgram program) {
		CompoundTag tag = ComputerProgramNbt.write(program);
		if (tag.sizeInBytes() > MAX_NBT_BYTES)
			return null;
		try {
			ByteArrayOutputStream output = new ByteArrayOutputStream();
			NbtIo.writeCompressed(tag, output);
			return output.size() <= MAX_COMPRESSED_BYTES ? output.toByteArray() : null;
		} catch (IOException ignored) {
			return null;
		}
	}

	private static ComputerProgram decode(byte[] data) {
		if (data.length == 0 || data.length > MAX_COMPRESSED_BYTES)
			return ComputerProgram.EMPTY;
		try (var gzip = new GZIPInputStream(new ByteArrayInputStream(data));
			var input = new DataInputStream(new BufferedInputStream(gzip))) {
			CompoundTag tag = NbtIo.read(input, new NbtAccounter(MAX_NBT_BYTES, 512));
			// Read through the gzip trailer to verify the checksum before replacing anyone's program.
			return input.read() == -1 ? ComputerProgramNbt.read(tag) : ComputerProgram.EMPTY;
		} catch (IOException | RuntimeException invalid) {
			return ComputerProgram.EMPTY;
		}
	}
}
