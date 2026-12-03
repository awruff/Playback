package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.network.chat.ChatType;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

@Mixin(ClientPacketListener.class)
abstract class Mixin_ClientPacketListener_Chat {
	@WrapOperation(method = "handleSystemChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleSystemMessage(Lnet/minecraft/network/chat/Component;Z)V"))
	private void keyframe$muteSystemChat(ChatListener listener, Component message, boolean flag, Operation<Void> original) {
		if (Keyframe.INSTANCE.getMutesChatEvents()) Keyframe.INSTANCE.showSystemChat(message, flag);
		else original.call(listener, message, flag);
	}

	//? if >=26.1 {
	@WrapOperation(method = "handleSystemChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleOverlay(Lnet/minecraft/network/chat/Component;)V"))
	private void keyframe$muteOverlay(ChatListener listener, Component message, Operation<Void> original) {
		if (Keyframe.INSTANCE.getMutesChatEvents()) Keyframe.INSTANCE.showOverlay(message);
		else original.call(listener, message);
	}
	//?}

	@WrapOperation(method = "handlePlayerChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handlePlayerChatMessage(Lnet/minecraft/network/chat/PlayerChatMessage;Lcom/mojang/authlib/GameProfile;Lnet/minecraft/network/chat/ChatType$Bound;)V"))
	private void keyframe$mutePlayerChat(ChatListener listener, PlayerChatMessage message, GameProfile sender, ChatType.Bound bound, Operation<Void> original) {
		if (Keyframe.INSTANCE.getMutesChatEvents()) Keyframe.INSTANCE.showPlayerChat(listener, message, bound);
		else original.call(listener, message, sender, bound);
	}

	@WrapOperation(method = "handleDisguisedChat", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/multiplayer/chat/ChatListener;handleDisguisedChatMessage(Lnet/minecraft/network/chat/Component;Lnet/minecraft/network/chat/ChatType$Bound;)V"))
	private void keyframe$muteDisguisedChat(ChatListener listener, Component message, ChatType.Bound bound, Operation<Void> original) {
		if (Keyframe.INSTANCE.getMutesChatEvents()) Keyframe.INSTANCE.showDisguisedChat(message, bound);
		else original.call(listener, message, bound);
	}
}
