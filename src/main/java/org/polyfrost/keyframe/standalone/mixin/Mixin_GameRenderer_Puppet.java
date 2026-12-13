package org.polyfrost.keyframe.standalone.mixin;

//? if <26.1 {
/*import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.GameRenderer;
import org.polyfrost.keyframe.camera.ViewCapture;
import org.polyfrost.keyframe.standalone.playback.FreeCamera;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(GameRenderer.class)
abstract class Mixin_GameRenderer_Puppet {
	//? if >=1.21.11 {
	@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;getFov(Lnet/minecraft/client/Camera;FZ)F", ordinal = 0))
	private float keyframe$fov(float fov) {
		return ViewCapture.fov(fov);
	}
	//?} else {
	/^@ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;getFov(Lnet/minecraft/client/Camera;FZ)D", ordinal = 0))
	private double keyframe$fov(double fov) {
		return ViewCapture.fov((float) fov);
	}
	^///?}

	@WrapWithCondition(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobHurt(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
	private boolean keyframe$steadyHurt(GameRenderer renderer, PoseStack poseStack, float partialTick) {
		return FreeCamera.INSTANCE.getCurrent() == null;
	}

	@WrapWithCondition(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/GameRenderer;bobView(Lcom/mojang/blaze3d/vertex/PoseStack;F)V"))
	private boolean keyframe$steadyBob(GameRenderer renderer, PoseStack poseStack, float partialTick) {
		return FreeCamera.INSTANCE.getCurrent() == null;
	}
}
*///?}
