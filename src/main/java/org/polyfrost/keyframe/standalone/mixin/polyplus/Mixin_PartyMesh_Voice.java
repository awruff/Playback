package org.polyfrost.keyframe.standalone.mixin.polyplus;

import org.polyfrost.keyframe.standalone.recording.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "org.polyfrost.polyplus.client.party.PartyMesh", remap = false)
abstract class Mixin_PartyMesh_Voice {
	private static final int HEARD = 2;
	private static final int SPOKEN = 3;

	@Inject(method = "mixInto", at = @At("TAIL"), require = 0)
	private void keyframe$recordHeard(short[] out, CallbackInfo ci) {
		Recorder.writeVoice(HEARD, out, true);
	}

	@Inject(method = "onCapture", at = @At("HEAD"), require = 0)
	private void keyframe$recordSpoken(short[] frame, boolean transmit, CallbackInfo ci) {
		if (transmit) Recorder.writeVoice(SPOKEN, frame, false);
	}
}
