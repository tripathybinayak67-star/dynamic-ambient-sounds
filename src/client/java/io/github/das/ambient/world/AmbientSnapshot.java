package io.github.das.ambient.world;

public final class AmbientSnapshot {
	public boolean inWorld;
	public boolean underwater;
	public boolean sheltered;
	public boolean raining;
	public boolean thundering;
	public boolean sleeping;
	public boolean elytraFlying;
	public boolean windowFocused = true;

	public double playerY = 64.0;
	public double horizontalSpeed;
	public double verticalSpeed;
	public float altitudeFactor;
	public float skyExposure = 1.0f;
	public float windIntensity;
	public float windStereoPan;
	public float windBearingDeg;

	public float enclosure;
	public float meanRoomDistance = 12.0f;
	public float roomAbsorption = 0.25f;
	public float estimatedRt60 = 0.25f;
	public float caveFactor;

	public float lastOcclusion;
	public float tinnitusLevel;
	public float healthFraction = 1.0f;
	public float armorMetalFactor;
	public float thermalIntensity;
	public float abyssalIntensity;
	public float redstoneIntensity;
	public float portalIntensity;
	public float oreResonanceIntensity;
	public float frostIntensity;
	public float campfireCozyIntensity;
	public float rearThreatIntensity;
	public float rearThreatPan;

	public int biomeKind;
	public float dayTimeFraction;
	public SurfaceMaterial groundMaterial = SurfaceMaterial.STONE;
	public SurfaceMaterial roofMaterial = SurfaceMaterial.STONE;

	public float liveEnergyMeter;
	public int activeVoiceCount;
	public String biomeLabel = "temperate";

	public static final int BIOME_TEMPERATE = 0;
	public static final int BIOME_FOREST = 1;
	public static final int BIOME_DESERT = 2;
	public static final int BIOME_SNOWY = 3;
	public static final int BIOME_SWAMP = 4;
	public static final int BIOME_OCEAN = 5;
	public static final int BIOME_DEEP_DARK = 6;
	public static final int BIOME_NETHER = 7;
	public static final int BIOME_END = 8;
}
