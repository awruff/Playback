package org.polyfrost.keyframe.standalone.recording

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import com.mojang.blaze3d.systems.RenderSystem
//? if >=1.21.8 {
import com.mojang.renderpearl.api.buffers.GpuBuffer
import com.mojang.renderpearl.api.commands.GpuFence
import com.mojang.renderpearl.api.textures.GpuTexture
//?}
import net.minecraft.client.Minecraft
import org.lwjgl.opengl.GL11
import org.lwjgl.opengl.GL12
import org.lwjgl.opengl.GL15
import org.lwjgl.opengl.GL21
import org.lwjgl.opengl.GL30
import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.editor.TICKS_PER_SECOND
import org.polyfrost.keyframe.standalone.export.Export
import org.polyfrost.keyframe.standalone.playback.Keyframe
import org.slf4j.LoggerFactory
import java.awt.image.BufferedImage
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption
import java.util.concurrent.Executors
import javax.imageio.ImageIO
import kotlin.math.abs

private val LOGGER = LoggerFactory.getLogger(Standalone.MOD_ID)

internal const val THUMBNAIL_TICKS = 5 * TICKS_PER_SECOND
private const val THUMBNAIL_HEIGHT = 72
private const val MAX_THUMBNAIL_WIDTH = 160
private const val SAMPLES = 3
private const val MAX_JPEG_BYTES = 1 shl 20

class Thumbnail(val tick: Int, val jpeg: ByteArray)

internal fun decodeThumbnail(payload: ByteArray): Thumbnail? {
	if (payload.size <= Int.SIZE_BYTES) return null
	return Thumbnail(ByteBuffer.wrap(payload).int, payload.copyOfRange(Int.SIZE_BYTES, payload.size))
}

internal fun thumbnailSize(width: Int, height: Int): Pair<Int, Int> =
	minOf(MAX_THUMBNAIL_WIDTH, maxOf(1, width * THUMBNAIL_HEIGHT / maxOf(height, 1))) to THUMBNAIL_HEIGHT

internal fun downscale(pixels: ByteBuffer, width: Int, height: Int, outWidth: Int, outHeight: Int): IntArray {
	val out = IntArray(outWidth * outHeight)
	for (y in 0 until outHeight) for (x in 0 until outWidth) {
		var r = 0
		var g = 0
		var b = 0
		for (sy in 0 until SAMPLES) for (sx in 0 until SAMPLES) {
			val px = ((x * SAMPLES + sx) * width.toLong() / (outWidth * SAMPLES)).toInt()
			val py = height - 1 - ((y * SAMPLES + sy) * height.toLong() / (outHeight * SAMPLES)).toInt()
			val i = (py * width + px) * 4
			r += pixels.get(i).toInt() and 0xFF
			g += pixels.get(i + 1).toInt() and 0xFF
			b += pixels.get(i + 2).toInt() and 0xFF
		}
		val n = SAMPLES * SAMPLES
		out[y * outWidth + x] = (r / n shl 16) or (g / n shl 8) or (b / n)
	}
	return out
}

internal fun thumbnailFile(recording: Path): Path = recording.resolveSibling("${recording.fileName}.thumbs")

internal fun readThumbnails(file: Path): List<Thumbnail> {
	if (!Files.exists(file)) return emptyList()
	val thumbnails = mutableListOf<Thumbnail>()
	try {
		DataInputStream(BufferedInputStream(Files.newInputStream(file))).use { input ->
			while (true) {
				val tick = input.readInt()
				val length = input.readInt()
				if (length !in 1..MAX_JPEG_BYTES) break
				thumbnails += Thumbnail(tick, ByteArray(length).also(input::readFully))
			}
		}
	} catch (_: EOFException) {
	} catch (e: IOException) {
		LOGGER.warn("Could not read thumbnails from {}", file, e)
	}
	return thumbnails
}

internal fun appendThumbnail(file: Path, thumbnail: Thumbnail) {
	DataOutputStream(BufferedOutputStream(Files.newOutputStream(file, StandardOpenOption.CREATE, StandardOpenOption.APPEND))).use {
		it.writeInt(thumbnail.tick)
		it.writeInt(thumbnail.jpeg.size)
		it.write(thumbnail.jpeg)
	}
}

internal fun thumbnailAt(thumbnails: List<Thumbnail>, tick: Int): Thumbnail? {
	val found = thumbnails.binarySearchBy(tick) { it.tick }
	if (found >= 0) return thumbnails[found]
	val nearest = listOfNotNull(thumbnails.getOrNull(-found - 2), thumbnails.getOrNull(-found - 1)).minByOrNull { abs(it.tick - tick) }
	return nearest?.takeIf { abs(it.tick - tick) < THUMBNAIL_TICKS }
}

internal fun thumbnailOrLatest(thumbnails: List<Thumbnail>, tick: Int): Thumbnail? {
	if (thumbnails.isEmpty()) return null
	return thumbnailAt(thumbnails, tick) ?: thumbnails[maxOf(-thumbnails.binarySearchBy(tick) { it.tick } - 2, 0)]
}

// Thumbnails come from the editor preview, which already renders the replay, so recording never reads frames back.
object Thumbnails {
	private class Pending(val fence: GpuFence, val file: Path, val tick: Int)

	// Shrinks the frame to the sample grid on the GPU before reading it back, so the copy stays a few hundred KB at any resolution.
	private class Grid(val width: Int, val height: Int) {
		val texture = GL11.glGenTextures()
		val read = GL30.glGenFramebuffers()
		val draw = GL30.glGenFramebuffers()
		val buffer = RenderSystem.getDevice().createBuffer(
			{ "Keyframe thumbnail" },
			GpuBuffer.USAGE_MAP_READ or GpuBuffer.USAGE_COPY_DST,
			//? if >=1.21.11 {
			width.toLong() * height * 4,
			//?} else
			/*width * height * 4,*/
		)

		init {
			val previousTexture = GL11.glGetInteger(GL11.GL_TEXTURE_BINDING_2D)
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, texture)
			GL11.glTexParameteri(GL11.GL_TEXTURE_2D, GL12.GL_TEXTURE_MAX_LEVEL, 0)
			GL11.glTexImage2D(GL11.GL_TEXTURE_2D, 0, GL11.GL_RGBA8, width, height, 0, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, null as ByteBuffer?)
			GL11.glBindTexture(GL11.GL_TEXTURE_2D, previousTexture)
			val previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw)
			GL30.glFramebufferTexture2D(GL30.GL_DRAW_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, texture, 0)
			val complete = GL30.glCheckFramebufferStatus(GL30.GL_DRAW_FRAMEBUFFER) == GL30.GL_FRAMEBUFFER_COMPLETE
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw)
			if (!complete) {
				close()
				error("thumbnail framebuffer is incomplete")
			}
		}

		fun capture(source: Int, sourceWidth: Int, sourceHeight: Int) {
			val previousRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING)
			val previousDraw = GL11.glGetInteger(GL30.GL_DRAW_FRAMEBUFFER_BINDING)
			val previousPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING)
			val packRowLength = GL11.glGetInteger(GL12.GL_PACK_ROW_LENGTH)
			val packSkipRows = GL11.glGetInteger(GL12.GL_PACK_SKIP_ROWS)
			val packSkipPixels = GL11.glGetInteger(GL12.GL_PACK_SKIP_PIXELS)
			val scissor = GL11.glIsEnabled(GL11.GL_SCISSOR_TEST)
			GL11.glDisable(GL11.GL_SCISSOR_TEST)
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, read)
			GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, source, 0)
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, draw)
			GL30.glBlitFramebuffer(0, 0, sourceWidth, sourceHeight, 0, 0, width, height, GL11.GL_COLOR_BUFFER_BIT, GL11.GL_LINEAR)
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, draw)
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, glBufferId(buffer)!!)
			GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, 0)
			GL11.glPixelStorei(GL12.GL_PACK_SKIP_ROWS, 0)
			GL11.glPixelStorei(GL12.GL_PACK_SKIP_PIXELS, 0)
			GL11.glReadPixels(0, 0, width, height, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L)
			GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, packRowLength)
			GL11.glPixelStorei(GL12.GL_PACK_SKIP_ROWS, packSkipRows)
			GL11.glPixelStorei(GL12.GL_PACK_SKIP_PIXELS, packSkipPixels)
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, previousPack)
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, previousRead)
			GL30.glBindFramebuffer(GL30.GL_DRAW_FRAMEBUFFER, previousDraw)
			if (scissor) GL11.glEnable(GL11.GL_SCISSOR_TEST)
		}

		fun close() {
			buffer.close()
			GL30.glDeleteFramebuffers(read)
			GL30.glDeleteFramebuffers(draw)
			GL11.glDeleteTextures(texture)
		}
	}

	private val lists = HashMap<Path, MutableList<Thumbnail>>()
	private val worker = Executors.newSingleThreadExecutor { Thread(it, "Keyframe Thumbnails").apply { isDaemon = true } }
	private var pending: Pending? = null
	private var busy = false
	private var grid: Grid? = null
	private var failed = false

	var revision by mutableIntStateOf(0)
		private set

	val working: Boolean
		get() = !failed && supportsGl32()

	fun of(info: RecordingInfo): List<Thumbnail> {
		revision
		return lists.getOrPut(info.path) { info.thumbnails.toMutableList() }
	}

	fun forget(file: Path) {
		lists.remove(file)
	}

	internal fun offer(texture: GpuTexture) {
		pending?.let(::collect)
		if (failed || busy || !Keyframe.previewing || !Keyframe.settled) return
		val file = Keyframe.file ?: return
		val list = lists[file] ?: return
		val tick = Keyframe.tick
		if (thumbnailAt(list, tick) != null || !Export.ready()) return
		try {
			start(texture, file, tick)
		} catch (e: RuntimeException) {
			LOGGER.warn("Could not capture timeline thumbnails", e)
			failed = true
		}
	}

	private fun start(texture: GpuTexture, file: Path, tick: Int) {
		if (!supportsGl32()) {
			failed = true
			return
		}
		val source = glTextureId(texture) ?: return
		val width = texture.getWidth(0)
		val height = texture.getHeight(0)
		if (width <= 0 || height <= 0) return
		val (outWidth, outHeight) = thumbnailSize(width, height)
		val grid = grid?.takeIf { it.width == outWidth * SAMPLES && it.height == outHeight * SAMPLES }
			?: Grid(outWidth * SAMPLES, outHeight * SAMPLES).also {
				grid?.close()
				grid = it
			}
		grid.capture(source, width, height)
		pending = Pending(RenderSystem.getDevice().createCommandEncoder().createFence(), file, tick)
		busy = true
	}

	private fun collect(job: Pending) {
		if (!job.fence.awaitCompletion(0L)) return
		pending = null
		job.fence.close()
		val grid = grid ?: return run { busy = false }
		val raw = ByteArray(grid.width * grid.height * 4)
		grid.buffer.map(true, false).use { it.data().get(raw) }
		val width = grid.width
		val height = grid.height
		val mc = Minecraft.getInstance()
		worker.execute {
			val thumbnail = runCatching { Thumbnail(job.tick, encode(raw, width, height)) }
				.onFailure { LOGGER.warn("Could not encode a thumbnail for {}", job.file, it) }
				.getOrNull()
			if (thumbnail != null) {
				try {
					appendThumbnail(thumbnailFile(job.file), thumbnail)
				} catch (e: IOException) {
					LOGGER.warn("Could not save a thumbnail for {}", job.file, e)
				}
			}
			mc.execute {
				busy = false
				val list = lists[job.file]
				if (thumbnail == null || list == null) return@execute
				val at = list.binarySearchBy(thumbnail.tick) { it.tick }
				list.add(if (at < 0) -at - 1 else at, thumbnail)
				revision++
			}
		}
	}

	private fun encode(raw: ByteArray, width: Int, height: Int): ByteArray {
		val outWidth = width / SAMPLES
		val outHeight = height / SAMPLES
		val image = BufferedImage(outWidth, outHeight, BufferedImage.TYPE_INT_RGB)
		image.setRGB(0, 0, outWidth, outHeight, downscale(ByteBuffer.wrap(raw), width, height, outWidth, outHeight), 0, outWidth)
		val bytes = ByteArrayOutputStream()
		check(ImageIO.write(image, "jpg", bytes)) { "no JPEG writer" }
		return bytes.toByteArray()
	}
}
