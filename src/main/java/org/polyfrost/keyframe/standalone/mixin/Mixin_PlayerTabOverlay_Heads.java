package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.components.PlayerTabOverlay;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(PlayerTabOverlay.class)
abstract class Mixin_PlayerTabOverlay_Heads {
	//? if <26.2 {
	/*@ModifyExpressionValue(
		method = "extractRenderState",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/network/Connection;isEncrypted()Z")
	)
	private boolean keyframe$showHeads(boolean encrypted) {
		return encrypted || Keyframe.INSTANCE.getActive();
	}
	*///?}
}
