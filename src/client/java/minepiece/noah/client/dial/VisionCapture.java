package minepiece.noah.client.dial;

import com.mojang.blaze3d.platform.NativeImage;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

/**
 * Vision Dial : la prise de vue est faite ICI, sur l'ordinateur du joueur, et reste en local
 * (dossier .minecraft/minepiece/vision/&lt;id&gt;.png, 256 px de large). Rien n'est envoyé : le serveur ne garde que le
 * lieu, l'heure et l'auteur (DialRecords.Shot). On ne capture que le monde : l'interface (chat, inventaire, HUD) est
 * cachée pendant l'image capturée, et rien n'est pris si un écran est ouvert. Sans image (autre ordinateur, fichier
 * effacé), l'album montre les coordonnées à la place.
 */
public final class VisionCapture {
	private VisionCapture() {}

	private static String pending;
	private static int wait;
	private static boolean hidGui;
	private static final Map<String, Identifier> TEXTURES = new HashMap<>();

	public static Path dir() {
		return FabricLoader.getInstance().getGameDir().resolve("minepiece").resolve("vision");
	}

	public static Path file(String id) {
		return dir().resolve(safe(id) + ".png");
	}

	private static String safe(String id) {
		return id.replaceAll("[^a-zA-Z0-9_-]", "_");
	}

	/** Le serveur a pris la vue : on capture l'image au prochain rendu, interface cachée. */
	public static void request(String id) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.gui.screen() != null) {
			return;   // jamais d'écran privé (inventaire, chat...)
		}
		pending = id;
		wait = 2;
		hidGui = !mc.gui.hud.isHidden();
		if (hidGui) {
			mc.gui.hud.toggle();
		}
	}

	/** Une vue est en cours de capture (l'éclair du Vision lui-même n'apparaît pas sur l'image). */
	public static boolean capturing() {
		return pending != null;
	}

	static void tick(Minecraft mc) {
		if (pending == null) {
			return;
		}
		if (mc.gui.screen() != null) {
			finish(mc);
			return;
		}
		if (--wait > 0) {
			return;
		}
		String id = pending;
		Screenshot.takeScreenshot(mc.gameRenderer.mainRenderTarget(), img -> {
			try (img) {
				int w = 256, h = Math.max(1, Math.round(256.0F * img.getHeight() / img.getWidth()));
				try (NativeImage small = new NativeImage(w, h, false)) {
					img.resizeSubRectTo(0, 0, img.getWidth(), img.getHeight(), small);
					Files.createDirectories(dir());
					small.writeToFile(file(id));
				}
			} catch (Exception e) {
				MinePiece.LOGGER.warn("Vision Dial : image non enregistrée", e);
			}
		});
		finish(mc);
	}

	private static void finish(Minecraft mc) {
		if (hidGui && mc.gui.hud.isHidden()) {
			mc.gui.hud.toggle();
		}
		hidGui = false;
		pending = null;
	}

	/** Texture de la vue (chargée une fois), ou null si l'image n'existe pas sur cet ordinateur. */
	public static Identifier texture(String id) {
		if (TEXTURES.containsKey(id)) {
			return TEXTURES.get(id);
		}
		Identifier tex = null;
		File f = file(id).toFile();
		if (f.isFile()) {
			try (var in = Files.newInputStream(f.toPath())) {
				NativeImage img = NativeImage.read(in);
				tex = MinePiece.id("dial_vision/" + safe(id).toLowerCase(java.util.Locale.ROOT));
				Minecraft.getInstance().getTextureManager().register(tex, new DynamicTexture(() -> "Vision Dial " + id, img));
			} catch (Exception e) {
				tex = null;
			}
		}
		TEXTURES.put(id, tex);
		return tex;
	}

	/** Taille de l'image enregistrée (largeur, hauteur), pour garder ses proportions. */
	public static int[] size(String id) {
		File f = file(id).toFile();
		if (!f.isFile()) {
			return null;
		}
		try (var in = Files.newInputStream(f.toPath()); NativeImage img = NativeImage.read(in)) {
			return new int[]{img.getWidth(), img.getHeight()};
		} catch (Exception e) {
			return null;
		}
	}

	public static void forget(String id) {
		Identifier tex = TEXTURES.remove(id);
		if (tex != null) {
			Minecraft.getInstance().getTextureManager().release(tex);
		}
	}
}
