package minepiece.noah.client;

import minepiece.noah.client.render.RaceRendering;
import minepiece.noah.client.title.TitleBackground;
import minepiece.noah.network.OpenSelectionPayload;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;

public class MinePieceClient implements ClientModInitializer {
	/** Mis à true à la réception du paquet ; l'écran s'ouvre dès que plus aucun autre écran n'est affiché. */
	private static boolean pendingOpen = false;

	private static <T extends minepiece.noah.entity.NpcEntity> void registerNpc(net.minecraft.world.entity.EntityType<T> type,
			minepiece.noah.client.render.NpcModels.Look look) {
		net.minecraft.client.renderer.entity.EntityRenderers.register(type,
				context -> new minepiece.noah.client.render.NpcRenderer(context, look));
	}

	@Override
	public void onInitializeClient() {
		RaceRendering.init();
		// forge à sabre : fenêtre (manche + garde + lame, nom du sabre)
		net.minecraft.client.gui.screens.MenuScreens.register(minepiece.noah.forge.SwordForge.MENU, minepiece.noah.client.forge.ForgeScreen::new);
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.MARINE,
				minepiece.noah.client.render.MarineRenderer::new);
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.MARINE_GUNNER,
				minepiece.noah.client.render.MarineGunnerRenderer::new);
		minepiece.noah.client.render.MarineOfficerRenderer.register();   // lieutenant, commandant, capitaine de la Marine
		minepiece.noah.client.annexe.AnnexMobRenderer.register();   // gardiens des structures secondaires
		minepiece.noah.client.render.MorganModels.register();
		minepiece.noah.client.render.KuroModels.register();
		minepiece.noah.client.render.RogerModels.register();
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.ROGER,
				minepiece.noah.client.render.RogerRenderer::new);
		minepiece.noah.client.render.WhitebeardModels.register();
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.WHITEBEARD,
				minepiece.noah.client.render.WhitebeardRenderer::new);
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.KURO,
				minepiece.noah.client.render.KuroRenderer::new);
		minepiece.noah.client.KuroClientFx.init();
		// PNJ d'East Blue : rendu commun (skin + accessoires 3D), une apparence par personnage
		minepiece.noah.client.render.NpcModels.register();
		registerNpc(minepiece.noah.entity.ModEntities.ALVIDA, minepiece.noah.client.render.NpcModels.ALVIDA);
		registerNpc(minepiece.noah.entity.ModEntities.ARLONG, minepiece.noah.client.render.NpcModels.ARLONG);
		registerNpc(minepiece.noah.entity.ModEntities.KRIEG, minepiece.noah.client.render.NpcModels.KRIEG);
		registerNpc(minepiece.noah.entity.ModEntities.SMOKER, minepiece.noah.client.render.NpcModels.SMOKER);
		registerNpc(minepiece.noah.entity.ModEntities.TASHIGI, minepiece.noah.client.render.NpcModels.TASHIGI);
		registerNpc(minepiece.noah.entity.ModEntities.MAKINO, minepiece.noah.client.render.NpcModels.MAKINO);
		registerNpc(minepiece.noah.entity.ModEntities.BUGGY, minepiece.noah.client.render.NpcModels.BUGGY);
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.BUGGY_BALL,
				net.minecraft.client.renderer.entity.ThrownItemRenderer::new);
		minepiece.noah.client.BossBars.init();
		minepiece.noah.client.bara.BaraClientFx.init();
		minepiece.noah.client.gura.GuraClient.init();
		minepiece.noah.client.mera.MeraClient.init();
		minepiece.noah.client.goro.GoroClient.init();   // Goro Goro no Mi : le corps devient foudre pendant le Sango
		minepiece.noah.client.magu.MaguClient.init();
		minepiece.noah.client.ComfortConfig.init();   // options de confort (/confort) : cinématiques, flashs, secousses
		minepiece.noah.client.cinematic.CinematicCamera.init();   // caméra cinématique des attaques ultimes
		minepiece.noah.client.haki.lightning.HakiLightningRenderer.init();   // éclairs du Haki des Rois en 3D
		minepiece.noah.client.galaxy.GalaxyClient.init();   // Galaxy Style : page R, barre, Galaxy Impact
		minepiece.noah.client.blackleg.BlackLegClient.init();   // Jambe Noire : page R, corps animé, Diable Jambe, effets
		minepiece.noah.client.mochi.MochiClient.init();
		minepiece.noah.client.soru.SoruClient.init();
		minepiece.noah.client.doku.DokuClient.init();
		minepiece.noah.client.buki.BukiClient.init();
		minepiece.noah.client.gomu.GomuClient.init();
		minepiece.noah.client.giraffe.GiraffeClient.init();
		minepiece.noah.client.hie.HieClient.init();
		minepiece.noah.client.bomu.BomuClient.init();
		minepiece.noah.client.supa.SupaClient.init();
		minepiece.noah.client.phoenix.PhoenixClient.init();
		minepiece.noah.client.neko.NekoClient.init();   // Neko Neko no Mi, modèle Léopard : forme hybride (modèle Blockbench animé)
		minepiece.noah.client.ope.OpeClient.init();   // Ope Ope no Mi : dôme de la ROOM et effets des techniques
		net.minecraft.client.renderer.entity.EntityRenderers.register(minepiece.noah.entity.ModEntities.MORGAN,
				minepiece.noah.client.render.MorganRenderer::new);
		// Particules du Hie Hie no Mi : textures du mod, comportements vanilla (flocon, étincelle, nuage).
		var particles = net.fabricmc.fabric.api.client.particle.v1.ParticleProviderRegistry.getInstance();
		particles.register(minepiece.noah.particle.ModParticles.ICE_SHARD, net.minecraft.client.particle.SnowflakeParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.ICE_SPARKLE, net.minecraft.client.particle.EndRodParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.FROST_MIST, net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
		// Particules du Zushi Zushi no Mi : textures violettes du mod ; comportements vanilla réutilisés (étincelle qui flotte,
		// aspiration "portail" vers un point, nuage, éclat qui tombe). Le réglage Particules du joueur s'applique.
		particles.register(minepiece.noah.particle.ModParticles.GRAVITY_SPARK, net.minecraft.client.particle.EndRodParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.GRAVITY_PULL, net.minecraft.client.particle.PortalParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.GRAVITY_DUST, net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.ROCK_CHIP, net.minecraft.client.particle.SnowflakeParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.GRAVITY_FLASH, net.minecraft.client.particle.EndRodParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.GRAVITY_MOTE, minepiece.noah.client.zushi.GravityMoteParticle.Provider::new);
		minepiece.noah.client.zushi.ClientGravityZones.init();
		// Goro Goro no Mi : textures électriques du mod, comportements vanilla (étincelle lumineuse, nuage).
		particles.register(minepiece.noah.particle.ModParticles.ELECTRIC_SPARK, minepiece.noah.client.goro.ElectricParticle.Spark::new);
		particles.register(minepiece.noah.particle.ModParticles.ELECTRIC_BLUE, minepiece.noah.client.goro.ElectricParticle.Blue::new);
		particles.register(minepiece.noah.particle.ModParticles.ELECTRIC_ARC, minepiece.noah.client.goro.ElectricParticle.Arc::new);
		particles.register(minepiece.noah.particle.ModParticles.ELECTRIC_BRANCH, minepiece.noah.client.goro.ElectricParticle.Branch::new);
		particles.register(minepiece.noah.particle.ModParticles.ELECTRIC_CHARGE, minepiece.noah.client.goro.ElectricParticle.Charge::new);
		// Moku Moku no Mi : fumée blanche (textures : tools/MakeMokuTextures.java)
		particles.register(minepiece.noah.particle.ModParticles.MOKU_SMOKE, minepiece.noah.client.moku.SmokeParticle.Smoke::new);
		particles.register(minepiece.noah.particle.ModParticles.MOKU_BILLOW, minepiece.noah.client.moku.SmokeParticle.Billow::new);
		particles.register(minepiece.noah.particle.ModParticles.MOKU_PUFF, minepiece.noah.client.moku.SmokeParticle.Puff::new);
		particles.register(minepiece.noah.particle.ModParticles.MOKU_TRAIL, minepiece.noah.client.moku.SmokeParticle.Trail::new);
		particles.register(minepiece.noah.particle.ModParticles.MOKU_WISP, minepiece.noah.client.moku.SmokeParticle.Wisp::new);
		particles.register(minepiece.noah.particle.ModParticles.MOKU_CHARGE, minepiece.noah.client.moku.SmokeParticle.Charge::new);
		// Yami Yami no Mi : ténèbres (textures : tools/MakeYamiTextures.java)
		particles.register(minepiece.noah.particle.ModParticles.YAMI_DARK, minepiece.noah.client.yami.DarkParticle.Dark::new);
		particles.register(minepiece.noah.particle.ModParticles.YAMI_CHARGE, minepiece.noah.client.yami.DarkParticle.Charge::new);
		particles.register(minepiece.noah.particle.ModParticles.YAMI_SPARK, minepiece.noah.client.yami.DarkParticle.Spark::new);
		particles.register(minepiece.noah.particle.ModParticles.YAMI_FLAME, minepiece.noah.client.yami.DarkParticle.Flame::new);
		particles.register(minepiece.noah.particle.ModParticles.YAMI_SMOKE, minepiece.noah.client.yami.DarkParticle.Smoke::new);
		particles.register(minepiece.noah.particle.ModParticles.GEAR2_STEAM, minepiece.noah.client.gomu.gear2.SteamParticle.Steam::new);
		particles.register(minepiece.noah.particle.ModParticles.GEAR2_BURST, minepiece.noah.client.gomu.gear2.SteamParticle.Burst::new);
		particles.register(minepiece.noah.particle.ModParticles.GEAR2_WISP, minepiece.noah.client.gomu.gear2.SteamParticle.Wisp::new);
		minepiece.noah.client.yami.YamiArmSkin.init();
		minepiece.noah.client.yami.YamiAuraClient.init();
		minepiece.noah.client.yami.YamiDarkClient.init();
		minepiece.noah.client.yami.YamiReserveHud.init();
		// Haki
		particles.register(minepiece.noah.particle.ModParticles.HAKI_BOLT, minepiece.noah.client.haki.HakiParticle.Bolt::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_ARC, minepiece.noah.client.haki.HakiParticle.Arc::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_DISCHARGE, minepiece.noah.client.haki.HakiParticle.Discharge::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_AURA, minepiece.noah.client.haki.HakiParticle.Aura::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_CLASH, minepiece.noah.client.haki.HakiParticle.Clash::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_PRESSURE, minepiece.noah.client.haki.HakiParticle.Pressure::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_DARK, minepiece.noah.client.haki.HakiParticle.Dark::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_GHOST, minepiece.noah.client.haki.HakiParticle.Ghost::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_FLAME, minepiece.noah.client.haki.HakiParticle.Flame::new);
		particles.register(minepiece.noah.particle.ModParticles.HAKI_STREAK, minepiece.noah.client.haki.HakiStreakParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.STORM_SMOKE, net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.STORM_DUST, net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
		// Ishi Ishi no Mi : poussière grise, fragments et éclats de pierre, pierre aspirée vers le bras
		particles.register(minepiece.noah.particle.ModParticles.STONE_DUST, net.minecraft.client.particle.PlayerCloudParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.STONE_FRAGMENT, net.minecraft.client.particle.SnowflakeParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.STONE_SHARD, net.minecraft.client.particle.SnowflakeParticle.Provider::new);
		particles.register(minepiece.noah.particle.ModParticles.STONE_PULL, net.minecraft.client.particle.PortalParticle.Provider::new);
		TitleBackground.init();
		AbilityKeys.init();
		ProfileKey.init();
		minepiece.noah.client.quest.QuestClient.init();   // quêtes : journal (N), dialogues, suivi à l'écran, Rika
		RaceKeys.init();   // H : flamme du Lunarien (plus de vol, de planeur ni de nage rapide de race)
		WadoShake.init();
		FruitHud.init();
		minepiece.noah.client.haki.HakiKeys.init();
		minepiece.noah.client.haki.HakiHud.init();
		minepiece.noah.client.ishi.IshiHud.init();
		minepiece.noah.client.haki.HakiClientFx.init();
		minepiece.noah.client.haki.buso.BusoClient.init();
		minepiece.noah.client.haki.ObsEyesFx.init();
		minepiece.noah.client.crew.ClientCrew.init();
		minepiece.noah.client.clash.ClashClient.init();

		ClientPlayNetworking.registerGlobalReceiver(OpenSelectionPayload.TYPE,
				(payload, context) -> pendingOpen = true);

		// Coffre à Fruits : le serveur a déjà tiré le fruit, on ouvre l'écran de la bande qui défile.
		ClientPlayNetworking.registerGlobalReceiver(minepiece.noah.network.FruitChestStartPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(
						new minepiece.noah.client.chest.FruitChestScreen(payload.winner(), payload.seed(), payload.weights())));

		ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (pendingOpen && client.player != null && client.gui.screen() == null) {
				pendingOpen = false;
				client.gui.setScreen(new SelectionScreen());
			}
		});
	}
}
