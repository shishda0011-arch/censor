package com.headpixelate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * Чёрный и белый список мобов. Правится либо в игре (Настройки → Списки мобов), либо руками в
 * config/headpixelate/mob_lists.json (id мобов без "minecraft:", для мобов из других модов — с
 * namespace, например "mymod:boss").
 *
 * mode:
 *  - NONE      — списки не действуют, замазываются все мобы (если включено "Мобы")
 *  - BLACKLIST — замазываются все мобы, КРОМЕ перечисленных в blacklist
 *  - WHITELIST — замазываются ТОЛЬКО перечисленные в whitelist
 */
public final class MobLists {
	private static final Logger LOGGER = LoggerFactory.getLogger("headpixelate");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	public enum Mode {NONE, BLACKLIST, WHITELIST}

	private static final class Data {
		Mode mode = Mode.NONE;
		Set<String> blacklist = new LinkedHashSet<>();
		Set<String> whitelist = new LinkedHashSet<>();
	}

	private static Data data = new Data();

	private MobLists() {
	}

	private static Path file() {
		return PixelateConfig.modDir().resolve("mob_lists.json");
	}

	public static void load() {
		Path p = file();
		try {
			Files.createDirectories(PixelateConfig.modDir());
			if (Files.exists(p)) {
				try (Reader reader = Files.newBufferedReader(p)) {
					Data loaded = GSON.fromJson(reader, Data.class);
					if (loaded != null) {
						data = loaded;
						if (data.mode == null) data.mode = Mode.NONE;
						if (data.blacklist == null) data.blacklist = new LinkedHashSet<>();
						if (data.whitelist == null) data.whitelist = new LinkedHashSet<>();
					}
				}
			}
		} catch (Exception e) {
			LOGGER.warn("Не удалось прочитать mob_lists.json", e);
		}
		save();
	}

	public static void save() {
		try (Writer writer = Files.newBufferedWriter(file())) {
			GSON.toJson(data, writer);
		} catch (Exception e) {
			LOGGER.warn("Не удалось сохранить mob_lists.json", e);
		}
	}

	public static Mode mode() {
		return data.mode;
	}

	public static void cycleMode() {
		data.mode = switch (data.mode) {
			case NONE -> Mode.BLACKLIST;
			case BLACKLIST -> Mode.WHITELIST;
			case WHITELIST -> Mode.NONE;
		};
		save();
	}

	/** id без "minecraft:" для ванильных мобов, с namespace для остальных. */
	public static String key(EntityType<?> type) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		return "minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString();
	}

	public static boolean isBlacklisted(String key) {
		return data.blacklist.contains(key);
	}

	public static boolean isWhitelisted(String key) {
		return data.whitelist.contains(key);
	}

	public static void setBlacklisted(String key, boolean value) {
		if (value) {
			data.blacklist.add(key);
		} else {
			data.blacklist.remove(key);
		}
		save();
	}

	public static void setWhitelisted(String key, boolean value) {
		if (value) {
			data.whitelist.add(key);
		} else {
			data.whitelist.remove(key);
		}
		save();
	}

	/** true, если этого моба сейчас можно замазывать по правилам списка (без учёта общего тумблера "Мобы"). */
	public static boolean allows(EntityType<?> type) {
		String k = key(type);
		return switch (data.mode) {
			case NONE -> true;
			case BLACKLIST -> !data.blacklist.contains(k);
			case WHITELIST -> data.whitelist.contains(k);
		};
	}
}
