package minepiece.noah.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Les fruits du démon. Un joueur ne peut en manger qu'un seul. */
public enum DevilFruit {
	HIE_HIE_NO_MI(
			"Hie Hie no Mi",
			"Fruit de la Glace : la glace se forme sous tes pas sur l'eau.",
			new String[] {"Ice Time", "Pheasant Beak", "Ice Age"},
			new int[] {200, 160, 600}, // temps de recharge en ticks (20 ticks = 1 s)  ; Ice Age : réglable dans config/minepiece-ice-age.json
			true // Logia : invulnérable aux attaques physiques
	),
	MERA_MERA_NO_MI(
			"Mera Mera no Mi",
			"Fruit du Feu (Logia, Portgas D. Ace) : ton corps est de flammes, immunisé au feu et aux attaques physiques. Quatre techniques : W Higan, X Hibashira, C Hiken, V Dai Enkai : Entei.",
			new String[] {"Higan", "Hibashira", "Hiken", "Dai Enkai : Entei"},
			new int[] {70, 260, 200, 900}, // W 3,5 s, X 13 s, C 10 s, V 45 s (affichage) ; valeurs réelles : config/minepiece-mera.json
			true
	),
	SUKE_SUKE_NO_MI(
			"Suke Suke no Mi",
			"Fruit de l'Invisibilité (Paramécia) : furtivité et assassinat.",
			new String[] {"Disparition totale", "Frappe fantôme", "Voile invisible"},
			new int[] {500, 240, 900}, // 25 s, 12 s, 45 s
			false
	),
	BOMU_BOMU_NO_MI(
			"Bomu Bomu no Mi",
			"Fruit de l'Explosion (Paramécia) : ton corps est explosif, tu es immunisé à tes propres explosions et tes coups explosent.",
			new String[] {"Bomu Shot", "Bomu Bash", "Bomu Graviton"},
			new int[] {160, 300, 700}, // 8 s, 15 s, 35 s
			false
	),
	SUPA_SUPA_NO_MI(
			"Supa Supa no Mi",
			"Fruit Tailladant (Paramécia) : ton corps devient acier, tes membres des lames. Passif : -30 % de dégâts physiques, +2 en mêlée.",
			new String[] {"Sparkling Daisy", "Spiral Hollow", "Atomic Spada"},
			new int[] {160, 240, 400}, // 8 s, 12 s, 20 s
			false
	),
	USHI_USHI_NO_MI(
			"Ushi Ushi no Mi, modèle Girafe",
			"Fruit Zoan (Kaku) : transforme-toi en hybride puis en girafe complète (V : forme suivante, B : forme humaine).",
			new String[] {"Rankyaku", "Bigan", "Kirin Roundabout"},
			new int[] {120, 200, 440}, // 6 s, 10 s, 22 s
			false
	),
	ZUSHI_ZUSHI_NO_MI(
			"Zushi Zushi no Mi",
			"Fruit de la Gravité (Paramécia, Fujitora) : soulève le terrain, écrase tout autour de toi et fais tomber des météorites.",
			new String[] {"Plateforme gravitationnelle", "Écrasement gravitationnel", "Météorite gravitationnelle"},
			new int[] {300, 400, 900}, // 15 s (après l'atterrissage), 20 s, 45 s (après le lancement) ; réglages : config/minepiece-zushi.json
			false
	),
	GORO_GORO_NO_MI(
			"Goro Goro no Mi",
			"Fruit de la Foudre (Logia, Ener) : deviens la foudre, invoque des orages et réanime-toi une fois par vie (Défibrillateur).",
			new String[] {"Sango", "El Thor", "Raigo"},
			new int[] {120, 500, 1500}, // 6 s (après le lancer), 25 s, 75 s (après le lancement) ; réglages : config/minepiece-goro.json
			true
	),
	ISHI_ISHI_NO_MI(
			"Ishi Ishi no Mi",
			"Fruit de la Pierre (Paramécia, Pica) : fais surgir des pics du sol, change ton bras en poing de pierre et fusionne avec la roche pour devenir un titan.",
			new String[] {"Éruption rocheuse", "Poing colossal", "Titan de pierre"},
			new int[] {140, 260, 1200}, // 7 s, 13 s, 60 s (après l'effondrement du titan) ; réglages : config/minepiece-ishi.json
			false
	),
	BARA_BARA_NO_MI(
			"Bara Bara no Mi",
			"Fruit du Démembrement (Paramécia, Baggy) : sépare ton corps en morceaux et contrôle-les. Passif : insensible aux lames (sauf Haki de l'Armement). Deux pages de techniques.",
			new String[] {"Poing fusée", "Rafale de membres", "Corps morcelé", "Bara Bara Festival", "Bara Bara Car", "Tornade Bara Bara"},
			new int[] {100, 240, 400, 360, 300, 900}, // réglages, dégâts et niveaux de déblocage : config/minepiece-bara.json
			false
	),
	GURA_GURA_NO_MI(
			"Gura Gura no Mi",
			"Fruit du Tremblement (Paramécia, Barbe Blanche) : fracture l'air, écrase, fait trembler la terre et soulève des tsunamis. Quatre techniques : W, X, C, V.",
			new String[] {"Shima Yurashi", "Kabutowari", "Gekishin", "Kaishin : Tsunami"},
			new int[] {240, 200, 320, 1200}, // W 12 s, X 10 s, C 16 s, V 60 s (ultime) ; réglages : config/minepiece-gura.json
			false
	),
	TORI_TORI_NO_MI_PHOENIX(
			"Tori Tori no Mi, modèle Phénix",
			"Fruit Zoan mythique (Marco) : forme hybride puis phénix complet aux flammes bleues (V : forme suivante, B : forme humaine). Vol, régénération par les flammes bleues. Techniques : Blue Bird, Hoo-in, Tempête du Phénix.",
			new String[] {"Blue Bird", "Hoo-in", "Tempête du Phénix"},
			new int[] {50, 240, 400}, // affichage ; valeurs réelles (selon la maîtrise) : config/minepiece-phoenix.json
			false
	),
	MOKU_MOKU_NO_MI(
			"Moku Moku no Mi",
			"Fruit de la Fumée (Logia, Smoker) : ton corps est de fumée, immunisé aux attaques physiques et aux chutes. Quatre techniques : W White Blow, X White Launcher, C White Snake, V White Out.",
			new String[] {"White Blow", "White Launcher", "White Snake", "White Out"},
			new int[] {120, 160, 280, 900}, // W 6 s, X 8 s, C 14 s, V 45 s (affichage) ; valeurs réelles : config/minepiece-moku.json
			true
	),
	YAMI_YAMI_NO_MI(
			"Yami Yami no Mi",
			"Fruit des Ténèbres (Logia, Barbe Noire) : les ténèbres engloutissent tout, même les pouvoirs des autres fruits. Pas d'intangibilité : ton corps attire la douleur, mais tes coups touchent les Logia et scellent le fruit de l'adversaire. Quatre techniques : W Kurouzu, X Black Hole, C Liberation, V Black World.",
			new String[] {"Kurouzu", "Black Hole", "Liberation", "Black World"},
			new int[] {140, 320, 240, 1200}, // W 7 s, X 16 s, C 12 s, V 60 s (affichage) ; valeurs réelles : config/minepiece-yami.json
			false // Logia singulier : AUCUNE intangibilité (voir isLogiaType)
	);

	/** Techniques par page (touches W / X / V). */
	public static final int ABILITY_COUNT = 3;
	/** Nombre maximal de techniques d'un fruit (2 pages). */
	public static final int MAX_ABILITIES = 6;
	public static final Codec<DevilFruit> CODEC = EnumCodecs.of(DevilFruit.class);
	public static final StreamCodec<ByteBuf, DevilFruit> STREAM_CODEC = ByteBufCodecs.fromCodec(CODEC);

	private final String displayName;
	private final String description;
	private final String[] abilityNames;
	private final int[] cooldowns;
	private final boolean logia;

	DevilFruit(String displayName, String description, String[] abilityNames, int[] cooldowns, boolean logia) {
		this.displayName = displayName;
		this.description = description;
		this.abilityNames = abilityNames;
		this.cooldowns = cooldowns;
		this.logia = logia;
	}

	public String displayName() { return displayName; }
	public String description() { return description; }
	public String abilityName(int slot) { return abilityNames[slot]; }
	public int cooldownTicks(int slot) { return cooldowns[slot]; }
	/** Nombre de techniques (3, ou 6 sur deux pages). */
	public int abilityCount() { return abilityNames.length; }
	/** Techniques affichées par page : 4 (W, X, C, V) pour les Gura Gura, Mera Mera et Moku Moku no Mi, 3 (W, X, C) pour les autres fruits. */
	public int perPage() {
		return this == GURA_GURA_NO_MI || this == MERA_MERA_NO_MI || this == MOKU_MOKU_NO_MI || this == YAMI_YAMI_NO_MI ? 4 : ABILITY_COUNT;
	}
	/** Nombre de pages de techniques. */
	public int pages() { return (abilityNames.length + perPage() - 1) / perPage(); }
	/** Vrai si le corps du fruit est intangible (Logia : les attaques physiques le traversent). */
	public boolean isLogia() { return logia; }
	/** Type affiché : Logia, y compris le Yami Yami no Mi, Logia singulier qui n'a pas d'intangibilité. */
	public boolean isLogiaType() { return logia || this == YAMI_YAMI_NO_MI; }
}
