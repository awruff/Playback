package org.polyfrost.keyframe.standalone.recording

import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.StandaloneConfig
import org.slf4j.LoggerFactory
import javax.sound.sampled.AudioFormat
import javax.sound.sampled.AudioSystem
import javax.sound.sampled.TargetDataLine
import kotlin.concurrent.thread

const val MICROPHONE_TRACK = "Microphone"

private const val MICROPHONE_STREAM = 4
private const val POLL_MILLIS = 2000L
private const val CLOSE_TIMEOUT_MILLIS = 1000L

object ExternalAudio {
	private val LOGGER = LoggerFactory.getLogger(Standalone.MOD_ID)

	private val captures = HashMap<String, Capture>()
	private val warned = HashSet<String>()

	@Volatile
	private var poller: Thread? = null

	@Synchronized
	fun start() {
		if (poller != null) return
		poller = thread(name = "Keyframe Audio Sources", isDaemon = true) { poll() }
	}

	@Synchronized
	fun stop() {
		val poller = poller ?: return
		this.poller = null
		poller.interrupt()
		poller.join()
	}

	private fun poll() {
		val self = Thread.currentThread()
		try {
			while (poller === self) {
				sync()
				Thread.sleep(POLL_MILLIS)
			}
		} catch (_: InterruptedException) {
		} finally {
			captures.values.forEach(Capture::close)
			captures.clear()
		}
	}

	private fun sync() {
		val wanted = HashMap<String, () -> Capture>()
		if (StandaloneConfig.recordMicrophone) wanted["microphone"] = ::openMicrophone
		captures.entries.removeIf { (key, capture) -> (key !in wanted || !capture.alive).also { if (it) capture.close() } }
		for ((key, open) in wanted) {
			if (key in captures) continue
			try {
				captures[key] = open()
				warned -= key
			} catch (e: Exception) {
				if (warned.add(key)) LOGGER.warn("Could not record {}", key, e)
			}
		}
	}

	private fun openMicrophone(): Capture {
		val format = AudioFormat(48_000f, 16, 1, true, false)
		val line: TargetDataLine = AudioSystem.getTargetDataLine(format)
		line.open(format, FRAME_SAMPLES * Short.SIZE_BYTES * 4)
		line.start()
		return Capture(MICROPHONE_STREAM, MICROPHONE_TRACK, { bytes ->
			var read = 0
			while (read < bytes.size && line.isOpen) read += line.read(bytes, read, bytes.size - read)
			read == bytes.size
		}, {
			line.stop()
			line.close()
		})
	}

	private class Capture(
		private val stream: Int,
		private val track: String,
		private val read: (ByteArray) -> Boolean,
		private val release: () -> Unit,
	) {
		@Volatile
		var alive = true
			private set

		private val thread = thread(name = "Keyframe $track Capture", isDaemon = true) {
			val bytes = ByteArray(FRAME_SAMPLES * Short.SIZE_BYTES)
			try {
				while (alive && read(bytes)) {
					val pcm = ShortArray(bytes.size / 2) { ((bytes[it * 2].toInt() and 0xFF) or (bytes[it * 2 + 1].toInt() shl 8)).toShort() }
					Recorder.writeVoice(stream, pcm, false, null, track)
				}
			} catch (_: Exception) {
			} finally {
				alive = false
			}
		}

		fun close() {
			alive = false
			runCatching(release)
			thread.join(CLOSE_TIMEOUT_MILLIS)
		}
	}
}
