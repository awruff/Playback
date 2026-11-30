package org.polyfrost.keyframe.standalone.mixin.ornithe;

import net.minecraft.client.gui.screen.menu.GameMenuScreen;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.widget.ButtonWidget;
import org.polyfrost.keyframe.standalone.recording.Recorder;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(GameMenuScreen.class)
abstract class Mixin_GameMenuScreen_Recording extends Screen {
	@Unique
	private static final int RECORD_BUTTON = 0x4B47;

	@Inject(method = "init", at = @At("TAIL"))
	private void keyframe$addRecordButton(CallbackInfo ci) {
		if (!Recorder.INSTANCE.getWriting()) return;
		this.buttons.add(new ButtonWidget(RECORD_BUTTON, 4, 4, 100, 20, Recorder.INSTANCE.getRecording() ? "Stop Recording" : "Start Recording"));
	}

	@Inject(method = "buttonClicked", at = @At("HEAD"))
	private void keyframe$toggleRecording(ButtonWidget button, CallbackInfo ci) {
		if (button.id != RECORD_BUTTON) return;
		Recorder.INSTANCE.toggle();
		this.minecraft.openScreen(null);
	}
}
