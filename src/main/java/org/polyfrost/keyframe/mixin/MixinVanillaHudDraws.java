package org.polyfrost.keyframe.mixin;

//? if 1.21.11 {
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.mojang.renderpearl.api.pipeline.RenderPipeline;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.resources.Identifier;
import net.minecraft.util.FormattedCharSequence;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;
import org.polyfrost.keyframe.ui.ScreenCapture;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(value = GuiGraphicsExtractor.class, priority = 2000)
public abstract class MixinVanillaHudDraws {

    @WrapMethod(method = "blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIII)V", require = 0)
    private void keyframe$sprite(RenderPipeline pipeline, TextureAtlasSprite sprite, int x, int y, int w, int h, int color, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(pipeline, sprite, x, y, w, h, color));
    }

    @WrapMethod(method = "blitSprite(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/client/renderer/texture/TextureAtlasSprite;IIIIIIIII)V", require = 0)
    private void keyframe$spritePart(RenderPipeline pipeline, TextureAtlasSprite sprite, int texW, int texH, int u, int v, int x, int y, int w, int h, int color, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(pipeline, sprite, texW, texH, u, v, x, y, w, h, color));
    }

    @WrapMethod(method = "innerBlit(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;Lnet/minecraft/resources/Identifier;IIIIFFFFI)V", require = 0)
    private void keyframe$texture(RenderPipeline pipeline, Identifier id, int x0, int x1, int y0, int y1, float u0, float u1, float v0, float v1, int color, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(pipeline, id, x0, x1, y0, y1, u0, u1, v0, v1, color));
    }

    @WrapMethod(method = "fill(Lcom/mojang/renderpearl/api/pipeline/RenderPipeline;IIIII)V", require = 0)
    private void keyframe$fill(RenderPipeline pipeline, int x0, int y0, int x1, int y1, int color, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(pipeline, x0, y0, x1, y1, color));
    }

    @WrapMethod(method = "item(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/level/Level;Lnet/minecraft/world/item/ItemStack;III)V", require = 0)
    private void keyframe$item(@Nullable LivingEntity owner, @Nullable Level level, ItemStack stack, int x, int y, int seed, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(owner, level, stack, x, y, seed));
    }

    @WrapMethod(method = "text(Lnet/minecraft/client/gui/Font;Ljava/lang/String;IIIZ)V", require = 0)
    private void keyframe$string(Font font, @Nullable String text, int x, int y, int color, boolean shadow, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(font, text, x, y, color, shadow));
    }

    @WrapMethod(method = "text(Lnet/minecraft/client/gui/Font;Lnet/minecraft/util/FormattedCharSequence;IIIZ)V", require = 0)
    private void keyframe$sequence(Font font, FormattedCharSequence text, int x, int y, int color, boolean shadow, Operation<Void> original) {
        ScreenCapture.dryRun(() -> original.call(font, text, x, y, color, shadow));
    }

    @Inject(method = "submitTiledBlit", at = @At("HEAD"), cancellable = true, require = 0)
    private void keyframe$dropTiledDryRun(CallbackInfo ci) {
        if (ScreenCapture.dryRun) {
            ci.cancel();
        }
    }

}
//?}
