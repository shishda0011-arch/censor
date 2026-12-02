package com.headpixelate.render;

import com.headpixelate.config.PixelateConfig;
import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.renderer.texture.DynamicTexture;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.stream.Stream;

/**
 * Свои картинки для замазки.
 * Кладите файлы в config/headpixelate/images/ (до {@link #MAX_IMAGES} штук).
 *
 * Поддерживаемые форматы: PNG, JPG/JPEG, GIF (только первый кадр), BMP — их читает та же
 * библиотека (stb_image), что использует ванильная игра для текстур, поэтому дополнительных
 * зависимостей не нужно.
 * WEBP не поддержан: у stb_image нет декодера WebP, а тащить в мод отдельную нативную
 * библиотеку ради одного формата — тяжело и ненадёжно на разных ОС. Конвертируйте webp в png.
 *
 * Все картинки сжимаются в одну текстуру-атлас, из которой шейдер выбирает нужную клетку.
 * Размер клетки атласа подбирается автоматически в зависимости от количества картинок, чтобы
 * сама текстура не раздувалась до нереальных размеров при сотнях файлов (при 1024 картинках
 * это сетка 32x32 по 128x128 — суммарно 4096x4096, укладывается в лимиты почти любой GPU).
 *
 * Сборка атласа (чтение файлов с диска и сжатие) идёт в фоновом потоке, чтобы не подвешивать
 * игру при большом количестве картинок — на экран новый атлас подставляется, когда готов,
 * загрузка в видеопамять (единственное, что обязано быть в потоке рендера) занимает миллисекунды.
 */
public final class CustomImages {
	private static final Logger LOGGER = LoggerFactory.getLogger("headpixelate");

	public static final int MAX_IMAGES = 1024;
	private static final Set<String> EXTENSIONS = Set.of("png", "jpg", "jpeg", "gif", "bmp");
	private static final ExecutorService EXECUTOR = Executors.newSingleThreadExecutor(r -> {
		Thread t = new Thread(r, "headpixelate-image-loader");
		t.setDaemon(true);
		return t;
	});

	private static List<String> names = List.of();
	private static boolean dirty = true;
	private static volatile boolean building = false;

	private static DynamicTexture atlas;
	private static int loadedCount;
	private static int cellSize = 256;
	private static int columns = 1;

	// заполняется фоновым потоком, забирается потоком рендера
	private static volatile NativeImage pendingImage;
	private static volatile int pendingCount;
	private static volatile int pendingCell;
	private static volatile int pendingColumns;

	private CustomImages() {
	}

	public static Path dir() {
		return PixelateConfig.modDir().resolve("images");
	}

	/** Размер клетки атласа в пикселях, подобранный под текущее число картинок. */
	private static int cellFor(int count) {
		if (count <= 64) return 256;
		if (count <= 256) return 192;
		if (count <= 576) return 144;
		return 128; // до MAX_IMAGES=1024, сетка максимум 32x32 -> атлас 4096x4096
	}

	/**
	 * Список имён файлов, отсортированный и стабильный между вызовами, пока содержимое папки
	 * не меняется. Именно этот список — единственный источник правды: и меню настроек, и сборка
	 * атласа используют его, поэтому индекс картинки никогда не "уезжает".
	 */
	public static List<String> scan() {
		List<String> found = new ArrayList<>();
		try {
			Files.createDirectories(dir());
			try (Stream<Path> stream = Files.list(dir())) {
				stream.filter(Files::isRegularFile)
						.map(p -> p.getFileName().toString())
						.filter(CustomImages::hasSupportedExtension)
						.sorted(Comparator.comparing(n -> n.toLowerCase(Locale.ROOT)))
						.limit(MAX_IMAGES)
						.forEach(found::add);
			}
		} catch (Exception e) {
			LOGGER.warn("[CENSOR] не удалось прочитать папку с картинками", e);
		}
		if (!found.equals(names)) {
			names = found;
			dirty = true;
		}
		return names;
	}

	private static boolean hasSupportedExtension(String fileName) {
		int dot = fileName.lastIndexOf('.');
		if (dot < 0) {
			return false;
		}
		return EXTENSIONS.contains(fileName.substring(dot + 1).toLowerCase(Locale.ROOT));
	}

	/** Текущий список имён без повторного сканирования диска. */
	public static List<String> names() {
		return names;
	}

	/** Пометить, что список и атлас нужно пересобрать (например, после нажатия "Перечитать"). */
	public static void markDirty() {
		dirty = true;
	}

	/** Индекс картинки по точному имени файла, -1 если не найдена (или пусто = "случайная"). */
	public static int indexOf(String name) {
		if (name == null || name.isEmpty()) {
			return -1;
		}
		return names.indexOf(name);
	}

	/**
	 * Вызывать только из потока рендера, каждый кадр. Дёшево, если пересборка не нужна.
	 * Возвращает число картинок в текущем (уже готовом) атласе; во время фоновой пересборки
	 * продолжает отдавать старый атлас, пока новый не будет готов.
	 */
	public static int prepare() {
		scan();
		if (dirty && !building) {
			dirty = false;
			building = true;
			List<String> snapshot = List.copyOf(names);
			EXECUTOR.submit(() -> buildAsync(snapshot));
		}
		if (pendingImage != null) {
			swapIn();
		}
		return atlas == null ? 0 : loadedCount;
	}

	public static DynamicTexture texture() {
		return atlas;
	}

	public static int columns() {
		return columns;
	}

	public static int cellSize() {
		return cellSize;
	}

	/** Фоновый поток: только CPU-работа с байтами картинок, без обращений к GL. */
	private static void buildAsync(List<String> list) {
		try {
			if (list.isEmpty()) {
				pendingImage = null;
				pendingCount = 0;
				return;
			}
			int count = list.size();
			int cell = cellFor(count);
			int cols = Math.max(1, (int) Math.ceil(Math.sqrt(count)));
			int rows = (count + cols - 1) / cols;

			NativeImage atlasImage = new NativeImage(NativeImage.Format.RGBA, cols * cell, rows * cell, true);
			atlasImage.fillRect(0, 0, cols * cell, rows * cell, 0);

			int ok = 0;
			for (int i = 0; i < count; i++) {
				Path file = dir().resolve(list.get(i));
				try (InputStream in = Files.newInputStream(file)) {
					NativeImage src = NativeImage.read(in);
					try {
						drawScaled(src, atlasImage, (i % cols) * cell, (i / cols) * cell, cell);
						ok++;
					} finally {
						src.close();
					}
				} catch (Exception e) {
					LOGGER.warn("[CENSOR] не удалось загрузить картинку {} (формат не поддержан или файл повреждён)",
							list.get(i), e);
				}
			}

			LOGGER.info("[CENSOR] собран атлас: {} из {} картинок, клетка {}x{}, сетка {}x{}",
					ok, count, cell, cell, cols, rows);

			pendingCount = count;
			pendingCell = cell;
			pendingColumns = cols;
			pendingImage = atlasImage; // публикуем последним — сигнал потоку рендера, что можно забирать
		} catch (Throwable t) {
			LOGGER.error("[CENSOR] не удалось собрать атлас картинок", t);
			pendingImage = null;
		} finally {
			building = false;
		}
	}

	/** Только в потоке рендера: загрузка готовой картинки в видеопамять. */
	private static void swapIn() {
		NativeImage img = pendingImage;
		pendingImage = null;
		if (img == null) {
			return;
		}
		if (atlas != null) {
			atlas.close();
			atlas = null;
		}
		atlas = new DynamicTexture(() -> "censor_images", img);
		loadedCount = pendingCount;
		cellSize = pendingCell;
		columns = Math.max(1, Math.min(loadedCount, pendingColumns));
	}

	/** Сжимает/растягивает src в квадрат cell x cell внутри dst (усреднение по площади, с учётом прозрачности). */
	private static void drawScaled(NativeImage src, NativeImage dst, int ox, int oy, int cell) {
		int sw = src.getWidth();
		int sh = src.getHeight();
		if (sw <= 0 || sh <= 0) {
			return;
		}
		for (int dy = 0; dy < cell; dy++) {
			int y0 = (int) ((long) dy * sh / cell);
			int y1 = Math.max(y0 + 1, (int) (((long) (dy + 1) * sh + cell - 1) / cell));
			y1 = Math.min(y1, sh);
			for (int dx = 0; dx < cell; dx++) {
				int x0 = (int) ((long) dx * sw / cell);
				int x1 = Math.max(x0 + 1, (int) (((long) (dx + 1) * sw + cell - 1) / cell));
				x1 = Math.min(x1, sw);

				long sumA = 0;
				long sumR = 0;
				long sumG = 0;
				long sumB = 0;
				int n = 0;
				for (int sy = y0; sy < y1; sy++) {
					for (int sx = x0; sx < x1; sx++) {
						int c = src.getPixel(sx, sy);
						int a = c >>> 24;
						sumA += a;
						sumR += (long) ((c >> 16) & 0xFF) * a;
						sumG += (long) ((c >> 8) & 0xFF) * a;
						sumB += (long) (c & 0xFF) * a;
						n++;
					}
				}
				int out = 0;
				if (n > 0 && sumA > 0) {
					int a = (int) (sumA / n);
					int r = (int) (sumR / sumA);
					int g = (int) (sumG / sumA);
					int b = (int) (sumB / sumA);
					out = (a << 24) | (r << 16) | (g << 8) | b;
				}
				dst.setPixel(ox + dx, oy + dy, out);
			}
		}
	}
}
