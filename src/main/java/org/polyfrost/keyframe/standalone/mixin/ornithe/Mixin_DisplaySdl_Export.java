package org.polyfrost.keyframe.standalone.mixin.ornithe;

import com.llamalad7.mixinextras.injector.ModifyReturnValue;
import net.minecraft.client.Minecraft;
import org.polyfrost.keyframe.standalone.export.Export;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;

// OneConfig sizes and blits its HUD target from the SDL framebuffer, which is smaller than the export frame in windowed mode
@Pseudo
@Mixin(targets = "pl.tomgirl.pylon.window.DisplaySdl", remap = false)
abstract class Mixin_DisplaySdl_Export {
	@ModifyReturnValue(method = "getWidth", at = @At("RETURN"), require = 0)
	private int keyframe$exportWidth(int width) {
		return Export.getActive() ? Minecraft.getInstance().width : width;
	}

	@ModifyReturnValue(method = "getHeight", at = @At("RETURN"), require = 0)
	private int keyframe$exportHeight(int height) {
		return Export.getActive() ? Minecraft.getInstance().height : height;
	}
}
