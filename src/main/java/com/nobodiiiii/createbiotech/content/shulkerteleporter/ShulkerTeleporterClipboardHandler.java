package com.nobodiiiii.createbiotech.content.shulkerteleporter;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

import javax.annotation.Nullable;

import com.nobodiiiii.createbiotech.CreateBiotech;
import com.simibubi.create.AllBlocks;
import com.simibubi.create.AllDataComponents;
import com.simibubi.create.content.equipment.clipboard.ClipboardContent;
import com.simibubi.create.content.equipment.clipboard.ClipboardEntry;
import com.simibubi.create.content.equipment.clipboard.ClipboardOverrides.ClipboardType;
import com.simibubi.create.foundation.utility.CreateLang;

import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.LeftClickBlock;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent.RightClickBlock;

/** Copies station addresses to the clipboard and routes pastes from structural segments. */
@EventBusSubscriber(modid = CreateBiotech.MOD_ID)
public final class ShulkerTeleporterClipboardHandler {

	private static final String ENTRY_KEY_PREFIX = "create_biotech.shulker_teleporter.clipboard.";
	private static final int ENTRIES_PER_PAGE = 5;
	private static final int MAX_CLIPBOARD_PAGES = 51;

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void copyFromTeleporter(RightClickBlock event) {
		Player player = event.getEntity();
		ItemStack clipboard = event.getItemStack();
		ShulkerTeleporterBlockEntity teleporter = getClipboardTarget(player, clipboard, event.getPos());
		if (teleporter == null)
			return;
		event.setCanceled(true);
		event.setCancellationResult(InteractionResult.SUCCESS);

		if (event.getLevel().isClientSide())
			return;
		List<ClipboardEntry> addresses = new ArrayList<>();
		String ownAddress = teleporter.getOwnAddress();
		if (!ownAddress.isBlank())
			addresses.add(addressEntry(ownAddress));
		for (String address : teleporter.getCandidateAddresses())
			addresses.add(addressEntry(address));
		if (addresses.isEmpty()) {
			player.displayClientMessage(
				Component.translatable("create_biotech.shulker_teleporter.no_addresses"), true);
			return;
		}
		ClipboardContent content = clipboard.getOrDefault(AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
		List<List<ClipboardEntry>> pages = ClipboardEntry.readAll(content);
		for (List<ClipboardEntry> page : pages)
			page.removeIf(entry -> entry.text.getContents() instanceof TranslatableContents translation
				&& translation.getKey().startsWith(ENTRY_KEY_PREFIX));
		pages.removeIf(List::isEmpty);
		if (addresses.size() > (MAX_CLIPBOARD_PAGES - pages.size()) * ENTRIES_PER_PAGE) {
			player.displayClientMessage(Component.translatable(ENTRY_KEY_PREFIX + "full"), true);
			return;
		}

		int pageIndex = 0;
		for (int start = 0; start < addresses.size(); start += ENTRIES_PER_PAGE) {
			int end = Math.min(start + ENTRIES_PER_PAGE, addresses.size());
			pages.add(pageIndex++, List.copyOf(addresses.subList(start, end)));
		}
		clipboard.set(AllDataComponents.CLIPBOARD_CONTENT,
			content.setType(ClipboardType.WRITTEN).setPages(pages).setPreviouslyOpenedPage(0));
		showResult(player, teleporter, "clipboard.copied_from");
	}

	private static ClipboardEntry addressEntry(String address) {
		return new ClipboardEntry(false, Component.translatableWithFallback(ENTRY_KEY_PREFIX + "address", "%s", address));
	}

	@SubscribeEvent(priority = EventPriority.LOWEST)
	public static void pasteToTeleporter(LeftClickBlock event) {
		Player player = event.getEntity();
		ItemStack clipboard = event.getItemStack();
		ShulkerTeleporterBlockEntity teleporter = getClipboardTarget(player, clipboard, event.getPos());
		if (teleporter == null)
			return;

		Level level = event.getLevel();
		Stream<String> addresses = clipboardAddresses(clipboard);
		if (level.isClientSide() || event.getAction() != LeftClickBlock.Action.START) {
			if (addresses.findFirst().isPresent())
				event.setCanceled(true);
			return;
		}
		List<String> importedAddresses = addresses.toList();
		if (importedAddresses.isEmpty())
			return;
		event.setCanceled(true);
		if (level.mayInteract(player, teleporter.getBlockPos())) {
			teleporter.mergeCandidateAddresses(importedAddresses);
			showResult(player, teleporter, "clipboard.pasted_to");
		}
	}

	static Stream<String> clipboardAddresses(ItemStack clipboard) {
		ClipboardContent content = clipboard.getOrDefault(AllDataComponents.CLIPBOARD_CONTENT, ClipboardContent.EMPTY);
		return content.pages().stream()
			.flatMap(List::stream)
			.filter(entry -> entry.icon.isEmpty())
			.map(ShulkerTeleporterClipboardHandler::entryAddress)
			.filter(address -> !address.isBlank());
	}

	private static String entryAddress(ClipboardEntry entry) {
		if (entry.text.getContents() instanceof TranslatableContents translation) {
			return switch (translation.getKey()) {
				case ENTRY_KEY_PREFIX + "target_address" -> "";
				case ENTRY_KEY_PREFIX + "own_address", ENTRY_KEY_PREFIX + "candidate_address" ->
					readLegacyAddress(translation);
				default -> entry.text.getString();
			};
		}
		return entry.text.getString();
	}

	private static String readLegacyAddress(TranslatableContents translation) {
		Object[] args = translation.getArgs();
		if (args.length == 1) {
			if (args[0] instanceof String address)
				return address;
			if (args[0] instanceof Component text && text.getContents() instanceof PlainTextContents)
				return text.getString();
		}
		return "";
	}

	@Nullable
	static ShulkerTeleporterBlockEntity getClipboardTarget(Player player, ItemStack clipboard, BlockPos pos) {
		if (!AllBlocks.CLIPBOARD.isIn(clipboard) || player.isSpectator() || player.isShiftKeyDown())
			return null;
		Level level = player.level();
		if (!level.isLoaded(pos))
			return null;
		BlockState state = level.getBlockState(pos);
		if (!(state.getBlock() instanceof ShulkerTeleporterBlock))
			return null;
		BlockPos top = ShulkerTeleporterBlock.getTopPos(pos, state);
		if (level.getBlockEntity(top) instanceof ShulkerTeleporterBlockEntity teleporter && teleporter.canPlayerUse(player))
			return teleporter;
		return null;
	}

	private static void showResult(Player player, ShulkerTeleporterBlockEntity teleporter, String key) {
		player.displayClientMessage(CreateLang.translate(key,
			teleporter.getDisplayName().copy().withStyle(ChatFormatting.WHITE))
			.style(ChatFormatting.GREEN)
			.component(), true);
	}

	private ShulkerTeleporterClipboardHandler() {}
}
