package minepiece.noah.client;

import minepiece.noah.MinePiece;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.FruitCooldownPayload;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.fabricmc.fabric.api.client.rendering.v1.hud.VanillaHudElements;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.resources.Identifier;

/**
 * HUD des fruits du démon : 3 boutons avec icône, recharge visuelle et temps restant (W / X / C, et V pour les fruits à 4 techniques ;
 * Mera Mera et Hie Hie : R / G / V, ou les touches choisies dans les contrôles).
 * Affichée à gauche de la barre d'inventaire, selon le fruit du joueur.
 * Les recharges viennent du serveur (FruitCooldownPayload) : elles sont donc toujours exactes.
 */
public final class FruitHud {
	private static final Identifier[] SUKE_ICONS = icons("suke", 4);
	private static final Identifier[] MERA_ICONS = icons("mera", 4);
	private static final Identifier[] HIE_ICONS = icons("hie", 4);
	private static final Identifier[] BOMU_ICONS = icons("bomu", 4);
	private static final Identifier[] SUPA_ICONS = icons("supa", 4);
	private static final Identifier[] USHI_ICONS = icons("ushi", 4);
	private static final Identifier[] ZUSHI_ICONS = icons("zushi", 4);
	private static final Identifier[] GORO_ICONS = icons("goro", 4);
	private static final Identifier[] ISHI_ICONS = icons("ishi", 4);
	private static final Identifier[] BARA_ICONS = icons("bara", 4);
	private static final Identifier[] GURA_ICONS = icons("gura", 4);
	private static final Identifier[] PHOENIX_ICONS = icons("phoenix", 4);
	private static final Identifier[] MOKU_ICONS = icons("moku", 4);
	private static final Identifier[] YAMI_ICONS = icons("yami", 4);
	private static final Identifier[] MOCHI_ICONS = icons("mochi", 4);
	/** Soru Soru no Mi : 0..3 kit Prometheus, 4..7 kit Zeus. */
	private static final Identifier[] SORU_ICONS = icons("soru", 8);
	/** Doku Doku no Mi : logos violets ; pendant le Venom Demon, W / X / C passent en rouge (doku_red_0..2). */
	private static final Identifier[] DOKU_ICONS = icons("doku", 4);
	private static final Identifier[] DOKU_RED_ICONS = icons("doku_red", 3);
	/** Buki Buki no Mi : Revolver Arm, Gatling Girl, Espada Girl, Missile Girl. */
	private static final Identifier[] BUKI_ICONS = icons("buki", 4);
	/** Gomu Gomu no Mi : Pistol, Gatling, Bazooka, Rocket ; une série par Gear (base, Jet, Gigant, Kong). */
	private static final Identifier[] GOMU_ICONS = icons("gomu", 4);
	private static final Identifier[][] GOMU_GEAR_ICONS = {GOMU_ICONS, icons("gomu_jet", 4), icons("gomu_gigant", 4), icons("gomu_kong", 4)};
	private static final int[] GOMU_GEAR_COLORS = {0xFFE8D0A8, 0xFFFF7FA8, 0xFFFFD24A, 0xFFE0303A};
	/** Gear 5 (éveil) : Gigant, Kaminari, Dawn Gatling, Bajrang Gun. */
	private static final Identifier[] GOMU_GEAR5_ICONS = icons("gomu_gear5", 4);
	/** Magu Magu no Mi : Dai Funka, Inugami Guren, Meigo, Ryusei Kazan (tools/magu/MakeMaguIcons.java). */
	private static final Identifier[] MAGU_ICONS = icons("magu", 4);
	/** Neko Neko no Mi, modèle Léopard : Bachi, Gaichō, Madara, Rokuōgan (tools/neko/MakeNekoFx.java). */
	private static final Identifier[] NEKO_ICONS = icons("neko", 4);
	/** Ope Ope no Mi : Shambles, Takt, Counter Shock, Gamma Knife (tools/ope/MakeOpeArt.java). */
	private static final Identifier[] OPE_ICONS = icons("ope", 4);
	private static final int OPE_COLOR = 0xFF8FDCFF;

	private static Identifier[] icons(String prefix) {
		return icons(prefix, 3);
	}

	private static Identifier[] icons(String prefix, int n) {
		Identifier[] out = new Identifier[n];
		for (int i = 0; i < n; i++) {
			out[i] = MinePiece.id("textures/gui/fruit/" + prefix + "_" + i + ".png");
		}
		return out;
	}

	private static Identifier[] iconsOf(DevilFruit fruit) {
		return switch (fruit) {
			case SUKE_SUKE_NO_MI -> SUKE_ICONS;
			case MERA_MERA_NO_MI -> MERA_ICONS;
			case HIE_HIE_NO_MI -> HIE_ICONS;
			case BOMU_BOMU_NO_MI -> BOMU_ICONS;
			case SUPA_SUPA_NO_MI -> SUPA_ICONS;
			case USHI_USHI_NO_MI -> USHI_ICONS;
			case ZUSHI_ZUSHI_NO_MI -> ZUSHI_ICONS;
			case GORO_GORO_NO_MI -> GORO_ICONS;
			case ISHI_ISHI_NO_MI -> ISHI_ICONS;
			case BARA_BARA_NO_MI -> BARA_ICONS;
			case GURA_GURA_NO_MI -> GURA_ICONS;
			case TORI_TORI_NO_MI_PHOENIX -> PHOENIX_ICONS;
			case MOKU_MOKU_NO_MI -> MOKU_ICONS;
			case YAMI_YAMI_NO_MI -> YAMI_ICONS;
			case MOCHI_MOCHI_NO_MI -> MOCHI_ICONS;
			case SORU_SORU_NO_MI -> SORU_ICONS;
			case DOKU_DOKU_NO_MI -> DOKU_ICONS;
			case BUKI_BUKI_NO_MI -> BUKI_ICONS;
			case GOMU_GOMU_NO_MI -> gear5Owns() ? GOMU_GEAR5_ICONS : GOMU_GEAR_ICONS[Math.max(0, Math.min(3,
					minepiece.noah.client.gomu.GomuFx.gear(Minecraft.getInstance().player)))];
			case MAGU_MAGU_NO_MI -> MAGU_ICONS;
			case NEKO_NEKO_NO_MI -> NEKO_ICONS;
			case OPE_OPE_NO_MI -> OPE_ICONS;
		};
	}

	/**
	 * Logo d'une technique, celui de la barre d'attaques. La fiche du profil (onglet Fruit) le lit ici aussi, pour montrer
	 * toujours les mêmes logos que la barre. slot : 0..3 (Soru : 4..7 pour le kit Zeus). gomuGear : série du Gomu à montrer
	 * (0 base, 1 Gear Second, 2 Gigant, 3 Kong), ou -1 pour le Gear actuel du joueur. Doku : W / X / C en rouge pendant le
	 * Venom Demon. Renvoie null si ce fruit n'a pas de logo pour cette technique.
	 */
	public static Identifier abilityIcon(DevilFruit fruit, int slot, int gomuGear) {
		Minecraft mc = Minecraft.getInstance();
		if (fruit == DevilFruit.DOKU_DOKU_NO_MI && slot >= 0 && slot < DOKU_RED_ICONS.length && mc.player != null
				&& minepiece.noah.client.doku.DokuFx.demon(mc.player)) {
			return DOKU_RED_ICONS[slot];
		}
		Identifier[] set = fruit == DevilFruit.GOMU_GOMU_NO_MI && gomuGear >= 4 ? GOMU_GEAR5_ICONS
				: fruit == DevilFruit.GOMU_GOMU_NO_MI && gomuGear >= 0 ? GOMU_GEAR_ICONS[Math.min(3, gomuGear)] : iconsOf(fruit);
		return slot >= 0 && slot < set.length ? set[slot] : null;
	}

	/** Gear 5 en cours (passage, actif, sortie) : les 4 cases montrent ses techniques. */
	private static boolean gear5Owns() {
		Minecraft mc = Minecraft.getInstance();
		return mc.player != null && minepiece.noah.ability.gomu.gear5.Gear5.ownsAbilities(mc.player);
	}

	/** Couleur du cadre quand l'attaque est prête. */
	private static int accent(DevilFruit fruit) {
		return switch (fruit) {
			case SUKE_SUKE_NO_MI -> 0xFF40E0D0;
			case MERA_MERA_NO_MI -> 0xFFFF8A2A;
			case HIE_HIE_NO_MI -> 0xFF8AD8FF;
			case BOMU_BOMU_NO_MI -> 0xFFFFB02E;
			case SUPA_SUPA_NO_MI -> 0xFFCFE6FF;
			case USHI_USHI_NO_MI -> 0xFFE8C98A;
			case ZUSHI_ZUSHI_NO_MI -> 0xFFB45CFF;
			case GORO_GORO_NO_MI -> 0xFF4AB8FF;
			case ISHI_ISHI_NO_MI -> 0xFFB8A88A;
			case BARA_BARA_NO_MI -> 0xFFFF6A3A;
			case GURA_GURA_NO_MI -> 0xFFE8F4FF;
			case TORI_TORI_NO_MI_PHOENIX -> 0xFF5EF2FF;
			case MOKU_MOKU_NO_MI -> 0xFFDADFE4;
			case YAMI_YAMI_NO_MI -> 0xFF9B5CFF;
			case MOCHI_MOCHI_NO_MI -> 0xFFF3E4C8;
			case SORU_SORU_NO_MI -> 0xFFFF8FD0;
			case DOKU_DOKU_NO_MI -> 0xFFB45CFF;
			case BUKI_BUKI_NO_MI -> 0xFFC8D2DC;
			case GOMU_GOMU_NO_MI -> 0xFFB48CFF;
			case MAGU_MAGU_NO_MI -> 0xFFFF6500;
			case NEKO_NEKO_NO_MI -> 0xFFE0A63A;
			case OPE_OPE_NO_MI -> OPE_COLOR;
		};
	}
	private static final int SIZE = 18;
	private static final int GAP = 4;

	private static final long[] READY_AT_NS = new long[DevilFruit.MAX_ABILITIES];
	private static final long[] TOTAL_MS = {1, 1, 1, 1, 1, 1, 1, 1};

	private FruitHud() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(FruitCooldownPayload.TYPE, (payload, context) -> {
			int i = payload.slot();
			if (i < 0 || i >= READY_AT_NS.length) {
				return;
			}
			READY_AT_NS[i] = System.nanoTime() + payload.remainingTicks() * 50_000_000L;
			TOTAL_MS[i] = Math.max(1L, payload.totalTicks() * 50L);
		});
		HudElementRegistry.attachElementBefore(VanillaHudElements.CHAT, MinePiece.id("suke_hud"), FruitHud::extract);
	}

	private static void extract(GuiGraphicsExtractor g, DeltaTracker delta) {
		Minecraft mc = Minecraft.getInstance();
		DevilFruit fruit = mc.player == null ? null : mc.player.getAttached(ModAttachments.FRUIT);
		if (fruit == null || minepiece.noah.client.galaxy.GalaxyClient.stylePage() || minepiece.noah.client.blackleg.BlackLegClient.stylePage()) {
			return;   // page d'un style de combat (touche R) : sa barre est dessinée par GalaxyHud / BlackLegHud
		}
		int count = fruit.perPage();
		int total = count * SIZE + (count - 1) * GAP;
		int x0 = g.guiWidth() / 2 - 91 - 34 - total;
		int y = g.guiHeight() - 2 - SIZE - 10;
		int page = fruit.pages() > 1 ? Math.min(AbilityKeys.page(), fruit.pages() - 1) : 0;
		if (fruit == DevilFruit.SORU_SORU_NO_MI) {
			// Soru : deux kits de 4 (Prometheus, Zeus), le kit actif est synchronisé par le serveur (touche R)
			page = minepiece.noah.ability.soru.SoruAbilities.kit(mc.player);
			zoanBanner(g, mc.font, x0, y - 13, page == 0 ? "Prometheus" : "Zeus", page == 0 ? 0xFFFFB13A : 0xFFC878FF, AbilityKeys.pageLabel());
		}
		if (fruit == DevilFruit.DOKU_DOKU_NO_MI) {
			// Doku : Venom Demon en cours -> bandeau rouge avec le temps restant (V pour revenir)
			int s = minepiece.noah.client.doku.DokuFx.demonSeconds(mc.player);
			if (s > 0) {
				zoanBanner(g, mc.font, x0, y - 13, "Venom Demon " + s + " s", 0xFFFF4A4A, AbilityKeys.formLabel());
			}
		}
		if (fruit == DevilFruit.GOMU_GOMU_NO_MI) {
			// Gomu : forme actuelle comme les Zoan (Base / Gear Second), B pour en changer ; Gears 3 et 4 pas encore actifs
			// Gear Second limité : temps qui reste (clignote les 10 dernières secondes), puis sa recharge en forme de base
			int gear = Math.max(0, Math.min(3, minepiece.noah.client.gomu.GomuFx.gear(mc.player)));
			String label = minepiece.noah.ability.gomu.GomuAbilities.GEAR_NAMES[gear];
			int color = GOMU_GEAR_COLORS[gear];
			int left = minepiece.noah.client.gomu.GomuFx.gear2Seconds(mc.player);
			int cd = minepiece.noah.client.gomu.GomuFx.gear2CooldownSeconds(mc.player);
			if (left > 0) {
				label += " " + left + " s";
				if (left <= 10 && System.currentTimeMillis() / 400 % 2 == 0) {
					color = 0xFFFFFFFF;
				}
			} else if (cd > 0) {
				label = "Recharge " + cd + " s";   // court : le bandeau ne doit pas mordre sur les cœurs
				color = 0xFFA8A098;
			}
			// Gear 5 (après l'éveil) : nom de la forme, épuisement ; le temps restant est sur la barre blanche (Gear5Hud)
			var g5 = minepiece.noah.ability.gomu.gear5.Gear5.state(mc.player);
			if (minepiece.noah.ability.gomu.gear5.Gear5Timeline.transformed(g5.phase())) {
				label = "Gear 5";
				color = 0xFFFFFFFF;
			} else if (g5.phase() == minepiece.noah.ability.gomu.gear5.Gear5Timeline.EXHAUSTED) {
				label = "Épuisé";
				color = 0xFF8A8F96;
			} else if (gear == 1 && minepiece.noah.ability.gomu.gear5.Gear5.awakened(mc.player)) {
				long g5cd = minepiece.noah.ability.gomu.gear5.Gear5.save(mc.player).cooldownEnd() - mc.level.getGameTime();
				if (g5cd > 0 && left <= 0 && cd <= 0) {
					label += "  (Gear 5 : " + (g5cd + 19) / 20 + " s)";
				}
			}
			zoanBanner(g, mc.font, x0, y - 13, label, color, AbilityKeys.formHumanLabel());
		}
		for (int i = 0; i < count && page * count + i < fruit.abilityCount(); i++) {
			button(g, mc.font, fruit, x0 + i * (SIZE + GAP), y, page * count + i);
		}
		if (fruit.pages() > 1) {
			g.text(mc.font, "Page " + (page + 1) + "/" + fruit.pages() + "  [" + AbilityKeys.pageLabel() + "]", x0, y - 11, accent(fruit), true);
		}
		if (fruit == DevilFruit.USHI_USHI_NO_MI) {
			// Forme actuelle (la touche de transformation est modifiable dans les contrôles).
			var state = minepiece.noah.ability.giraffe.GiraffeAbilities.state(mc.player);
			String form = switch (state.form()) {
				case minepiece.noah.ability.giraffe.GiraffeAnim.HYBRID -> "Hybride";
				case minepiece.noah.ability.giraffe.GiraffeAnim.GIRAFFE -> "Girafe";
				default -> "Humain";
			};
			// Ushi : V = 4e technique (Amane Dachi), la forme suivante est sur B
			zoanBanner(g, mc.font, x0, y - 13, form, 0xFFE8C98A, AbilityKeys.formHumanLabel());
		}
		if (fruit == DevilFruit.NEKO_NEKO_NO_MI) {
			// Neko : forme actuelle (B pour la suivante) ; X / C / V en hybride ou léopard
			var ns = minepiece.noah.ability.neko.NekoAbilities.state(mc.player);
			String form = switch (ns.form()) {
				case minepiece.noah.ability.neko.NekoForms.HYBRID -> "Hybride";
				case minepiece.noah.ability.neko.NekoForms.LEOPARD -> "Léopard";
				default -> "Humaine";
			};
			zoanBanner(g, mc.font, x0, y - 13, form, 0xFFE0A63A, AbilityKeys.formHumanLabel());
		}
		if (fruit == DevilFruit.OPE_OPE_NO_MI) {
			// Ope : ROOM ouverte (temps restant, clignote les 5 dernières secondes), sa recharge, ou prête ; B pour l'ouvrir / fermer
			var room = minepiece.noah.ability.ope.OpeAbilities.state(mc.player);
			long now = mc.level.getGameTime();
			String label = "ROOM";
			int color = 0xFF6E9AAE;
			if (room.open()) {
				long left = Math.max(0, (room.end() - now + 19) / 20);
				label = "ROOM " + left + " s";
				color = left <= 5 && System.currentTimeMillis() / 400 % 2 == 0 ? 0xFFFFFFFF : OPE_COLOR;
			} else if (now < room.cooldownEnd()) {
				label = "Recharge " + (room.cooldownEnd() - now + 19) / 20 + " s";
				color = 0xFFA8A098;
			}
			zoanBanner(g, mc.font, x0, y - 13, label, color, AbilityKeys.formHumanLabel());
		}
		if (fruit == DevilFruit.TORI_TORI_NO_MI_PHOENIX) {
			var s = mc.player.getAttached(ModAttachments.PHOENIX);
			int f = s == null ? 0 : s.form();
			String form = switch (f) {
				case minepiece.noah.ability.phoenix.PhoenixAnim.HYBRID -> "Hybride";
				case minepiece.noah.ability.phoenix.PhoenixAnim.PHOENIX -> "Phénix";
				default -> "Humaine";
			};
			// Phénix : V = 4e technique (Ongle), la forme suivante est sur B
			int w = zoanBanner(g, mc.font, x0, y - 13, form, 0xFF5EF2FF, AbilityKeys.formHumanLabel());
			// endurance de vol : fine jauge discrète sous le bandeau (seulement si elle n est pas pleine ou en vol)
			Integer st = mc.player.getAttached(ModAttachments.PHOENIX_STAMINA);
			boolean exhausted = st != null && st >= 2000;
			float ratio = st == null ? 1.0F : Math.min(1000, st % 2000) / 1000.0F;
			if (s != null && (s.flying() || ratio < 0.995F)) {
				int bw = Math.max(w, 40);
				g.fill(x0, y - 3, x0 + bw, y - 1, 0x99101820);
				g.fill(x0, y - 3, x0 + Math.round(bw * ratio), y - 1, exhausted ? 0xFFE0503A : 0xFF5EF2FF);
			}
		}
	}

	/**
	 * Petit bandeau discret de la forme des fruits Zoan (Humaine / Hybride / Phénix, Humain / Hybride / Girafe...), au-dessus
	 * des techniques : fond sombre translucide, liseré de couleur, nom de la forme et touche de changement. Retourne la largeur.
	 */
	static int zoanBanner(GuiGraphicsExtractor g, Font font, int x, int y, String form, int accent) {
		return zoanBanner(g, font, x, y, form, accent, AbilityKeys.formLabel());
	}

	static int zoanBanner(GuiGraphicsExtractor g, Font font, int x, int y, String form, int accent, String formKey) {
		String key = "[" + formKey + "]";
		int w = 6 + font.width(form) + 5 + font.width(key) + 4;
		g.fill(x, y - 1, x + w, y + 9, 0x8C0A1620);
		g.fill(x, y - 1, x + 2, y + 9, accent);
		g.text(font, form, x + 6, y, accent, true);
		g.text(font, key, x + 6 + font.width(form) + 5, y, 0xFF8A98A4, true);
		return w;
	}

	private static void button(GuiGraphicsExtractor g, Font font, DevilFruit fruit, int x, int y, int slot) {
		long remainingMs = Math.max(0L, (READY_AT_NS[slot] - System.nanoTime()) / 1_000_000L);
		boolean ready = remainingMs <= 0;
		float fraction = ready ? 0.0F : Math.min(1.0F, remainingMs / (float) TOTAL_MS[slot]);
		if (fruit == DevilFruit.GOMU_GOMU_NO_MI && slot < 4 && gear5Owns()) {
			// Gear 5 : recharges propres à ses techniques (sauvegardées et synchronisées par le serveur)
			Minecraft mc = Minecraft.getInstance();
			long end = minepiece.noah.ability.gomu.gear5.Gear5.save(mc.player).abilityCd(slot);
			long left = end - mc.level.getGameTime();
			var cfg = minepiece.noah.ability.gomu.gear5.Gear5Config.get();
			int total = switch (slot) {
				case 0 -> cfg.gigantCooldownSeconds;
				case 1 -> cfg.kaminariCooldownSeconds;
				case 2 -> cfg.gatlingCooldownSeconds;
				default -> cfg.bajrangCooldownSeconds;
			};
			remainingMs = Math.max(0L, left * 50L);
			ready = remainingMs <= 0;
			fraction = ready ? 0.0F : Math.min(1.0F, remainingMs / (float) Math.max(1, total * 1000));
		}

		if (fruit == DevilFruit.ZUSHI_ZUSHI_NO_MI || fruit == DevilFruit.GORO_GORO_NO_MI || fruit == DevilFruit.ISHI_ISHI_NO_MI
				|| fruit == DevilFruit.BARA_BARA_NO_MI || fruit == DevilFruit.GURA_GURA_NO_MI || fruit == DevilFruit.MERA_MERA_NO_MI
				|| fruit == DevilFruit.TORI_TORI_NO_MI_PHOENIX || fruit == DevilFruit.MOKU_MOKU_NO_MI || fruit == DevilFruit.MOCHI_MOCHI_NO_MI
				|| fruit == DevilFruit.SUKE_SUKE_NO_MI || fruit == DevilFruit.HIE_HIE_NO_MI || fruit == DevilFruit.BOMU_BOMU_NO_MI || fruit == DevilFruit.USHI_USHI_NO_MI
				|| fruit == DevilFruit.YAMI_YAMI_NO_MI || fruit == DevilFruit.SORU_SORU_NO_MI || fruit == DevilFruit.DOKU_DOKU_NO_MI || fruit == DevilFruit.SUPA_SUPA_NO_MI
				|| fruit == DevilFruit.BUKI_BUKI_NO_MI || fruit == DevilFruit.GOMU_GOMU_NO_MI || fruit == DevilFruit.MAGU_MAGU_NO_MI
				|| fruit == DevilFruit.NEKO_NEKO_NO_MI || fruit == DevilFruit.OPE_OPE_NO_MI) {
			// Zushi : les logos ont déjà leur propre cadre doré -> pas de bordure colorée, le logo prend toute la case.
			// Doku : pendant le Venom Demon, W / X / C passent du violet au rouge
			Identifier icon = abilityIcon(fruit, slot, -1);
			g.blit(RenderPipelines.GUI_TEXTURED, icon, x, y, 0, 0, SIZE, SIZE, 16, 16, 16, 16);
		} else {
			// Fond + cadre (turquoise quand prête).
			g.fill(x, y, x + SIZE, y + SIZE, 0xCC0A1620);
			g.outline(x, y, SIZE, SIZE, ready ? accent(fruit) : 0xFF3A4A56);
			g.blit(RenderPipelines.GUI_TEXTURED, iconsOf(fruit)[slot], x + 1, y + 1, 0, 0, 16, 16, 16, 16, 16, 16);
		}

		// Suke Suke no Mi : Disparition en cours -> fin liseré turquoise autour du logo (réappuyer pour réapparaître)
		if (fruit == DevilFruit.SUKE_SUKE_NO_MI && slot == 0 && Minecraft.getInstance().player != null && Minecraft.getInstance().player.isInvisible()) {
			g.outline(x - 1, y - 1, SIZE + 2, SIZE + 2, 0xFF7FF5E8);
		}
		// Recharge : voile sombre qui descend à mesure que le temps passe + secondes restantes.
		if (!ready) {
			int h = Math.round((SIZE - 2) * fraction);
			g.fill(x + 1, y + 1, x + SIZE - 1, y + 1 + h, 0xAA000000);
			g.fill(x + 1, y + 1 + h, x + SIZE - 1, y + SIZE - 1, 0x55000000);
			String t = remainingMs >= 10_000L ? String.valueOf(Math.round(remainingMs / 1000.0))
					: String.format(java.util.Locale.ROOT, "%.1f", remainingMs / 1000.0);
			g.text(font, t, x + (SIZE - font.width(t)) / 2, y + (SIZE - 8) / 2, 0xFFFFFFFF, true);
		}
		// Touche sous l'icône.
		// (4e case : touche V, pour tous les fruits)
		int inPage = slot % fruit.perPage();
		String key = inPage == 3 ? AbilityKeys.formLabel() : AbilityKeys.label(inPage);
		g.text(font, key, x + (SIZE - font.width(key)) / 2, y + SIZE + 1, ready ? 0xFFB8FFF6 : 0xFF8A98A4, true);
	}
}
