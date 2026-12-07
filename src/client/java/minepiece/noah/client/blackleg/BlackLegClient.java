package minepiece.noah.client.blackleg;

import minepiece.noah.ability.blackleg.BlackLegFxPayload;
import minepiece.noah.ability.blackleg.BlackLegMoves;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.network.UseAbilityPayload;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.event.client.player.ClientPreAttackCallback;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.LivingEntityRenderLayerRegistrationCallback;
import net.fabricmc.fabric.api.client.rendering.v1.RenderStateDataKey;
import net.fabricmc.fabric.api.client.rendering.v1.level.LevelRenderEvents;
import net.minecraft.client.Minecraft;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.entity.player.AvatarRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Jambe Noire, côté client : réception des annonces du serveur (techniques, impacts, recharges), page du style (touche R)
 * et garde partagée, corps animé (couche de rendu), effets dans le monde, cinématiques, barre des techniques.
 */
public final class BlackLegClient {
	/** Vue du corps posée dans l'état de rendu du joueur (null : corps vanilla et jambe froide). */
	public static final RenderStateDataKey<View> KEY = RenderStateDataKey.create(() -> "minepiece black leg");

	/**
	 * @param pose  pose du corps du style (null : corps vanilla, seule la jambe chauffe)
	 * @param heat  chaleur de la jambe droite (0..1)
	 * @param look  rotation de la tête vers le regard (radians : lacet, tangage), hors techniques
	 */
	public record View(BlackLegRig.Pose pose, boolean slim, float heat, float lookYaw, float lookPitch) {}

	private static final long[] READY_AT_NS = new long[BlackLegStyle.ATTACKS];
	private static final long[] TOTAL_MS = {1, 1, 1, 1};
	private static boolean stylePage;
	/** Dernière garde envoyée au serveur (null : rien d'envoyé depuis la connexion). */
	private static Boolean sentGuard;
	private static int guardResend;

	private BlackLegClient() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(BlackLegFxPayload.TYPE, (payload, context) -> receive(payload));
		ClientTickEvents.END_CLIENT_TICK.register(mc -> {
			// monde figé (/tick freeze) : animations et effets s'arrêtent avec lui (et repartent à chaque /tick step)
			if (!mc.isPaused() && (mc.level == null || mc.level.tickRateManager().runsNormally())) {
				BlackLegAnimator.tick(mc);
				BlackLegFx.tick(mc);
			}
			syncGuard(mc);
		});
		LevelRenderEvents.COLLECT_SUBMITS.register(BlackLegFx::render);
		LivingEntityRenderLayerRegistrationCallback.EVENT.register((entityType, renderer, helper, context) -> {
			if (renderer instanceof AvatarRenderer avatar) {
				helper.register(new BlackLegLayer(avatar));
			}
		});
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> clear());
		// clic gauche : coup de pied simple (hors bloc) ; l'attaque de Minecraft continue normalement (jamais annulée)
		ClientPreAttackCallback.EVENT.register((client, player, clicks) -> {
			if (clicks > 0) {
				basicKick(client, player);
			}
			return false;
		});
		BlackLegHud.init();
	}

	/** Prochain coup de pied simple : jambe droite (arrière) ou gauche (avant), en alternance. */
	private static boolean nextKickRight = true;

	/**
	 * Clic gauche avec le style affiché et les mains vides, sur une créature ou dans le vide : coup de pied simple, joué
	 * tout de suite ici et montré aux autres par le serveur. Sur un bloc, rien : c'est la main qui casse (Minecraft).
	 */
	private static void basicKick(Minecraft mc, LocalPlayer p) {
		if (mc.gui.screen() != null || p.isSpectator() || !stylePage() || !p.getMainHandItem().isEmpty() || mc.getConnection() == null) {
			return;
		}
		if (mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK) {
			return;
		}
		BlackLegAnimator.Action a = BlackLegAnimator.action(p);
		if (a != null && !BlackLegAnimator.basicKick(a.name)) {
			return;   // une technique est en cours
		}
		if (!BlackLegAnimator.active(p)) {
			return;   // corps du style pas dessiné (nage, vol, accroupi, objet dans l'autre main...)
		}
		boolean right = nextKickRight;
		nextKickRight = !nextKickRight;
		BlackLegAnimator.play(p, right ? "kick_basic_r" : "kick_basic_l", p.getYRot(), 0.0F);
		ClientPlayNetworking.send(new UseAbilityPayload(right ? BlackLegStyle.SLOT_KICK_R : BlackLegStyle.SLOT_KICK_L, true));
	}

	private static void receive(BlackLegFxPayload p) {
		Minecraft mc = Minecraft.getInstance();
		if (mc.level == null) {
			return;
		}
		Entity e = mc.level.getEntity(p.entity());
		Vec3 at = new Vec3(p.x(), p.y(), p.z());
		boolean self = mc.player != null && p.entity() == mc.player.getId();
		switch (p.kind()) {
			case BlackLegFxPayload.ANIM -> {
				if (e == null) {
					return;
				}
				String name = BlackLegFxPayload.ANIMS[Math.floorMod(p.d(), BlackLegFxPayload.ANIMS.length)];
				BlackLegAnimator.play(e, name, p.a(), p.b());
				BlackLegFx.start(e, name, at, p.a(), p.b());
				if (self) {
					BlackLegCinematic.play(e, name, p.a());
				}
			}
			case BlackLegFxPayload.IMPACT -> BlackLegFx.impact(e, at, p.a() > 1.5F, p.b(), p.d());
			case BlackLegFxPayload.SLAM -> BlackLegFx.slam(at, p.a(), p.b(), p.d() == 1);
			case BlackLegFxPayload.LAND -> BlackLegFx.land(at, p.d() == 1);
			case BlackLegFxPayload.CANCEL -> {
				if (e != null) {
					BlackLegAnimator.stop(e);
				}
				if (self) {
					BlackLegCinematic.stop();
				}
			}
			case BlackLegFxPayload.COOLDOWN -> {
				int i = p.entity();
				if (i >= 0 && i < READY_AT_NS.length) {
					READY_AT_NS[i] = System.nanoTime() + (long) p.a() * 50_000_000L;
					TOTAL_MS[i] = Math.max(1L, (long) p.a() * 50L);
				}
			}
			default -> {
			}
		}
	}

	/** La page du style affichée = garde visible de tous : le serveur est prévenu à chaque changement (et s'il l'a perdue). */
	private static void syncGuard(Minecraft mc) {
		Player p = mc.player;
		if (p == null || mc.getConnection() == null) {
			sentGuard = null;
			return;
		}
		boolean want = stylePage();
		boolean server = Boolean.TRUE.equals(p.getAttached(BlackLegStyle.GUARD));
		if (sentGuard == null || sentGuard != want || want != server && ++guardResend > 20) {
			guardResend = 0;
			sentGuard = want;
			ClientPlayNetworking.send(new UseAbilityPayload(want ? BlackLegStyle.SLOT_GUARD_ON : BlackLegStyle.SLOT_GUARD_OFF, true));
		}
	}

	public static void clear() {
		BlackLegAnimator.clear();
		BlackLegFx.clear();
		BlackLegCinematic.stop();
		java.util.Arrays.fill(READY_AT_NS, 0L);
		stylePage = false;
		sentGuard = null;
	}

	// ------------------------------------------------------------------ page du style (touche R)

	public static boolean learned(Player p) {
		return p != null && Boolean.TRUE.equals(p.getAttached(BlackLegStyle.LEARNED));
	}

	/** Épreuve de Zeff en cours : ennemis vaincus à coups de pied (0..ZeffTrial.GOAL), ou -1. */
	public static int trial(Player p) {
		return p == null ? -1 : minepiece.noah.quest.ZeffTrial.progress(p);
	}

	/**
	 * La page du style existe-t-elle ? Style appris, ou épreuve de Zeff en cours (coups de pied simples seulement : les
	 * techniques restent fermées).
	 */
	public static boolean unlocked(Player p) {
		return learned(p) || trial(p) >= 0;
	}

	/**
	 * Les touches W X C V servent-elles à la Jambe Noire ? Page choisie avec R ; sans fruit (et sans Galaxy Style), c'est la
	 * seule page.
	 */
	public static boolean stylePage() {
		Player p = Minecraft.getInstance().player;
		if (!unlocked(p)) {
			return false;
		}
		return stylePage || !p.hasAttached(ModAttachments.FRUIT) && !minepiece.noah.client.galaxy.GalaxyClient.learned(p);
	}

	public static void setStylePage(boolean on) {
		stylePage = on;
	}

	/** Page choisie avec R (sans compter la page par défaut sans fruit). */
	public static boolean stylePageChosen() {
		return stylePage;
	}

	static long remainingMs(int attack) {
		return Math.max(0L, (READY_AT_NS[attack] - System.nanoTime()) / 1_000_000L);
	}

	static float fraction(int attack) {
		long r = remainingMs(attack);
		return r <= 0 ? 0.0F : Math.min(1.0F, r / (float) TOTAL_MS[attack]);
	}

	/** Nom de mouvement sans le suffixe de la version Diable. */
	static String base(String name) {
		return name.endsWith("_enhanced") ? name.substring(0, name.length() - "_enhanced".length()) : name;
	}

	static boolean isAttack(String name) {
		String b = base(name);
		return b.equals(BlackLegMoves.PREMIER) || b.equals(BlackLegMoves.EXTRA) || b.equals(BlackLegMoves.FLAMBAGE);
	}
}
