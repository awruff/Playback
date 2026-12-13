@file:OptIn(ExperimentalOneConfigUiApi::class)

package org.polyfrost.keyframe.standalone.editor

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import org.polyfrost.keyframe.standalone.recording.Recorder
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.ui.v1.components.Chip
import org.polyfrost.oneconfig.api.ui.v1.components.Icon
import org.polyfrost.oneconfig.api.ui.v1.components.NumberField
import org.polyfrost.oneconfig.api.ui.v1.components.Slider
import org.polyfrost.oneconfig.api.ui.v1.components.fadingEdges
import org.polyfrost.oneconfig.api.ui.v1.components.onClick
import org.polyfrost.oneconfig.api.ui.v1.components.rememberInteractionSource
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import kotlin.math.roundToInt

private val FADES = listOf(0 to "Off", 10 to "0.5s", 20 to "1s", 40 to "2s")
private val POSITIONS = listOf(TitlePosition.TOP to "Top", TitlePosition.MIDDLE to "Middle", TitlePosition.BOTTOM to "Bottom")
private const val MAX_TITLE_LENGTH = 80
private val MENU_WIDTH = 190.dp
private val MENU_ITEM_HEIGHT = 28.dp
private const val MAX_TRACK_VOLUME = 2f
private const val TRACK_VOLUME_STEP = 0.05f
private const val WORLD_LIMIT = 30_000_000f
private const val ANGLE_LIMIT = 3600f

internal val inspecting: Boolean get() = Editor.selected != null || Editor.selectedTitle != null || Editor.selectedKey != null

@Composable
internal fun ColumnScope.Inspector() {
	val clipIndex = Editor.selected
	val titleIndex = Editor.selectedTitle
	val clip = clipIndex?.let(Editor.clips::getOrNull)
	val title = titleIndex?.let(Editor.titles::getOrNull)
	val keyRef = Editor.selectedKey
	val key = keyRef?.let(Editor::cameraKey)
	Row(Modifier.fillMaxWidth().padding(bottom = PANEL_GAP), verticalAlignment = Alignment.CenterVertically) {
		Label(
			when {
				clip != null -> "Clip ${clipIndex + 1}"
				title != null -> "Title"
				key != null -> "Camera keyframe"
				else -> ""
			},
			Modifier.weight(1f),
			size = 15.sp,
			weight = FontWeight.SemiBold,
		)
		PanelIcon("close", "Close") {
			Editor.selected = null
			Editor.selectedTitle = null
			Editor.selectedKey = null
		}
	}
	val scroll = rememberScrollState()
	Column(Modifier.weight(1f).fadingEdges(scroll, OneConfigTheme.current.sidebarBackground).verticalScroll(scroll).padding(bottom = 12.dp)) {
		when {
			clip != null -> ClipInspector(clipIndex, clip)
			title != null -> key(titleIndex) { TitleInspector(titleIndex, title) }
			key != null -> key(keyRef) { KeyInspector(keyRef, key) }
		}
	}
}

@Composable
private fun ClipInspector(index: Int, clip: TimelineClip) {
	val info = Editor.info(clip)
	Label(info?.let(Editor::label) ?: clip.file, color = muted(), size = 12.sp)
	Label("${formatTimecode(clip.duration)} long", color = muted(), size = 11.sp)
	SmallHeading("Speed")
	ChipRow {
		SPEEDS.forEach { speed -> Chip(formatSpeed(speed), clip.speed == speed, { Editor.changeClip(index) { it.copy(speed = speed) } }) }
	}
	SmallHeading("Fade in")
	FadeChips(clip.fadeIn) { ticks -> Editor.changeClip(index) { it.copy(fadeIn = ticks) } }
	SmallHeading("Fade out")
	FadeChips(clip.fadeOut) { ticks -> Editor.changeClip(index) { it.copy(fadeOut = ticks) } }
	if (index < Editor.clips.lastIndex) {
		SmallHeading("Blend into the next clip")
		FadeChips(clip.crossfade) { ticks -> Editor.changeClip(index) { it.copy(crossfade = ticks) } }
	}
	val tracks = info?.tracks.orEmpty()
	if (tracks.isNotEmpty()) {
		SmallHeading("Audio tracks")
		tracks.forEach { track -> key(track) { TrackVolume(index, clip, track) } }
	}
	SmallHeading("Camera")
	val keys = clip.shownCamera.size
	Label(
		when (keys) {
			0 -> "Shows what the player saw. Press F to fly the camera and I to save a keyframe."
			1 -> "Holds 1 keyframe for the whole clip. Add another to move the camera."
			else -> "Follows a path through $keys keyframes."
		},
		color = muted(),
		size = 11.sp,
		lines = 3,
	)
	if (clip.camera.isNotEmpty()) {
		ChipRow {
			CameraEase.entries.forEach { ease -> Chip(ease.label, clip.cameraEase == ease, { Editor.changeClip(index) { it.copy(cameraEase = ease) } }) }
		}
		ActionButton("Use the player's view", "eye", Modifier.padding(top = 6.dp)) { Editor.clearCamera(index) }
	}
	Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(PANEL_GAP)) {
		ActionButton("Duplicate", "copy-plus") { Editor.duplicate(index) }
		ActionButton("Delete", "trash") { Editor.deleteSelected() }
	}
}

@Composable
private fun TrackVolume(index: Int, clip: TimelineClip, track: String) {
	val saved = clip.volumes[track] ?: 1f
	var volume by remember(saved) { mutableStateOf(saved) }
	Slider(
		volume,
		{ volume = it },
		Modifier.fillMaxWidth().padding(bottom = 6.dp),
		range = 0f..MAX_TRACK_VOLUME,
		step = TRACK_VOLUME_STEP,
		label = track,
		valueText = { "${(it * 100).roundToInt()}%" },
		onValueChangeFinished = { Editor.changeClip(index) { it.copy(volumes = it.volumes + (track to volume)) } },
	)
}

@Composable
private fun FadeChips(current: Int, onPick: (Int) -> Unit) {
	ChipRow {
		FADES.forEach { (ticks, label) -> Chip(label, current == ticks, { onPick(ticks) }) }
	}
}

@Composable
private fun TitleInspector(index: Int, title: TimelineTitle) {
	SmallHeading("Text")
	TextInput(title.text, Modifier.fillMaxWidth(), filter = { it.take(MAX_TITLE_LENGTH) }) { text ->
		Editor.changeTitle(index) { it.copy(text = text) }
		text
	}
	SmallHeading("Position")
	ChipRow {
		POSITIONS.forEach { (position, label) -> Chip(label, title.position == position, { Editor.changeTitle(index) { it.copy(position = position) } }) }
	}
	SmallHeading("Size")
	ChipRow {
		TitleSize.entries.forEach { size -> Chip(size.label, title.size == size, { Editor.changeTitle(index) { it.copy(size = size) } }) }
	}
	Label(
		"Shows from ${formatTimecode(title.start)} for ${formatTimecode(title.end - title.start)}. Drag it on the timeline to move it.",
		Modifier.padding(top = 12.dp),
		muted(),
		11.sp,
		lines = 3,
	)
	Row(Modifier.padding(top = 16.dp)) {
		ActionButton("Delete", "trash") { Editor.deleteSelected() }
	}
}

@Composable
private fun KeyInspector(ref: KeyRef, key: CameraKey) {
	val pose = key.pose
	Label("At ${Editor.keyTime(ref)?.let(::formatTimecode) ?: "?"}", color = muted(), size = 12.sp)
	SmallHeading("Position")
	Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
		PoseField("X", pose.x.toFloat(), Modifier.weight(1f), -WORLD_LIMIT..WORLD_LIMIT, 2) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(x = v.toDouble())) } }
		PoseField("Y", pose.y.toFloat(), Modifier.weight(1f), -WORLD_LIMIT..WORLD_LIMIT, 2) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(y = v.toDouble())) } }
		PoseField("Z", pose.z.toFloat(), Modifier.weight(1f), -WORLD_LIMIT..WORLD_LIMIT, 2) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(z = v.toDouble())) } }
	}
	SmallHeading("Rotation")
	Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
		PoseField("Yaw", pose.yaw, Modifier.weight(1f), -ANGLE_LIMIT..ANGLE_LIMIT, 1) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(yaw = v)) } }
		PoseField("Pitch", pose.pitch, Modifier.weight(1f), -90f..90f, 1) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(pitch = v)) } }
		PoseField("Tilt", pose.roll, Modifier.weight(1f), -180f..180f, 1) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(roll = v)) } }
	}
	SmallHeading("Field of view")
	PoseField("FOV", pose.fov, Modifier.fillMaxWidth(), MIN_FOV..MAX_FOV, 0) { v -> Editor.changeCameraKey(ref) { it.copy(pose = it.pose.copy(fov = v)) } }
	Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(PANEL_GAP)) {
		ActionButton("Use this view", "eye") { Editor.setKeyToView(ref) }
		ActionButton("Delete", "trash") { Editor.deleteSelected() }
	}
	Label(
		"Use this view copies what the preview shows right now, so fly there first.",
		Modifier.padding(top = 8.dp),
		muted(),
		11.sp,
		lines = 3,
	)
}

@Composable
private fun PoseField(label: String, value: Float, modifier: Modifier, range: ClosedFloatingPointRange<Float>, decimals: Int, onChange: (Float) -> Unit) {
	Column(modifier) {
		Label(label, color = muted(), size = 11.sp)
		NumberField(value, onChange, Modifier.fillMaxWidth(), range = range, step = if (decimals == 0) 1f else 0.1f, decimals = decimals, commitOnType = false)
	}
}

private class MenuEntry(val label: String, val icon: String?, val enabled: Boolean = true, val action: () -> Unit)

private fun entries(menu: ContextMenu): List<MenuEntry> = when {
	menu.clip != null -> {
		val clip = Editor.clips.getOrNull(menu.clip)
		listOfNotNull(
			MenuEntry("Split here", "scissors") { Editor.cutAt(menu.time) },
			MenuEntry("Duplicate", "copy-plus") { Editor.duplicate(menu.clip) },
			MenuEntry("Copy", "copy") { Editor.copySelected() },
			MenuEntry("Delete", "trash") { Editor.deleteSelected() },
			clip?.let { MenuEntry("Show in folder", "folder") { Editor.reveal(Recorder.replayFile(it.file)) } },
		)
	}
	menu.title != null -> listOf(
		MenuEntry("Delete title", "trash") { Editor.deleteSelected() },
	)
	menu.key != null -> listOf(
		MenuEntry("Go to keyframe", KEYFRAME_ICON) { Editor.jumpToKey(menu.key) },
		MenuEntry("Use the current view", "eye") { Editor.setKeyToView(menu.key) },
		MenuEntry("Delete keyframe", "trash") { Editor.deleteSelected() },
	)
	else -> listOf(
		MenuEntry("Add a title here", "text") { Editor.addTitle(menu.time) },
		MenuEntry("Add a camera keyframe at the playhead", KEYFRAME_ICON, Editor.clips.isNotEmpty()) { Editor.addCameraKey() },
		MenuEntry("Paste", "clipboard", Editor.canPaste) { Editor.paste() },
		MenuEntry("Cut out menus", "eye-off", Editor.hasMenuTime) { Editor.removeMenus() },
	)
}

@Composable
internal fun ContextMenuLayer(menu: ContextMenu) {
	val theme = OneConfigTheme.current
	val items = entries(menu)
	BoxWithConstraints(Modifier.fillMaxSize().pointerInput(menu) { detectTapGestures { Editor.menu = null } }) {
		val density = LocalDensity.current
		val width = with(density) { MENU_WIDTH.toPx() }
		val height = with(density) { (MENU_ITEM_HEIGHT * items.size + 8.dp).toPx() }
		val x = minOf(menu.x, constraints.maxWidth - width).toInt()
		val y = minOf(menu.y, constraints.maxHeight - height).toInt()
		Column(
			Modifier.offset { IntOffset(x, y) }
				.width(MENU_WIDTH)
				.clip(theme.buttonShape)
				.background(theme.popupBackground)
				.border(1.dp, theme.borderColor, theme.buttonShape)
				.pointerInput(Unit) { detectTapGestures {} }
				.padding(4.dp),
		) {
			items.forEach { MenuItem(it) }
		}
	}
}

@Composable
private fun MenuItem(entry: MenuEntry) {
	val theme = OneConfigTheme.current
	val source = rememberInteractionSource()
	val hovered by source.collectIsHoveredAsState()
	val background by animateColorAsState(if (hovered && entry.enabled) theme.chipBackground else Color.Transparent)
	val color = if (entry.enabled) theme.textColor else theme.textColorSecondary
	Row(
		Modifier.fillMaxWidth()
			.height(MENU_ITEM_HEIGHT)
			.clip(theme.buttonShape)
			.background(background)
			.hoverable(source)
			.onClick(source, entry.enabled) {
				Editor.menu = null
				entry.action()
			}
			.padding(horizontal = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
		horizontalArrangement = Arrangement.spacedBy(8.dp),
	) {
		Box(Modifier.size(14.dp)) { if (entry.icon != null) Icon(entry.icon, null, Modifier.size(14.dp), color) }
		Label(entry.label, color = color, size = 12.sp)
	}
}
