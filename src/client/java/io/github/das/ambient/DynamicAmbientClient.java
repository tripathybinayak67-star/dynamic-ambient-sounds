package io.github.das.ambient;

import com.mojang.blaze3d.platform.InputConstants;
import io.github.das.ambient.audio.OpenAlEfx;
import io.github.das.ambient.audio.ProceduralAudioEngine;
import io.github.das.ambient.command.DasCommands;
import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.hud.AcousticHud;
import io.github.das.ambient.world.EnvironmentScanner;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.keymapping.v1.KeyMappingHelper;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.KeyMapping;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

import java.util.List;

public final class DynamicAmbientClient implements ClientModInitializer {
	public static final String MOD_ID = "dynamic_ambient_sounds";

	private static AmbientConfig config = new AmbientConfig();
	private static final OpenAlEfx EFX = new OpenAlEfx();
	private static final ProceduralAudioEngine AUDIO = new ProceduralAudioEngine();
	private static final EnvironmentScanner SCANNER = new EnvironmentScanner();

	private static KeyMapping keyPing;
	private static KeyMapping keyHud;
	private static KeyMapping keyMute;

	@Override
	public void onInitializeClient() {
		config = AmbientConfig.load();

		keyPing = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.dynamic_ambient_sounds.echolocation",
				InputConstants.KEY_V,
				KeyMapping.Category.MISC
		));
		keyHud = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.dynamic_ambient_sounds.toggle_hud",
				InputConstants.KEY_B,
				KeyMapping.Category.MISC
		));
		keyMute = KeyMappingHelper.registerKeyMapping(new KeyMapping(
				"key.dynamic_ambient_sounds.quick_mute",
				InputConstants.KEY_N,
				KeyMapping.Category.MISC
		));

		HudElementRegistry.addLast(Identifier.fromNamespaceAndPath(MOD_ID, "acoustic_hud"), new AcousticHud());
		ClientCommandRegistrationCallback.EVENT.register(DasCommands::register);

		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			while (keyPing.consumeClick()) {
				fireEcholocationPing();
			}
			while (keyHud.consumeClick()) {
				config.showHud = !config.showHud;
				config.save();
			}
			while (keyMute.consumeClick()) {
				AUDIO.toggleMute();
				if (mc.player != null) {
					mc.player.sendOverlayMessage(
							Component.literal(AUDIO.isMuted() ? "[DAS] Ambient audio muted" : "[DAS] Ambient audio unmuted")
					);
				}
			}

			SCANNER.tick(mc, config, AUDIO);
			EFX.updateRoom(SCANNER.snapshot(), config);
			AUDIO.tick(SCANNER.snapshot(), config);
		});
	}

	public static int fireEcholocationPing() {
		List<ProceduralAudioEngine.EchoHit> hits = SCANNER.runEcholocationSweep();
		AUDIO.triggerSonarPing(hits, config);
		return hits.size();
	}

	public static void onAudioContextReady(long deviceHandle) {
		EFX.init(deviceHandle);
		AUDIO.init();
	}

	public static void onAudioContextShutdown() {
		AUDIO.cleanup();
		EFX.cleanup();
	}

	public static void reloadConfig() {
		config = AmbientConfig.load();
	}

	public static AmbientConfig config() {
		return config;
	}

	public static OpenAlEfx efx() {
		return EFX;
	}

	public static ProceduralAudioEngine audio() {
		return AUDIO;
	}

	public static EnvironmentScanner scanner() {
		return SCANNER;
	}
}
