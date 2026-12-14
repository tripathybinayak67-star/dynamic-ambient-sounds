package io.github.das.ambient.hud;

import io.github.das.ambient.DynamicAmbientClient;
import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.world.AmbientSnapshot;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

import java.util.Locale;

public final class AcousticHud implements HudElement {
	@Override
	public void extractRenderState(GuiGraphicsExtractor gfx) {
		AmbientConfig cfg = DynamicAmbientClient.config();
		AmbientSnapshot snap = DynamicAmbientClient.scanner().snapshot();
		if (!cfg.enabled || !cfg.showHud || !snap.inWorld) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int x = 8;
		int y = 8;
		int w = 178;
		int h = 88;

		gfx.fill(x, y, x + w, y + h, 0x99101622);
		gfx.outline(x, y, w, h, 0xAA38BDF8);

		String header = DynamicAmbientClient.audio().isMuted() ? "DAS [MUTED]" : "DAS Acoustics";
		gfx.text(font, header, x + 6, y + 6, 0xFF7DD3FC, true);

		String line1 = String.format(Locale.ROOT, "RT60 %.2fs | Cave %d%% | Occ %d%%",
				snap.estimatedRt60, (int) (snap.caveFactor * 100), (int) (snap.lastOcclusion * 100));
		String line2 = String.format(Locale.ROOT, "Wind %d%% (%03d deg) | %s",
				(int) (snap.windIntensity * 100), (int) snap.windBearingDeg, snap.underwater ? "UNDERWATER" : snap.groundMaterial.label());
		String line3 = String.format(Locale.ROOT, "Biome: %s | Voices: %d",
				trim(snap.biomeLabel, 14), snap.activeVoiceCount);

		gfx.text(font, line1, x + 6, y + 20, 0xFFE2E8F0, false);
		gfx.text(font, line2, x + 6, y + 32, 0xFFCBD5E1, false);
		gfx.text(font, line3, x + 6, y + 44, 0xFF94A3B8, false);

		String flags = buildActiveTags(snap);
		gfx.text(font, flags, x + 6, y + 58, 0xFFA5B4FC, false);

		int barX = x + 6;
		int barY = y + 73;
		int barW = w - 12;
		gfx.fill(barX, barY, barX + barW, barY + 7, 0xAA1E293B);
		int filled = Math.max(0, Math.min(barW, (int) (barW * snap.liveEnergyMeter)));
		int barColor = snap.rearThreatIntensity > 0.25f ? 0xFFFB7185 : 0xFF38BDF8;
		if (filled > 0) {
			gfx.fill(barX, barY, barX + filled, barY + 7, barColor);
		}
	}

	private static String buildActiveTags(AmbientSnapshot s) {
		StringBuilder sb = new StringBuilder();
		if (s.thermalIntensity > 0.15f) sb.append("THERM ");
		if (s.redstoneIntensity > 0.15f) sb.append("ELEC ");
		if (s.portalIntensity > 0.15f) sb.append("RIFT ");
		if (s.oreResonanceIntensity > 0.2f) sb.append("ORE ");
		if (s.frostIntensity > 0.3f) sb.append("FROST ");
		if (s.campfireCozyIntensity > 0.15f) sb.append("COZY ");
		if (s.rearThreatIntensity > 0.2f) sb.append("THREAT ");
		if (s.tinnitusLevel > 0.1f) sb.append("RING ");
		return sb.isEmpty() ? "Preset: " + DynamicAmbientClient.config().activePreset : sb.toString().trim();
	}

	private static String trim(String text, int max) {
		return text.length() <= max ? text : text.substring(0, max - 1) + "~";
	}
}
