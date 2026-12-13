package org.polyfrost.keyframe.standalone.recording

import org.polyfrost.keyframe.standalone.editor.TICKS_PER_SECOND
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.file.Path
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.util.Locale
import kotlin.io.path.nameWithoutExtension
import kotlin.math.sqrt

internal const val ACTIVITY_TICKS = 10

internal val FILE_STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HH-mm-ss-SSS")
private val LABEL = DateTimeFormatter.ofPattern("MMM d, HH:mm", Locale.ENGLISH)
private val DAY = DateTimeFormatter.ofPattern("EEEE, MMM d", Locale.ENGLISH)
private val DAY_WITH_YEAR = DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)

internal fun recordedDay(path: Path): LocalDate? = try {
	LocalDateTime.parse(path.nameWithoutExtension.removeSuffix(".clip"), FILE_STAMP).toLocalDate()
} catch (_: DateTimeParseException) {
	null
}

internal fun dayLabel(day: LocalDate?, today: LocalDate): String = when {
	day == null -> "Older"
	day == today -> "Today"
	day == today.minusDays(1) -> "Yesterday"
	day.year == today.year -> DAY.format(day)
	else -> DAY_WITH_YEAR.format(day)
}

class RecordingInfo(
	val path: Path,
	val clips: List<Clip>,
	val firstTick: Int,
	val lastTick: Int,
	val activity: FloatArray,
	val screens: List<Clip>,
	val highlights: List<Highlight>,
	val playable: Boolean,
	val thumbnails: List<Thumbnail> = emptyList(),
	val clip: Clip? = null,
	val tracks: List<String> = emptyList(),
	val windowSize: Pair<Int, Int>? = null,
	val entries: List<Int> = emptyList(),
) {
	val fileName: String get() = path.fileName.toString()
	val isClipFile: Boolean get() = path.nameWithoutExtension.endsWith(".clip")
	val key: String get() = if (clip == null) fileName else "$fileName#${clip.start}-${clip.end}"
	private val clipHighlight: Highlight? get() = clip?.let { c -> highlights.lastOrNull { it.tick in c.start..c.end } }
	internal val highlightKind: HighlightKind? get() = clipHighlight?.let { h -> HighlightKind.entries.find { it.label == h.description } }
	val label: String
		get() = if (clip == null) recordingLabel(path) else recordingLabel(path, clip, clipHighlight?.description ?: "Clip")

	fun withClips(clips: List<Clip>, clip: Clip? = null) =
		RecordingInfo(path, clips, firstTick, lastTick, activity, screens, highlights, playable, thumbnails, clip, tracks, windowSize, entries)

	fun splitClips(): List<RecordingInfo> = if (!isClipFile || clips.isEmpty()) listOf(this) else clips.map { withClips(listOf(it), it) }
}

internal fun recordingLabel(path: Path, clip: Clip? = null, kind: String = "Clip"): String {
	val stem = path.nameWithoutExtension.removeSuffix(".clip")
	val label = try {
		LABEL.format(LocalDateTime.parse(stem, FILE_STAMP).plusSeconds(((clip?.start ?: 0) / TICKS_PER_SECOND).toLong()))
	} catch (_: DateTimeParseException) {
		stem
	}
	return if (stem == path.nameWithoutExtension) label else "$kind, $label"
}

internal fun scanRecording(path: Path, protocol: Int): RecordingInfo {
	val reader = try {
		ReplayReader(path, protocol)
	} catch (_: IOException) {
		return RecordingInfo(path, emptyList(), 0, 0, FloatArray(0), emptyList(), emptyList(), false)
	}
	val clips = mutableListOf<Clip>()
	val screens = mutableListOf<Clip>()
	val highlights = mutableListOf<Highlight>()
	val thumbnails = mutableListOf<Thumbnail>()
	val tracks = LinkedHashSet<String>()
	val packets = ArrayList<Long>()
	val entries = mutableListOf<Int>()
	val entryTracker = EntryTracker()
	var clipStart = -1
	var screenStart = -1
	var windowSize: Pair<Int, Int>? = null
	var first = -1
	var last = 0
	reader.use {
		while (true) {
			val record = it.next() ?: break
			last = record.tick
			if (entryTracker.isEntry(record)) entries += record.tick
			when (record.type) {
				ReplayFile.SNAPSHOT -> if (first < 0) first = record.tick
				ReplayFile.PLAY_FRAME -> {
					val bucket = record.tick / ACTIVITY_TICKS
					while (packets.size <= bucket) packets += 0L
					packets[bucket]++
				}
				ReplayFile.MARKER -> {
					if (record.payload[0] == ReplayFile.MARKER_START) {
						clipStart = record.tick
					} else if (clipStart >= 0) {
						clips += Clip(clipStart, record.tick)
						clipStart = -1
					}
				}
				ReplayFile.CLIP -> clips += decodeClip(record.payload)
				ReplayFile.HIGHLIGHT -> highlights += decodeHighlight(record.tick, record.payload)
				ReplayFile.THUMBNAIL -> decodeThumbnail(record.payload)?.let { thumbnails += it }
				ReplayFile.VOICE -> runCatching { voiceTrack(record.payload) }.getOrNull()?.let(tracks::add)
				ReplayFile.WINDOW_SIZE -> if (record.payload.size >= 2 * Int.SIZE_BYTES) ByteBuffer.wrap(record.payload).let { windowSize = it.int to it.int }
				ReplayFile.SCREEN_TRANSITION -> {
					if (screenStart >= 0) screens += Clip(screenStart, record.tick)
					screenStart = if (record.payload.isEmpty()) -1 else record.tick
				}
			}
		}
	}
	if (clipStart >= 0) clips += Clip(clipStart, last)
	if (screenStart >= 0) screens += Clip(screenStart, last)
	val firstTick = maxOf(first, 0)
	return RecordingInfo(
		path,
		clips.map { Clip(maxOf(it.start, firstTick), it.end) }.filter { it.end > it.start }.fold(emptyList(), ::mergeClip).sortedBy { it.start },
		firstTick,
		last,
		normalizeActivity(packets),
		screens,
		highlights,
		true,
		(thumbnails + readThumbnails(thumbnailFile(path))).sortedBy { it.tick },
		tracks = tracks.toList(),
		windowSize = windowSize,
		entries = entries,
	)
}

internal fun normalizeActivity(packets: List<Long>): FloatArray {
	val peak = packets.maxOrNull() ?: 0L
	if (peak == 0L) return FloatArray(packets.size)
	return FloatArray(packets.size) { sqrt(packets[it].toDouble() / peak).toFloat() }
}

internal fun activityPeak(activity: FloatArray, fromTick: Int, toTick: Int): Float =
	(fromTick / ACTIVITY_TICKS..toTick / ACTIVITY_TICKS).maxOf { activity.getOrElse(it) { 0f } }
