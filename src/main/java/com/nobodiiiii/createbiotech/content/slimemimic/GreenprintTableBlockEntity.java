package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.IOException;
import java.util.Map;
import java.util.UUID;

import org.jetbrains.annotations.Nullable;

import com.nobodiiiii.createbiotech.registry.CBBlockEntityTypes;
import com.nobodiiiii.createbiotech.registry.CBConfigs;
import com.simibubi.create.foundation.blockEntity.SyncedBlockEntity;

import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Clearable;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.block.state.BlockState;

public final class GreenprintTableBlockEntity extends SyncedBlockEntity implements Clearable {
	final SimpleContainer inventory = new SimpleContainer(2);
	private String uploading = "";
	private float progress;
	@Nullable private UUID sender;
	private long lastPacket;
	private byte[] bytes = new byte[0];
	private int received;
	private Map<Integer, CustomData> initialDonors = Map.of();

	public GreenprintTableBlockEntity(BlockPos pos, BlockState state) {
		super(CBBlockEntityTypes.GREENPRINT_TABLE.get(), pos, state);
		inventory.addListener(container -> {
			if (level != null && !level.isClientSide)
				setChanged();
		});
	}

	boolean busy() { return !uploading.isEmpty(); }
	String filename() { return uploading; }
	float progress() { return progress; }

	void receive(ServerPlayer player, GreenprintImportPacket packet) {
		if (packet.offset() == 0) {
			if (busy() || !(player.containerMenu instanceof GreenprintTableMenu menu)
				|| menu.containerId != packet.containerId() || menu.table != this || !menu.stillValid(player)
				|| !menu.canWrite() || !player.level().mayInteract(player, worldPosition)
				|| !GreenprintFiles.validFilename(packet.name()) || packet.total() < 1
				|| packet.total() > GreenprintFiles.uploadLimit())
				return;
			uploading = packet.name();
			sender = player.getUUID();
			bytes = new byte[packet.total()];
			initialDonors = GreenprintTableMenu.donorSnapshot(player.getInventory());
			level.scheduleTick(worldPosition, getBlockState().getBlock(), timeout());
		}
		if (!player.getUUID().equals(sender) || !uploading.equals(packet.name()))
			return;
		if (packet.offset() != received || packet.total() != bytes.length || packet.data().length == 0
			|| packet.data().length > GreenprintImportPacket.MAX_CHUNK
			|| packet.data().length > bytes.length - received || !GreenprintTableMenu.accepts(inventory.getItem(0))
			|| !inventory.getItem(1).isEmpty()) {
			cancel();
			return;
		}
		System.arraycopy(packet.data(), 0, bytes, received, packet.data().length);
		received += packet.data().length;
		lastPacket = level.getGameTime();
		progress = (float) received / bytes.length;
		if (received < bytes.length) {
			sendData();
			return;
		}
		try {
			var upload = GreenprintData.readUpload(GreenprintFiles.decode(bytes));
			if (!GreenprintTableMenu.allowsImport(player) || !GreenprintData.recordingAllowed(upload.specimen())) {
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint.recording_disabled"), false);
				return;
			}
			// The menu may have closed or a net may have emptied since the first chunk.
			if (GreenprintTableMenu.consumesDonors(player)
				&& !initialDonors.equals(GreenprintTableMenu.donorSnapshot(player.getInventory()))) {
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint_table.donors_changed"), false);
				return;
			}
			var donors = GreenprintTableMenu.findDonors(player.getInventory(), upload.specimen().donors());
			if (!donors.missing().isEmpty()) {
				player.displayClientMessage(Component.translatable("message.create_biotech.greenprint_table.missing_donors"), false);
				return;
			}
			CompoundTag validated = GreenprintData.fromUpload(upload, player.serverLevel());
			ItemStack result = GreenprintFiles.store(player, uploading, GreenprintFiles.encode(validated));
			GreenprintItem.preserveUses(inventory.getItem(0), result);
			// Only commit the selected creatures and the sheet once the server has a usable file.
			donors.consume(player.getInventory());
			inventory.removeItem(0, 1);
			inventory.setItem(1, result);
		} catch (GreenprintFiles.UploadLimitException e) {
			player.displayClientMessage(e.message, false);
		} catch (IOException | RuntimeException e) {
			player.displayClientMessage(Component.translatable("message.create_biotech.greenprint_table.invalid_file"), false);
		} finally {
			cancel();
		}
	}

	private static int timeout() {
		return CBConfigs.SERVER.greenprint.uploadTimeout.get();
	}

	void checkTimeout() {
		if (!busy())
			return;
		long remaining = timeout() - (level.getGameTime() - lastPacket);
		if (remaining <= 0)
			cancel();
		else
			level.scheduleTick(worldPosition, getBlockState().getBlock(), (int) remaining);
	}

	private void cancel() {
		uploading = "";
		progress = 0;
		sender = null;
		bytes = new byte[0];
		initialDonors = Map.of();
		received = 0;
		sendData();
	}

	@Override
	public void clearContent() {
		inventory.clearContent();
		cancel();
	}

	@Override
	protected void saveAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.saveAdditional(tag, registries);
		tag.put("Input", inventory.getItem(0).saveOptional(registries));
		tag.put("Output", inventory.getItem(1).saveOptional(registries));
	}

	@Override
	protected void loadAdditional(CompoundTag tag, HolderLookup.Provider registries) {
		super.loadAdditional(tag, registries);
		inventory.getItems().set(0, ItemStack.parseOptional(registries, tag.getCompound("Input")));
		inventory.getItems().set(1, ItemStack.parseOptional(registries, tag.getCompound("Output")));
	}

	@Override
	public CompoundTag writeClient(CompoundTag tag, HolderLookup.Provider registries) {
		tag.putString("Uploading", uploading);
		tag.putFloat("Progress", progress);
		return tag;
	}

	@Override
	public void readClient(CompoundTag tag, HolderLookup.Provider registries) {
		uploading = tag.getString("Uploading");
		progress = tag.getFloat("Progress");
	}
}
