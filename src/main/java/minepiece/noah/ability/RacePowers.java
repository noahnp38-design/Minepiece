package minepiece.noah.ability;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.Race;
import minepiece.noah.data.RaceEffects;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import minepiece.noah.network.RacePowerPayload;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Abilities;
import net.minecraft.world.phys.Vec3;

/**
 * Pouvoirs des races exécutés par le serveur (donc valables en multijoueur) :
 *  - bonus d'attributs qui dépendent de l'état (sur terre / dans l'eau, flamme du Lunarien) : RaceEffects ;
 *  - Lunarien : touche de la flamme (allumée = dégâts -8 %, éteinte = vitesse +8 %) ;
 *  - Mink : petites étincelles électriques pendant les combats (uniquement visuelles, aucun dégât) ;
 *  - Homme-Poisson : respiration illimitée sous l'eau, bulles quand il nage.
 * Plus aucune race ne vole : reset() retire le vol qu'avaient les anciens Skypiéens / Lunariens.
 */
public final class RacePowers {
	/** Ancienne vitesse de vol des races ailées : sert à reconnaître (et retirer) l'ancien vol de race d'une sauvegarde. */
	private static final float OLD_RACE_FLY_SPEED = 0.06F;
	private static final float DEFAULT_FLY_SPEED = 0.05F;

	/** Lunarien : délai minimal entre deux bascules de la flamme (anti-spam), en ticks. */
	public static final int FLAME_TOGGLE_COOLDOWN = 20;

	/** Mink : durée pendant laquelle il crépite après un coup donné ou reçu (ticks). */
	private static final int MINK_COMBAT_TICKS = 100;
	/** Mink : une petite étincelle tous les N ticks pendant le combat. */
	private static final int MINK_SPARK_EVERY = 2;

	/** Dernier coup donné / reçu par chaque Mink (temps de jeu). */
	private static final Map<UUID, Long> MINK_COMBAT = new HashMap<>();
	/** Dernière bascule de flamme de chaque Lunarien (temps de jeu). */
	private static final Map<UUID, Long> FLAME_TOGGLED = new HashMap<>();

	private RacePowers() {}

	public static void init() {
		// Touche de pouvoir de race (H) : enregistrée ici, des deux côtés (cette classe est dans "main").
		PayloadTypeRegistry.serverboundPlay().register(RacePowerPayload.TYPE, RacePowerPayload.CODEC);
		ServerPlayNetworking.registerGlobalReceiver(RacePowerPayload.TYPE, (payload, context) -> {
			if (payload.action() == RacePowerPayload.FLAME) {
				toggleFlame(context.player());
			}
		});
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			for (ServerPlayer player : server.getPlayerList().getPlayers()) {
				tick(player);
			}
		});
		ServerLivingEntityEvents.AFTER_DAMAGE.register(RacePowers::afterDamage);
		ServerPlayConnectionEvents.DISCONNECT.register((handler, server) -> {
			UUID id = handler.getPlayer().getUUID();
			MINK_COMBAT.remove(id);
			FLAME_TOGGLED.remove(id);
			RaceEffects.forget(id);
		});
	}

	/**
	 * Appelée quand la race change (RaceEffects.apply) : coupe ce qui était en cours.
	 * Retire aussi le vol de race des anciennes versions (Skypiéen / Lunarien volaient), reconnu à sa vitesse de vol.
	 */
	public static void reset(ServerPlayer player) {
		MINK_COMBAT.remove(player.getUUID());
		Abilities abilities = player.getAbilities();
		if (abilities.getFlyingSpeed() == OLD_RACE_FLY_SPEED) {
			abilities.setFlyingSpeed(DEFAULT_FLY_SPEED);
			if (!player.isCreative() && !player.isSpectator()) {
				abilities.mayfly = false;
				abilities.flying = false;
			}
			player.onUpdateAbilities();
		}
	}

	// ------------------------------------------------------------------ boucle principale

	private static void tick(ServerPlayer player) {
		Race race = RaceEffects.race(player);
		if (race == null) {
			return;
		}
		RaceEffects.updateConditionalBonuses(player, race);
		switch (race) {
			case MINK -> tickMink(player);
			case FISHMAN -> tickFishman(player);
			default -> { }
		}
	}

	// ------------------------------------------------------------------ Lunarien : flamme

	/**
	 * Touche de la flamme (client -> serveur) : allume ou éteint la flamme dorsale d'un Lunarien.
	 * Allumée : dégâts reçus -8 % (LivingEntityMixin). Éteinte : vitesse +8 % sur terre (RaceEffects). Jamais les deux.
	 */
	public static void toggleFlame(ServerPlayer player) {
		if (RaceEffects.race(player) != Race.LUNARIAN || player.isSpectator()) {
			return;
		}
		long now = player.level().getGameTime();
		Long last = FLAME_TOGGLED.get(player.getUUID());
		if (last != null && now - last < FLAME_TOGGLE_COOLDOWN) {
			return;
		}
		FLAME_TOGGLED.put(player.getUUID(), now);

		boolean lit = !RaceEffects.lunarianFlameLit(player);   // nouvel état
		if (lit) {
			player.removeAttached(ModAttachments.LUNARIAN_FLAME_OUT);
		} else {
			player.setAttached(ModAttachments.LUNARIAN_FLAME_OUT, true);
		}
		RaceEffects.updateConditionalBonuses(player, Race.LUNARIAN);

		ServerLevel level = (ServerLevel) player.level();
		Vec3 back = flameSpot(player);
		if (lit) {
			level.sendParticles(ParticleTypes.FLAME, back.x, back.y, back.z, 14, 0.15, 0.35, 0.15, 0.03);
			level.sendParticles(ParticleTypes.LAVA, back.x, back.y, back.z, 2, 0.1, 0.1, 0.1, 0.0);
			level.playSound(null, player.blockPosition(), SoundEvents.FIRECHARGE_USE, SoundSource.PLAYERS, 0.6F, 1.2F);
			player.sendSystemMessage(Component.literal("§6Flamme allumée §7: dégâts reçus §f-8 %"), true);
		} else {
			level.sendParticles(ParticleTypes.LARGE_SMOKE, back.x, back.y, back.z, 8, 0.12, 0.3, 0.12, 0.02);
			level.playSound(null, player.blockPosition(), SoundEvents.FIRE_EXTINGUISH, SoundSource.PLAYERS, 0.5F, 1.4F);
			player.sendSystemMessage(Component.literal("§7Flamme éteinte : vitesse §f+8 %"), true);
		}
	}

	/** Haut du dos du joueur, là où brûle la flamme du Lunarien. */
	private static Vec3 flameSpot(ServerPlayer player) {
		float yaw = player.yBodyRot * Mth.DEG_TO_RAD;
		return new Vec3(player.getX() + Mth.sin(yaw) * 0.35, player.getY() + 1.55, player.getZ() - Mth.cos(yaw) * 0.35);
	}

	// ------------------------------------------------------------------ Mink : étincelles de combat

	/** Après chaque coup : un Mink qui frappe ou qui est frappé entre « en combat » et crépite. */
	private static void afterDamage(LivingEntity victim, DamageSource source, float baseDamage, float damageTaken, boolean blocked) {
		if (!(source.getEntity() instanceof LivingEntity attacker) || attacker == victim) {
			return; // chute, feu, noyade... : ce n'est pas un combat
		}
		if (attacker instanceof ServerPlayer p && RaceEffects.race(p) == Race.MINK) {
			MINK_COMBAT.put(p.getUUID(), p.level().getGameTime());
			// petite gerbe d'étincelles là où le coup porte
			if (p.level() instanceof ServerLevel level) {
				Vec3 hit = victim.position().add(0, victim.getBbHeight() * 0.6, 0);
				level.sendParticles(ParticleTypes.ELECTRIC_SPARK, hit.x, hit.y, hit.z, 6, 0.2, 0.25, 0.2, 0.12);
			}
		}
		if (victim instanceof ServerPlayer p && RaceEffects.race(p) == Race.MINK) {
			MINK_COMBAT.put(p.getUUID(), p.level().getGameTime());
		}
	}

	private static void tickMink(ServerPlayer player) {
		Long last = MINK_COMBAT.get(player.getUUID());
		if (last == null) {
			return;
		}
		long since = player.level().getGameTime() - last;
		if (since > MINK_COMBAT_TICKS || since < 0) {
			MINK_COMBAT.remove(player.getUUID());
			return;
		}
		if (player.tickCount % MINK_SPARK_EVERY != 0 || player.isInvisible() || !(player.level() instanceof ServerLevel level)) {
			return;
		}
		// 1 à 2 petites étincelles qui jaillissent autour du corps (plus rares en fin de combat)
		int count = since < MINK_COMBAT_TICKS / 2 ? 2 : 1;
		if (since >= MINK_COMBAT_TICKS / 2 && player.tickCount % (MINK_SPARK_EVERY * 2) != 0) {
			return;
		}
		var random = player.getRandom();
		for (int i = 0; i < count; i++) {
			double angle = random.nextDouble() * Math.PI * 2.0;
			double x = player.getX() + Math.cos(angle) * 0.38;
			double z = player.getZ() + Math.sin(angle) * 0.38;
			double y = player.getY() + 0.3 + random.nextDouble() * 1.4;
			level.sendParticles(ParticleTypes.ELECTRIC_SPARK, x, y, z, 1, 0.05, 0.05, 0.05, 0.08);
		}
	}

	// ------------------------------------------------------------------ Homme-Poisson

	private static void tickFishman(ServerPlayer player) {
		// Respiration illimitée : l'air est toujours au maximum, donc jamais de noyade.
		int maxAir = player.getMaxAirSupply();
		if (player.getAirSupply() < maxAir) {
			player.setAirSupply(maxAir);
		}

		if (player.tickCount % 6 == 0 && player.isSwimming() && player.level() instanceof ServerLevel level) {
			level.sendParticles(ParticleTypes.BUBBLE, player.getX(), player.getY() + 0.5, player.getZ(),
					3, 0.25, 0.2, 0.25, 0.02);
		}
	}
}
