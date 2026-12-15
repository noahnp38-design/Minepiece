package minepiece.noah.client;

import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.file.Files;
import java.nio.file.Path;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.mojang.brigadier.arguments.BoolArgumentType;
import minepiece.noah.MinePiece;
import net.fabricmc.fabric.api.client.command.v2.ClientCommands;
import net.fabricmc.fabric.api.client.command.v2.ClientCommandRegistrationCallback;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.network.chat.Component;

/**
 * Confort visuel, propre à chaque joueur (config/minepiece-confort.json, ou en jeu : /confort). Couper une option ne
 * change rien au déroulement des attaques ultimes : seule la façon de les voir change.
 * <ul>
 *   <li>cinematiques : caméra cinématique des attaques ultimes (sinon la caméra reste celle du joueur) ;</li>
 *   <li>flashs : éclats d'écran intenses (blanc, rouge), assombrissement ; sinon très atténués ;</li>
 *   <li>secousses : tremblements de caméra ;</li>
 *   <li>imageImpact : image d'impact stylisée (silhouette noire sur fond lumineux pendant une ou deux images) ;</li>
 *   <li>fov : changements du champ de vision (course, zooms d'activation).</li>
 * </ul>
 */
public final class ComfortConfig {
	public boolean cinematics = true;
	public boolean flashes = true;
	public boolean cameraShake = true;
	public boolean impactFrames = true;
	/** Changements du champ de vision (course du Gear 5, zooms d'activation). */
	public boolean fovEffects = true;

	private static ComfortConfig instance = new ComfortConfig();

	public static ComfortConfig get() {
		return instance;
	}

	/** Facteur des flashs intenses (1 = plein, sinon très atténué). */
	public static float flashScale() {
		return instance.flashes ? 1.0F : 0.18F;
	}

	private static Path path() {
		return FabricLoader.getInstance().getConfigDir().resolve("minepiece-confort.json");
	}

	public static void init() {
		load();
		ClientCommandRegistrationCallback.EVENT.register((dispatcher, registry) -> dispatcher.register(
				ClientCommands.literal("confort")
						.executes(ctx -> {
							ctx.getSource().sendFeedback(summary());
							return 1;
						})
						.then(option("cinematiques", (c, v) -> c.cinematics = v))
						.then(option("flashs", (c, v) -> c.flashes = v))
						.then(option("secousses", (c, v) -> c.cameraShake = v))
						.then(option("image_impact", (c, v) -> c.impactFrames = v))
						.then(option("fov", (c, v) -> c.fovEffects = v))));
	}

	private interface Setter {
		void set(ComfortConfig c, boolean value);
	}

	private static com.mojang.brigadier.builder.LiteralArgumentBuilder<net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource> option(
			String name, Setter setter) {
		return ClientCommands.literal(name).then(ClientCommands.argument("actif", BoolArgumentType.bool()).executes(ctx -> {
			setter.set(instance, BoolArgumentType.getBool(ctx, "actif"));
			save();
			ctx.getSource().sendFeedback(summary());
			return 1;
		}));
	}

	private static Component summary() {
		return Component.translatable("message.minepiece.comfort", onOff(instance.cinematics), onOff(instance.flashes),
				onOff(instance.cameraShake), onOff(instance.impactFrames), onOff(instance.fovEffects));
	}

	private static Component onOff(boolean v) {
		return Component.translatable(v ? "options.on" : "options.off");
	}

	public static void load() {
		Path path = path();
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		instance = new ComfortConfig();
		try {
			if (Files.exists(path)) {
				try (Reader reader = Files.newBufferedReader(path)) {
					ComfortConfig loaded = gson.fromJson(reader, ComfortConfig.class);
					if (loaded != null) {
						instance = loaded;
					}
				}
			}
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Config de confort illisible, valeurs par défaut utilisées.", e);
			instance = new ComfortConfig();
		}
		save();
	}

	public static void save() {
		Gson gson = new GsonBuilder().setPrettyPrinting().create();
		try (Writer writer = Files.newBufferedWriter(path())) {
			gson.toJson(instance, writer);
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.warn("Impossible d'écrire la config de confort.", e);
		}
	}
}
