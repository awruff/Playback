package org.polyfrost.keyframe.standalone.mixin.ornithe;

import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import io.netty.channel.ChannelHandlerContext;
import net.minecraft.network.Connection;
import net.minecraft.network.packet.Packet;
import org.polyfrost.keyframe.standalone.playback.PacketTap;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.polyfrost.keyframe.standalone.recording.Recorder;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Connection.class)
abstract class Mixin_Connection_Core {
	@Shadow
	public abstract boolean isLocal();

	// Taps at the handle call, after other mods' HEAD injections, so packets they cancel never reach the recording.
	@Inject(
		method = "channelRead0(Lio/netty/channel/ChannelHandlerContext;Lnet/minecraft/network/packet/Packet;)V",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/network/packet/Packet;handle(Lnet/minecraft/network/handler/PacketHandler;)V")
	)
	private void keyframe$tapHandled(ChannelHandlerContext ctx, Packet packet, CallbackInfo ci) {
		PacketTap.handled(packet, isLocal());
	}

	@Inject(
		method = "handleDisconnection",
		at = @At(value = "FIELD", target = "Lnet/minecraft/network/Connection;disconnected:Z", opcode = Opcodes.PUTFIELD)
	)
	private void keyframe$closeRecording(CallbackInfo ci) {
		Recorder.INSTANCE.close((Connection) (Object) this);
	}

	@WrapMethod(method = "exceptionCaught")
	private void keyframe$logDuringKeyframe(ChannelHandlerContext ctx, Throwable cause, Operation<Void> original) {
		if (Keyframe.INSTANCE.getActive()) {
			Keyframe.INSTANCE.onChannelException(cause);
		} else {
			original.call(ctx, cause);
		}
	}
}
