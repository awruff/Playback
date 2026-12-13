package org.polyfrost.keyframe.standalone.mixin.ornithe;

import net.minecraft.client.Minecraft;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(Minecraft.class)
public interface Mixin_Minecraft_Camera {
	@Accessor("camera")
	void keyframe$setCamera(Entity camera);
}
