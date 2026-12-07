package minepiece.noah.sword.tech;

import minepiece.noah.sword.DrawState;
import minepiece.noah.sword.SwordGear;
import minepiece.noah.sword.SwordStyle;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.player.Player;

/**
 * Maîtrise des trois styles (expérience, 100 niveaux chacun), techniques équipées (4 par style, une configuration par
 * style) et endurance. Tout est décidé ici, côté serveur.
 *
 * Expérience : technique lancée +2, cible touchée par une technique +4 (3 cibles au plus par technique), coup normal
 * donné sabres sortis +1 (au style tenu). Une technique se débloque au niveau de maîtrise de sa fiche, si le style est
 * appris (SwordGear.knows ; l'Ittoryu n'a pas besoin d'être appris).
 *
 * Endurance : 100 au plus ; regagne 5 par seconde, 8 sabres rangés, rien pendant 1 seconde après une dépense.
 */
public final class SwordSkills {
	private SwordSkills() {}

	public static final int XP_USE = 2, XP_HIT = 4, XP_MAX_HITS = 3, XP_MELEE = 1;
	/** Bonus de dégâts de la maîtrise : +0,4 % par niveau (×1,4 au niveau 100). */
	public static final float DAMAGE_PER_LEVEL = 0.004F;

	private static final java.util.Map<java.util.UUID, Long> SPENT_AT = new java.util.HashMap<>();

	public static TechData.Skills get(Player p) {
		TechData.Skills s = p.getAttached(TechData.SKILLS);
		return s == null ? TechData.Skills.EMPTY : s;
	}

	public static int level(Player p, SwordStyle style) {
		return get(p).level(style);
	}

	/** Le joueur peut-il se servir de ce style (épéiste ; l'Ittoryu est connu d'office, les autres sont appris) ? */
	public static boolean styleOpen(Player p, SwordStyle style) {
		return SwordGear.knows(p, style);
	}

	/** Technique débloquée (style ouvert et niveau de maîtrise atteint) ? */
	public static boolean unlocked(Player p, TechDef t) {
		return t != null && styleOpen(p, t.style()) && level(p, t.style()) >= t.level();
	}

	/** Équipe (ou retire avec "") une technique à une touche ; refuse une technique verrouillée ou d'un autre style. */
	public static void equip(ServerPlayer p, SwordStyle style, int slot, String id) {
		if (slot < 0 || slot >= TechData.SLOTS) return;
		if (!id.isEmpty()) {
			TechDef t = SwordTechs.get(id);
			if (t == null || t.style() != style || !unlocked(p, t)) return;
		}
		p.setAttached(TechData.SKILLS, get(p).withSlot(style, slot, id));
	}

	public static void setLevel(ServerPlayer p, SwordStyle style, int level) {
		level = Math.max(1, Math.min(TechData.MAX_LEVEL, level));
		p.setAttached(TechData.SKILLS, get(p).withXp(style, TechData.xpFor(level)));
		autoEquip(p, style);
	}

	public static void addXp(ServerPlayer p, SwordStyle style, int amount) {
		if (amount <= 0 || style == null) return;
		TechData.Skills s = get(p);
		int before = s.level(style);
		s = s.withXp(style, s.xp(style) + amount);
		p.setAttached(TechData.SKILLS, s);
		int after = s.level(style);
		if (after > before) {
			p.level().playSound(null, p.getX(), p.getY(), p.getZ(), SoundEvents.PLAYER_LEVELUP, SoundSource.PLAYERS, 0.6F, 1.4F);
			StringBuilder news = new StringBuilder();
			for (TechDef t : SwordTechs.of(style)) {
				if (t.level() > before && t.level() <= after) news.append(news.isEmpty() ? "" : ", ").append(t.name());
			}
			p.sendSystemMessage(Component.literal("§6" + style.displayName + " §7: maîtrise niveau §e" + after
					+ (news.isEmpty() ? "" : " §7— nouvelle technique : §f" + news)));
			autoEquip(p, style);
		}
	}

	/** Remplit les touches vides avec les techniques débloquées (dans l'ordre de déblocage). */
	public static void autoEquip(ServerPlayer p, SwordStyle style) {
		TechData.Skills s = get(p);
		for (TechDef t : SwordTechs.of(style)) {
			if (!unlocked(p, t) || s.loadout().subList(style.ordinal() * 4, style.ordinal() * 4 + 4).contains(t.id())) continue;
			int free = -1;
			for (int k = 0; k < TechData.SLOTS && free < 0; k++) if (s.slot(style, k).isEmpty()) free = k;
			if (free < 0) break;
			s = s.withSlot(style, free, t.id());
		}
		p.setAttached(TechData.SKILLS, s);
	}

	/** Technique équipée à la touche key (0..3) pour le style, ou null. */
	public static TechDef equipped(Player p, SwordStyle style, int key) {
		if (style == null || key < 0 || key >= TechData.SLOTS) return null;
		return SwordTechs.get(get(p).slot(style, key));
	}

	// ------------------------------------------------------------------ endurance

	public static float stamina(Player p) {
		Float f = p.getAttached(TechData.STAMINA);
		return f == null ? TechData.STAMINA_MAX : f;
	}

	public static boolean spend(ServerPlayer p, float amount) {
		float s = stamina(p);
		if (s + 1e-3F < amount) return false;
		p.setAttached(TechData.STAMINA, Math.max(0.0F, s - amount));
		SPENT_AT.put(p.getUUID(), p.level().getGameTime());
		return true;
	}

	static void init() {
		ServerTickEvents.END_SERVER_TICK.register(SwordSkills::tick);
		// coup normal donné sabres sortis : +1 d'expérience au style tenu
		ServerLivingEntityEvents.AFTER_DAMAGE.register((entity, source, base, taken, blocked) -> {
			if (taken > 0 && source.getDirectEntity() instanceof ServerPlayer p && source.getEntity() == p && !TechRunner.running(p)
					&& SwordGear.state(p) == DrawState.DRAWN) {
				SwordStyle held = SwordGear.draw(p).swordStyle();
				if (held != null) addXp(p, held, XP_MELEE);
			}
		});
	}

	private static void tick(MinecraftServer server) {
		if (server.getTickCount() % 5 != 0) return;
		for (ServerPlayer p : server.getPlayerList().getPlayers()) {
			float s = stamina(p);
			if (s >= TechData.STAMINA_MAX) continue;
			Long at = SPENT_AT.get(p.getUUID());
			if (at != null && p.level().getGameTime() - at < 20) continue;
			float perSecond = SwordGear.state(p) == DrawState.SHEATHED ? 8.0F : 5.0F;
			p.setAttached(TechData.STAMINA, Math.min(TechData.STAMINA_MAX, s + perSecond / 4.0F));
		}
	}
}
