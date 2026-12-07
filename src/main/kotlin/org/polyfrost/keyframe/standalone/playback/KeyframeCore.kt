package org.polyfrost.keyframe.standalone.playback

import io.netty.channel.embedded.EmbeddedChannel
import net.minecraft.SharedConstants
import net.minecraft.client.Minecraft
//? if >=1.21.1 {
import net.minecraft.client.gui.screens.LevelLoadingScreen
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.client.player.LocalPlayer
import net.minecraft.network.chat.Component
//?}
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screens.TitleScreen
import net.minecraft.network.Connection
import org.polyfrost.keyframe.standalone.Channels
import org.polyfrost.keyframe.standalone.Standalone
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.editor.Editor
import org.polyfrost.keyframe.standalone.editor.EditorScreen
import org.polyfrost.keyframe.standalone.export.AudioCapture
import org.polyfrost.keyframe.standalone.export.Export
import org.polyfrost.keyframe.standalone.export.ExportSettings
import org.polyfrost.keyframe.standalone.export.MAX_PRE_ROLL_TICKS
import org.polyfrost.keyframe.standalone.export.exportFrames
import org.polyfrost.keyframe.standalone.recording.Clip
import org.polyfrost.keyframe.standalone.recording.EntryTracker
import org.polyfrost.keyframe.standalone.recording.Recorder
import org.polyfrost.keyframe.standalone.recording.ReplayFile
import org.polyfrost.keyframe.standalone.recording.ReplayHeader
import org.polyfrost.keyframe.standalone.recording.ReplayReader
import org.polyfrost.keyframe.standalone.recording.ReplayRecord
import org.slf4j.LoggerFactory
import java.io.IOException
import java.nio.file.Path
import java.util.BitSet

private const val ROLL_BUDGET_NANOS = 25_000_000L
private const val SETTLE_TICKS = 5
private val CARRIED_TYPES = setOf(ReplayFile.SNAPSHOT, ReplayFile.SCREEN_TRANSITION, ReplayFile.SCREEN_STATE, ReplayFile.CHANNEL, ReplayFile.CHAT_HISTORY)

internal fun entryBefore(entries: List<Int>, tick: Int): Int = entries.lastOrNull { it <= tick } ?: 0

abstract class KeyframeCore {
	private val LOGGER = LoggerFactory.getLogger(Standalone.MOD_ID)

	protected abstract val blockedConfig: BitSet?
	protected abstract val blockedPlay: BitSet
	protected abstract val loginPlay: BitSet
	protected abstract val worldChangePlay: BitSet
	protected abstract val noisyPlay: BitSet
	protected abstract val chatPlay: BitSet

	protected open val hidesLoadingScreen = false

	protected open val levelReady: Boolean
		get() = true

	protected abstract fun openChannel(header: ReplayHeader): Pair<EmbeddedChannel, Connection>

	protected abstract fun frame(payload: ByteArray, skips: (Int) -> Boolean): Any?

	internal abstract fun clearWorld(level: ClientLevel, player: LocalPlayer)

	internal abstract fun playRate(session: Session): Float

	protected open fun started() {}

	protected open fun stopped() {}

	protected open fun ticked(tick: Int) {}

	open fun sampleChatHistory(): ByteArray? = null

	protected open fun onChatHistory(payload: ByteArray) {}

	protected open fun onChatLine(payload: ByteArray) {}

	private var session: Session? = null

	val active: Boolean
		get() = session != null

	private var optionsSaveDeferred = false

	fun deferOptionsSave(): Boolean {
		if (active) optionsSaveDeferred = true
		return active
	}

	val tick: Int
		get() = session?.tick ?: 0

	val previewing: Boolean
		get() = session?.preview == true

	val file: Path?
		get() = session?.file

	val silentExport: Boolean
		get() = session?.export?.audio == false

	val blocksInput: Boolean
		get() = active && !previewing

	private var replayingChat = false

	val blocksChat: Boolean
		get() = active && !replayingChat

	val mutesChatEvents: Boolean
		get() = session?.let { it.export == null } == true

	val loaded: Boolean
		get() = Minecraft.getInstance().let { it.level != null && it.gui.screen() !is LevelLoadingScreen } && levelReady

	val inMenu: Boolean
		get() = session?.worldChanged == true && Minecraft.getInstance().level == null

	val settled: Boolean
		get() = session?.let { (loaded || inMenu) && it.tick >= it.rollTo } == true

	val rolling: Boolean
		get() = session?.let { it.preview && it.tick < it.rollTo } == true

	val canRewind: Boolean
		get() = session?.worldChanged == false

	val held: Boolean
		get() = session?.let { it.preview && !it.playing && it.settle == 0 && it.tick >= it.rollTo && loaded } == true

	var playing: Boolean
		get() = session?.playing == true
		set(value) {
			session?.playing = value
		}

	var speed: Int
		get() = session?.speed ?: 1
		set(value) {
			session?.speed = value
		}

	var clipSpeed: Float
		get() = session?.clipSpeed ?: 1f
		set(value) {
			session?.clipSpeed = value
		}

	fun start(file: Path, export: ExportSettings? = null, range: Clip? = null, preview: Boolean = false, entries: List<Int> = emptyList()) {
		val mc = Minecraft.getInstance()
		check(session == null && mc.level == null) { "Keyframe starts only from outside a world" }
		Recorder.finish()
		val protocol = SharedConstants.getCurrentVersion().protocolVersion()
		val clip = range ?: ReplayReader(file, protocol).use { it.lastClip() } ?: error("$file has no recorded clip")
		if (export?.audio == true) AudioCapture.arm()
		val reader = ReplayReader(file, protocol)
		val (channel, connection) = openChannel(reader.header)
		val session = Session(file, reader, channel, connection, clip, export, preview, entries)
		session.origin = entryBefore(entries, session.rollTo)
		this.session = session
		Puppet.begin(sideReader(session))
		ScreenReplay.begin(sideReader(session))
		Voice.begin(sideReader(session), export != null)
		skipToOrigin(session)
		started()
	}

	/** Moves a running preview to [tick] in place, or returns false when it has to start over from another entry point. */
	fun moveTo(tick: Int): Boolean {
		val session = session ?: return false
		val entry = entryBefore(session.entries, tick)
		if (tick >= session.tick) {
			if (entry > session.tick) return false
			seek(tick)
			return true
		}
		return entry == session.origin && rewind(tick)
	}

	private fun seek(tick: Int) {
		val session = session ?: return
		if (tick <= session.tick) return
		session.rollTo = tick
		session.settle = SETTLE_TICKS
	}

	private fun rewind(tick: Int): Boolean {
		val session = session ?: return false
		val mc = Minecraft.getInstance()
		val level = mc.level ?: return false
		val player = mc.player ?: return false
		if (!session.preview || !loaded || session.worldChanged) return false
		val readers = try {
			listOf(ReplayReader(session.file, session.reader.header.protocol)) + List(3) { sideReader(session) }
		} catch (e: IOException) {
			LOGGER.warn("Could not reopen {}", session.file, e)
			return false
		}
		session.reader.close()
		Puppet.end()
		ScreenReplay.end()
		Channels.clearReplayed()
		session.reader = readers[0]
		Puppet.begin(readers[1])
		ScreenReplay.begin(readers[2])
		Voice.begin(readers[3], session.export != null)
		LocalEvents.clearLoops()
		session.tick = 0
		session.pending = null
		session.rollTo = tick
		session.settle = SETTLE_TICKS
		session.rewound = true
		clearWorld(level, player)
		skipToOrigin(session)
		return true
	}

	private fun sideReader(session: Session) = ReplayReader(session.file, session.reader.header.protocol).apply { skipBefore(session.origin) }

	// Everything before the origin belongs to an earlier world. Only records that carry state across a world change
	// get applied, and packet payloads are never copied out of the chunk.
	private fun skipToOrigin(session: Session) {
		if (session.origin <= 0) return
		val entries = EntryTracker()
		while (true) {
			val record = session.reader.next { type, tick -> tick >= session.origin || type in CARRIED_TYPES } ?: break
			if (entries.isEntry(record) && record.tick >= session.origin) {
				session.pending = record
				session.tick = record.tick - 1
				return
			}
			when (record.type) {
				ReplayFile.SNAPSHOT -> Puppet.onSnapshot(record)
				ReplayFile.SCREEN_TRANSITION -> ScreenReplay.onTransition(record)
				ReplayFile.SCREEN_STATE -> ScreenReplay.onState(record)
				ReplayFile.CHANNEL -> Channels.onRecord(record)
				ReplayFile.CHAT_HISTORY -> onChatHistory(record.payload)
			}
		}
	}

	fun allowsScreen(screen: Screen?): Boolean {
		if (!previewing || Editor.away || screen is EditorScreen) return true
		if (screen is LevelLoadingScreen) return !hidesLoadingScreen
		ScreenReplay.adopt(screen)
		// The level loading screen may have replaced the editor. Whatever closes it has to put the editor back,
		// otherwise the replayed world and its menus fill the window until the next tick.
		if (Minecraft.getInstance().gui.screen() !is EditorScreen) Minecraft.getInstance().gui.setScreen(EditorScreen())
		return false
	}

	@JvmOverloads
	fun stop(next: Screen = TitleScreen()) {
		val session = session ?: return
		this.session = null
		if (Export.active) Export.cancel()
		LocalEvents.clearLoops()
		session.reader.close()
		Puppet.end()
		ScreenReplay.end()
		Voice.end()
		Channels.clearReplayed()
		session.connection.disconnect(Component.literal("Keyframe ended"))
		Minecraft.getInstance().disconnect(next, false)
		stopped()
		AudioCapture.disarm()
		if (optionsSaveDeferred) {
			optionsSaveDeferred = false
			Minecraft.getInstance().options.save()
		}
	}

	fun pump() {
		val session = session ?: return
		LocalEvents.muted { pump(session) }
	}

	private fun pump(session: Session) {
		Voice.pump(session.preview && !session.playing)
		if (Minecraft.getInstance().level == null) session.connection.tick()
		ScreenReplay.flush()

		if (session.tick < session.rollTo) {
			val deadline = System.nanoTime() + ROLL_BUDGET_NANOS
			do advance(session) while (session.tick < session.rollTo && System.nanoTime() < deadline)
			return
		}

		if (settled) LocalEvents.settleLoops()

		if (session.preview) {
			if (session.settle > 0) session.settle--
			val rate = playRate(session)
			if (session.playing) {
				session.carry += session.speed * rate
				val steps = session.carry.toInt()
				session.carry -= steps
				repeat(minOf(steps, session.clip.end - session.tick)) { advance(session) }
				ScreenReplay.tickPreview()
			}
			return
		}

		if (session.export != null) {
			if (!loaded && !inMenu && !session.exporting) return advance(session)
			if (!holdForExport(session)) return stop()
			if (!session.exporting) return
		}
		if (session.tick >= session.clip.end) {
			if (session.export == null) stop()
			return
		}
		advance(session)
	}

	private fun holdForExport(session: Session): Boolean {
		if (!session.handedOff) {
			session.handedOff = true
			val ticks = session.clip.end - session.clip.start
			Export.start(session.export!!, exportFrames(ticks, session.export.fps, session.export.speed), session.clip.start)
		}
		if (Export.active) {
			session.exporting = true
			return true
		}
		return !session.exporting && Export.busy
	}

	private fun advance(session: Session) {
		session.tick++
		ticked(session.tick)
		Voice.advance(session.tick, session.tick >= session.rollTo)
		if (session.tick < session.rollTo && loaded) {
			Minecraft.getInstance().gui.hud.tick(false)
			Puppet.ageWhileRolling()
		}
		while (true) {
			val record = session.pending ?: session.reader.next() ?: return
			if (record.tick > session.tick) {
				session.pending = record
				return
			}
			session.pending = null
			when (record.type) {
				ReplayFile.CONFIG_FRAME -> blockedConfig?.let { blocked -> if (!session.rewound) feed(record, null) { blocked[it] } }
				ReplayFile.PLAY_FRAME -> feed(record, chatPlay) { skipsPlay(session, it) }
				ReplayFile.SNAPSHOT -> Puppet.onSnapshot(record)
				ReplayFile.EVENT -> LocalEvents.replay(record, session.tick >= session.rollTo)
				ReplayFile.SCREEN_TRANSITION -> ScreenReplay.onTransition(record)
				ReplayFile.SCREEN_STATE -> ScreenReplay.onState(record)
				ReplayFile.CHANNEL -> Channels.onRecord(record)
				ReplayFile.CHAT_HISTORY -> onChatHistory(record.payload)
				ReplayFile.CHAT_LINE -> onChatLine(record.payload)
				ReplayFile.SESSION_BREAK -> crossBreak(session)
			}
		}
	}

	private fun crossBreak(session: Session) {
		LocalEvents.clearLoops()
		session.worldChanged = true
		session.rewound = false
		Puppet.clearSnapshot()
		ScreenReplay.adopt(null)
		session.connection.disconnect(Component.literal("Keyframe session ended"))
		Minecraft.getInstance().disconnect(if (session.preview) EditorScreen() else TitleScreen(), false)
		val (channel, connection) = openChannel(session.reader.header)
		session.channel = channel
		session.connection = connection
	}

	fun onChannelException(cause: Throwable) {
		LOGGER.error("Replayed packet failed", cause)
	}

	private fun skipsPlay(session: Session, id: Int): Boolean {
		if (worldChangePlay[id]) {
			session.worldChanged = true
			session.rewound = false
		}
		return blockedPlay[id] ||
			(session.rewound && loginPlay[id]) ||
			(session.preview && session.tick < session.rollTo && noisyPlay[id])
	}

	private fun feed(record: ReplayRecord, chat: BitSet?, skips: (Int) -> Boolean) {
		try {
			var isChat = false
			val packet = frame(record.payload) { id -> isChat = chat?.get(id) == true; skips(id) } ?: return
			replayingChat = isChat
			try {
				session?.channel?.writeInbound(packet)
			} finally {
				replayingChat = false
			}
		} catch (e: Exception) {
			LOGGER.error("Could not replay frame at tick {}", record.tick, e)
		}
	}

	internal class Session(
		val file: Path,
		var reader: ReplayReader,
		var channel: EmbeddedChannel,
		var connection: Connection,
		val clip: Clip,
		val export: ExportSettings?,
		val preview: Boolean,
		val entries: List<Int>,
	) {
		var origin = 0
		var rollTo = if (preview) clip.start else clip.start - minOf(clip.start, MAX_PRE_ROLL_TICKS)
		var playing = false
		var speed = 1
		var clipSpeed = 1f
		var carry = 0f
		var slowed = false
		var settle = SETTLE_TICKS
		var tick = 0
		var pending: ReplayRecord? = null
		var handedOff = false
		var exporting = false
		var rewound = false
		var worldChanged = false
	}
}
