package com.headpixelate.gui;

import com.headpixelate.config.KnownMobs;
import com.headpixelate.config.MobLists;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

/**
 * Экран одного списка (чёрного или белого) — своя страница на каждый список.
 * Каждый моб — одна кнопка на всю ширину вида "Имя: ВКЛ/ВЫКЛ", нажатие переключает.
 * (Раньше было отдельное текстовое имя слева и кнопка справа, но точка расширения Screen для
 * рисования своего текста, похоже, исчезла в 26.1 вместе с переделкой рендера GUI — пока не
 * разобрался, как теперь рисовать текст самостоятельно, поэтому имя моба и переключатель
 * объединены в одну кнопку — это не требует ничего рисовать вручную.)
 * Список мобов берётся из {@link KnownMobs} (только основные ванильные мобы) — моба из мода
 * можно добавить и вручную в mob_lists.json, сюда в меню он просто не попадёт.
 */
public class MobListEditScreen extends Screen {
	private static final int PER_PAGE = 10;
	private static final int ROW_H = 20;
	private static final int ROW_GAP = 6;
	private static final int ROW_STEP = ROW_H + ROW_GAP;

	private final Screen parent;
	private final boolean whitelist;
	private int page;

	public MobListEditScreen(Screen parent, boolean whitelist) {
		super(Component.literal(whitelist ? "[CENSOR] — белый список" : "[CENSOR] — чёрный список"));
		this.parent = parent;
		this.whitelist = whitelist;
	}

	@Override
	protected void init() {
		String[] ids = KnownMobs.IDS;
		int totalPages = (int) Math.ceil(ids.length / (double) PER_PAGE);
		if (page >= totalPages) {
			page = totalPages - 1;
		}
		if (page < 0) {
			page = 0;
		}
		// setTitle(...) здесь не сработал при компиляции — оставляем исходный заголовок
		// из конструктора без номера страницы (сам список и кнопки "Назад/Вперёд" работают).

		int rowW = 260;
		int x = this.width / 2 - rowW / 2;
		int y = 28;

		int start = page * PER_PAGE;
		int end = Math.min(ids.length, start + PER_PAGE);

		for (int i = start; i < end; i++) {
			String id = ids[i];
			Component name = nameFor(id);
			boolean on = whitelist ? MobLists.isWhitelisted(id) : MobLists.isBlacklisted(id);
			this.addRenderableWidget(Button.builder(rowLabel(name, on), b -> {
				boolean now = whitelist ? MobLists.isWhitelisted(id) : MobLists.isBlacklisted(id);
				if (whitelist) {
					MobLists.setWhitelisted(id, !now);
				} else {
					MobLists.setBlacklisted(id, !now);
				}
				b.setMessage(rowLabel(name, !now));
			}).bounds(x, y, rowW, ROW_H).build());
			y += ROW_STEP;
		}

		y += 8;
		int navW = (rowW - 6) / 2;
		boolean hasPrev = page > 0;
		boolean hasNext = end < ids.length;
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

		this.addRenderableWidget(Button.builder(Component.literal("Назад в меню"), b -> this.onClose())
				.bounds(x, y, rowW, 20).build());
	}

	private static Component rowLabel(Component name, boolean on) {
		return Component.literal(name.getString() + ": " + (on ? "ВКЛ" : "ВЫКЛ"));
	}

	private static Component nameFor(String id) {
		var holder = BuiltInRegistries.ENTITY_TYPE.get(Identifier.fromNamespaceAndPath("minecraft", id));
		if (holder.isPresent()) {
			EntityType<?> type = holder.get().value();
			return Component.translatable(type.getDescriptionId());
		}
		return Component.literal(id);
	}

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
