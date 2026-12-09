package minepiece.noah.quest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import minepiece.noah.MinePiece;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.stats.StatSystem;
import minepiece.noah.style.CombatStyles;
import minepiece.noah.sword.SwordGear;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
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
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/**
 * L'épreuve de Kenji, le maître d'armes du dojo du village de départ : la façon de devenir Épéiste en jeu normal.
 * <ol>
 *   <li>Le joueur parle à Kenji (clic droit) : il propose l'épreuve (dialogue, boutons Accepter / Plus tard).</li>
 *   <li>Épreuve acceptée : il faut vaincre GOAL ennemis au sabre. Une élimination compte, côté serveur, si le coup qui tue
 *       est un coup du joueur lui-même porté avec un sabre (sabre tenu en main, ou sabre équipé dégainé :
 *       Player.getWeaponItem, voir PlayerSwordMixin ; StatSystem.isSword).</li>
 *   <li>Au GOAL-ième ennemi : retour à Kenji, qui enseigne le style (CombatStyles.learn) : titre, message, son.</li>
 * </ol>
 * La progression est un attachement du joueur (sauvegardé, gardé à la mort, envoyé au joueur seul).
 * <p>
 * Un seul style de combat à la fois (CombatStyles) : si le joueur en a déjà un autre (Jambe Noire, Galaxy Style...), Kenji
 * le prévient dès la proposition de l'épreuve ; rien ne change pendant l'épreuve. À la fin, s'il a toujours un autre style,
 * Kenji redemande avant d'enseigner (proposition OFFER_LEARN, bouton Accepter = confirmation) ; « Plus tard » ne change
 * rien et l'épreuve reste réussie. Le fruit du démon n'est jamais touché.
 */
public final class SwordsmanTrial {
	/** Identifiant de la proposition du dialogue (QuestNet.Accept). */
	public static final String OFFER = "kenji_trial";
	/** Épreuve réussie, mais le joueur a un autre style : confirmer qu'il l'oublie pour devenir Épéiste. */
	public static final String OFFER_LEARN = "kenji_learn";
	/** Ennemis à vaincre. */
	public static final int GOAL = 10;
	private static final double RANGE = 12.0;

	/**
	 * Épreuve en cours : ennemis vaincus au sabre (0..GOAL ; GOAL = réussie, retourner voir Kenji). Absent : pas d'épreuve
	 * (pas commencée, ou finie : le style est alors appris). Sauvegardé, gardé à la mort, envoyé au joueur seul.
	 */
	public static final AttachmentType<Integer> TRIAL = AttachmentRegistry.<Integer>create(
			MinePiece.id("kenji_trial"),
			builder -> builder.persistent(Codec.INT).copyOnDeath()
					.syncWith(ByteBufCodecs.VAR_INT, AttachmentSyncPredicate.targetOnly()));

	private SwordsmanTrial() {}

	static void init() {
		ServerLivingEntityEvents.AFTER_DEATH.register(SwordsmanTrial::onDeath);
	}

	/** Épreuve acceptée et pas encore récompensée. */
	public static boolean inProgress(Player p) {
		return p.hasAttached(TRIAL);
	}

	/** Ennemis déjà vaincus, ou -1 sans épreuve. */
	public static int progress(Player p) {
		Integer n = p.getAttached(TRIAL);
		return n == null ? -1 : n;
	}

	// ------------------------------------------------------------------ dialogue

	/** Clic droit sur Kenji (QuestManager.talk). */
	static void talk(ServerPlayer p, Entity npc) {
		Integer n = p.getAttached(TRIAL);
		String offer = "";
		List<String> segments = new ArrayList<>();
		// autre style de combat déjà tenu : l'Épéiste le remplacera (un seul à la fois)
		String warn = otherStyleWarning(p);
		if (SwordGear.isSwordsman(p)) {
			if (n != null) {
				p.removeAttached(TRIAL);   // devenu épéiste autrement (/style) : l'épreuve n'a plus d'objet
			}
			segments.add("story.minepiece.kenji.idle");
		} else if (!p.hasAttached(ModAttachments.PROFILE)) {
			// le style est noté sur la fiche du personnage (menu de création) : pas d'enseignement sans elle
			segments.add("story.minepiece.kenji.stranger");
		} else if (n == null) {
			segments.add("story.minepiece.kenji.offer");
			if (warn != null) {
				segments.add(warn);
			}
			offer = OFFER;
		} else if (n >= GOAL) {
			if (warn != null) {
				// toujours un autre style : Kenji redemande avant d'enseigner (Accepter = confirmer)
				segments.add("story.minepiece.kenji.ready");
				segments.add(warn);
				offer = OFFER_LEARN;
			} else {
				segments.add("story.minepiece.kenji.complete");
				finish(p);
			}
		} else {
			// le client lit « racine|arguments » : %2$s = ennemis vaincus, %3$s = ennemis restants
			segments.add("story.minepiece.kenji.remind|" + n + "|" + (GOAL - n));
		}
		ServerPlayNetworking.send(p, new QuestNet.Dialogue(npc.getId(), StoryNpcs.MAITRE_ARMES, segments, offer));
	}

	/**
	 * Réplique de Kenji qui prévient que l'Épéiste fera oublier le style actuel (story.minepiece.kenji.warn.&lt;style&gt;), ou
	 * null si le joueur n'a pas d'autre style.
	 */
	private static String otherStyleWarning(ServerPlayer p) {
		List<CombatStyle> lose = CombatStyles.wouldLose(p, CombatStyle.SWORDSMAN);
		if (lose.isEmpty()) {
			return null;
		}
		return switch (lose.get(0)) {
			case BLACK_LEG -> "story.minepiece.kenji.warn.blackleg";
			case GALAXY -> "story.minepiece.kenji.warn.galaxy";
			default -> "story.minepiece.kenji.warn.other";
		};
	}

	/** Le PNJ est bien Kenji, et assez proche. */
	private static Entity master(ServerPlayer p, int entityId) {
		Entity npc = p.level().getEntity(entityId);
		if (npc == null || !StoryNpcs.MAITRE_ARMES.equals(StoryNpcs.idOf(npc)) || p.distanceToSqr(npc) > RANGE * RANGE) {
			return null;
		}
		return npc;
	}

	/** Bouton « Accepter » du dialogue (QuestManager.accept) : tout est revérifié ici. */
	static void accept(ServerPlayer p, int entityId) {
		Entity npc = master(p, entityId);
		if (npc == null || SwordGear.isSwordsman(p) || inProgress(p) || !p.hasAttached(ModAttachments.PROFILE)) {
			return;
		}
		p.setAttached(TRIAL, 0);
		p.sendSystemMessage(Component.translatable("message.minepiece.kenji.accepted", GOAL).withStyle(ChatFormatting.GOLD));
		p.sendSystemMessage(Component.translatable("message.minepiece.kenji.how").withStyle(ChatFormatting.GRAY));
		p.level().playSound(null, npc.blockPosition(), SoundEvents.VILLAGER_YES, SoundSource.NEUTRAL, 0.7F, 0.8F);
	}

	/** Bouton « Accepter » après l'avertissement de fin d'épreuve (QuestManager.accept) : tout est revérifié ici. */
	static void acceptLearn(ServerPlayer p, int entityId) {
		Entity npc = master(p, entityId);
		Integer n = p.getAttached(TRIAL);
		if (npc == null || SwordGear.isSwordsman(p) || n == null || n < GOAL || !p.hasAttached(ModAttachments.PROFILE)) {
			return;
		}
		finish(p);
		ServerPlayNetworking.send(p, new QuestNet.Dialogue(npc.getId(), StoryNpcs.MAITRE_ARMES,
				List.of("story.minepiece.kenji.complete"), ""));
	}

	/** Retour à Kenji après l'épreuve : le style est appris. */
	private static void finish(ServerPlayer p) {
		p.removeAttached(TRIAL);
		// un seul style de combat : l'ancien est oublié (le joueur a confirmé auprès de Kenji), et il en est prévenu
		CombatStyles.learn(p, CombatStyle.SWORDSMAN);
		p.connection.send(new ClientboundSetTitlesAnimationPacket(10, 70, 20));
		p.connection.send(new ClientboundSetTitleTextPacket(Component.translatable("style.minepiece.swordsman").withStyle(ChatFormatting.GOLD)));
		p.connection.send(new ClientboundSetSubtitleTextPacket(Component.translatable("message.minepiece.kenji.taught_sub")));
		p.sendSystemMessage(Component.translatable("message.minepiece.kenji.learned").withStyle(ChatFormatting.GOLD));
		p.sendSystemMessage(Component.translatable("message.minepiece.kenji.keys").withStyle(ChatFormatting.GRAY));
		p.level().playSound(null, p.blockPosition(), SoundEvents.UI_TOAST_CHALLENGE_COMPLETE, SoundSource.PLAYERS, 0.8F, 1.0F);
	}

	// ------------------------------------------------------------------ éliminations

	private static void onDeath(LivingEntity dead, DamageSource source) {
		if (!(source.getEntity() instanceof ServerPlayer p) || p == dead) {
			return;
		}
		Integer n = p.getAttached(TRIAL);
		if (n == null || n >= GOAL || SwordGear.isSwordsman(p) || !ZeffTrial.enemy(dead, p)) {
			return;
		}
		if (!slash(p, source)) {
			p.sendSystemMessage(Component.translatable("message.minepiece.kenji.not_counted").withStyle(ChatFormatting.RED), true);
			return;
		}
		int v = n + 1;
		p.setAttached(TRIAL, v);
		if (v >= GOAL) {
			p.sendSystemMessage(Component.translatable("message.minepiece.kenji.done", GOAL).withStyle(ChatFormatting.GOLD));
			p.sendSystemMessage(Component.translatable("message.minepiece.kenji.progress", v, GOAL).withStyle(ChatFormatting.GOLD), true);
			p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.7F, 1.0F);
		} else {
			p.sendSystemMessage(Component.translatable("message.minepiece.kenji.progress", v, GOAL).withStyle(ChatFormatting.YELLOW), true);
			p.level().playSound(null, p.blockPosition(), SoundEvents.EXPERIENCE_ORB_PICKUP, SoundSource.PLAYERS, 0.5F, 0.8F + 0.04F * v);
		}
	}

	/** Le coup qui a tué : un coup du joueur lui-même, porté avec un sabre (tenu en main, ou sabre équipé dégainé). */
	static boolean slash(ServerPlayer p, DamageSource source) {
		if (!source.is(DamageTypes.PLAYER_ATTACK) || source.getDirectEntity() != p) {
			return false;
		}
		ItemStack weapon = source.getWeaponItem();
		if (weapon == null || weapon.isEmpty()) {
			weapon = p.getWeaponItem();
		}
		return StatSystem.isSword(weapon);
	}
}
