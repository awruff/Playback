package org.polyfrost.keyframe.standalone.mixin;

//? if >=1.21.11 {
//? if <26.4
//import java.util.concurrent.atomic.AtomicBoolean;
import net.minecraft.client.renderer.chunk.SectionRenderDispatcher;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

//? if >=26.2 {
@Mixin(SectionRenderDispatcher.RenderSection.SectionTask.class)
//?} else
/*@Mixin(SectionRenderDispatcher.RenderSection.CompileTask.class)*/
public interface Mixin_SectionTask_Export {
	//? if >=26.4 {
	@Accessor("isCompleted")
	boolean keyframe$getIsCompleted();

	@Accessor("isCompleted")
	void keyframe$setIsCompleted(boolean completed);

	@Accessor("isCancelled")
	boolean keyframe$getIsCancelled();
	//?} else {
	/*@Accessor("isCompleted")
	AtomicBoolean keyframe$getIsCompleted();

	@Accessor("isCancelled")
	AtomicBoolean keyframe$getIsCancelled();
	*///?}
}
//?}
