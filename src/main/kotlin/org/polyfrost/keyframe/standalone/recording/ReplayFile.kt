package org.polyfrost.keyframe.standalone.recording

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.file.StandardOpenOption
import java.util.UUID
import java.util.concurrent.LinkedBlockingQueue
import java.util.zip.CRC32
import java.util.zip.DeflaterOutputStream
import java.util.zip.InflaterInputStream

object ReplayFile {
	const val CONFIG_FRAME = 0
	const val PLAY_FRAME = 1
	const val TABLES = 2
	const val SNAPSHOT = 3
	const val EVENT = 4
	const val CAMERA = 5
	const val MARKER = 6
	const val INPUT = 7
	const val SCREEN_TRANSITION = 8
	const val CLIP = 9
	const val HIGHLIGHT = 10
	const val SESSION_BREAK = 11
	const val SCREEN_STATE = 12
	const val CHANNEL = 13
	const val THUMBNAIL = 14
	const val CHAT_HISTORY = 15
	const val VOICE = 16
	const val WINDOW_SIZE = 17
	const val CHAT_LINE = 18
	const val LAST_TYPE = CHAT_LINE

	const val MARKER_STOP: Byte = 0
	const val MARKER_START: Byte = 1

	const val EXTENSION = "pbrm"
}

private val MAGIC = "PBRM".toByteArray(Charsets.US_ASCII)
private const val FORMAT_VERSION = 2
private const val ROLL_BYTES = 1 shl 20
private const val ROLL_TICKS = 100
private const val MAX_PAYLOAD_LEN = 32 shl 20
private const val MAX_RAW_LEN = 64 shl 20
private const val MAX_COMPRESSED_LEN = MAX_RAW_LEN + (MAX_RAW_LEN shr 8)
private const val CHUNK_HEADER_LEN = 16
private const val CLIP_PAYLOAD_LEN = 8
private val EMPTY = ByteArray(0)

data class ReplayHeader(
	val protocol: Int,
	val gameVersion: String,
	val uuid: UUID,
	val name: String,
	val isLocalServer: Boolean,
)

class ReplayRecord(val type: Int, val tick: Int, val payload: ByteArray)

data class Clip(val start: Int, val end: Int)

data class Highlight(val tick: Int, val colour: Int, val description: String)

internal fun encodeClip(clip: Clip): ByteArray = ByteBuffer.allocate(CLIP_PAYLOAD_LEN).putInt(clip.start).putInt(clip.end).array()

internal fun decodeClip(payload: ByteArray): Clip = ByteBuffer.wrap(payload).run { Clip(int, int) }

class VoicePosition(val entity: UUID?, val x: Double, val y: Double, val z: Double, val distance: Float)

class VoiceFrame(val stream: Int, val track: String, val stereo: Boolean, val position: VoicePosition?, val opus: ByteArray)

private const val VOICE_MONO = 0
private const val VOICE_STEREO = 1
private const val VOICE_LOCATED = 2
private const val VOICE_ENTITY = 3

internal fun encodeVoice(frame: VoiceFrame): ByteArray {
	val position = frame.position
	val bytes = ByteArrayOutputStream()
	DataOutputStream(bytes).run {
		writeInt(frame.stream)
		writeUTF(frame.track)
		writeByte(
			when {
				position?.entity != null -> VOICE_ENTITY
				position != null -> VOICE_LOCATED
				frame.stereo -> VOICE_STEREO
				else -> VOICE_MONO
			},
		)
		position?.entity?.let {
			writeLong(it.mostSignificantBits)
			writeLong(it.leastSignificantBits)
		}
		position?.let {
			writeDouble(it.x)
			writeDouble(it.y)
			writeDouble(it.z)
			writeFloat(it.distance)
		}
		write(frame.opus)
	}
	return bytes.toByteArray()
}

internal fun decodeVoice(payload: ByteArray): VoiceFrame = DataInputStream(ByteArrayInputStream(payload)).run {
	val stream = readInt()
	val track = readUTF()
	val kind = readByte().toInt()
	val entity = if (kind == VOICE_ENTITY) UUID(readLong(), readLong()) else null
	val position = if (kind == VOICE_ENTITY || kind == VOICE_LOCATED) VoicePosition(entity, readDouble(), readDouble(), readDouble(), readFloat()) else null
	VoiceFrame(stream, track, kind == VOICE_STEREO, position, readAllBytes())
}

internal fun voiceTrack(payload: ByteArray): String = DataInputStream(ByteArrayInputStream(payload)).run {
	readInt()
	readUTF()
}

internal fun encodeHighlight(colour: Int, description: String): ByteArray {
	val bytes = ByteArrayOutputStream()
	DataOutputStream(bytes).run {
		writeInt(colour)
		writeUTF(description)
	}
	return bytes.toByteArray()
}

internal fun decodeHighlight(tick: Int, payload: ByteArray): Highlight =
	DataInputStream(ByteArrayInputStream(payload)).run { Highlight(tick, readInt(), readUTF()) }

class ReplayWriter(path: Path, header: ReplayHeader) : Closeable {
	private val queue = LinkedBlockingQueue<Any>()
	private val output = Files.newOutputStream(path, StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE)
	private val raw = ByteArrayOutputStream()
	private val thread = Thread(::drain, "Keyframe Recorder")
	private var firstTick = 0
	private var lastTick = 0

	@Volatile
	var failure: IOException? = null
		private set

	init {
		try {
			output.write(encodeHeader(header))
		} catch (e: IOException) {
			output.close()
			throw e
		}
		thread.isDaemon = true
		thread.start()
	}

	fun write(type: Int, tick: Int, payload: ByteArray) {
		if (failure == null && payload.size <= MAX_PAYLOAD_LEN) {
			queue.add(ReplayRecord(type, tick, payload))
		}
	}

	fun afterFlush(action: Runnable) {
		if (failure == null) queue.add(action)
	}

	override fun close() {
		queue.add(END)
		thread.join()
	}

	private fun drain() {
		try {
			output.use {
				while (true) {
					when (val item = queue.take()) {
						END -> break
						is Runnable -> {
							flushChunk()
							item.run()
						}
						else -> append(item as ReplayRecord)
					}
				}
				flushChunk()
			}
		} catch (e: IOException) {
			failure = e
		}
	}

	private fun append(record: ReplayRecord) {
		if (raw.size() == 0) {
			firstTick = record.tick
			lastTick = record.tick
		}
		val tick = maxOf(record.tick, lastTick)
		raw.write(record.type)
		raw.writeVarInt(tick - lastTick)
		raw.writeVarInt(record.payload.size)
		raw.write(record.payload)
		lastTick = tick
		if (raw.size() >= ROLL_BYTES || tick - firstTick >= ROLL_TICKS || record.type == ReplayFile.CLIP) flushChunk()
	}

	private fun flushChunk() {
		if (raw.size() == 0) return
		val compressed = ByteArrayOutputStream()
		DeflaterOutputStream(compressed).use(raw::writeTo)
		val crc = CRC32().apply { update(compressed.toByteArray()) }.value.toInt()
		val chunk = ByteBuffer.allocate(CHUNK_HEADER_LEN + compressed.size())
			.putInt(compressed.size())
			.putInt(crc)
			.putInt(firstTick)
			.putInt(raw.size())
			.put(compressed.toByteArray())
		output.write(chunk.array())
		raw.reset()
	}

	private companion object {
		val END = ReplayRecord(-1, 0, ByteArray(0))
	}
}

internal class EntryTracker {
	private var lastFrame = -1

	fun isEntry(record: ReplayRecord): Boolean {
		if (record.type == ReplayFile.SESSION_BREAK) lastFrame = -1
		if (record.type != ReplayFile.CONFIG_FRAME && record.type != ReplayFile.PLAY_FRAME) return false
		val entry = lastFrame < 0 || (record.type == ReplayFile.CONFIG_FRAME && lastFrame == ReplayFile.PLAY_FRAME)
		lastFrame = record.type
		return entry
	}
}

private class ChunkHeader(val compressedLen: Int, val crc: Int, val tick: Int, val rawLen: Int)

class ReplayReader(path: Path, protocol: Int) : Closeable {
	private val input = DataInputStream(Files.newInputStream(path).buffered())
	private var chunk: ByteBuffer = ByteBuffer.allocate(0)
	private var peeked: ChunkHeader? = null
	private var atEnd = false
	private var tick = 0
	private var ended = false

	val header: ReplayHeader = try {
		input.readHeader().also {
			if (it.protocol != protocol) {
				throw IOException("Recorded with protocol ${it.protocol} (${it.gameVersion}), this game uses $protocol")
			}
		}
	} catch (e: IOException) {
		input.close()
		throw e
	}

	fun next(): ReplayRecord? = next { _, _ -> true }

	fun next(keepPayload: (type: Int, tick: Int) -> Boolean): ReplayRecord? {
		if (ended) return null
		try {
			while (true) {
				while (!chunk.hasRemaining()) chunk = readChunk()
				val type = chunk.get().toInt() and 0xFF
				val delta = chunk.readVarInt()
				val length = chunk.readVarInt()
				if (delta < 0 || length !in 0..chunk.remaining()) throw IOException("Malformed record")
				tick += delta
				if (type > ReplayFile.LAST_TYPE) {
					chunk.position(chunk.position() + length)
					continue
				}
				if (!keepPayload(type, tick)) {
					chunk.position(chunk.position() + length)
					return ReplayRecord(type, tick, EMPTY)
				}
				val payload = ByteArray(length)
				chunk.get(payload)
				return ReplayRecord(type, tick, payload)
			}
		} catch (_: IOException) {
			ended = true
			return null
		}
	}

	fun skipBefore(target: Int) {
		if (ended || chunk.hasRemaining() || peeked != null || atEnd) return
		try {
			var current = readHeader() ?: return run { atEnd = true }
			var data = readCompressed(current)
			while (true) {
				val next = readHeader()
				if (next == null || next.tick >= target) {
					peeked = next
					atEnd = next == null
					chunk = inflate(current, data)
					tick = current.tick
					return
				}
				current = next
				data = readCompressed(next)
			}
		} catch (_: IOException) {
			ended = true
		}
	}

	fun lastClip(): Clip? {
		var start = -1
		var clip: Clip? = null
		var last = 0
		while (true) {
			val record = next() ?: break
			last = record.tick
			if (record.type == ReplayFile.CLIP) clip = decodeClip(record.payload)
			if (record.type != ReplayFile.MARKER) continue
			if (record.payload[0] == ReplayFile.MARKER_START) {
				start = record.tick
			} else if (start >= 0) {
				clip = Clip(start, record.tick)
				start = -1
			}
		}
		return if (start >= 0) Clip(start, last) else clip
	}

	private fun readChunk(): ByteBuffer {
		val header = peeked ?: (if (atEnd) null else readHeader()) ?: throw EOFException()
		peeked = null
		tick = header.tick
		return inflate(header, readCompressed(header))
	}

	private fun readHeader(): ChunkHeader? {
		val compressedLen = try {
			input.readInt()
		} catch (_: EOFException) {
			return null
		}
		val header = ChunkHeader(compressedLen, input.readInt(), input.readInt(), input.readInt())
		if (header.compressedLen !in 0..MAX_COMPRESSED_LEN || header.rawLen !in 0..MAX_RAW_LEN) throw IOException("Chunk too large")
		return header
	}

	private fun readCompressed(header: ChunkHeader): ByteArray = ByteArray(header.compressedLen).also(input::readFully)

	private fun inflate(header: ChunkHeader, compressed: ByteArray): ByteBuffer {
		if (CRC32().apply { update(compressed) }.value.toInt() != header.crc) throw IOException("Bad chunk CRC")
		val raw = InflaterInputStream(ByteArrayInputStream(compressed)).use { it.readNBytes(header.rawLen + 1) }
		if (raw.size != header.rawLen) throw IOException("Chunk length mismatch")
		return ByteBuffer.wrap(raw)
	}

	override fun close() = input.close()
}

private fun encodeHeader(header: ReplayHeader): ByteArray {
	val bytes = ByteArrayOutputStream()
	DataOutputStream(bytes).run {
		write(MAGIC)
		writeShort(FORMAT_VERSION)
		writeInt(header.protocol)
		writeUTF(header.gameVersion)
		writeLong(header.uuid.mostSignificantBits)
		writeLong(header.uuid.leastSignificantBits)
		writeUTF(header.name)
		writeBoolean(header.isLocalServer)
	}
	return bytes.toByteArray()
}

private fun DataInputStream.readHeader(): ReplayHeader {
	val magic = ByteArray(MAGIC.size)
	readFully(magic)
	if (!magic.contentEquals(MAGIC)) throw IOException("Not a Keyframe recording")
	val version = readUnsignedShort()
	if (version != FORMAT_VERSION) throw IOException("Unsupported recording format $version")
	return ReplayHeader(readInt(), readUTF(), UUID(readLong(), readLong()), readUTF(), readBoolean())
}

private fun ByteArrayOutputStream.writeVarInt(value: Int) {
	var rest = value
	while (rest and 0x7F.inv() != 0) {
		write(rest and 0x7F or 0x80)
		rest = rest ushr 7
	}
	write(rest)
}

private fun ByteBuffer.readVarInt(): Int {
	var value = 0
	for (shift in 0..28 step 7) {
		if (!hasRemaining()) break
		val byte = get().toInt()
		value = value or ((byte and 0x7F) shl shift)
		if (byte >= 0) return value
	}
	throw IOException("Malformed varint")
}

internal fun copyRecords(from: Path, to: Path, protocol: Int, keep: (ReplayRecord) -> Boolean) {
	val temp = to.resolveSibling("${to.fileName}.tmp")
	Files.deleteIfExists(temp)
	ReplayReader(from, protocol).use { reader ->
		val writer = ReplayWriter(temp, reader.header)
		generateSequence(reader::next).filter(keep).forEach { writer.write(it.type, it.tick, it.payload) }
		writer.close()
		writer.failure?.let { throw it }
	}
	Files.move(temp, to, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
}
