package minepiece.noah.quest;

import java.util.ArrayList;
import java.util.List;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import minepiece.noah.MinePiece;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.economy.BerryBank;
import minepiece.noah.haki.HakiData;
import minepiece.noah.level.LevelSystem;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentSyncPredicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.event.player.UseEntityCallback;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LightningBolt;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/**
 * Système de quêtes (serveur) : le journal de chaque joueur (sauvegardé, gardé à la mort, envoyé à lui seul), les
 * dialogues des PNJ, la progression des objectifs et les récompenses. Le client ne fait qu'afficher et demander.
 *
 * - Clic droit sur un PNJ de l'histoire (StoryNpcs) : rendre une quête finie, sinon rappel de l'objectif, sinon
 *   proposition de la quête suivante (boutons Accepter / Plus tard), sinon une phrase de tous les jours.
 * - Monstres et boss vaincus, îles atteintes : comptés ici ; une quête sans PNJ à qui la rendre se termine seule.
 * - La première quête démarre dès que le joueur a créé son personnage.
 */
public final class QuestManager {
	/** Journal de quêtes du joueur. */
	public static final AttachmentType<QuestLog> LOG = AttachmentRegistry.<QuestLog>create(
			MinePiece.id("quests"),
			builder -> builder
					.persistent(QuestLog.CODEC)
					.copyOnDeath()
					.syncWith(QuestLog.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Où aller pour l'objectif en cours (flèche du HUD) : position et nom du lieu. Non sauvegardé. */
	public record Waypoint(BlockPos pos, String label) {
		public static final Codec<Waypoint> CODEC = RecordCodecBuilder.create(i -> i.group(
				BlockPos.CODEC.fieldOf("pos").forGetter(Waypoint::pos),
				Codec.STRING.fieldOf("label").forGetter(Waypoint::label)).apply(i, Waypoint::new));
		public static final StreamCodec<ByteBuf, Waypoint> STREAM_CODEC = StreamCodec.composite(
				BlockPos.STREAM_CODEC, Waypoint::pos,
				ByteBufCodecs.STRING_UTF8, Waypoint::label,
				Waypoint::new);
	}

	public static final AttachmentType<Waypoint> WAYPOINT = AttachmentRegistry.<Waypoint>create(
			MinePiece.id("quest_waypoint"),
			builder -> builder.syncWith(Waypoint.STREAM_CODEC, AttachmentSyncPredicate.targetOnly()));

	/** Distance maximale pour parler à un PNJ / accepter sa quête. */
	private static final double TALK_RANGE = 8.0;

	private QuestManager() {}

	public static void init() {
		StoryNpcs.init();
		StoryPlaces.init();
		QuestNet.init();
		ServerTickEvents.END_SERVER_TICK.register(QuestManager::tick);
		ServerLivingEntityEvents.AFTER_DEATH.register(QuestManager::onDeath);
		UseEntityCallback.EVENT.register((player, world, hand, entity, hit) -> {
			if (StoryNpcs.idOf(entity) == null || player.isSpectator()) {
				return InteractionResult.PASS;
			}
			if (hand == InteractionHand.MAIN_HAND && !world.isClientSide() && player instanceof ServerPlayer sp) {
				talk(sp, entity);
			}
			return InteractionResult.SUCCESS;
		});
		CommandRegistrationCallback.EVENT.register((dispatcher, registries, env) -> QuestCommands.register(dispatcher));
	}

	public static QuestLog log(Player p) {
		QuestLog log = p.getAttached(LOG);
		return log == null ? QuestLog.EMPTY : log;
	}

	private static void setLog(ServerPlayer p, QuestLog log) {
		p.setAttached(LOG, log);
	}

	// ------------------------------------------------------------------ tick

	private static void tick(MinecraftServer server) {
		int t = server.getTickCount();
		if (t % 20 == 0) {
			for (ServerPlayer p : server.getPlayerList().getPlayers()) {
				tickPlayer(p);
			}
		}
		if (t % 40 == 10) {
			StoryPlaces.tick(server);
		}
		faceTalkers(server);
	}

	/** Conversation en cours : le PNJ reste face au joueur (au plus TALK_TICKS, ou jusqu'à ce qu'il s'éloigne). */
	private record Conversation(java.util.UUID npc, java.util.UUID player, long until) {}

	private static final List<Conversation> TALKS = new ArrayList<>();
	private static final int TALK_TICKS = 300;

	private static void faceTalkers(MinecraftServer server) {
		if (TALKS.isEmpty()) {
			return;
		}
		TALKS.removeIf(c -> {
			ServerPlayer p = server.getPlayerList().getPlayer(c.player());
			if (p == null || p.level().getGameTime() > c.until()) {
				return true;
			}
			if (!(((ServerLevel) p.level()).getEntity(c.npc()) instanceof Mob mob) || !mob.isAlive() || mob.distanceToSqr(p) > 100.0) {
				return true;
			}
			face(mob, p);
			return false;
		});
	}

	private static void face(Mob mob, ServerPlayer p) {
		mob.getNavigation().stop();
		float yaw = (float) Math.toDegrees(Math.atan2(-(p.getX() - mob.getX()), p.getZ() - mob.getZ()));
		mob.setYRot(yaw);
		mob.setYBodyRot(yaw);
		mob.setYHeadRot(yaw);
		mob.getLookControl().setLookAt(p, 30.0F, 30.0F);
	}

	private static void tickPlayer(ServerPlayer p) {
		QuestLog log = log(p);
		// première quête : dès que le personnage est créé (menu de race et de faction)
		if (log.isEmpty() && p.hasAttached(ModAttachments.PROFILE)) {
			start(p, Quests.get(Quests.DEPART));
			log = log(p);
		}
		// îles atteintes
		for (Quest q : activeQuests(log)) {
			for (int i = 0; i < q.goals().size(); i++) {
				Quest.Goal g = q.goals().get(i);
				if (g.kind() == Quest.Kind.REACH && log.progress(q.id(), i) < 1 && StoryPlaces.arrived(p, g.target())) {
					advance(p, q, i, 1);
					log = log(p);
				}
			}
		}
		updateWaypoint(p);
	}

	private static List<Quest> activeQuests(QuestLog log) {
		List<Quest> out = new ArrayList<>();
		for (Quest q : Quests.all()) {
			if (log.isActive(q.id())) {
				out.add(q);
			}
		}
		return out;
	}

	// ------------------------------------------------------------------ objectifs

	private static void onDeath(LivingEntity dead, net.minecraft.world.damagesource.DamageSource source) {
		if (!(dead.level() instanceof ServerLevel level)) {
			return;
		}
		ServerPlayer killer = source.getEntity() instanceof ServerPlayer sp ? sp
				: dead.getKillCredit() instanceof ServerPlayer sp2 ? sp2 : null;
		List<ServerPlayer> candidates = new ArrayList<>();
		if (killer != null) {
			candidates.add(killer);
		}
		for (ServerPlayer p : level.players()) {
			if (p != killer && p.distanceToSqr(dead) < 48 * 48) {
				candidates.add(p);
			}
		}
		for (ServerPlayer p : candidates) {
			QuestLog log = log(p);
			for (Quest q : activeQuests(log)) {
				for (int i = 0; i < q.goals().size(); i++) {
					Quest.Goal g = q.goals().get(i);
					// un boss compte pour tous les joueurs proches ; un monstre ordinaire pour celui qui l'a vaincu
					if (g.accepts(dead) && (p == killer || Quests.isBossTarget(g.target())) && log(p).progress(q.id(), i) < g.count()) {
						advance(p, q, i, log(p).progress(q.id(), i) + 1);
					}
				}
			}
		}
		if (dead instanceof minepiece.noah.boss.buggy.BuggyEntity) {
			// l'éclair qui frappe l'échafaud (comme à Loguetown dans l'histoire), sans dégâts ni feu
			LightningBolt bolt = net.minecraft.world.entity.EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
			if (bolt != null) {
				bolt.snapTo(dead.getX(), dead.getY(), dead.getZ());
				bolt.setVisualOnly(true);
				level.addFreshEntity(bolt);
			}
		}
	}

	/** Change la progression d'un objectif ; annonce l'objectif rempli ; termine la quête si elle se termine seule. */
	private static void advance(ServerPlayer p, Quest q, int goal, int value) {
		QuestLog log = log(p);
		if (!log.isActive(q.id())) {
			return;
		}
		int count = q.goals().get(goal).count();
		int v = Math.min(count, value);
		setLog(p, log.withProgress(q.id(), goal, v));
		if (v >= count) {
			if (ready(p, q, null)) {
				if (q.turnIn() == null) {
					complete(p, q);
				} else {
					notice(p, QuestNet.Notice.READY, q, goal);
				}
			} else {
				notice(p, QuestNet.Notice.GOAL_DONE, q, goal);
			}
		}
	}

	/** Tous les objectifs sont-ils remplis ? talkingTo : PNJ à qui le joueur parle en ce moment (objectif « parler »). */
	static boolean ready(ServerPlayer p, Quest q, String talkingTo) {
		QuestLog log = log(p);
		for (int i = 0; i < q.goals().size(); i++) {
			Quest.Goal g = q.goals().get(i);
			boolean ok = switch (g.kind()) {
				case TALK -> g.target().equals(talkingTo) || log.progress(q.id(), i) >= 1;
				case KILL, REACH -> log.progress(q.id(), i) >= g.count();
				case COLLECT -> count(p, g) >= g.count();
			};
			if (!ok) {
				return false;
			}
		}
		return true;
	}

	/** Nombre d'objets de l'inventaire qui comptent pour cet objectif. */
	public static int count(Player p, Quest.Goal g) {
		int n = 0;
		for (int i = 0; i < p.getInventory().getContainerSize(); i++) {
			ItemStack s = p.getInventory().getItem(i);
			if (g.accepts(s)) {
				n += s.getCount();
			}
		}
		// sabres équipés (emplacements d'épéiste) : « Avoir une épée » reste vrai une fois le sabre passé à la ceinture.
		// Pas pour un objectif qui reprend les objets : ils ne seraient pas retirés de l'inventaire.
		if (!g.consume()) {
			for (ItemStack s : minepiece.noah.sword.SwordGear.slots(p).stacks()) {
				if (!s.isEmpty() && g.accepts(s)) {
					n += s.getCount();
				}
			}
		}
		return n;
	}

	// ------------------------------------------------------------------ début et fin

	static void start(ServerPlayer p, Quest q) {
		if (q == null || log(p).isActive(q.id()) || log(p).isDone(q.id())) {
			return;
		}
		setLog(p, log(p).withStarted(q));
		ServerLevel overworld = p.level().getServer().overworld();
		// quêtes de navigation : l'île est cherchée et le Log Pose réglé dessus
		for (Quest.Goal g : q.goals()) {
			if (g.kind() == Quest.Kind.REACH) {
				BlockPos from = g.target().equals(Quests.LOGUETOWN) && StoryPlaces.center(overworld, Quests.SHELLS_TOWN) != null
						? StoryPlaces.center(overworld, Quests.SHELLS_TOWN) : p.blockPosition();
				BlockPos target = StoryPlaces.resolve(overworld, g.target(), from);
				if (target != null) {
					StoryPlaces.tuneLogPose(p, target);
					p.sendSystemMessage(Component.translatable("story.minepiece.event.logpose", StoryPlaces.name(g.target())));
				} else {
					p.sendSystemMessage(Component.translatable("story.minepiece.event.no_island", StoryPlaces.name(g.target()), g.target()));
				}
			}
		}
		notice(p, QuestNet.Notice.STARTED, q, 0);
		p.level().playSound(null, p.blockPosition(), SoundEvents.NOTE_BLOCK_BELL.value(), SoundSource.PLAYERS, 0.7F, 1.2F);
		updateWaypoint(p);
	}

	static void complete(ServerPlayer p, Quest q) {
		if (!log(p).isActive(q.id())) {
			return;
		}
		// objets demandés : retirés de l'inventaire
		for (Quest.Goal g : q.goals()) {
			if (g.kind() == Quest.Kind.COLLECT && g.consume()) {
				int left = g.count();
				for (int i = 0; i < p.getInventory().getContainerSize() && left > 0; i++) {
					ItemStack s = p.getInventory().getItem(i);
					if (g.accepts(s)) {
						int n = Math.min(left, s.getCount());
						s.shrink(n);
						left -= n;
					}
				}
			}
		}
		setLog(p, log(p).withDone(q.id()));
		reward(p, q.rewards());
		notice(p, QuestNet.Notice.COMPLETED, q, 0);
		p.level().playSound(null, p.blockPosition(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.8F, 1.0F);
		if (Quests.CLOWN.equals(q.id())) {
			// fin de l'arc 1 : récit du narrateur (éveil du Haki), puis bandeau « À suivre »
			ServerPlayNetworking.send(p, new QuestNet.Dialogue(-1, "narrator", List.of(q.key("complete")), ""));
			notice(p, QuestNet.Notice.ARC_END, q, 0);
		}
		// quêtes suivantes qui démarrent seules
		for (Quest next : Quests.all()) {
			if (next.autoStart() && q.id().equals(next.requires())) {
				start(p, next);
			}
		}
		updateWaypoint(p);
	}

	private static void reward(ServerPlayer p, Quest.Rewards r) {
		if (r.berries() > 0) {
			BerryBank.add(p, r.berries());
		}
		if (r.bounty() > 0) {
			p.setAttached(ModAttachments.BOUNTY, ModAttachments.bounty(p) + r.bounty());
		}
		for (ItemStack s : r.items().get()) {
			give(p, s.copy());
		}
		if (r.haki() && HakiData.storedMastery(p, HakiData.ARM) < 1) {
			HakiData.setMastery(p, HakiData.ARM, 1);
		}
		if (r.xp() > 0) {
			LevelSystem.addXp(p, r.xp());
		}
	}

	/** Donne un objet ; inventaire plein : il tombe aux pieds du joueur (jamais perdu). */
	static void give(ServerPlayer p, ItemStack stack) {
		p.getInventory().add(stack);
		if (!stack.isEmpty() && p.level() instanceof ServerLevel level) {
			level.addFreshEntity(new net.minecraft.world.entity.item.ItemEntity(level, p.getX(), p.getY() + 0.5, p.getZ(), stack));
		}
	}

	private static void notice(ServerPlayer p, int kind, Quest q, int goal) {
		ServerPlayNetworking.send(p, new QuestNet.Notice(kind, q.id(), goal));
	}

	// ------------------------------------------------------------------ dialogues

	/** Le joueur parle à un PNJ de l'histoire. */
	static void talk(ServerPlayer p, Entity npc) {
		String id = StoryNpcs.idOf(npc);
		if (id == null || p.distanceToSqr(npc) > TALK_RANGE * TALK_RANGE) {
			return;
		}
		if (npc instanceof Mob mob) {
			// le PNJ s'arrête et se tourne vers le joueur pendant la conversation (TALKS, voir faceTalkers)
			TALKS.removeIf(c -> c.npc().equals(mob.getUUID()));
			TALKS.add(new Conversation(mob.getUUID(), p.getUUID(), p.level().getGameTime() + TALK_TICKS));
			face(mob, p);
		}
		if (StoryNpcs.FORGERON.equals(id)) {
			Shop.open(p, npc);   // le forgeron : sa boutique (pas de quête à lui)
			return;
		}
		if (StoryNpcs.ZEFF.equals(id)) {
			ZeffTrial.talk(p, npc);   // Zeff : l'épreuve de la Jambe Noire (pas de quête de l'histoire)
			return;
		}
		if (StoryNpcs.MAITRE_ARMES.equals(id)) {
			SwordsmanTrial.talk(p, npc);   // Kenji : l'épreuve du style Épéiste (pas de quête de l'histoire)
			return;
		}
		List<String> segments = new ArrayList<>();
		boolean reminded = false;
		for (Quest q : activeQuests(log(p))) {
			boolean concerned = id.equals(q.turnIn()) || id.equals(q.giver())
					|| q.goals().stream().anyMatch(g -> g.kind() == Quest.Kind.TALK && id.equals(g.target()));
			if (!concerned) {
				continue;
			}
			if (id.equals(q.turnIn()) && ready(p, q, id)) {
				segments.add(q.key("complete"));
				complete(p, q);
			} else {
				segments.add(q.key("remind"));
				reminded = true;
			}
		}
		String offer = "";
		if (!reminded) {
			QuestLog log = log(p);
			for (Quest q : Quests.all()) {
				if (id.equals(q.giver()) && Quests.available(log, q)) {
					segments.add(q.key("offer"));
					offer = q.id();
					break;
				}
			}
		}
		if (segments.isEmpty()) {
			segments.add("story.minepiece.npc." + id + ".idle");
		}
		ServerPlayNetworking.send(p, new QuestNet.Dialogue(npc.getId(), id, segments, offer));
	}

	/** Réponse « Accepter » du dialogue. */
	static void accept(ServerPlayer p, String questId, int entityId) {
		if (ZeffTrial.OFFER.equals(questId)) {
			ZeffTrial.accept(p, entityId);
			return;
		}
		if (ZeffTrial.OFFER_LEARN.equals(questId)) {
			ZeffTrial.acceptLearn(p, entityId);
			return;
		}
		if (SwordsmanTrial.OFFER.equals(questId)) {
			SwordsmanTrial.accept(p, entityId);
			return;
		}
		if (SwordsmanTrial.OFFER_LEARN.equals(questId)) {
			SwordsmanTrial.acceptLearn(p, entityId);
			return;
		}
		Quest q = Quests.get(questId);
		if (q == null || q.giver() == null || !Quests.available(log(p), q)) {
			return;
		}
		Entity npc = p.level().getEntity(entityId);
		if (npc == null || !q.giver().equals(StoryNpcs.idOf(npc)) || p.distanceToSqr(npc) > (TALK_RANGE + 4) * (TALK_RANGE + 4)) {
			return;
		}
		start(p, q);
	}

	// ------------------------------------------------------------------ flèche du HUD

	/** Où envoyer le joueur maintenant (première quête en cours, sinon le PNJ qui a une nouvelle quête). */
	private static void updateWaypoint(ServerPlayer p) {
		Waypoint w = computeWaypoint(p);
		Waypoint old = p.getAttached(WAYPOINT);
		if (w == null) {
			if (old != null) {
				p.removeAttached(WAYPOINT);
			}
		} else if (!w.equals(old)) {
			p.setAttached(WAYPOINT, w);
		}
	}

	private static Waypoint computeWaypoint(ServerPlayer p) {
		ServerLevel overworld = p.level().getServer().overworld();
		QuestLog log = log(p);
		for (Quest q : activeQuests(log)) {
			for (int i = 0; i < q.goals().size(); i++) {
				Quest.Goal g = q.goals().get(i);
				boolean done = switch (g.kind()) {
					case TALK -> log.progress(q.id(), i) >= 1;
					case KILL, REACH -> log.progress(q.id(), i) >= g.count();
					case COLLECT -> count(p, g) >= g.count();
				};
				if (done) {
					continue;
				}
				switch (g.kind()) {
					case TALK -> {
						return npcWaypoint(overworld, g.target());
					}
					case REACH -> {
						BlockPos c = StoryPlaces.center(overworld, g.target());
						return c == null ? null : new Waypoint(c, "story.minepiece.place." + g.target());
					}
					case KILL -> {
						BlockPos poi = StoryPlaces.poi(overworld, g.target());
						return poi == null ? null : new Waypoint(poi, "story.minepiece.poi." + g.target());
					}
					case COLLECT -> {
						// une arme : chez le forgeron ; les autres objets se trouvent partout
						return "weapon".equals(g.target()) ? npcWaypoint(overworld, StoryNpcs.FORGERON) : null;
					}
				}
			}
			if (q.turnIn() != null) {
				return npcWaypoint(overworld, q.turnIn());
			}
		}
		for (Quest q : Quests.all()) {
			if (q.giver() != null && Quests.available(log, q)) {
				return npcWaypoint(overworld, q.giver());
			}
		}
		return null;
	}

	private static Waypoint npcWaypoint(ServerLevel overworld, String npc) {
		BlockPos pos = StoryNpcs.RIKA.equals(npc) ? StoryPlaces.poi(overworld, "rika") : StoryNpcs.lastKnown(overworld, npc);
		return pos == null ? null : new Waypoint(pos, "story.minepiece.npc." + npc);
	}

	// ------------------------------------------------------------------ commandes

	static void reset(ServerPlayer p) {
		p.removeAttached(LOG);
		p.removeAttached(WAYPOINT);
	}

	static void forceStart(ServerPlayer p, Quest q) {
		setLog(p, log(p).without(q.id()));
		start(p, q);
	}

	static void forceComplete(ServerPlayer p, Quest q) {
		if (!log(p).isActive(q.id())) {
			setLog(p, log(p).without(q.id()).withStarted(q));
		}
		complete(p, q);
	}

	/** Ce PNJ peut-il recevoir des clics (pour le client : pas d'attaque par erreur) ? */
	public static boolean isStoryNpc(Entity e) {
		return StoryNpcs.idOf(e) != null;
	}

	static boolean inOverworld(ServerPlayer p) {
		return p.level().dimension() == Level.OVERWORLD;
	}
}
