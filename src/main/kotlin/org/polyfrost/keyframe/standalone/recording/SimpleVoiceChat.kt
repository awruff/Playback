package org.polyfrost.keyframe.standalone.recording

import de.maxhenkel.voicechat.api.VoicechatPlugin
import de.maxhenkel.voicechat.api.events.ClientReceiveSoundEvent
import de.maxhenkel.voicechat.api.events.ClientSoundEvent
import de.maxhenkel.voicechat.api.events.EventRegistration
import org.polyfrost.keyframe.boot.KeyframeEntrypoint
import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.export.AudioCapture

class SimpleVoiceChat : VoicechatPlugin {
	override fun getPluginId() = Standalone.MOD_ID

	override fun registerEvents(registration: EventRegistration) {
		if (KeyframeEntrypoint.flashback()) return
		registration.registerEvent(ClientReceiveSoundEvent.EntitySound::class.java) {
			val at = AudioCapture.entityPosition(it.entityId)
			val position = VoicePosition(it.entityId, at?.get(0) ?: Double.NaN, at?.get(1) ?: Double.NaN, at?.get(2) ?: Double.NaN, it.distance)
			Recorder.writeVoice(it.id.hashCode(), it.rawAudio, false, position)
		}
		registration.registerEvent(ClientReceiveSoundEvent.LocationalSound::class.java) {
			val position = VoicePosition(null, it.position.x, it.position.y, it.position.z, it.distance)
			Recorder.writeVoice(it.id.hashCode(), it.rawAudio, false, position)
		}
		registration.registerEvent(ClientReceiveSoundEvent.StaticSound::class.java) { Recorder.writeVoice(it.id.hashCode(), it.rawAudio, false) }
		registration.registerEvent(ClientSoundEvent::class.java) { Recorder.writeVoice(SPOKEN, it.rawAudio, false) }
	}

	private companion object {
		const val SPOKEN = 1
	}
}
