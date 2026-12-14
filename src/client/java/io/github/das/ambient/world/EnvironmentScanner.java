package io.github.das.ambient.world;

import io.github.das.ambient.audio.ProceduralAudioEngine;
import io.github.das.ambient.config.AmbientConfig;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

import java.util.ArrayList;
import java.util.List;

/**
 * Samples local world geometry, materials, weather, and nearby blocks on a staggered
 * schedule so acoustic updates stay lightweight even on low-end CPUs.
 */
public final class EnvironmentScanner {
	private static final double[][] ROOM_RAYS = {
			{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1},
			{0.707, 0.707, 0}, {-0.707, 0.707, 0}, {0, 0.707, 0.707}, {0, 0.707, -0.707},
			{0.707, 0, 0.707}, {-0.707, 0, 0.707}, {0.707, 0, -0.707}, {-0.707, 0, -0.707},
			{0.577, 0.577, 0.577}, {-0.577, 0.577, -0.577}, {-0.577, 0.577, 0.577}, {0.577, 0.577, -0.577}
	};

	private final AmbientSnapshot snap = new AmbientSnapshot();
	private int scanTick;
	private double lastX, lastY, lastZ;
	private boolean hasLastPos;
	private double stepAccum;
	private float lastHealth = 20.0f;
	private boolean wasOnGround = true;
	private double peakFallSpeed;
	private int thunderCooldown;

	public AmbientSnapshot snapshot() {
		return snap;
	}

	public void tick(Minecraft mc, AmbientConfig cfg, ProceduralAudioEngine audio) {
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null) {
			snap.inWorld = false;
			hasLastPos = false;
			return;
		}
		scanTick++;
		snap.inWorld = true;
		snap.windowFocused = mc.isWindowActive();
		snap.underwater = player.isUnderWater();
		snap.sleeping = player.isSleeping();
		snap.elytraFlying = player.isFallFlying();
		snap.playerY = player.getY();

		double px = player.getX();
		double py = player.getY();
		double pz = player.getZ();
		if (hasLastPos) {
			double dx = px - lastX;
			double dy = py - lastY;
			double dz = pz - lastZ;
			snap.horizontalSpeed = Math.hypot(dx, dz);
			snap.verticalSpeed = dy;
		} else {
			snap.horizontalSpeed = 0.0;
			snap.verticalSpeed = 0.0;
			hasLastPos = true;
		}
		lastX = px;
		lastY = py;
		lastZ = pz;

		// Health & sudden impact tinnitus tracking
		float maxHp = Math.max(1.0f, player.getMaxHealth());
		float hp = player.getHealth();
		snap.healthFraction = Math.max(0.0f, Math.min(1.0f, hp / maxHp));
		if (hp < lastHealth - 7.5f && cfg.blastTinnitus) {
			snap.tinnitusLevel = Math.min(1.0f, snap.tinnitusLevel + 0.85f);
		}
		lastHealth = hp;
		snap.tinnitusLevel = Math.max(0.0f, snap.tinnitusLevel - 0.014f);

		// Footstep & landing detection
		boolean onGround = player.onGround();
		BlockPos belowPos = BlockPos.containing(px, py - 0.2, pz);
		snap.groundMaterial = SurfaceMaterial.classify(level.getBlockState(belowPos));
		if (onGround && !snap.underwater) {
			if (!wasOnGround && peakFallSpeed < -0.58) {
				audio.playLandingThud((float) Math.min(1.5, (-peakFallSpeed - 0.58) * 1.4), cfg);
			}
			peakFallSpeed = 0.0;
			stepAccum += snap.horizontalSpeed;
			double stride = player.isSprinting() ? 2.15 : 1.75;
			if (stepAccum >= stride) {
				stepAccum = 0.0;
				audio.playFootstep(snap.groundMaterial, player.isSprinting(), snap.armorMetalFactor > 0.4f, cfg);
			}
		} else {
			if (snap.verticalSpeed < peakFallSpeed) {
				peakFallSpeed = snap.verticalSpeed;
			}
		}
		wasOnGround = onGround;

		// Weather & thunder shockwave
		snap.raining = level.isRaining();
		snap.thundering = level.isThundering();
		float thunderLvl = level.getThunderLevel(1.0f);
		if (snap.thundering && thunderLvl > 0.35f && thunderCooldown <= 0 && (scanTick % 17 == 0)) {
			audio.playThunderTail(0.45f, thunderLvl, cfg);
			thunderCooldown = 140;
		}
		if (thunderCooldown > 0) thunderCooldown--;

		snap.dayTimeFraction = (level.getGameTime() % 24000L) / 24000.0f;

		// Staggered heavier world scans
		if ((scanTick & 3) == 0) {
			scanRoomGeometry(level, player);
			scanWindAndWeather(level, player);
			scanArmor(player);
		}
		if ((scanTick & 7) == 2) {
			scanNearbyUtilities(level, player);
			scanBiome(level, player);
		}
		if ((scanTick & 7) == 5 && cfg.rearMobThreatPulse) {
			scanRearThreat(level, player);
		}
	}

	private void scanRoomGeometry(ClientLevel level, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		int hits = 0;
		float distSum = 0.0f;
		float absorbSum = 0.0f;
		int maxSteps = 18;

		for (double[] dir : ROOM_RAYS) {
			boolean hit = false;
			for (int step = 1; step <= maxSteps; step++) {
				BlockPos pos = BlockPos.containing(
						eye.x + dir[0] * step,
						eye.y + dir[1] * step,
						eye.z + dir[2] * step
				);
				BlockState st = level.getBlockState(pos);
				if (st.isSolid()) {
					hits++;
					distSum += step;
					absorbSum += SurfaceMaterial.classify(st).absorption();
					hit = true;
					break;
				}
			}
			if (!hit) {
				distSum += maxSteps;
			}
		}

		snap.enclosure = hits / (float) ROOM_RAYS.length;
		snap.meanRoomDistance = distSum / ROOM_RAYS.length;
		snap.roomAbsorption = hits > 0 ? (absorbSum / hits) : 0.35f;

		// Approximate Sabine RT60 from mean free path and average absorption
		float effectiveAlpha = Math.max(0.08f, snap.roomAbsorption);
		float rawRt60 = (0.161f * snap.meanRoomDistance * 0.45f) / effectiveAlpha;
		snap.estimatedRt60 = Math.max(0.25f, Math.min(4.6f, rawRt60 * snap.enclosure));

		// Check roof directly above for sky exposure & indoor rain
		boolean roofFound = false;
		SurfaceMaterial roofMat = SurfaceMaterial.STONE;
		BlockPos start = BlockPos.containing(eye.x, eye.y + 1.0, eye.z);
		for (int dy = 0; dy < 28; dy++) {
			BlockState st = level.getBlockState(start.above(dy));
			if (st.isSolid() || BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath().contains("glass")) {
				roofFound = true;
				roofMat = SurfaceMaterial.classify(st);
				break;
			}
		}
		snap.sheltered = roofFound;
		snap.roofMaterial = roofMat;
		snap.skyExposure = roofFound ? Math.max(0.0f, 1.0f - snap.enclosure * 1.15f) : 1.0f;

		float undergroundBoost = snap.playerY < 54.0 ? (float) Math.min(1.0, (54.0 - snap.playerY) / 36.0) : 0.0f;
		snap.caveFactor = Math.min(1.0f, snap.enclosure * (0.55f + 0.45f * undergroundBoost) * (1.0f - snap.roomAbsorption * 0.45f));
	}

	private void scanWindAndWeather(ClientLevel level, LocalPlayer player) {
		float alt = (float) Math.max(0.0, Math.min(1.0, (snap.playerY - 78.0) / 110.0));
		snap.altitudeFactor = alt;
		float weatherBoost = snap.thundering ? 0.55f : (snap.raining ? 0.25f : 0.0f);
		float moveBoost = (float) Math.min(0.45, snap.horizontalSpeed * 0.55);
		snap.windIntensity = Math.min(1.0f, (alt * 0.85f + weatherBoost + moveBoost) * (0.20f + 0.80f * snap.skyExposure));

		// Slowly drifting world wind azimuth so stereo wind shear feels organic
		double worldWindRad = (level.getGameTime() * 0.00025) % (Math.PI * 2.0);
		double playerYawRad = Math.toRadians(player.getYRot());
		double relAngle = worldWindRad - playerYawRad;
		snap.windStereoPan = (float) Math.sin(relAngle);
		snap.windBearingDeg = (float) ((Math.toDegrees(worldWindRad) % 360.0 + 360.0) % 360.0);

		// Abyssal hum near bedrock or in the End void
		String dimPath = level.dimension().identifier().getPath();
		if (dimPath.contains("end")) {
			snap.abyssalIntensity = snap.playerY < 45.0 ? 0.85f : 0.35f;
		} else if (snap.playerY < -44.0) {
			snap.abyssalIntensity = (float) Math.min(1.0, (-44.0 - snap.playerY) / 20.0);
		} else {
			snap.abyssalIntensity = 0.0f;
		}
	}

	private void scanArmor(LocalPlayer player) {
		float score = 0.0f;
		EquipmentSlot[] slots = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
		for (EquipmentSlot slot : slots) {
			ItemStack stack = player.getItemBySlot(slot);
			if (stack.isEmpty()) continue;
			String path = BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath();
			if (path.contains("iron") || path.contains("gold") || path.contains("netherite") || path.contains("chainmail")) {
				score += (slot == EquipmentSlot.HEAD) ? 0.45f : 0.20f;
			}
		}
		snap.armorMetalFactor = Math.min(1.0f, score);
	}

	private void scanNearbyUtilities(ClientLevel level, LocalPlayer player) {
		BlockPos origin = player.blockPosition();
		int lavaCount = 0;
		int redstoneCount = 0;
		int portalCount = 0;
		int oreCount = 0;
		int iceCount = 0;
		int campfireCount = 0;

		int r = 6;
		BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
		for (int dx = -r; dx <= r; dx += 2) {
			for (int dy = -3; dy <= 3; dy += 2) {
				for (int dz = -r; dz <= r; dz += 2) {
					cursor.set(origin.getX() + dx, origin.getY() + dy, origin.getZ() + dz);
					BlockState st = level.getBlockState(cursor);
					if (st.isAir()) continue;
					String p = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
					if (p.contains("lava") || p.contains("magma") || p.contains("fire")) {
						lavaCount++;
					}
					if (p.contains("campfire")) {
						campfireCount++;
						lavaCount++;
					}
					if (p.contains("redstone") || p.contains("repeater") || p.contains("comparator") || p.contains("conduit") || p.contains("beacon")) {
						redstoneCount++;
					}
					if (p.contains("portal")) {
						portalCount++;
					}
					if (p.contains("diamond_ore") || p.contains("ancient_debris") || p.contains("emerald_ore") || p.contains("amethyst")) {
						oreCount++;
					}
					if (p.contains("ice") || p.contains("powder_snow")) {
						iceCount++;
					}
				}
			}
		}

		snap.thermalIntensity = Math.min(1.0f, lavaCount / 7.0f);
		snap.redstoneIntensity = Math.min(1.0f, redstoneCount / 6.0f);
		snap.portalIntensity = Math.min(1.0f, portalCount / 3.0f);
		snap.oreResonanceIntensity = Math.min(1.0f, oreCount / 3.0f);
		snap.frostIntensity = Math.min(1.0f, iceCount / 8.0f);

		float cozy = snap.sleeping ? 0.95f : (campfireCount > 0 && snap.horizontalSpeed < 0.03 ? Math.min(0.85f, campfireCount * 0.45f) : 0.0f);
		snap.campfireCozyIntensity = cozy;
	}

	private void scanBiome(ClientLevel level, LocalPlayer player) {
		Holder<Biome> holder = level.getBiome(player.blockPosition());
		String path = holder.unwrapKey().map(k -> k.identifier().getPath()).orElse("plains");
		snap.biomeLabel = path;

		if (path.contains("deep_dark")) {
			snap.biomeKind = AmbientSnapshot.BIOME_DEEP_DARK;
		} else if (path.contains("nether") || path.contains("crimson") || path.contains("warped") || path.contains("basalt") || path.contains("soul_sand")) {
			snap.biomeKind = AmbientSnapshot.BIOME_NETHER;
			snap.thermalIntensity = Math.max(snap.thermalIntensity, 0.35f);
		} else if (path.contains("end")) {
			snap.biomeKind = AmbientSnapshot.BIOME_END;
		} else if (path.contains("snow") || path.contains("frozen") || path.contains("ice") || path.contains("grove") || path.contains("peaks")) {
			snap.biomeKind = AmbientSnapshot.BIOME_SNOWY;
			snap.frostIntensity = Math.max(snap.frostIntensity, 0.45f);
		} else if (path.contains("desert") || path.contains("badlands")) {
			snap.biomeKind = AmbientSnapshot.BIOME_DESERT;
		} else if (path.contains("ocean") || path.contains("beach") || path.contains("river")) {
			snap.biomeKind = AmbientSnapshot.BIOME_OCEAN;
		} else if (path.contains("swamp") || path.contains("mangrove")) {
			snap.biomeKind = AmbientSnapshot.BIOME_SWAMP;
		} else if (path.contains("forest") || path.contains("taiga") || path.contains("jungle") || path.contains("birch") || path.contains("cherry")) {
			snap.biomeKind = AmbientSnapshot.BIOME_FOREST;
		} else {
			snap.biomeKind = AmbientSnapshot.BIOME_TEMPERATE;
		}
	}

	private void scanRearThreat(ClientLevel level, LocalPlayer player) {
		Vec3 eye = player.getEyePosition();
		Vec3 look = player.getLookAngle().normalize();
		AABB box = player.getBoundingBox().inflate(10.0);
		float maxThreat = 0.0f;
		float threatPan = 0.0f;

		for (var ent : level.getEntities(player, box, e -> e instanceof Enemy && e.isAlive())) {
			Vec3 toMob = ent.position().subtract(eye);
			double dist = toMob.length();
			if (dist < 0.5 || dist > 10.0) continue;
			Vec3 dir = toMob.scale(1.0 / dist);
			double dot = dir.dot(look);
			if (dot < -0.15) { // Behind player FOV
				float t = (float) ((1.0 - dist / 10.0) * Math.min(1.0, -dot + 0.2));
				if (t > maxThreat) {
					maxThreat = t;
					// Cross product Y gives left/right stereo side
					double crossY = look.x * dir.z - look.z * dir.x;
					threatPan = (float) Math.max(-1.0, Math.min(1.0, crossY));
				}
			}
		}
		snap.rearThreatIntensity = maxThreat;
		snap.rearThreatPan = threatPan;
	}

	/**
	 * Estimates occlusion between an arbitrary 3D sound position and the listener's eyes.
	 */
	public float computeOcclusion(Vec3 soundPos) {
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null || soundPos == null) return 0.0f;

		Vec3 eye = player.getEyePosition();
		Vec3 delta = soundPos.subtract(eye);
		double dist = delta.length();
		if (dist < 1.5 || dist > 48.0) return 0.0f;

		int samples = Math.min(14, Math.max(3, (int) (dist * 0.75)));
		float blocked = 0.0f;
		for (int i = 1; i < samples; i++) {
			double t = (double) i / samples;
			BlockPos bp = BlockPos.containing(
					eye.x + delta.x * t,
					eye.y + delta.y * t,
					eye.z + delta.z * t
			);
			BlockState st = level.getBlockState(bp);
			if (st.isSolid()) {
				SurfaceMaterial mat = SurfaceMaterial.classify(st);
				blocked += (mat == SurfaceMaterial.WOOL) ? 0.42f : 0.24f;
				if (blocked >= 1.0f) {
					blocked = 1.0f;
					break;
				}
			}
		}
		snap.lastOcclusion = blocked;
		return blocked;
	}

	/**
	 * Sweeps 18 directions to build spatialized echo return hits for the echolocation ping.
	 */
	public List<ProceduralAudioEngine.EchoHit> runEcholocationSweep() {
		List<ProceduralAudioEngine.EchoHit> results = new ArrayList<>();
		Minecraft mc = Minecraft.getInstance();
		ClientLevel level = mc.level;
		LocalPlayer player = mc.player;
		if (level == null || player == null) return results;

		Vec3 eye = player.getEyePosition();
		double yawRad = Math.toRadians(player.getYRot());
		double cosY = Math.cos(yawRad);
		double sinY = Math.sin(yawRad);

		for (double[] dir : ROOM_RAYS) {
			int hitDist = -1;
			int matCode = 0;
			for (int step = 2; step <= 28; step++) {
				BlockPos bp = BlockPos.containing(
						eye.x + dir[0] * step,
						eye.y + dir[1] * step,
						eye.z + dir[2] * step
				);
				BlockState st = level.getBlockState(bp);
				if (st.liquid()) {
					hitDist = step;
					matCode = 3;
					break;
				}
				if (st.isSolid()) {
					hitDist = step;
					String p = BuiltInRegistries.BLOCK.getKey(st.getBlock()).getPath();
					if (p.contains("_ore") || p.contains("debris") || p.contains("amethyst") || p.contains("diamond") || p.contains("gold")) {
						matCode = 2;
					} else if (step >= 16) {
						matCode = 1; // Far cavern wall -> hollow ring
					} else {
						matCode = 0;
					}
					break;
				}
			}
			if (hitDist > 0 && (matCode >= 1 || results.size() < 6)) {
				// Transform world ray into listener-relative coordinates for stereo placement
				float relX = (float) (-dir[0] * cosY - dir[2] * sinY);
				float relZ = (float) (dir[0] * sinY - dir[2] * cosY);
				results.add(new ProceduralAudioEngine.EchoHit(hitDist, matCode, relX, (float) dir[1] * 0.5f, relZ));
			}
		}
		return results;
	}
}
