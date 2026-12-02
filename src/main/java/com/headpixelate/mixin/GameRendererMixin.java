package com.headpixelate.mixin;

import com.headpixelate.render.HeadPixelator;
import net.minecraft.client.renderer.GameRenderer;
import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * priority = 2000: наша вставка в TAIL срабатывает как можно позже относительно других модов
 * (например Iris), чтобы квадрат рисовался поверх готового кадра мира.
 *
 * 26.1: метод GameRenderer#getFov удалён (FOV теперь в Camera#getFov), поэтому его перехват убран —
 * из-за него мод падал при запуске (defaultRequire = 1).
 */
@Mixin(value = GameRenderer.class, priority = 2000)
public abstract class GameRendererMixin {

	/** Начало кадра мира: сбрасываем перехваченные значения. */
	@Inject(method = "renderLevel()V", at = @At("HEAD"))
	private void headpixelate$begin(CallbackInfo ci) {
		HeadPixelator.beginFrame();
	}

	/**
	 * Итоговая матрица проекции мира (уже с покачиванием камеры, наклоном при уроне и эффектом тошноты)
	 * отдаётся в ProjectionMatrixBuffer. В 26.1 она больше не передаётся в LevelRenderer#renderLevel
	 * как Matrix4f, поэтому берём её здесь.
	 */
	@ModifyArg(method = "renderLevel()V",
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/ProjectionMatrixBuffer;getBuffer(Lorg/joml/Matrix4f;)Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;"),
			require = 0)
	private Matrix4f headpixelate$captureProjection(Matrix4f projection) {
		HeadPixelator.captureMatrix(0, projection);
		return projection;
	}

	/** Мир и рука уже нарисованы в главный фреймбуфер, HUD ещё нет. */
	@Inject(method = "renderLevel()V", at = @At("TAIL"))
	private void headpixelate$end(CallbackInfo ci) {
		HeadPixelator.render((GameRenderer) (Object) this);
	}
}
