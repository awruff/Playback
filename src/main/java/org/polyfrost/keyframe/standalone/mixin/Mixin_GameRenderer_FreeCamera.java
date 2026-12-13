package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.renderer.GameRenderer;
import org.polyfrost.keyframe.standalone.playback.FreeCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class Mixin_GameRenderer_FreeCamera {
	//? if >=26.3 {
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "FIELD", target = "Lnet/minecraft/client/renderer/state/level/PlayerRenderState;nauseaEffectIntensity:F"))
	private float keyframe$steadyNausea(float intensity) {
		return FreeCamera.INSTANCE.getCurrent() == null ? intensity : 0f;
	}
	//?} elif >=1.21.11 {
	/*@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/player/LocalPlayer;getEffectBlendFactor(Lnet/minecraft/core/Holder;F)F"))
	private float keyframe$steadyNausea(float intensity) {
		return FreeCamera.INSTANCE.getCurrent() == null ? intensity : 0f;
	}
	*///?} else {
	/*@ModifyExpressionValue(
		method = "renderLevel",
		at = {
			@At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;spinningEffectIntensity:F"),
			@At(value = "FIELD", target = "Lnet/minecraft/client/player/LocalPlayer;oSpinningEffectIntensity:F")
		}
	)
	private float keyframe$steadyNausea(float intensity) {
		return FreeCamera.INSTANCE.getCurrent() == null ? intensity : 0f;
	}
	*///?}
}
