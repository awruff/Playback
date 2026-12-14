@file:OptIn(ExperimentalOneConfigUiApi::class, ExperimentalLayoutApi::class)

package org.polyfrost.keyframe.standalone.editor

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.VisibilityThreshold
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.border
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.toArgb
import androidx.compose.foundation.focusable
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.findRootCoordinates
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.mojang.blaze3d.platform.InputConstants
import kotlin.math.roundToInt
import net.minecraft.client.Minecraft
import org.polyfrost.keyframe.standalone.StandaloneConfig
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.export.PreviewFrame
import org.polyfrost.keyframe.standalone.export.PreviewTexture
import org.polyfrost.keyframe.standalone.playback.FlyInput
import org.polyfrost.keyframe.standalone.playback.FreeCamera
import org.polyfrost.keyframe.standalone.recording.RecordingInfo
import org.polyfrost.keyframe.standalone.recording.dayLabel
import org.polyfrost.keyframe.standalone.recording.recordedDay
import java.time.LocalDate
//? if >=1.21.1 {
import net.minecraft.client.gui.GuiGraphicsExtractor
//?} else {
/*import net.minecraft.client.gui.GuiElement
*///?}
import org.polyfrost.oneconfig.api.ui.v1.ExperimentalOneConfigUiApi
import org.polyfrost.oneconfig.api.config.v1.MetaKeys
import org.polyfrost.oneconfig.api.config.v1.Property
import org.polyfrost.oneconfig.api.config.v1.get
import org.polyfrost.oneconfig.api.ui.v1.components.LabeledField
import org.polyfrost.oneconfig.api.ui.v1.components.NumberField
import org.polyfrost.oneconfig.api.ui.v1.components.PanelSection
import org.polyfrost.oneconfig.api.ui.v1.components.SectionHeader
import org.polyfrost.oneconfig.api.ui.v1.components.SegmentedChips
import org.polyfrost.oneconfig.api.ui.v1.components.Select
import org.polyfrost.oneconfig.api.ui.v1.components.TabItem
import org.polyfrost.oneconfig.api.ui.v1.components.TabRow
import org.polyfrost.oneconfig.api.ui.v1.components.TabStyle
import org.polyfrost.oneconfig.api.ui.v1.components.TextField
import org.polyfrost.oneconfig.api.ui.v1.components.ToggleControl
import org.polyfrost.oneconfig.api.ui.v1.components.ToggleRow
import org.polyfrost.oneconfig.api.ui.v1.a11y.Motion
import org.polyfrost.oneconfig.api.ui.v1.components.Chip
import org.polyfrost.oneconfig.api.ui.v1.components.Icon
import org.polyfrost.oneconfig.api.ui.v1.components.IconButton
import org.polyfrost.oneconfig.api.ui.v1.components.Text
import org.polyfrost.oneconfig.api.ui.v1.components.Tooltip
import org.polyfrost.oneconfig.api.ui.v1.components.fadingEdges
import org.polyfrost.oneconfig.api.ui.v1.components.onClick
import org.polyfrost.oneconfig.api.ui.v1.components.rememberInteractionSource
import org.polyfrost.oneconfig.api.ui.v1.keybind.TextInputFocus
import org.polyfrost.oneconfig.api.ui.v1.keybind.trackTextInputFocus
import org.polyfrost.oneconfig.api.ui.v1.theme.OneConfigTheme
import org.polyfrost.oneconfig.api.ui.v1.theme.ProvideOneConfigTheme
import org.polyfrost.oneconfig.api.ui.v1.theme.concentric
import org.polyfrost.compose.minecraft.screen.ComposeScreen

private const val PLAY_ICON = "/assets/keyframe/ico/play.svg"
private const val PAUSE_ICON = "/assets/keyframe/ico/pause.svg"
private const val CAMERA_ICON = "/assets/keyframe/ico/camera.svg"
internal const val KEYFRAME_ICON = "/assets/keyframe/ico/keyframe.svg"
private val FLY_KEYS = setOf(
	InputConstants.KEY_W, InputConstants.KEY_A, InputConstants.KEY_S, InputConstants.KEY_D,
	InputConstants.KEY_SPACE, InputConstants.KEY_LSHIFT, InputConstants.KEY_RSHIFT,
	InputConstants.KEY_LCONTROL, InputConstants.KEY_RCONTROL,
	InputConstants.KEY_Q, InputConstants.KEY_E, InputConstants.KEY_Z, InputConstants.KEY_X,
)
internal val FLY_INPUTS = mapOf(
	Key.W to FlyInput.FORWARD,
	Key.S to FlyInput.BACK,
	Key.A to FlyInput.LEFT,
	Key.D to FlyInput.RIGHT,
	Key.Spacebar to FlyInput.UP,
	Key.ShiftLeft to FlyInput.DOWN,
	Key.ShiftRight to FlyInput.DOWN,
	Key.CtrlLeft to FlyInput.BOOST,
	Key.CtrlRight to FlyInput.BOOST,
	Key.Q to FlyInput.TILT_LEFT,
	Key.E to FlyInput.TILT_RIGHT,
	Key.Z to FlyInput.ZOOM_IN,
	Key.X to FlyInput.ZOOM_OUT,
)

private class Shape(val name: String, val wide: Int, val tall: Int)

private val SHAPES = listOf(
	Shape("Wide", 16, 9),
	Shape("Vertical", 9, 16),
	Shape("Square", 1, 1),
	Shape("Classic", 4, 3),
)
private val SIZES = mapOf(1080 to "1080p", 1440 to "1440p", 2160 to "4K")
private val SETTINGS = listOf("sizeTarget", "motionBlur", "audio", "hud")
private val MORE_SETTINGS = listOf("blurSamples", "shutterAngle", "container", "autoEncoder", "encoder", "quality", "colorFormat", "keyframeInterval", "preview", "outputFolder", "extraArgs", "ffmpegPath")
private const val MAX_NAME_LENGTH = 64

internal val PANEL_PADDING = 12.dp
internal val PANEL_GAP = 8.dp
private val CONTROL_HEIGHT = 32.dp
private val ICON_BUTTON_SIZE = 26.dp
private const val BACKDROP_ALPHA = 0.5f
internal const val FADE_MILLIS = 150
private const val PRESS_SCALE = 0.97f
private val DANGER = Color(0xFFE35B5B)
private val DIALOG_WIDTH = 340.dp
private var focusedInput: () -> Rect = { Rect.Zero }

internal fun <T> panelMotion(threshold: T? = null): FiniteAnimationSpec<T> =
	if (!Motion.reduced) spring(Spring.DampingRatioNoBouncy, Spring.StiffnessMediumLow, threshold) else snap()

class EditorScreen : ComposeScreen(RenderMode.ON_DEMAND) {
	private var backdrop = Color.Transparent

	@Composable
	override fun compose() {
		ProvideOneConfigTheme {
			backdrop = OneConfigTheme.current.pageBackground.copy(alpha = BACKDROP_ALPHA)
			Box(Modifier.fillMaxSize()) {
				EditorPages()
				Editor.menu?.let { ContextMenuLayer(it) }
				Crossfade(Editor.deleting, animationSpec = tween(FADE_MILLIS)) { if (it != null) DeleteDialog(it) }
			}
		}
	}

	//? if >=1.21.11 {
	override fun blurAlpha(): Float = 1f

	// PreviewTexture.capture() hooks processBlurEffect, which GuiRenderer only calls when a blur stratum exists
	override fun extractBlurredBackground(ctx: GuiGraphicsExtractor) = ctx.blurBeforeThisStratum()
	//?}

	//? if >=1.21.1 {
	//? if >=26.4 {
	override fun extractBackground(ctx: GuiGraphicsExtractor) {
		super.extractBackground(ctx)
	//?} else {
	/*override fun extractBackground(ctx: GuiGraphicsExtractor, mouseX: Int, mouseY: Int, tickDelta: Float) {
		//? if <1.21.11 {
		/*ctx.flush()
		PreviewTexture.capture()
		*///?}
		super.extractBackground(ctx, mouseX, mouseY, tickDelta)
	*///?}
		ctx.fill(0, 0, width, height, backdrop.toArgb())
		PreviewFrame.draw(ctx)
	}

	override fun onClose() {
		super.onClose()
		Editor.close()
	}
	//?} else {
	/*override fun render(mouseX: Int, mouseY: Int, tickDelta: Float) {
		PreviewTexture.capture()
		GuiElement.fill(0, 0, width, height, backdrop.toArgb())
		PreviewFrame.draw()
		super.render(mouseX, mouseY, tickDelta)
	}
	*///?}

	override fun handleKeyPressed(key: Int, modifiers: Int): Boolean {
		if (Editor.deleting != null) {
			if (key == InputConstants.KEY_ESCAPE) Editor.deleting = null
			return true
		}
		if (TextInputFocus.isTyping) return false
		if (key == InputConstants.KEY_ESCAPE && Editor.picked.isNotEmpty()) {
			Editor.picked = emptySet()
			return true
		}
		if (Editor.menu != null) {
			Editor.menu = null
			if (key == InputConstants.KEY_ESCAPE) return true
		}
		if (Editor.flying) {
			if (key in FLY_KEYS) return false
			if (key == InputConstants.KEY_ESCAPE) {
				Editor.toggleFlying()
				return true
			}
			if (key == InputConstants.KEY_R) {
				FreeCamera.resetLens()
				return true
			}
		}
		//? if <1.21.1 {
		/*if (key == InputConstants.KEY_ESCAPE) {
			Editor.close()
			return true
		}
		*///?}
		val ctrl = modifiers and (InputConstants.MOD_CONTROL or InputConstants.MOD_SUPER) != 0
		val shift = modifiers and InputConstants.MOD_SHIFT != 0
		if (ctrl) {
			when (key) {
				InputConstants.KEY_Z -> if (shift) Editor.redo() else Editor.undo()
				InputConstants.KEY_Y -> Editor.redo()
				InputConstants.KEY_K, InputConstants.KEY_B -> Editor.cutAt(Editor.playhead)
				InputConstants.KEY_X -> Editor.cutSelected()
				InputConstants.KEY_C -> Editor.copySelected()
				InputConstants.KEY_V -> Editor.paste()
				InputConstants.KEY_DELETE -> Editor.clear()
				InputConstants.KEY_M, InputConstants.KEY_E -> if (Editor.canExport) Editor.export()
				InputConstants.KEY_EQUALS -> Editor.zoomBy(2f)
				InputConstants.KEY_MINUS -> Editor.zoomBy(0.5f)
				else -> return false
			}
			return true
		}
		when (key) {
			InputConstants.KEY_SPACE -> Editor.togglePlaying()
			InputConstants.KEY_J -> Editor.shuttleBack()
			InputConstants.KEY_K -> Editor.stop()
			InputConstants.KEY_L -> Editor.shuttleForward()
			InputConstants.KEY_S -> Editor.cutAt(Editor.playhead)
			InputConstants.KEY_T -> Editor.addTitle()
			InputConstants.KEY_F -> Editor.toggleFlying()
			InputConstants.KEY_I -> Editor.addCameraKey()
			InputConstants.KEY_LBRACKET -> Editor.previousKey()
			InputConstants.KEY_RBRACKET -> Editor.nextKey()
			InputConstants.KEY_C, InputConstants.KEY_B -> Editor.blade = true
			InputConstants.KEY_V, InputConstants.KEY_A -> Editor.blade = false
			InputConstants.KEY_Q -> Editor.trimToPlayhead(atEnd = false)
			InputConstants.KEY_W -> Editor.trimToPlayhead(atEnd = true)
			InputConstants.KEY_DELETE, InputConstants.KEY_BACKSPACE -> Editor.deleteSelected()
			InputConstants.KEY_LEFT -> Editor.step(if (shift) -TICKS_PER_SECOND else -1)
			InputConstants.KEY_RIGHT -> Editor.step(if (shift) TICKS_PER_SECOND else 1)
			InputConstants.KEY_UP -> Editor.previousEdit()
			InputConstants.KEY_DOWN -> Editor.nextEdit()
			InputConstants.KEY_HOME -> Editor.seek(0)
			InputConstants.KEY_END -> Editor.seek(Editor.total)
			InputConstants.KEY_EQUALS -> Editor.zoomBy(2f)
			InputConstants.KEY_MINUS -> Editor.zoomBy(0.5f)
			InputConstants.KEY_BACKSLASH -> Editor.zoom = 1f
			else -> {
				if (key != InputConstants.KEY_Z || !shift) return false
				Editor.zoom = 1f
			}
		}
		return true
	}
}

@Composable
internal fun Modifier.releasesFocus(): Modifier {
	val focus = LocalFocusManager.current
	return pointerInput(Unit) {
		awaitEachGesture {
			val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
			if (down.position !in focusedInput()) focus.clearFocus()
		}
	}
}

@Composable
private fun Panel(modifier: Modifier, content: @Composable ColumnScope.() -> Unit) {
	val theme = OneConfigTheme.current
	Column(
		modifier
			.clip(theme.backgroundShape)
			.background(theme.pageBackground)
			.border(1.dp, theme.borderColor, theme.backgroundShape)
			.padding(PANEL_PADDING),
		content = content,
	)
}

@Composable
internal fun Label(
	text: String,
	modifier: Modifier = Modifier,
	color: Color = OneConfigTheme.current.textColor,
	size: TextUnit = 13.sp,
	weight: FontWeight = FontWeight.Normal,
	lines: Int = 1,
) {
	Text(text, modifier, color, OneConfigTheme.typography.body.copy(fontSize = size, fontWeight = weight), lines, TextOverflow.Ellipsis)
}

@Composable
internal fun muted(): Color = OneConfigTheme.current.textColor.copy(alpha = 0.7f)

@Composable
internal fun PanelIcon(
	icon: String,
	tip: String,
	enabled: Boolean = true,
	above: Boolean = false,
	onClick: () -> Unit,
) {
	val text = OneConfigTheme.current.textColor
	Tooltip({ Label(tip, lines = 2) }, Modifier, if (above) Alignment.TopCenter else Alignment.BottomCenter) {
		IconButton(icon, tip, onClick, Modifier.size(ICON_BUTTON_SIZE), enabled = enabled, restTint = text.copy(alpha = 0.7f))
	}
}

@Composable
internal fun SmallHeading(text: String) {
	Label(text, Modifier.padding(top = 12.dp, bottom = 6.dp), OneConfigTheme.current.textColorSecondary, 12.sp, FontWeight.Medium)
}

@Composable
internal fun ActionButton(
	label: String,
	icon: String?,
	modifier: Modifier = Modifier,
	enabled: Boolean = true,
	primary: Boolean = false,
	accent: Color = OneConfigTheme.accent,
	onClick: () -> Unit,
) {
	val theme = OneConfigTheme.current
	val source = rememberInteractionSource()
	val hovered by source.collectIsHoveredAsState()
	val background by animateColorAsState(
		when {
			!enabled -> theme.componentBackground.copy(alpha = 0.4f)
			primary -> if (hovered) accent.copy(alpha = 0.85f) else accent
			hovered -> theme.chipBackground
			else -> theme.componentBackground
		},
	)
	val foreground by animateColorAsState(
		when {
			!enabled -> theme.textColorSecondary
			primary -> theme.accentTextColor
			else -> theme.textColor
		},
	)
	val pressed by source.collectIsPressedAsState()
	val press by animateFloatAsState(if (pressed) PRESS_SCALE else 1f, tween(FADE_MILLIS))
	Box(
		modifier
			.height(CONTROL_HEIGHT)
			.graphicsLayer {
				scaleX = press
				scaleY = press
			}
			.clip(theme.buttonShape)
			.background(background)
			.onClick(source, enabled, onClick)
			.padding(horizontal = 10.dp),
		contentAlignment = Alignment.Center,
	) {
		Crossfade(label to icon, animationSpec = tween(FADE_MILLIS)) { (text, glyph) ->
			Row(
				horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
				verticalAlignment = Alignment.CenterVertically,
			) {
				if (glyph != null) Icon(glyph, null, Modifier.size(15.dp), foreground)
				Label(text, color = foreground, weight = FontWeight.Medium)
			}
		}
	}
}

@Composable
internal fun ColumnScope.RecordingList() {
	TabRow(
		LibraryTab.entries.map { TabItem(it, it.title) },
		Editor.libraryTab,
		{ Editor.libraryTab = it },
		Modifier.padding(bottom = PANEL_GAP),
		style = TabStyle.Segmented,
	)
	if (Editor.libraryTab == LibraryTab.CLIPS) {
		TabRow(
			ClipFilter.entries.map { TabItem(it, it.title) },
			Editor.clipFilter,
			{ Editor.clipFilter = it },
			Modifier.padding(bottom = PANEL_GAP),
			style = TabStyle.Chips,
			fill = false,
		)
	}
	val shown = Editor.shown(Editor.libraryTab)
	val today = LocalDate.now()
	when {
		shown.isNotEmpty() -> LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
			shown.groupBy { dayLabel(recordedDay(it.path), today) }.forEach { (day, infos) ->
				item(key = "day:$day") {
					Label(day, Modifier.animateItem(placementSpec = panelMotion(IntOffset.VisibilityThreshold)).padding(top = 4.dp, bottom = 2.dp), muted(), 12.sp, FontWeight.Medium)
				}
				items(infos, key = { it.key }) {
					RecordingRow(it, Modifier.animateItem(placementSpec = panelMotion(IntOffset.VisibilityThreshold)))
				}
			}
		}
		Editor.scanning -> Label("Reading your recordings", color = muted())
		Editor.library.isNotEmpty() -> Label(emptyTab(Editor.libraryTab), color = muted(), lines = 4)
		else -> Label(
			"No recordings yet. Join a world and run /keyframe-record to start one.",
			color = muted(),
			lines = 4,
		)
	}
	AnimatedVisibility(Editor.picked.isNotEmpty()) { PickedBar() }
}

private fun emptyTab(tab: LibraryTab): String = when (tab) {
	LibraryTab.STARRED -> "No favorites yet. Favorite a recording or clip to keep it here."
	LibraryTab.CLIPS -> if (Editor.clipFilter == ClipFilter.ALL) "No clips yet. Save one with the Shadow Replay key." else "No ${Editor.clipFilter.title.lowercase()} clips yet."
	else -> "No recordings yet."
}

@Composable
private fun PickedBar() {
	val picked = Editor.pickedInfos
	Column(Modifier.fillMaxWidth().padding(top = PANEL_GAP), verticalArrangement = Arrangement.spacedBy(6.dp)) {
		Row(verticalAlignment = Alignment.CenterVertically) {
			Label("${picked.size} selected", Modifier.weight(1f), weight = FontWeight.Medium)
			PanelIcon("close", "Clear the selection (Esc)") { Editor.picked = emptySet() }
		}
		Row(horizontalArrangement = Arrangement.spacedBy(PANEL_GAP)) {
			ActionButton("Add", "plus", Modifier.weight(1f), picked.isNotEmpty(), primary = true) { Editor.addPicked() }
			ActionButton("Delete", "trash", Modifier.weight(1f), picked.isNotEmpty()) { Editor.deleting = picked }
		}
	}
}

@Composable
private fun RecordingRow(info: RecordingInfo, modifier: Modifier) {
	val theme = OneConfigTheme.current
	val source = rememberInteractionSource()
	val hovered by source.collectIsHoveredAsState()
	val picked = info.key in Editor.picked
	val starred = info.key in Editor.starred
	val background by animateColorAsState(
		when {
			picked -> OneConfigTheme.accent.copy(alpha = 0.25f)
			hovered -> theme.chipBackground
			else -> Color.Transparent
		},
	)
	val shape = theme.backgroundShape.concentric(PANEL_PADDING)
	var renaming by remember { mutableStateOf(false) }
	Row(
		modifier.fillMaxWidth()
			.clip(shape)
			.background(background)
			.hoverable(source)
			.pointerInput(info) {
				detectTapGestures(
					onTap = {
						val mc = Minecraft.getInstance()
						if (!renaming && (mc.hasControlDown() || mc.hasShiftDown() || Editor.picked.isNotEmpty())) Editor.togglePick(info)
					},
					onDoubleTap = { if (!renaming && Editor.picked.isEmpty()) Editor.add(info) },
				)
			}
			.padding(horizontal = 10.dp, vertical = 8.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		Crossfade(renaming, Modifier.weight(1f), tween(FADE_MILLIS)) { editing ->
			if (editing) {
				TextInput(Editor.label(info), Modifier.fillMaxWidth(), focusNow = true, filter = { it.take(MAX_NAME_LENGTH) }) {
					Editor.rename(info, it)
					renaming = false
					Editor.label(info)
				}
			} else {
				Column {
					Label(Editor.label(info), color = theme.textColor, weight = FontWeight.Medium)
					Label(recordingDetail(info), color = muted(), size = 11.sp)
				}
			}
		}
		AnimatedVisibility((hovered || starred) && !renaming) {
			PanelIcon(if (starred) "star-filled" else "star", if (starred) "Remove from favorites" else "Add to favorites") { Editor.toggleStar(info) }
		}
		AnimatedVisibility(hovered && !renaming) {
			PanelIcon("text-input", "Rename") { renaming = true }
		}
		AnimatedVisibility(hovered && !renaming) {
			PanelIcon("folder", "Show ${info.fileName} in folder") { Editor.reveal(info.path) }
		}
		AnimatedVisibility(hovered && !renaming) {
			PanelIcon("trash", "Delete (Shift to skip confirmation)") {
				Editor.deleting = listOf(info)
				if (Minecraft.getInstance().hasShiftDown()) Editor.confirmDelete()
			}
		}
		AnimatedVisibility(!renaming) {
			PanelIcon("plus", "Add to the timeline. Ctrl+click picks several") { Editor.add(info) }
		}
	}
}

@Composable
private fun DeleteDialog(infos: List<RecordingInfo>) {
	val single = infos.singleOrNull()
	Box(
		Modifier.fillMaxSize()
			.background(Color.Black.copy(alpha = 0.5f))
			.pointerInput(Unit) { detectTapGestures { Editor.deleting = null } },
		contentAlignment = Alignment.Center,
	) {
		Panel(Modifier.width(DIALOG_WIDTH).pointerInput(Unit) { detectTapGestures {} }) {
			Label(if (single != null) "Delete \"${Editor.label(single)}\"?" else "Delete ${infos.size} items?", size = 15.sp, weight = FontWeight.SemiBold)
			Label(
				when {
					single == null -> "This removes them from your computer. It can't be undone."
					single.clip == null -> "This removes the recording from your computer. It can't be undone."
					else -> "This removes the clip from your computer. It can't be undone."
				},
				Modifier.padding(top = PANEL_GAP),
				muted(),
				lines = 2,
			)
			val used = Editor.clipsUsing(infos)
			if (used > 0) {
				Label(
					if (used == 1) "1 clip on your timeline uses it and will be removed." else "$used clips on your timeline use it and will be removed.",
					Modifier.padding(top = 4.dp),
					muted(),
					lines = 2,
				)
			}
			Row(
				Modifier.fillMaxWidth().padding(top = PANEL_PADDING),
				horizontalArrangement = Arrangement.spacedBy(PANEL_GAP, Alignment.End),
			) {
				ActionButton("Cancel", null) { Editor.deleting = null }
				ActionButton("Delete", "trash", primary = true, accent = DANGER) { Editor.confirmDelete() }
			}
		}
	}
}

private fun recordingDetail(info: RecordingInfo): String {
	val ticks = info.clips.sumOf { it.end - it.start }.takeIf { it > 0 } ?: (info.lastTick - info.firstTick)
	val count = info.clips.size
	return if (count > 1) "${formatTime(ticks)} in $count clips" else formatTime(ticks)
}

@Composable
internal fun PreviewArea(modifier: Modifier) {
	val theme = OneConfigTheme.current
	val window = LocalWindowInfo.current.containerSize
	val crop = previewCrop(window.width.toFloat() / maxOf(window.height, 1), Editor.exportWidth.toFloat() / Editor.exportHeight)
	BoxWithConstraints(modifier) {
		val frameWidth = minOf(maxWidth, maxHeight * crop.aspect)
		val frameHeight = frameWidth / crop.aspect
		val left = (maxWidth - frameWidth) / 2
		val top = (maxHeight - frameHeight) / 2
		val surround = theme.pageBackground
		val cover by animateColorAsState(if (Editor.live) Color.Black.copy(alpha = fadeAmount(Editor.clips, Editor.playhead)) else theme.pageBackground)
		Canvas(Modifier.fillMaxSize()) {
			val x = left.toPx()
			val y = top.toPx()
			val w = frameWidth.toPx()
			val h = frameHeight.toPx()
			drawRect(surround, Offset.Zero, Size(size.width, y))
			drawRect(surround, Offset(0f, y + h), Size(size.width, size.height - y - h))
			drawRect(surround, Offset(0f, y), Size(x, h))
			drawRect(surround, Offset(x + w, y), Size(size.width - x - w, h))
		}
		val flyFocus = remember { FocusRequester() }
		LaunchedEffect(Editor.flying) { if (Editor.flying) flyFocus.requestFocus() else FreeCamera.held.clear() }
		Box(
			Modifier.offset(left, top)
				.size(frameWidth, frameHeight)
				.background(cover)
				.focusArea()
				.focusRequester(flyFocus)
				.onFocusChanged { if (!it.isFocused) FreeCamera.held.clear() }
				.focusable()
				.onKeyEvent(::steer)
				.pointerInput(Unit) { flyGestures(flyFocus) }
				.onGloballyPositioned {
					val root = it.findRootCoordinates().size
					val box = it.boundsInRoot()
					PreviewTexture.place(
						Rect(box.left / root.width, box.top / root.height, box.right / root.width, box.bottom / root.height),
						crop,
					)
				},
			contentAlignment = Alignment.Center,
		) {
			val message = when {
				Editor.clips.isEmpty() -> "Add a recording to start editing"
				Editor.waiting -> "Finding this moment in the replay"
				else -> null
			}
			Crossfade(message, animationSpec = tween(FADE_MILLIS)) { if (it != null) PreviewMessage(it) }
			AnimatedVisibility(Editor.flying, Modifier.align(Alignment.BottomCenter).padding(8.dp), fadeIn(tween(FADE_MILLIS)), fadeOut(tween(FADE_MILLIS))) {
				PreviewMessage(
					"WASD to fly, Space and Shift to rise and sink, Ctrl to go faster, drag to look. Q and E tilt, Z and X zoom, R levels the view. " +
						"Scroll changes speed (%.1f blocks/s), Ctrl+scroll zooms, Alt+scroll tilts. I adds a keyframe, F or Esc stops flying".format(Editor.flySpeed),
				)
			}
		}
	}
}

private fun steer(event: KeyEvent): Boolean {
	if (!Editor.flying) return false
	val input = FLY_INPUTS[event.key] ?: return false
	when (event.type) {
		KeyEventType.KeyDown -> FreeCamera.held += input
		KeyEventType.KeyUp -> FreeCamera.held -= input
		else -> return false
	}
	return true
}

private suspend fun PointerInputScope.flyGestures(focus: FocusRequester) {
	awaitPointerEventScope {
		while (true) {
			val event = awaitPointerEvent()
			if (!Editor.flying) continue
			val change = event.changes.firstOrNull() ?: continue
			when (event.type) {
				PointerEventType.Press -> focus.requestFocus()
				PointerEventType.Move -> if (change.pressed) change.positionChange().let { FreeCamera.look(it.x, it.y) } else continue
				PointerEventType.Scroll -> {
					val notch = change.scrollDelta.y + change.scrollDelta.x
					val mc = Minecraft.getInstance()
					when {
						mc.hasControlDown() -> FreeCamera.zoom(notch)
						mc.hasAltDown() -> FreeCamera.roll(notch * 2f)
						else -> Editor.changeFlySpeed(-notch)
					}
				}
				else -> continue
			}
			change.consume()
		}
	}
}

@Composable
private fun PreviewMessage(text: String) {
	val theme = OneConfigTheme.current
	Label(
		text,
		Modifier.clip(theme.buttonShape).background(theme.popupBackground).padding(horizontal = 12.dp, vertical = 8.dp),
		lines = 2,
	)
}

@Composable
internal fun ColumnScope.VideoSettings(background: Color) {
	val width = Editor.exportWidth
	val height = Editor.exportHeight
	val shortEdge = minOf(width, height)
	val original = Editor.clips.firstNotNullOfOrNull { Editor.info(it)?.windowSize }
	val problem = Editor.exportProblem
	val scroll = rememberScrollState()
	LaunchedEffect(problem) { if (problem != null) Editor.moreSettings = true }
	Column(
		Modifier.weight(1f).fadingEdges(scroll, background).verticalScroll(scroll).padding(top = 4.dp, bottom = 12.dp),
		verticalArrangement = Arrangement.spacedBy(12.dp),
	) {
		PanelSection("Aspect ratio") {
			TabRow(
				SHAPES.map { TabItem(frameSize(it.wide, it.tall, shortEdge), "${it.wide}:${it.tall}", tooltip = it.name) } +
					listOfNotNull(original?.let { (w, h) -> TabItem(frameSize(w, h, shortEdge), "Original", tooltip = "${w}×$h, as recorded") }),
				width to height,
				{ (w, h) -> Editor.setFrame(w, h) },
				style = TabStyle.Chips,
				fill = false,
			)
		}
		PanelSection("Size") {
			SegmentedChips(SIZES.keys.toList(), shortEdge, { edge ->
				val scale = edge.toDouble() / shortEdge
				Editor.setFrame(evenSize(width * scale), evenSize(height * scale))
			}, label = SIZES::getValue)
		}
		PanelSection("Frame rate") {
			Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(PANEL_GAP)) {
				NumberField(
					Editor.exportFps.toFloat(),
					{ Editor.setFrameRate(clampFrameRate(it.roundToInt())) },
					Modifier.focusArea(),
					range = MIN_FRAME_RATE.toFloat()..MAX_FRAME_RATE.toFloat(),
					unit = "fps",
					commitOnType = false,
				)
				if (Editor.exportFps > SMOOTH_FRAME_RATE) Label("Above $SMOOTH_FRAME_RATE fps exports slowly and most players drop the extra frames", color = DANGER, size = 11.sp, lines = 3)
				else Label("At least $MIN_FRAME_RATE", color = muted(), size = 11.sp)
			}
		}
		SETTINGS.forEach { Setting(it) }
		SectionHeader("More settings", expanded = Editor.moreSettings, onToggle = { Editor.moreSettings = !Editor.moreSettings })
		AnimatedVisibility(Editor.moreSettings) {
			Column(verticalArrangement = Arrangement.spacedBy(12.dp)) { MORE_SETTINGS.forEach { Setting(it) } }
		}
	}
}

@Composable
internal fun ExportFooter() {
	val theme = OneConfigTheme.current
	val problem = Editor.exportProblem
	Crossfade(problem, Modifier.padding(vertical = PANEL_GAP), tween(FADE_MILLIS)) {
		Label(
			it ?: "${Editor.exportWidth} × ${Editor.exportHeight}, ${formatTime(Editor.total)} long",
			color = if (it != null) theme.textColor else muted(),
			size = 12.sp,
			lines = 2,
		)
	}
	ActionButton("Export video", null, Modifier.fillMaxWidth(), Editor.clips.isNotEmpty() && problem == null, primary = true) { Editor.export() }
}

internal var settingsVersion by mutableIntStateOf(0)

@Composable
private fun Setting(id: String) {
	settingsVersion
	val property = StandaloneConfig.getTree().getProp(id)
	val title = "${property.title}"
	val description = property.description?.let { "$it" }
	val value = property.get()
	if (value is Boolean) {
		ToggleRow(title, value, { write(property, it) }, description = description, control = ToggleControl.Switch)
		return
	}
	LabeledField(title) {
		when (value) {
			is Enum<*> -> {
				val labels = property[MetaKeys.OPTIONS].orEmpty()
				val options = property.getMetadata<List<Enum<*>>>("optionValues") ?: value.declaringJavaClass.enumConstants.toList()
				Select(value, options, { write(property, it) }, Modifier.fillMaxWidth(), label = { labels.getOrElse(it.ordinal) { _ -> it.name } })
			}
			is Number -> NumberField(
				value.toFloat(),
				{ write(property, if (value is Int) it.roundToInt() else it) },
				Modifier.focusArea(),
				range = property[MetaKeys.MIN]!!.toFloat()..property[MetaKeys.MAX]!!.toFloat(),
				step = if (value is Int) 1f else 0.1f,
				decimals = if (value is Int) 0 else 1,
				unit = property[MetaKeys.UNIT],
				commitOnType = false,
			)
			else -> TextField("$value", { write(property, it) }, Modifier.fillMaxWidth().focusArea())
		}
		description?.let { Label(it, color = muted(), size = 11.sp, lines = 4) }
	}
}

private fun write(property: Property<*>, value: Any?) {
	property.setAs(value)
	settingsVersion++
}

@Composable
private fun Modifier.focusArea(): Modifier {
	val bounds = remember { mutableStateOf(Rect.Zero) }
	return onGloballyPositioned { bounds.value = it.boundsInRoot() }
		.onFocusChanged { if (it.hasFocus) focusedInput = { bounds.value } }
}

@Composable
internal fun TextInput(
	value: String,
	modifier: Modifier = Modifier,
	unit: String? = null,
	focusNow: Boolean = false,
	filter: (String) -> String = { it },
	commit: (String) -> String,
) {
	val theme = OneConfigTheme.current
	val accent = OneConfigTheme.accent
	val focus = LocalFocusManager.current
	val requester = remember { FocusRequester() }
	var field by remember { mutableStateOf(TextFieldValue(value, TextRange(0, value.length))) }
	var focused by remember { mutableStateOf(false) }
	if (focusNow) LaunchedEffect(Unit) { requester.requestFocus() }
	Row(
		modifier.height(CONTROL_HEIGHT)
			.focusArea()
			.clip(theme.buttonShape)
			.background(theme.componentBackground)
			.border(1.dp, if (focused) accent else theme.borderColor, theme.buttonShape)
			.padding(horizontal = 10.dp),
		verticalAlignment = Alignment.CenterVertically,
	) {
		BasicTextField(
			field,
			{ field = it.copy(text = filter(it.text)) },
			Modifier.weight(1f)
				.focusRequester(requester)
				.trackTextInputFocus()
				.onFocusChanged {
					if (focused && !it.isFocused) field = TextFieldValue(commit(field.text))
					focused = it.isFocused
				}
				.onPreviewKeyEvent {
					if (it.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
					when (it.key) {
						Key.Enter, Key.NumPadEnter -> focus.clearFocus()
						Key.Escape -> {
							field = TextFieldValue(value)
							focus.clearFocus()
						}
						else -> return@onPreviewKeyEvent false
					}
					true
				},
			singleLine = true,
			textStyle = TextStyle(theme.textColor, 13.sp, fontFamily = theme.fontFamily),
			cursorBrush = SolidColor(accent),
		)
		if (unit != null) Label(unit, color = muted(), size = 12.sp)
	}
}

@Composable
internal fun ChipRow(content: @Composable () -> Unit) {
	FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) { content() }
}

@Composable
private fun BarGroup(gap: Dp = 4.dp, content: @Composable () -> Unit) {
	Row(horizontalArrangement = Arrangement.spacedBy(gap), verticalAlignment = Alignment.CenterVertically) { content() }
}

@Composable
internal fun Transport() {
	BarGroup(PANEL_GAP) {
		Tooltip({ Label("Play or pause (Space). J, K and L shuttle", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton(if (Editor.playing) "Pause" else "Play", if (Editor.playing) PAUSE_ICON else PLAY_ICON, Modifier.width(84.dp), Editor.clips.isNotEmpty()) {
				Editor.togglePlaying()
			}
		}
		Label("${formatTimecode(Editor.playhead)} / ${formatTime(Editor.total)}", Modifier.width(104.dp), weight = FontWeight.Medium)
		AnimatedVisibility(Editor.reversing || (Editor.playing && Editor.speed > 1)) {
			Label("${if (Editor.reversing) "-" else ""}${Editor.speed}×", color = muted(), size = 12.sp)
		}
	}
}

@Composable
internal fun EditTools() {
	BarGroup {
		Tooltip({ Label("Split (S or Ctrl+K). C is the blade tool, V goes back", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton("Split", "scissors", enabled = Editor.clips.isNotEmpty(), primary = Editor.blade) { Editor.cutAt(Editor.playhead) }
		}
		Tooltip({ Label("Delete (Del). Ctrl+Del removes every clip", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton("Delete", "trash", enabled = inspecting) { Editor.deleteSelected() }
		}
		Tooltip({ Label("Add a title at the playhead (T)", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton("Title", "text", enabled = Editor.clips.isNotEmpty()) { Editor.addTitle() }
		}
	}
	BarGroup {
		Tooltip({ Label("Fly the camera around the replay (F)", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton("Free camera", CAMERA_ICON, enabled = Editor.flying || Editor.live, primary = Editor.flying) { Editor.toggleFlying() }
		}
		Tooltip({ Label("Save the current view as a camera keyframe (I). [ and ] jump between keyframes", lines = 3) }, Modifier, Alignment.TopCenter) {
			ActionButton("Keyframe", KEYFRAME_ICON, enabled = Editor.clips.isNotEmpty()) { Editor.addCameraKey() }
		}
	}
}

@Composable
internal fun ViewTools() {
	AnimatedVisibility(Editor.hasMenuTime, enter = fadeIn(tween(FADE_MILLIS)), exit = fadeOut(tween(FADE_MILLIS))) {
		Tooltip({ Label("Remove every moment a menu was open (shown in blue)", lines = 2) }, Modifier, Alignment.TopCenter) {
			ActionButton("Cut out menus", "eye-off") { Editor.removeMenus() }
		}
	}
	BarGroup {
		PanelIcon("undo", "Undo (Ctrl+Z)", Editor.canUndo, above = true) { Editor.undo() }
		PanelIcon("redo", "Redo (Ctrl+Shift+Z)", Editor.canRedo, above = true) { Editor.redo() }
	}
	BarGroup {
		PanelIcon("minus", "Zoom out (-)", Editor.zoom > 1f, above = true) { Editor.zoomBy(0.5f) }
		PanelIcon("plus", "Zoom in (=)", Editor.zoom < MAX_ZOOM, above = true) { Editor.zoomBy(2f) }
	}
}

@Composable
internal fun TimelineTrack(modifier: Modifier) {
	Crossfade(Editor.clips.isNotEmpty(), modifier, tween(FADE_MILLIS)) {
		if (it) Timeline(Modifier.fillMaxSize())
	}
}
