package org.polyfrost.keyframe.standalone.mixin.ornithe;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import com.llamalad7.mixinextras.injector.v2.WrapWithCondition;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.text.Text;
import org.apache.logging.log4j.Logger;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.polyfrost.keyframe.standalone.playback.ScreenReplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ChatGui.class)
abstract class Mixin_ChatGui_Replay {
	@Inject(method = "addMessage(Lnet/minecraft/text/Text;IIZ)V", at = @At("HEAD"), cancellable = true)
	private void keyframe$dropLiveChat(Text text, int id, int ticks, boolean refresh, CallbackInfo ci) {
		if (!refresh && !Keyframe.INSTANCE.acceptsChat(text, id)) ci.cancel();
	}

	@WrapWithCondition(method = "addMessage(Lnet/minecraft/text/Text;I)V", at = @At(value = "INVOKE", target = "Lorg/apache/logging/log4j/Logger;info(Ljava/lang/String;)V", remap = false))
	private boolean keyframe$skipReplayLog(Logger logger, String message) {
		return !Keyframe.INSTANCE.getActive();
	}

	@ModifyReturnValue(method = "isChatFocused", at = @At("RETURN"))
	private boolean keyframe$focusPreviewedChat(boolean focused) {
		return focused || ScreenReplay.INSTANCE.previewsChat();
	}
}
