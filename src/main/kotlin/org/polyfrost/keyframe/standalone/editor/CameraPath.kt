package org.polyfrost.keyframe.standalone.editor

import kotlin.math.cos
import kotlin.math.sin

internal const val DEFAULT_FOV = 70f
internal const val MIN_FOV = 5f
internal const val MAX_FOV = 150f
private const val DEGREES_TO_RADIANS = (Math.PI / 180.0).toFloat()

data class CameraPose(
	val x: Double,
	val y: Double,
	val z: Double,
	val yaw: Float,
	val pitch: Float,
	val roll: Float = 0f,
	val fov: Float = DEFAULT_FOV,
) {
	fun moved(forward: Double, up: Double, right: Double): CameraPose {
		val yawRad = yaw * DEGREES_TO_RADIANS
		val pitchRad = pitch * DEGREES_TO_RADIANS
		val lookX = -sin(yawRad) * cos(pitchRad)
		val lookY = -sin(pitchRad)
		val lookZ = cos(yawRad) * cos(pitchRad)
		val rightX = -cos(yawRad)
		val rightZ = -sin(yawRad)
		return copy(
			x = x + lookX * forward + rightX * right,
			y = y + lookY * forward + up,
			z = z + lookZ * forward + rightZ * right,
		)
	}
}

data class CameraKey(val tick: Int, val pose: CameraPose)

enum class CameraEase(val label: String) {
	SMOOTH("Smooth"),
	LINEAR("Linear"),
}

internal fun withKey(keys: List<CameraKey>, key: CameraKey): List<CameraKey> = (keys.filter { it.tick != key.tick } + key).sortedBy { it.tick }

internal fun cameraPose(keys: List<CameraKey>, ease: CameraEase, time: Double): CameraPose? {
	if (keys.isEmpty()) return null
	val first = keys.first()
	val last = keys.last()
	if (time <= first.tick) return first.pose
	if (time >= last.tick) return last.pose
	val next = keys.indexOfFirst { it.tick > time }
	val index = next - 1
	val from = keys[index]
	val to = keys[next]
	val t = (time - from.tick) / (to.tick - from.tick)
	return when (ease) {
		CameraEase.LINEAR -> CameraPose(
			lerp(from.pose.x, to.pose.x, t),
			lerp(from.pose.y, to.pose.y, t),
			lerp(from.pose.z, to.pose.z, t),
			lerp(from.pose.yaw.toDouble(), from.pose.yaw + wrapAngle(to.pose.yaw - from.pose.yaw).toDouble(), t).toFloat(),
			lerp(from.pose.pitch.toDouble(), to.pose.pitch.toDouble(), t).toFloat(),
			lerp(from.pose.roll.toDouble(), to.pose.roll.toDouble(), t).toFloat(),
			lerp(from.pose.fov.toDouble(), to.pose.fov.toDouble(), t).toFloat(),
		)
		CameraEase.SMOOTH -> smooth(keys, index, t)
	}
}

// Cubic Hermite spline whose finite-difference tangents are scaled to each segment's length, so unevenly spaced keys don't overshoot.
// The end keys have zero tangents, so the camera eases in and out.
private fun smooth(keys: List<CameraKey>, index: Int, t: Double): CameraPose {
	val ticks = DoubleArray(keys.size) { keys[it].tick.toDouble() }
	val yaws = DoubleArray(keys.size)
	yaws[0] = keys[0].pose.yaw.toDouble()
	for (i in 1 until keys.size) yaws[i] = yaws[i - 1] + wrapAngle(keys[i].pose.yaw - keys[i - 1].pose.yaw)
	fun channel(value: (Int) -> Double): Double {
		val span = ticks[index + 1] - ticks[index]
		fun tangent(i: Int): Double =
			if (i == 0 || i == keys.lastIndex) 0.0 else (value(i + 1) - value(i - 1)) / (ticks[i + 1] - ticks[i - 1]) * span
		val t2 = t * t
		val t3 = t2 * t
		return (2 * t3 - 3 * t2 + 1) * value(index) + (t3 - 2 * t2 + t) * tangent(index) +
			(-2 * t3 + 3 * t2) * value(index + 1) + (t3 - t2) * tangent(index + 1)
	}
	return CameraPose(
		channel { keys[it].pose.x },
		channel { keys[it].pose.y },
		channel { keys[it].pose.z },
		channel { yaws[it] }.toFloat(),
		channel { keys[it].pose.pitch.toDouble() }.toFloat(),
		channel { keys[it].pose.roll.toDouble() }.toFloat(),
		Math.clamp(channel { keys[it].pose.fov.toDouble() }, MIN_FOV.toDouble(), MAX_FOV.toDouble()).toFloat(),
	)
}

private fun lerp(a: Double, b: Double, t: Double): Double = a + (b - a) * t

private fun wrapAngle(degrees: Float): Float = ((degrees % 360f + 540f) % 360f) - 180f
