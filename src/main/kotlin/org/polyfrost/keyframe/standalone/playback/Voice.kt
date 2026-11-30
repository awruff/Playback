package org.polyfrost.keyframe.standalone.playback

import io.github.jaredmdobson.concentus.OpusDecoder
import org.lwjgl.openal.AL10
import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.export.AUDIO_SAMPLE_RATE
import org.polyfrost.keyframe.standalone.export.AudioCapture
import org.polyfrost.keyframe.standalone.recording.FRAME_SAMPLES
import org.polyfrost.keyframe.standalone.recording.OpusFrames
import org.polyfrost.keyframe.standalone.recording.ReplayFile
import org.polyfrost.keyframe.standalone.recording.ReplayReader
import org.polyfrost.keyframe.standalone.recording.ReplayRecord
import org.polyfrost.keyframe.standalone.recording.VoicePosition
import org.polyfrost.keyframe.standalone.recording.decodeVoice
import org.slf4j.LoggerFactory
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.FloatBuffer
import java.nio.channels.FileChannel
import java.util.UUID
import kotlin.math.sqrt

private const val LOOKAHEAD_TICKS = 40
private const val GAP_TICKS = 3
private const val STALE_TICKS = 20
private const val RESYNC_TICKS = 10
private const val SAMPLES_PER_TICK = AUDIO_SAMPLE_RATE / 20.0
private const val MAX_GAIN = 4f
private const val SQRT2 = 1.4142135f

internal class QueuedVoice(val stream: Int, val track: String, val tick: Int, val stereo: Boolean, val position: VoicePosition?, val pcm: ShortArray)

internal class RunPlanner {
	val pending = ArrayDeque<QueuedVoice>()
	private var running = false
	private var start = 0
	private var frames = 0L

	val idle: Boolean get() = !running && pending.isEmpty()

	fun plan(tick: Int, emit: (QueuedVoice, Boolean) -> Unit) {
		if (running && end() < tick) running = false
		if (!running) while (pending.firstOrNull()?.let { it.tick < tick - STALE_TICKS } == true) pending.removeFirst()
		while (true) {
			val next = pending.firstOrNull() ?: break
			val fresh = !running
			if (fresh) {
				if (next.tick > tick) break
				running = true
				start = tick
				frames = 0
			} else {
				val drift = next.tick - end()
				if (drift > GAP_TICKS) break
				if (drift < -RESYNC_TICKS) {
					pending.removeFirst()
					continue
				}
			}
			pending.removeFirst()
			emit(next, fresh)
			frames++
		}
	}

	private fun end(): Double = start + frames * FRAME_SAMPLES / SAMPLES_PER_TICK
}

private class Scheduler(private val emit: (QueuedVoice, Boolean) -> Unit) {
	private val planners = HashMap<Int, RunPlanner>()

	fun schedule(frames: List<QueuedVoice>, tick: Int) {
		frames.forEach { planners.getOrPut(it.stream, ::RunPlanner).pending.addLast(it) }
		planners.values.forEach { it.plan(tick, emit) }
		planners.values.removeIf { it.idle }
	}

	fun clear() = planners.clear()
}

private class Decoder(val stereo: Boolean, var lastTick: Int) {
	val opus: OpusDecoder = OpusFrames.decoder(stereo)
}

private class Listener(val x: Float, val y: Float, val z: Float, val atX: Float, val atY: Float, val atZ: Float, val upX: Float, val upY: Float, val upZ: Float) {
	fun source(position: VoicePosition, place: DoubleArray?): DoubleArray = doubleArrayOf(
		place?.get(0) ?: position.x.takeUnless(Double::isNaN) ?: x.toDouble(),
		place?.get(1) ?: position.y.takeUnless(Double::isNaN) ?: y.toDouble(),
		place?.get(2) ?: position.z.takeUnless(Double::isNaN) ?: z.toDouble(),
	)

	fun falloff(position: VoicePosition, place: DoubleArray?): Float {
		val at = source(position, place)
		val distance = sqrt((at[0] - x) * (at[0] - x) + (at[1] - y) * (at[1] - y) + (at[2] - z) * (at[2] - z)).toFloat()
		return if (position.distance > 0f) (1f - distance / position.distance).coerceIn(0f, 1f) else 1f
	}

	fun gains(position: VoicePosition?, place: DoubleArray?): Pair<Float, Float> {
		if (position == null) return 1f to 1f
		val at = source(position, place)
		val sx = at[0].toFloat() - x
		val sy = at[1].toFloat() - y
		val sz = at[2].toFloat() - z
		val distance = sqrt(sx * sx + sy * sy + sz * sz)
		val falloff = falloff(position, place)
		val rx = atY * upZ - atZ * upY
		val ry = atZ * upX - atX * upZ
		val rz = atX * upY - atY * upX
		val right = sqrt(rx * rx + ry * ry + rz * rz)
		val pan = if (distance < 1e-3f || right < 1e-6f) 0f else ((sx * rx + sy * ry + sz * rz) / (distance * right)).coerceIn(-1f, 1f)
		return falloff * sqrt((1f - pan) / 2f) * SQRT2 to falloff * sqrt((1f + pan) / 2f) * SQRT2
	}

	companion object {
		private val position = ByteBuffer.allocateDirect(3 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()
		private val orientation = ByteBuffer.allocateDirect(6 * Float.SIZE_BYTES).order(ByteOrder.nativeOrder()).asFloatBuffer()

		fun read(): Listener {
			position.clear()
			orientation.clear()
			AL10.alGetListenerfv(AL10.AL_POSITION, position)
			AL10.alGetListenerfv(AL10.AL_ORIENTATION, orientation)
			val o: FloatBuffer = orientation
			return Listener(position[0], position[1], position[2], o[0], o[1], o[2], o[3], o[4], o[5])
		}
	}
}

object Voice {
	private val LOGGER = LoggerFactory.getLogger(Standalone.MOD_ID)

	var volumes: Map<String, Float> = emptyMap()

	private var reader: ReplayReader? = null
	private var held: ReplayRecord? = null
	private var offline = false
	private val entities = HashMap<Int, UUID>()
	private val decoders = HashMap<Int, Decoder>()

	@Volatile
	private var broken = false

	fun begin(reader: ReplayReader, offline: Boolean) {
		end()
		this.reader = reader
		this.offline = offline
	}

	fun end() {
		reader?.close()
		reader = null
		held = null
		entities.clear()
		decoders.clear()
		Offline.clear()
		onSoundThread(Sources::clear)
	}

	fun advance(tick: Int, live: Boolean) {
		val reader = reader ?: return
		val frames = ArrayList<QueuedVoice>()
		while (true) {
			val record = held ?: reader.next() ?: break
			if (record.tick > tick + LOOKAHEAD_TICKS) {
				held = record
				break
			}
			held = null
			if (live && record.type == ReplayFile.VOICE) decode(record)?.let(frames::add)
		}
		if (!live) return
		if (offline) Offline.schedule(frames, tick) else onSoundThread { Sources.schedule(frames, tick) }
	}

	fun pump(paused: Boolean) {
		if (reader == null || offline) return
		val gain = AudioCapture.voiceGain()
		val places = places()
		val volumes = volumes
		onSoundThread { Sources.update(paused, gain, places, volumes) }
	}

	fun render(samples: Int, outputs: Map<String, FileChannel>?) {
		if (reader != null && offline) Offline.render(samples, outputs, places())
	}

	private fun places(): Map<Int, DoubleArray> {
		val places = HashMap<Int, DoubleArray>()
		entities.forEach { (stream, id) -> AudioCapture.entityPosition(id)?.let { places[stream] = it } }
		return places
	}

	private fun decode(record: ReplayRecord): QueuedVoice? {
		val frame = runCatching { decodeVoice(record.payload) }.getOrNull() ?: return null
		frame.position?.entity?.let { entities[frame.stream] = it }
		val known = decoders[frame.stream]
		val decoder = if (known == null || known.stereo != frame.stereo || record.tick - known.lastTick > GAP_TICKS) {
			Decoder(frame.stereo, record.tick).also { decoders[frame.stream] = it }
		} else {
			known
		}
		decoder.lastTick = record.tick
		val pcm = runCatching { OpusFrames.decode(decoder.opus, frame.opus, frame.stereo) }.getOrNull() ?: return null
		return QueuedVoice(frame.stream, frame.track, record.tick, frame.stereo, frame.position, pcm)
	}

	private fun onSoundThread(task: () -> Unit) {
		if (broken) return
		AudioCapture.onSoundThread {
			if (broken) return@onSoundThread
			try {
				task()
			} catch (e: Throwable) {
				broken = true
				LOGGER.error("Voice playback stopped", e)
			}
		}
	}
}

private class AlRun(val stream: Int, val track: String, val source: Int, var position: VoicePosition?) {
	val buffers = ArrayDeque<Int>()
}

private object Sources {
	private val runs = ArrayList<AlRun>()
	private val scheduler = Scheduler(::append)
	private val ids = ByteBuffer.allocateDirect(Int.SIZE_BYTES).order(ByteOrder.nativeOrder()).asIntBuffer()
	private var paused = false
	private var gain = 1f
	private var places: Map<Int, DoubleArray> = emptyMap()
	private var volumes: Map<String, Float> = emptyMap()

	fun schedule(frames: List<QueuedVoice>, tick: Int) {
		recycle()
		scheduler.schedule(frames, tick)
		val listener = Listener.read()
		for (run in runs) {
			place(run, listener)
			if (!paused && run.buffers.isNotEmpty() && state(run.source) != AL10.AL_PLAYING) AL10.alSourcePlay(run.source)
		}
	}

	private fun append(frame: QueuedVoice, fresh: Boolean) {
		val run = (if (fresh) null else runs.lastOrNull { it.stream == frame.stream })
			?: AlRun(frame.stream, frame.track, open(frame.position != null), frame.position).also(runs::add)
		val pcm = ByteBuffer.allocateDirect(frame.pcm.size * Short.SIZE_BYTES).order(ByteOrder.nativeOrder())
		frame.pcm.forEach(pcm::putShort)
		val buffer = AL10.alGenBuffers()
		AL10.alBufferData(buffer, if (frame.stereo) AL10.AL_FORMAT_STEREO16 else AL10.AL_FORMAT_MONO16, pcm.flip(), AUDIO_SAMPLE_RATE.toInt())
		AL10.alSourceQueueBuffers(run.source, buffer)
		run.buffers.addLast(buffer)
		run.position = frame.position
	}

	private fun open(positional: Boolean): Int {
		val source = AL10.alGenSources()
		AL10.alSourcei(source, AL10.AL_SOURCE_RELATIVE, if (positional) AL10.AL_FALSE else AL10.AL_TRUE)
		AL10.alSource3f(source, AL10.AL_POSITION, 0f, 0f, 0f)
		AL10.alSourcef(source, AL10.AL_ROLLOFF_FACTOR, 0f)
		AL10.alSourcef(source, AL10.AL_MAX_GAIN, MAX_GAIN)
		return source
	}

	private fun place(run: AlRun, listener: Listener) {
		val volume = gain * (volumes[run.track] ?: 1f)
		val position = run.position
		if (position == null) {
			AL10.alSourcef(run.source, AL10.AL_GAIN, volume)
			return
		}
		val place = places[run.stream]
		val at = listener.source(position, place)
		AL10.alSource3f(run.source, AL10.AL_POSITION, at[0].toFloat(), at[1].toFloat(), at[2].toFloat())
		AL10.alSourcef(run.source, AL10.AL_GAIN, volume * listener.falloff(position, place))
	}

	private fun recycle() {
		for (run in runs) {
			repeat(AL10.alGetSourcei(run.source, AL10.AL_BUFFERS_PROCESSED)) {
				ids.clear()
				AL10.alSourceUnqueueBuffers(run.source, ids)
				AL10.alDeleteBuffers(ids.get(0))
				run.buffers.removeFirstOrNull()
			}
		}
		runs.removeIf { run -> run.buffers.isEmpty().also { if (it) close(run) } }
	}

	fun update(paused: Boolean, gain: Float, places: Map<Int, DoubleArray>, volumes: Map<String, Float>) {
		this.paused = paused
		this.gain = gain
		this.places = places
		this.volumes = volumes
		val listener = Listener.read()
		for (run in runs) {
			place(run, listener)
			val state = state(run.source)
			if (paused && state == AL10.AL_PLAYING) AL10.alSourcePause(run.source)
			if (!paused && (state == AL10.AL_PAUSED || state == AL10.AL_INITIAL)) AL10.alSourcePlay(run.source)
		}
	}

	fun clear() {
		runs.forEach(::close)
		runs.clear()
		scheduler.clear()
	}

	private fun close(run: AlRun) {
		AL10.alSourceStop(run.source)
		AL10.alDeleteSources(run.source)
		run.buffers.forEach { AL10.alDeleteBuffers(it) }
		run.buffers.clear()
	}

	private fun state(source: Int) = AL10.alGetSourcei(source, AL10.AL_SOURCE_STATE)
}

private class SoftRun(val stream: Int, val track: String, val stereo: Boolean, val start: Long, var position: VoicePosition?) {
	val frames = ArrayDeque<ShortArray>()
	var offset = 0
}

private object Offline {
	private val runs = ArrayList<SoftRun>()
	private val scheduler = Scheduler(::append)
	private var position = 0L

	fun schedule(frames: List<QueuedVoice>, tick: Int) = scheduler.schedule(frames, tick)

	private fun append(frame: QueuedVoice, fresh: Boolean) {
		val run = (if (fresh) null else runs.lastOrNull { it.stream == frame.stream })
			?: SoftRun(frame.stream, frame.track, frame.stereo, position, frame.position).also(runs::add)
		run.frames.addLast(frame.pcm)
		run.position = frame.position
	}

	fun render(samples: Int, outputs: Map<String, FileChannel>?, places: Map<Int, DoubleArray>) {
		val listener = Listener.read()
		val mixes = HashMap<String, FloatArray>()
		for (run in runs) {
			val mix = mixes.getOrPut(run.track) { FloatArray(samples * 2) }
			val (left, right) = listener.gains(run.position, places[run.stream])
			val channels = if (run.stereo) 2 else 1
			var at = maxOf(0L, run.start - position).toInt()
			while (at < samples) {
				val frame = run.frames.firstOrNull() ?: break
				val count = minOf(samples - at, FRAME_SAMPLES - run.offset)
				for (i in 0 until count) {
					val from = (run.offset + i) * channels
					mix[(at + i) * 2] += frame[from] * left
					mix[(at + i) * 2 + 1] += frame[from + channels - 1] * right
				}
				at += count
				run.offset += count
				if (run.offset == FRAME_SAMPLES) {
					run.frames.removeFirst()
					run.offset = 0
				}
			}
		}
		runs.removeIf { it.frames.isEmpty() && it.start < position + samples }
		position += samples
		outputs?.forEach { (track, out) ->
			val mix = mixes[track]
			val bytes = ByteBuffer.allocate(samples * 2 * Float.SIZE_BYTES).order(ByteOrder.LITTLE_ENDIAN)
			for (i in 0 until samples * 2) bytes.putFloat((mix?.get(i) ?: 0f) / Short.MAX_VALUE)
			bytes.flip()
			while (bytes.hasRemaining()) out.write(bytes)
		}
	}

	fun clear() {
		runs.clear()
		scheduler.clear()
		position = 0L
	}
}
