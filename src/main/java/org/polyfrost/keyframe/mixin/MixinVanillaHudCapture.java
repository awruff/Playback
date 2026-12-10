package org.polyfrost.keyframe.mixin;

import org.polyfrost.keyframe.ui.ScreenCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Pseudo
@Mixin(targets = "org.polyfrost.vanillahud.render.HudCapture", remap = false)
public abstract class MixinVanillaHudCapture {

    @Inject(method = {"sprite", "texture", "tiled", "fill", "item", "text"}, at = @At("HEAD"), cancellable = true, require = 0)
    private static void keyframe$passThroughDryRun(CallbackInfoReturnable<Boolean> cir) {
        if (ScreenCapture.dryRun) {
            cir.setReturnValue(false);
        }
    }

}
