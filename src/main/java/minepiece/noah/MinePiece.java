package minepiece.noah;

import minepiece.noah.ability.FruitAbilities;
import minepiece.noah.ability.RacePowers;
import minepiece.noah.command.ModCommands;
import minepiece.noah.data.ModAttachments;
import minepiece.noah.data.RaceEffects;
import minepiece.noah.effect.ModEffects;
import minepiece.noah.entity.ModEntities;
import minepiece.noah.item.ModCreativeTabs;
import minepiece.noah.item.ModItems;
import minepiece.noah.network.ModNetworking;
import minepiece.noah.sound.ModSounds;
import net.fabricmc.api.ModInitializer;

import net.minecraft.resources.Identifier;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class MinePiece implements ModInitializer {
	public static final String MOD_ID = "minepiece";

	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModAttachments.init();
		ModEffects.init();
		minepiece.noah.particle.ModParticles.init();
		minepiece.noah.forge.SwordForge.init();
		minepiece.noah.block.ModBlocks.init();
		ModEntities.init();
		ModItems.init();
		ModCreativeTabs.init();
		ModSounds.init();
		ModNetworking.init();
		minepiece.noah.stats.StatSystem.init();
		minepiece.noah.world.shells.ShellsTownProtection.init();
		minepiece.noah.boss.kuro.KuroConfig.load();
		minepiece.noah.boss.kuro.KuroArenas.init();
		FruitAbilities.init();
		// Clashs entre fruits du démon : APRÈS les fruits (son tick passe après le déplacement des attaques)
		minepiece.noah.clash.ClashNet.init();
		minepiece.noah.clash.ClashManager.init();
		RaceEffects.init();
		RacePowers.init();
		ModCommands.init();
		minepiece.noah.world.ModWorldgen.init();
		minepiece.noah.haki.HakiManager.init();
		minepiece.noah.quest.QuestManager.init();   // lore et quêtes (Arc 1), PNJ de l'histoire, journal
		minepiece.noah.ability.galaxy.GalaxyStyle.init();   // Galaxy Style (style de combat appris, touche R)
		minepiece.noah.ability.blackleg.BlackLegStyle.init();   // Jambe Noire / Diable Jambe (Sanji, appris auprès de Zeff)
		minepiece.noah.style.CombatStyles.init();   // un seul style de combat à la fois (commande /style, anciens mondes)
		minepiece.noah.ability.magu.MaguSoundEvents.init();   // sons originaux du Magu Magu no Mi (magu.*)
		LOGGER.info("MinePiece charge !");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}
