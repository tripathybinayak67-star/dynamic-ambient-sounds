package io.github.das.ambient.mixin;

import com.mojang.blaze3d.audio.DeviceList;
import com.mojang.blaze3d.audio.Library;
import io.github.das.ambient.DynamicAmbientClient;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Library.class)
public abstract class LibraryMixin {
	@Shadow
	private long currentDevice;

	@Inject(method = "init(Ljava/lang/String;Lcom/mojang/blaze3d/audio/DeviceList;Z)V", at = @At("TAIL"))
	private void das$onInit(String deviceName, DeviceList devices, boolean enableHrtf, CallbackInfo ci) {
		DynamicAmbientClient.onAudioContextReady(this.currentDevice);
	}

	@Inject(method = "cleanup()V", at = @At("HEAD"))
	private void das$onCleanup(CallbackInfo ci) {
		DynamicAmbientClient.onAudioContextShutdown();
	}
}
