package org.polyfrost.keyframe.standalone.mixin;

import java.time.Instant;
import net.minecraft.client.multiplayer.chat.ChatListener;
import net.minecraft.client.multiplayer.chat.ChatTrustLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.PlayerChatMessage;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

@Mixin(ChatListener.class)
public interface Mixin_ChatListener_Chat {
	@Invoker("evaluateTrustLevel")
	ChatTrustLevel keyframe$evaluateTrustLevel(PlayerChatMessage message, Component decorated, Instant received);
}
