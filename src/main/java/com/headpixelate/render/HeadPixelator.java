package com.headpixelate.render;

import com.headpixelate.config.MobHeads;
import com.headpixelate.config.MobLists;
import com.headpixelate.config.PixelateConfig;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.blaze3d.buffers.Std140Builder;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;

import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.device.GpuDevice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.textures.FilterMode;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.client.Minecraft;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.textures.GpuSampler;
import net.minecraft.client.renderer.RenderPipelines;
import com.mojang.blaze3d.pipeline.TextureTarget;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.IronBarsBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.resources.Identifier;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.chunk.LevelChunk;
import org.joml.Matrix4f;
import org.joml.Matrix4fc;
import com.mojang.renderpearl.api.pipeline.ColorTargetState;
import com.mojang.renderpearl.api.pipeline.BindGroupLayout;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.GpuFormat;
import net.minecraft.world.entity.EntityTypes;
import com.mojang.renderpearl.api.pipeline.UniformType;
import java.util.Optional;
import org.joml.Vector4f;
import org.lwjgl.system.MemoryStack;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.OptionalInt;

/**
 * Как это работает:
 * 1. В конце GameRenderer.renderWorld (мир и рука уже в главном фреймбуфере, HUD ещё нет)
 *    для каждой подходящей сущности считаем один или несколько прямоугольников на экране.
 *    Положение на экране можно считать двумя способами (см. {@link PixelateConfig.ProjectionMode}):
 *    по настоящим матрицам мира (точнее, по умолчанию) или по направлению камеры и FOV напрямую
 *    (грубее, но не зависит от того, что происходит внутри рендера мира).
 * 2. Копируем готовый кадр в промежуточную текстуру.
 * 3. Одним полноэкранным проходом шейдера рисуем в главный фреймбуфер: внутри прямоугольников
 *    мозаика из цветов исходного кадра, сплошной цвет или своя картинка.
 */
public final class HeadPixelator {
	public static final String MOD_ID = "headpixelate";
	private static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);
	private static final int MAX_HEADS = 32;

	private static final int MODE_MOSAIC = 0;
	private static final int MODE_SOLID = 1;
	private static final int MODE_IMAGE = 2;

	/**
	 * Мягкая (необязательная) совместимость с модом NPC Studio (id "npcstudio").
	 * Мы не добавляем его в зависимости сборки — просто сверяем полное имя класса сущности
	 * во время выполнения, поэтому без установленного NPC Studio эти строки ни на что не влияют.
	 *
	 * "npcstudio:player_npc" и "npcstudio:mob_npc" — обе используют один и тот же Java-класс
	 * NpcStudioEntity и являются обычными LivingEntity, поэтому базовый перебор сущностей их и
	 * так уже находит; единственное, что мы меняем — формулу размера "лица" (см. ниже), потому
	 * что этих NPC можно масштабировать как угодно, и жёсткие рамки под обычных мобов для них
	 * не подходят.
	 *
	 * "Замороженные" NPC (превращённые в блок-статую) — это НЕ сущности, а BlockEntity
	 * (NPCStudioEntity.FrozenNpcBlockEntity), обычный перебор их не видит вообще. Поддержка для
	 * них экспериментальная: включается, только если мод установлен, идёт через отражение
	 * (публичные геттеры класса) и оборачивается в try/catch, чтобы в худшем случае просто не
	 * сработать, а не сломать остальной рендер.
	 */
	private static final String NPCSTUDIO_ENTITY_CLASS = "com.npcstudio.entity.NpcStudioEntity";
	private static final String NPCSTUDIO_FROZEN_CLASS = "com.npcstudio.entity.FrozenNpcBlockEntity";
	private static final boolean NPCSTUDIO_LOADED = FabricLoader.getInstance().isModLoaded("npcstudio");
	private static boolean loggedFrozenFailure;

	private static RenderPipeline pipeline;
	private static TextureTarget scratch;
	private static boolean failed;
	private static boolean loggedMode;

	// Перехватывается миксинами за текущий кадр
	private static float capturedFov = -1f;
	private static final Matrix4f[] captured = {new Matrix4f(), new Matrix4f(), new Matrix4f()};
	private static final boolean[] hasCaptured = new boolean[3];

	private HeadPixelator() {
	}

	public static void registerPipeline() {
		// 26.3: пакет com.mojang.blaze3d.* (GPU API) переехал в com.mojang.renderpearl.api.*, сэмплеры
		// объявляются как uniform типа COMBINED_IMAGE_SAMPLER, а в RenderPass передаётся CompiledRenderPipeline.
		// 26.2: сэмплеры и uniform-блоки задаются через BindGroupLayout, вершинный формат заменён
		// на PrimitiveTopology (полноэкранный треугольник без вершинного буфера, как у пост-эффектов),
		// у ColorTargetState появился явный формат цели.
		BindGroupLayout bindings = BindGroupLayout.builder()
				.withUniform("InSampler", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("ImageAtlas", UniformType.COMBINED_IMAGE_SAMPLER)
				.withUniform("PixelateData", UniformType.UNIFORM_BUFFER)
				.build();
		RenderPipeline.Builder builder = RenderPipeline.builder()
				.withLocation(Identifier.fromNamespaceAndPath(MOD_ID, "pipeline/head_pixelate"))
				.withVertexShader(Identifier.fromNamespaceAndPath(MOD_ID, "core/head_pixelate"))
				.withFragmentShader(Identifier.fromNamespaceAndPath(MOD_ID, "core/head_pixelate"))
				.withBindGroupLayout(bindings)
				.withPrimitiveTopology(PrimitiveTopology.TRIANGLES)
				.withDepthStencilState(Optional.empty())
				.withColorTargetState(new ColorTargetState(Optional.empty(), GpuFormat.RGBA8_UNORM, ColorTargetState.WRITE_ALL))
				.withCull(false);
		pipeline = RenderPipelines.register(builder.build());
	}

	// ---- вызывается из миксинов ----

	public static void beginFrame() {
		capturedFov = -1f;
		for (int i = 0; i < hasCaptured.length; i++) {
			hasCaptured[i] = false;
		}
	}

	public static void setFov(float fovDegrees) {
		capturedFov = fovDegrees;
	}

	public static void captureMatrix(int index, Matrix4fc matrix) {
		captured[index].set(matrix);
		hasCaptured[index] = true;
	}

	public static void render(GameRenderer gameRenderer) {
		if (failed || pipeline == null) {
			return;
		}
		try {
			renderInternal(Minecraft.getInstance(), gameRenderer.mainCamera());
		} catch (Throwable t) {
			failed = true;
			LOGGER.error("[CENSOR] отключён из-за ошибки рендера", t);
		}
	}

	// ---- проекция ----

	private static final class Projector {
		final int w;
		final int h;
		Matrix4f proj;
		Matrix4f view;
		double pxPerUnit;
		Vec3 forward;
		Vec3 right;
		Vec3 up;

		Projector(int w, int h) {
			this.w = w;
			this.h = h;
		}

		/** {центр X, центр Y (снизу вверх), ширина в пикселях, высота в пикселях, глубина} либо null. */
		double[] project(Vec3 d, double worldW, double worldH) {
			if (proj != null && view != null) {
				Vector4f v = new Vector4f((float) d.x, (float) d.y, (float) d.z, 1f);
				view.transform(v);

				Vector4f c = new Vector4f(v);
				proj.transform(c);
				if (c.w < 0.3f) {
					return null;
				}
				Vector4f e = new Vector4f(v.x + (float) worldW, v.y, v.z, 1f);
				proj.transform(e);
				Vector4f f = new Vector4f(v.x, v.y + (float) worldH, v.z, 1f);
				proj.transform(f);

				double cx = (c.x / c.w * 0.5 + 0.5) * w;
				double cy = (c.y / c.w * 0.5 + 0.5) * h;
				double ex = (e.x / e.w * 0.5 + 0.5) * w;
				double ey = (e.y / e.w * 0.5 + 0.5) * h;
				double fx = (f.x / f.w * 0.5 + 0.5) * w;
				double fy = (f.y / f.w * 0.5 + 0.5) * h;
				double pw = Math.hypot(ex - cx, ey - cy);
				double ph = Math.hypot(fx - cx, fy - cy);
				return new double[]{cx, cy, pw, ph, c.w};
			}

			double vx = d.dot(right);
			double vy = d.dot(up);
			double depth = d.dot(forward);
			if (depth < 0.3) {
				return null;
			}
			return new double[]{
					w / 2.0 + vx / depth * pxPerUnit,
					h / 2.0 + vy / depth * pxPerUnit,
					worldW / depth * pxPerUnit,
					worldH / depth * pxPerUnit,
					depth
			};
		}
	}

	private record HeadSpot(Vec3 pos, double size) {
	}

	private record Candidate(double distance, float x, float y, float w, float h, int imageIndex) {
	}

	private static void renderInternal(Minecraft client, Camera camera) {
		PixelateConfig cfg = PixelateConfig.get();
		ClientLevel world = client.level;
		if (!cfg.enabled || world == null || client.player == null) {
			return;
		}

		RenderTarget main = client.gameRenderer.mainRenderTarget();
		int w = main.width;
		int h = main.height;
		if (w <= 0 || h <= 0) {
			return;
		}

		int mode;
		int imageCount = 0;
		switch (cfg.style) {
			case MOSAIC -> mode = MODE_MOSAIC;
			case IMAGE -> {
				imageCount = CustomImages.prepare();
				mode = imageCount > 0 ? MODE_IMAGE : MODE_SOLID;
			}
			default -> mode = MODE_SOLID;
		}
		int namedImage = CustomImages.indexOf(cfg.imageName);
		int shuffleMix = (int) (cfg.imageShuffleSeed ^ (cfg.imageShuffleSeed >>> 32));

		Projector projector = new Projector(w, h);

		boolean useExact = cfg.projectionMode == PixelateConfig.ProjectionMode.EXACT;

		Matrix4f proj = null;
		Matrix4f view = null;
		if (useExact) {
			for (int i = 0; i < captured.length; i++) {
				if (!hasCaptured[i]) {
					continue;
				}
				Matrix4f m = captured[i];
				if (Math.abs(m.m33()) < 1.0E-3f && m.m23() < -0.5f) {
					proj = m;
				} else if (Math.abs(m.m33() - 1f) < 1.0E-3f && view == null) {
					view = m;
				}
			}
		}

		if (proj != null && view != null) {
			projector.proj = proj;
			projector.view = view;
			if (!loggedMode) {
				loggedMode = true;
				LOGGER.info("[CENSOR] проекция по матрицам мира (точный режим)");
			}
		} else {
			// Точный FOV кадра берём из перехваченных матриц; здесь только запасной вариант
			// на случай, если перехват не сработал — 70° close достаточно для приблизительного режима.
			// 26.1: GameRenderer.getFov убран, FOV теперь хранит сама камера.
			float fov = capturedFov > 0 ? capturedFov : camera.getFov();
			if (!(fov > 1f && fov < 179f)) {
				fov = 70f;
			}
			projector.pxPerUnit = (h / 2.0) / Math.tan(Math.toRadians(fov) / 2.0);
			double yaw = Math.toRadians(camera.yRot());
			double pitch = Math.toRadians(camera.xRot());
			projector.forward = new Vec3(
					-Math.sin(yaw) * Math.cos(pitch),
					-Math.sin(pitch),
					Math.cos(yaw) * Math.cos(pitch));
			projector.right = new Vec3(-Math.cos(yaw), 0.0, -Math.sin(yaw));
			projector.up = projector.right.cross(projector.forward);
			if (!loggedMode) {
				loggedMode = true;
				LOGGER.info("[CENSOR] проекция по направлению камеры (приблизительный режим)");
			}
		}

		Vec3 camPos = camera.position();
		float tickDelta = client.getDeltaTracker().getGameTimeDeltaPartialTick(false);
		boolean firstPerson = !camera.isDetached();

		List<Candidate> found = new ArrayList<>();
		List<HeadSpot> spots = new ArrayList<>(3);

		for (Entity entity : world.entitiesForRendering()) {
			if (!(entity instanceof LivingEntity living)) {
				continue;
			}
			if (entity instanceof ArmorStand || living.isSpectator() || living.isInvisible()) {
				continue;
			}
			boolean isPlayer = entity instanceof Player;
			EntityType<?> type = entity.getType();

			if (isPlayer) {
				if (!cfg.players) {
					continue;
				}
			} else {
				if (!cfg.mobs || !MobLists.allows(type)) {
					continue;
				}
			}
			if (entity == client.player && (firstPerson || !cfg.includeSelf)) {
				continue;
			}
			if (entity == client.getCameraEntity() && firstPerson) {
				continue;
			}

			Vec3 base = living.getPosition(tickDelta);
			// Масштаб сущности (атрибут scale): все смещения и размеры лица умножаются на него.
			double scale = entityScale(living);
			// Поза тела (плавание, полёт на элитрах, риптайд, утопленник): голова уходит от уровня глаз.
			PoseXform pose = poseTransform(living, type, isPlayer, tickDelta);

			// Спец-варианты: надутый иглобрюх и разные случайные размеры лосося.
			// Тип определяем по константам EntityType, а специфичные методы (getPuffState/getVariant)
			// вызываем через отражение — так не нужно знать точный пакет/имя Java-класса рыбы.
			MobHeads.Spec spec;
			Object puffState = (!isPlayer && type == EntityTypes.PUFFERFISH) ? callNoArg(entity, "getPuffState") : null;
			Object salmonVariant = (!isPlayer && type == EntityTypes.SALMON) ? callNoArg(entity, "getVariant") : null;
			if (puffState instanceof Number n && n.intValue() >= 2) {
				MobHeads.Spec puffed = MobHeads.getVariant(type, "_puffed");
				spec = puffed != null ? puffed : MobHeads.get(type, living.isBaby());
			} else if (salmonVariant != null) {
				String variantName = salmonVariant instanceof Enum<?> e ? e.name() : String.valueOf(salmonVariant);
				String suffix = "SMALL".equalsIgnoreCase(variantName) ? "_baby"
						: "LARGE".equalsIgnoreCase(variantName) ? "_large" : null;
				MobHeads.Spec variantSpec = suffix != null ? MobHeads.getVariant(type, suffix) : null;
				spec = variantSpec != null ? variantSpec : MobHeads.get(type, false);
			} else if (isPlayer) {
				spec = null;
			} else if (living.isBaby()) {
				// 26.x: у детёнышей свои модели с другими пропорциями, а хитбокс умножается на возрастной
				// коэффициент. Запись взрослого здесь не подходит — см. MobHeads.getBaby.
				spec = MobHeads.getBaby(type, living.getAgeScale());
			} else {
				spec = MobHeads.get(type);
			}

			float angleDeg = spec != null ? spec.angle : MobHeads.DEFAULT_ANGLE;
			angleDeg = Mth.clamp(angleDeg, 0f, 180f);

			spots.clear();
			double bodyYaw = Math.toRadians(Mth.rotLerp(tickDelta, living.yBodyRotO, living.yBodyRot));
			double fx = -Math.sin(bodyYaw);
			double fz = Math.cos(bodyYaw);
			double rx = Math.cos(bodyYaw);
			double rz = Math.sin(bodyYaw);
			if (spec != null) {
				if (spec.size <= 0f) {
					continue; // отключено в mob_heads.json
				}
				// Анимация поедания травы (овца, лошадь, осёл, мул): голова опускается к земле.
				double[] eat = eatHeadOffset(living, type, tickDelta);
				double eatK = (living.isBaby() ? living.getAgeScale() : 1.0) * scale;
				double headF = spec.forward;
				double headS = 0.0;
				double headU = spec.up;
				double[] neck = neckPivot(type);
				if (neck != null) {
					// Верблюд, хаск, лама, торговая лама: голова на длинной шее поворачивается вокруг её основания.
					double[] sw = neckHeadSwivel(living, spec, neck[0], neck[1], bodyYaw, tickDelta);
					headF = sw[0];
					headS = sw[1];
					headU = sw[2];
				}
				spots.add(new HeadSpot(
						place(base, pose, fx, fz, rx, rz, headF * scale + eat[0] * eatK, headS * scale, headU * scale + eat[1] * eatK),
						spec.size * scale));
				for (MobHeads.SubHead sub : spec.extra) {
					if (sub.size <= 0f) {
						continue;
					}
					spots.add(new HeadSpot(
							place(base, pose, fx, fz, rx, rz, sub.forward * scale, sub.side * scale, sub.up * scale),
							sub.size * scale));
				}
			} else if (type == EntityTypes.SLIME || type == EntityTypes.MAGMA_CUBE) {
				// Размеры слайма уже включают scale (getDimensions масштабируется самой игрой).
				spots.add(new HeadSpot(base.add(0.0, living.getDimensions(living.getPose()).height() * 0.5, 0.0), living.getDimensions(living.getPose()).width() * 0.85));
			} else {
				// getDimensions() уже включает scale, поэтому для обычных мобов сначала делим его,
				// зажимаем в рамки "нормального" размера головы и только потом умножаем обратно —
				// иначе увеличенные/уменьшенные мобы упирались бы в границы clamp.
				double dimHeight = living.getDimensions(living.getPose()).height();
				double headSize;
				if (!isPlayer && NPCSTUDIO_ENTITY_CLASS.equals(entity.getClass().getName())) {
					// NPC из NPC Studio можно масштабировать как угодно — не зажимаем размер в узкие рамки.
					headSize = Mth.clamp(dimHeight * 0.27, 0.03, 4.0);
				} else if (isPlayer) {
					headSize = 0.47 * scale;
				} else {
					headSize = Mth.clamp(dimHeight / scale * 0.28, 0.22, 0.65) * scale;
				}
				if (living.isBaby()) {
					headSize *= 1.4;
				}
				// В плавании/полёте хитбокс низкий (0.6), а модель повёрнута вокруг ног: берём высоту
				// головы у стоящей модели и дальше сами поворачиваем её (см. poseTransform).
				double eye = pose != null && pose.standingEye()
						? living.getEyeHeight(Pose.STANDING)
						: living.getEyeHeight(living.getPose());
				spots.add(new HeadSpot(place(base, pose, fx, fz, rx, rz, 0.0, 0.0, eye), headSize));
			}

			if (cfg.onlyFront) {
				double thresholdDot = Math.cos(Math.toRadians(angleDeg));
				double hy = Math.toRadians(living.getYHeadRot());
				Vec3 facing = new Vec3(-Math.sin(hy), 0.0, Math.cos(hy));
				// forward < 0 в mob_heads.json — голова у модели сзади (наутилус): "лицо" смотрит
				// против направления сущности, поэтому проверку направления разворачиваем.
				if (spec != null && spec.forward < 0f) {
					facing = facing.scale(-1.0);
				}
				Vec3 toCam = new Vec3(camPos.x - base.x, 0.0, camPos.z - base.z);
				if (toCam.lengthSqr() > 1.0E-6) {
					toCam = toCam.normalize();
					if (facing.dot(toCam) < thresholdDot) {
						continue;
					}
				}
			}

			int imageIndex = 0;
			if (mode == MODE_IMAGE) {
				imageIndex = namedImage >= 0 && namedImage < imageCount
						? namedImage
						: Math.floorMod(entity.getUUID().hashCode() ^ shuffleMix, imageCount);
			}

			for (HeadSpot spot : spots) {
				double dist = camPos.distanceTo(spot.pos());
				if (dist > cfg.maxDistance) {
					continue;
				}

				double worldW = spot.size() * 1.25 * (cfg.scalePercent / 100.0) * (cfg.widthPercent / 100.0);
				double worldH = spot.size() * 1.25 * (cfg.scalePercent / 100.0) * (cfg.heightPercent / 100.0);

				double[] p = projector.project(spot.pos().subtract(camPos), worldW, worldH);
				if (p == null) {
					continue;
				}
				double cx = p[0];
				double cy = p[1];
				double pw = p[2];
				double ph = p[3];
				if (pw < 2.0 || ph < 2.0 || cx + pw < 0 || cy + ph < 0 || cx - pw > w || cy - ph > h) {
					continue;
				}

				if (isBlocked(world, camPos, spot.pos(), client.player)) {
					continue;
				}

				float pwR = Math.max(2f, Math.round(pw));
				float phR = Math.max(2f, Math.round(ph));
				float x0 = Math.round(cx - pwR / 2.0);
				float y0 = Math.round(cy - phR / 2.0);
				found.add(new Candidate(dist, x0, y0, pwR, phR, imageIndex));
			}
		}

		if (cfg.mobs && NPCSTUDIO_LOADED) {
			collectFrozenNpcHeads(world, camPos, cfg, projector, w, h, mode, imageCount, namedImage, shuffleMix, found);
		}

		if (found.isEmpty()) {
			return;
		}

		found.sort(Comparator.comparingDouble(Candidate::distance));
		if (found.size() > MAX_HEADS) {
			found = found.subList(0, MAX_HEADS);
		}

		drawPass(main, w, h, cfg, found, mode);
	}

	// ---- экспериментальная поддержка "замороженных" NPC из NPC Studio (блок-статуи) ----

	/**
	 * Ищет BlockEntity NPC Studio ("замороженные" NPC, превращённые в блок) в чанках вокруг
	 * камеры и добавляет их как дополнительные кандидаты на замазку. Только для чтения (никаких
	 * изменений в мире), полностью в try/catch — если что-то в структуре класса не совпало с
	 * ожидаемым (например, в будущей версии NPC Studio), просто ничего не добавится, а не упадёт
	 * весь рендер.
	 */
	private static void collectFrozenNpcHeads(ClientLevel world, Vec3 camPos, PixelateConfig cfg,
											  Projector projector, int w, int h, int mode,
											  int imageCount, int namedImage, int shuffleMix,
											  List<Candidate> found) {
		try {
			int cx = Mth.floor(camPos.x) >> 4;
			int cz = Mth.floor(camPos.z) >> 4;
			int radius = (int) Math.ceil(cfg.maxDistance / 16.0) + 1;

			for (int dz = -radius; dz <= radius; dz++) {
				for (int dx = -radius; dx <= radius; dx++) {
					if (!(world.getChunk(cx + dx, cz + dz) instanceof LevelChunk chunk)) {
						continue; // на клиенте getChunk никогда не грузит новый чанк, только отдаёт уже полученный
					}
					Map<BlockPos, BlockEntity> blockEntities = chunk.getBlockEntities();
					if (blockEntities.isEmpty()) {
						continue;
					}
					for (BlockEntity be : blockEntities.values()) {
						if (NPCSTUDIO_FROZEN_CLASS.equals(be.getClass().getName())) {
							addFrozenNpcCandidate(be, world, camPos, cfg, projector, w, h,
									mode, imageCount, namedImage, shuffleMix, found);
						}
					}
				}
			}
		} catch (Throwable t) {
			if (!loggedFrozenFailure) {
				loggedFrozenFailure = true;
				LOGGER.warn("[CENSOR] не удалось обработать замороженных NPC из NPC Studio "
						+ "(экспериментальная поддержка, не критично)", t);
			}
		}
	}

	/** Один "замороженный" NPC — через отражение читаем то немногое, что нам нужно. */
	private static void addFrozenNpcCandidate(BlockEntity be, ClientLevel world, Vec3 camPos, PixelateConfig cfg,
											  Projector projector, int w, int h, int mode,
											  int imageCount, int namedImage, int shuffleMix,
											  List<Candidate> found) {
		try {
			Class<?> cls = be.getClass();
			float offX = ((Number) cls.getMethod("getOffsetX").invoke(be)).floatValue();
			float offY = ((Number) cls.getMethod("getOffsetY").invoke(be)).floatValue();
			float offZ = ((Number) cls.getMethod("getOffsetZ").invoke(be)).floatValue();
			float yRot = ((Number) cls.getMethod("getYRotation").invoke(be)).floatValue();

			float height;
			try {
				height = ((Number) cls.getMethod("getPreviewHeight").invoke(be)).floatValue();
			} catch (ReflectiveOperationException e) {
				height = 1.8f; // не нашли геттер — берём примерный рост игрока
			}
			if (height <= 0.05f) {
				return;
			}

			Vec3 base = Vec3.atCenterOf(be.getBlockPos()).add(offX, offY, offZ);
			double headSize = Mth.clamp(height * 0.27, 0.03, 4.0);
			// Точного положения глаз без доступа к позе не узнать — берём грубую оценку.
			Vec3 headPos = base.add(0.0, height * 0.93, 0.0);

			double dist = camPos.distanceTo(headPos);
			if (dist > cfg.maxDistance) {
				return;
			}

			if (cfg.onlyFront) {
				double thresholdDot = Math.cos(Math.toRadians(MobHeads.DEFAULT_ANGLE));
				double hy = Math.toRadians(yRot);
				Vec3 facing = new Vec3(-Math.sin(hy), 0.0, Math.cos(hy));
				Vec3 toCam = new Vec3(camPos.x - base.x, 0.0, camPos.z - base.z);
				if (toCam.lengthSqr() > 1.0E-6) {
					toCam = toCam.normalize();
					if (facing.dot(toCam) < thresholdDot) {
						return;
					}
				}
			}

			double worldW = headSize * 1.25 * (cfg.scalePercent / 100.0) * (cfg.widthPercent / 100.0);
			double worldH = headSize * 1.25 * (cfg.scalePercent / 100.0) * (cfg.heightPercent / 100.0);
			double[] p = projector.project(headPos.subtract(camPos), worldW, worldH);
			if (p == null) {
				return;
			}
			double cx = p[0];
			double cy = p[1];
			double pw = p[2];
			double ph = p[3];
			if (pw < 2.0 || ph < 2.0 || cx + pw < 0 || cy + ph < 0 || cx - pw > w || cy - ph > h) {
				return;
			}

			if (isBlocked(world, camPos, headPos, Minecraft.getInstance().player)) {
				return;
			}

			int imageIndex = 0;
			if (mode == MODE_IMAGE) {
				imageIndex = namedImage >= 0 && namedImage < imageCount
						? namedImage
						: Math.floorMod(be.getBlockPos().hashCode() ^ shuffleMix, imageCount);
			}

			float pwR = Math.max(2f, Math.round(pw));
			float phR = Math.max(2f, Math.round(ph));
			float x0 = Math.round(cx - pwR / 2.0);
			float y0 = Math.round(cy - phR / 2.0);
			found.add(new Candidate(dist, x0, y0, pwR, phR, imageIndex));
		} catch (Throwable ignored) {
			// Не удалось прочитать данные этого конкретного NPC — просто пропускаем его.
		}
	}

	// ---- масштаб, поза, видимость сквозь стекло ----

	/** Блоки, сквозь которые голову видно (стекло, панели, решётки, лёд) — они не прячут квадрат. */
	private static final List<TagKey<Block>> SEE_THROUGH_TAGS = List.of(
			blockTag("minecraft", "impermeable"),
			blockTag("c", "glass_blocks"),
			blockTag("c", "glass_panes"));
	private static final int MAX_SEE_THROUGH_BLOCKS = 16;

	/** Подъём квадрата вверх (в блоках) при полёте на элитрах и при плавании. Правьте здесь. */
	private static final double LIFT_ELYTRA = 0.16;
	private static final double LIFT_SWIM = 0.16;

	private static TagKey<Block> blockTag(String namespace, String path) {
		return TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath(namespace, path));
	}

	private static boolean isSeeThrough(BlockState state) {
		if (state.getBlock() instanceof IronBarsBlock || state.is(Blocks.ICE)) {
			return true;
		}
		for (TagKey<Block> tag : SEE_THROUGH_TAGS) {
			if (state.is(tag)) {
				return true;
			}
		}
		return false;
	}

	/**
	 * true, если голову закрывает непрозрачный блок. Луч идёт от камеры к голове; когда он упирается
	 * в стекло/панель/решётку/лёд, мы проходим этот блок насквозь и продолжаем луч дальше.
	 */
	private static boolean isBlocked(ClientLevel world, Vec3 from, Vec3 to, Entity context) {
		Vec3 total = to.subtract(from);
		double totalLen = total.length();
		if (totalLen < 1.0E-6) {
			return false;
		}
		Vec3 dir = total.scale(1.0 / totalLen);
		Vec3 start = from;
		for (int i = 0; i < MAX_SEE_THROUGH_BLOCKS; i++) {
			BlockHitResult hit = world.clip(new ClipContext(
					start, to,
					ClipContext.Block.COLLIDER,
					ClipContext.Fluid.NONE,
					context));
			if (hit.getType() == HitResult.Type.MISS) {
				return false;
			}
			BlockPos pos = hit.getBlockPos();
			if (!isSeeThrough(world.getBlockState(pos))) {
				return true;
			}
			// Выходим за пределы этого блока и пускаем луч заново.
			Vec3 q = hit.getLocation().add(dir.scale(0.01));
			int guard = 0;
			while (BlockPos.containing(q).equals(pos) && guard++ < 64) {
				q = q.add(dir.scale(0.05));
			}
			if (q.subtract(from).dot(dir) >= totalLen) {
				return false; // голова внутри самого прозрачного блока или сразу за ним
			}
			start = q;
		}
		return true;
	}

	/** Значение атрибута scale (1.0 = обычный размер). Для сущностей без атрибута — 1.0. */
	private static double entityScale(LivingEntity living) {
		try {
			double s = living.getAttributeValue(Attributes.SCALE);
			return Mth.clamp(s, 0.0625, 16.0);
		} catch (Throwable t) {
			return 1.0;
		}
	}

	/**
	 * Поворот модели вокруг оси X, который игра применяет в рендерере для необычных поз.
	 * Углы и точки вращения повторяют AvatarRenderer/DrownedRenderer.setupRotations:
	 *  - полёт на элитрах и риптайд: тело вытянуто вдоль взгляда, вращение вокруг ног;
	 *  - плавание игрока: то же, плюс сдвиг модели (0, -1, 0.3) в повёрнутых осях;
	 *  - утопленник: вращение вокруг центра хитбокса на (-10 - pitch) градусов.
	 * Вычисления в осях (вверх, вперёд); внутри формулы z = -вперёд, как в локальных осях модели.
	 *
	 * @param pivotY      высота точки вращения над ногами (в блоках)
	 * @param tY          сдвиг модели по вертикали после вращения (уже с учётом scale)
	 * @param tZl         сдвиг модели по локальной оси Z после вращения (уже с учётом scale)
	 * @param standingEye true — высоту головы брать у стоящей модели (хитбокс в этих позах не её)
	 * @param worldUp     дополнительный подъём квадрата строго вверх в мире (после поворота), в блоках
	 */
	private record PoseXform(double angleRad, double pivotY, double tY, double tZl, boolean standingEye, double worldUp) {
		/** Преобразует смещение головы (вверх, вперёд) из стоячей позы в текущую. */
		double[] apply(double up, double forward) {
			double y = up - pivotY + tY;
			double zl = -forward + tZl;
			double c = Math.cos(angleRad);
			double s = Math.sin(angleRad);
			double y2 = y * c - zl * s;
			double zl2 = y * s + zl * c;
			return new double[]{pivotY + y2 + worldUp, -zl2};
		}
	}

	private static PoseXform poseTransform(LivingEntity living, EntityType<?> type, boolean isPlayer, float tickDelta) {
		float xRot = living.getViewXRot(tickDelta);
		if (isPlayer) {
			if (living.isAutoSpinAttack()) {
				return new PoseXform(Math.toRadians(-90.0 - xRot), 0.0, 0.0, 0.0, true, 0.0);
			}
			if (living.isFallFlying()) {
				float t = living.getFallFlyingTicks() + tickDelta;
				double k = Mth.clamp(t * t / 100.0F, 0.0F, 1.0F);
				return new PoseXform(Math.toRadians(k * (-90.0 - xRot)), 0.0, 0.0, 0.0, true, LIFT_ELYTRA);
			}
			float swim = living.getSwimAmount(tickDelta);
			if (swim > 0f) {
				double target = living.isInWater() ? -90.0 - xRot : -90.0;
				boolean visual = living.isVisuallySwimming();
				double scale = entityScale(living);
				return new PoseXform(Math.toRadians(swim * target), 0.0,
						visual ? -scale : 0.0, visual ? 0.3 * scale : 0.0, true, LIFT_SWIM * Math.min(1.0, swim * 4.0));
			}
			return null;
		}
		if (type == EntityTypes.DROWNED) {
			float swim = living.getSwimAmount(tickDelta);
			if (swim > 0f) {
				return new PoseXform(Math.toRadians(swim * (-10.0 - xRot)),
						living.getBbHeight() / 2.0, 0.0, 0.0, false, 0.0);
			}
		}
		return null;
	}

	/** Точка в мире: смещение от ног (вперёд по телу / вбок / вверх) с учётом позы. */
	private static Vec3 place(Vec3 base, PoseXform pose, double fx, double fz, double rx, double rz,
							  double forward, double side, double up) {
		if (pose != null) {
			double[] r = pose.apply(up, forward);
			up = r[0];
			forward = r[1];
		}
		return base.add(fx * forward + rx * side, up, fz * forward + rz * side);
	}

	/** Вызов метода без аргументов через отражение; при любой ошибке возвращает null. */
	/** Кэш найденных методов анимации поедания травы по классам (NO_METHOD — у класса такого метода нет). */
	private static final java.util.Map<Class<?>, java.lang.reflect.Method> SHEEP_EAT_METHODS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.util.Map<Class<?>, java.lang.reflect.Method> HORSE_EAT_METHODS = new java.util.concurrent.ConcurrentHashMap<>();
	private static final java.lang.reflect.Method NO_METHOD;
	private static final double[] NO_OFFSET = {0.0, 0.0};

	static {
		try {
			NO_METHOD = Object.class.getMethod("hashCode");
		} catch (NoSuchMethodException e) {
			throw new ExceptionInInitializerError(e);
		}
	}

	private static java.lang.reflect.Method findFloatMethod(
			java.util.Map<Class<?>, java.lang.reflect.Method> cache, Class<?> c, String name) {
		return cache.computeIfAbsent(c, k -> {
			try {
				return k.getMethod(name, float.class);
			} catch (Throwable t) {
				return NO_METHOD;
			}
		});
	}

	private static double invokeFloat(java.lang.reflect.Method m, Object target, float arg) {
		try {
			Object r = m.invoke(target, arg);
			return r instanceof Number n ? n.doubleValue() : 0.0;
		} catch (Throwable t) {
			return 0.0;
		}
	}

	/**
	 * Смещение лица {вперёд, вверх} в блоках (для взрослого и scale = 1) от анимации поедания травы.
	 * Методы вызываются через отражение и только если они есть у класса сущности, поэтому знать
	 * Java-классы животных не нужно. Формулы взяты из моделей игры 26.3:
	 *  - овца (getHeadEatPositionScale): голова опускается на 9 пикселей модели;
	 *  - лошадь, осёл, мул (getEatAnim): голова поворачивается с 30° до 125° вокруг шеи и
	 *    дополнительно опускается на 7 пикселей.
	 */
	private static double[] eatHeadOffset(LivingEntity living, EntityType<?> type, float tickDelta) {
		Class<?> c = living.getClass();
		// getEatAnim есть у всех AbstractHorse (в т.ч. верблюд, хаск, лама), но анимации поедания
		// травы у них нет — применяем только к лошади, ослу и мулу (и овце по своему методу).
		boolean horseLike = isEatingHorse(type);
		java.lang.reflect.Method sheepM = findFloatMethod(SHEEP_EAT_METHODS, c, "getHeadEatPositionScale");
		if (sheepM != NO_METHOD) {
			double v = Mth.clamp(invokeFloat(sheepM, living, tickDelta), 0.0, 1.0);
			return v > 0.0 ? new double[]{0.0, -v * 9.0 / 16.0} : NO_OFFSET;
		}
		java.lang.reflect.Method horseM = horseLike ? findFloatMethod(HORSE_EAT_METHODS, c, "getEatAnim") : NO_METHOD;
		if (horseM != NO_METHOD) {
			double e = Mth.clamp(invokeFloat(horseM, living, tickDelta), 0.0, 1.0);
			if (e <= 0.0) {
				return NO_OFFSET;
			}
			// Центр головы относительно шеи в пикселях модели (вверх, вперёд) и наклон головы.
			final double u0 = 8.5;
			final double f0 = 2.0;
			double thRest = Math.toRadians(30.0);
			double th = thRest * (1.0 - e) + Math.toRadians(125.0) * e;
			double fwd = f0 * Math.cos(th) + u0 * Math.sin(th);
			double up = u0 * Math.cos(th) - f0 * Math.sin(th) - 7.0 * e;
			double fwd0 = f0 * Math.cos(thRest) + u0 * Math.sin(thRest);
			double up0 = u0 * Math.cos(thRest) - f0 * Math.sin(thRest);
			// Пиксели модели -> блоки с учётом масштаба модели у рендерера.
			Identifier id = net.minecraft.core.registries.BuiltInRegistries.ENTITY_TYPE.getKey(type);
			String path = id != null ? id.getPath() : "";
			double modelScale = "horse".equals(path) ? 1.1 : "donkey".equals(path) ? 0.87 : "mule".equals(path) ? 0.92 : 1.0;
			double k = modelScale / 16.0;
			return new double[]{(fwd - fwd0) * k, (up - up0) * k};
		}
		return NO_OFFSET;
	}

	/** Кэш: тип сущности -> ключ без "minecraft:" (чтобы не лезть в реестр каждый кадр). */
	private static final Map<EntityType<?>, String> TYPE_KEYS = new java.util.IdentityHashMap<>();

	private static String typeKey(EntityType<?> type) {
		return TYPE_KEYS.computeIfAbsent(type, MobLists::key);
	}

	/** Доли записи лица {forward, up}, на которых находится основание шеи, либо null, если шеи нет. Подстройка здесь. */
	private static final double[] NECK_CAMEL = {0.70, 0.77};
	private static final double[] NECK_LLAMA = {0.55, 0.85};

	private static double[] neckPivot(EntityType<?> type) {
		return switch (typeKey(type)) {
			case "camel", "camel_husk" -> NECK_CAMEL;
			case "llama", "trader_llama" -> NECK_LLAMA;
			default -> null;
		};
	}

	private static boolean isEatingHorse(EntityType<?> type) {
		String k = typeKey(type);
		return "horse".equals(k) || "donkey".equals(k) || "mule".equals(k);
	}

	/**
	 * Положение лица на длинной шее (верблюд, лама) {вперёд, вбок, вверх} в блоках для scale = 1 с учётом
	 * поворота головы относительно тела и наклона вверх/вниз. Вектор от основания шеи до лица берётся из
	 * записи mob_heads.json (работает и для детёныша), затем поворачивается по тангажу, затем по рысканию.
	 * Положительный поворот головы уводит лицо в -вбок (ось та же, что в place()).
	 */
	private static double[] neckHeadSwivel(LivingEntity living, MobHeads.Spec spec, double neckF, double neckU,
										   double bodyYawRad, float tickDelta) {
		double pivotF = spec.forward * neckF;
		double pivotU = spec.up * neckU;
		double a = spec.forward - pivotF;
		double u = spec.up - pivotU;

		double pitch = Math.toRadians(Mth.clamp(Mth.lerp(tickDelta, living.xRotO, living.getXRot()), -45f, 45f));
		double a1 = a * Math.cos(pitch) + u * Math.sin(pitch);
		double u1 = u * Math.cos(pitch) - a * Math.sin(pitch);

		double headYaw = Mth.rotLerp(tickDelta, living.yHeadRotO, living.yHeadRot);
		double bodyYawDeg = Math.toDegrees(bodyYawRad);
		double net = Mth.wrapDegrees(headYaw - bodyYawDeg);
		double th = Math.toRadians(Mth.clamp(net, -90.0, 90.0));
		double f2 = a1 * Math.cos(th);
		double s2 = -a1 * Math.sin(th);
		return new double[]{pivotF + f2, s2, pivotU + u1};
	}

	private static Object callNoArg(Object target, String method) {
		try {
			return target.getClass().getMethod(method).invoke(target);
		} catch (Throwable t) {
			return null;
		}
	}

	private static void drawPass(RenderTarget main, int w, int h, PixelateConfig cfg,
								 List<Candidate> heads, int mode) {
		if (scratch == null) {
			scratch = new TextureTarget("headpixelate_scratch", w, h, GpuFormat.RGBA8_UNORM, null);
		} else if (scratch.width != w || scratch.height != h) {
			scratch.resize(w, h);
		}

		GpuDevice device = RenderSystem.getDevice();
		CommandEncoder encoder = device.createCommandEncoder();

		if (mode != MODE_SOLID) {
			encoder.copyTextureToTexture(main.getColorTexture(), scratch.getColorTexture(), 0, 0, 0, 0, 0, w, h);
		}

		DynamicTexture atlas = mode == MODE_IMAGE ? CustomImages.texture() : null;

		try (MemoryStack stack = MemoryStack.stackPush()) {
			Std140Builder builder = Std140Builder.onStack(stack, 3 * 16 + MAX_HEADS * 16 * 2);
			builder.putVec4(heads.size(), cfg.cells, mode, 0f);
			builder.putVec4(cfg.colorR / 255f, cfg.colorG / 255f, cfg.colorB / 255f, 1f);
			builder.putVec4(CustomImages.columns(), CustomImages.cellSize(), 0f, 0f);
			for (int i = 0; i < MAX_HEADS; i++) {
				if (i < heads.size()) {
					Candidate c = heads.get(i);
					builder.putVec4(c.x(), c.y(), c.w(), c.h());
				} else {
					builder.putVec4(0f, 0f, 0f, 0f);
				}
			}
			for (int i = 0; i < MAX_HEADS; i++) {
				builder.putVec4(i < heads.size() ? heads.get(i).imageIndex() : 0f, 0f, 0f, 0f);
			}
			ByteBuffer data = builder.get();

			try (GpuBuffer ubo = device.createBuffer(() -> "censor data", GpuBuffer.USAGE_UNIFORM, data);
				 RenderPass pass = encoder.createRenderPass(
						 () -> "censor pass", main.getColorTextureView(), Optional.empty())) {
				pass.setPipeline(RenderSystem.getCompiledPipeline(pipeline));
				GpuSampler nearest = RenderSystem.getSamplerCache().getClampToEdge(FilterMode.NEAREST);
				pass.setUniform("InSampler", scratch.getColorTextureView(), nearest);
				pass.setUniform("ImageAtlas",
						atlas != null ? atlas.getTextureView() : scratch.getColorTextureView(), nearest);
				pass.setUniform("PixelateData", ubo);
				pass.draw(3, 1, 0, 0);
			}
		}
	}
}
