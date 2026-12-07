package minepiece.noah.sword;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.EnumSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import minepiece.noah.MinePiece;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.item.ItemStack;

/**
 * Registre des sabres équipables (fiches JSON assets/minepiece/sword_gear/<id>.json, lues dans le jar du mod : le serveur
 * et le client voient les mêmes). Chaque fiche dit où et comment le sabre se porte (hanche ou dos, réglages fins), avec
 * quels styles il est compatible, quelle animation de dégainage il utilise, et contient les repères calculés depuis le
 * modèle du sabre par tools/blender/make_sword_gear.py (bouche du fourreau, axe, point tenu en main, point mordu...).
 * _belt.json : places des fourreaux sur la ceinture, partagées par toutes les fiches.
 */
public final class SwordProfiles {
	private SwordProfiles() {}

	private static final String DIR = "assets/minepiece/sword_gear/";
	private static final Map<String, Profile> CACHE = new ConcurrentHashMap<>();
	private static volatile Belt belt;
	/** Fiche de repli (sabre équipable sans fiche) : géométrie du sabre forgé (gabarit du Wado), fourreau générique. */
	private static final String FALLBACK = "sabre_forge";

	public enum Mount { HIP, BACK }

	public record Vec(float x, float y, float z) {
		static Vec of(JsonElement e) {
			JsonArray a = e.getAsJsonArray();
			return new Vec(a.get(0).getAsFloat(), a.get(1).getAsFloat(), a.get(2).getAsFloat());
		}
	}

	/** Place d'un fourreau sur la hanche gauche (repère du bassin, px). */
	public record HipSlot(Vec anchor, float pitch, float yaw, float roll, Vec ring) {}

	public record Belt(float y0, float y1, float armorGrow, List<HipSlot> slots, Vec mouth) {}

	/** Port dans le dos : garde au point anchor, lame vers down, tranchant vers edge ; boucles aux fractions loops. */
	public record Back(Vec anchor, Vec down, Vec edge, float[] loops) {}

	/** Pose « en main » du modèle d'objet (display thirdperson_righthand / lefthand, tel qu'écrit dans le JSON). */
	public record Display(Vec rotation, Vec translation, float scale) {
		static Display of(JsonElement e, float fallbackScale) {
			if (e == null) return new Display(new Vec(-6.67F, 90, 86.67F), new Vec(0, 7.03F, -0.39F), fallbackScale);
			JsonObject o = e.getAsJsonObject();
			return new Display(Vec.of(o.get("rotation")), Vec.of(o.get("translation")), o.get("scale").getAsFloat());
		}
	}

	/** Fiche d'un sabre. Les vecteurs « objet » sont dans le repère du modèle d'objet (unités Blockbench). */
	public record Profile(String id, Mount mount, Vec beltOffset, float beltPitch, float beltYaw, float beltRoll, Back back,
			Set<SwordStyle> styles, boolean singleSwordOnly, String drawAnimation,
			Vec koiguchi, Vec axis, Vec edge, float scale, float bladeLength, float scabbardLength, Vec handGrip,
			Vec mouthGrip, Vec attach, Identifier scabbardModel, Identifier scabbardTexture, String kind, Display right, Display left) {
		public boolean allows(SwordStyle style) {
			return this.styles.contains(style);
		}

		public boolean hasScabbard() {
			return this.mount == Mount.HIP && this.scabbardModel != null;
		}
	}

	public static Belt belt() {
		Belt b = belt;
		if (b == null) {
			b = loadBelt();
			belt = b;
		}
		return b;
	}

	public static Profile of(ItemStack stack) {
		if (stack == null || stack.isEmpty()) {
			return get(FALLBACK);
		}
		Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
		return get(id.getNamespace().equals(MinePiece.MOD_ID) ? id.getPath() : FALLBACK);
	}

	public static Profile get(String id) {
		return CACHE.computeIfAbsent(id, k -> load(k).orElseGet(() -> k.equals(FALLBACK) ? builtin() : get(FALLBACK)));
	}

	/** Le style est-il permis par TOUS les sabres qu'il ferait sortir ? (Yoru, Kiribachi... : un seul sabre) */
	public static boolean styleAllowed(List<ItemStack> held, SwordStyle style) {
		for (ItemStack s : held) {
			Profile p = of(s);
			if (!p.allows(style) || (p.singleSwordOnly() && style != SwordStyle.ITTORYU)) {
				return false;
			}
		}
		return true;
	}

	private static Optional<Path> find(String file) {
		return FabricLoader.getInstance().getModContainer(MinePiece.MOD_ID).flatMap(c -> c.findPath(DIR + file));
	}

	private static Optional<JsonObject> read(String file) {
		Optional<Path> p = find(file);
		if (p.isEmpty()) {
			return Optional.empty();
		}
		try (Reader r = Files.newBufferedReader(p.get(), StandardCharsets.UTF_8)) {
			return Optional.of(JsonParser.parseReader(r).getAsJsonObject());
		} catch (IOException | RuntimeException e) {
			MinePiece.LOGGER.error("Fiche de sabre illisible : " + file, e);
			return Optional.empty();
		}
	}

	private static Belt loadBelt() {
		JsonObject o = read("_belt.json").orElse(null);
		if (o == null) {
			HipSlot s = new HipSlot(new Vec(4.85F, 12.6F, -2.3F), 22, 8, 0, new Vec(4.75F, 13.5F, -0.75F));
			return new Belt(10.25F, 12.0F, 1.05F, List.of(s, s, s), new Vec(0, -2.05F, -4.55F));
		}
		JsonObject b = o.getAsJsonObject("belt");
		List<HipSlot> slots = new java.util.ArrayList<>();
		for (JsonElement e : o.getAsJsonArray("hip_slots")) {
			JsonObject s = e.getAsJsonObject();
			slots.add(new HipSlot(Vec.of(s.get("anchor")), s.get("pitch").getAsFloat(), s.get("yaw").getAsFloat(),
					s.get("roll").getAsFloat(), Vec.of(s.get("ring"))));
		}
		return new Belt(b.get("y0").getAsFloat(), b.get("y1").getAsFloat(), b.get("armor_grow").getAsFloat(), List.copyOf(slots),
				Vec.of(o.getAsJsonObject("mouth").get("anchor")));
	}

	private static Optional<Profile> load(String id) {
		return read(id + ".json").map(o -> {
			JsonObject g = o.getAsJsonObject("generated");
			Mount mount = "back".equals(o.get("mount").getAsString()) ? Mount.BACK : Mount.HIP;
			Vec off = new Vec(0, 0, 0);
			float pitch = 0, yaw = 0, roll = 0;
			if (o.has("belt")) {
				JsonObject b = o.getAsJsonObject("belt");
				off = Vec.of(b.get("offset"));
				pitch = b.get("pitch").getAsFloat();
				yaw = b.get("yaw").getAsFloat();
				roll = b.get("roll").getAsFloat();
			}
			Back back = null;
			if (o.has("back")) {
				JsonObject b = o.getAsJsonObject("back");
				JsonArray l = b.getAsJsonArray("loops");
				float[] loops = new float[l.size()];
				for (int i = 0; i < loops.length; i++) loops[i] = l.get(i).getAsFloat();
				back = new Back(Vec.of(b.get("anchor")), Vec.of(b.get("down")), Vec.of(b.get("edge")), loops);
			}
			Set<SwordStyle> styles = EnumSet.noneOf(SwordStyle.class);
			for (JsonElement e : o.getAsJsonArray("styles")) {
				SwordStyle st = switch (e.getAsString()) {
					case "ittoryu" -> SwordStyle.ITTORYU;
					case "nitoryu" -> SwordStyle.NITORYU;
					case "santoryu" -> SwordStyle.SANTORYU;
					default -> null;
				};
				if (st != null) styles.add(st);
			}
			return new Profile(id, mount, off, pitch, yaw, roll, back, styles,
					o.has("single_sword_only") && o.get("single_sword_only").getAsBoolean(),
					o.has("draw_animation") ? o.get("draw_animation").getAsString() : "katana",
					Vec.of(g.get("koiguchi")), Vec.of(g.get("axis")), Vec.of(g.get("edge")), g.get("scale").getAsFloat(),
					g.get("blade_length").getAsFloat(), g.has("scabbard_length") ? g.get("scabbard_length").getAsFloat() : 0.0F,
					Vec.of(g.get("hand_grip")), Vec.of(g.get("mouth_grip")),
					g.has("attach") ? Vec.of(g.get("attach")) : Vec.of(g.get("koiguchi")),
					g.has("scabbard_model") ? Identifier.parse(g.get("scabbard_model").getAsString()) : null,
					g.has("scabbard_texture") ? Identifier.parse(g.get("scabbard_texture").getAsString()) : null,
					g.get("kind").getAsString(), Display.of(g.get("display_right"), g.get("scale").getAsFloat()),
					Display.of(g.get("display_left"), g.get("scale").getAsFloat()));
		});
	}

	/** Dernier recours si même la fiche de repli manque (jar incomplet) : un katana au gabarit du Wado, sans fourreau. */
	private static Profile builtin() {
		return new Profile(FALLBACK, Mount.HIP, new Vec(0, 0, 0), 0, 0, 0, null, EnumSet.allOf(SwordStyle.class), false, "katana",
				new Vec(-2.5F, 7.6F, 8.0F), new Vec(1, 0.03F, 0), new Vec(0.03F, -1, 0), 0.55F, 31.8F, 32.3F,
				new Vec(-7.6F, 7.5F, 8.0F), new Vec(-9.25F, 7.6F, 8.0F), new Vec(1.2F, 6.9F, 7.2F), null, null, "katana",
				Display.of(null, 0.55F), new Display(new Vec(-6.67F, -90, -86.67F), new Vec(0, 7.03F, -0.39F), 0.55F));
	}
}
