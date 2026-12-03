package org.polyfrost.keyframe.standalone.mixin.ornithe;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import net.minecraft.client.gui.chat.ChatGui;
import net.minecraft.text.Text;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.handler.ClientPlayNetworkHandler;
import net.minecraft.network.packet.s2c.play.ChatMessageS2CPacket;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPlayNetworkHandler.class)
abstract class Mixin_ClientPlayNetworkHandler_Chat {
	@Unique
	private static final byte ACTION_BAR = 2;

	// Runs without other mods' injections on purpose, so chat mods don't react to replayed messages.
	@WrapMethod(method = "handleChatMessage")
	private void keyframe$muteReplayedChat(ChatMessageS2CPacket packet, Operation<Void> original) {
		if (!Keyframe.INSTANCE.getMutesChatEvents()) {
			original.call(packet);
			return;
		}
		Minecraft minecraft = Minecraft.getInstance();
		if (packet.getType() == ACTION_BAR) minecraft.gui.setOverlayMessage(packet.getMessage(), false);
		else Keyframe.INSTANCE.addServerChat(() -> minecraft.gui.getChat().addMessage(packet.getMessage()));
	}

	@WrapOperation(method = "handleChatMessage", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/chat/ChatGui;addMessage(Lnet/minecraft/text/Text;)V"))
	private void keyframe$markServerChat(ChatGui chat, Text message, Operation<Void> original) {
		Keyframe.INSTANCE.addServerChat(() -> original.call(chat, message));
	}
}
