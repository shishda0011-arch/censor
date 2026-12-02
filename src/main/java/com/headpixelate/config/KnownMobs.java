package com.headpixelate.config;

/**
 * Список id мобов для меню чёрного/белого списка (только vanilla-мобы, отсортирован).
 * Это не полный список всех мобов игры — просто самые ходовые. Моба, которого здесь нет
 * (например, из другого мода), можно добавить вручную в config/headpixelate/mob_lists.json,
 * фильтрация в игре по нему всё равно сработает — этот список только для удобства в меню.
 */
public final class KnownMobs {
	public static final String[] IDS = {
			"allay", "armadillo", "axolotl", "bee", "blaze", "breeze",
			"camel", "cat", "cave_spider", "chicken", "cod", "copper_golem", "cow", "creaking", "creeper",
			"dolphin", "donkey", "drowned",
			"elder_guardian", "ender_dragon", "enderman", "endermite", "evoker",
			"fox", "frog",
			"ghast", "giant", "glow_squid", "goat", "guardian",
			"happy_ghast", "hoglin", "horse", "husk",
			"iron_golem",
			"llama",
			"magma_cube", "mooshroom", "mule",
			"ocelot",
			"panda", "parrot", "phantom", "pig", "piglin", "piglin_brute", "pillager", "polar_bear", "pufferfish",
			"rabbit", "ravager",
			"salmon", "sheep", "shulker", "silverfish", "skeleton", "skeleton_horse", "slime", "sniffer",
			"snow_golem", "spider", "squid", "stray", "strider",
			"trader_llama", "tropical_fish", "turtle",
			"vex", "villager", "vindicator",
			"wandering_trader", "warden", "witch", "wither", "wither_skeleton", "wolf",
			"zoglin", "zombie", "zombie_horse", "zombie_villager", "zombified_piglin",
	};

	private KnownMobs() {
	}
}
