package org.polyfrost.keyframe.standalone.recording

import com.mojang.authlib.GameProfile
//? if >=1.21.1 {
import io.netty.buffer.ByteBuf
import io.netty.buffer.ByteBufUtil
//?}
import net.minecraft.SharedConstants
import net.minecraft.client.DeltaTracker
import net.minecraft.client.Minecraft
import net.minecraft.network.Connection
//? if >=1.21.1 {
import net.minecraft.network.ConnectionProtocol
import net.minecraft.network.ProtocolInfo
import net.minecraft.network.protocol.PacketFlow
//?}
import org.polyfrost.keyframe.standalone.Channels
import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.StandaloneConfig
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.export.Export
import org.polyfrost.keyframe.standalone.playback.ChangedPayload
import org.polyfrost.keyframe.standalone.playback.Keyframe
import org.polyfrost.keyframe.standalone.playback.LocalEvents
import org.polyfrost.keyframe.standalone.playback.Puppet
import org.polyfrost.keyframe.standalone.playback.ScreenReplay
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.time.LocalDateTime
import java.util.concurrent.Executors

object Recorder {
	private val LOGGER = LoggerFactory.getLogger(Standalone.MOD_ID)

	val directory: Path
		get() = Minecraft.getInstance().gameDirectory.toPath().resolve("keyframe/recordings")

	val clipsDirectory: Path
		get() = Minecraft.getInstance().gameDirectory.toPath().resolve(StandaloneConfig.clipsFolder.trim().ifEmpty { "keyframe/clips" })

	private const val CLIP_SUFFIX = ".clip.${ReplayFile.EXTENSION}"

	fun replayFile(name: String): Path =
		if (name.endsWith(CLIP_SUFFIX)) clipsDirectory.resolve(name) else directory.resolve(name)

	private fun clipFile(path: Path): Path =
		clipsDirectory.resolve(path.fileName.toString().removeSuffix(".${ReplayFile.EXTENSION}") + CLIP_SUFFIX)

	private val saver = Executors.newSingleThreadExecutor { Thread(it, "Keyframe Clip Saver").apply { isDaemon = true } }

	@Volatile
	private var writer: ReplayWriter? = null

	@Volatile
	var currentTick = 0
		private set

	@Volatile
	private var pendingClips = emptyList<Clip>()

	private var connection: Connection? = null
	private var path: Path? = null
	private var protocol = 0
	private var hasRecording = false
	private var lastClipTick = -1
	private var windowSize: Pair<Int, Int>? = null
	private val screenStates = ChangedPayload()

	var recording = false
		private set

	val writing: Boolean
		get() = writer != null

	@Synchronized
	fun open(connection: Connection, profile: GameProfile) {
		this.connection?.let(::close)
		if (writer != null) {
			this.connection = connection
			return
		}
		val version = SharedConstants.getCurrentVersion()
		val header = ReplayHeader(
			//? if >=1.21.10 {
			version.protocolVersion(),
			version.name(),
			profile.id(),
			profile.name(),
			//?} elif >=1.21.8 {
			/*version.protocolVersion(),
			version.name(),
			profile.id,
			profile.name,
			*///?} else {
			/*version.protocolVersion,
			version.name,
			profile.id,
			profile.name,
			*///?}
			connection.isMemoryConnection,
		)
		try {
			Files.createDirectories(directory)
			val path = directory.resolve("${FILE_STAMP.format(LocalDateTime.now())}.${ReplayFile.EXTENSION}")
			val writer = ReplayWriter(path, header)
			this.path = path
			this.connection = connection
			protocol = header.protocol
			currentTick = 0
			ShadowReplay.resumedAt = 0
			hasRecording = false
			lastClipTick = -1
			windowSize = null
			Channels.resetWritten()
			OpusFrames.reset()
			this.writer = writer
			ExternalAudio.start()
			runCatching { Keyframe.sampleChatHistory() }.getOrNull()?.let { writer.write(ReplayFile.CHAT_HISTORY, currentTick, it) }
		} catch (e: IOException) {
			LOGGER.error("Could not open recording", e)
		}
	}

	//? if >=1.21.1 {
	fun tap(protocol: ProtocolInfo<*>, frame: ByteBuf) {
		val writer = writer ?: return
		if (protocol.flow() != PacketFlow.CLIENTBOUND) return
		val type = when (protocol.id()) {
			ConnectionProtocol.CONFIGURATION -> ReplayFile.CONFIG_FRAME
			ConnectionProtocol.PLAY -> ReplayFile.PLAY_FRAME
			else -> return
		}
		writer.write(type, currentTick, ByteBufUtil.getBytes(frame))
	}
	//?} else {
	/*fun tap(frame: ByteArray) {
		writer?.write(ReplayFile.PLAY_FRAME, currentTick, frame)
	}
	*///?}

	fun tick() {
		if (writer == null) return
		LocalEvents.pollLoops()
		currentTick++
		if (pendingClips.isNotEmpty()) writeDueClips()
		val target = writer
		target?.let(::writeWindowSize)
		Thumbnails.tick(currentTick) { if (writer === target) target?.write(ReplayFile.THUMBNAIL, currentTick, it) }
	}

	private fun writeWindowSize(writer: ReplayWriter) {
		val window = Minecraft.getInstance().window
		val size = window.width to window.height
		if (size == windowSize || Export.active || size.first <= 0 || size.second <= 0) return
		windowSize = size
		writer.write(ReplayFile.WINDOW_SIZE, currentTick, ByteBuffer.allocate(2 * Int.SIZE_BYTES).putInt(size.first).putInt(size.second).array())
	}

	fun writeSnapshot() {
		val writer = writer ?: return
		Puppet.sampleSnapshot(writer)?.let { writer.write(ReplayFile.SNAPSHOT, currentTick, it) }
		val state = ScreenReplay.sampleState()
		if (screenStates.changed(state)) writer.write(ReplayFile.SCREEN_STATE, currentTick, state)
		Channels.sample { writer.write(ReplayFile.CHANNEL, currentTick, it) }
	}

	fun writeEvent(payload: ByteArray) {
		writer?.write(ReplayFile.EVENT, currentTick, payload)
	}

	fun writeCamera(deltaTracker: DeltaTracker) {
		val writer = writer ?: return
		Puppet.sampleCamera(deltaTracker)?.let { writer.write(ReplayFile.CAMERA, currentTick, it) }
	}

	fun writeCursor(deltaTracker: DeltaTracker) {
		writer?.write(ReplayFile.INPUT, currentTick, ScreenReplay.sampleCursor(deltaTracker))
	}

	fun writeScreen() {
		val writer = writer ?: return
		val name = Minecraft.getInstance().gui.screen()?.javaClass?.name ?: ""
		writer.write(ReplayFile.SCREEN_TRANSITION, currentTick, name.toByteArray(Charsets.UTF_8))
	}

	@JvmStatic
	@JvmOverloads
	fun writeVoice(stream: Int, pcm: ShortArray?, stereo: Boolean, position: VoicePosition? = null, track: String = VOICE_CHAT_TRACK) {
		val writer = writer ?: return
		if (pcm == null || pcm.all { it == 0.toShort() }) return
		if (track == VOICE_CHAT_TRACK && !StandaloneConfig.recordVoice) return
		val tick = currentTick
		val opus = OpusFrames.encode(stream, pcm, stereo) ?: return
		writer.write(ReplayFile.VOICE, tick, encodeVoice(VoiceFrame(stream, track, stereo, position, opus)))
	}

	fun writeChatLine(payload: ByteArray) {
		writer?.write(ReplayFile.CHAT_LINE, currentTick, payload)
	}

	fun writeHighlight(colour: Int, description: String) {
		writer?.write(ReplayFile.HIGHLIGHT, currentTick, encodeHighlight(colour, description))
	}

	@Synchronized
	fun marker(kind: Byte) {
		val writer = writer ?: return
		hasRecording = true
		writer.write(ReplayFile.MARKER, currentTick, byteArrayOf(kind))
	}

	@Synchronized
	fun toggle() {
		if (writer == null) return
		recording = !recording
		marker(if (recording) ReplayFile.MARKER_START else ReplayFile.MARKER_STOP)
		if (!recording && connection == null) finish()
	}

	@Synchronized
	fun requestClip(start: Int, end: Int): Boolean {
		if (writer == null || end <= start) return false
		pendingClips = mergeClip(pendingClips, Clip(start, end))
		writeDueClips()
		return true
	}

	@Synchronized
	private fun writeDueClips() {
		val (due, held) = pendingClips.partition { it.end <= currentTick }
		pendingClips = held
		due.forEach(::writeClip)
	}

	private fun writeClip(clip: Clip) {
		val writer = writer ?: return
		val path = path ?: return
		val tick = currentTick
		val protocol = protocol
		val target = clipFile(path)
		lastClipTick = tick
		writer.write(ReplayFile.CLIP, tick, encodeClip(clip))
		writer.afterFlush { saver.execute { saveClip(path, target, protocol, tick) } }
	}

	private fun saveClip(path: Path, target: Path, protocol: Int, tick: Int) {
		try {
			Files.createDirectories(target.parent)
			copyRecords(path, target, protocol) { it.type != ReplayFile.MARKER && it.tick <= tick }
			ShadowReplay.announceSaved()
		} catch (e: IOException) {
			LOGGER.warn("Could not save clip from {}", path, e)
		}
	}

	private fun writeHeldClips() {
		clipsAtClose(pendingClips, currentTick).forEach(::writeClip)
		pendingClips = emptyList()
	}

	@Synchronized
	fun close(connection: Connection) {
		if (connection !== this.connection) return
		if (recording && StandaloneConfig.recordMainMenu) detach() else finish(wait = false)
	}

	private fun detach() {
		writeHeldClips()
		connection = null
		Puppet.resetSampling()
		screenStates.reset()
		Channels.resetWritten()
		writer?.write(ReplayFile.SESSION_BREAK, currentTick, ByteArray(0))
	}

	@Synchronized
	@JvmOverloads
	fun finish(wait: Boolean = true) {
		val writer = writer ?: return
		if (recording) marker(ReplayFile.MARKER_STOP)
		recording = false
		writeHeldClips()
		ExternalAudio.stop()
		this.writer = null
		this.connection = null
		screenStates.reset()
		Channels.resetWritten()
		LocalEvents.forgetLoops()
		writer.close()
		writer.failure?.let { LOGGER.error("Recording stopped early", it) }
		val path = path!!
		val lastClipTick = lastClipTick
		val hasRecording = hasRecording
		val protocol = protocol
		val saving = saver.submit {
			try {
				split(path, lastClipTick, hasRecording, protocol)
			} catch (e: IOException) {
				LOGGER.warn("Could not sort {} into clips and recordings", path, e)
			}
		}
		if (wait) saving.get()
	}

	private fun split(path: Path, lastClipTick: Int, hasRecording: Boolean, protocol: Int) {
		val clips = clipFile(path)
		when {
			lastClipTick < 0 && !hasRecording -> Files.deleteIfExists(path)
			lastClipTick < 0 -> {}
			!hasRecording -> {
				Files.createDirectories(clipsDirectory)
				Files.move(path, clips, StandardCopyOption.REPLACE_EXISTING)
			}
			else -> {
				Files.createDirectories(clipsDirectory)
				copyRecords(path, clips, protocol) { it.type != ReplayFile.MARKER && it.tick <= lastClipTick }
				copyRecords(path, path, protocol) { it.type != ReplayFile.CLIP }
			}
		}
	}
}
