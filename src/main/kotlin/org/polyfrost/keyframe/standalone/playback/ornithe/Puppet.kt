package org.polyfrost.keyframe.standalone.playback

import io.netty.buffer.Unpooled
import net.minecraft.client.Minecraft
import net.minecraft.client.entity.living.player.Input
import net.minecraft.client.entity.living.player.LocalClientPlayerEntity
import net.minecraft.client.sound.instance.SimpleSoundInstance
import net.minecraft.entity.Entity
import net.minecraft.entity.living.LivingEntity
import net.minecraft.item.ItemStack
import net.minecraft.network.PacketByteBuf
import net.minecraft.resources.Identifier
import org.polyfrost.keyframe.standalone.compat.*
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_CreativePlayerMenu_ScreenState
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_ItemInHandRenderer_Puppet
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_Minecraft_Camera
import org.polyfrost.keyframe.standalone.editor.CameraPose
import net.minecraft.entity.projectile.SnowballEntity
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_PlayerEntity_Puppet
import org.polyfrost.keyframe.standalone.mixin.ornithe.Mixin_StatusEffectInstance_Puppet
import org.polyfrost.keyframe.standalone.recording.ReplayWriter
import java.io.IOException

object Puppet : PuppetCore() {
	private var cameraEntity: SnowballEntity? = null
	private var freeRoll = 0f
	private var freeFov = Float.NaN
	private var beforeFree: Int? = null
	private val sampledSlots = HashMap<Int, ItemStack?>()
	private var livePerspective: Int? = null
	private var liveYaw = 0f
	private var livePitch = 0f
	private var yawOffset = 0f
	private var pitchOffset = 0f
	private var playYawOffset = 0f
	private var playPitchOffset = 0f

	override fun ended() {
		cameraEntity = null
		(beforeFree ?: livePerspective)?.let { Minecraft.getInstance().options.perspective = it }
		beforeFree = null
		livePerspective = null
		playYawOffset = 0f
		playPitchOffset = 0f
	}

	fun markView() {
		val player = Minecraft.getInstance().player ?: return
		liveYaw = player.yaw
		livePitch = player.pitch
	}

	@JvmStatic
	fun cameraYaw(entity: Entity, yaw: Float): Float {
		if (entity !== Minecraft.getInstance().player) return yaw
		yawOffset = wrapDegrees(yaw - liveYaw)
		return yaw + playYawOffset
	}

	@JvmStatic
	fun cameraPitch(entity: Entity, pitch: Float): Float {
		if (entity !== Minecraft.getInstance().player) return pitch
		pitchOffset = pitch - livePitch
		return pitch + playPitchOffset
	}

	@JvmStatic
	fun cameraLastYaw(entity: Entity, yaw: Float): Float = if (entity === Minecraft.getInstance().player) yaw + playYawOffset else yaw

	@JvmStatic
	fun cameraLastPitch(entity: Entity, pitch: Float): Float = if (entity === Minecraft.getInstance().player) pitch + playPitchOffset else pitch

	@JvmStatic
	fun beginFreeCamera(tickDelta: Float) {
		val mc = Minecraft.getInstance()
		val player = mc.player ?: return
		val world = mc.world ?: return
		val pose = if (Keyframe.active && !Keyframe.rolling) FreeCamera.frame(Keyframe.tick + tickDelta.toDouble()) else null
		if (pose == null) {
			beforeFree?.let { mc.options.perspective = it }
			beforeFree = null
			freeRoll = 0f
			freeFov = Float.NaN
			FreeCamera.saw(
				CameraPose(
					player.lastX + (player.x - player.lastX) * tickDelta,
					player.lastY + (player.y - player.lastY) * tickDelta + player.eyeHeight,
					player.lastZ + (player.z - player.lastZ) * tickDelta,
					player.lastYaw + (player.yaw - player.lastYaw) * tickDelta + playYawOffset,
					player.lastPitch + (player.pitch - player.lastPitch) * tickDelta + playPitchOffset,
					0f,
					mc.options.fov,
				),
			)
			return
		}
		FreeCamera.saw(pose)
		if (beforeFree == null) beforeFree = mc.options.perspective
		mc.options.perspective = 0
		val camera = cameraEntity?.takeIf { it.world === world } ?: SnowballEntity(world).also { cameraEntity = it }
		val feet = pose.y - camera.eyeHeight
		camera.x = pose.x
		camera.y = feet
		camera.z = pose.z
		camera.lastX = pose.x
		camera.lastY = feet
		camera.lastZ = pose.z
		camera.prevX = pose.x
		camera.prevY = feet
		camera.prevZ = pose.z
		camera.yaw = pose.yaw
		camera.lastYaw = pose.yaw
		camera.pitch = pose.pitch
		camera.lastPitch = pose.pitch
		freeRoll = pose.roll
		freeFov = pose.fov
		(mc as Mixin_Minecraft_Camera).`keyframe$setCamera`(camera)
	}

	@JvmStatic
	fun endFreeCamera() {
		val mc = Minecraft.getInstance()
		if (mc.camera === cameraEntity && cameraEntity != null) (mc as Mixin_Minecraft_Camera).`keyframe$setCamera`(mc.player)
	}

	@JvmStatic
	val freeCameraActive: Boolean
		get() = cameraEntity.let { it != null && Minecraft.getInstance().camera === it }

	@JvmStatic
	fun freeCameraRoll(): Float = if (freeCameraActive) freeRoll else 0f

	@JvmStatic
	fun freeCameraFov(fov: Float): Float = if (freeCameraActive && !freeFov.isNaN()) freeFov else fov

	@JvmStatic
	val paused: Boolean
		get() = Keyframe.held || snapshot?.has(PAUSED) == true && Keyframe.loaded

	override fun playPortalTrigger() {
		val mc = Minecraft.getInstance()
		val player = mc.player ?: return
		mc.soundManager.play(SimpleSoundInstance.of(Identifier("portal.trigger"), player.random.nextFloat() * 0.4f + 0.8f))
	}

	fun ageWhileRolling() {
		val mc = Minecraft.getInstance()
		mc.world?.entities?.forEach {
			if (it !is LivingEntity) return@forEach
			if (it.damagedTimer > 0) it.damagedTimer--
			if (it !== mc.player && !it.removed && it.health <= 0f && ++it.deathTicks >= 20) it.remove()
		}
		mc.world?.unloadEntities()
		val player = mc.player?.takeIf { it.health > 0f } ?: return
		for (effect in player.statusEffects) {
			if (effect.duration > 0) (effect as Mixin_StatusEffectInstance_Puppet).`keyframe$setDuration`(effect.duration - 1)
		}
	}

	@JvmStatic
	fun beforeTick(player: LocalClientPlayerEntity) {
		if (!Keyframe.active || Keyframe.rolling) return
		val snapshot = snapshot ?: return
		player.input = Input().apply { sneaking = snapshot.has(SHIFT) }
		applySlots(player)
		player.inventory.selectedSlot = Math.clamp(snapshot.selectedSlot.toLong(), 0, 8)
	}

	@JvmStatic
	fun afterBaseTick(entity: LivingEntity) {
		if (entity !is LocalClientPlayerEntity || !Keyframe.active || Keyframe.rolling) return
		applyBody(entity, snapshot ?: return)
	}

	@JvmStatic
	fun afterTick(player: LocalClientPlayerEntity) {
		if (!Keyframe.active || Keyframe.rolling) return
		val snapshot = snapshot ?: return
		applyBody(player, snapshot)
		(player as Mixin_PlayerEntity_Puppet).`keyframe$setItemUseTimer`(snapshot.useItemRemaining)
		player.armSwinging = snapshot.has(SWINGING)
		player.armSwingingTicks = snapshot.swingTicks
		player.lastAttackAnimationProgress = snapshot.oldSwingAnimation
		player.attackAnimationProgress = snapshot.swingAnimation
		applyHands(player, snapshot)
		snapshot.effects?.let {
			val free = FreeCamera.engaged
			player.portalTime = if (free) 0f else it.portalIntensity
			player.lastPortalTime = if (free) 0f else it.oPortalIntensity
		}
		player.easedPitch = snapshot.xBob
		player.easedYaw = snapshot.yBob
		player.lastEasedPitch = snapshot.xBobO
		player.lastEasedYaw = snapshot.yBobO
		player.bob = snapshot.bob
		player.walkDistance = snapshot.walkDist
		player.tilt = snapshot.offHandHeight
	}

	override fun applySample(player: LocalPlayer, sample: CameraSample) {
		val yaw = sample.yaw - sample.yawOffset
		val pitch = sample.pitch - sample.pitchOffset
		player.yaw = yaw
		player.lastYaw = yaw
		player.pitch = pitch
		player.lastPitch = pitch
		playYawOffset = sample.yawOffset
		playPitchOffset = sample.pitchOffset
		if (sample.perspective !in 0..2) return
		if (beforeFree != null) {
			beforeFree = sample.perspective
			return
		}
		val options = Minecraft.getInstance().options
		if (livePerspective == null) livePerspective = options.perspective
		options.perspective = sample.perspective
	}

	fun sampleCamera(deltaTracker: DeltaTracker): ByteArray? {
		val player = Minecraft.getInstance().player ?: return null
		val partial = deltaTracker.getGameTimeDeltaPartialTick(true)
		return encodeCamera(
			partial,
			player.lastYaw + (player.yaw - player.lastYaw) * partial + yawOffset,
			player.lastPitch + (player.pitch - player.lastPitch) * partial + pitchOffset,
			perspective = Minecraft.getInstance().options.perspective,
			yawOffset = yawOffset,
			pitchOffset = pitchOffset,
		)
	}

	fun sampleSnapshot(writer: ReplayWriter): ByteArray? {
		val mc = Minecraft.getInstance()
		val player = mc.player ?: return null
		if (writer !== sampledWriter) {
			sampledWriter = writer
			sampledSlots.clear()
		}
		val hands = hands()
		val flags = flag(player.onGround, ON_GROUND) or
			flag(player.isSneaking, SHIFT) or
			flag(player.isSprinting, SPRINTING) or
			flag(player.abilities.flying, FLYING) or
			flag(player.hasItemInUse(), USING_ITEM) or
			flag(mc.isPaused, PAUSED) or
			flag(player.armSwinging, SWINGING) or
			flag(ItemStack.matches(hands.`keyframe$getItemInHand`(), player.inventory.selectedItem), SHOWS_MAIN_HAND_ITEM)
		return encodeSnapshot(
			Snapshot(
				player.x,
				player.y,
				player.z,
				player.yaw,
				player.pitch,
				player.velocityX,
				player.velocityY,
				player.velocityZ,
				0,
				flags,
				player.inventory.selectedSlot,
				player.itemUseTimer,
				0,
				0,
				player.easedPitch,
				player.easedYaw,
				player.lastEasedPitch,
				player.lastEasedYaw,
				player.bob,
				player.walkDistance,
				0,
				0,
				player.armSwingingTicks,
				player.lastAttackAnimationProgress,
				player.attackAnimationProgress,
				hands.`keyframe$getHandHeight`(),
				hands.`keyframe$getLastHandHeight`(),
				player.tilt,
				player.lastTilt,
				sampleSlots(player),
				ScreenEffects(mc.gui.ticks, player.portalTime, player.lastPortalTime, 0f, 0f),
			),
		)
	}

	private fun flag(set: Boolean, flag: Int) = if (set) flag else 0

	private fun sampleSlots(player: LocalClientPlayerEntity): List<SlotChange> {
		val inventory = player.inventory
		val changes = ArrayList<SlotChange>()
		for (slot in 0 until inventory.size) sampleSlot(slot, inventory.getItem(slot), changes)
		sampleSlot(CARRIED_SLOT, inventory.cursorItem, changes)
		val menu = player.menu
		if (menu is Mixin_CreativePlayerMenu_ScreenState) return changes
		menu.slots.forEachIndexed { index, slot ->
			if (slot.inventory !== inventory) sampleSlot(menuSlot(menu.networkId, index), slot.item, changes)
		}
		return changes
	}

	private fun sampleSlot(slot: Int, stack: ItemStack?, changes: MutableList<SlotChange>) {
		if (ItemStack.matches(stack, sampledSlots[slot])) return
		sampledSlots[slot] = stack?.copy()
		try {
			changes += SlotChange(slot, encodeStack(stack))
		} catch (e: RuntimeException) {
			LOGGER.warn("Could not record inventory slot {}", slot, e)
		}
	}

	private fun applySlots(player: LocalClientPlayerEntity) {
		val inventory = player.inventory
		for ((slot, stack) in pendingSlots) {
			try {
				when (slot) {
					CARRIED_SLOT -> inventory.cursorItem = decodeStack(stack)
					in 0 until inventory.size -> inventory.setItem(slot, decodeStack(stack))
					else -> player.menu.slots.getOrNull(menuSlotIndex(slot, player.menu.networkId))
						?.takeIf { it.inventory !== inventory }
						?.item = decodeStack(stack)
				}
			} catch (e: IOException) {
				LOGGER.warn("Could not restore inventory slot {}", slot, e)
			}
		}
		pendingSlots.clear()
	}

	private fun applyBody(player: LocalClientPlayerEntity, snapshot: Snapshot) {
		player.setPosition(snapshot.x, snapshot.y, snapshot.z)
		player.yaw = snapshot.yRot
		player.pitch = snapshot.xRot
		player.velocityX = snapshot.deltaX
		player.velocityY = snapshot.deltaY
		player.velocityZ = snapshot.deltaZ
		player.onGround = snapshot.has(ON_GROUND)
		player.abilities.flying = snapshot.has(FLYING)
		if (player.isSprinting != snapshot.has(SPRINTING)) player.isSprinting = snapshot.has(SPRINTING)
		(player as Mixin_PlayerEntity_Puppet).`keyframe$setItemInUse`(if (snapshot.has(USING_ITEM)) player.inventory.selectedItem else null)
	}

	private fun hands() = Minecraft.getInstance().itemInHandRenderer as Mixin_ItemInHandRenderer_Puppet

	private fun applyHands(player: LocalClientPlayerEntity, snapshot: Snapshot) {
		hands().run {
			`keyframe$setHandHeight`(snapshot.mainHandHeight)
			`keyframe$setLastHandHeight`(snapshot.oMainHandHeight)
			if (snapshot.has(SHOWS_MAIN_HAND_ITEM)) `keyframe$setItemInHand`(player.inventory.selectedItem)
		}
	}

	private fun encodeStack(stack: ItemStack?): ByteArray {
		val buffer = PacketByteBuf(Unpooled.buffer())
		buffer.writeItem(stack)
		return ByteArray(buffer.readableBytes()).also(buffer::readBytes)
	}

	private fun decodeStack(stack: ByteArray): ItemStack? = PacketByteBuf(Unpooled.wrappedBuffer(stack)).readItem()
}
