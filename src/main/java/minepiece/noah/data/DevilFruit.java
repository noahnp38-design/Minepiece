package minepiece.noah.data;

import com.mojang.serialization.Codec;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/** Les fruits du démon. Un joueur ne peut en manger qu'un seul. */
public enum DevilFruit {
	HIE_HIE_NO_MI(
			"Hie Hie no Mi",
			"Fruit de la Glace (Logia, Aokiji) : ton corps est de glace, les coups sans Haki le brisent en éclats qui se ressoudent aussitôt ; l'eau gèle sous tes pas. Quatre techniques : W Ice Block : Partisan, X Ice Time, C Pheasant Beak (maintenir), V Ice Age. Avec le Haki de l'Armement, ta glace devient noire et frappe plus fort.",
			new String[] {"Ice Block : Partisan", "Ice Time", "Pheasant Beak", "Ice Age"},
			new int[] {160, 240, 200, 600}, // W 8 s, X 12 s, C 10 s (à l'envol), V 30 s (au départ de l'onde ; réglable dans config/minepiece-ice-age.json)
			true // Logia : invulnérable aux attaques physiques (corps de glace : HieAbilities.shatter)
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
			"Fruit de la Transparence (Paramécia) : tu deviens totalement invisible aux yeux des autres (toi, tu te vois un peu transparent) ; seul le Haki de l'Observation révèle ta silhouette. Quatre techniques : W Disparition (réappuyer pour réapparaître), X Coup fantôme, C Lame transparente, V Massacre invisible. Tes coups portés pendant la Disparition font +40 % de dégâts.",
			new String[] {"Disparition", "Coup fantôme", "Lame transparente", "Massacre invisible"},
			new int[] {300, 160, 200, 900}, // W 15 s (après la réapparition), X 8 s, C 10 s, V 45 s
			false
	),
	BOMU_BOMU_NO_MI(
			"Bomu Bomu no Mi",
			"Fruit de l'Explosion (Paramécia, Mr. 5) : ton corps est explosif, tu es immunisé à tes propres explosions et tes coups de poing explosent. Quatre techniques : W Nose Fancy Cannon, X Breeze Breath Bomb, C Bomu Kick, V Kibaku (charge puis explosion de tout le corps). Avec le Haki de l'Armement, tes bombes deviennent noires et frappent plus fort.",
			new String[] {"Nose Fancy Cannon", "Breeze Breath Bomb", "Bomu Kick", "Kibaku"},
			new int[] {120, 240, 200, 1000}, // W 6 s, X 12 s, C 10 s, V 50 s (à l'explosion) ; dégâts et blocs : config/minepiece-bomu.json
			false
	),
	SUPA_SUPA_NO_MI(
			"Supa Supa no Mi",
			"Fruit Tailladant (Paramécia, Daz Bones / Mr. 1) : n'importe quelle partie de ton corps devient une lame d'acier. Quatre techniques : W Spider (garde, corps d'acier ; réappuyer pour sortir), X Sparkling Daisy, C Atomic Spar, V Spiral Hollow. Avec le Haki de l'Armement, tes lames deviennent noires et frappent plus fort.",
			new String[] {"Spider", "Sparkling Daisy", "Atomic Spar", "Spiral Hollow"},
			new int[] {360, 200, 360, 320}, // W 18 s (à la fin de la garde), X 10 s, C 18 s, V 16 s ; dégâts et blocs : config/minepiece-supa.json
			false
	),
	USHI_USHI_NO_MI(
			"Ushi Ushi no Mi, modèle Girafe",
			"Fruit Zoan (Kaku) : forme hybride au long cou et au museau carré, puis girafe complète (B : forme suivante, humain -> hybride -> girafe -> humain). Quatre techniques de Kaku : W Rankyaku « Sen » (toutes les formes), X Kyoku Bigan « Kirimanjaro », C Henchikirin, V Rankyaku « Amane Dachi ». Avec le Haki de l'Armement, le museau, le cou, les sabots et les lames deviennent noirs et frappent plus fort.",
			new String[] {"Rankyaku « Sen »", "Kirimanjaro", "Henchikirin", "Amane Dachi"},
			new int[] {100, 240, 280, 600}, // W 5 s, X 12 s, C 14 s, V 30 s ; dégâts : config/minepiece-ushi.json
			false
	),
	ZUSHI_ZUSHI_NO_MI(
			"Zushi Zushi no Mi",
			"Fruit de la Gravité (Paramécia, Fujitora) : soulève le terrain, écrase tout autour de toi, fais léviter tes ennemis et tomber des météorites (V maintenu).",
			new String[] {"Plateforme gravitationnelle", "Écrasement gravitationnel", "Lévitation gravitationnelle", "Météorite gravitationnelle"},
			new int[] {300, 400, 600, 900}, // 15 s (après l'atterrissage), 20 s, 30 s, 45 s (après le lancement) ; réglages : config/minepiece-zushi.json
			false
	),
	GORO_GORO_NO_MI(
			"Goro Goro no Mi",
			"Fruit de la Foudre (Logia, Ener) : deviens la foudre, invoque des orages et réanime-toi une fois par vie (Défibrillateur). Quatre techniques : W Sango (maintenir), X El Thor, C Mamaragan (un orage frappe la zone autour de toi d'une pluie d'éclairs), V Raigo (maintenir).",
			new String[] {"Sango", "El Thor", "Mamaragan", "Raigo"},
			new int[] {120, 500, 600, 1500}, // W 6 s (après le lancer), X 25 s, C 30 s, V 75 s (après le lancement) ; réglages : config/minepiece-goro.json
			true
	),
	ISHI_ISHI_NO_MI(
			"Ishi Ishi no Mi",
			"Fruit de la Pierre (Paramécia, Pica) : fais surgir des pics du sol, change ton bras en poing de pierre, fais surgir deux mains de pierre qui écrasent ta cible, ou fusionne avec la roche pour devenir un titan.",
			new String[] {"Éruption rocheuse", "Poing colossal", "Mains de pierre", "Titan de pierre"},
			new int[] {140, 260, 360, 1200}, // 7 s, 13 s, 18 s, 60 s (après l'effondrement du titan) ; réglages : config/minepiece-ishi.json
			false
	),
	BARA_BARA_NO_MI(
			"Bara Bara no Mi",
			"Fruit du Démembrement (Paramécia, Baggy le Clown) : sépare ton corps en morceaux et contrôle-les. Passif : insensible aux lames (sauf Haki de l'Armement). Quatre techniques : W Poing fusée, X Bara Bara Festival (rafale des bras puis tout le corps), C Corps morcelé (vole et percute, C pour te rassembler), V Tornade Bara Bara (ultime).",
			new String[] {"Poing fusée", "Bara Bara Festival", "Corps morcelé", "Tornade Bara Bara"},
			new int[] {100, 320, 400, 900}, // W 5 s, X 16 s, C 20 s (après le rassemblement), V 45 s ; réglages : config/minepiece-bara.json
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
			"Fruit Zoan mythique (Marco) : forme hybride puis phénix complet aux flammes bleues (B : forme suivante, humain -> hybride -> phénix -> humain). Vol, régénération par les flammes bleues. Quatre techniques : W Blue Bird, X Hoo-in, C Tempête du Phénix, V Ongle (griffe de grue).",
			new String[] {"Blue Bird", "Hoo-in", "Tempête du Phénix", "Ongle"},
			new int[] {50, 240, 400, 900}, // affichage (= défauts de config/minepiece-phoenix.json) ; source réelle : PhoenixAbilities.cooldownTicks (maîtrise, forme)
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
			"Fruit des Ténèbres (Logia, Barbe Noire) : les ténèbres engloutissent tout, même les pouvoirs des autres fruits. Pas d'intangibilité : ton corps attire la douleur, mais tes coups touchent les Logia et scellent le fruit de l'adversaire. Quatre techniques : W Kurouzu, X Black Hole (maintenir : la marée de ténèbres engloutit le terrain, les arbres et les créatures et remplit ta réserve), C Tornade des Ténèbres (libère la réserve), V Soleil Noir (ultime : maintenir pour le faire grossir, relâcher pour le lancer).",
			new String[] {"Kurouzu", "Black Hole", "Tornade des Ténèbres", "Soleil Noir"},
			new int[] {140, 300, 400, 1200}, // W 7 s, X 15 s (après le retrait), C 20 s (Tornade), V 60 s (Soleil Noir, ultime) (affichage) ; valeurs réelles : config/minepiece-yami.json
			false // Logia singulier : AUCUNE intangibilité (voir isLogiaType)
	),
	MOCHI_MOCHI_NO_MI(
			"Mochi Mochi no Mi",
			"Fruit du Mochi (Paramécia spécial, Charlotte Katakuri) : ton corps est de mochi, une matière blanche, élastique et collante ; les coups sans Haki passent par un trou qui s'ouvre dans ton corps, comme un Logia. Quatre techniques : W Poing de Mochi, X Rivière de Mochi, C Fusillade de Mochi, V Buzz Cut Mochi. Avec le Haki de l'Armement, les poings et les masses de mochi deviennent noirs et frappent plus fort.",
			new String[] {"Poing de Mochi", "Rivière de Mochi", "Fusillade de Mochi", "Buzz Cut Mochi"},
			new int[] {160, 260, 900, 340}, // W 8 s, X 13 s, C 45 s, V 17 s
			true // protection Logia (voir LogiaProtection, MochiAbilities.hole)
	),
	SORU_SORU_NO_MI(
			"Soru Soru no Mi",
			"Fruit de l'Âme (Paramécia, Charlotte Linlin / Big Mom) : tes homies t'accompagnent, Prometheus le soleil de feu et Zeus le nuage d'orage. Deux kits, à changer avec R. Kit Prometheus : W Heavenly Fire, X Vague de flammes, C Charge solaire, V Soleil Ardent (reste appuyé : Prometheus crache un énorme laser de feu qui suit ton viseur, relâche pour l'arrêter). Kit Zeus : W Nuage de Zeus (Zeus grossit, tu montes dessus et tu voles en le dirigeant ; W pour descendre), X Thunder Lance, C Zeus Breeze, V Raitei. Avec le Haki de l'Armement, tes attaques frappent plus fort.",
			new String[] {"Heavenly Fire", "Vague de flammes", "Charge solaire", "Soleil Ardent",
					"Nuage de Zeus", "Thunder Lance", "Zeus Breeze", "Raitei"},
			new int[] {140, 220, 360, 1000, 160, 220, 400, 1000}, // Prometheus : W 7 s, X 11 s, C 18 s, V 50 s ; Zeus : W 8 s (après la descente), X 11 s, C 20 s, V 50 s
			false
	),
	DOKU_DOKU_NO_MI(
			"Doku Doku no Mi",
			"Fruit du Poison (Paramécia, Magellan) : ton corps produit du poison violet qui coule et fume. Passif : immunisé au poison, au Wither, à la faim et à la nausée ; tes coups de poing empoisonnent et qui te frappe au corps à corps sans Haki de l'Armement s'empoisonne. Quatre techniques : W Chloro Ball (trois boules de poison qui éclatent en flaques), X Souffle (un torrent de poison qui retombe en nuage toxique), C Hydra (maintenir : une, deux puis trois têtes de dragon sortent de ton dos ; relâche pour qu'elles mordent), V Venom Demon (transformation de 30 s : un démon de venin se dresse derrière toi, tes attaques passent au rouge, frappent plus fort et plus large et se rechargent plus vite ; V pour revenir).",
			new String[] {"Chloro Ball", "Souffle de poison", "Hydra", "Venom Demon"},
			new int[] {120, 260, 300, 1200}, // W 6 s, X 13 s, C 15 s (au départ des têtes), V 60 s (à la fin de la transformation) ; -30 % pendant le Venom Demon (W, X, C)
			false
	),
	BUKI_BUKI_NO_MI(
			"Buki Buki no Mi",
			"Fruit de l'Arme (Paramécia, Baby 5) : n'importe quelle partie de ton corps, ou ton corps entier, se change en arme, dans un tourbillon de rubans blancs ; transformé en arme, tu es insensible à tes propres armes. Quatre techniques : W Revolver Arm (ton bras se tend vers ta cible et devient un gros revolver : un tir puissant), X Gatling Girl (maintenir : ta jambe droite devient une mitrailleuse Gatling qui tire en rafale là où tu vises), C Espada Girl (le haut de ton corps devient une immense épée qui s'abat devant toi et lance une onde tranchante), V Missile Girl (tu deviens un missile que tu diriges du regard ; il explose à l'impact puis tu te reformes, indemne).",
			new String[] {"Revolver Arm", "Gatling Girl", "Espada Girl", "Missile Girl"},
			new int[] {100, 260, 300, 900}, // W 5 s, X 13 s (au relâchement), C 15 s, V 45 s (une fois reformé)
			false
	),
	GOMU_GOMU_NO_MI(
			"Gomu Gomu no Mi",
			"Fruit du Caoutchouc (Paramécia, Monkey D. Luffy) : ton corps est en caoutchouc, tes bras s'étirent sur des dizaines de blocs et reviennent comme un élastique. Passif : insensible aux chutes et à la foudre. Quatre techniques : W Pistol (ton bras s'étire jusqu'à la cible et la frappe), X Gatling (maintenir : une pluie de poings étirés), C Bazooka (tes bras s'étirent en arrière puis tes deux paumes jaillissent et projettent tout), V Rocket (tes mains s'accrochent loin devant et tu es catapulté dessus). Avec le Haki de l'Armement, tes bras deviennent noirs et frappent plus fort.",
			new String[] {"Gomu Gomu no Pistol", "Gomu Gomu no Gatling", "Gomu Gomu no Bazooka", "Gomu Gomu no Rocket"},
			new int[] {60, 160, 120, 100}, // affichage (= défauts de config/minepiece-gomu.json, forme de base : W 3 s, X 8 s, C 6 s, V 5 s) ; source réelle : GomuAbilities.cooldownTicks (selon le Gear)
			false
	),
	MAGU_MAGU_NO_MI(
			"Magu Magu no Mi",
			"Fruit du Magma (Logia, Akainu) : ton corps est du magma, plus brûlant que le feu ; les coups physiques le traversent (la partie touchée fond puis se reforme), le feu et la lave ne te font rien, mais l'eau fige ton magma et le granit marin te touche. Quatre techniques : W Dai Funka (ton bras devient un poing de magma géant projeté comme une éruption), X Inugami Guren (une tête de chien volcanique jaillit de ton bras et mord sa cible), C Meigo (frappe de magma foudroyante à bout portant), V Ryusei Kazan (tu frappes le ciel : une pluie de poings de magma retombe en météores).",
			new String[] {"Dai Funka", "Inugami Guren", "Meigo", "Ryusei Kazan"},
			new int[] {120, 200, 240, 800}, // W 6 s, X 10 s, C 12 s, V 40 s (affichage) ; valeurs réelles : config/minepiece-magu.json
			true // Logia : invulnérable aux attaques physiques (corps de magma : MaguLogia)
	),
	NEKO_NEKO_NO_MI(
			"Neko Neko no Mi, modèle Léopard",
			"Fruit Zoan (Rob Lucci) : B change de forme (humain -> hybride -> léopard -> humain). Hybride : homme-léopard massif de 3 blocs, griffes, crocs et queue, plus fort et plus rapide ; léopard : grand félin à quatre pattes, le plus rapide, bonds puissants. Le Rokushiki décuplé par le fruit : W Tobu Shigan « Bachi » (pichenette du doigt : une balle d'air perce jusqu'à 3 ennemis ; toutes les formes), X Rankyaku « Gaichō » (une grande lame d'air en forme d'oiseau tranche tout sur sa route ; hybride et léopard), C Shigan « Madara » (hybride : rafale de coups de doigt ; léopard : bond sur la proie, griffes et crocs), V Sai Dai Rin : Rokuōgan (hybride : la queue saisit l'ennemi, les deux poings libèrent une onde de choc qui le traverse et frappe aussi ceux qui sont derrière).",
			new String[] {"Tobu Shigan « Bachi »", "Rankyaku « Gaichō »", "Shigan « Madara »", "Sai Dai Rin : Rokuōgan"},
			new int[] {60, 200, 280, 600}, // W 3 s, X 10 s, C 14 s, V 30 s (NekoAbilities.cast, NekoAttacks)
			false
	),
	OPE_OPE_NO_MI(
			"Ope Ope no Mi",
			"Fruit de l'Opération (Paramécia, Trafalgar Law) : B ouvre une ROOM, un dôme bleu translucide autour de toi (maintiens B pour l'agrandir de 10 à 30 blocs ; il reste fixe, dure 40 s, B pour le fermer). Tes techniques ne marchent que si toi et ta cible êtes dans la ROOM. W Shambles (échange de place avec la créature visée ; sur un bloc, tu t'y téléportes ; accroupi, tu échanges ta place avec le bloc), X Takt (maintenir : la cible ou des blocs s'élèvent et suivent ton regard ; relâche pour les lancer), C Counter Shock (décharge électrique à bout portant qui étourdit et saute sur les voisins), V Gamma Knife (coup ultime en cinématique : une lance-éclair verte se forme dans ta main, tu la tiens par le milieu, tu bondis et la plantes dans la poitrine de la cible ; des éclairs verts jaillissent de son corps et ses veines deviennent vertes : dégâts de l'intérieur qui ignorent l'armure. Tu lâches la lance : elle reste plantée et la frappe encore 3 fois, une fois par seconde).",
			new String[] {"Shambles", "Takt", "Counter Shock", "Gamma Knife"},
			new int[] {80, 200, 240, 360}, // W 4 s, X 10 s (au lancer), C 12 s, V 18 s (OpeAbilities) ; ROOM : OpeState.COOLDOWN
			false
	);

	/** Techniques par page (touches W / X / V). */
	public static final int ABILITY_COUNT = 3;
	/** Nombre maximal de techniques d'un fruit (2 pages, ou 2 kits de 4 pour le Soru Soru no Mi). */
	public static final int MAX_ABILITIES = 8;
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
	/** Techniques par page : 4 pour tous les fruits (W, X, C, V) ; au-delà, page 2 (touche R). */
	public int perPage() { return 4; }
	/** Nombre de pages de techniques (le Soru a 2 kits de 4 sur une seule page : R y change de kit). */
	public int pages() { return this == SORU_SORU_NO_MI ? 1 : (abilityNames.length + perPage() - 1) / perPage(); }
	/** Vrai si le corps du fruit est intangible (Logia : les attaques physiques le traversent). */
	public boolean isLogia() { return logia; }
	/** Type affiché : Logia, y compris le Yami Yami no Mi, Logia singulier qui n'a pas d'intangibilité. */
	public boolean isLogiaType() { return logia || this == YAMI_YAMI_NO_MI; }
}
