package minepiece.noah.ability;

import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;

/**
 * Invulnérabilité des fruits Logia : les attaques physiques ordinaires (coups de poing, coups d'arme, flèches, tridents...)
 * traversent le corps sans dégâts.
 * Touchent quand même le Logia :
 * - les attaques de fruits du démon (techniques d'un joueur portées hors d'un coup au corps à corps, projectiles créés par
 *   le mod : boules de feu, éclairs, rochers...) ;
 * - les coups portés avec le Haki de l'Armement (poings durcis, sabres recouverts) ;
 * - les dégâts qui ignorent tout (vide, /kill), et tout si la Malédiction du Démon scelle le fruit.
 * Les projectiles de Minecraft (flèches, tridents, boules de neige...) et les balles des Marines ne s'arrêtent pas sur un
 * Logia : ils le TRAVERSENT et continuent leur route (voir passesThrough, ProjectileLogiaMixin, MarineGunnerEntity).
 * Quand un coup ou un projectile traverse son corps, la partie touchée se change en l'élément du fruit puis se reforme
 * (MokuLogia) : fumée (Moku), flammes (Mera), foudre (Goro), glace (Hie).
 */
public final class LogiaProtection {
	private LogiaProtection() {}

	public static void init() {
		// Renvoie false pour annuler les dégâts.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (!blocks(entity, source)) {
				return true;
			}
			// le coup traverse le corps : la partie touchée se change en l'élément du fruit puis se reforme (MokuLogia ; pour le
			// Moku Moku no Mi, c'est MokuAbilities qui l'a déjà lancé, juste avant)
			if (entity instanceof ServerPlayer p && p.getAttached(ModAttachments.FRUIT) != DevilFruit.MOKU_MOKU_NO_MI
					&& p.level() instanceof ServerLevel level) {
				minepiece.noah.ability.moku.MokuLogia.hit(p, level, source);
			}
			return false;
		});
	}

	/**
	 * Vrai si ce projectile traverse ce joueur sans le toucher : Logia (fruit non scellé par la Malédiction du Démon) et
	 * projectile de Minecraft (les projectiles du mod sont des attaques de fruit : eux touchent le Logia).
	 * Côté client, seul le fruit du joueur local est connu : le serveur décide.
	 */
	public static boolean passesThrough(Entity target, Entity projectile) {
		if (!(target instanceof Player p)) {
			return false;
		}
		DevilFruit fruit = p.getAttached(ModAttachments.FRUIT);
		if (fruit == null || !fruit.isLogia()) {
			return false;
		}
		if (p instanceof ServerPlayer sp && DemonCurse.isSuppressed(sp)) {
			return false;
		}
		return projectile.getClass().getName().startsWith("net.minecraft.");
	}

	/**
	 * Un projectile traverse le corps du Logia en "at", dans la direction "dir" : la partie touchée se change en l'élément
	 * du fruit — fumée (Moku), flammes (Mera), foudre (Goro), glace (Hie) — puis se reforme (voir MokuLogia).
	 */
	public static void passThrough(ServerPlayer p, Vec3 at, Vec3 dir) {
		minepiece.noah.ability.moku.MokuLogia.passThrough(p, at, dir);
	}

	/**
	 * Point d'impact et direction d'un coup : position du projectile, ou visée de l'attaquant (un peu sous ses yeux) ;
	 * direction horizontale de l'attaquant vers le joueur. Renvoie {point, direction}.
	 */
	public static Vec3[] impact(ServerPlayer p, DamageSource source) {
		double h = p.getBbHeight();
		Entity direct = source.getDirectEntity();
		Entity attacker = source.getEntity();
		double y;
		Vec3 from;
		if (direct != null && !(direct instanceof LivingEntity)) {
			y = direct.getY() + direct.getBbHeight() * 0.5;
			from = direct.position().subtract(direct.getDeltaMovement().scale(3.0));
		} else if (attacker != null) {
			y = attacker.getEyeY() - 0.35 * attacker.getBbHeight() / 1.8;
			from = attacker.position();
		} else {
			y = p.getY() + h * 0.6;
			from = p.position().add(p.getLookAngle());
		}
		y = Math.max(p.getY() + 0.1, Math.min(p.getY() + h - 0.05, y));
		Vec3 dir = p.position().subtract(from).multiply(1, 0, 1);
		dir = dir.lengthSqr() < 1.0E-4 ? p.getLookAngle().multiply(1, 0, 1).scale(-1) : dir.normalize();
		return new Vec3[] {new Vec3(p.getX(), y, p.getZ()).subtract(dir.scale(0.2)), dir};
	}

	/** Vrai si ce joueur Logia ignore ces dégâts. */
	public static boolean blocks(LivingEntity entity, DamageSource source) {
		if (!(entity instanceof ServerPlayer player)) {
			return false;
		}
		DevilFruit fruit = player.getAttached(ModAttachments.FRUIT);
		if (fruit == null || !fruit.isLogia()) {
			return false;
		}
		// Malédiction du Démon : le corps n'est plus que chair, l'invulnérabilité Logia est scellée avec le reste.
		if (DemonCurse.isSuppressed(player)) {
			return false;
		}
		// Le vide, /kill, etc. passent toujours.
		if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
			return false;
		}
		boolean physical = source.is(DamageTypeTags.IS_PROJECTILE) || source.getDirectEntity() instanceof LivingEntity;
		if (!physical || isFruitAttack(source)) {
			return false;
		}
		// Haki de l'Armement : le coup touche le corps réel du Logia (pour ce coup seulement, l'effet Logia reste).
		return !minepiece.noah.haki.Busoshoku.piercesLogia(entity, source);
	}

	/**
	 * Attaque de fruit du démon : technique d'un joueur (dégâts « attaque du joueur » infligés hors d'un vrai coup au
	 * corps à corps) ou projectile du mod (les projectiles vanilla — flèches, tridents, boules de neige — restent physiques).
	 */
	public static boolean isFruitAttack(DamageSource source) {
		Entity direct = source.getDirectEntity();
		if (direct instanceof Player p && source.getEntity() == p) {
			return !minepiece.noah.haki.Busoshoku.isMeleeInProgress(p);
		}
		return source.is(DamageTypeTags.IS_PROJECTILE) && direct != null && !direct.getClass().getName().startsWith("net.minecraft.");
	}
}
