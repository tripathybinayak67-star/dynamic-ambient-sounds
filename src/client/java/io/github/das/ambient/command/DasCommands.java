package io.github.das.ambient.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.FloatArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import io.github.das.ambient.DynamicAmbientClient;
import io.github.das.ambient.config.AmbientConfig;
import io.github.das.ambient.world.AmbientSnapshot;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource;
import net.minecraft.commands.CommandBuildContext;
import net.minecraft.network.chat.Component;

import java.util.Locale;

public final class DasCommands {
	private DasCommands() {
	}

	public static void register(CommandDispatcher<FabricClientCommandSource> dispatcher, CommandBuildContext ctx) {
		dispatcher.register(ClientCommands.literal("das")
				.then(ClientCommands.literal("status").executes(c -> {
					AmbientConfig cfg = DynamicAmbientClient.config();
					AmbientSnapshot snap = DynamicAmbientClient.scanner().snapshot();
					String msg = String.format(Locale.ROOT,
							"[DAS] preset=%s vol=%.2f efx=%s rt60=%.2fs cave=%d%% wind=%d%% surface=%s",
							cfg.activePreset, cfg.masterVolume, DynamicAmbientClient.efx().isAvailable(),
							snap.estimatedRt60, (int) (snap.caveFactor * 100),
							(int) (snap.windIntensity * 100), snap.groundMaterial.label());
					c.getSource().sendFeedback(Component.literal(msg));
					return 1;
				}))
				.then(ClientCommands.literal("preset")
						.then(ClientCommands.argument("name", StringArgumentType.word())
								.suggests((c, b) -> {
									for (String p : new String[]{"cinematic", "subtle", "cave_explorer", "cozy_rain", "chaotic", "off"}) {
										b.suggest(p);
									}
									return b.buildFuture();
								})
								.executes(c -> {
									String name = StringArgumentType.getString(c, "name");
									if (DynamicAmbientClient.config().applyPreset(name)) {
										c.getSource().sendFeedback(Component.literal("[DAS] Applied preset: " + name));
										return 1;
									}
									c.getSource().sendError(Component.literal("[DAS] Unknown preset: " + name));
									return 0;
								})))
				.then(ClientCommands.literal("toggle")
						.then(ClientCommands.argument("feature", StringArgumentType.word())
								.suggests((c, b) -> {
									for (String k : DynamicAmbientClient.config().featureMap().keySet()) {
										b.suggest(k);
									}
									return b.buildFuture();
								})
								.executes(c -> {
									String feat = StringArgumentType.getString(c, "feature");
									Boolean state = DynamicAmbientClient.config().toggleFeature(feat);
									if (state == null) {
										c.getSource().sendError(Component.literal("[DAS] Unknown feature: " + feat));
										return 0;
									}
									c.getSource().sendFeedback(Component.literal("[DAS] " + feat + " -> " + (state ? "ON" : "OFF")));
									return 1;
								})))
				.then(ClientCommands.literal("volume")
						.then(ClientCommands.argument("gain", FloatArgumentType.floatArg(0.0f, 2.0f))
								.executes(c -> {
									float g = FloatArgumentType.getFloat(c, "gain");
									DynamicAmbientClient.config().masterVolume = g;
									DynamicAmbientClient.config().save();
									c.getSource().sendFeedback(Component.literal(String.format(Locale.ROOT, "[DAS] Master volume set to %.2f", g)));
									return 1;
								})))
				.then(ClientCommands.literal("ping").executes(c -> {
					int hits = DynamicAmbientClient.fireEcholocationPing();
					c.getSource().sendFeedback(Component.literal("[DAS] Sonar ping emitted (" + hits + " echo returns)"));
					return 1;
				}))
				.then(ClientCommands.literal("hud").executes(c -> {
					AmbientConfig cfg = DynamicAmbientClient.config();
					cfg.showHud = !cfg.showHud;
					cfg.save();
					c.getSource().sendFeedback(Component.literal("[DAS] Acoustic HUD " + (cfg.showHud ? "shown" : "hidden")));
					return 1;
				}))
				.then(ClientCommands.literal("reload").executes(c -> {
					DynamicAmbientClient.reloadConfig();
					c.getSource().sendFeedback(Component.literal("[DAS] Reloaded dynamic_ambient_sounds.json"));
					return 1;
				}))
		);
	}
}
