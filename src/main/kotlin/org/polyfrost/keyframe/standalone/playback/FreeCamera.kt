package org.polyfrost.keyframe.standalone.playback

import org.polyfrost.keyframe.standalone.compat.realNanos
import org.polyfrost.keyframe.standalone.editor.CameraEase
import org.polyfrost.keyframe.standalone.editor.CameraKey
import org.polyfrost.keyframe.standalone.editor.CameraPose
import org.polyfrost.keyframe.standalone.editor.MAX_FOV
import org.polyfrost.keyframe.standalone.editor.MIN_FOV
import org.polyfrost.keyframe.standalone.editor.cameraPose

private const val BASE_SPEED = 6.0
private const val BOOST = 4.0
private const val MIN_SPEED = 0.25
private const val MAX_SPEED = 128.0
private const val MAX_FRAME_SECONDS = 0.1
private const val LOOK_DEGREES_PER_PIXEL = 0.15f
private const val TILT_DEGREES_PER_SECOND = 45.0
private const val ZOOM_DEGREES_PER_SECOND = 30.0

enum class FlyInput { FORWARD, BACK, LEFT, RIGHT, UP, DOWN, BOOST, TILT_LEFT, TILT_RIGHT, ZOOM_IN, ZOOM_OUT }

object FreeCamera {
	private var keys: List<CameraKey> = emptyList()
	private var ease = CameraEase.SMOOTH
	private var lastFrame = 0L
	private var startFov = 70f

	var fly: CameraPose? = null
		private set
	var speed = BASE_SPEED
		private set
	val held = HashSet<FlyInput>()

	var seen: CameraPose? = null
		private set
	var current: CameraPose? = null
		private set

	val engaged: Boolean
		get() = Keyframe.active && (fly != null || keys.isNotEmpty())

	fun load(keys: List<CameraKey>, ease: CameraEase) {
		this.keys = keys
		this.ease = ease
	}

	fun startFlying(from: CameraPose?) {
		val pose = from ?: seen ?: return
		fly = pose
		startFov = pose.fov
		lastFrame = 0L
	}

	fun resetLens() {
		fly = fly?.copy(roll = 0f, fov = startFov)
	}

	fun stopFlying() {
		fly = null
		held.clear()
	}

	fun look(dx: Float, dy: Float) {
		val pose = fly ?: return
		fly = pose.copy(
			yaw = pose.yaw + dx * LOOK_DEGREES_PER_PIXEL,
			pitch = Math.clamp(pose.pitch + dy * LOOK_DEGREES_PER_PIXEL, -90f, 90f),
		)
	}

	fun zoom(steps: Float) {
		val pose = fly ?: return
		fly = pose.copy(fov = Math.clamp(pose.fov + steps * 2f, MIN_FOV, MAX_FOV))
	}

	fun roll(degrees: Float) {
		val pose = fly ?: return
		fly = pose.copy(roll = pose.roll + degrees)
	}

	fun changeSpeed(steps: Float) {
		speed = Math.clamp(speed * Math.pow(1.25, steps.toDouble()), MIN_SPEED, MAX_SPEED)
	}

	fun reset() {
		keys = emptyList()
		stopFlying()
		seen = null
		current = null
	}

	fun frame(time: Double): CameraPose? {
		val pose = fly?.let(::move) ?: cameraPose(keys, ease, time)
		current = pose.takeIf { Keyframe.active }
		return current
	}

	fun saw(pose: CameraPose) {
		seen = pose
	}

	private fun move(pose: CameraPose): CameraPose {
		val now = realNanos()
		val seconds = if (lastFrame == 0L) 0.0 else minOf((now - lastFrame) / 1e9, MAX_FRAME_SECONDS)
		lastFrame = now
		if (held.isEmpty() || seconds <= 0.0) return pose
		val boost = if (FlyInput.BOOST in held) BOOST else 1.0
		val step = speed * seconds * boost
		fun axis(plus: FlyInput, minus: FlyInput) = (if (plus in held) 1.0 else 0.0) - (if (minus in held) 1.0 else 0.0)
		val moved = pose.moved(
			axis(FlyInput.FORWARD, FlyInput.BACK) * step,
			axis(FlyInput.UP, FlyInput.DOWN) * step,
			axis(FlyInput.RIGHT, FlyInput.LEFT) * step,
		)
		return moved.copy(
			roll = (moved.roll + axis(FlyInput.TILT_RIGHT, FlyInput.TILT_LEFT) * TILT_DEGREES_PER_SECOND * seconds * boost).toFloat(),
			fov = Math.clamp(moved.fov + axis(FlyInput.ZOOM_OUT, FlyInput.ZOOM_IN) * ZOOM_DEGREES_PER_SECOND * seconds * boost, MIN_FOV.toDouble(), MAX_FOV.toDouble()).toFloat(),
		).also { fly = it }
	}
}
