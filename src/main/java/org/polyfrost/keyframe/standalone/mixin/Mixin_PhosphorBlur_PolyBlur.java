package org.polyfrost.keyframe.standalone.mixin;

import org.polyfrost.keyframe.standalone.export.Export;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = {
	"org.polyfrost.polyblur.client.blur.phosphor.PhosphorBlur",
	"org.polyfrost.polyblur.client.blur.phosphor.HybridHandPhosphor"
}, remap = false)
abstract class Mixin_PhosphorBlur_PolyBlur {
	@Inject(method = "extractRenderState", at = @At("HEAD"), cancellable = true, require = 0)
	private static void keyframe$skipDiscardedFrame(CallbackInfo ci) {
		if (Export.discardsFrame()) ci.cancel();
	}
}
