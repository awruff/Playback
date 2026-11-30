package org.polyfrost.keyframe.standalone.mixin;

import com.bawnorton.mixinsquared.TargetHandler;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.gui.screens.Screen;
//? if >=26.3 {
import net.minecraft.client.renderer.FirstPersonHandsAndItemsRenderer;
//?} else
/*import net.minecraft.client.renderer.ItemInHandRenderer;*/
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.polyfrost.keyframe.standalone.playback.ScreenReplay;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

//? if >=26.3 {
@Mixin(FirstPersonHandsAndItemsRenderer.class)
//?} else
/*@Mixin(ItemInHandRenderer.class)*/
abstract class Mixin_FirstPersonItemPositions_OverflowAnimations {
	//? if >=26.3 {
	@TargetHandler(
		mixin = "org.polyfrost.overflowanimations.mixins.v1.rendering.items.MixinFirstPersonHandsAndItemsRenderer_FirstPersonItemPositions",
		name = "overflowanimations$fixDoubleBlockingVisual$itemUsageVisualInGUI"
	)
	//?} else {
	/*@TargetHandler(
		mixin = "org.polyfrost.overflowanimations.mixins.v1.rendering.items.MixinItemInHandRenderer_FirstPersonItemPositions",
		name = "overflowanimations$fixDoubleBlockingVisual$itemUsageVisualInGUI"
	)
	*///?}
	//? if >=26.2 {
	@ModifyExpressionValue(
		method = "@MixinSquared:Handler",
		at = @At(value = "INVOKE", target = "Lnet/minecraft/client/gui/Gui;screen()Lnet/minecraft/client/gui/screens/Screen;"),
		require = 0
	)
	//?} else {
	/*@ModifyExpressionValue(
		method = "@MixinSquared:Handler",
		at = @At(value = "FIELD", target = "Lnet/minecraft/client/Minecraft;screen:Lnet/minecraft/client/gui/screens/Screen;"),
		require = 0
	)
	*///?}
	private Screen keyframe$recordedScreen(Screen screen) {
		return Keyframe.INSTANCE.getPreviewing() ? ScreenReplay.INSTANCE.getPreviewed() : screen;
	}
}
