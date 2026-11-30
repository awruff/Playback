package org.polyfrost.keyframe.standalone.recording

import io.github.jaredmdobson.concentus.OpusApplication
import io.github.jaredmdobson.concentus.OpusDecoder
import io.github.jaredmdobson.concentus.OpusEncoder
import java.util.concurrent.ConcurrentHashMap

const val VOICE_CHAT_TRACK = "Voice chat"
const val FRAME_SAMPLES = 960

private const val SAMPLE_RATE = 48_000
private const val MONO_BITRATE = 64_000
private const val STEREO_BITRATE = 128_000
private const val MAX_PACKET = 1275

internal object OpusFrames {
	private val encoders = ConcurrentHashMap<Int, OpusEncoder>()
	private val packet = ThreadLocal.withInitial { ByteArray(MAX_PACKET) }

	fun reset() = encoders.clear()

	fun encode(stream: Int, pcm: ShortArray, stereo: Boolean): ByteArray? {
		val channels = if (stereo) 2 else 1
		if (pcm.size != FRAME_SAMPLES * channels) return null
		val encoder = encoders.computeIfAbsent(stream shl 1 or channels - 1) {
			OpusEncoder(SAMPLE_RATE, channels, OpusApplication.OPUS_APPLICATION_AUDIO).apply { setBitrate(if (stereo) STEREO_BITRATE else MONO_BITRATE) }
		}
		val out = packet.get()
		val length = synchronized(encoder) { encoder.encode(pcm, 0, FRAME_SAMPLES, out, 0, out.size) }
		return out.copyOf(length)
	}

	fun decoder(stereo: Boolean) = OpusDecoder(SAMPLE_RATE, if (stereo) 2 else 1)

	fun decode(decoder: OpusDecoder, opus: ByteArray, stereo: Boolean): ShortArray {
		val pcm = ShortArray(FRAME_SAMPLES * if (stereo) 2 else 1)
		decoder.decode(opus, 0, opus.size, pcm, 0, FRAME_SAMPLES, false)
		return pcm
	}
}
