package minepiece.noah.ability.mera;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.Set;

import minepiece.noah.MinePiece;
import minepiece.noah.network.MeraFxPayload;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;

/**
 * Soleil du Dai Enkai : Entei. Le serveur ne fait plus que décrire l'état du soleil (position, taille, charge, vol) ;
 * il est entièrement dessiné côté client par client/mera/EnteiSun (MeraFxPayload ENTEI_SUN / ENTEI_LAUNCH / ENTEI_END) :
 * sphère lisse de plasma animé, cœur blanc incandescent, couronne et langues de feu, halos ; pendant la charge, spirale
 * d'anneaux de feu au sol autour du lanceur et flammes qui montent en tourbillon jusqu'à sa main ; traînée de comète en
 * vol ; grande explosion à l'impact. (L'ancienne version empilait des entités d'affichage : sphère de voxels.)
 *
 * L'interface reste la même (create / update / launchFlash / burst / remove) : la charge, le projectile, les dégâts et
 * les clashs (Entei) n'ont pas changé. Un bloc de lumière invisible suit toujours la boule.
 */
final class FireballVisual implements ActiveEffect {
	/** Éclairer l'environnement avec un bloc de lumière qui suit la boule. */
	private static final boolean DYNAMIC_LIGHT = true;
	/** Fréquence d'envoi de l'état aux clients (ticks) : le client interpole entre deux envois. */
	private static final int SEND_EVERY = 2;
	/** Portée d'envoi (multiplie MeraConfig.fxRange) : le soleil se voit de très loin. */
	private static final double RANGE = 2.5;
	/** La boule est dessinée ~1,2 x plus grande que sa hitbox. */
	private static final double VISUAL = 1.2;
	/** Tag des anciennes entités d'affichage (nettoyage des mondes créés avec l'ancienne version). */
	private static final String TAG = "minepiece_fx";

	private static final Set<FireballVisual> ALL = new HashSet<>();

	private final ServerLevel level;
	private final int id = MeraNet.newId();
	/** Lanceur (spirale au sol, flammes jusqu'à sa main) ; null pour une boule lancée directement (boss, test). */
	private final Entity owner;
	private Vec3 center;
	private Vec3 sentPos;
	/** Âge au dernier envoi : la vitesse envoyée est le déplacement depuis cet envoi divisé par le temps écoulé. */
	private int sentAge;
	private double radius;
	private double intensity;
	private int age;
	private boolean flying;
	private boolean burst;
	private int burstAge;
	private boolean removed;
	private BlockPos lightPos;

	private FireballVisual(ServerLevel level, Vec3 center, double radius, Entity owner) {
		this.level = level;
		this.center = center;
		this.sentPos = center;
		this.radius = radius;
		this.owner = owner;
	}

	/** Boule sans lanceur (lancée tout de suite). */
	static FireballVisual create(ServerLevel level, Vec3 center, double radius) {
		return create(level, center, radius, null);
	}

	/** Le soleil apparaît au-dessus du lanceur (la spirale de feu s'allume à ses pieds). */
	static FireballVisual create(ServerLevel level, Vec3 center, double radius, Entity owner) {
		FireballVisual v = new FireballVisual(level, center, radius, owner);
		ALL.add(v);
		v.send();
		return v;
	}

	// ---------------------------------------------------------------- cycle de vie

	/** Chaque tick, pendant la charge puis pendant le vol : suit la position, grossit, devient plus intense. */
	void update(Vec3 c, double r, double intensity) {
		if (removed || burst) {
			return;
		}
		this.center = c;
		this.radius = r;
		this.intensity = intensity;
		age++;
		if (age % SEND_EVERY == 0) {
			send();
			updateLight(c);
		}
	}

	/** Au lancement : le soleil part (éclair, traînée de comète côté client). */
	void launchFlash(Vec3 direction) {
		if (removed) {
			return;
		}
		flying = true;
		FireFx.launch(level, center, radius);
		Vec3 d = direction.lengthSqr() > 1.0E-6 ? direction.normalize() : new Vec3(0, 0, 1);
		MeraNet.send(level, RANGE, MeraFxPayload.ENTEI_LAUNCH, id, center, d, radius * VISUAL, intensity, ownerId(), age);
		send();
	}

	/** À l'impact : grande explosion côté client ; la lumière reste encore un instant. */
	void burst(Vec3 at, double blastRadius) {
		if (removed || burst) {
			return;
		}
		burst = true;
		burstAge = 0;
		center = at;
		FireFx.burst(level, at, blastRadius);
		MeraNet.send(level, RANGE * 1.5, MeraFxPayload.ENTEI_END, id, at, Vec3.ZERO, blastRadius, 1.0, ownerId(), (int) Math.round(intensity * 100));
		forceLight(at);
		MeraAbilities.schedule(this);
	}

	/** Après l'explosion : la lumière s'éteint au bout de quelques ticks. */
	@Override
	public boolean tick(MinecraftServer server) {
		if (removed || !burst) {
			return false;
		}
		if (++burstAge >= 12) {
			remove();
			return false;
		}
		return true;
	}

	/** Fin sans explosion (charge annulée, clash perdu...) : le soleil s'éteint côté client. Peut être appelé plusieurs fois. */
	void remove() {
		if (removed) {
			return;
		}
		removed = true;
		if (!burst) {
			MeraNet.send(level, RANGE, MeraFxPayload.ENTEI_END, id, center, Vec3.ZERO, radius, 0.0, ownerId(), 0);
		}
		clearLight();
		ALL.remove(this);
	}

	/** Arrêt du serveur : rien ne doit rester dans le monde sauvegardé. */
	static void cleanupAll() {
		for (FireballVisual v : new ArrayList<>(ALL)) {
			v.remove();
		}
	}

	/** Démarrage : supprime d'éventuelles entités d'affichage laissées par l'ancienne version (zones chargées). */
	static void killStray(MinecraftServer server) {
		try {
			server.getCommands().performPrefixedCommand(server.createCommandSourceStack().withSuppressedOutput(), "kill @e[tag=" + TAG + "]");
		} catch (Exception e) {
			MinePiece.LOGGER.warn("Nettoyage des effets de feu impossible : {}", e.toString());
		}
	}

	// ---------------------------------------------------------------- envoi

	private int ownerId() {
		return owner == null ? -1 : owner.getId();
	}

	/**
	 * État du soleil. Pendant la charge : v = position RELATIVE aux pieds du lanceur (le client la recolle au lanceur
	 * interpolé : aucun retard quand il bouge). En vol : v = vitesse (blocs / tick), le client extrapole entre deux envois.
	 *   a = rayon dessiné, b = charge (0..1), ticks = âge * 2 + (1 si en vol).
	 */
	private void send() {
		Vec3 v;
		if (!flying && owner != null) {
			v = center.subtract(owner.position());
		} else {
			v = center.subtract(sentPos).scale(1.0 / Math.max(1, age - sentAge));   // l'envoi du lancement n'est pas sur le rythme de 2 ticks
		}
		sentPos = center;
		sentAge = age;
		MeraNet.send(level, RANGE, MeraFxPayload.ENTEI_SUN, id, center, v, radius * VISUAL, intensity, ownerId(), age * 2 + (flying ? 1 : 0));
	}

	// ---------------------------------------------------------------- lumière

	private void updateLight(Vec3 c) {
		if (!DYNAMIC_LIGHT) {
			return;
		}
		BlockPos p = BlockPos.containing(c);
		if (p.equals(lightPos)) {
			return;
		}
		clearLight();
		placeLight(p);
	}

	private void forceLight(Vec3 c) {
		if (DYNAMIC_LIGHT && !BlockPos.containing(c).equals(lightPos)) {
			clearLight();
			placeLight(BlockPos.containing(c));
		}
	}

	/** Bloc de lumière invisible, posé uniquement dans l'air (ne détruit jamais rien). */
	private void placeLight(BlockPos p) {
		if (level.isLoaded(p) && level.getBlockState(p).isAir()) {
			level.setBlock(p, Blocks.LIGHT.defaultBlockState().setValue(net.minecraft.world.level.block.LightBlock.LEVEL, 15), 3);
			lightPos = p;
		}
	}

	private void clearLight() {
		if (lightPos != null && level.isLoaded(lightPos) && level.getBlockState(lightPos).is(Blocks.LIGHT)) {
			level.setBlock(lightPos, Blocks.AIR.defaultBlockState(), 3);
		}
		lightPos = null;
	}
}
