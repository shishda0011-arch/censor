package com.headpixelate;

import com.headpixelate.gui.PixelateSettingsScreen;
import com.terraformersmc.modmenu.api.ConfigScreenFactory;
import com.terraformersmc.modmenu.api.ModMenuApi;

/** Кнопка "Настроить" в Mod Menu открывает экран настроек [CENSOR]. */
public class ModMenuIntegration implements ModMenuApi {
	@Override
	public ConfigScreenFactory<?> getModConfigScreenFactory() {
		return PixelateSettingsScreen::new;
	}
}
