package com.headpixelate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.annotations.SerializedName;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

public final class PixelateConfig {
	private static final Logger LOGGER = LoggerFactory.getLogger("headpixelate");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();

	/** Имя папки конфигов мода. */
	private static final String DIR_NAME = "censor-mod";

	public enum Style {
		/** Настоящая пикселизация того, что нарисовано на экране. */
		MOSAIC,
		/** Сплошной квадрат выбранного цвета (по умолчанию чёрный). "BLACK" из старых конфигов читается как SOLID. */
		@SerializedName(value = "SOLID", alternate = {"BLACK"})
		SOLID,
		/** Своя картинка из папки config/censor-mod/images. */
		IMAGE
	}

	/**
	 * Как считать положение квадрата на экране.
	 *  - EXACT  — по настоящим матрицам мира (по умолчанию, точнее);
	 *  - APPROX — по направлению камеры и полю зрения напрямую (грубее — не учитывает
	 *             покачивание камеры при ходьбе/уроне, но не зависит от того, что происходит
	 *             внутри рендера мира; можно попробовать, если с каким-то шейдерпаком квадрат
	 *             считается неправильно).
	 */
	public enum ProjectionMode {EXACT, APPROX}

	public boolean enabled = true;
	public Style style = Style.MOSAIC;
	public ProjectionMode projectionMode = ProjectionMode.EXACT;
	public boolean players = true;
	public boolean mobs = false;
	/** Закрывать собственную голову в виде от третьего лица. */
	public boolean includeSelf = true;
	/** Закрывать только когда цель повёрнута лицом к камере. */
	public boolean onlyFront = false;
	/** Сколько клеток мозаики помещается на сторону квадрата. */
	public int cells = 6;
	/** Общий масштаб квадрата относительно головы, в процентах. */
	public int scalePercent = 130;
	/** Растяжение по ширине, в процентах от базового размера. */
	public int widthPercent = 100;
	/** Растяжение по высоте, в процентах от базового размера. */
	public int heightPercent = 100;
	/** Максимальная дистанция в блоках. */
	public int maxDistance = 64;
	/** Цвет сплошного квадрата (по умолчанию чёрный). */
	public int colorR = 0;
	public int colorG = 0;
	public int colorB = 0;
	/** Имя файла картинки. Пусто = случайная. */
	public String imageName = "";
	/**
	 * Меняется при каждом нажатии "Случайный" (в списке картинок или по горячей клавише),
	 * чтобы перемешать, какая картинка достанется какой цели.
	 */
	public long imageShuffleSeed = 0L;

	private static PixelateConfig instance = new PixelateConfig();

	private PixelateConfig() {
	}

	public static PixelateConfig get() {
		return instance;
	}

	/** Папка конфигов мода: config/censor-mod/ */
	public static Path modDir() {
		return FabricLoader.getInstance().getConfigDir().resolve(DIR_NAME);
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("headpixelate.json");
	}

	public static void load() {
		Path p = path();
		if (Files.exists(p)) {
			try (Reader reader = Files.newBufferedReader(p)) {
				PixelateConfig loaded = GSON.fromJson(reader, PixelateConfig.class);
				if (loaded != null) {
					instance = loaded;
				}
			} catch (Exception e) {
				LOGGER.warn("Не удалось прочитать конфиг, используются значения по умолчанию", e);
			}
		}
		instance.sanitize();
		save();
	}

	public static void save() {
		try (Writer writer = Files.newBufferedWriter(path())) {
			GSON.toJson(instance, writer);
		} catch (Exception e) {
			LOGGER.warn("Не удалось сохранить конфиг", e);
		}
	}

	private void sanitize() {
		if (style == null) {
			style = Style.MOSAIC;
		}
		if (projectionMode == null) {
			projectionMode = ProjectionMode.EXACT;
		}
		if (imageName == null) {
			imageName = "";
		}
		cells = clamp(cells, 2, 32);
		scalePercent = clamp(scalePercent, 50, 300);
		widthPercent = clamp(widthPercent, 25, 400);
		heightPercent = clamp(heightPercent, 25, 400);
		maxDistance = clamp(maxDistance, 8, 256);
		colorR = clamp(colorR, 0, 255);
		colorG = clamp(colorG, 0, 255);
		colorB = clamp(colorB, 0, 255);
	}

	private static int clamp(int v, int min, int max) {
		return Math.max(min, Math.min(max, v));
	}
}
