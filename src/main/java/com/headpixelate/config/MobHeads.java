package com.headpixelate.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.reflect.TypeToken;
import net.minecraft.world.entity.EntityType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.Reader;
import java.io.Writer;
import java.lang.reflect.Type;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Где находится "лицо" у мобов, не похожих на игрока.
 *
 * Для каждого моба:
 *  - forward: смещение вперёд от центра моба (в блоках, по направлению тела);
 *  - up:      высота центра лица над ногами (в блоках);
 *  - size:    размер лица (в блоках). 0 = не закрывать этого моба вообще;
 *  - angle:   при включённой настройке "Только лицом к камере" — угол (в градусах, 0–180) между
 *             тем, куда смотрит моб, и направлением на камеру, при превышении которого замазка
 *             пропадает. 180 = замазка не пропадает никогда. Значения выше 180 обрезаются до 180;
 *  - extra:   дополнительные "малые головы" (например, у Визера) — каждая со своими
 *             forward / side (вбок, +вправо) / up / size.
 *
 * Отдельные варианты по ключу с суффиксом (используются вместо базовой записи):
 *  - "<id>_baby"          — для детёнышей (в 26.x у них свои модели); у лосося — размер SMALL;
 *  - "<id>_large"         — для лосося: случайный игровой размер LARGE (запись "salmon" без
 *                           суффикса используется для среднего/MEDIUM размера — единственного,
 *                           у которого нет своего суффикса);
 *  - "pufferfish_puffed"  — вместо "pufferfish", когда рыба полностью надулась.
 *
 * Правится в config/censor-mod/mob_heads.json (ключ = id моба без "minecraft:",
 * для модовых мобов — с namespace, например "mymod:boss"). После правки нажмите "Перечитать".
 *
 * Слияние с файлом идёт на уровне отдельных полей: если в файле для моба не хватает какого-то
 * поля, оно берётся из значения по умолчанию для этого конкретного моба, а не сбрасывается на
 * общий дефолт.
 *
 * Эндер-дракон замазан не будет (size = 0) — у него нет одной точки "голова".
 */
public final class MobHeads {
	private static final Logger LOGGER = LoggerFactory.getLogger("headpixelate");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Type MAP_TYPE = new TypeToken<Map<String, Spec>>() {
	}.getType();

	/** Угол по умолчанию (градусы), эквивалентен старому порогу dot < -0.15. */
	public static final float DEFAULT_ANGLE = 98.6f;

	public static final class SubHead {
		public float forward;
		public float side;
		public float up;
		public float size;

		public SubHead() {
		}

		public SubHead(float forward, float side, float up, float size) {
			this.forward = forward;
			this.side = side;
			this.up = up;
			this.size = size;
		}
	}

	public static final class Spec {
		public float forward;
		public float up;
		public float size;
		public float angle = DEFAULT_ANGLE;
		public List<SubHead> extra = new ArrayList<>();

		public Spec() {
		}

		public Spec(float forward, float up, float size, float angle) {
			this.forward = forward;
			this.up = up;
			this.size = size;
			this.angle = angle;
		}

		public Spec withExtra(SubHead... heads) {
			for (SubHead h : heads) {
				this.extra.add(h);
			}
			return this;
		}
	}

	private static final Spec NONE = new Spec(0, 0, 0, DEFAULT_ANGLE);
	private static Map<String, Spec> specs = defaults();
	private static final Map<EntityType<?>, Spec> cache = new IdentityHashMap<>();

	private MobHeads() {
	}

	/**
	 * Значения по умолчанию — точный снимок рабочего mob_heads.json (включая детёнышей "<id>_baby").
	 * Значения для детёнышей заданы в абсолютных блоках для scale = 1, поэтому для них НЕ нужно
	 * умножать на возрастной коэффициент, только на атрибут scale.
	 */
	private static Map<String, Spec> defaults() {
		Map<String, Spec> m = new LinkedHashMap<>();
		m.put("silverfish", new Spec(0.17f, 0.14f, 0.24f, 98.6f));
		m.put("endermite", new Spec(0.18f, 0.1f, 0.22f, 98.6f));
		m.put("ravager", new Spec(1.0f, 1.6f, 1.1f, 98.6f));
		m.put("copper_golem", new Spec(0.1f, 0.75f, 0.43f, 98.6f));
		m.put("breeze", new Spec(0.0f, 1.35f, 0.55f, 98.6f));
		m.put("creaking", new Spec(0.0f, 2.2f, 0.7f, 98.6f));
		m.put("warden", new Spec(0.0f, 2.5f, 0.9f, 98.6f));
		m.put("iron_golem", new Spec(0.1f, 2.35f, 0.6f, 98.6f));
		m.put("snow_golem", new Spec(0.0f, 1.65f, 0.55f, 98.6f));
		m.put("enderman", new Spec(0.0f, 2.6f, 0.5f, 98.6f));
		m.put("ghast", new Spec(0.5f, 2.0f, 3.7f, 98.6f));
		m.put("happy_ghast", new Spec(0.5f, 2.0f, 3.7f, 98.6f));
		m.put("spider", new Spec(0.44f, 0.56f, 0.55f, 115.0f));
		m.put("cave_spider", new Spec(0.3f, 0.4f, 0.4f, 115.0f));
		m.put("pig", new Spec(0.55f, 0.7f, 0.55f, 98.6f));
		m.put("cow", new Spec(0.7f, 1.15f, 0.5f, 98.6f));
		m.put("mooshroom", new Spec(0.7f, 1.15f, 0.5f, 98.6f));
		m.put("sheep", new Spec(0.6f, 1.1f, 0.45f, 98.6f));
		m.put("chicken", new Spec(0.3f, 0.73f, 0.28f, 98.6f));
		m.put("wolf", new Spec(0.5f, 0.6f, 0.4f, 98.6f));
		m.put("cat", new Spec(0.42f, 0.45f, 0.33f, 98.6f));
		m.put("ocelot", new Spec(0.6f, 0.55f, 0.32f, 98.6f));
		m.put("fox", new Spec(0.4f, 0.43f, 0.43f, 98.6f));
		m.put("rabbit", new Spec(0.2f, 0.4f, 0.2f, 98.6f));
		m.put("horse", new Spec(1.25f, 1.9f, 0.58f, 160.0f));
		m.put("donkey", new Spec(0.9f, 1.45f, 0.55f, 160.0f));
		m.put("mule", new Spec(0.95f, 1.45f, 0.55f, 160.0f));
		m.put("skeleton_horse", new Spec(1.1f, 1.7f, 0.52f, 160.0f));
		m.put("zombie_horse", new Spec(1.1f, 1.7f, 0.52f, 160.0f));
		m.put("camel", new Spec(1.6f, 2.6f, 0.55f, 160.0f));
		m.put("camel_husk", new Spec(1.6f, 2.6f, 0.55f, 160.0f));
		m.put("llama", new Spec(0.7f, 1.8f, 0.55f, 98.6f));
		m.put("trader_llama", new Spec(0.7f, 1.8f, 0.55f, 98.6f));
		m.put("goat", new Spec(0.6f, 1.0f, 0.5f, 98.6f));
		m.put("panda", new Spec(1.2f, 0.8f, 0.75f, 98.6f));
		m.put("polar_bear", new Spec(1.2f, 0.8f, 0.65f, 98.6f));
		m.put("hoglin", new Spec(1.2f, 0.85f, 0.9f, 98.6f));
		m.put("zoglin", new Spec(1.2f, 0.85f, 0.9f, 98.6f));
		m.put("turtle", new Spec(0.7f, 0.2f, 0.4f, 120.0f));
		m.put("axolotl", new Spec(0.4f, 0.2f, 0.43f, 120.0f));
		m.put("nautilus", new Spec(-0.75f, 0.25f, 0.6f, 139.0f));
		m.put("zombie_nautilus", new Spec(-0.75f, 0.25f, 0.6f, 139.0f));
		m.put("frog", new Spec(0.2f, 0.3f, 0.3f, 98.6f));
		m.put("bee", new Spec(0.25f, 0.3f, 0.37f, 98.6f));
		m.put("phantom", new Spec(0.45f, 0.25f, 0.4f, 98.6f));
		m.put("guardian", new Spec(0.25f, 0.42f, 0.55f, 98.6f));
		m.put("elder_guardian", new Spec(0.6f, 0.95f, 1.3f, 98.6f));
		m.put("sniffer", new Spec(1.8f, 0.8f, 1.0f, 98.6f));
		m.put("armadillo", new Spec(0.35f, 0.25f, 0.32f, 120.0f));
		m.put("vex", new Spec(0.1f, 0.55f, 0.24f, 98.6f));
		m.put("allay", new Spec(0.1f, 0.43f, 0.23f, 98.6f));
		m.put("cod", new Spec(0.1f, 0.14f, 0.2f, 250.0f));
		m.put("salmon", new Spec(0.55f, 0.25f, 0.23f, 100.0f));
		m.put("pufferfish", new Spec(0.05f, 0.17f, 0.18f, 160.0f));
		m.put("tropical_fish", new Spec(0.15f, 0.13f, 0.18f, 160.0f));
		m.put("dolphin", new Spec(0.5f, 0.3f, 0.4f, 160.0f));
		m.put("strider", new Spec(0.2f, 1.3f, 0.7f, 98.6f));
		m.put("squid", new Spec(0.0f, 0.5f, 0.6f, 98.6f));
		m.put("glow_squid", new Spec(0.0f, 0.5f, 0.6f, 98.6f));
		m.put("shulker", new Spec(0.0f, 0.4f, 0.65f, 98.6f));
		m.put("parrot", new Spec(0.25f, 0.6f, 0.18f, 160.0f));
		m.put("giant", new Spec(0.0f, 10.2f, 3.0f, 98.6f));
		m.put("wither", new Spec(0.3f, 3.0f, 0.75f, 98.6f)
				.withExtra(
						new SubHead(0.3f, -1.15f, 2.5f, 0.6f),
						new SubHead(0.3f, 1.15f, 2.5f, 0.6f)
				));
		m.put("pufferfish_puffed", new Spec(0.24f, 0.32f, 0.5f, 100.0f));
		m.put("salmon_baby", new Spec(0.26f, 0.13f, 0.1f, 160.0f));
		m.put("salmon_large", new Spec(0.55f, 0.28f, 0.32f, 160.0f));
		m.put("ender_dragon", new Spec(0.0f, 0.0f, 0.0f, 98.6f));
		m.put("pig_baby", new Spec(0.28f, 0.44f, 0.39f, 98.6f));
		m.put("cow_baby", new Spec(0.47f, 0.75f, 0.38f, 98.6f));
		m.put("mooshroom_baby", new Spec(0.47f, 0.75f, 0.38f, 98.6f));
		m.put("sheep_baby", new Spec(0.24f, 0.63f, 0.3f, 98.6f));
		m.put("chicken_baby", new Spec(0.15f, 0.22f, 0.22f, 98.6f));
		m.put("wolf_baby", new Spec(0.36f, 0.4f, 0.33f, 98.6f));
		m.put("cat_baby", new Spec(0.25f, 0.31f, 0.31f, 98.6f));
		m.put("ocelot_baby", new Spec(0.25f, 0.31f, 0.28f, 98.6f));
		m.put("fox_baby", new Spec(0.22f, 0.34f, 0.35f, 98.6f));
		m.put("rabbit_baby", new Spec(0.15f, 0.44f, 0.26f, 98.6f));
		m.put("horse_baby", new Spec(0.81f, 1.2f, 0.41f, 160.0f));
		m.put("zombie_horse_baby", new Spec(0.81f, 1.2f, 0.41f, 160.0f));
		m.put("skeleton_horse_baby", new Spec(0.81f, 1.2f, 0.41f, 160.0f));
		m.put("donkey_baby", new Spec(0.74f, 1.19f, 0.42f, 160.0f));
		m.put("mule_baby", new Spec(0.74f, 1.19f, 0.42f, 160.0f));
		m.put("camel_baby", new Spec(0.86f, 1.63f, 0.45f, 160.0f));
		m.put("llama_baby", new Spec(0.43f, 1.12f, 0.38f, 98.6f));
		m.put("trader_llama_baby", new Spec(0.43f, 1.12f, 0.38f, 98.6f));
		m.put("goat_baby", new Spec(0.41f, 0.58f, 0.28f, 98.6f));
		m.put("panda_baby", new Spec(0.38f, 0.31f, 0.38f, 98.6f));
		m.put("polar_bear_baby", new Spec(0.5f, 0.34f, 0.38f, 98.6f));
		m.put("hoglin_baby", new Spec(0.64f, 0.44f, 0.56f, 98.6f));
		m.put("zoglin_baby", new Spec(0.64f, 0.44f, 0.56f, 98.6f));
		m.put("turtle_baby", new Spec(0.16f, 0.09f, 0.18f, 120.0f));
		m.put("axolotl_baby", new Spec(0.2f, 0.09f, 0.27f, 120.0f));
		m.put("nautilus_baby", new Spec(-0.4f, 0.15f, 0.28f, 140.0f));
		m.put("dolphin_baby", new Spec(0.43f, 0.13f, 0.35f, 160.0f));
		m.put("armadillo_baby", new Spec(0.3f, 0.21f, 0.25f, 120.0f));
		m.put("sniffer_baby", new Spec(1.1f, 0.47f, 0.55f, 98.6f));
		m.put("bee_baby", new Spec(0.13f, 0.19f, 0.26f, 98.6f));
		m.put("squid_baby", new Spec(0.0f, 0.35f, 0.45f, 180.0f));
		m.put("glow_squid_baby", new Spec(0.0f, 0.35f, 0.45f, 180.0f));
		m.put("strider_baby", new Spec(0.12f, 0.41f, 0.36f, 98.6f));
		m.put("happy_ghast_baby", new Spec(0.12f, 0.48f, 0.88f, 98.6f));
		m.put("zombie_baby", new Spec(0.1f, 0.75f, 0.3f, 98.6f));
		m.put("husk_baby", new Spec(0.1f, 0.75f, 0.3f, 98.6f));
		m.put("drowned_baby", new Spec(0.1f, 0.75f, 0.3f, 98.6f));
		m.put("zombified_piglin_baby", new Spec(0.1f, 0.69f, 0.38f, 98.6f));
		m.put("piglin_baby", new Spec(0.1f, 0.69f, 0.38f, 98.6f));
		m.put("villager_baby", new Spec(0.1f, 0.73f, 0.38f, 98.6f));
		m.put("zombie_villager_baby", new Spec(0.1f, 0.73f, 0.38f, 98.6f));
		m.put("tadpole", new Spec(0.1f, 0.1f, 0.18f, 180.0f));
		m.put("sulfur_cube", new Spec(0.0f, 0.52f, 0.92f, 98.6f));
		return m;
	}

	private static Path file() {
		return PixelateConfig.modDir().resolve("mob_heads.json");
	}

	/**
	 * Читает mob_heads.json и сливает его со значениями по умолчанию на уровне отдельных полей:
	 * если для какого-то моба в файле не указано, скажем, поле "angle", оно берётся из значения
	 * по умолчанию для этого конкретного моба, а не из общего дефолта.
	 */
	public static void load() {
		Map<String, Spec> codeDefaults = defaults();
		JsonObject merged = new JsonObject();
		for (Map.Entry<String, Spec> e : codeDefaults.entrySet()) {
			merged.add(e.getKey(), GSON.toJsonTree(e.getValue()));
		}

		Path p = file();
		try {
			Files.createDirectories(PixelateConfig.modDir());
			if (Files.exists(p)) {
				try (Reader reader = Files.newBufferedReader(p)) {
					JsonObject fromFile = GSON.fromJson(reader, JsonObject.class);
					if (fromFile != null) {
						for (Map.Entry<String, JsonElement> entry : fromFile.entrySet()) {
							if (!entry.getValue().isJsonObject()) {
								continue;
							}
							JsonObject fileObj = entry.getValue().getAsJsonObject();
							JsonObject base = merged.has(entry.getKey()) && merged.get(entry.getKey()).isJsonObject()
									? merged.getAsJsonObject(entry.getKey()).deepCopy()
									: new JsonObject();
							for (Map.Entry<String, JsonElement> field : fileObj.entrySet()) {
								base.add(field.getKey(), field.getValue());
							}
							merged.add(entry.getKey(), base);
						}
					}
				}
			}

			Map<String, Spec> result = new LinkedHashMap<>();
			for (Map.Entry<String, JsonElement> e : merged.entrySet()) {
				Spec s = GSON.fromJson(e.getValue(), Spec.class);
				if (s != null) {
					result.put(e.getKey(), s);
				}
			}

			try (Writer writer = Files.newBufferedWriter(p)) {
				GSON.toJson(result, MAP_TYPE, writer);
			}
			specs = result;
		} catch (Exception e) {
			LOGGER.warn("Не удалось прочитать/записать mob_heads.json, используются значения по умолчанию", e);
			specs = codeDefaults;
		}
		cache.clear();
	}

	private static String keyOf(EntityType<?> type) {
		Identifier id = BuiltInRegistries.ENTITY_TYPE.getKey(type);
		return "minecraft".equals(id.getNamespace()) ? id.getPath() : id.toString();
	}

	/** Настройка лица для этого типа моба или null, если действует общее правило (на уровне глаз). */
	public static Spec get(EntityType<?> type) {
		Spec cached = cache.get(type);
		if (cached == null) {
			Spec s = specs.get(keyOf(type));
			cached = s != null ? s : NONE;
			cache.put(type, cached);
		}
		return cached == NONE ? null : cached;
	}

	/** То же самое, но если baby=true и есть запись "<id>_baby", возвращает её. */
	public static Spec get(EntityType<?> type, boolean baby) {
		if (baby) {
			Spec b = specs.get(keyOf(type) + "_baby");
			if (b != null) {
				return b.size > 0f ? b : null;
			}
		}
		return get(type);
	}

	/** У малыша голова относительно тела крупнее, чем у взрослого: множитель к размеру при пересчёте. */
	private static final float BABY_HEAD_BOOST = 1.5f;

	/**
	 * Настройка лица для детёныша. Порядок:
	 *  1. запись "<id>_baby" (в том числе из mob_heads.json) — используется как есть;
	 *  2. иначе пересчёт из взрослой записи: смещения умножаются на возрастной коэффициент моба
	 *     ({@code LivingEntity#getAgeScale()}: 0.5 у большинства, но 0.65 у дельфина, 0.6 у верблюда и т.д.),
	 *     размер — ещё и на {@link #BABY_HEAD_BOOST} (кроме очень больших "голов" вроде гаста);
	 *  3. иначе null — действует общее правило (на уровне глаз), как у любого моба без записи.
	 */
	public static Spec getBaby(EntityType<?> type, float ageScale) {
		Spec explicit = specs.get(keyOf(type) + "_baby");
		if (explicit != null) {
			return explicit.size > 0f ? explicit : null;
		}
		Spec adult = get(type);
		if (adult == null || adult.size <= 0f) {
			return adult;
		}
		float k = ageScale > 0.01f && ageScale < 1f ? ageScale : 0.5f;
		float boost = adult.size < 1.0f ? BABY_HEAD_BOOST : 1.0f;
		Spec derived = new Spec(adult.forward * k, adult.up * k, adult.size * k * boost, adult.angle);
		for (SubHead sub : adult.extra) {
			derived.extra.add(new SubHead(sub.forward * k, sub.side * k, sub.up * k, sub.size * k * boost));
		}
		return derived;
	}

	/** Запись по произвольному суффиксу ключа (например "_puffed", "_baby", "_large"), либо null. */
	public static Spec getVariant(EntityType<?> type, String suffix) {
		Spec s = specs.get(keyOf(type) + suffix);
		if (s == null) {
			return null;
		}
		return s.size > 0f ? s : null;
	}
}
