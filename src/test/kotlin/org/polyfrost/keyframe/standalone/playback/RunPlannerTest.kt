package org.polyfrost.keyframe.standalone.playback

import org.polyfrost.keyframe.standalone.recording.FRAME_SAMPLES
import kotlin.test.Test
import kotlin.test.assertEquals

class RunPlannerTest {
	private fun frame(tick: Int) = QueuedVoice(1, "Voice chat", tick, false, null, ShortArray(FRAME_SAMPLES))

	private fun plan(planner: RunPlanner, tick: Int): List<Pair<Int, Boolean>> {
		val out = mutableListOf<Pair<Int, Boolean>>()
		planner.plan(tick) { frame, fresh -> out += frame.tick to fresh }
		return out
	}

	@Test
	fun continuousAudioStaysOneRunAndGapsStartNewOnes() {
		val planner = RunPlanner()
		val ticks = (0 until 50).map { it * 2 / 5 } + listOf(40, 40)
		ticks.forEach { planner.pending.addLast(frame(it)) }
		val first = plan(planner, 0)
		assertEquals(true, first.first().second)
		assertEquals(50, first.size)
		assertEquals(false, first.drop(1).any { it.second })
		assertEquals(emptyList(), plan(planner, 30))
		assertEquals(listOf(40 to true, 40 to false), plan(planner, 40))
	}

	@Test
	fun dropsStaleAndLaggingFrames() {
		val planner = RunPlanner()
		planner.pending.addLast(frame(0))
		assertEquals(emptyList(), plan(planner, 100))
		repeat(60) { planner.pending.addLast(frame(100)) }
		assertEquals(26, plan(planner, 100).size)
	}
}
