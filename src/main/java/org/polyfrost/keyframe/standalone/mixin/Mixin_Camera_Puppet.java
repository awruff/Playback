package org.polyfrost.keyframe.standalone.mixin;

import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import net.minecraft.client.Camera;
//? if >=26.1 {
import net.minecraft.client.DeltaTracker;
//?} else
/*import net.minecraft.client.Minecraft;*/
//? if >=26.1 {
import net.minecraft.client.renderer.state.level.CameraRenderState;
//?}
import net.minecraft.world.phys.Vec3;
import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.polyfrost.keyframe.camera.ViewCapture;
import org.polyfrost.keyframe.standalone.editor.CameraPose;
import org.polyfrost.keyframe.standalone.playback.FreeCamera;
import org.polyfrost.keyframe.standalone.playback.Keyframe;
import org.polyfrost.keyframe.standalone.playback.Puppet;
import org.polyfrost.keyframe.standalone.recording.Recorder;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Camera.class)
abstract class Mixin_Camera_Puppet {
	@Shadow private boolean detached;
	@Shadow @Final private Quaternionf rotation;
	@Shadow @Final private Vector3f forwards;
	@Shadow @Final private Vector3f up;
	@Shadow @Final private Vector3f left;

	@Shadow protected abstract void setRotation(float yRot, float xRot);

	@Shadow protected abstract void setPosition(double x, double y, double z);

	//? if >=1.21.11 {
	@Shadow public abstract Vec3 position();

	@Shadow public abstract float yRot();

	@Shadow public abstract float xRot();
	//?} else {
	/*@Shadow public abstract Vec3 getPosition();

	@Shadow public abstract float getYRot();

	@Shadow public abstract float getXRot();
	*///?}

	@Unique
	private void keyframe$moveFree(float partialTick) {
		CameraPose pose = Puppet.INSTANCE.freePose(partialTick);
		if (pose == null) return;
		setPosition(pose.getX(), pose.getY(), pose.getZ());
		setRotation(pose.getYaw(), pose.getPitch());
		if (pose.getRoll() != 0f) {
			rotation.rotateZ((float) Math.toRadians(-pose.getRoll()));
			forwards.set(0f, 0f, -1f).rotate(rotation);
			up.set(0f, 1f, 0f).rotate(rotation);
			left.set(-1f, 0f, 0f).rotate(rotation);
		}
		detached = true;
	}

	@Unique
	private void keyframe$see() {
		if (!Keyframe.INSTANCE.getActive()) return;
		CameraPose current = FreeCamera.INSTANCE.getCurrent();
		if (current != null) {
			FreeCamera.INSTANCE.saw(current);
			return;
		}
		//? if >=1.21.11 {
		Vec3 position = position();
		FreeCamera.INSTANCE.saw(new CameraPose(position.x, position.y, position.z, yRot(), xRot(), 0f, ViewCapture.lastFov()));
		//?} else {
		/*Vec3 position = getPosition();
		FreeCamera.INSTANCE.saw(new CameraPose(position.x, position.y, position.z, getYRot(), getXRot(), 0f, ViewCapture.lastFov()));
		*///?}
	}

	//? if >=26.1 {
	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))
	//?} else
	/*@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewYRot(F)F"))*/
	private float keyframe$playYaw(float yaw) {
		return ViewCapture.playYaw(yaw);
	}

	//? if >=26.1 {
	@ModifyExpressionValue(method = "alignWithEntity", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))
	//?} else
	/*@ModifyExpressionValue(method = "setup", at = @At(value = "INVOKE", target = "Lnet/minecraft/world/entity/Entity;getViewXRot(F)F"))*/
	private float keyframe$playPitch(float pitch) {
		return ViewCapture.playPitch(pitch);
	}

	//? if >=26.1 {
	@Inject(method = "update", at = @At("HEAD"))
	private void keyframe$applyCamera(DeltaTracker deltaTracker, CallbackInfo ci) {
		Puppet.INSTANCE.applyCamera(deltaTracker);
	}

	@Inject(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;alignWithEntity(F)V", shift = At.Shift.AFTER))
	private void keyframe$freeCamera(DeltaTracker deltaTracker, CallbackInfo ci) {
		keyframe$moveFree(deltaTracker.getGameTimeDeltaPartialTick(true));
	}

	@ModifyExpressionValue(method = "update", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;calculateFov(F)F"))
	private float keyframe$fov(float fov) {
		return ViewCapture.fov(fov);
	}

	@Inject(method = "update", at = @At("TAIL"))
	private void keyframe$writeCamera(DeltaTracker deltaTracker, CallbackInfo ci) {
		ViewCapture.capture((Camera) (Object) this, deltaTracker.getGameTimeDeltaPartialTick(true));
		Recorder.INSTANCE.writeCamera(deltaTracker);
		keyframe$see();
	}

	//? if >=26.3 {
	@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void keyframe$steadyFreeCamera(CameraRenderState cameraState, DeltaTracker deltaTracker, CallbackInfo ci) {
	//?} else {
	/*@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void keyframe$steadyFreeCamera(CameraRenderState cameraState, float partialTick, CallbackInfo ci) {
	*///?}
		if (FreeCamera.INSTANCE.getCurrent() == null) return;
		cameraState.entityRenderState.isLiving = false;
		cameraState.entityRenderState.isPlayer = false;
	}
	//?} else {
	/*@Inject(method = "setup", at = @At("HEAD"))
	private void keyframe$applyCamera(CallbackInfo ci) {
		Puppet.INSTANCE.applyCamera(Minecraft.getInstance().getDeltaTracker());
	}

	@Inject(method = "setup", at = @At("TAIL"))
	private void keyframe$writeCamera(CallbackInfo ci) {
		float partialTick = Minecraft.getInstance().getDeltaTracker().getGameTimeDeltaPartialTick(true);
		keyframe$moveFree(partialTick);
		ViewCapture.capture((Camera) (Object) this, partialTick);
		Recorder.INSTANCE.writeCamera(Minecraft.getInstance().getDeltaTracker());
		keyframe$see();
	}
	*///?}
}
