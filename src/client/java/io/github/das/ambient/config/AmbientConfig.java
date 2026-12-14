package io.github.das.ambient.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

public final class AmbientConfig {
	private static final Logger LOG = LoggerFactory.getLogger("dynamic_ambient_sounds");
	private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
	private static final Path CONFIG_PATH = FabricLoader.getInstance()
			.getConfigDir()
			.resolve("dynamic_ambient_sounds.json");

	public boolean enabled = true;
	public float masterVolume = 0.85f;
	public float windGain = 1.0f;
	public float caveReverbWet = 0.78f;
	public float underwaterMuffle = 0.85f;
	public float footstepGain = 0.65f;
	public float biomeGain = 0.72f;
	public float utilityGain = 0.75f;
	public boolean showHud = false;

	public boolean windAltitude = true;
	public boolean directionalWindShear = true;
	public boolean caveReverb = true;
	public boolean underwaterAudio = true;
	public boolean materialFootsteps = true;
	public boolean wallOcclusion = true;
	public boolean echolocationPing = true;
	public boolean oreCavityResonance = true;
	public boolean dopplerShift = true;
	public boolean armorHelmetResonance = true;
	public boolean blastTinnitus = true;
	public boolean lowHealthHeartbeat = true;
	public boolean thermalLavaCrackle = true;
	public boolean biomeSoundscapes = true;
	public boolean dayNightWildlife = true;
	public boolean indoorRoofRain = true;
	public boolean elytraMachWhistle = true;
	public boolean abyssalVoidHum = true;
	public boolean redstoneConduitHum = true;
	public boolean portalRiftWarble = true;
	public boolean rearMobThreatPulse = true;
	public boolean fallVelocityRush = true;
	public boolean thunderShockwave = true;
	public boolean glacialIceCreak = true;
	public boolean windowFocusDucking = true;
	public boolean campfireSleepPad = true;

	public String activePreset = "cinematic";

	public static AmbientConfig load() {
		if (Files.exists(CONFIG_PATH)) {
			try (Reader reader = Files.newBufferedReader(CONFIG_PATH)) {
				AmbientConfig parsed = GSON.fromJson(reader, AmbientConfig.class);
				if (parsed != null) {
					parsed.clamp();
					return parsed;
				}
			} catch (Exception ex) {
				LOG.warn("Failed reading config {}, falling back to defaults", CONFIG_PATH, ex);
			}
		}
		AmbientConfig defaults = new AmbientConfig();
		defaults.save();
		return defaults;
	}

	public void save() {
		clamp();
		try {
			Files.createDirectories(CONFIG_PATH.getParent());
			try (Writer writer = Files.newBufferedWriter(CONFIG_PATH)) {
				GSON.toJson(this, writer);
			}
		} catch (IOException ex) {
			LOG.warn("Could not write config {}", CONFIG_PATH, ex);
		}
	}

	public void clamp() {
		masterVolume = clamp01To2(masterVolume);
		windGain = clamp01To2(windGain);
		caveReverbWet = Math.max(0.0f, Math.min(1.5f, caveReverbWet));
		underwaterMuffle = Math.max(0.0f, Math.min(1.0f, underwaterMuffle));
		footstepGain = clamp01To2(footstepGain);
		biomeGain = clamp01To2(biomeGain);
		utilityGain = clamp01To2(utilityGain);
	}

	private static float clamp01To2(float v) {
		return Math.max(0.0f, Math.min(2.0f, v));
	}

	public boolean applyPreset(String name) {
		String key = name.toLowerCase();
		switch (key) {
			case "cinematic" -> {
				enabled = true;
				masterVolume = 0.9f;
				windGain = 1.0f;
				caveReverbWet = 0.85f;
				underwaterMuffle = 0.88f;
				footstepGain = 0.65f;
				biomeGain = 0.78f;
				utilityGain = 0.80f;
				setAllFeatures(true);
			}
			case "subtle" -> {
				enabled = true;
				masterVolume = 0.55f;
				windGain = 0.65f;
				caveReverbWet = 0.50f;
				underwaterMuffle = 0.70f;
				footstepGain = 0.40f;
				biomeGain = 0.50f;
				utilityGain = 0.45f;
				setAllFeatures(true);
				blastTinnitus = false;
				rearMobThreatPulse = false;
				oreCavityResonance = false;
			}
			case "cave_explorer" -> {
				enabled = true;
				masterVolume = 0.95f;
				windGain = 0.60f;
				caveReverbWet = 1.15f;
				underwaterMuffle = 0.85f;
				footstepGain = 0.80f;
				biomeGain = 0.55f;
				utilityGain = 1.05f;
				setAllFeatures(true);
				showHud = true;
			}
			case "cozy_rain" -> {
				enabled = true;
				masterVolume = 0.80f;
				windGain = 0.55f;
				caveReverbWet = 0.45f;
				underwaterMuffle = 0.75f;
				footstepGain = 0.50f;
				biomeGain = 0.90f;
				utilityGain = 0.60f;
				setAllFeatures(false);
				windAltitude = true;
				caveReverb = true;
				underwaterAudio = true;
				materialFootsteps = true;
				indoorRoofRain = true;
				dayNightWildlife = true;
				biomeSoundscapes = true;
				campfireSleepPad = true;
				thermalLavaCrackle = true;
				windowFocusDucking = true;
			}
			case "chaotic" -> {
				enabled = true;
				masterVolume = 1.25f;
				windGain = 1.35f;
				caveReverbWet = 1.30f;
				underwaterMuffle = 0.95f;
				footstepGain = 0.95f;
				biomeGain = 1.10f;
				utilityGain = 1.20f;
				setAllFeatures(true);
				showHud = true;
			}
			case "off" -> enabled = false;
			default -> {
				return false;
			}
		}
		activePreset = key;
		save();
		return true;
	}

	private void setAllFeatures(boolean state) {
		windAltitude = state;
		directionalWindShear = state;
		caveReverb = state;
		underwaterAudio = state;
		materialFootsteps = state;
		wallOcclusion = state;
		echolocationPing = state;
		oreCavityResonance = state;
		dopplerShift = state;
		armorHelmetResonance = state;
		blastTinnitus = state;
		lowHealthHeartbeat = state;
		thermalLavaCrackle = state;
		biomeSoundscapes = state;
		dayNightWildlife = state;
		indoorRoofRain = state;
		elytraMachWhistle = state;
		abyssalVoidHum = state;
		redstoneConduitHum = state;
		portalRiftWarble = state;
		rearMobThreatPulse = state;
		fallVelocityRush = state;
		thunderShockwave = state;
		glacialIceCreak = state;
		windowFocusDucking = state;
		campfireSleepPad = state;
	}

	public Map<String, Boolean> featureMap() {
		Map<String, Boolean> out = new LinkedHashMap<>();
		out.put("wind", windAltitude);
		out.put("wind_shear", directionalWindShear);
		out.put("cave_reverb", caveReverb);
		out.put("underwater", underwaterAudio);
		out.put("footsteps", materialFootsteps);
		out.put("occlusion", wallOcclusion);
		out.put("echolocation", echolocationPing);
		out.put("ore_resonance", oreCavityResonance);
		out.put("doppler", dopplerShift);
		out.put("armor_resonance", armorHelmetResonance);
		out.put("tinnitus", blastTinnitus);
		out.put("heartbeat", lowHealthHeartbeat);
		out.put("thermal", thermalLavaCrackle);
		out.put("biomes", biomeSoundscapes);
		out.put("wildlife", dayNightWildlife);
		out.put("roof_rain", indoorRoofRain);
		out.put("elytra_mach", elytraMachWhistle);
		out.put("void_hum", abyssalVoidHum);
		out.put("redstone_hum", redstoneConduitHum);
		out.put("portal_warble", portalRiftWarble);
		out.put("threat_pulse", rearMobThreatPulse);
		out.put("fall_rush", fallVelocityRush);
		out.put("thunder_tail", thunderShockwave);
		out.put("ice_creak", glacialIceCreak);
		out.put("focus_duck", windowFocusDucking);
		out.put("campfire_pad", campfireSleepPad);
		return out;
	}

	public Boolean toggleFeature(String name) {
		String key = name.toLowerCase();
		Boolean next = switch (key) {
			case "wind" -> windAltitude = !windAltitude;
			case "wind_shear" -> directionalWindShear = !directionalWindShear;
			case "cave_reverb" -> caveReverb = !caveReverb;
			case "underwater" -> underwaterAudio = !underwaterAudio;
			case "footsteps" -> materialFootsteps = !materialFootsteps;
			case "occlusion" -> wallOcclusion = !wallOcclusion;
			case "echolocation" -> echolocationPing = !echolocationPing;
			case "ore_resonance" -> oreCavityResonance = !oreCavityResonance;
			case "doppler" -> dopplerShift = !dopplerShift;
			case "armor_resonance" -> armorHelmetResonance = !armorHelmetResonance;
			case "tinnitus" -> blastTinnitus = !blastTinnitus;
			case "heartbeat" -> lowHealthHeartbeat = !lowHealthHeartbeat;
			case "thermal" -> thermalLavaCrackle = !thermalLavaCrackle;
			case "biomes" -> biomeSoundscapes = !biomeSoundscapes;
			case "wildlife" -> dayNightWildlife = !dayNightWildlife;
			case "roof_rain" -> indoorRoofRain = !indoorRoofRain;
			case "elytra_mach" -> elytraMachWhistle = !elytraMachWhistle;
			case "void_hum" -> abyssalVoidHum = !abyssalVoidHum;
			case "redstone_hum" -> redstoneConduitHum = !redstoneConduitHum;
			case "portal_warble" -> portalRiftWarble = !portalRiftWarble;
			case "threat_pulse" -> rearMobThreatPulse = !rearMobThreatPulse;
			case "fall_rush" -> fallVelocityRush = !fallVelocityRush;
			case "thunder_tail" -> thunderShockwave = !thunderShockwave;
			case "ice_creak" -> glacialIceCreak = !glacialIceCreak;
			case "focus_duck" -> windowFocusDucking = !windowFocusDucking;
			case "campfire_pad" -> campfireSleepPad = !campfireSleepPad;
			default -> null;
		};
		if (next != null) {
			activePreset = "custom";
			save();
		}
		return next;
	}
}
