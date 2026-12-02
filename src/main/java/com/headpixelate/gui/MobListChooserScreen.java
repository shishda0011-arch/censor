package com.headpixelate.gui;

import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;

public class MobListChooserScreen extends Screen {
	private final Screen parent;

	public MobListChooserScreen(Screen parent) {
		super(Component.literal("[CENSOR] — списки мобов"));
		this.parent = parent;
	}

	@Override
	protected void init() {
		int w = 220;
		int x = this.width / 2 - w / 2;
		int y = this.height / 2 - 34;

		this.addRenderableWidget(Button.builder(Component.literal("Чёрный список ▸"),
				b -> this.minecraft.gui.setScreen(new MobListEditScreen(this, false)))
				.bounds(x, y, w, 20).build());
		y += 24;
		this.addRenderableWidget(Button.builder(Component.literal("Белый список ▸"),
				b -> this.minecraft.gui.setScreen(new MobListEditScreen(this, true)))
				.bounds(x, y, w, 20).build());
		y += 24;
		this.addRenderableWidget(Button.builder(Component.literal("Назад"), b -> this.onClose())
				.bounds(x, y, w, 20).build());
	}

	// render() убран — см. комментарий в ImageSelectScreen.java.

	@Override
	public void onClose() {
		if (this.minecraft != null) {
			this.minecraft.gui.setScreen(this.parent);
		}
	}
}
