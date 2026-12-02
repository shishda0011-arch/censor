package com.headpixelate;

import com.headpixelate.config.MobHeads;
import com.headpixelate.config.MobLists;
import com.headpixelate.config.PixelateConfig;
import com.headpixelate.gui.PixelateSettingsScreen;
import com.headpixelate.render.CustomImages;
import com.headpixelate.render.HeadPixelator;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.minecraft.client.KeyMapping;
import com.mojang.blaze3d.platform.InputConstants;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class HeadPixelateClient implements ClientModInitializer {
	public static final String MOD_ID = "headpixelate";

	private static KeyMapping toggleKey;
	private static KeyMapping settingsKey;
	private static KeyMapping cycleStyleKey;
	private static KeyMapping shuffleKey;

	@Override
	public void onInitializeClient() {
		PixelateConfig.load();
		MobHeads.load();
		MobLists.load();
		CustomImages.scan();
		HeadPixelator.registerPipeline();

		// Все клавиши переназначаются в Настройки → Управление → [CENSOR].
		KeyMapping.Category category = new KeyMapping.Category(Identifier.fromNamespaceAndPath(MOD_ID, "main"));
		toggleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.headpixelate.toggle", InputConstants.Type.KEYBOARD, InputConstants.KEY_Y, category));
		settingsKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.headpixelate.settings", InputConstants.Type.KEYBOARD, InputConstants.KEY_F6, category));
		cycleStyleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.headpixelate.cycle_style", InputConstants.Type.KEYBOARD, InputConstants.KEY_F7, category));
		shuffleKey = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.headpixelate.shuffle", InputConstants.Type.KEYBOARD, InputConstants.KEY_F8, category));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			while (toggleKey.consumeClick()) {
				PixelateConfig cfg = PixelateConfig.get();
				cfg.enabled = !cfg.enabled;
				PixelateConfig.save();
				if (client.player != null) {
					client.gui.hud.setOverlayMessage(
							Component.literal("[CENSOR]: " + (cfg.enabled ? "ВКЛ" : "ВЫКЛ")), false);
				}
			}

			while (settingsKey.consumeClick()) {
				if (client.gui.screen() == null) {
					client.gui.setScreen(new PixelateSettingsScreen(null));
				}
			}

			while (cycleStyleKey.consumeClick()) {
				PixelateConfig cfg = PixelateConfig.get();
				cfg.style = switch (cfg.style) {
					case MOSAIC -> PixelateConfig.Style.SOLID;
					case SOLID -> PixelateConfig.Style.IMAGE;
					case IMAGE -> PixelateConfig.Style.MOSAIC;
				};
				PixelateConfig.save();
				if (client.player != null) {
					String name = switch (cfg.style) {
						case MOSAIC -> "Мозаика";
						case SOLID -> "Цвет";
						case IMAGE -> "Картинка";
					};
					client.gui.hud.setOverlayMessage(Component.literal("[CENSOR] режим: " + name), false);
				}
			}

			while (shuffleKey.consumeClick()) {
				PixelateConfig cfg = PixelateConfig.get();
				cfg.imageShuffleSeed = System.nanoTime();
				PixelateConfig.save();
				if (client.player != null) {
					client.gui.hud.setOverlayMessage(Component.literal("[CENSOR] картинки перемешаны"), false);
				}
			}
		});
	}
}
