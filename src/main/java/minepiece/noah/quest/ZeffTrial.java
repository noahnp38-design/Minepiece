package minepiece.noah.quest;

import java.util.List;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.ability.blackleg.BlackLegAttacks;
import minepiece.noah.ability.blackleg.BlackLegStyle;
import minepiece.noah.entity.MarineEntity;
import minepiece.noah.entity.NpcEntity;
import minepiece.noah.world.baratie.BaratieZeff;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.protocol.game.ClientboundSetSubtitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitleTextPacket;
import net.minecraft.network.protocol.game.ClientboundSetTitlesAnimationPacket;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

/**
 * L'épreuve de Zeff (Baratie) : la seule façon d'apprendre la Jambe Noire en jeu normal.
 * <ol>
 *   <li>Le joueur parle à Zeff (clic droit) : il propose l'épreuve (dialogue, boutons Accepter / Plus tard).</li>
 *   <li>Épreuve acceptée : il faut vaincre GOAL ennemis à coups de pied, mains vides. Pendant l'épreuve, la page de la Jambe
 *       Noire s'affiche (touche R avec un fruit) et le clic gauche donne des coups de pied simples (les techniques W X C V
 *       restent fermées). Une élimination compte, côté serveur, si le coup qui tue vient du joueur, main principale vide,
 *       style affiché, et que c'est un coup de pied : coup simple joué à l'instant (BlackLegAttacks.basicKick) ou technique
 *       du style en cours.</li>
 *   <li>Au GOAL-ième ennemi : retour à Zeff, qui enseigne le style (BlackLegStyle.learn) : titre, message, son.</li>
 * </ol>
 * La progression est un attachement du joueur (sauvegardé, gardé à la mort, envoyé au joueur pour sa barre).
 * <p>
 * Un seul style de combat à la fois (CombatStyles) : si le joueur en a déjà un autre, Zeff le prévient dès la proposition
 * de l'épreuve ; rien ne change pendant l'épreuve. À la fin, s'il a toujours un autre style, Zeff redemande avant
 * d'enseigner (proposition OFFER_LEARN, bouton Accepter = confirmation) ; « Plus tard » ne change rien et l'épreuve reste
 * réussie. Le fruit du démon n'est jamais touché.
 */
public final class ZeffTrial {
	/** Identifiant de la proposition du dialogue (QuestNet.Accept). */
	public static final String OFFER = "zeff_trial";
	/** Épreuve réussie, mais le joueur a un autre style : confirmer qu'il l'oublie pour la Jambe Noire. */
	public static final String OFFER_LEARN = "zeff_learn";
	/** Ennemis à vaincre. */
	public static final int GOAL = 10;
	/** Coup simple : délai maximal (ticks) entre le coup de pied annoncé par le client et la mort de la cible. */
	private static final int KICK_WINDOW = 4;
	private static final double RANGE = 12.0;

	/**
	 * Épreuve en cours : ennemis vaincus à coups de pied (0..GOAL ; GOAL = réussie, retourner voir Zeff). Absent : pas
	 * d'épreuve (pas commencée, ou finie : le style est alors appris). Sauvegardé, gardé à la mort, envoyé au joueur seul.
	 */
	public static final AttachmentType<Integer> TRIAL = AttachmentRegistry.<Integer>create(
			MinePiece.id("zeff_trial"),
			builder -> builder.persistent(Codec.INT).copyOnDeath()
					.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private ZeffTrial() {}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register(ZeffTrial::onDeath);
		ServerTickEvents.END_SERVER_TICK.register(server -> {
			if (server.getTickCount() % 40 == 25) {
				BaratieZeff.tick(server);
			}
		});
	}

	/** Épreuve acceptée et pas encore récompensée (les coups de pied simples sont alors permis). */
	public static boolean inProgress(Player p) {
		return p.hasAttached(TRIAL);
	}

	/** Ennemis déjà vaincus, ou -1 sans épreuve. */
	public static int progress(Player p) {
		Integer n = p.getAttached(TRIAL);
		return n == null ? -1 : n;
	}

	// ------------------------------------------------------------------ dialogue

	/** Clic droit sur Zeff (QuestManager.talk). */
	static void talk(ServerPlayer p, Entity npc) {
		Integer n = p.getAttached(TRIAL);
		String offer = "";
		List<String> segments = new java.util.ArrayList<>();
		// autre style de combat déjà tenu : la Jambe Noire le remplacera (un seul à la fois)
		String warn = otherStyleWarning(p);
		if (BlackLegStyle.learned(p)) {
			if (n != null) {
				p.removeAttached(TRIAL);   // appris autrement (parchemin) : l'épreuve n'a plus d'objet
			}
			segments.add("story.minepiece.zeff.idle");
		} else if (n == null) {
			segments.add("story.minepiece.zeff.offer");
			if (warn != null) {
				segments.add(warn);
			}
			offer = OFFER;
		} else if (n >= GOAL) {
			if (warn != null) {
				// toujours un autre style : Zeff redemande avant d'enseigner (Accepter = confirmer)
				segments.add("story.minepiece.zeff.ready");
				segments.add(warn);
				offer = OFFER_LEARN;
			} else {
				segments.add("story.minepiece.zeff.complete");
				finish(p);
			}
		} else {
			// le client lit « racine|arguments » : %2$s = ennemis vaincus, %3$s = ennemis restants
			segments.add("story.minepiece.zeff.remind|" + n + "|" + (GOAL - n));
		}
		ServerPlayNetworking.send(p, new QuestNet.Dialogue(npc.getId(), StoryNpcs.ZEFF, segments, offer));
	}

	/**
	 * Réplique de Zeff qui prévient que la Jambe Noire fera oublier le style actuel (story.minepiece.zeff.warn.&lt;style&gt;),
	 * ou null si le joueur n'a pas d'autre style.
	 */
	private static String otherStyleWarning(ServerPlayer p) {
		List<minepiece.noah.data.CombatStyle> lose = minepiece.noah.style.CombatStyles.wouldLose(p, minepiece.noah.data.CombatStyle.BLACK_LEG);
		if (lose.isEmpty()) {
			return null;
		}
		return switch (lose.get(0)) {
			case GALAXY -> "story.minepiece.zeff.warn.galaxy";
			case SWORDSMAN -> "story.minepiece.zeff.warn.swordsman";
			default -> "story.minepiece.zeff.warn.other";
		};
	}

	/** Bouton « Accepter » après l'avertissement de fin d'épreuve (QuestManager.accept) : tout est revérifié ici. */
	static void acceptLearn(ServerPlayer p, int entityId) {
		Entity npc = p.level().getEntity(entityId);
		Integer n = p.getAttached(TRIAL);
		if (npc == null || !StoryNpcs.ZEFF.equals(StoryNpcs.idOf(npc)) || p.distanceToSqr(npc) > RANGE * RANGE
				|| BlackLegStyle.learned(p) || n == null || n < GOAL) {
			return;
		}
		finish(p);
		ServerPlayNetworking.send(p, new QuestNet.Dialogue(npc.getId(), StoryNpcs.ZEFF, List.of("story.minepiece.zeff.complete"), ""));
	}

	/** Bouton « Accepter » du dialogue (QuestManager.accept) : tout est revérifié ici. */
	static void accept(ServerPlayer p, int entityId) {
		Entity npc = p.level().getEntity(entityId);
		if (npc == null || !StoryNpcs.ZEFF.equals(StoryNpcs.idOf(npc)) || p.distanceToSqr(npc) > RANGE * RANGE
				|| BlackLegStyle.learned(p) || inProgress(p)) {
			return;
		}
		p.setAttached(TRIAL, 0);
		p.sendSystemMessage(Component.translatable("message.minepiece.zeff.accepted", GOAL).withStyle(ChatFormatting.GOLD));
		p.sendSystemMessage(Component.translatable("message.minepiece.zeff.how").withStyle(ChatFormatting.GRAY));
		p.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.7F, 0.7F);
	}

	/** Retour à Zeff après l'épreuve : le style est appris. */
	private static void finish(ServerPlayer p) {
		p.removeAttached(TRIAL);
		// un seul style de combat : l'ancien est oublié (le joueur a confirmé auprès de Zeff), et il en est prévenu
		minepiece.noah.style.CombatStyles.learn(p, minepiece.noah.data.CombatStyle.BLACK_LEG);
		p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("style.minepiece.blackleg").withStyle(ChatFormatting.GOLD)));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("message.minepiece.zeff.taught_sub")));
		p.sendSystemMessage(Component.translatable("message.minepiece.zeff.learned").withStyle(ChatFormatting.GOLD));
		p.sendSystemMessage(Component.translatable("message.minepiece.zeff.keys").withStyle(ChatFormatting.GRAY));
		p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	// ------------------------------------------------------------------ éliminations

	private static void onDeath(LivingEntity dead, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer p) || p == dead) {
			return;
		}
		Integer n = p.getAttached(TRIAL);
		if (n == null || n >= GOAL || BlackLegStyle.learned(p) || !enemy(dead, p)) {
			return;
		}
		if (!kick(p, source)) {
			p.sendSystemMessage(Component.translatable("message.minepiece.zeff.not_counted").withStyle(ChatFormatting.RED), true);
			return;
		}
		int v = n + 1;
		p.setAttached(TRIAL, v);
		if (v >= GOAL) {
			p.sendSystemMessage(Component.translatable("message.minepiece.zeff.done", GOAL).withStyle(ChatFormatting.GOLD));
			p.sendSystemMessage(Component.translatable("message.minepiece.zeff.progress", v, GOAL).withStyle(ChatFormatting.GOLD), true);
			p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.0F);
		} else {
			p.sendSystemMessage(Component.translatable("message.minepiece.zeff.progress", v, GOAL).withStyle(ChatFormatting.YELLOW), true);
			p.level().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 0.8F + 0.04F * v);
		}
	}

	/** Le coup qui a tué : du joueur lui-même, main principale vide, Jambe Noire affichée, et c'est bien un coup de pied. */
	static boolean kick(ServerPlayer p, DamageSource source) {
		return source.is(DamageTypes.PLAYER_ATTACK) && source.getDirectEntity() == p && p.getMainHandItem().isEmpty()
				&& Boolean.TRUE.equals(p.getAttached(BlackLegStyle.GUARD))
				&& (BlackLegAttacks.active(p) || BlackLegAttacks.kickedWithin(p, KICK_WINDOW));
	}

	/** Un ennemi : monstre, pirate ou Marine du mod, ou toute créature qui s'en prenait au joueur. Jamais un joueur ni un PNJ de l'histoire. */
	static boolean enemy(LivingEntity e, ServerPlayer p) {
		if (e instanceof Player || StoryNpcs.idOf(e) != null) {
			return false;
		}
		if (e instanceof Enemy || e instanceof NpcEntity || e instanceof MarineEntity) {
			return true;
		}
		return e instanceof Mob m && m.getTarget() == p;
	}
}
