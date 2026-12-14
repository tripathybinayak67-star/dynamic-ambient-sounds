package io.github.das.ambient.mixin;

import com.mojang.blaze3d.audio.Channel;
import io.github.das.ambient.DynamicAmbientClient;
import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.world.AmbientSnapshot;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.openal.AL10;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(Channel.class)
public abstract class ChannelMixin {
	@Shadow
	@Final
	private int source;

	@Unique
	private Vec3 das$lastPos;
	@Unique
	private Vec3 das$prevPos;
	@Unique
	private boolean das$relative;
	@Unique
	private float das$dopplerScale = 1.0f;

	@Inject(method = "setRelative(Z)V", at = @At("HEAD"))
	private void das$trackRelative(boolean relative, CallbackInfo ci) {
		this.das$relative = relative;
	}

	@Inject(method = "setSelfPosition(Lnet/minecraft/world/phys/Vec3;)V", at = @At("HEAD"))
	private void das$onPosition(Vec3 pos, CallbackInfo ci) {
		this.das$prevPos = this.das$lastPos;
		this.das$lastPos = pos;
		das$updateChannelAcoustics();
	}

	@Inject(method = "play()V", at = @At("HEAD"))
	private void das$onPlay(CallbackInfo ci) {
		das$updateChannelAcoustics();
	}

	@Inject(method = "setPitch(F)V", at = @At("HEAD"), cancellable = true)
	private void das$onSetPitch(float pitch, CallbackInfo ci) {
		AmbientConfig cfg = DynamicAmbientClient.config();
		if (cfg.enabled && cfg.dopplerShift && !das$relative && Math.abs(das$dopplerScale - 1.0f) > 0.008f) {
			float adjusted = Math.max(0.5f, Math.min(2.0f, pitch * das$dopplerScale));
			AL10.alSourcef(this.source, AL10.AL_PITCH, adjusted);
			ci.cancel();
		}
	}

	@Unique
	private void das$updateChannelAcoustics() {
		AmbientConfig cfg = DynamicAmbientClient.config();
		AmbientSnapshot snap = DynamicAmbientClient.scanner().snapshot();
		if (!snap.inWorld) return;

		float occlusion = 0.0f;
		if (!das$relative && das$lastPos != null && cfg.wallOcclusion) {
			occlusion = DynamicAmbientClient.scanner().computeOcclusion(das$lastPos);
		}
		DynamicAmbientClient.efx().applyToSource(this.source, occlusion, snap, cfg, das$relative);

		// Compute subtle Doppler scale from radial velocity relative to listener
		das$dopplerScale = 1.0f;
		if (!das$relative && cfg.dopplerShift && das$lastPos != null && das$prevPos != null) {
			LocalPlayer player = Minecraft.getInstance().player;
			if (player != null) {
				Vec3 toListener = player.getEyePosition().subtract(das$lastPos);
				double dist = toListener.length();
				if (dist > 1.0 && dist < 40.0) {
					Vec3 dir = toListener.scale(1.0 / dist);
					Vec3 srcVel = das$lastPos.subtract(das$prevPos);
					Vec3 relVel = srcVel.subtract(player.getDeltaMovement());
					double radial = relVel.dot(dir);
					// Speed of sound in blocks/tick (~17 b/t), clamped to subtle +/-14%
					double shift = 1.0 + Math.max(-0.14, Math.min(0.14, radial / 17.0));
					das$dopplerScale = (float) shift;
				}
			}
		}
	}
}
