package org.polyfrost.keyframe.standalone.editor

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class CameraPathTest {
	private fun key(tick: Int, x: Double, yaw: Float = 0f) = CameraKey(tick, CameraPose(x, 64.0, 0.0, yaw, 0f))

	@Test
	fun noKeysMeansNoPath() {
		assertNull(cameraPose(emptyList(), CameraEase.SMOOTH, 5.0))
	}

	@Test
	fun holdsBeforeFirstAndAfterLast() {
		val keys = listOf(key(10, 0.0), key(20, 10.0))
		assertEquals(0.0, cameraPose(keys, CameraEase.SMOOTH, 0.0)!!.x)
		assertEquals(10.0, cameraPose(keys, CameraEase.SMOOTH, 30.0)!!.x)
	}

	@Test
	fun passesThroughEveryKey() {
		val keys = listOf(key(0, 0.0), key(10, 5.0), key(40, -3.0))
		for (ease in CameraEase.entries) keys.forEach { assertEquals(it.pose.x, cameraPose(keys, ease, it.tick.toDouble())!!.x, 1e-9) }
	}

	@Test
	fun linearIsHalfwayAtMidpoint() {
		assertEquals(5.0, cameraPose(listOf(key(0, 0.0), key(10, 10.0)), CameraEase.LINEAR, 5.0)!!.x, 1e-9)
	}

	@Test
	fun smoothEasesBetweenTwoKeys() {
		val keys = listOf(key(0, 0.0), key(10, 10.0))
		assertEquals(5.0, cameraPose(keys, CameraEase.SMOOTH, 5.0)!!.x, 1e-9)
		assertEquals(0.28, cameraPose(keys, CameraEase.SMOOTH, 1.0)!!.x, 1e-9)
	}

	@Test
	fun yawTakesTheShortWayRound() {
		val keys = listOf(key(0, 0.0, 170f), key(10, 0.0, -170f))
		assertEquals(180f, cameraPose(keys, CameraEase.LINEAR, 5.0)!!.yaw, 1e-4f)
		assertEquals(180f, cameraPose(keys, CameraEase.SMOOTH, 5.0)!!.yaw, 1e-4f)
	}

	@Test
	fun withKeyReplacesSameTickAndSorts() {
		val keys = withKey(listOf(key(20, 1.0), key(5, 2.0)), key(20, 9.0))
		assertEquals(listOf(5, 20), keys.map { it.tick })
		assertEquals(9.0, keys.last().pose.x)
	}

	@Test
	fun movesAlongLookDirection() {
		val south = CameraPose(0.0, 0.0, 0.0, 0f, 0f).moved(1.0, 0.0, 1.0)
		assertEquals(-1.0, south.x, 1e-9)
		assertEquals(1.0, south.z, 1e-9)
	}
}
