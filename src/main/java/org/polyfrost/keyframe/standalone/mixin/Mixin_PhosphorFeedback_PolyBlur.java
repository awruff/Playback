package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import org.polyfrost.keyframe.standalone.export.Export;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

@Pseudo
@Mixin(targets = "org.polyfrost.polyblur.client.blur.PhosphorFeedback", remap = false)
abstract class Mixin_PhosphorFeedback_PolyBlur {
	private static final double REF_FPS = 240.0;

	@ModifyReturnValue(method = "of", at = @At("RETURN"), require = 0)
	private static float keyframe$perExportFrame(float feedback) {
		int fps = Export.fps();
		return fps > 0 ? (float) Math.pow(feedback, REF_FPS / fps) : feedback;
	}
}
