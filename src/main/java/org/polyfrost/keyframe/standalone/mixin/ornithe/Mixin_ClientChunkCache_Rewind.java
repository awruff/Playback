package org.polyfrost.keyframe.standalone.mixin.ornithe;

import net.minecraft.client.world.chunk.ClientChunkCache;
import net.minecraft.world.chunk.WorldChunk;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import java.util.List;

@Mixin(ClientChunkCache.class)
public interface Mixin_ClientChunkCache_Rewind {
	@Accessor("chunks")
	List<WorldChunk> keyframe$getChunks();
}
