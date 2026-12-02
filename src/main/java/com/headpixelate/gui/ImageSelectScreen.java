package com.headpixelate.gui;

import com.headpixelate.config.PixelateConfig;
import com.headpixelate.render.CustomImages;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

import java.util.List;

/**
 * Список картинок для замазки ("выпадающий список"). Сверху всегда пункт "Случайный" —
 * нажатие на него не просто включает случайный режим, а каждый раз перемешивает, какая
 * картинка кому достанется (даже если случайный режим уже был выбран).
 * Каждый пункт при нажатии устанавливает cfg.imageName РОВНО в то имя файла, что на кнопке —
 * без пересчёта индексов, поэтому выбор не может "залипнуть" на старом значении.
 */
public class ImageSelectScreen extends Screen {
	private static final int PER_PAGE = 16;
	private static final int ROW_H = 18;
	private static final int ROW_GAP = 4; // отступ между кнопками, чтобы не "слипались"
	private static final int ROW_STEP = ROW_H + ROW_GAP;

	private final Screen parent;
	private final List<String> names;
	private int page;
	private int pageTextY = -1;

	public ImageSelectScreen(Screen parent) {
		super(Component.literal("[CENSOR] — выбор картинки"));
		this.parent = parent;
		this.names = CustomImages.scan();
	}

	@Override
	protected void init() {
		PixelateConfig c = PixelateConfig.get();
		int rowW = 260;
		int x = this.width / 2 - rowW / 2;
		int y = 28;

		int totalPages = names.isEmpty() ? 1 : (int) Math.ceil(names.size() / (double) PER_PAGE);
		if (page >= totalPages) {
			page = totalPages - 1;
		}
		if (page < 0) {
			page = 0;
		}

		if (names.isEmpty()) {
			this.addRenderableWidget(Button.builder(
					Component.literal("Нет картинок в config/censor-mod/images/"),
					b -> {
					}).bounds(x, y, rowW, ROW_H).build());
			y += ROW_STEP;
		} else {
			int start = page * PER_PAGE;
			int end = Math.min(names.size(), start + PER_PAGE);

			if (start == 0) {
				this.addRenderableWidget(Button.builder(
						entry("\uD83C\uDFB2 Случайный (перемешать)", c.imageName.isEmpty()), b -> {
					c.imageName = "";
					c.imageShuffleSeed = System.nanoTime();
					PixelateConfig.save();
					this.onClose();
				}).bounds(x, y, rowW, ROW_H).build());
				y += ROW_STEP;
			}

			for (int i = start; i < end; i++) {
				String name = names.get(i);
				this.addRenderableWidget(Button.builder(entry(name, name.equals(c.imageName)), b -> {
					c.imageName = name;
					PixelateConfig.save();
					this.onClose();
				}).bounds(x, y, rowW, ROW_H).build());
				y += ROW_STEP;
			}

			// Явная отдельная строка под счётчик страниц — не делит место с кнопками.
			y += 6;
			this.pageTextY = y;
			y += 12;

			int navW = (rowW - 6) / 2;
			boolean hasPrev = page > 0;
			boolean hasNext = end < names.size();
			this.addRenderableWidget(Button.builder(Component.literal("< Назад"), b -> {
				if (hasPrev) {
					page--;
					this.clearWidgets();
			this.init();
				}
			}).bounds(x, y, navW, 20).build());
			this.addRenderableWidget(Button.builder(Component.literal("Вперёд >"), b -> {
				if (hasNext) {
					page++;
					this.clearWidgets();
			this.init();
				}
			}).bounds(x + rowW - navW, y, navW, 20).build());
			y += 20 + 10;
		}

		this.addRenderableWidget(Button.builder(Component.literal("Отмена"), b -> this.onClose())
				.bounds(x, y, rowW, 20).build());
	}

	private static Component entry(String label, boolean selected) {
		return Component.literal((selected ? "> " : "") + label);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor g, int mouseX, int mouseY, float delta) {
		super.extractRenderState(g, mouseX, mouseY, delta);
		g.centeredText(this.font, this.title, this.width / 2, 10, 0xFFFFFFFF);
		if (pageTextY >= 0 && !names.isEmpty()) {
			int totalPages = (int) Math.ceil(names.size() / (double) PER_PAGE);
			g.centeredText(this.font, "Страница " + (page + 1) + " / " + totalPages, this.width / 2, pageTextY, 0xFFC0C0C0);
		}
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
