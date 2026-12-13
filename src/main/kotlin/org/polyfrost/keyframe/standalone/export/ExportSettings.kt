package org.polyfrost.keyframe.standalone.export

import org.polyfrost.keyframe.standalone.editor.CameraEase
import org.polyfrost.keyframe.standalone.editor.CameraKey
import org.polyfrost.keyframe.standalone.editor.TICKS_PER_SECOND
import org.polyfrost.keyframe.standalone.editor.TitlePosition
import org.polyfrost.keyframe.standalone.editor.TitleSize
import java.nio.file.Path

internal const val AUDIO_SAMPLE_RATE = 48_000L

data class TitleSpan(val text: String, val from: Float, val to: Float, val position: TitlePosition, val size: TitleSize)

data class ExportSettings(
	val width: Int,
	val height: Int,
	val fps: Int,
	val keyframeInterval: Float,
	val encoder: VideoEncoder,
	val quality: Int,
	val colorFormat: ColorFormat,
	val container: Container,
	val extraArgs: String,
	val audio: Boolean,
	val hud: Boolean,
	val preview: Boolean,
	val ffmpegPath: String,
	val outputDir: Path,
	val autoEncoder: Boolean = false,
	val speed: Float = 1f,
	val fadeIn: Float = 0f,
	val fadeOut: Float = 0f,
	val titles: List<TitleSpan> = emptyList(),
	val tracks: List<String> = emptyList(),
	val trackVolumes: Map<String, Float> = emptyMap(),
	val blurSamples: Int = 1,
	val shutter: Float = 1f,
	val videoBitrate: Long = 0,
	val camera: List<CameraKey> = emptyList(),
	val cameraEase: CameraEase = CameraEase.SMOOTH,
) {
	val renderFps: Int get() = fps * blurSamples

	val audioKbps: Int get() = if (videoBitrate > 0) 128 else 192

	val audioTitles: List<String> get() = if (tracks.isEmpty()) emptyList() else listOf("Mixed", "Game") + tracks

	val audioStreams: Int get() = if (audio) maxOf(1, audioTitles.size) else 0
}

enum class SizeTarget(val megabytes: Int) {
	BEST(0),
	DISCORD(20),
	NITRO_BASIC(50),
	BOOSTED_SERVER(100),
	NITRO(1000),
}

private const val SIZE_MARGIN = 0.9
private const val MIN_VIDEO_BITRATE = 100_000L

private const val ROUGH_BITS_PER_PIXEL = 0.1
private const val ROUGH_LOSSLESS_BITS_PER_PIXEL = 2.0

internal fun ExportSettings.sizedTo(megabytes: Int, seconds: Double): ExportSettings {
	if (megabytes <= 0 || seconds <= 0) return this
	val sized = copy(videoBitrate = MIN_VIDEO_BITRATE)
	val bits = (megabytes * 1_000_000L * 8 * SIZE_MARGIN / seconds).toLong() - sized.audioStreams * sized.audioKbps * 1000L
	return sized.copy(videoBitrate = maxOf(bits, MIN_VIDEO_BITRATE))
}

internal fun roughExportBytes(settings: ExportSettings, seconds: Double): Long {
	val bitsPerPixel = if (settings.encoder.bitrateArgs.isEmpty()) ROUGH_LOSSLESS_BITS_PER_PIXEL else ROUGH_BITS_PER_PIXEL
	val bitsPerSecond = if (settings.videoBitrate > 0) settings.videoBitrate.toDouble() else settings.width.toDouble() * settings.height * settings.fps * bitsPerPixel
	val video = (bitsPerSecond * seconds / 8).toLong()
	val pcm = if (settings.audio) (AUDIO_SAMPLE_RATE * 2 * Float.SIZE_BYTES * seconds).toLong() * (1 + settings.tracks.size) else 0L
	return video * 2 + pcm
}

internal fun exportFrames(ticks: Int, fps: Int, speed: Float): Int = (ticks.toLong() * fps / (TICKS_PER_SECOND * speed.toDouble())).toInt()

internal fun fadeFrames(seconds: Float, fps: Int, totalFrames: Int): Int = Math.clamp(Math.round(seconds * fps).toLong(), 0, totalFrames)

internal fun formatProblem(encoder: VideoEncoder, container: Container, colorFormat: ColorFormat, targetsSize: Boolean = false): String? = when {
	container !in encoder.codec.containers -> "${encoder.ffmpegName} cannot be saved as ${container.extension}"
	colorFormat !in encoder.formats -> "${encoder.ffmpegName} does not support ${colorFormat.pixelFormat}"
	targetsSize && encoder.bitrateArgs.isEmpty() -> "${encoder.ffmpegName} can't aim for a file size. Pick another encoder or Best quality"
	else -> null
}

private val FASTEST_FIRST = listOf(
	VideoEncoder.NVENC_H264, VideoEncoder.AMF_H264, VideoEncoder.QSV_H264, VideoEncoder.VAAPI_H264,
	VideoEncoder.NVENC_HEVC, VideoEncoder.AMF_HEVC, VideoEncoder.QSV_HEVC, VideoEncoder.VAAPI_HEVC,
	VideoEncoder.NVENC_AV1, VideoEncoder.VAAPI_AV1,
	VideoEncoder.X264, VideoEncoder.SVT_AV1, VideoEncoder.X265, VideoEncoder.VP9, VideoEncoder.PRORES, VideoEncoder.FFV1,
)

internal fun ExportSettings.withBestEncoder(ffmpeg: Path): ExportSettings =
	if (autoEncoder) copy(encoder = bestEncoder(Ffmpeg.supportedEncoders(ffmpeg), container, colorFormat, videoBitrate > 0) ?: encoder) else this

internal fun bestEncoder(supported: List<VideoEncoder>, container: Container, colorFormat: ColorFormat, targetsSize: Boolean = false): VideoEncoder? =
	FASTEST_FIRST.firstOrNull { it in supported && formatProblem(it, container, colorFormat, targetsSize) == null }
