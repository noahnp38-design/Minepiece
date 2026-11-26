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

/**
 * Invulnérabilité des fruits Logia : les attaques physiques ordinaires (coups de poing, coups d'arme, flèches, tridents...)
 * traversent le corps sans dégâts.
 * Touchent quand même le Logia :
 * - les attaques de fruits du démon (techniques d'un joueur portées hors d'un coup au corps à corps, projectiles créés par
 *   le mod : boules de feu, éclairs, rochers...) ;
 * - les coups portés avec le Haki de l'Armement (poings durcis, sabres recouverts) ;
 * - les dégâts qui ignorent tout (vide, /kill), et tout si la Malédiction du Démon scelle le fruit.
 */
public final class LogiaProtection {
	private LogiaProtection() {}

	public static void init() {
		// Renvoie false pour annuler les dégâts.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> !blocks(entity, source));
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
