package minepiece.noah.client.haki;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.item.ModItems;
import minepiece.noah.network.HakiBoltPayload;
import minepiece.noah.network.HakiEventPayload;
import minepiece.noah.particle.ModParticles;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Monster;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * Effets de Haki calculés côté client, à chaque tick, à la position ACTUELLE des joueurs (ils suivent donc tous les
 * mouvements, sans jamais rester figés dans le monde) :
 * - imprégnation des Rois : arcs noirs et rouges autour des deux mains, plus intenses pendant la préparation d'un coup
 *   (barre d'attaque qui se recharge), et le long du sabre tenu ;
 * - Haki des Rois maintenu : aura de flammes sombres autour du corps, voile d'écran du lanceur, éclairs noirs et
 *   rouges dessinés à la réception d'un HakiBoltPayload (HakiLightning) ;
 * - Vision du futur (joueur local) : trajectoires des projectiles qui arrivent (points rouges), silhouettes fantômes
 *   à la position probable des ennemis qui bougent ;
 * - effets d'écran reçus du serveur : esquive parfaite (léger ralenti visuel), pression des Rois subie, clash proche.
 */
public final class HakiClientFx {
	private static final DustParticleOptions TRAJECTORY = new DustParticleOptions(0xFF2030, 0.6F);
	/** Durée (ticks) du voile noir cramoisi à l'ouverture du Haki des Rois. */
	static final int KING_OPEN = 10;
	static int perfectTicks;
	static int pressureTicks;
	static int clashTicks;
	/** Haki des Rois du joueur local : ticks restants du voile d'ouverture, ticks depuis l'ouverture, voile des bords (0..1). */
	static int kingOpenTicks;
	static int kingHoldAge;
	static float kingVeil;
	private static boolean kingWasHeld;

	private HakiClientFx() {}

	public static void init() {
		ClientPlayNetworking.registerGlobalReceiver(HakiEventPayload.TYPE, (payload, context) -> {
			Minecraft mc = context.client();
			switch (payload.kind()) {
				case HakiEventPayload.PERFECT_DODGE -> {
					perfectTicks = 12;
					if (mc.player != null) {
						mc.player.playSound(SoundEvents.ILLUSIONER_MIRROR_MOVE, 0.7F, 1.6F);
					}
				}
				case HakiEventPayload.PRESSURE -> pressureTicks = 18 + 6 * payload.strength();
				case HakiEventPayload.CLASH -> clashTicks = 10;
				default -> {
				}
			}
		});
		ClientPlayNetworking.registerGlobalReceiver(HakiBoltPayload.TYPE, (payload, context) -> HakiLightning.spawn(context.client(), payload));
		ClientTickEvents.END_CLIENT_TICK.register(HakiClientFx::tick);
	}

	private static void tick(Minecraft mc) {
		if (perfectTicks > 0) {
			perfectTicks--;
		}
		if (pressureTicks > 0) {
			pressureTicks--;
		}
		if (clashTicks > 0) {
			clashTicks--;
		}
		kingScreen(mc);
		ClientLevel level = mc.level;
		if (level == null || mc.player == null || mc.isPaused()) {
			return;
		}
		RandomSource r = level.getRandom();
		for (AbstractClientPlayer p : level.players()) {
			if (p.distanceToSqr(mc.player) > 64 * 64 || p.isInvisible()) {
				continue;
			}
			Integer f = p.getAttached(ModAttachments.HAKI_FLAGS);
			if (f == null || (f & (8 | 16)) == 0) {
				continue;   // imprégnation ou Haki des Rois maintenu : éclairs autour des mains
			}
			if ((f & 16) != 0) {
				aura(mc, level, p, r);
			}
			float charge = p == mc.player ? 1.0F - p.getAttackStrengthScale(0.0F) : 0.3F;
			for (boolean right : new boolean[] {true, false}) {
				Vec3 h = hand(p, right);
				int n = 1 + (int) (charge * 3);
				for (int i = 0; i < n; i++) {
					level.addParticle(ModParticles.HAKI_AURA, h.x + (r.nextDouble() - 0.5) * 0.4, h.y + (r.nextDouble() - 0.5) * 0.6,
							h.z + (r.nextDouble() - 0.5) * 0.4, 0, 0, 0);
				}
				if (r.nextFloat() < 0.25F + charge * 0.5F) {
					level.addParticle(ModParticles.HAKI_ARC, h.x, h.y + 0.1, h.z, 0, 0.01, 0);
				}
			}
			ItemStack main = p.getMainHandItem();
			if ((main.is(ModItems.SHISUI) || main.is(ModItems.WADO_ICHIMONJI) || main.is(ModItems.SANDAI_KITETSU) || main.is(ModItems.YORU)
					|| main.is(ModItems.YUBASHIRI) || main.is(ModItems.ENMA) || main.is(ModItems.AME_NO_HABAKIRI)
					|| main.is(ModItems.YAKUZA_KASEN) || main.is(ModItems.SHIGURE) || main.is(ModItems.KIRIBACHI)
					|| main.is(ModItems.KIKOKU) || main.is(ModItems.FUNKFREED) || main.is(ModItems.GRYPHON) || main.is(ModItems.MOGURA) || main.is(ModItems.CLOUD_SWORD) || main.is(ModItems.SABRE_FORGE)) && r.nextFloat() < 0.7F) {
				Vec3 h = hand(p, true);
				Vec3 along = p.getLookAngle().scale(0.25 + r.nextDouble() * 0.6);
				level.addParticle(r.nextBoolean() ? ModParticles.HAKI_AURA : ModParticles.HAKI_ARC, h.x + along.x, h.y + along.y + 0.15,
						h.z + along.z, 0, 0, 0);
			}
		}
		future(mc, level, r);
	}

	/**
	 * Écran du lanceur du Haki des Rois : voile noir cramoisi bref à l'ouverture (front montant du drapeau), puis bords
	 * sombres qui crépitent tant que la touche est tenue ; ils s'estompent en douceur au relâchement (dessin : HakiHud).
	 */
	private static void kingScreen(Minecraft mc) {
		Integer f = mc.player == null ? null : mc.player.getAttached(ModAttachments.HAKI_FLAGS);
		boolean held = f != null && (f & 16) != 0;
		if (held && !kingWasHeld) {
			kingOpenTicks = KING_OPEN;
			kingHoldAge = 0;
		} else if (held) {
			kingHoldAge++;
		}
		kingWasHeld = held;
		if (kingOpenTicks > 0) {
			kingOpenTicks--;
		}
		kingVeil += ((held ? 1.0F : 0.0F) - kingVeil) * (held ? 0.35F : 0.14F);
		if (!held && kingVeil < 0.02F) {
			kingVeil = 0.0F;
		}
	}

	/**
	 * Haki des Rois maintenu : aura de flammes sombres (cœur noir, liseré rouge) qui montent le long du corps, arcs noirs
	 * et rouges qui claquent autour du torse, braises sombres aspirées du sol. Créée à la position actuelle du joueur à
	 * chaque tick : elle le suit. En 1re personne, rien n'est créé sur le corps du joueur local (ce serait collé à sa
	 * caméra) : il a le voile d'écran à la place.
	 */
	private static void aura(Minecraft mc, ClientLevel level, AbstractClientPlayer p, RandomSource r) {
		boolean self = p == mc.player && mc.options.getCameraType().isFirstPerson();
		double k = p.getBbHeight() / 1.8;
		Vec3 v = p.getDeltaMovement();
		if (!self) {
			for (int i = 0; i < 5; i++) {
				double a = r.nextDouble() * Math.PI * 2;
				double rad = (0.30 + r.nextDouble() * 0.22) * k;
				// la silhouette brûle des pieds aux épaules : une flamme sur trois naît en haut du corps
				double h = (r.nextInt(3) == 0 ? 1.05 + r.nextDouble() * 0.7 : r.nextDouble() * 1.15) * k;
				level.addParticle(ModParticles.HAKI_FLAME, p.getX() + Math.cos(a) * rad, p.getY() + h, p.getZ() + Math.sin(a) * rad,
						v.x * 0.6 + Math.cos(a) * 0.012, 0.05 + r.nextDouble() * 0.06, v.z * 0.6 + Math.sin(a) * 0.012);
			}
			if (r.nextBoolean()) {
				level.addParticle(ModParticles.HAKI_ARC, p.getX() + (r.nextDouble() - 0.5) * 1.1 * k, p.getY() + (0.3 + r.nextDouble() * 1.7) * k,
						p.getZ() + (r.nextDouble() - 0.5) * 1.1 * k, 0, 0, 0);
			}
		}
		for (int i = 0; i < 2; i++) {
			double a = r.nextDouble() * Math.PI * 2, d = 0.7 + r.nextDouble() * 1.6;
			level.addParticle(ModParticles.HAKI_DARK, p.getX() + Math.cos(a) * d, p.getY() + 0.05 + r.nextDouble() * 0.3, p.getZ() + Math.sin(a) * d,
					0, 0.07 + r.nextDouble() * 0.07, 0);
		}
	}

	/** Vision du futur : ce qui va arriver. */
	private static void future(Minecraft mc, ClientLevel level, RandomSource r) {
		Integer f = mc.player.getAttached(ModAttachments.HAKI_FLAGS);
		if (f == null || (f & 4) == 0 || level.getGameTime() % 2 != 0) {
			return;
		}
		Vec3 me = mc.player.position().add(0, 1, 0);
		AABB box = mc.player.getBoundingBox().inflate(32);
		for (Entity e : level.getEntities(mc.player, box)) {
			if (e instanceof Projectile pr) {
				Vec3 v = pr.getDeltaMovement();
				if (v.lengthSqr() < 0.09 || v.dot(me.subtract(pr.position())) <= 0) {
					continue;   // immobile ou qui s'éloigne
				}
				for (int k = 1; k <= 8; k++) {
					Vec3 q = pr.position().add(v.scale(k * 1.5)).add(0, -0.03 * k * k, 0);
					level.addParticle(TRAJECTORY, q.x, q.y, q.z, 0, 0, 0);
				}
			} else if (e instanceof Monster m && level.getGameTime() % 10 == 0 && m.distanceToSqr(mc.player) < 20 * 20) {
				Vec3 v = m.getDeltaMovement().multiply(1, 0, 1);
				if (v.lengthSqr() > 0.002) {
					Vec3 q = m.position().add(v.scale(10));
					level.addParticle(ModParticles.HAKI_GHOST, q.x, q.y + m.getBbHeight() * 0.5, q.z, 0, 0, 0);
				}
			}
		}
	}

	/** Position approximative de la main (bras le long du corps), calculée comme le modèle du joueur. */
	static Vec3 hand(LivingEntity p, boolean right) {
		double yaw = Math.toRadians(p.yBodyRot);
		Vec3 side = new Vec3(-Math.cos(yaw), 0, -Math.sin(yaw)).scale(right ? 0.36 : -0.36);
		double k = p.getBbHeight() / 1.8;
		return p.position().add(side).add(0, 0.78 * k - (p.isCrouching() ? 0.3 : 0.0), 0)
				.add(p.getLookAngle().multiply(1, 0, 1).scale(0.12));
	}
}
