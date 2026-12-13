package org.polyfrost.keyframe.standalone.playback

import net.minecraft.client.Minecraft
import net.minecraft.client.gui.GuiElement
import net.minecraft.client.gui.screens.Screen
import net.minecraft.client.gui.screen.game.ChatScreen
import net.minecraft.client.gui.screen.game.inventory.CreativeInventoryScreen
import net.minecraft.client.gui.screen.game.inventory.SurvivalInventoryScreen
import net.minecraft.client.gui.screen.menu.GameMenuScreen
import net.minecraft.client.gui.widget.ListWidget
import net.minecraft.client.gui.widget.TextFieldWidget
import net.minecraft.client.render.Window
import net.minecraft.client.render.pipeline.RenderTarget
import net.minecraft.client.render.platform.GLX
import net.minecraft.client.render.platform.GlStateManager
import net.minecraft.client.render.platform.Lighting
import net.minecraft.client.render.vertex.DefaultVertexFormat
import net.minecraft.client.render.vertex.Tesselator
import net.minecraft.item.CreativeModeTab
import org.polyfrost.keyframe.compat.ChattingCompat
import org.polyfrost.oneconfig.api.hud.v1.HudManager
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.export.PreviewFrame
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_ChatGui_Chat
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_CreativeInventoryScreen_ScreenState
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_CreativePlayerMenu_ScreenState
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_ListWidget_ScreenState
import org.lwjgl.BufferUtils
import org.lwjgl.input.Mouse
import org.lwjgl.opengl.GL11
import org.polyfrost.compose.minecraft.screen.ComposeScreen

object ScreenReplay : ScreenReplayCore() {
	@JvmStatic
	var drawingPreview: Screen? = null
		private set

	private val detachedDraw by lazy {
		val int = Int::class.java
		val float = Float::class.java
		runCatching { ComposeScreen::class.java.getMethod("drawDetached", int, int, int, float, float, float) }.getOrNull()
	}

	private var detachedTarget: RenderTarget? = null

	private val viewport = BufferUtils.createIntBuffer(16)

	override fun applyToScreen(screen: Screen, state: ScreenState) {
		val creative = screen as? CreativeInventoryScreen
		val fields = creative as Mixin_CreativeInventoryScreen_ScreenState?
		state.creativeTab.toIntOrNull()?.let { CreativeModeTab.ALL.getOrNull(it) }?.let { fields?.`keyframe$setSelectedTab`(it) }
		widgets<TextFieldWidget>(screen).zip(state.editBoxes).forEach { (box, text) ->
			if (box.text != text) box.text = text
		}
		widgets<ListWidget>(screen).zip(state.scrollAreas).forEach { (list, amount) ->
			(list as Mixin_ListWidget_ScreenState).`keyframe$setScrollAmount`(amount.toFloat())
		}
		if (fields != null && fields.`keyframe$getScrollPosition`() != state.creativeScroll) {
			fields.`keyframe$setScrollPosition`(state.creativeScroll)
			(creative!!.menu as Mixin_CreativePlayerMenu_ScreenState).`keyframe$scrollItems`(state.creativeScroll)
		}
	}

	private inline fun <reified T> widgets(screen: Screen): List<T> =
		generateSequence<Class<*>>(screen.javaClass) { it.superclass.takeIf { parent -> parent != Screen::class.java } }
			.flatMap { it.declaredFields.asSequence() }
			.filter { T::class.java.isAssignableFrom(it.type) }
			.mapNotNull { runCatching { it.isAccessible = true; it.get(screen) as T? }.getOrNull() }
			.toList()

	val typing: Boolean
		get() = Minecraft.getInstance().screen?.let { widgets<TextFieldWidget>(it) }.orEmpty().any { it.isFocused }

	fun sampleState(): ByteArray {
		val mc = Minecraft.getInstance()
		val screen = mc.screen
		val creative = screen as? CreativeInventoryScreen
		return encodeScreenState(
			ScreenState(
				mc.options.debugEnabled,
				tabListShown(mc),
				mc.options.hideGui,
				screen?.javaClass?.name.orEmpty(),
				if (creative != null) Mixin_CreativeInventoryScreen_ScreenState.`keyframe$getSelectedTab`().toString() else "",
				(creative as Mixin_CreativeInventoryScreen_ScreenState?)?.`keyframe$getScrollPosition`() ?: 0f,
				screen?.let { widgets<TextFieldWidget>(it) }.orEmpty().map { redactCommand(it.text) },
				screen?.let { widgets<ListWidget>(it) }.orEmpty().map { (it as Mixin_ListWidget_ScreenState).`keyframe$getScrollAmount`().toDouble() },
				mc.profilerChart,
				ChattingCompat.peeking(),
				chatScroll,
				HudManager.allHudsHiddenByKey,
				hudKeys(),
			),
		)
	}

	private fun tabListShown(mc: Minecraft): Boolean {
		val world = mc.world ?: return false
		val player = mc.player ?: return false
		return mc.options.playerListKey.isPressed &&
			(!mc.isIntegratedServerRunning || player.networkHandler.onlinePlayers.size > 1 || world.scoreboard.getDisplayObjective(0) != null)
	}

	override fun adopted(screen: Screen) {
		try {
			val mc = Minecraft.getInstance()
			val window = Window(mc)
			screen.init(mc, window.width, window.height)
		} catch (e: RuntimeException) {
			previewed = null
			drop(e)
		}
	}

	override var chatScroll: Int
		get() = (Minecraft.getInstance().gui.chat as Mixin_ChatGui_Chat).`keyframe$getScroll`()
		set(value) = (Minecraft.getInstance().gui.chat as Mixin_ChatGui_Chat).`keyframe$setScroll`(value)

	fun previewsChat(): Boolean = previewed is ChatScreen

	@JvmStatic
	fun drawPreview(deltaTracker: DeltaTracker) {
		if (FreeCamera.current != null) return
		val screen = previewed ?: return
		PreviewFrame.fitGui {
			val mc = Minecraft.getInstance()
			val window = Window(mc)
			val cursor = sample(deltaTracker, window)
			try {
				if (screen.width != window.width || screen.height != window.height) screen.init(mc, window.width, window.height)
				drawingPreview = screen
				try {
					if (!drawDetached(screen, cursor)) screen.render(cursor?.mouseX ?: -1, cursor?.mouseY ?: -1, deltaTracker.getGameTimeDeltaTicks())
				} finally {
					drawingPreview = null
					Lighting.turnOff()
				}
				if (cursor != null) drawCursor(cursor)
			} catch (e: RuntimeException) {
				drop(e)
			}
		}
	}

	private fun drawDetached(screen: Screen, cursor: CursorSample?): Boolean {
		val draw = detachedDraw ?: return false
		if (screen !is ComposeScreen || !GLX.useFbo()) return false
		val mc = Minecraft.getInstance()
		val window = Window(mc)
		GL11.glGetInteger(GL11.GL_VIEWPORT, viewport)
		val x = viewport.get(0)
		val y = viewport.get(1)
		val width = viewport.get(2)
		val height = viewport.get(3)
		if (width <= 0 || height <= 0) return false
		val target = detachedTarget ?: RenderTarget(width, height, false).also {
			it.setClearColor(0f, 0f, 0f, 0f)
			detachedTarget = it
		}
		if (target.viewWidth != width || target.viewHeight != height) target.resize(width, height)
		target.clear()
		val pointerX = cursor?.let { it.x * width / window.width } ?: Float.NaN
		val pointerY = cursor?.let { it.y * height / window.height } ?: Float.NaN
		draw.invoke(screen, target.frameBufferId, width, height, width.toFloat() / mc.width, pointerX, pointerY)
		mc.renderTarget.bindWrite(false)
		GlStateManager.viewport(x, y, width, height)
		blit(target.colorTextureId, window.width.toDouble(), window.height.toDouble())
		return true
	}

	private fun blit(texture: Int, width: Double, height: Double) {
		GlStateManager.enableTexture()
		GlStateManager.enableBlend()
		GlStateManager.blendFuncSeparate(GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ONE_MINUS_SRC_ALPHA)
		GlStateManager.disableAlphaTest()
		GlStateManager.color4f(1f, 1f, 1f, 1f)
		GlStateManager.bindTexture(texture)
		val tesselator = Tesselator.getInstance()
		val buffer = tesselator.buffer
		buffer.begin(GL11.GL_QUADS, DefaultVertexFormat.POSITION_TEX)
		buffer.vertex(0.0, 0.0, 0.0).texture(0.0, 1.0).nextVertex()
		buffer.vertex(0.0, height, 0.0).texture(0.0, 0.0).nextVertex()
		buffer.vertex(width, height, 0.0).texture(1.0, 0.0).nextVertex()
		buffer.vertex(width, 0.0, 0.0).texture(1.0, 1.0).nextVertex()
		tesselator.end()
		GlStateManager.enableAlphaTest()
		GlStateManager.blendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, GL11.GL_ONE, GL11.GL_ZERO)
		GlStateManager.disableBlend()
	}

	override fun pauseScreen() = GameMenuScreen()

	override fun create(name: String, player: LocalPlayer?, current: Screen?): Screen? = when (name) {
		SurvivalInventoryScreen::class.java.name -> player?.let { SurvivalInventoryScreen(it) }
		CreativeInventoryScreen::class.java.name -> player?.let { CreativeInventoryScreen(it) }
		GameMenuScreen::class.java.name -> GameMenuScreen()
		ChatScreen::class.java.name -> ChatScreen()
		"" -> null
		else -> reflect(name, player, current)
	}

	fun sampleCursor(deltaTracker: DeltaTracker): ByteArray {
		val mc = Minecraft.getInstance()
		val window = Window(mc)
		val x = Mouse.getX().toDouble() * window.scaledWidth / mc.width
		val y = window.scaledHeight - Mouse.getY().toDouble() * window.scaledHeight / mc.height - 1
		return encodeCursor(
			deltaTracker.getGameTimeDeltaPartialTick(true),
			(x - window.width / 2).toFloat(),
			(y - window.height / 2).toFloat(),
			window.scale,
		)
	}

	@JvmStatic
	fun cursor(deltaTracker: DeltaTracker): CursorSample? =
		if (Keyframe.previewing) null else sample(deltaTracker, Window(Minecraft.getInstance()))

	@JvmStatic
	fun showsReplayedScreen(): Boolean = Keyframe.previewing || FreeCamera.current == null

	private fun sample(deltaTracker: DeltaTracker, window: Window): CursorSample? = sample(deltaTracker, window.width, window.height)

	@JvmStatic
	fun drawCursor(cursor: CursorSample) {
		if (!showsReplayedScreen()) return
		val image = SystemCursor.get() ?: return
		val scale = image.scale / cursor.guiScale
		GlStateManager.pushMatrix()
		GlStateManager.translatef(cursor.x, cursor.y, 0f)
		GlStateManager.scalef(scale, scale, 1f)
		GlStateManager.enableBlend()
		GlStateManager.color4f(1f, 1f, 1f, 1f)
		Minecraft.getInstance().textureManager.bind(image.texture)
		GuiElement.drawTexture(-image.hotX, -image.hotY, 0f, 0f, image.width, image.height, image.width.toFloat(), image.height.toFloat())
		GlStateManager.popMatrix()
	}
}
