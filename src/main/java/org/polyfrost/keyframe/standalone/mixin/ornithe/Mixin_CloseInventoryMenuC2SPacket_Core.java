package org.polyfrost.keyframe.standalone.mixin.ornithe;

import net.minecraft.network.packet.c2s.play.CloseInventoryMenuC2SPacket;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(CloseInventoryMenuC2SPacket.class)
public interface Mixin_CloseInventoryMenuC2SPacket_Core {
	@Accessor("id")
	int keyframe$getId();
}
