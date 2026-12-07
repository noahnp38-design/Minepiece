package minepiece.noah.test;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.brigadier.tree.CommandNode;
import minepiece.noah.client.ProfileScreen;
import minepiece.noah.data.CombatStyle;
import minepiece.noah.data.Faction;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.PlayerProfile;
import minepiece.noah.data.Race;
import minepiece.noah.entity.MarineEntity;
import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.client.CameraType;
import net.minecraft.client.gui.screens.ChatScreen;
import minepiece.noah.world.village.SafeZone;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/**
 * /faction dans le vrai jeu (monde SANS triche : le joueur n'est pas opérateur).
 * <ol>
 *   <li>Survie sans droits : /faction absente de l'arbre des commandes du client, et refusée quand le joueur la tape.</li>
 *   <li>Créatif : la commande apparaît (complétion marine / pirate / revolutionary, sans l'argument joueur réservé aux opérateurs).</li>
 *   <li>Passage dans les 3 factions en tapant la commande au chat : faction relue sur le serveur et sur le client, fiche
 *       de profil ouverte (capture), puis en survie face à un Marine : il attaque un Pirate ou un Révolutionnaire, jamais
 *       un Marine (coups comptés sur le serveur). L'arène est hors de la zone sûre du village (pas de dégâts dedans).</li>
 *   <li>Console (opérateur) : /faction marine &lt;joueur&gt; pendant qu'un Marine le frappe : la poursuite s'arrête.</li>
 *   <li>Opérateur en survie : la commande marche, avec l'argument joueur.</li>
 * </ol>
 * Lignes "[FACTION] ..." ; captures : build/run/clientGameTest/screenshots, préfixe faction_.
 */
public class FactionCommandTest implements FabricClientGameTest {
	private static final AtomicInteger MARINE_HITS = new AtomicInteger();
	private static final List<String> FAILS = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext ctx) {
		// coups des Marines sur le joueur : comptés, puis annulés (le joueur ne meurt pas pendant le test)
		ServerLivingEntityEvents.ALLOW_DAMAGE.register((entity, source, amount) -> {
			if (entity instanceof ServerPlayer && source.getEntity() instanceof MarineEntity) {
				MARINE_HITS.incrementAndGet();
				return false;
			}
			return true;
		});
		ctx.getInput().resizeWindow(1600, 900);
		ctx.runOnClient(mc -> {
			mc.options.guiScale().set(0);
			mc.resizeGui();
		});
		try (TestSingleplayerContext sp = ctx.worldBuilder().adjustSettings(st -> st.setAllowCommands(false)).create()) {
			TestServerContext server = sp.getServer();
			ctx.waitTicks(40);
			server.runCommand("time set noon");
			server.runCommand("weather clear");
			server.runCommand("gamerule advance_time false");
			server.runCommand("gamerule advance_weather false");
			server.runCommand("difficulty normal");
			server.runOnServer(s -> {
				ServerPlayer p = player(s);
				if (s.getPlayerList().isOp(p.nameAndId())) {
					s.getPlayerList().deop(p.nameAndId());
				}
				p.setAttached(ModAttachments.PROFILE, new PlayerProfile(Race.HUMAN, Faction.PIRATE, CombatStyle.SWORDSMAN));
				// arène hors de la zone sûre du village de départ (dégâts annulés à moins de SafeZone.RADIUS blocs)
				BlockPos c = SafeZone.center() == null ? p.blockPosition() : SafeZone.center();
				int x = c.getX() + SafeZone.RADIUS + 220, z = c.getZ();
				ServerLevel level = s.overworld();
				level.getChunk(x >> 4, z >> 4);
				level.getChunk((x + 8) >> 4, z >> 4);
				int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, x, z);
				p.teleportTo(level, x + 0.5, y, z + 0.5, Set.of(), -90.0F, 0.0F, true);
				p.setGameMode(GameType.SURVIVAL);
				log("arène " + x + " " + y + " " + z + " (centre du village " + c.toShortString() + "), sol : "
						+ level.getBlockState(new BlockPos(x, y - 1, z)).getBlock().getName().getString()
						+ ", zone sûre : " + SafeZone.isProtected(level, x, z));
			});
			ctx.waitTicks(10);
			ctx.setScreen(() -> null);
			ctx.waitTicks(10);
			ctx.setScreen(() -> null);
			ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
			boolean op = server.computeOnServer(s -> Commands.hasPermission(Commands.LEVEL_GAMEMASTERS).test(player(s).createCommandSourceStack()));
			log("joueur opérateur au départ : " + op + " (attendu : false)");
			check(!op, "le joueur du monde sans triche ne doit pas être opérateur");

			// ---- 1. survie sans droits : refusée
			check(clientNode(ctx, "faction") == null, "survie sans droits : /faction ne doit pas être dans l'arbre du client");
			chat(ctx, "/faction marine");
			ctx.waitTicks(10);
			Faction f = serverFaction(server);
			log("survie sans droits, /faction marine tapée -> faction serveur " + f + " (attendu PIRATE)");
			check(f == Faction.PIRATE, "survie sans droits : la faction ne doit pas changer");
			ctx.takeScreenshot("faction_01_survie_refusee");

			// ---- 2. créatif : la commande apparaît
			setMode(server, GameType.CREATIVE);
			ctx.waitTicks(5);
			CommandNode<?> node = clientNode(ctx, "faction");
			List<String> names = new ArrayList<>();
			boolean playerArg = false;
			if (node != null) {
				for (CommandNode<?> c : node.getChildren()) {
					names.add(c.getName());
					playerArg |= !c.getChildren().isEmpty();
				}
			}
			log("créatif sans droits : /faction dans l'arbre du client = " + (node != null) + ", choix " + names + ", argument joueur = " + playerArg);
			check(node != null, "créatif : /faction doit apparaître sans reconnexion");
			check(names.containsAll(List.of("marine", "pirate", "revolutionary")) && names.size() == 3, "complétion : marine, pirate, revolutionary");
			check(!playerArg, "créatif sans droits : pas d'argument joueur (opérateurs)");
			ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
			ctx.setScreen(() -> new ChatScreen("", false));
			ctx.waitTicks(3);
			ctx.getInput().typeChars("/faction ");
			ctx.waitTicks(8);
			ctx.takeScreenshot("faction_02_completion");
			ctx.setScreen(() -> null);
			ctx.waitTicks(3);

			// ---- 3. les 3 factions, tapées au chat en créatif
			String[][] steps = {{"marine", "MARINE"}, {"revolutionary", "REVOLUTIONARY"}, {"pirate", "PIRATE"}};
			int n = 10;
			for (String[] st : steps) {
				Faction want = Faction.valueOf(st[1]);
				ctx.runOnClient(mc -> mc.gui.hud.getChat().clearMessages(false));
				chat(ctx, "/faction " + st[0]);
				ctx.waitTicks(10);
				Faction onServer = serverFaction(server);
				Faction onClient = ctx.computeOnClient(mc -> {
					PlayerProfile pr = mc.player.getAttached(ModAttachments.PROFILE);
					return pr == null ? null : pr.faction();
				});
				log("/faction " + st[0] + " -> serveur " + onServer + ", client " + onClient);
				check(onServer == want, "/faction " + st[0] + " : faction lue sur le serveur");
				check(onClient == want, "/faction " + st[0] + " : faction synchronisée au client");

				// fiche de profil (ouverte comme la touche du profil le fait ; dans un profil de jeu neuf, O ouvre la liste
				// d'amis de Minecraft 26.3, prioritaire sur la touche du mod)
				ctx.setScreen(ProfileScreen::new);
				ctx.waitTicks(10);
				boolean open = ctx.computeOnClient(mc -> mc.gui.screen() instanceof ProfileScreen);
				check(open, "la fiche de profil doit s'ouvrir");
				ctx.takeScreenshot("faction_" + n + "_fiche_" + st[0]);
				ctx.setScreen(() -> null);
				ctx.waitTicks(5);

				// en survie face à un Marine
				boolean keep = want == Faction.PIRATE;   // le dernier Marine sert à l'étape 4
				int[] r = marineDuel(ctx, server, "faction_" + (n + 1) + "_marine_" + st[0], keep);
				boolean shouldAttack = want != Faction.MARINE;
				log(st[0] + " en survie : Marine vise le joueur " + (r[0] == 1) + ", coups " + r[1] + " (attendu : " + (shouldAttack ? "attaque" : "aucune attaque") + ")");
				check(shouldAttack ? (r[0] == 1 && r[1] > 0) : (r[0] == 0 && r[1] == 0),
						st[0] + " : le Marine doit " + (shouldAttack ? "attaquer" : "rester calme"));
				if (!keep) {
					setMode(server, GameType.CREATIVE);
				}
				n += 2;
			}

			// ---- 4. console : /faction marine <joueur> pendant l'attaque -> poursuite arrêtée
			String name = server.computeOnServer(s -> player(s).getName().getString());
			MARINE_HITS.set(0);
			server.runCommand("faction marine " + name);
			ctx.waitTicks(2);
			boolean stillTargeted = server.computeOnServer(s -> marines(s).stream().anyMatch(m -> m.getTarget() == player(s)));
			ctx.waitTicks(100);
			boolean targetedLater = server.computeOnServer(s -> marines(s).stream().anyMatch(m -> m.getTarget() == player(s)));
			int hits = MARINE_HITS.get();
			Faction f4 = serverFaction(server);
			log("console /faction marine " + name + " pendant l'attaque -> faction " + f4 + ", ciblé juste après " + stillTargeted
					+ ", 5 s après " + targetedLater + ", coups " + hits);
			check(f4 == Faction.MARINE && !stillTargeted && !targetedLater && hits == 0, "console : le Marine doit cesser l'attaque");
			ctx.takeScreenshot("faction_20_console_calme");
			server.runOnServer(s -> marines(s).forEach(m -> m.discard()));
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));

			// ---- 5. opérateur en survie : autorisé, avec l'argument joueur
			server.runOnServer(s -> s.getPlayerList().op(player(s).nameAndId()));
			ctx.waitTicks(5);
			CommandNode<?> opNode = clientNode(ctx, "faction");
			boolean opArg = opNode != null && opNode.getChild("pirate") != null && !opNode.getChild("pirate").getChildren().isEmpty();
			chat(ctx, "/faction pirate " + name);
			ctx.waitTicks(10);
			Faction f5 = serverFaction(server);
			log("opérateur en survie : /faction dans l'arbre " + (opNode != null) + ", argument joueur " + opArg + ", /faction pirate " + name + " -> " + f5);
			check(opNode != null && opArg && f5 == Faction.PIRATE, "opérateur en survie : commande et argument joueur autorisés");
			server.runOnServer(s -> s.getPlayerList().deop(player(s).nameAndId()));
			ctx.waitTicks(5);
			check(clientNode(ctx, "faction") == null, "survie après deop : /faction doit redisparaître");

			// ---- 6. /faction seule (en créatif) : affiche la faction
			setMode(server, GameType.CREATIVE);
			ctx.waitTicks(5);
			chat(ctx, "/faction");
			chat(ctx, "/faction pirate");
			ctx.waitTicks(10);
			ctx.setScreen(() -> new ChatScreen("", false));
			ctx.waitTicks(5);
			ctx.takeScreenshot("faction_30_chat");
			ctx.setScreen(() -> null);
		}

		log("RÉSULTAT : " + (FAILS.isEmpty() ? "tout est bon" : FAILS.size() + " échec(s) " + FAILS));
		if (!FAILS.isEmpty()) {
			throw new AssertionError("/faction : " + FAILS);
		}
	}

	/**
	 * Le joueur passe en survie ; un Marine apparaît à 8 blocs devant lui. Capture vue de côté après 3 s, puis bilan à 6 s.
	 *
	 * @return {Marine qui vise le joueur (1/0), coups reçus}
	 */
	private static int[] marineDuel(ClientGameTestContext ctx, TestServerContext server, String shot, boolean keep) {
		MARINE_HITS.set(0);
		setMode(server, GameType.SURVIVAL);
		Vec3 at = server.computeOnServer(s -> player(s).position());
		server.runCommand(String.format(java.util.Locale.ROOT, "summon minepiece:marine %.2f %.2f %.2f", at.x + 8.0, at.y, at.z));
		TestCamera.lookAt(at.x + 4.0, at.y + 2.6, at.z - 7.5, at.x + 4.0, at.y + 1.0, at.z);
		ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.THIRD_PERSON_BACK));
		boolean seen = false;
		for (int t = 0; t < 120; t += 10) {
			ctx.waitTicks(10);
			seen |= server.computeOnServer(s -> marines(s).stream().anyMatch(m -> m.getTarget() == player(s)));
			if (t == 50) {
				ctx.takeScreenshot(shot);
			}
		}
		int[] result = {seen ? 1 : 0, MARINE_HITS.get()};
		if (!keep) {
			server.runOnServer(s -> marines(s).forEach(m -> m.discard()));
			TestCamera.active = false;
			ctx.runOnClient(mc -> mc.options.setCameraType(CameraType.FIRST_PERSON));
		}
		return result;
	}

	private static List<MarineEntity> marines(MinecraftServer s) {
		ServerPlayer p = player(s);
		return p.level().getEntitiesOfClass(MarineEntity.class, new AABB(p.blockPosition()).inflate(40.0));
	}

	/** Commande tapée dans le vrai chat du client, puis Entrée. */
	private static void chat(ClientGameTestContext ctx, String text) {
		ctx.setScreen(() -> new ChatScreen("", false));
		ctx.waitTicks(2);
		ctx.getInput().typeChars(text);
		ctx.waitTicks(2);
		ctx.getInput().pressKey(InputConstants.KEY_RETURN);
		ctx.waitTicks(3);
		ctx.setScreen(() -> null);
	}

	private static CommandNode<?> clientNode(ClientGameTestContext ctx, String name) {
		return ctx.computeOnClient(mc -> mc.player.connection.getCommands().getRoot().getChild(name));
	}

	private static void setMode(TestServerContext server, GameType mode) {
		server.runOnServer(s -> player(s).setGameMode(mode));
	}

	private static Faction serverFaction(TestServerContext server) {
		return server.computeOnServer(s -> {
			PlayerProfile pr = player(s).getAttached(ModAttachments.PROFILE);
			return pr == null ? null : pr.faction();
		});
	}

	private static ServerPlayer player(MinecraftServer s) {
		return s.getPlayerList().getPlayers().get(0);
	}

	private static void check(boolean ok, String what) {
		if (!ok) {
			FAILS.add(what);
			log("ÉCHEC : " + what);
		}
	}

	private static void log(String line) {
		System.out.println("[FACTION] " + line);
	}
}
