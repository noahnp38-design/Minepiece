package minepiece.noah.ability.gomu;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

import minepiece.noah.ability.DemonCurse;
import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.data.DevilFruit;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.haki.HakiData;
import net.fabricmc.fabric.api.entity.event.v1.ServerEntityLevelChangeEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerPlayerEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundSetEntityMotionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/**
 * Gomu Gomu no Mi (fruit du Caoutchouc, Paramécia, Monkey D. Luffy) : point d'entrée serveur. Le serveur est seul juge des
 * collisions, des dégâts, des déplacements et des recharges ; les clients dessinent les bras élastiques
 * (client/gomu/arm), calés sur les durées et les points d'impact envoyés ici (GomuFxPayload).
 *  W Pistol   : le bras droit recule, puis le poing file vers le viseur. Collision CONTINUE : à chaque tick, le trajet du
 *               poing depuis le tick précédent est testé (blocs puis créatures) ; il s'arrête au premier obstacle, frappe
 *               une seule fois, puis le bras se rétracte et rebondit ;
 *  X Gatling  : rafale de 2,5 s (10 coups par seconde en alternant les bras) dans un cône devant le joueur, jamais à
 *               travers un mur ; dégâts répartis sur toute la rafale, presque sans recul (la cible reste dedans) ;
 *               relâcher X l'arrête plus tôt ;
 *  C Bazooka  : les deux bras s'étirent derrière le joueur, restent sous tension, puis les deux paumes jaillissent vers le
 *               viseur (collision continue) : gros dégâts et très forte projection autour de l'impact ;
 *  V Rocket   : les mains s'accrochent au bloc solide visé (35 blocs), les bras se tendent, puis le joueur est tiré de plus
 *               en plus vite vers le point d'accroche ; il garde une partie de son élan quand les mains lâchent. Pas de
 *               bloc valide : la technique est annulée (pas de recharge).
 * Réglages : GomuConfig (config/minepiece-gomu.json).
 * B : Gear Second (et retour à la forme de base). Passage animé de 2 s, vu de tous : la pose de Luffy (jambes écartées,
 *     genoux pliés, torse penché, poing droit contre le sol, main gauche sur le genou, tête baissée), les jambes pompent,
 *     la peau s'échauffe, la pression monte puis se libère (onde de pression au sol, grande bouffée de vapeur blanche), il
 *     relève la tête et se redresse, fumant. Sons : cœur qui accélère, montée en pression, vapeur, onde de choc.
 *     Gears 3 et 4 : pas encore actifs (GEARS_ENABLED).
 * Passif : corps en caoutchouc, insensible aux chutes et à la foudre.
 * Haki de l'Armement (touche J) : bras noirs (peau durcie de BusoVisual), dégâts x 1,25 (x 1,15 de plus avec le Haki des
 * Rois) et éclats noirs aux impacts.
 */
public final class GomuAbilities {
	// ------------------------------------------------------------------ actions (partagées avec le client)
	public static final int ACT_NONE = 0, ACT_PISTOL = 1, ACT_GATLING = 2, ACT_BAZOOKA = 3, ACT_ROCKET = 4;
	/** Gear Second, touche V : Red Hawk (poing enflammé). Les Jet Pistol / Rafale / Bazooka gardent ACT_PISTOL / GATLING / BAZOOKA. */
	public static final int ACT_RED_HAWK = 5;
	/**
	 * Gears 2 à 4 (touche B) : PAS ENCORE ACTIFS. Seule la forme de base (Gear 1) est terminée ; le reste (réglages, poses,
	 * peau, logos gomu_jet / gomu_gigant / gomu_kong) est prêt mais sera repris à part, à la demande du joueur.
	 */
	public static final boolean GEARS_ENABLED = false;
	public static final int BASE = 0, SECOND = 1, THIRD = 2, FOURTH = 3;
	/**
	 * Passage en Gear Second (ticks depuis l'appui sur B, 2 s), partagé avec le client (pose, peau, vapeur, caméra) :
	 *  phase 1 (0 - G2_POSE)            : il prend la pose, poussière à ses pieds ;
	 *  phase 2 (G2_POSE - G2_PRESSURE)  : les jambes pompent (G2_PUMPS), le corps chauffe, la vapeur apparaît ;
	 *  phase 3 (G2_PRESSURE - G2_RISE)  : la pression monte puis se libère à G2_RELEASE (onde au sol, grande bouffée) ;
	 *  phase 4 (G2_RISE - G2_TRANSFORM) : il relève la tête et se redresse ; le Gear Second est actif.
	 * Pendant ce temps le joueur reste sur place et ne peut pas lancer de technique.
	 */
	public static final int G2_POSE = 10, G2_PRESSURE = 26, G2_RELEASE = 27, G2_RISE = 34, G2_TRANSFORM = 40;
	public static final int[] G2_PUMPS = {12, 16, 20, 24};
	/** Battements de cœur du passage : de plus en plus rapprochés. */
	static final int[] G2_HEARTS = {0, 8, 14, 19, 23, 26};
	public static final String[] GEAR_NAMES = {"Base", "Gear Second", "Gear Third", "Gear Fourth"};

	/** Noms des techniques selon le Gear (ligne) et la touche W / X / C / V (colonne). */
	public static final String[][] NAMES = {
			{"Gomu Gomu no Pistol", "Gomu Gomu no Gatling", "Gomu Gomu no Bazooka", "Gomu Gomu no Rocket"},
			{"Gomu Gomu no Jet Pistol", "Gomu Gomu no Jet Rafale", "Gomu Gomu no Jet Bazooka", "Gomu Gomu no Red Hawk"},
			{"Gomu Gomu no Gigant Pistol", "Gomu Gomu no Elephant Gatling", "Gomu Gomu no Grizzly Magnum", "Gomu Gomu no Gigant Stamp"},
			{"Gomu Gomu no Kong Gun", "Gomu Gomu no Kong Organ", "Gomu Gomu no Leo Bazooka", "Gomu Gomu no Rhino Schneider"}};

	// ------------------------------------------------------------------ selon le Gear (index = Gear ; pour plus tard)
	/** Taille du poing et largeur des bras dessinés (1 = normal). */
	public static final float[] GEAR_FIST = {1.0F, 1.0F, 5.0F, 1.8F};
	public static final float[] GEAR_ARM = {1.0F, 1.0F, 2.0F, 1.5F};
	/** Multiplicateur des dégâts et des recharges. */
	static final double[] GEAR_POWER = {1.0, 1.3, 2.2, 2.6};
	static final double[] GEAR_COOLDOWN = {1.0, 0.7, 1.4, 0.9};
	/** Gear Fourth : durée maximale, épuisement, délai avant le prochain Gear Fourth. */
	public static final int G4_MAX = 900, G4_TIRED = 300, G4_LOCK = 1200;

	/** Le poing reste sur la cible ce nombre de ticks avant la rétractation (Pistol, Bazooka, Red Hawk) ; le client fait pareil. */
	public static final int PISTOL_HOLD = 1, BAZOOKA_HOLD = 2, RED_HAWK_HOLD = 2;
	/** Rayon du poing (Pistol) et des deux paumes (Bazooka) pour la collision continue. */
	static final double PISTOL_RADIUS = 0.3, BAZOOKA_SWEEP_RADIUS = 0.7;

	/** Épaule (côté, hauteur au-dessus des pieds) : même calcul que le dessin des bras côté client. */
	public static final double SHOULDER_SIDE = 0.33, SHOULDER_Y = 1.3;

	private static final double FX_RANGE = 160.0;
	private static final double POWER_PER_LEVEL = 0.02, MAX_POWER_BONUS = 1.0;
	private static final double HAKI_MULTIPLIER = 1.25, KING_MULTIPLIER = 1.15;
	private static final DustParticleOptions HAKI_BLACK = new DustParticleOptions(0x120C16, 1.4F);
	private static final DustParticleOptions HAKI_VIOLET = new DustParticleOptions(0x7A4ADC, 1.1F);
	private static final DustParticleOptions HAKI_RED = new DustParticleOptions(0xC0122E, 1.2F);

	/** Technique en cours (une seule à la fois), par joueur. */
	private static final Map<UUID, Act> ACTIVE = new HashMap<>();
	/** Gear en cours, par joueur (absent = base). */
	private static final Map<UUID, Gear> GEARS = new HashMap<>();
	/** Gear Fourth interdit jusqu'à ce temps de jeu (après l'épuisement). */
	private static final Map<UUID, Long> G4_LOCKED = new HashMap<>();
	/** Joueurs projetés par le Rocket : pas de dégâts de chute jusqu'à l'atterrissage (le caoutchouc les évite déjà). */
	private static final Set<UUID> FLYING = new HashSet<>();

	private record Gear(int gear, long since) {}

	private GomuAbilities() {}

	public static void init() {
		PayloadTypeRegistry.clientboundPlay().register(GomuFxPayload.TYPE, GomuFxPayload.CODEC);
		GomuConfig.get();
		ServerTickEvents.END_SERVER_TICK.register(GomuAbilities::tick);
		// Corps en caoutchouc : les chutes rebondissent, la foudre ne passe pas.
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer p && isGomu(p) && !DemonCurse.isSuppressed(p)) {
				return !(source.is(DamageTypeTags.IS_FALL) || source.is(DamageTypes.LIGHTNING_BOLT));
			}
			return true;
		});
		ServerPlayerEvents.AFTER_RESPAWN.register((oldPlayer, newPlayer, alive) -> forget(newPlayer));
		ServerLivingEntityEvents.AFTER_DEATH.register((entity, source) -> {
			if (entity instanceof ServerPlayer p) {
				forget(p);
			}
		});
		// changement de dimension : la technique s'arrête net (les clients effacent aussi leurs bras)
		ServerEntityLevelChangeEvents.AFTER_PLAYER_CHANGE_LEVEL.register((player, origin, destination) -> forget(player));
	}

	static boolean isGomu(Entity e) {
		return e instanceof Player p && p.getAttached(ModAttachments.FRUIT) == DevilFruit.GOMU_GOMU_NO_MI;
	}

	/** Gear du joueur (0 base, 1 Second, 2 Third, 3 Fourth). */
	public static int gear(ServerPlayer p) {
		Gear g = GEARS.get(p.getUUID());
		return g == null ? BASE : g.gear();
	}

	/** Pour les tests : action en cours du joueur (ACT_*). */
	public static int action(ServerPlayer p) {
		Act a = ACTIVE.get(p.getUUID());
		return a == null ? ACT_NONE : a.action();
	}

	/** Maintien du poing sur la cible (ticks) d'une technique à un coup (Pistol, Red Hawk, Bazooka), 0 sinon. */
	public static int hold(int action) {
		return switch (action) {
			case ACT_PISTOL -> PISTOL_HOLD;
			case ACT_RED_HAWK -> RED_HAWK_HOLD;
			case ACT_BAZOOKA -> BAZOOKA_HOLD;
			default -> 0;
		};
	}

	/** Technique d'un seul bras (le droit) : Pistol, Jet Pistol, Red Hawk. */
	public static boolean oneArm(int action) {
		return action == ACT_PISTOL || action == ACT_RED_HAWK;
	}

	/** Nom de la technique n° slot dans le Gear actuel du joueur (messages, HUD). */
	public static String name(ServerPlayer p, int slot) {
		return NAMES[gear(p)][Mth.clamp(slot, 0, 3)];
	}

	// ================================================================== tick

	private static void tick(MinecraftServer server) {
		if (!server.tickRateManager().runsNormally()) {
			return;   // monde figé (/tick freeze) : les techniques aussi
		}
		if (!ACTIVE.isEmpty()) {
			Iterator<Map.Entry<UUID, Act>> it = ACTIVE.entrySet().iterator();
			while (it.hasNext()) {
				Act a = it.next().getValue();
				ServerPlayer p = a.player;
				if (p == null || p.isRemoved() || !p.isAlive() || !isGomu(p) || !(p.level() instanceof ServerLevel level) || level != a.level) {
					it.remove();
					if (p != null && p.level() instanceof ServerLevel level) {
						a.finish(level, p);
						announceEnd(level, p, a);
					}
					continue;
				}
				boolean more = a.tick(level, p, a.age);
				a.age++;
				if (!more) {
					it.remove();
					announceEnd(level, p, a);
				}
			}
		}
		if (!FLYING.isEmpty()) {
			FLYING.removeIf(id -> {
				ServerPlayer p = server.getPlayerList().getPlayer(id);
				if (p == null) {
					return true;
				}
				p.resetFallDistance();
				return p.onGround() && !ACTIVE.containsKey(id);
			});
		}
		if (!GEARS.isEmpty()) {
			Iterator<Map.Entry<UUID, Gear>> it = GEARS.entrySet().iterator();
			while (it.hasNext()) {
				Map.Entry<UUID, Gear> en = it.next();
				ServerPlayer p = online(server, en.getKey());
				if (p == null || !p.isAlive() || !isGomu(p) || !(p.level() instanceof ServerLevel level)) {
					it.remove();
					continue;
				}
				if (DemonCurse.isSuppressed(p)) {
					it.remove();
					sendGear(level, p, BASE, true);
					continue;
				}
				Gear g = en.getValue();
				long age = level.getGameTime() - g.since();
				if (!tickGear(level, p, g.gear(), age)) {
					it.remove();
					sendGear(level, p, BASE, true);
					continue;
				}
				if (age % 20 == 0) {
					sendGear(level, p, g.gear(), false);   // rappel pour les joueurs qui arrivent à portée
				}
			}
		}
	}

	/** Joueur connecté, ou joueur simulé ajouté directement à un monde (FakePlayer) ; null s'il n'est nulle part. */
	private static ServerPlayer online(MinecraftServer server, UUID id) {
		ServerPlayer p = server.getPlayerList().getPlayer(id);
		if (p != null) {
			return p;
		}
		for (ServerLevel level : server.getAllLevels()) {
			if (level.getPlayerByUUID(id) instanceof ServerPlayer sp) {
				return sp;
			}
		}
		return null;
	}

	/** Effets permanents d'un Gear ; faux quand le Gear s'arrête tout seul (Gear Fourth à bout, plus de faim). */
	private static boolean tickGear(ServerLevel level, ServerPlayer p, int gear, long age) {
		switch (gear) {
			case SECOND -> {
				if (age < G2_TRANSFORM) {
					transformSecond(level, p, (int) age);
					return true;
				}
				p.addEffect(new MobEffectInstance(MobEffects.SPEED, 12, 1, false, false, false));
				p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 12, 0, false, false, false));
				p.causeFoodExhaustion(0.05F);   // le sang pompé à toute vitesse : ça creuse
				// (la vapeur blanche est dessinée par chaque client, à partir du corps animé)
				if (p.getFoodData().getFoodLevel() <= 2) {
					p.sendSystemMessage(Component.literal("§cGear Second : tu as trop faim, ton corps relâche la pression"), true);
					return false;
				}
			}
			case FOURTH -> {
				p.addEffect(new MobEffectInstance(MobEffects.SPEED, 12, 0, false, false, false));
				p.addEffect(new MobEffectInstance(MobEffects.JUMP_BOOST, 12, 2, false, false, false));
				p.addEffect(new MobEffectInstance(MobEffects.RESISTANCE, 12, 0, false, false, false));
				p.causeFoodExhaustion(0.08F);
				if (age >= G4_MAX) {
					exhaust(level, p);
					return false;
				}
				if (age == G4_MAX - 200) {
					p.sendSystemMessage(Component.literal("§6Gear Fourth : encore 10 s"), true);
				}
			}
			default -> {}
		}
		return true;
	}

	/**
	 * Passage en Gear Second, tick par tick (sons entendus de tous ; la pose, la peau et la vapeur sont dessinées par
	 * chaque client à partir du même temps) : battements de cœur qui accélèrent, coups sourds de la pression qui monte,
	 * sifflements de vapeur, puis à G2_RELEASE l'onde de choc et le souffle de la vapeur libérée.
	 * (Le joueur reste sur place : ses touches de déplacement sont bloquées chez lui, voir client GomuInputMixin.)
	 */
	private static void transformSecond(ServerLevel level, ServerPlayer p, int age) {
		Vec3 c = p.position();
		if (age == 0) {
			sound(level, c, SoundEvents.ARMOR_EQUIP_LEATHER, 0.8F, 0.75F);
		}
		for (int i = 0; i < G2_HEARTS.length; i++) {
			if (age == G2_HEARTS[i]) {
				sound(level, c, SoundEvents.WARDEN_HEARTBEAT, 1.1F + 0.18F * i, 0.9F + 0.09F * i);
			}
		}
		if (age == 11 || age == 17 || age == 22) {
			int k = age == 11 ? 0 : age == 17 ? 1 : 2;   // la pression monte : coups sourds de plus en plus aigus
			sound(level, c, SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.55F + 0.15F * k, 0.55F + 0.15F * k);
		}
		for (int i = 0; i < G2_PUMPS.length; i++) {
			if (age == G2_PUMPS[i]) {
				sound(level, c, SoundEvents.PISTON_EXTEND, 0.22F, 1.55F + 0.08F * i);
			}
		}
		if (age == 20 || age == 24) {
			sound(level, c, SoundEvents.FIRE_EXTINGUISH, age == 20 ? 0.3F : 0.5F, 1.75F);   // vapeur sous pression
		}
		if (age == G2_RELEASE) {
			sound(level, c, SoundEvents.WIND_CHARGE_BURST, 1.3F, 0.75F);
			sound(level, c, SoundEvents.GENERIC_EXPLODE, 0.45F, 1.6F);
			sound(level, c, SoundEvents.LAVA_EXTINGUISH, 1.0F, 0.9F);
			sound(level, c, SoundEvents.FIRE_EXTINGUISH, 1.3F, 0.75F);
			p.sendSystemMessage(Component.literal("§f§lGear Second !"), true);
		}
	}

	/**
	 * Particules vues des AUTRES joueurs seulement : collées au corps, elles boucheraient la vue de celui qui se transforme
	 * (sa vapeur à lui est dessinée par son client, devant et autour de sa vue).
	 */
	static void othersParticles(ServerLevel level, ServerPlayer p, net.minecraft.core.particles.ParticleOptions o, Vec3 at, int n, double dx, double dy,
			double dz, double speed) {
		for (ServerPlayer sp : level.players()) {
			if (sp != p) {
				level.sendParticles(sp, o, false, false, at.x, at.y, at.z, n, dx, dy, dz, speed);
			}
		}
	}

	/** Le joueur est-il en train de passer en Gear Second (accroupi, il pompe) ? */
	public static boolean transforming(ServerPlayer p) {
		Gear g = GEARS.get(p.getUUID());
		return g != null && g.gear() == SECOND && p.level().getGameTime() - g.since() < G2_TRANSFORM;
	}

	/** Fin du Gear Fourth : le corps se dégonfle, épuisé (lenteur, faiblesse), plus de Gear Fourth pendant un moment. */
	private static void exhaust(ServerLevel level, ServerPlayer p) {
		p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, G4_TIRED, 2, false, true, true));
		p.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, G4_TIRED, 1, false, true, true));
		p.addEffect(new MobEffectInstance(MobEffects.MINING_FATIGUE, G4_TIRED, 1, false, true, true));
		G4_LOCKED.put(p.getUUID(), level.getGameTime() + G4_LOCK);
		sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 1.2F, 0.6F);
		level.sendParticles(ParticleTypes.CLOUD, p.getX(), p.getY() + 1.0, p.getZ(), 40, 0.5, 0.8, 0.5, 0.06);
		p.sendSystemMessage(Component.literal("§cGear Fourth terminé : ton corps est épuisé"), true);
	}

	// ================================================================== touches

	/** B : Gear suivant (base -> Second -> Third -> Fourth -> base). Pas pendant une technique. */
	public static void cycleGear(ServerPlayer p) {
		if (!isGomu(p) || !(p.level() instanceof ServerLevel level) || !p.isAlive() || p.isSpectator()) {
			return;
		}
		if (DemonCurse.isSuppressed(p)) {
			p.sendSystemMessage(Component.literal("Ton fruit est scellé : pas de Gear."), true);
			return;
		}
		if (ACTIVE.containsKey(p.getUUID())) {
			return;
		}
		if (!GEARS_ENABLED) {
			// seul le Gear Second est prêt : B passe de la forme de base au Gear Second, et inversement
			setGear(level, p, gear(p) == BASE ? SECOND : BASE);
			return;
		}
		int next = (gear(p) + 1) % 4;
		long now = level.getGameTime();
		Long lock = G4_LOCKED.get(p.getUUID());
		if (next == FOURTH && lock != null && now < lock) {
			p.sendSystemMessage(Component.literal("§cGear Fourth : encore " + (lock - now + 19) / 20 + " s de repos"), false);
			next = BASE;
		}
		setGear(level, p, next);
	}

	/** Change de Gear (effets, sons, message, synchronisation). */
	public static void setGear(ServerLevel level, ServerPlayer p, int next) {
		int old = gear(p);
		if (next == BASE) {
			GEARS.remove(p.getUUID());
		} else {
			GEARS.put(p.getUUID(), new Gear(next, level.getGameTime()));
		}
		sendGear(level, p, next, true);
		Vec3 c = p.position().add(0, 1.0, 0);
		switch (next) {
			case SECOND -> {}   // la transformation (accroupi, pompes, vapeur, cri) se déroule dans tickGear, dès ce tick
			case THIRD -> {
				sound(level, c, SoundEvents.PLAYER_BREATH, 1.4F, 0.5F);
				sound(level, c, SoundEvents.BUCKET_FILL, 1.0F, 0.5F);
				p.sendSystemMessage(Component.literal("§eGear Third ! Bone Balloon"), true);
			}
			case FOURTH -> {
				sound(level, c, SoundEvents.FIRE_EXTINGUISH, 1.4F, 0.7F);
				sound(level, c, SoundEvents.WARDEN_HEARTBEAT, 2.0F, 0.8F);
				sound(level, c, SoundEvents.SLIME_JUMP, 1.4F, 0.5F);
				level.sendParticles(ParticleTypes.CLOUD, c.x, c.y + 0.3, c.z, 30, 0.5, 0.6, 0.5, 0.05);
				p.sendSystemMessage(Component.literal("§6Gear Fourth : Boundman !"), true);
			}
			default -> {
				if (old != BASE) {
					sound(level, c, SoundEvents.FIRE_EXTINGUISH, 0.8F, 1.0F);
					p.sendSystemMessage(Component.literal("§7Retour à la forme de base"), true);
				}
			}
		}
	}

	/** Coupe la technique en cours et le Gear (le fruit et les recharges ne changent pas). */
	public static void forget(ServerPlayer p) {
		Act a = ACTIVE.remove(p.getUUID());
		Gear g = GEARS.remove(p.getUUID());
		FLYING.remove(p.getUUID());
		if (p.level() instanceof ServerLevel level) {
			if (a != null) {
				a.finish(level, p);
				announceEnd(level, p, a);
			}
			if (g != null) {
				sendGear(level, p, BASE, false);
			}
		}
	}

	/** Toutes les recharges sont lancées par le fruit (elles dépendent du Gear ; X à la fin de la rafale). */
	public static boolean delayedCooldown(int slot) {
		return true;
	}

	/** Lance la technique n° slot (0..3). Vrai si elle part. */
	public static boolean cast(ServerPlayer p, ServerLevel level, int slot) {
		if (ACTIVE.containsKey(p.getUUID())) {
			return false;   // une technique à la fois
		}
		int gear = gear(p);
		if (transforming(p)) {
			return false;   // accroupi, il pompe encore
		}
		Act a = switch (slot) {
			case 0 -> new Pistol();
			case 1 -> new Gatling();
			case 2 -> new Bazooka();
			case 3 -> gear == SECOND ? new RedHawk() : new Rocket();
			default -> null;
		};
		if (a == null) {
			return false;
		}
		a.gear = gear;
		a.player = p;
		a.level = level;
		if (!a.start(level, p)) {
			return false;
		}
		ACTIVE.put(p.getUUID(), a);
		a.tick(level, p, 0);
		a.age = 1;
		if (!(a instanceof Gatling)) {
			cooldown(p, slot, gear);
		}
		return true;
	}

	/** Touche relâchée : X arrête la rafale. */
	public static void release(ServerPlayer p, int slot) {
		if (slot == 1 && ACTIVE.get(p.getUUID()) instanceof Gatling g) {
			g.held = false;
		}
	}

	// ================================================================== techniques

	abstract static class Act {
		int age, gear;
		ServerPlayer player;
		ServerLevel level;

		abstract int action();

		/** Préparation au lancement ; faux si la technique ne peut pas partir. */
		boolean start(ServerLevel level, ServerPlayer p) {
			return true;
		}

		/** Appelé chaque tick (t croissant depuis 0) ; faux quand la technique est finie. */
		abstract boolean tick(ServerLevel level, ServerPlayer p, int t);

		/** Technique coupée avant sa fin (mort, déconnexion, changement de dimension). */
		void finish(ServerLevel level, ServerPlayer p) {}
	}

	/**
	 * W Pistol : préparation (le bras recule), extension (le poing file du coude vers le point visé), impact, rétractation
	 * puis rebond. Collision continue : chaque tick, le trajet du poing depuis le tick précédent est testé contre les blocs
	 * puis les créatures ; le premier obstacle arrête le poing (un seul coup par impact).
	 * Gear Second : Jet Pistol (anticipation très courte, poing quasi instantané, plus loin, plus fort ; « boom » à l'impact,
	 * éclats du sol). Le Red Hawk (V en Gear Second) reprend ce coup avec un poing enflammé.
	 */
	static class Pistol extends Act {
		final Set<LivingEntity> touched = new HashSet<>();
		Vec3 from = Vec3.ZERO, aim = Vec3.ZERO, prev = Vec3.ZERO, dir = Vec3.ZERO, reach = Vec3.ZERO;
		boolean aimBlock;
		int prep, ext, ret, bounce, hold = PISTOL_HOLD, impactT = -1, total;

		@Override
		int action() {
			return ACT_PISTOL;
		}

		boolean jet() {
			return gear == SECOND;
		}

		@Override
		boolean start(ServerLevel level, ServerPlayer p) {
			GomuConfig c = GomuConfig.get();
			if (jet()) {
				setup(level, p, c.jetPistolPrepTicks, c.jetPistolExtendTicks, c.jetPistolRetractTicks, c.jetPistolBounceTicks, c.jetPistolRange);
			} else {
				setup(level, p, c.pistolPrepTicks, c.pistolExtendTicks, c.pistolRetractTicks, c.pistolBounceTicks, c.pistolRange);
			}
			return true;
		}

		/** Durées des phases et point visé (depuis l'oeil), départ à l'épaule droite. */
		void setup(ServerLevel level, ServerPlayer p, int prep, int ext, int ret, int bounce, double range) {
			this.prep = prep;
			this.ext = ext;
			this.ret = ret;
			this.bounce = bounce;
			Ray r = ray(level, p, p.getEyePosition(), p.getLookAngle(), range, PISTOL_RADIUS);
			aim = r.at;
			aimBlock = r.block;
			from = shoulder(p, true);
			prev = from;
			Vec3 d = aim.subtract(from);
			dir = d.lengthSqr() < 1.0E-6 ? p.getLookAngle() : d.normalize();
			// le point visé est SUR la boîte (élargie) de la cible, vue de l oeil : le poing part de l épaule, il doit donc viser
			// un peu au-delà, sinon son trajet ne fait qu effleurer la boîte et ne la touche jamais
			reach = aim.add(dir.scale(r.victim() != null ? 0.45 : 0.08));
			total = prep + ext + hold + ret + bounce;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				announce(level, p, action(), gear, from, aim, total, GomuConfig.pack(prep, ext, ret, bounce));
				windUp(level, p);
			}
			if (t > 0 && t < prep) {
				charge(level, p, t);
			}
			if (t == prep) {
				launch(level, p);
			}
			if (impactT < 0 && t > prep && t <= prep + ext) {
				float k = (t - prep) / (float) ext;
				Vec3 cur = from.lerp(reach, easeOutCubic(k));
				Hit h = sweep(level, p, prev, cur, PISTOL_RADIUS, touched);
				prev = cur;
				if (h != null) {
					strike(level, p, t, h);
				} else if (t == prep + ext) {
					strike(level, p, t, new Hit(aim, null, aimBlock));
				}
			}
			if (impactT >= 0 && t == impactT + hold) {
				sound(level, p.position(), SoundEvents.SLIME_SQUISH_SMALL, 1.0F, jet() ? 1.0F : 0.7F);   // le bras revient
			}
			if (impactT >= 0 && t == impactT + hold + ret) {
				sound(level, p.position(), SoundEvents.SLIME_JUMP_SMALL, 0.7F, 1.3F);   // rebond
			}
			return t < total;
		}

		/** Début : le caoutchouc se tend (Gear Second : la vapeur siffle autour du bras). */
		void windUp(ServerLevel level, ServerPlayer p) {
			if (jet()) {
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 0.8F, 0.95F);
				sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.3F, 1.9F);
			} else {
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 0.9F, 0.6F);
			}
		}

		/** Chaque tick de la préparation. */
		void charge(ServerLevel level, ServerPlayer p, int t) {}

		/** Le poing part. */
		void launch(ServerLevel level, ServerPlayer p) {
			if (jet()) {
				// le poing part plus vite que le son : claquement sec, souffle d'air
				sound(level, p.position(), SoundEvents.CROSSBOW_SHOOT, 1.0F, 1.25F);
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.7F, 1.9F);
				sound(level, p.position(), SoundEvents.WIND_CHARGE_BURST, 0.45F, 1.7F);
			} else {
				sound(level, p.position(), SoundEvents.CROSSBOW_SHOOT, 0.9F, 0.7F);
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.6F, 1.6F);
			}
		}

		private void strike(ServerLevel level, ServerPlayer p, int t, Hit h) {
			impactT = t;
			total = t + hold + ret + bounce;
			int kind = h.entity != null ? GomuFxPayload.IMPACT_ENTITY : h.block ? GomuFxPayload.IMPACT_BLOCK : GomuFxPayload.IMPACT_AIR;
			send(level, GomuFxPayload.IMPACT, p, h.at, dir, 1, kind, t, 0);
			hit(level, p, h);
		}

		/** Effets de l'impact (dégâts, recul, éclats) : le serveur seul décide. */
		void hit(ServerLevel level, ServerPlayer p, Hit h) {
			GomuConfig c = GomuConfig.get();
			boolean jet = jet();
			if (h.entity != null) {
				hurt(level, p, h.entity, damage(p, jet ? c.jetPistolDamage : c.pistolDamage * GEAR_POWER[gear]));
				double k = jet ? c.jetPistolKnockback : c.pistolKnockback;
				push(h.entity, dir.multiply(k, 0, k).add(0, 0.2 + 0.1 * k, 0));
				impact(level, p, h.at, jet ? 1.2 : 1.0, true);
				if (jet) {
					// le choc soulève la poussière sous la cible
					Vec3 g = ground(level, p, h.at);
					if (h.at.y - g.y < 2.5) {
						dust(level, g, 3, 0.5);
					}
				}
			} else if (h.block) {
				impact(level, p, h.at, jet ? 1.1 : 0.9, false);
				if (jet) {
					dust(level, h.at, 5, 0.45);   // éclats du bloc frappé
				}
			} else {
				send(level, GomuFxPayload.HIT, p, h.at, h.at, 0.5, hakiKind(p), 10, 0);
				return;
			}
			if (jet) {
				sound(level, h.at, SoundEvents.GENERIC_EXPLODE, 0.35F, 1.8F);   // « boom » sec du Jet Pistol
				sound(level, h.at, SoundEvents.WIND_CHARGE_BURST, 0.6F, 1.3F);
			}
		}
	}

	/**
	 * V en Gear Second : Red Hawk. Le bras recule, la vapeur s'épaissit, le poing chauffe par la friction et s'enflamme ;
	 * le poing élastique (jamais un projectile) file en flammes et explose au contact : gros dégâts, cible en feu, petite
	 * zone brûlante autour d'elle, forte projection. Recharge longue.
	 */
	static final class RedHawk extends Pistol {
		@Override
		int action() {
			return ACT_RED_HAWK;
		}

		@Override
		boolean start(ServerLevel level, ServerPlayer p) {
			GomuConfig c = GomuConfig.get();
			hold = RED_HAWK_HOLD;
			setup(level, p, c.redHawkPrepTicks, c.redHawkExtendTicks, c.redHawkRetractTicks, c.redHawkBounceTicks, c.redHawkRange);
			return true;
		}

		@Override
		void windUp(ServerLevel level, ServerPlayer p) {
			sound(level, p.position(), SoundEvents.SLIME_SQUISH, 0.9F, 0.7F);
			sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.6F, 1.4F);   // vapeur dense
		}

		@Override
		void charge(ServerLevel level, ServerPlayer p, int t) {
			if (t == prep / 2) {
				sound(level, p.position(), SoundEvents.FIRECHARGE_USE, 0.9F, 0.8F);   // le poing s'enflamme
			}
			if (t > prep / 2 && t % 3 == 0) {
				sound(level, p.position(), SoundEvents.FIRE_AMBIENT, 0.8F, 1.2F);
			}
		}

		@Override
		void launch(ServerLevel level, ServerPlayer p) {
			sound(level, p.position(), SoundEvents.BLAZE_SHOOT, 1.0F, 0.9F);
			sound(level, p.position(), SoundEvents.CROSSBOW_SHOOT, 1.0F, 1.0F);
			sound(level, p.position(), SoundEvents.WIND_CHARGE_BURST, 0.6F, 1.4F);
		}

		@Override
		void hit(ServerLevel level, ServerPlayer p, Hit h) {
			GomuConfig c = GomuConfig.get();
			if (h.entity != null) {
				hurt(level, p, h.entity, damage(p, c.redHawkDamage));
				h.entity.igniteForSeconds((float) c.redHawkBurnSeconds);
				double k = c.redHawkKnockback;
				push(h.entity, dir.multiply(k, 0, k).add(0, 0.3 + 0.1 * k, 0));
			}
			if (h.entity == null && !h.block) {
				// dans le vide : une gerbe de flammes, sans explosion
				send(level, GomuFxPayload.HIT, p, h.at, h.at, 0.7, hakiKind(p), 10, 0);
				level.sendParticles(ParticleTypes.FLAME, h.at.x, h.at.y, h.at.z, 12, 0.3, 0.3, 0.3, 0.05);
				sound(level, h.at, SoundEvents.FIRECHARGE_USE, 0.8F, 1.3F);
				return;
			}
			// explosion de feu : les créatures proches brûlent et sont repoussées (sans casser de bloc)
			double r = c.redHawkRadius;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(h.at, h.at).inflate(r + 1.5),
					e -> canTarget(p, e) && e != h.entity)) {
				Vec3 ec = center(e);
				// (rayon de visibilité tiré juste devant le point d'impact : pas depuis la surface du bloc frappé)
				if (ec.distanceTo(h.at) - e.getBbWidth() * 0.5 > r || !visible(level, p, h.at.subtract(dir.scale(0.25)), ec)) {
					continue;
				}
				hurt(level, p, e, damage(p, c.redHawkAreaDamage));
				e.igniteForSeconds((float) (c.redHawkBurnSeconds * 0.5));
				Vec3 away = flat(ec.subtract(h.at), dir);
				push(e, away.scale(0.9).add(0, 0.35, 0));
			}
			if (c.redHawkFireBlocks && h.block) {
				BlockPos above = BlockPos.containing(h.at.subtract(dir.scale(0.3)));
				if (level.getBlockState(above).isAir() && net.minecraft.world.level.block.BaseFireBlock.canBePlacedAt(level, above,
						net.minecraft.core.Direction.UP)) {
					level.setBlockAndUpdate(above, net.minecraft.world.level.block.BaseFireBlock.getState(level, above));
				}
			}
			impact(level, p, h.at, 1.6, h.entity != null);
			level.sendParticles(ParticleTypes.FLAME, h.at.x, h.at.y, h.at.z, 26, 0.45, 0.45, 0.45, 0.09);
			level.sendParticles(ParticleTypes.LAVA, h.at.x, h.at.y, h.at.z, 5, 0.3, 0.3, 0.3, 0.0);
			level.sendParticles(ParticleTypes.LARGE_SMOKE, h.at.x, h.at.y, h.at.z, 8, 0.4, 0.4, 0.4, 0.03);
			Vec3 g = ground(level, p, h.at);
			if (h.at.y - g.y < 2.5) {
				dust(level, g, 4, 0.7);
			}
			sound(level, h.at, SoundEvents.GENERIC_EXPLODE, 1.1F, 1.05F);
			sound(level, h.at, SoundEvents.FIRECHARGE_USE, 1.2F, 0.6F);
			sound(level, h.at, SoundEvents.BLAZE_SHOOT, 0.8F, 0.6F);
		}
	}

	/**
	 * X Gatling : rafale (10 coups par seconde, bras gauche et droit en alternance) sur tout ce qui est dans le cône devant
	 * le joueur, à portée et visible (pas à travers un mur). Les dégâts de la rafale sont répartis sur chaque coup et le
	 * recul est presque nul, pour que la cible reste dedans.
	 * Gear Second : Jet Rafale (poings dessinés deux fois plus vite, plus de dégâts ; la cible est freinée à chaque coup
	 * pour rester dans la rafale ; éclats du sol sous elle).
	 */
	static final class Gatling extends Act {
		boolean held = true, jet;
		int dur, every;
		double range, cosHalf, knockback, cone;
		float perHit;

		@Override
		int action() {
			return ACT_GATLING;
		}

		@Override
		boolean start(ServerLevel level, ServerPlayer p) {
			GomuConfig c = GomuConfig.get();
			jet = gear == SECOND;
			dur = jet ? c.jetGatlingDurationTicks : c.gatlingDurationTicks;
			every = jet ? c.jetGatlingHitEveryTicks : c.gatlingHitEveryTicks;
			range = jet ? c.jetGatlingRange : c.gatlingRange;
			cone = jet ? c.jetGatlingConeDegrees : c.gatlingConeDegrees;
			cosHalf = Math.cos(Math.toRadians(cone));
			knockback = jet ? c.jetGatlingKnockback : c.gatlingKnockback;
			int hits = Math.max(1, (dur - 2) / every);
			perHit = (float) ((jet ? c.jetGatlingTotalDamage : c.gatlingTotalDamage * GEAR_POWER[gear]) / hits);
			return true;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			GomuConfig c = GomuConfig.get();
			if (t == 0) {
				Vec3 eye = p.getEyePosition();
				// 4e durée : vitesse des poings dessinés (2 : deux poings par coup porté, Jet Rafale)
				announce(level, p, ACT_GATLING, gear, eye, eye.add(p.getLookAngle().scale(range)), dur,
						GomuConfig.pack(dur, every, (int) Math.round(cone), jet ? 2 : 1));
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 1.0F, jet ? 1.4F : 1.1F);
				if (jet) {
					sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.4F, 1.7F);
				}
			}
			p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 6, 1, false, false, false));
			if (t >= 2 && t % every == 0) {
				Vec3 eye = p.getEyePosition();
				Vec3 look = p.getLookAngle();
				boolean any = false;
				for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(range + 1.0), e -> canTarget(p, e))) {
					Vec3 aimAt = center(e);
					Vec3 d = aimAt.subtract(eye);
					double dist = d.length();
					if (dist > range + e.getBbWidth() * 0.5 || dist < 1.0E-3) {
						continue;
					}
					// cône : un peu plus large pour les grosses cibles proches
					double widen = Math.atan2(e.getBbWidth() * 0.5, dist);
					if (Math.acos(Mth.clamp(d.dot(look) / dist, -1, 1)) > Math.acos(cosHalf) + widen) {
						continue;
					}
					if (!visible(level, p, eye, aimAt)) {
						continue;   // pas à travers un mur
					}
					any = true;
					hurt(level, p, e, damage(p, perHit));
					double k = knockback;
					if (jet) {
						// la cible est freinée à chaque coup : elle reste dans la rafale
						e.setDeltaMovement(e.getDeltaMovement().multiply(0.45, 1.0, 0.45));
						if (e.onGround() && (t / every) % 3 == 0) {
							dust(level, e.position(), 1, 0.35);
						}
					}
					push(e, look.multiply(k, 0, k).add(0, 0.02, 0));
					if (jet || (t / every + e.getId()) % 2 == 0) {
						Vec3 at = aimAt.subtract(d.scale(e.getBbWidth() * 0.5 / dist)).add(rnd(level, 0.6));
						send(level, GomuFxPayload.HIT, p, at, at, jet ? 0.55 : 0.45, hakiKind(p), 6, 0);
						level.sendParticles(ParticleTypes.CRIT, at.x, at.y, at.z, 2, 0.1, 0.1, 0.1, 0.15);
					}
				}
				if (!any && (jet || (t / every) % 3 == 0)) {
					// les poings qui ne touchent personne frappent le premier bloc devant (éclats)
					BlockHitResult bh = level.clip(new ClipContext(eye, eye.add(look.scale(range)), ClipContext.Block.COLLIDER,
							ClipContext.Fluid.NONE, p));
					if (bh.getType() == HitResult.Type.BLOCK) {
						dust(level, bh.getLocation(), jet ? 2 : 1, 0.4);
					}
				}
				float pitch = (jet ? 1.1F : 0.8F) + level.getRandom().nextFloat() * 0.6F;
				sound(level, p.position(), switch ((t / every) % 3) {
					case 0 -> SoundEvents.PLAYER_ATTACK_WEAK;
					case 1 -> SoundEvents.PLAYER_ATTACK_STRONG;
					default -> SoundEvents.PLAYER_ATTACK_NODAMAGE;
				}, 0.8F, pitch);
				if ((t / every) % 2 == 0) {
					sound(level, p.position(), SoundEvents.SLIME_SQUISH_SMALL, 0.6F, 1.2F + level.getRandom().nextFloat() * 0.5F);
				}
				if (jet && (t / every) % 6 == 0) {
					sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.18F, 1.8F);   // vapeur des épaules
				}
			}
			if ((c.gatlingStopOnRelease && !held && t >= 10) || t >= dur) {
				cooldown(p, 1, gear);
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 0.8F, 0.8F);
				return false;
			}
			return true;
		}

		@Override
		void finish(ServerLevel level, ServerPlayer p) {
			cooldown(p, 1, gear);
		}
	}

	/**
	 * C Bazooka : les deux bras s'étirent derrière le joueur et restent sous tension, puis les deux paumes reviennent
	 * brutalement vers le point visé (collision continue) : gros dégâts et très forte projection autour de l'impact.
	 * Gear Second : Jet Bazooka (tension très courte, mains ramenées aux hanches puis les deux paumes partent ensemble, en
	 * ligne droite, à très grande vitesse ; zone un peu plus large, projection plus forte, souffle d'air autour).
	 */
	static final class Bazooka extends Act {
		final Set<LivingEntity> touched = new HashSet<>();
		Vec3 from = Vec3.ZERO, aim = Vec3.ZERO, prev = Vec3.ZERO, dir = Vec3.ZERO;
		boolean aimBlock, jet;
		int prep, proj, ret, bounce, impactT = -1, total;

		@Override
		int action() {
			return ACT_BAZOOKA;
		}

		@Override
		boolean start(ServerLevel level, ServerPlayer p) {
			GomuConfig c = GomuConfig.get();
			jet = gear == SECOND;
			prep = jet ? c.jetBazookaPrepTicks : c.bazookaPrepTicks;
			proj = jet ? c.jetBazookaProjectTicks : c.bazookaProjectTicks;
			ret = jet ? c.jetBazookaRetractTicks : c.bazookaRetractTicks;
			bounce = jet ? c.jetBazookaBounceTicks : c.bazookaBounceTicks;
			Vec3 eye = p.getEyePosition();
			Ray r = ray(level, p, eye, p.getLookAngle(), jet ? c.jetBazookaRange : c.bazookaRange, 0.5);
			aim = r.at;
			aimBlock = r.block;
			from = p.position().add(0, SHOULDER_Y, 0).add(p.getLookAngle().scale(0.4));
			prev = from;
			Vec3 d = aim.subtract(from);
			dir = d.lengthSqr() < 1.0E-6 ? p.getLookAngle() : d.normalize();
			total = prep + proj + BAZOOKA_HOLD + ret + bounce;
			return true;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			if (t == 0) {
				announce(level, p, ACT_BAZOOKA, gear, from, aim, total, GomuConfig.pack(prep, proj, ret, bounce));
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 1.0F, jet ? 0.75F : 0.5F);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_START, 0.9F, jet ? 0.9F : 0.6F);
				if (jet) {
					sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.45F, 1.5F);
				}
			}
			if (impactT < 0) {
				p.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 4, 3, false, false, false));
			}
			if (t == Math.max(1, prep - 4)) {
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE, 1.0F, 0.5F);   // les bras sous tension
			}
			if (t == prep) {
				sound(level, p.position(), SoundEvents.CROSSBOW_SHOOT, 1.2F, jet ? 0.8F : 0.5F);
				sound(level, p.position(), SoundEvents.PLAYER_ATTACK_SWEEP, 0.9F, jet ? 1.1F : 0.6F);
				if (jet) {
					// bouffée de vapeur et souffle d'air au départ des deux bras
					sound(level, p.position(), SoundEvents.WIND_CHARGE_BURST, 0.9F, 0.95F);
					sound(level, p.position(), SoundEvents.FIRE_EXTINGUISH, 0.7F, 1.2F);
				}
			}
			if (impactT < 0 && t > prep && t <= prep + proj) {
				float k = (t - prep) / (float) proj;
				// les paumes accélèrent (Jet : elles partent d'un coup)
				Vec3 cur = from.lerp(aim, jet ? easeOutCubic(k) : k * k);
				Hit h = sweep(level, p, prev, cur, BAZOOKA_SWEEP_RADIUS, touched);
				prev = cur;
				if (h != null) {
					strike(level, p, t, h);
				} else if (t == prep + proj) {
					strike(level, p, t, new Hit(aim, null, aimBlock));
				}
			}
			if (impactT >= 0 && t == impactT + BAZOOKA_HOLD) {
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 0.9F, 0.8F);
			}
			return t < total;
		}

		private void strike(ServerLevel level, ServerPlayer p, int t, Hit h) {
			impactT = t;
			total = t + BAZOOKA_HOLD + ret + bounce;
			int kind = h.entity != null ? GomuFxPayload.IMPACT_ENTITY : h.block ? GomuFxPayload.IMPACT_BLOCK : GomuFxPayload.IMPACT_AIR;
			send(level, GomuFxPayload.IMPACT, p, h.at, dir, 3, kind, t, 0);
			GomuConfig c = GomuConfig.get();
			double r = jet ? c.jetBazookaRadius : c.bazookaRadius;
			double blast = jet ? Math.max(r, c.jetBazookaBlastRadius) : r;
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(h.at, h.at).inflate(blast + 1.5), e -> canTarget(p, e))) {
				Vec3 ec = center(e);
				double dist = ec.distanceTo(h.at) - e.getBbWidth() * 0.5;
				if (dist > r) {
					// Jet : le souffle d'air repousse (sans dégâts) ce qui est un peu plus loin, si rien ne l'abrite
					if (jet && dist <= blast && !touched.contains(e) && visible(level, p, h.at.subtract(dir.scale(0.25)), ec)) {
						double f = 1.0 - (dist - r) / Math.max(0.1, blast - r);
						push(e, flat(ec.subtract(h.at), dir).scale(0.4 + 0.6 * f).add(dir.scale(0.4 * f)).add(0, 0.2 * f, 0));
					}
					continue;
				}
				if (!touched.add(e) && e != h.entity) {
					continue;
				}
				hurt(level, p, e, damage(p, jet ? c.jetBazookaDamage : c.bazookaDamage * GEAR_POWER[gear]));
				double k = jet ? c.jetBazookaKnockback : c.bazookaKnockback;
				push(e, dir.multiply(k, 0, k).add(0, 0.45 + 0.15 * k, 0));
			}
			impact(level, p, h.at, jet ? 2.2 : 1.8, h.entity != null);
			dust(level, ground(level, p, h.at), jet ? 12 : 8, jet ? 1.6 : 1.2);
			if (jet) {
				sound(level, h.at, SoundEvents.WIND_CHARGE_BURST, 1.0F, 0.7F);
			}
			sound(level, h.at, SoundEvents.GENERIC_EXPLODE, 0.9F, 0.7F);
			sound(level, h.at, SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.6F, 0.5F);
			sound(level, h.at, SoundEvents.SLIME_ATTACK, 1.2F, 0.5F);
		}
	}

	/**
	 * V Rocket : les deux mains filent vers le bloc solide visé et s'y accrochent, les bras se tendent, puis le joueur est
	 * tiré de plus en plus vite vers le point d'accroche (les mains ne bougent pas, les bras raccourcissent). Les mains
	 * lâchent à l'arrivée, contre un obstacle ou au bout du temps ; le joueur garde une partie de son élan. Les créatures
	 * percutées en vol prennent un coup (une fois chacune).
	 */
	static final class Rocket extends Act {
		final Set<LivingEntity> touched = new HashSet<>();
		Vec3 anchor = Vec3.ZERO;
		BlockPos anchorBlock = BlockPos.ZERO;
		int grab, tension, maxFly, flyFrom = -1;
		double speed;
		Vec3 lastDir = Vec3.ZERO;

		@Override
		int action() {
			return ACT_ROCKET;
		}

		@Override
		boolean start(ServerLevel level, ServerPlayer p) {
			GomuConfig c = GomuConfig.get();
			Vec3 eye = p.getEyePosition();
			BlockHitResult bh = level.clip(new ClipContext(eye, eye.add(p.getLookAngle().scale(c.rocketRange)), ClipContext.Block.COLLIDER,
					ClipContext.Fluid.NONE, p));
			if (bh.getType() != HitResult.Type.BLOCK || level.getBlockState(bh.getBlockPos()).isAir()) {
				p.sendSystemMessage(Component.literal("§7" + NAMES[gear][3] + " : aucun bloc solide à moins de "
						+ (int) c.rocketRange + " blocs (vise un mur, un arbre, le sol...)"), true);
				return false;
			}
			anchorBlock = bh.getBlockPos();
			Vec3 n = Vec3.atLowerCornerOf(bh.getDirection().getUnitVec3i());
			anchor = bh.getLocation().add(n.scale(0.06));
			grab = c.rocketGrabTicks;
			tension = c.rocketTensionTicks;
			maxFly = c.rocketMaxFlyTicks;
			return true;
		}

		@Override
		boolean tick(ServerLevel level, ServerPlayer p, int t) {
			GomuConfig c = GomuConfig.get();
			p.resetFallDistance();
			if (t == 0) {
				FLYING.add(p.getUUID());
				announce(level, p, ACT_ROCKET, gear, p.position().add(0, SHOULDER_Y, 0), anchor, grab + tension + maxFly + 2,
						GomuConfig.pack(grab, tension, maxFly, 0));
				sound(level, p.position(), SoundEvents.SLIME_SQUISH, 1.0F, 0.9F);
				sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_MIDDLE, 1.0F, 0.6F);
			}
			if (t < grab + tension) {
				// les mains partent, puis s'accrochent ; le corps reste presque sur place
				p.setDeltaMovement(p.getDeltaMovement().multiply(0.2, 0.3, 0.2));
				sendMotion(p);
				if (t == grab) {
					sound(level, anchor, SoundEvents.SLIME_ATTACK, 1.2F, 0.6F);
					sound(level, anchor, SoundEvents.STONE_HIT, 1.0F, 0.8F);
					dust(level, anchor, 3, 0.25);
					send(level, GomuFxPayload.IMPACT, p, anchor, anchor.subtract(p.getEyePosition()).normalize(), 3,
							GomuFxPayload.IMPACT_BLOCK, t, 0);
				}
				if (t == grab + tension - 1) {
					sound(level, p.position(), SoundEvents.CROSSBOW_LOADING_END, 1.2F, 0.5F);   // les bras tendus au maximum
				}
				return true;
			}
			if (level.getBlockState(anchorBlock).isAir()) {
				release(level, p, false);   // le bloc d'accroche a disparu : les mains lâchent
				return false;
			}
			if (flyFrom < 0) {
				flyFrom = t;
				speed = c.rocketStartSpeed;
				sound(level, p.position(), SoundEvents.FIREWORK_ROCKET_LAUNCH, 1.4F, 0.7F);
				sound(level, p.position(), SoundEvents.CROSSBOW_SHOOT, 1.2F, 0.5F);
			} else {
				speed = Math.min(c.rocketMaxSpeed, speed + c.rocketAcceleration);
			}
			Vec3 body = p.position().add(0, 0.9, 0);
			Vec3 to = anchor.subtract(body);
			double dist = to.length();
			Vec3 dir = dist < 1.0E-4 ? lastDir : to.scale(1.0 / dist);
			lastDir = dir;
			boolean arrived = dist < Math.max(1.4, speed * 1.1);
			boolean blocked = t > flyFrom + 1 && (p.horizontalCollision || (p.verticalCollision && dir.y > 0.3));
			for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(0.6).expandTowards(dir.scale(speed)),
					e -> canTarget(p, e) && !touched.contains(e))) {
				touched.add(e);
				hurt(level, p, e, damage(p, c.rocketDamage * GEAR_POWER[gear]));
				push(e, dir.multiply(1.4, 0, 1.4).add(0, 0.45, 0));
				impact(level, p, center(e), 1.1, true);
			}
			if (arrived || blocked || t >= flyFrom + maxFly) {
				release(level, p, !blocked);
				return false;
			}
			p.setDeltaMovement(dir.scale(Math.min(speed, dist)));
			p.needsSync = true;
			sendMotion(p);
			return true;
		}

		/** Les mains lâchent : le joueur garde une partie de son élan (rien s'il s'est cogné). */
		private void release(ServerLevel level, ServerPlayer p, boolean keep) {
			GomuConfig c = GomuConfig.get();
			Vec3 v = keep && flyFrom >= 0 ? lastDir.scale(speed * c.rocketKeepMomentum).add(0, 0.15, 0) : new Vec3(0, 0.1, 0);
			p.setDeltaMovement(v);
			p.needsSync = true;
			sendMotion(p);
			sound(level, p.position(), SoundEvents.SLIME_SQUISH, 1.0F, 1.3F);
			sound(level, anchor, SoundEvents.SLIME_JUMP, 0.9F, 0.8F);
		}

		@Override
		void finish(ServerLevel level, ServerPlayer p) {
			p.setDeltaMovement(p.getDeltaMovement().scale(0.3));
			p.needsSync = true;
			sendMotion(p);
		}
	}

	// ================================================================== outils

	record Ray(Vec3 at, LivingEntity victim, boolean block) {}

	record Hit(Vec3 at, LivingEntity entity, boolean block) {}

	/** Direction horizontale de v (normalisée), ou celle de fallback si v est presque vertical. */
	static Vec3 flat(Vec3 v, Vec3 fallback) {
		Vec3 f = new Vec3(v.x, 0, v.z);
		if (f.lengthSqr() < 1.0E-4) {
			f = new Vec3(fallback.x, 0, fallback.z);
		}
		return f.lengthSqr() < 1.0E-6 ? Vec3.ZERO : f.normalize();
	}

	static float easeOutCubic(float k) {
		k = Mth.clamp(k, 0, 1);
		float u = 1 - k;
		return 1 - u * u * u;
	}

	/** Rayon de from dans la direction dir : première créature (rayon élargi de radius) ou premier bloc, sinon le bout. */
	static Ray ray(ServerLevel level, ServerPlayer p, Vec3 from, Vec3 dir, double range, double radius) {
		Vec3 to = from.add(dir.scale(range));
		BlockHitResult bh = level.clip(new ClipContext(from, to, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		boolean block = bh.getType() == HitResult.Type.BLOCK;
		if (block) {
			to = bh.getLocation();
		}
		LivingEntity best = null;
		Vec3 bestAt = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(from, to).inflate(radius + 1.0), e -> canTarget(p, e))) {
			var hitAt = e.getBoundingBox().inflate(radius).clip(from, to);
			if (hitAt.isPresent()) {
				double d = hitAt.get().distanceToSqr(from);
				if (d < bestD) {
					bestD = d;
					best = e;
					bestAt = hitAt.get();
				}
			}
		}
		if (best != null) {
			return new Ray(bestAt, best, false);
		}
		return new Ray(to, null, block);
	}

	/**
	 * Collision continue d'un poing de rayon radius qui passe de a à b pendant un tick : le premier bloc coupe le trajet
	 * (rien ne passe à travers un mur), puis la première créature touchée sur ce qui reste. Null : rien.
	 */
	static Hit sweep(ServerLevel level, ServerPlayer p, Vec3 a, Vec3 b, double radius, Set<LivingEntity> ignore) {
		if (a.distanceToSqr(b) < 1.0E-8) {
			return null;
		}
		BlockHitResult bh = level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p));
		boolean block = bh.getType() == HitResult.Type.BLOCK;
		Vec3 end = block ? bh.getLocation() : b;
		LivingEntity best = null;
		Vec3 bestAt = null;
		double bestD = Double.MAX_VALUE;
		for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, new AABB(a, end).inflate(radius + 0.5),
				e -> canTarget(p, e) && !ignore.contains(e))) {
			AABB box = e.getBoundingBox().inflate(radius);
			Vec3 at = box.contains(a) ? a : box.clip(a, end).orElse(null);
			if (at != null && at.distanceToSqr(a) < bestD) {
				bestD = at.distanceToSqr(a);
				best = e;
				bestAt = at;
			}
		}
		if (best != null) {
			ignore.add(best);
			return new Hit(bestAt, best, false);
		}
		return block ? new Hit(end, null, true) : null;
	}

	/** Vrai si rien de solide ne sépare a de b. */
	static boolean visible(ServerLevel level, ServerPlayer p, Vec3 a, Vec3 b) {
		return level.clip(new ClipContext(a, b, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, p)).getType() == HitResult.Type.MISS;
	}

	/** Effet d'impact (anneau, poussière, éclats de Haki), chez tous les joueurs proches. */
	static void impact(ServerLevel level, ServerPlayer p, Vec3 at, double size, boolean creature) {
		send(level, GomuFxPayload.HIT, p, at, at, size, hakiKind(p), 10, 0);
		level.sendParticles(creature ? ParticleTypes.CRIT : ParticleTypes.POOF, at.x, at.y, at.z, 6, 0.15, 0.15, 0.15, 0.2);
		if (!creature) {
			dust(level, at, 3, 0.3);
		}
		hakiBurst(level, p, at, 8, 0.2 + size * 0.2);
		sound(level, at, creature ? SoundEvents.PLAYER_ATTACK_STRONG : SoundEvents.PLAYER_ATTACK_KNOCKBACK, 1.0F, 0.8F);
	}

	static void cooldown(ServerPlayer p, int slot, int gear) {
		GomuConfig c = GomuConfig.get();
		if (gear == SECOND) {
			// Gear Second : recharges propres aux techniques Jet et au Red Hawk
			FruitAbilities.startCooldown(p, slot, switch (slot) {
				case 0 -> c.jetPistolCooldown;
				case 1 -> c.jetGatlingCooldown;
				case 2 -> c.jetBazookaCooldown;
				default -> c.redHawkCooldown;
			});
			return;
		}
		int base = switch (slot) {
			case 0 -> c.pistolCooldown;
			case 1 -> c.gatlingCooldown;
			case 2 -> c.bazookaCooldown;
			default -> c.rocketCooldown;
		};
		FruitAbilities.startCooldown(p, slot, (int) Math.round(base * GEAR_COOLDOWN[gear]));
	}

	/** Épaule droite (right) ou gauche du joueur (le corps est tourné comme le regard pendant les techniques). */
	public static Vec3 shoulder(Player p, boolean right) {
		float yaw = p.getYRot() * Mth.DEG_TO_RAD;
		Vec3 r = new Vec3(-Mth.cos(yaw), 0, -Mth.sin(yaw));
		return p.position().add(r.scale(right ? SHOULDER_SIDE : -SHOULDER_SIDE)).add(0, p.isCrouching() ? SHOULDER_Y - 0.3 : SHOULDER_Y, 0);
	}

	static float damage(ServerPlayer p, double base) {
		double d = base * (1.0 + Math.min(MAX_POWER_BONUS, ModAttachments.level(p).level() * POWER_PER_LEVEL));
		if (HakiData.has(p, HakiData.F_ARM)) {
			d *= HAKI_MULTIPLIER;
		}
		if (HakiData.has(p, HakiData.F_INFUSE)) {
			d *= KING_MULTIPLIER;
		}
		return (float) d;
	}

	static int hakiKind(ServerPlayer p) {
		if (!HakiData.has(p, HakiData.F_ARM)) {
			return 0;
		}
		return HakiData.has(p, HakiData.F_INFUSE) ? 2 : 1;
	}

	/** Impact d'un poing recouvert de Haki : éclats noirs et violets (rouges pour le Haki des Rois), visibles de tous. */
	static void hakiBurst(ServerLevel level, ServerPlayer p, Vec3 at, int n, double spread) {
		int k = hakiKind(p);
		if (k == 0) {
			return;
		}
		level.sendParticles(HAKI_BLACK, at.x, at.y, at.z, n, spread, spread, spread, 0.02);
		level.sendParticles(k == 2 ? HAKI_RED : HAKI_VIOLET, at.x, at.y, at.z, Math.max(1, n / 2), spread, spread, spread, 0.02);
	}

	static boolean canTarget(ServerPlayer owner, LivingEntity e) {
		return e != owner && e.isAlive() && !e.isRemoved() && !e.isSpectator() && !(e instanceof Player pl && pl.isCreative())
				&& !owner.isAlliedTo(e);
	}

	static Vec3 center(LivingEntity e) {
		return e.position().add(0, e.getBbHeight() * 0.5, 0);
	}

	static Vec3 rnd(ServerLevel level, double s) {
		return new Vec3((level.getRandom().nextDouble() - 0.5) * s, (level.getRandom().nextDouble() - 0.5) * s,
				(level.getRandom().nextDouble() - 0.5) * s);
	}

	/** Dégâts de technique, sans le délai d'invulnérabilité entre deux coups. */
	static void hurt(ServerLevel level, ServerPlayer owner, LivingEntity e, float amount) {
		e.setInvulnerableTime(0);
		e.damageCooldownTime = 0;
		e.hurtServer(level, level.damageSources().playerAttack(owner), amount);
	}

	static void push(LivingEntity e, Vec3 v) {
		double k = 1.0 - Math.min(1.0, e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE)) * 0.7;
		e.setDeltaMovement(e.getDeltaMovement().add(v.scale(k)));
		e.needsSync = true;
		if (e instanceof ServerPlayer sp) {
			sp.connection.send(new ClientboundSetEntityMotionPacket(sp));
		}
	}

	static void sendMotion(ServerPlayer p) {
		p.connection.send(new ClientboundSetEntityMotionPacket(p));
	}

	/** Sol sous un point (jusqu'à 30 blocs plus bas), ou le point lui-même. */
	static Vec3 ground(ServerLevel level, Entity p, Vec3 at) {
		Vec3 top = at.add(0, 0.5, 0);
		HitResult g = level.clip(new ClipContext(top, top.add(0, -32, 0), ClipContext.Block.COLLIDER, ClipContext.Fluid.ANY, p));
		return g.getType() == HitResult.Type.MISS ? at : g.getLocation();
	}

	/** Éclats du sol (particules du bloc sous le point) et poussière. */
	static void dust(ServerLevel level, Vec3 at, int n, double spread) {
		BlockState st = level.getBlockState(BlockPos.containing(at.x, at.y - 0.1, at.z));
		if (st.isAir()) {
			st = level.getBlockState(BlockPos.containing(at));
		}
		if (!st.isAir()) {
			level.sendParticles(new BlockParticleOption(ParticleTypes.BLOCK, st), at.x, at.y + 0.1, at.z, n * 3, spread, 0.1, spread, 0.15);
		}
		level.sendParticles(ParticleTypes.POOF, at.x, at.y + 0.2, at.z, n, spread, 0.1, spread, 0.03);
	}

	static void announce(ServerLevel level, ServerPlayer p, int act, int gear, Vec3 from, Vec3 target, int ticks, int timing) {
		send(level, GomuFxPayload.ACTION, p, from, target, act, gear, ticks, timing);
	}

	/** Fin de technique (normale ou coupée) : les bras reviennent chez tous les joueurs proches. */
	static void announceEnd(ServerLevel level, ServerPlayer p, Act a) {
		announce(level, p, ACT_NONE, a.gear, p.position(), p.position(), 0, 0);
	}

	static void sendGear(ServerLevel level, ServerPlayer p, int gear, boolean change) {
		send(level, GomuFxPayload.GEAR, p, p.position(), p.position(), gear, change ? 1 : 0, 0, 0);
	}

	static void send(ServerLevel level, int kind, ServerPlayer owner, Vec3 a, Vec3 b, double pa, double pb, int ticks, int timing) {
		GomuFxPayload pl = new GomuFxPayload(kind, owner.getId(), a.x, a.y, a.z, b.x, b.y, b.z, (float) pa, (float) pb, ticks, timing);
		for (ServerPlayer sp : level.players()) {
			if ((sp == owner || sp.distanceToSqr(a) <= FX_RANGE * FX_RANGE) && ServerPlayNetworking.canSend(sp, GomuFxPayload.TYPE)) {
				ServerPlayNetworking.send(sp, pl);
			}
		}
	}

	static void sound(ServerLevel level, Vec3 at, SoundEvent s, float volume, float pitch) {
		level.playSound(null, at.x, at.y, at.z, s, SoundSource.PLAYERS, volume, pitch);
	}

	static void sound(ServerLevel level, Vec3 at, Holder<SoundEvent> s, float volume, float pitch) {
		sound(level, at, s.value(), volume, pitch);
	}
}
