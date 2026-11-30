package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import org.polyfrost.keyframe.standalone.export.Export;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.polyfrost.polyblur.client.blur.FrameClock", remap = false)
abstract class Mixin_FrameClock_PolyBlur {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true, require = 0)
	private static void keyframe$holdWhileWaiting(CallbackInfo ci) {
		if (Export.discardsFrame()) ci.cancel();
	}

	@ModifyExpressionValue(method = "tick", at = @At(value = "INVOKE", target = "Ljava/lang/System;nanoTime()J"), require = 0)
	private static long keyframe$exportClock(long nanos) {
		return Export.nanos();
	}
}
