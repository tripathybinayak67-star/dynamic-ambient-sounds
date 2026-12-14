package io.github.das.ambient.audio;

import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.world.AmbientSnapshot;
import org.lwjgl.openal.AL10;
import org.lwjgl.openal.AL11;
import org.lwjgl.openal.ALC10;
import org.lwjgl.openal.EXTEfx;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Owns the OpenAL EFX auxiliary reverb slot and a small bank of low-pass filters
 * applied to game channels for cave reverb, underwater muffling, and wall occlusion.
 */
public final class OpenAlEfx {
	private static final Logger LOG = LoggerFactory.getLogger("dynamic_ambient_sounds");

	private boolean available;
	private int reverbSlot;
	private int reverbEffect;
	private final int[] lowpassFilters = new int[6];

	private float appliedDecay = -1.0f;
	private float appliedGain = -1.0f;

	public void init(long deviceHandle) {
		cleanup();
		if (deviceHandle == 0L || !ALC10.alcIsExtensionPresent(deviceHandle, "ALC_EXT_EFX")) {
			LOG.info("OpenAL EFX extension not present on current audio device; reverb/occlusion filters disabled");
			return;
		}
		try {
			AL10.alGetError();
			reverbSlot = EXTEfx.alGenAuxiliaryEffectSlots();
			reverbEffect = EXTEfx.alGenEffects();
			EXTEfx.alEffecti(reverbEffect, EXTEfx.AL_EFFECT_TYPE, EXTEfx.AL_EFFECT_REVERB);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DENSITY, 0.8f);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DIFFUSION, 0.85f);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_GAIN, 0.32f);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_GAINHF, 0.75f);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DECAY_TIME, 1.6f);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DECAY_HFRATIO, 0.65f);
			EXTEfx.alAuxiliaryEffectSloti(reverbSlot, EXTEfx.AL_EFFECTSLOT_EFFECT, reverbEffect);
			EXTEfx.alAuxiliaryEffectSlotf(reverbSlot, EXTEfx.AL_EFFECTSLOT_GAIN, 0.0f);

			// Six discrete low-pass buckets from subtle (0) to heavy underwater/thick-wall muffle (5)
			float[] gains = {0.95f, 0.86f, 0.74f, 0.60f, 0.48f, 0.36f};
			float[] hfGains = {0.72f, 0.48f, 0.28f, 0.16f, 0.08f, 0.035f};
			for (int i = 0; i < lowpassFilters.length; i++) {
				int f = EXTEfx.alGenFilters();
				EXTEfx.alFilteri(f, EXTEfx.AL_FILTER_TYPE, EXTEfx.AL_FILTER_LOWPASS);
				EXTEfx.alFilterf(f, EXTEfx.AL_LOWPASS_GAIN, gains[i]);
				EXTEfx.alFilterf(f, EXTEfx.AL_LOWPASS_GAINHF, hfGains[i]);
				lowpassFilters[i] = f;
			}

			int err = AL10.alGetError();
			if (err != AL10.AL_NO_ERROR) {
				LOG.warn("OpenAL EFX init reported AL error 0x{}", Integer.toHexString(err));
				cleanup();
				return;
			}
			available = true;
		} catch (Throwable t) {
			LOG.warn("OpenAL EFX setup failed, continuing without EFX", t);
			cleanup();
		}
	}

	public void updateRoom(AmbientSnapshot snap, AmbientConfig cfg) {
		if (!available) return;

		boolean wantReverb = cfg.enabled && cfg.caveReverb && snap.inWorld && snap.caveFactor > 0.05f && !snap.underwater;
		float targetGain = wantReverb ? Math.min(1.0f, snap.caveFactor * cfg.caveReverbWet * 0.85f) : 0.0f;
		float targetDecay = Math.max(0.35f, Math.min(4.8f, snap.estimatedRt60));

		if (Math.abs(targetGain - appliedGain) > 0.015f) {
			EXTEfx.alAuxiliaryEffectSlotf(reverbSlot, EXTEfx.AL_EFFECTSLOT_GAIN, targetGain);
			appliedGain = targetGain;
		}
		if (wantReverb && Math.abs(targetDecay - appliedDecay) > 0.08f) {
			float hfRatio = Math.max(0.25f, Math.min(0.95f, 1.05f - snap.roomAbsorption * 0.75f));
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DECAY_TIME, targetDecay);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DECAY_HFRATIO, hfRatio);
			EXTEfx.alEffectf(reverbEffect, EXTEfx.AL_REVERB_DIFFUSION, Math.min(1.0f, 0.55f + snap.enclosure * 0.40f));
			EXTEfx.alAuxiliaryEffectSloti(reverbSlot, EXTEfx.AL_EFFECTSLOT_EFFECT, reverbEffect);
			appliedDecay = targetDecay;
		}
	}

	public void applyToSource(int alSource, float occlusion, AmbientSnapshot snap, AmbientConfig cfg, boolean isRelative) {
		if (!available || alSource <= 0) return;
		if (!cfg.enabled || !snap.inWorld || isRelative) {
			AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
			AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
			return;
		}

		float muffle = 0.0f;
		if (cfg.underwaterAudio && snap.underwater) {
			muffle = Math.max(muffle, 0.75f * cfg.underwaterMuffle + 0.15f);
		}
		if (cfg.wallOcclusion && occlusion > 0.05f) {
			muffle = Math.max(muffle, occlusion);
		}
		if (cfg.blastTinnitus && snap.tinnitusLevel > 0.08f) {
			muffle = Math.max(muffle, snap.tinnitusLevel * 0.72f);
		}
		if (cfg.armorHelmetResonance && snap.armorMetalFactor > 0.35f) {
			muffle = Math.max(muffle, 0.12f * snap.armorMetalFactor);
		}

		if (muffle > 0.06f) {
			int bucket = Math.min(lowpassFilters.length - 1, Math.max(0, (int) (muffle * lowpassFilters.length)));
			AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, lowpassFilters[bucket]);
		} else {
			AL10.alSourcei(alSource, EXTEfx.AL_DIRECT_FILTER, EXTEfx.AL_FILTER_NULL);
		}

		if (cfg.caveReverb && snap.caveFactor > 0.05f && !snap.underwater) {
			int sendFilter = (muffle > 0.35f) ? lowpassFilters[2] : EXTEfx.AL_FILTER_NULL;
			AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER, reverbSlot, 0, sendFilter);
		} else {
			AL11.alSource3i(alSource, EXTEfx.AL_AUXILIARY_SEND_FILTER, EXTEfx.AL_EFFECTSLOT_NULL, 0, EXTEfx.AL_FILTER_NULL);
		}
		AL10.alGetError();
	}

	public boolean isAvailable() {
		return available;
	}

	public void cleanup() {
		available = false;
		appliedDecay = -1.0f;
		appliedGain = -1.0f;
		if (reverbSlot != 0) {
			EXTEfx.alDeleteAuxiliaryEffectSlots(reverbSlot);
			reverbSlot = 0;
		}
		if (reverbEffect != 0) {
			EXTEfx.alDeleteEffects(reverbEffect);
			reverbEffect = 0;
		}
		for (int i = 0; i < lowpassFilters.length; i++) {
			if (lowpassFilters[i] != 0) {
				EXTEfx.alDeleteFilters(lowpassFilters[i]);
				lowpassFilters[i] = 0;
			}
		}
	}
}
