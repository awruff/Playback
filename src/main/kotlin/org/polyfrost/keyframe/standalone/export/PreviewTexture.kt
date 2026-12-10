package org.polyfrost.keyframe.standalone.export

import androidx.compose.ui.geometry.Rect
import com.mojang.blaze3d.systems.RenderSystem
//? if >=1.21.11 {
import com.mojang.renderpearl.api.textures.GpuTexture
import com.mojang.renderpearl.api.textures.GpuTextureView
//?}
import net.minecraft.client.Minecraft
import org.lwjgl.BufferUtils
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL30
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.editor.Crop
import org.polyfrost.keyframe.standalone.editor.Editor
import org.polyfrost.keyframe.standalone.recording.Thumbnails

object PreviewTexture {
	private var texture: GpuTexture? = null
	private var view: GpuTextureView? = null

	internal var bounds: Rect? = null
		private set

	internal var crop = Crop(0f, 1f, 1f)
		private set

	internal fun place(bounds: Rect, crop: Crop) {
		this.bounds = bounds
		this.crop = crop
	}

	@JvmStatic
	fun capture() {
		val texture = texture ?: return
		val source = Minecraft.getInstance().gameRenderer.mainRenderTarget().colorTexture ?: return
		Thumbnails.offer(source)
		if (Editor.frozen) return
		val width = texture.getWidth(0)
		val height = texture.getHeight(0)
		if (source.getWidth(0) != width || source.getHeight(0) != height) return
		RenderSystem.getDevice().createCommandEncoder().copyTextureToTexture(source, texture, 0, 0, 0, 0, 0, width, height)
		makeOpaque(texture)
	}

	private fun makeOpaque(texture: GpuTexture) {
		val id = glTextureId(texture) ?: return
		val previousFramebuffer = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
		val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
		val colorMask = BufferUtils.createIntBuffer(16).also { GL11.glGetIntegerv(GL11.GL_COLOR_WRITEMASK, it) }
		val clearColor = BufferUtils.createFloatBuffer(16).also { GL11.glGetFloatv(GL11.GL_COLOR_CLEAR_VALUE, it) }
		val framebuffer = GL30.glGenFramebuffers()
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, framebuffer)
		GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, id, 0)
		GL11.glDisable(GL11.GL_SCISSOR_TEST)
		GL11.glColorMask(false, false, false, true)
		GL11.glClearColor(0f, 0f, 0f, 1f)
		GL11.glClear(GL11.GL_COLOR_BUFFER_BIT)
		GL11.glClearColor(clearColor.get(0), clearColor.get(1), clearColor.get(2), clearColor.get(3))
		GL11.glColorMask(colorMask.get(0) != 0, colorMask.get(1) != 0, colorMask.get(2) != 0, colorMask.get(3) != 0)
		if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST)
		GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousFramebuffer)
		GL30.glDeleteFramebuffers(framebuffer)
	}

	fun close() {
		view?.close()
		texture?.close()
		view = null
		texture = null
	}

	internal fun target(): GpuTextureView? {
		val source = Minecraft.getInstance().gameRenderer.mainRenderTarget().colorTexture ?: return null
		val width = source.getWidth(0)
		val height = source.getHeight(0)
		if (texture?.getWidth(0) == width && texture?.getHeight(0) == height) return view
		close()
		val device = RenderSystem.getDevice()
		val usage = GpuTexture.USAGE_COPY_DST or GpuTexture.USAGE_TEXTURE_BINDING
		val created = device.createTexture({ "Keyframe editor preview" }, usage, source.format, width, height, 1, 1)
		texture = created
		return device.createTextureView(created).also { view = it }
	}
}
