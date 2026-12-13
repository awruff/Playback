package org.polyfrost.keyframe.mixin.compat;

import org.polyfrost.keyframe.compat.ChattingCompat;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.polyfrost.chatting.Chatting", remap = false)
public abstract class MixinChatting implements ChattingCompat.Peek {

    @Shadow
    public abstract boolean getPeeking();

    @Shadow
    public abstract void setPeeking(boolean peeking);

    @Inject(method = "<init>", at = @At("RETURN"))
    private void keyframe$share(CallbackInfo ci) {
        ChattingCompat.chatting = this;
    }

    @Override
    public boolean keyframe$peeking() {
        return getPeeking();
    }

    @Override
    public void keyframe$setPeeking(boolean peeking) {
        setPeeking(peeking);
    }

}
