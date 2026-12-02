package com.headpixelate.gui;

import com.headpixelate.config.MobHeads;
import com.headpixelate.config.MobLists;
import com.headpixelate.config.PixelateConfig;
import com.headpixelate.render.CustomImages;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.network.chat.Component;

import java.util.function.IntConsumer;

public class PixelateSettingsScreen extends Screen {
	private static final int DEFAULT_WIDTH = 100;
	private static final int DEFAULT_HEIGHT = 100;
	private static final int DEFAULT_SCALE = 130;
	private static final int DEFAULT_CELLS = 6;
	private static final int DEFAULT_COLOR = 0; // чёрный
	private static final int DEFAULT_DISTANCE = 64;

	private final Screen parent;

	private int swatchX;
	private int swatchY;
	private int swatchW;
	private int swatchH;

	public PixelateSettingsScreen(Screen parent) {
		super(Component.literal("[CENSOR] — настройки"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		PixelateConfig c = PixelateConfig.get();

		int colW = 174;
		int gap = 8;
		int left = this.width / 2 - colW - gap / 2;
		int right = this.width / 2 + gap / 2;
		int y = 28;
		int step = 23;

		// --- Левая колонка: ширина, высота, масштаб, клетки мозаики ---
		addSlider(left, y, colW, "Ширина", "%", 25, 400, 5, c.widthPercent, DEFAULT_WIDTH, v -> c.widthPercent = v);
		// --- Правая колонка: предпросмотр цвета ---
		this.swatchX = right;
		this.swatchY = y;
		this.swatchW = colW;
		this.swatchH = 20;
		y += step;

		addSlider(left, y, colW, "Высота", "%", 25, 400, 5, c.heightPercent, DEFAULT_HEIGHT, v -> c.heightPercent = v);
		addSlider(right, y, colW, "Красный", "", 0, 255, 1, c.colorR, DEFAULT_COLOR, v -> c.colorR = v);
		y += step;

		addSlider(left, y, colW, "Масштаб", "%", 50, 300, 5, c.scalePercent, DEFAULT_SCALE, v -> c.scalePercent = v);
		addSlider(right, y, colW, "Зелёный", "", 0, 255, 1, c.colorG, DEFAULT_COLOR, v -> c.colorG = v);
		y += step;

		addSlider(left, y, colW, "Клеток", "", 2, 16, 1, c.cells, DEFAULT_CELLS, v -> c.cells = v);
		addSlider(right, y, colW, "Синий", "", 0, 255, 1, c.colorB, DEFAULT_COLOR, v -> c.colorB = v);
		y += step + 5;

		// --- Остальное ---
		this.addRenderableWidget(Button.builder(onOff("Цензура", c.enabled), b -> {
			c.enabled = !c.enabled;
			b.setMessage(onOff("Цензура", c.enabled));
		}).bounds(left, y, colW, 20).build());

		this.addRenderableWidget(Button.builder(styleText(c), b -> {
			c.style = switch (c.style) {
				case MOSAIC -> PixelateConfig.Style.SOLID;
				case SOLID -> PixelateConfig.Style.IMAGE;
				case IMAGE -> PixelateConfig.Style.MOSAIC;
			};
			b.setMessage(styleText(c));
		}).bounds(right, y, colW, 20).build());
		y += step;

		this.addRenderableWidget(Button.builder(onOff("Игроки", c.players), b -> {
			c.players = !c.players;
			b.setMessage(onOff("Игроки", c.players));
		}).bounds(left, y, colW, 20).build());

		this.addRenderableWidget(Button.builder(onOff("Мобы", c.mobs), b -> {
			c.mobs = !c.mobs;
			b.setMessage(onOff("Мобы", c.mobs));
		}).bounds(right, y, colW, 20).build());
		y += step;

		this.addRenderableWidget(Button.builder(onOff("Я (3-е лицо)", c.includeSelf), b -> {
			c.includeSelf = !c.includeSelf;
			b.setMessage(onOff("Я (3-е лицо)", c.includeSelf));
		}).bounds(left, y, colW, 20).build());

		this.addRenderableWidget(Button.builder(onOff("Только лицом к камере", c.onlyFront), b -> {
			c.onlyFront = !c.onlyFront;
			b.setMessage(onOff("Только лицом к камере", c.onlyFront));
		}).bounds(right, y, colW, 20).build());
		y += step;

		addSlider(left, y, colW, "Дистанция", " бл.", 8, 256, 4, c.maxDistance, DEFAULT_DISTANCE, v -> c.maxDistance = v);
		this.addRenderableWidget(Button.builder(imageText(c),
				b -> this.minecraft.gui.setScreen(new ImageSelectScreen(this)))
				.bounds(right, y, colW, 20).build());
		y += step;

		this.addRenderableWidget(Button.builder(mobListModeText(), b -> {
			MobLists.cycleMode();
			b.setMessage(mobListModeText());
		}).bounds(left, y, colW, 20).build());

		this.addRenderableWidget(Button.builder(Component.literal("Списки мобов ▸"),
				b -> this.minecraft.gui.setScreen(new MobListChooserScreen(this)))
				.bounds(right, y, colW, 20).build());
		y += step;

		this.addRenderableWidget(Button.builder(projectionText(c), b -> {
			c.projectionMode = c.projectionMode == PixelateConfig.ProjectionMode.EXACT
					? PixelateConfig.ProjectionMode.APPROX
					: PixelateConfig.ProjectionMode.EXACT;
			b.setMessage(projectionText(c));
		}).bounds(left, y, colW, 20).build());

		this.addRenderableWidget(Button.builder(Component.literal("Перечитать файлы"), b -> {
			CustomImages.markDirty();
			MobHeads.load();
			MobLists.load();
			this.clearWidgets();
			this.init();
		}).bounds(right, y, colW, 20).build());
		y += step + 5;

		this.addRenderableWidget(Button.builder(Component.literal("Готово"), b -> this.onClose())
				.bounds(this.width / 2 - colW - gap / 2, y, colW * 2 + gap, 20).build());
	}

	/** Ползунок + кнопка сброса в одной ячейке шириной cellW. */
	private void addSlider(int x, int y, int cellW, String label, String suffix,
						   int min, int max, int step, int current, int defaultValue, IntConsumer setter) {
		int resetW = 40;
		int sliderW = cellW - resetW - 4;
		IntSlider slider = new IntSlider(x, y, sliderW, 20, label, suffix, min, max, step, current, setter);
		this.addRenderableWidget(slider);
		this.addRenderableWidget(Button.builder(Component.literal("Сброс"), b -> slider.setInt(defaultValue))
				.bounds(x + sliderW + 4, y, resetW, 20).build());
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);

		PixelateConfig c = PixelateConfig.get();
		int rgb = 0xFF000000 | (c.colorR & 0xFF) << 16 | (c.colorG & 0xFF) << 8 | (c.colorB & 0xFF);
		g.fill(swatchX, swatchY, swatchX + swatchW, swatchY + swatchH, rgb);
		g.outline(swatchX, swatchY, swatchW, swatchH, 0xFFA0A0A0);
	}

	@Override
	public void onClose() {
		PixelateConfig.save();
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}

	private static Component onOff(String name, boolean value) {
		return Component.literal(name + ": " + (value ? "ВКЛ" : "ВЫКЛ"));
	}

	private static Component styleText(PixelateConfig c) {
		String name = switch (c.style) {
			case MOSAIC -> "Мозаика";
			case SOLID -> "Цвет";
			case IMAGE -> "Картинка";
		};
		return Component.literal("Режим: " + name);
	}

	private static Component imageText(PixelateConfig c) {
		return Component.literal("Картинка: " + (c.imageName.isEmpty() ? "случайная" : c.imageName) + " ▾");
	}

	private static Component mobListModeText() {
		String name = switch (MobLists.mode()) {
			case NONE -> "Выкл";
			case BLACKLIST -> "Чёрный список";
			case WHITELIST -> "Белый список";
		};
		return Component.literal("Режим списка: " + name);
	}

	private static Component projectionText(PixelateConfig c) {
		String name = switch (c.projectionMode) {
			case EXACT -> "Точная";
			case APPROX -> "Для шейдеров";
		};
		return Component.literal("Проекция: " + name);
	}

	/** Целочисленный ползунок с шагом. */
	private static final class IntSlider extends AbstractSliderButton {
		private final String label;
		private final String suffix;
		private final int min;
		private final int max;
		private final int step;
		private final IntConsumer setter;

		IntSlider(int x, int y, int width, int height, String label, String suffix,
				  int min, int max, int step, int current, IntConsumer setter) {
			super(x, y, width, height, Component.empty(), ratio(current, min, max));
			this.label = label;
			this.suffix = suffix;
			this.min = min;
			this.max = max;
			this.step = step;
			this.setter = setter;
			updateMessage();
		}

		private static double ratio(int value, int min, int max) {
			return Math.max(0.0, Math.min(1.0, (value - min) / (double) (max - min)));
		}

		private int intValue() {
			double raw = this.min + this.value * (this.max - this.min);
			int snapped = this.min + (int) Math.round((raw - this.min) / this.step) * this.step;
			return Math.max(this.min, Math.min(this.max, snapped));
		}

		void setInt(int v) {
			this.value = ratio(v, this.min, this.max);
			updateMessage();
			applyValue();
		}

		@Override
		protected void updateMessage() {
			if (this.label == null) {
				return;
			}
			this.setMessage(Component.literal(this.label + ": " + intValue() + this.suffix));
		}

		@Override
		protected void applyValue() {
			if (this.setter != null) {
				this.setter.accept(intValue());
			}
		}
	}
}
