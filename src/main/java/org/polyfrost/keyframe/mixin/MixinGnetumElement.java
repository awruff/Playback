package org.polyfrost.keyframe.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.polyfrost.keyframe.ui.ScreenCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "me.decce.gnetum.CachedElement", remap = false)
public abstract class MixinGnetumElement {

    @Inject(method = "begin", at = @At("HEAD"), require = 0)
    private void keyframe$beginElement(CallbackInfo ci) {
        ScreenCapture.beginElement(this);
    }

    @Inject(method = "end", at = @At("HEAD"), require = 0)
    private void keyframe$endElement(CallbackInfo ci) {
        ScreenCapture.endElement(this);
    }

    @ModifyReturnValue(method = "shouldRender", at = @At("RETURN"), require = 0)
    private boolean keyframe$replaySkippedElement(boolean render) {
        if (!render) {
            ScreenCapture.replayElement(this);
        }
        return render;
    }

}
