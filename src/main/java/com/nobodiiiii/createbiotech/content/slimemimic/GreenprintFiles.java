package com.nobodiiiii.createbiotech.content.slimemimic;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.util.Comparator;
import java.util.Locale;

import org.jetbrains.annotations.Nullable;

import com.simibubi.create.AllDataComponents;
import com.simibubi.create.foundation.utility.CreatePaths;
import com.simibubi.create.foundation.utility.FilesHelper;
import com.simibubi.create.infrastructure.config.AllConfigs;

import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtAccounter;
import net.minecraft.nbt.NbtIo;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** Local designs and per-player server copies are separate, including in single player. */
final class GreenprintFiles {
	static final Path LOCAL = CreatePaths.GAME_DIR.resolve("greenprints");
	private static final Path UPLOADED = LOCAL.resolve("uploaded");
	static final int MAX_NAME = 255;
	// Leave room in the clientbound message for the translated name and packet headers.
	static final int MAX_TRANSFER = 1024 * 1024 - 8192;
	private static final int MAX_ENTITY_BYTES = 2 * 1024 * 1024;

	private GreenprintFiles() {}

	static boolean validFilename(@Nullable String name) {
		return validSegment(name) && name.endsWith(".nbt");
	}

	private static boolean validSegment(@Nullable String name) {
		return name != null && !name.isBlank() && name.length() <= MAX_NAME && !name.equals(".") && !name.equals("..")
			&& name.chars().noneMatch(c -> c < 32 || "/\\:*?\"<>|".indexOf(c) >= 0);
	}

	static String saveLocal(String name, byte[] data) throws IOException {
		Files.createDirectories(LOCAL);
		String file = availableFilename(name);
		if (!validFilename(file))
			throw new IOException("Invalid greenprint filename");
		Files.write(LOCAL.resolve(file), data, StandardOpenOption.CREATE_NEW);
		return file;
	}

	private static String availableFilename(String name) {
		// Create's slug uses ASCII-only \w, which collapses a whole Chinese name into one underscore.
		if (name.chars().allMatch(c -> c < 128))
			return FilesHelper.findFirstValidFilename(name, LOCAL, "nbt");
		String base = name.toLowerCase(Locale.ROOT).replaceAll("[^\\p{L}\\p{M}\\p{N}_]+", "_");
		String candidate = base + ".nbt";
		for (int i = 1; Files.exists(LOCAL.resolve(candidate), LinkOption.NOFOLLOW_LINKS); i++)
			candidate = base + "_" + i + ".nbt";
		return candidate;
	}

	static int uploadLimit() {
		return (int) Math.min(MAX_TRANSFER, AllConfigs.server().schematics.maxTotalSchematicSize.get() * 1000L);
	}

	private static Path playerDir(String owner) throws IOException {
		if (!validSegment(owner))
			throw new IOException("Invalid greenprint owner");
		Path dir = UPLOADED.resolve(owner);
		if (Files.isSymbolicLink(UPLOADED) || Files.isSymbolicLink(dir))
			throw new IOException("Invalid upload directory");
		return dir;
	}

	static ItemStack store(ServerPlayer player, String file, byte[] data) throws IOException {
		if (!validFilename(file) || data.length == 0 || data.length > MAX_TRANSFER)
			throw new IOException("Invalid greenprint upload");
		String owner = player.getGameProfile().getName();
		Path dir = playerDir(owner);
		Files.createDirectories(dir);
		Path target = dir.resolve(file);
		Path temp = Files.createTempFile(dir, "greenprint-", ".tmp");
		try {
			Files.write(temp, data);
			Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
		} finally {
			Files.deleteIfExists(temp);
		}
		int limit = AllConfigs.server().schematics.maxSchematics.get();
		try (var stream = Files.list(dir)) {
			var older = stream.filter(path -> !path.equals(target) && validFilename(path.getFileName().toString()))
				.filter(path -> Files.isRegularFile(path, LinkOption.NOFOLLOW_LINKS))
				.sorted(Comparator.comparingLong(path -> path.toFile().lastModified())).toList();
			for (int i = 0; i <= older.size() - limit; i++)
				Files.deleteIfExists(older.get(i));
		}
		return GreenprintItem.create(owner, file);
	}

	static byte[] read(Path file) throws IOException {
		if (!Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS))
			throw new IOException("Missing greenprint");
		try (var stream = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
			byte[] bytes = stream.readNBytes(MAX_TRANSFER + 1);
			if (bytes.length == 0 || bytes.length > MAX_TRANSFER)
				throw new IOException("Invalid greenprint size");
			return bytes;
		}
	}

	static byte[] readUploaded(ItemStack stack) throws IOException {
		String file = stack.get(AllDataComponents.SCHEMATIC_FILE);
		if (!GreenprintItem.isBound(stack) || !validFilename(file))
			throw new IOException("Missing greenprint reference");
		return read(playerDir(stack.get(AllDataComponents.SCHEMATIC_OWNER)).resolve(file));
	}

	static CompoundTag decode(byte[] bytes) throws IOException {
		return NbtIo.readCompressed(new ByteArrayInputStream(bytes), NbtAccounter.create(MAX_ENTITY_BYTES));
	}

	static byte[] encode(CompoundTag tag) throws IOException {
		if (tag.sizeInBytes() > MAX_ENTITY_BYTES)
			throw new IOException("Greenprint entity too large");
		ByteArrayOutputStream output = new ByteArrayOutputStream();
		NbtIo.writeCompressed(tag, output);
		if (output.size() > MAX_TRANSFER)
			throw new IOException("Greenprint transfer too large");
		return output.toByteArray();
	}
}
