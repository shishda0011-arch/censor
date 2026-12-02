package com.headpixelate.mixin;

import com.headpixelate.render.HeadPixelator;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.state.level.CameraRenderState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Перехватывает матрицу вида (поворот камеры), с которой игра рисует мир.
 * 26.3: LevelRenderer#render больше не принимает матрицу вида отдельным аргументом —
 * берём её из CameraRenderState.viewRotationMatrix (раньше передавалась именно она).
 * Проекцию берём в GameRendererMixin.
 */
@Mixin(LevelRenderer.class)
public abstract class WorldRendererMixin {

	@ModifyVariable(method = "render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/renderpearl/api/buffers/GpuBufferSlice;Lorg/joml/Vector4f;ZZ)V",
			at = @At("HEAD"), argsOnly = true, ordinal = 0, require = 0)
	private CameraRenderState headpixelate$viewMatrix(CameraRenderState camera) {
		if (camera != null && camera.viewRotationMatrix != null) {
			HeadPixelator.captureMatrix(1, camera.viewRotationMatrix);
		}
		return camera;
	}
}
