package io.github.das.ambient.audio;

import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.dsp.WaveSynth;
import io.github.das.ambient.world.AmbientSnapshot;
import io.github.das.ambient.world.SurfaceMaterial;
import org.lwjgl.openal.AL10;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * Manages procedural OpenAL buffers, continuous ambient beds, and a pooled bank
 * of one-shot emitters for footsteps, sonar returns, wildlife, and utility cues.
 */
public final class ProceduralAudioEngine {
	private static final Logger LOG = LoggerFactory.getLogger("dynamic_ambient_sounds");
	private static final int ONE_SHOT_POOL_SIZE = 16;

	private boolean ready;
	private final List<Integer> allBuffers = new ArrayList<>();
	private final List<Integer> allSources = new ArrayList<>();

	// Looping ambient sources
	private int srcWindBase;
	private int srcWindWhistle;
	private int srcCaveDrone;
	private int srcUnderwater;
	private int srcRoofRainSoft;
	private int srcRoofRainBright;
	private int srcThermal;
	private int srcElectrical;
	private int srcPortal;
	private int srcAbyssal;
	private int srcCampfirePad;
	private int srcTinnitus;
	private int srcBiome;

	private final int[] biomeBuffers = new int[9];
	private int boundBiomeKind = -1;

	// One-shot buffers
	private final Map<SurfaceMaterial, Integer> footstepBuffers = new EnumMap<>(SurfaceMaterial.class);
	private int bufSonarPing;
	private final int[] bufEchoReturns = new int[4];
	private int bufHeartbeat;
	private int bufCaveDrip;
	private int bufCricket;
	private int bufDawnBird;
	private int bufIceCreak;
	private int bufThunderTail;
	private int bufLandingThud;
	private int bufThreatTick;
	private int bufArmorClink;

	private final int[] oneShotPool = new int[ONE_SHOT_POOL_SIZE];
	private int poolCursor;

	// Smoothed gains
	private float gWindBase, gWindWhistle, gCave, gWater, gRoofSoft, gRoofBright;
	private float gThermal, gElec, gPortal, gAbyss, gPad, gTinnitus, gBiome;
	private float focusDuckGain = 1.0f;
	private boolean muted;

	// Timers for stochastic cues
	private int tickCounter;
	private int nextDripTick = 80;
	private int nextWildlifeTick = 90;
	private int nextIceCreakTick = 70;
	private int nextOreChimeTick = 50;
	private int nextHeartbeatTick = 20;
	private int nextThreatTick = 25;
	private final Random rng = new Random();

	private final List<ScheduledCue> scheduledCues = new ArrayList<>();

	private record ScheduledCue(long dueTick, int buffer, float gain, float pitch, float relX, float relY, float relZ) {
	}

	public void init() {
		cleanup();
		try {
			AL10.alGetError();
			int bWindBase = uploadMono(WaveSynth.synthWindBed(101L, false));
			int bWindWhistle = uploadMono(WaveSynth.synthWindBed(202L, true));
			int bCave = uploadMono(WaveSynth.synthCaveDrone());
			int bWater = uploadMono(WaveSynth.synthUnderwaterHydrophone());
			int bRoofSoft = uploadMono(WaveSynth.synthRoofRain(false));
			int bRoofBright = uploadMono(WaveSynth.synthRoofRain(true));
			int bThermal = uploadMono(WaveSynth.synthThermalCrackle());
			int bElec = uploadMono(WaveSynth.synthElectricalHum());
			int bPortal = uploadMono(WaveSynth.synthPortalWarble());
			int bAbyss = uploadMono(WaveSynth.synthAbyssalHum());
			int bPad = uploadMono(WaveSynth.synthCampfirePad());
			int bTinnitus = uploadMono(WaveSynth.synthTinnitusRing());

			for (int k = 0; k < biomeBuffers.length; k++) {
				biomeBuffers[k] = uploadMono(WaveSynth.synthBiomeBed(k));
			}

			for (SurfaceMaterial mat : SurfaceMaterial.values()) {
				footstepBuffers.put(mat, uploadMono(WaveSynth.synthFootstep(mat)));
			}

			bufSonarPing = uploadMono(WaveSynth.synthSonarPing());
			for (int i = 0; i < bufEchoReturns.length; i++) {
				bufEchoReturns[i] = uploadMono(WaveSynth.synthEchoReturn(i));
			}
			bufHeartbeat = uploadMono(WaveSynth.synthHeartbeat());
			bufCaveDrip = uploadMono(WaveSynth.synthCaveDrip());
			bufCricket = uploadMono(WaveSynth.synthCricketChirp());
			bufDawnBird = uploadMono(WaveSynth.synthDawnBird());
			bufIceCreak = uploadMono(WaveSynth.synthIceCreak());
			bufThunderTail = uploadMono(WaveSynth.synthThunderTail());
			bufLandingThud = uploadMono(WaveSynth.synthLandingThud());
			bufThreatTick = uploadMono(WaveSynth.synthThreatTick());
			bufArmorClink = uploadMono(WaveSynth.synthArmorClink());

			srcWindBase = createLoopSource(bWindBase);
			srcWindWhistle = createLoopSource(bWindWhistle);
			srcCaveDrone = createLoopSource(bCave);
			srcUnderwater = createLoopSource(bWater);
			srcRoofRainSoft = createLoopSource(bRoofSoft);
			srcRoofRainBright = createLoopSource(bRoofBright);
			srcThermal = createLoopSource(bThermal);
			srcElectrical = createLoopSource(bElec);
			srcPortal = createLoopSource(bPortal);
			srcAbyssal = createLoopSource(bAbyss);
			srcCampfirePad = createLoopSource(bPad);
			srcTinnitus = createLoopSource(bTinnitus);
			srcBiome = createLoopSource(biomeBuffers[0]);
			boundBiomeKind = 0;

			for (int i = 0; i < ONE_SHOT_POOL_SIZE; i++) {
				int s = AL10.alGenSources();
				AL10.alSourcei(s, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
				AL10.alSourcef(s, AL10.AL_ROLLOFF_FACTOR, 0.0f);
				oneShotPool[i] = s;
				allSources.add(s);
			}

			int err = AL10.alGetError();
			if (err != AL10.AL_NO_ERROR) {
				LOG.warn("OpenAL error 0x{} during procedural audio init", Integer.toHexString(err));
			}
			ready = true;
		} catch (Throwable t) {
			LOG.warn("Procedural audio engine init failed", t);
			cleanup();
		}
	}

	private int uploadMono(ByteBuffer pcm) {
		int buf = AL10.alGenBuffers();
		AL10.alBufferData(buf, AL10.AL_FORMAT_MONO16, pcm, WaveSynth.SAMPLE_RATE);
		allBuffers.add(buf);
		return buf;
	}

	private int createLoopSource(int buffer) {
		int src = AL10.alGenSources();
		AL10.alSourcei(src, AL10.AL_BUFFER, buffer);
		AL10.alSourcei(src, AL10.AL_LOOPING, AL10.AL_TRUE);
		AL10.alSourcei(src, AL10.AL_SOURCE_RELATIVE, AL10.AL_TRUE);
		AL10.alSourcef(src, AL10.AL_GAIN, 0.0f);
		AL10.alSourcef(src, AL10.AL_ROLLOFF_FACTOR, 0.0f);
		AL10.alSource3f(src, AL10.AL_POSITION, 0.0f, 0.0f, 0.0f);
		allSources.add(src);
		return src;
	}

	public void toggleMute() {
		muted = !muted;
	}

	public boolean isMuted() {
		return muted;
	}

	public void tick(AmbientSnapshot snap, AmbientConfig cfg) {
		if (!ready) return;
		tickCounter++;

		float targetFocus = (!cfg.windowFocusDucking || snap.windowFocused) ? 1.0f : 0.25f;
		focusDuckGain = lerp(focusDuckGain, targetFocus, 0.12f);

		float master = (cfg.enabled && !muted && snap.inWorld) ? cfg.masterVolume * focusDuckGain : 0.0f;

		// Cozy campfire/sleep pad gently softens harsh wind/cave layers
		float calmDamp = (cfg.campfireSleepPad && snap.campfireCozyIntensity > 0.1f)
				? (1.0f - 0.55f * snap.campfireCozyIntensity) : 1.0f;

		float tWindBase = 0.0f;
		float tWindWhistle = 0.0f;
		if (cfg.windAltitude && !snap.underwater) {
			float w = snap.windIntensity * cfg.windGain * calmDamp;
			if (cfg.fallVelocityRush && snap.verticalSpeed < -0.55) {
				w += (float) Math.min(0.75, (-snap.verticalSpeed - 0.55) * 0.65);
			}
			tWindBase = Math.min(0.85f, w * 0.55f);
			float whistleDrive = Math.max(0.0f, snap.altitudeFactor - 0.2f) * 0.7f;
			if (cfg.elytraMachWhistle && snap.elytraFlying) {
				whistleDrive += (float) Math.min(0.85, snap.horizontalSpeed * 0.75 + Math.max(0.0, -snap.verticalSpeed) * 0.5);
			}
			tWindWhistle = Math.min(0.70f, whistleDrive * w * 0.65f);
		}

		float tCave = (cfg.caveReverb && !snap.underwater) ? snap.caveFactor * 0.38f * calmDamp : 0.0f;
		float tWater = (cfg.underwaterAudio && snap.underwater) ? 0.52f * cfg.underwaterMuffle : 0.0f;

		float tRoofSoft = 0.0f;
		float tRoofBright = 0.0f;
		if (cfg.indoorRoofRain && snap.raining && snap.sheltered && !snap.underwater) {
			boolean bright = snap.roofMaterial == SurfaceMaterial.GLASS || snap.roofMaterial == SurfaceMaterial.METAL;
			if (bright) {
				tRoofBright = 0.42f * cfg.biomeGain;
			} else {
				tRoofSoft = 0.38f * cfg.biomeGain;
			}
		}

		float tThermal = (cfg.thermalLavaCrackle && !snap.underwater) ? snap.thermalIntensity * 0.42f * cfg.biomeGain : 0.0f;
		float tElec = (cfg.redstoneConduitHum && !snap.underwater) ? snap.redstoneIntensity * 0.26f * cfg.utilityGain : 0.0f;
		float tPortal = (cfg.portalRiftWarble && !snap.underwater) ? snap.portalIntensity * 0.36f * cfg.utilityGain : 0.0f;
		float tAbyss = (cfg.abyssalVoidHum && !snap.underwater) ? snap.abyssalIntensity * 0.40f * cfg.biomeGain : 0.0f;
		float tPad = (cfg.campfireSleepPad && !snap.underwater) ? snap.campfireCozyIntensity * 0.34f * cfg.biomeGain : 0.0f;
		float tTinnitus = (cfg.blastTinnitus) ? snap.tinnitusLevel * 0.28f * cfg.utilityGain : 0.0f;
		float tBiome = (cfg.biomeSoundscapes && !snap.underwater && snap.skyExposure > 0.25f)
				? 0.22f * snap.skyExposure * cfg.biomeGain : 0.0f;

		// Smooth crossfades
		gWindBase = lerp(gWindBase, tWindBase * master, 0.09f);
		gWindWhistle = lerp(gWindWhistle, tWindWhistle * master, 0.11f);
		gCave = lerp(gCave, tCave * master, 0.07f);
		gWater = lerp(gWater, tWater * master, 0.18f);
		gRoofSoft = lerp(gRoofSoft, tRoofSoft * master, 0.08f);
		gRoofBright = lerp(gRoofBright, tRoofBright * master, 0.08f);
		gThermal = lerp(gThermal, tThermal * master, 0.10f);
		gElec = lerp(gElec, tElec * master, 0.12f);
		gPortal = lerp(gPortal, tPortal * master, 0.10f);
		gAbyss = lerp(gAbyss, tAbyss * master, 0.06f);
		gPad = lerp(gPad, tPad * master, 0.05f);
		gTinnitus = lerp(gTinnitus, tTinnitus * master, 0.20f);
		gBiome = lerp(gBiome, tBiome * master, 0.06f);

		float windPanX = cfg.directionalWindShear ? snap.windStereoPan * 0.85f : 0.0f;
		float windPitch = 0.88f + Math.min(0.45f, snap.windIntensity * 0.28f + (float) Math.max(0.0, -snap.verticalSpeed) * 0.22f);
		updateLoop(srcWindBase, gWindBase, windPitch, windPanX);
		updateLoop(srcWindWhistle, gWindWhistle, 0.92f + (snap.elytraFlying ? 0.32f : snap.altitudeFactor * 0.25f), -windPanX * 0.5f);
		updateLoop(srcCaveDrone, gCave, 0.94f + (1.0f - snap.caveFactor) * 0.12f, 0.0f);
		updateLoop(srcUnderwater, gWater, 0.96f, 0.0f);
		updateLoop(srcRoofRainSoft, gRoofSoft, 0.96f, 0.0f);
		updateLoop(srcRoofRainBright, gRoofBright, 1.04f, 0.0f);
		updateLoop(srcThermal, gThermal, 0.95f + snap.thermalIntensity * 0.15f, 0.0f);
		updateLoop(srcElectrical, gElec, 0.92f + snap.redstoneIntensity * 0.22f, 0.0f);
		updateLoop(srcPortal, gPortal, 0.96f + snap.portalIntensity * 0.14f, 0.0f);
		updateLoop(srcAbyssal, gAbyss, 0.90f, 0.0f);
		updateLoop(srcCampfirePad, gPad, 1.0f, 0.0f);
		updateLoop(srcTinnitus, gTinnitus, 1.0f, 0.0f);

		if (snap.biomeKind != boundBiomeKind && snap.biomeKind >= 0 && snap.biomeKind < biomeBuffers.length) {
			AL10.alSourceStop(srcBiome);
			AL10.alSourcei(srcBiome, AL10.AL_BUFFER, biomeBuffers[snap.biomeKind]);
			boundBiomeKind = snap.biomeKind;
		}
		updateLoop(srcBiome, gBiome, 1.0f, 0.0f);

		if (master > 0.01f) {
			tickStochasticCues(snap, cfg, master);
			drainScheduledCues(master);
		} else {
			scheduledCues.clear();
		}

		// Feed live HUD telemetry
		float energy = gWindBase + gWindWhistle + gCave + gWater + gRoofSoft + gRoofBright
				+ gThermal + gElec + gPortal + gAbyss + gPad + gBiome;
		snap.liveEnergyMeter = Math.min(1.0f, energy * 1.15f);
		snap.activeVoiceCount = countPlayingSources();
	}

	private void updateLoop(int src, float gain, float pitch, float panX) {
		AL10.alSourcef(src, AL10.AL_GAIN, gain);
		AL10.alSourcef(src, AL10.AL_PITCH, Math.max(0.5f, Math.min(2.0f, pitch)));
		AL10.alSource3f(src, AL10.AL_POSITION, panX, 0.0f, -0.35f);
		int state = AL10.alGetSourcei(src, AL10.AL_SOURCE_STATE);
		if (gain > 0.004f && state != AL10.AL_PLAYING) {
			AL10.alSourcePlay(src);
		} else if (gain <= 0.002f && state == AL10.AL_PLAYING) {
			AL10.alSourcePause(src);
		}
	}

	private void tickStochasticCues(AmbientSnapshot snap, AmbientConfig cfg, float master) {
		// Cave water drips
		if (cfg.caveReverb && !snap.underwater && snap.caveFactor > 0.45f && tickCounter >= nextDripTick) {
			float pan = (rng.nextFloat() * 2.0f - 1.0f) * 1.4f;
			playOneShot(bufCaveDrip, 0.16f * snap.caveFactor * master, 0.80f + rng.nextFloat() * 0.45f, pan, 0.4f, -0.5f);
			nextDripTick = tickCounter + 55 + rng.nextInt(130);
		}

		// Day/night wildlife (crickets at dusk/night, dawn bird warbles at sunrise)
		if (cfg.dayNightWildlife && !snap.underwater && !snap.raining && snap.skyExposure > 0.55f
				&& snap.biomeKind <= AmbientSnapshot.BIOME_FOREST && tickCounter >= nextWildlifeTick) {
			float pan = (rng.nextFloat() * 2.0f - 1.0f) * 1.8f;
			if (snap.dayTimeFraction >= 0.52f && snap.dayTimeFraction <= 0.94f) {
				playOneShot(bufCricket, 0.12f * cfg.biomeGain * master, 0.92f + rng.nextFloat() * 0.16f, pan, -0.2f, -0.8f);
			} else if (snap.dayTimeFraction < 0.14f || snap.dayTimeFraction > 0.96f) {
				playOneShot(bufDawnBird, 0.14f * cfg.biomeGain * master, 0.88f + rng.nextFloat() * 0.28f, pan, 0.7f, -0.8f);
			}
			nextWildlifeTick = tickCounter + 60 + rng.nextInt(120);
		}

		// Glacial ice creak on ice / frost biomes
		if (cfg.glacialIceCreak && !snap.underwater && (snap.frostIntensity > 0.3f || snap.groundMaterial == SurfaceMaterial.ICE)
				&& tickCounter >= nextIceCreakTick) {
			float g = (snap.groundMaterial == SurfaceMaterial.ICE ? 0.20f : 0.13f * snap.frostIntensity) * cfg.biomeGain * master;
			playOneShot(bufIceCreak, g, 0.85f + rng.nextFloat() * 0.30f, (rng.nextFloat() - 0.5f) * 1.2f, -0.5f, -0.4f);
			nextIceCreakTick = tickCounter + 75 + rng.nextInt(135);
		}

		// Ore & hollow cavity resonance shimmer
		if (cfg.oreCavityResonance && snap.oreResonanceIntensity > 0.2f && tickCounter >= nextOreChimeTick) {
			playOneShot(bufEchoReturns[2], 0.11f * snap.oreResonanceIntensity * cfg.utilityGain * master,
					0.95f + rng.nextFloat() * 0.15f, (rng.nextFloat() - 0.5f) * 0.8f, 0.0f, -0.4f);
			nextOreChimeTick = tickCounter + 45 + rng.nextInt(55);
		}

		// Low-health heartbeat
		if (cfg.lowHealthHeartbeat && snap.healthFraction < 0.32f && snap.healthFraction > 0.0f && tickCounter >= nextHeartbeatTick) {
			float urgency = 1.0f - (snap.healthFraction / 0.32f);
			playOneShot(bufHeartbeat, (0.25f + 0.30f * urgency) * cfg.utilityGain * master, 0.95f + urgency * 0.2f, 0.0f, 0.0f, 0.0f);
			nextHeartbeatTick = tickCounter + Math.max(10, (int) (24 - urgency * 12));
		}

		// Rear hostile mob threat pulse
		if (cfg.rearMobThreatPulse && snap.rearThreatIntensity > 0.2f && tickCounter >= nextThreatTick) {
			playOneShot(bufThreatTick, 0.22f * snap.rearThreatIntensity * cfg.utilityGain * master,
					0.90f + snap.rearThreatIntensity * 0.25f, snap.rearThreatPan, 0.0f, 0.85f);
			nextThreatTick = tickCounter + Math.max(12, (int) (32 - snap.rearThreatIntensity * 18));
		}
	}

	private void drainScheduledCues(float master) {
		if (scheduledCues.isEmpty()) return;
		Iterator<ScheduledCue> it = scheduledCues.iterator();
		while (it.hasNext()) {
			ScheduledCue cue = it.next();
			if (tickCounter >= cue.dueTick) {
				playOneShot(cue.buffer, cue.gain * master, cue.pitch, cue.relX, cue.relY, cue.relZ);
				it.remove();
			}
		}
	}

	public void playFootstep(SurfaceMaterial mat, boolean sprinting, boolean metalArmor, AmbientConfig cfg) {
		if (!ready || muted || !cfg.enabled || !cfg.materialFootsteps) return;
		Integer buf = footstepBuffers.get(mat);
		if (buf == null) return;
		float gain = (sprinting ? 0.24f : 0.15f) * cfg.footstepGain * cfg.masterVolume * focusDuckGain;
		float pitch = (sprinting ? 1.04f : 0.94f) + (rng.nextFloat() - 0.5f) * 0.16f;
		playOneShot(buf, gain, pitch, (rng.nextFloat() - 0.5f) * 0.25f, -0.7f, 0.0f);
		if (metalArmor && cfg.armorHelmetResonance && sprinting) {
			playOneShot(bufArmorClink, 0.10f * cfg.utilityGain * cfg.masterVolume * focusDuckGain,
					0.92f + rng.nextFloat() * 0.18f, (rng.nextFloat() - 0.5f) * 0.3f, -0.2f, 0.0f);
		}
	}

	public void playLandingThud(float impactStrength, AmbientConfig cfg) {
		if (!ready || muted || !cfg.enabled || !cfg.fallVelocityRush) return;
		float gain = Math.min(0.65f, 0.18f + impactStrength * 0.35f) * cfg.masterVolume * focusDuckGain;
		playOneShot(bufLandingThud, gain, 0.85f + rng.nextFloat() * 0.18f, 0.0f, -0.8f, 0.0f);
	}

	public void playThunderTail(float delaySec, float intensity, AmbientConfig cfg) {
		if (!ready || muted || !cfg.enabled || !cfg.thunderShockwave) return;
		long due = tickCounter + Math.max(1, (long) (delaySec * 20.0f));
		scheduledCues.add(new ScheduledCue(due, bufThunderTail,
				Math.min(0.65f, intensity * 0.45f * cfg.biomeGain),
				0.82f + rng.nextFloat() * 0.24f,
				(rng.nextFloat() - 0.5f) * 1.4f, 0.5f, -0.6f));
	}

	public void triggerSonarPing(List<EchoHit> hits, AmbientConfig cfg) {
		if (!ready || muted || !cfg.enabled || !cfg.echolocationPing) return;
		float master = cfg.masterVolume * focusDuckGain;
		playOneShot(bufSonarPing, 0.36f * cfg.utilityGain * master, 1.0f, 0.0f, 0.0f, -0.3f);
		for (EchoHit hit : hits) {
			long delayTicks = Math.max(2L, Math.round(hit.distance() * 0.65));
			int idx = Math.max(0, Math.min(bufEchoReturns.length - 1, hit.materialCode()));
			float gain = Math.max(0.06f, 0.30f * (1.0f - hit.distance() / 32.0f)) * cfg.utilityGain;
			float pitch = 0.85f + Math.min(0.4f, (1.0f - hit.distance() / 32.0f) * 0.35f);
			scheduledCues.add(new ScheduledCue(tickCounter + delayTicks, bufEchoReturns[idx], gain, pitch,
					hit.relX(), hit.relY(), hit.relZ()));
		}
	}

	public record EchoHit(float distance, int materialCode, float relX, float relY, float relZ) {
	}

	private void playOneShot(int buffer, float gain, float pitch, float x, float y, float z) {
		if (!ready || buffer == 0 || gain <= 0.002f) return;
		int src = oneShotPool[poolCursor];
		poolCursor = (poolCursor + 1) % ONE_SHOT_POOL_SIZE;
		AL10.alSourceStop(src);
		AL10.alSourcei(src, AL10.AL_BUFFER, buffer);
		AL10.alSourcef(src, AL10.AL_GAIN, Math.min(1.0f, gain));
		AL10.alSourcef(src, AL10.AL_PITCH, Math.max(0.5f, Math.min(2.0f, pitch)));
		AL10.alSource3f(src, AL10.AL_POSITION, x, y, z);
		AL10.alSourcePlay(src);
	}

	private int countPlayingSources() {
		int count = 0;
		for (int s : allSources) {
			if (AL10.alGetSourcei(s, AL10.AL_SOURCE_STATE) == AL10.AL_PLAYING) {
				count++;
			}
		}
		return count;
	}

	private static float lerp(float a, float b, float t) {
		return a + (b - a) * t;
	}

	public void cleanup() {
		ready = false;
		scheduledCues.clear();
		for (int s : allSources) {
			AL10.alSourceStop(s);
			AL10.alDeleteSources(s);
		}
		allSources.clear();
		for (int b : allBuffers) {
			AL10.alDeleteBuffers(b);
		}
		allBuffers.clear();
		footstepBuffers.clear();
		boundBiomeKind = -1;
	}
}
