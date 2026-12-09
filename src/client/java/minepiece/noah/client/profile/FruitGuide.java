package minepiece.noah.client.profile;

import java.util.List;
import minepiece.noah.data.DevilFruit;

/** Fiches de l'onglet Fruit du profil : type, personnage, passifs, et une description par attaque (ordre W, X, C, V). */
public final class FruitGuide {
	/** hold = vrai si l'attaque se maintient (touche gardée enfoncée) ; forms = formes/conditions, ou null. */
	public record Attack(String summary, boolean hold, String forms) {}
	/** extraName = titre d'un groupe d'attaques supplémentaires (ex. « Gear Second (B) », « Kit Zeus (R) ») ou null. */
	public record Extra(String title, List<String> names, List<Attack> attacks) {}
	public record Entry(String type, String user, List<String> passives, List<Attack> attacks, List<Extra> extras, String transform) {}

	public static Entry of(DevilFruit fruit) {
		return switch (fruit) {
			case HIE_HIE_NO_MI -> new Entry("Logia", "Aokiji",
					List.of(
							"Corps de glace : les coups sans Haki le brisent, il se ressoude",
							"L'eau gèle sous tes pas",
							"Haki de l'Armement : glace noire, dégâts x1,25"),
					List.of(
							new Attack("Six lances de glace se forment au-dessus de toi et partent une à une vers ta cible : elles la gèlent ou se plantent au sol.", false, null),
							new Attack("Tu te fends main tendue : la glace recouvre l'ennemi touché, figé en statue qui vole en éclats si on la frappe.", false, null),
							new Attack("Un faisan de glace géant grossit au bout de ton bras gelé, puis fond sur la cible et explose en gelant toute la zone.", true, null),
							new Attack("Ta main au sol lance une immense onde de gel : le terrain se hérisse de pics de glace et les créatures sont figées.", false, null)),
					List.of(), null);
			case MERA_MERA_NO_MI -> new Entry("Logia", "Portgas D. Ace",
					List.of(
							"Corps de flammes : les coups et flèches sans Haki te traversent",
							"Insensible au feu et à la lave, tu ne restes jamais en feu",
							"Haki de l'Armement : ton feu frappe 25 % plus fort"),
					List.of(
							new Attack("Tes deux index tirent une rafale de dix balles de feu précises : petites explosions et cibles enflammées.", false, null),
							new Attack("Une immense colonne de flammes jaillit du sol au point visé : elle aspire les créatures, les brûle et les projette en l'air.", false, null),
							new Attack("Un poing de feu géant file droit devant, traverse les ennemis en les brûlant et explose sur le premier obstacle.", false, null),
							new Attack("Un soleil de feu grossit au-dessus de ta main levée ; relâche pour le lancer : énorme explosion, cratère et incendies.", true, null)),
					List.of(), null);
			case SUKE_SUKE_NO_MI -> new Entry("Paramécia", "Absalom",
					List.of(
							"Invisible : seul le Haki de l'Observation révèle ta silhouette",
							"Coups portés pendant la Disparition : +40 % de dégâts",
							"Invisible, aucun monstre ne peut te prendre pour cible"),
					List.of(
							new Attack("Tu deviens invisible, équipement compris, jusqu'à 60 s ; réappuie pour réapparaître. La recharge part à ton retour.", false, null),
							new Attack("Tu te téléportes dans le dos de l'ennemi visé, jusqu'à 20 blocs, et le frappes d'un violent coup de poing.", false, null),
							new Attack("Une lame invisible tranche tous les ennemis devant toi dans un large arc de 5 blocs et les ralentit.", false, null),
							new Attack("Tu disparais et frappes 8 fois les ennemis autour de toi, en surgissant dans le dos de chacun ; le dernier coup est le plus fort.", false, null)),
					List.of(), null);
			case BOMU_BOMU_NO_MI -> new Entry("Paramécia", "Mr. 5",
					List.of(
							"Immunisé à tes propres explosions",
							"Tes coups de poing explosent",
							"Haki de l'Armement : bombes noires, dégâts x1,25"),
					List.of(
							new Attack("D'une pichenette au nez, tu lances une petite bombe en cloche qui explose fort au premier contact.", false, null),
							new Attack("Tu souffles un air explosif en cône devant toi, qui s'embrase en chapelet d'explosions.", false, null),
							new Attack("Tu fonces droit devant : au premier ennemi touché, ta jambe explose dans un coup de pied qui l'envoie au loin.", false, null),
							new Attack("Tout ton corps se charge, fissuré de feu, puis explose : champignon de feu et gros cratère, sans te blesser.", false, null)),
					List.of(), null);
			case SUPA_SUPA_NO_MI -> new Entry("Paramécia", "Daz Bones (Mr. 1)",
					List.of(
							"Pas de dégâts de chute pendant et juste après une ruée",
							"Tes coupes tranchent aussi les blocs tendres",
							"Haki de l'Armement : lames noires, dégâts x1,3"),
					List.of(
							new Attack("Ton corps devient d'acier 5 s : tu restes en garde, -85 % de dégâts physiques et qui te frappe se coupe. W pour sortir.", false, null),
							new Attack("Tu fonces poignets joints, puis tes lames partent en éventail et tranchent ennemis et murs jusqu'à 16 blocs.", false, null),
							new Attack("Ta taille en X découpe toute la zone devant toi : les ennemis sont tranchés et les blocs réduits en miettes.", false, null),
							new Attack("Des scies tournent autour de tes avant-bras : tu fonces en rafale de coups qui déchiquettent tout et creusent un passage.", false, null)),
					List.of(), null);
			case USHI_USHI_NO_MI -> new Entry("Zoan", "Kaku",
					List.of(
							"Hybride : -20 % de dégâts reçus, +20 % vitesse, +35 % en mêlée",
							"Girafe : -25 % de dégâts reçus, +50 % de PV, sauts plus puissants",
							"Haki de l'Armement : museau, cou et sabots noirs, dégâts x1,25"),
					List.of(
							new Attack("Ta jambe frappe et lance une lame d'air droit devant : elle traverse les ennemis et s'arrête sur les murs.", false, null),
							new Attack("Ramassé à quatre pattes, tu détends ton cou comme un boulet : ton museau carré projette l'ennemi et troue les murs.", false, "Hybride et girafe"),
							new Attack("Ton cou fouette : cinq coups de tête s'abattent devant toi, puis un dernier coup de tête droit devant.", false, "Hybride et girafe"),
							new Attack("Tu tournoies sur une main puis frappes des deux jambes : un cercle de Rankyaku tout autour et une énorme lame devant.", false, "Hybride et girafe")),
					List.of(), "B : humain -> hybride -> girafe -> humain");
			case ZUSHI_ZUSHI_NO_MI -> new Entry("Paramécia", "Fujitora",
					List.of(
							"Ta propre gravité ne te touche jamais"),
					List.of(
							new Attack("Un bloc de terrain s'arrache sous tes pieds et lévite : tu le diriges en vol (Maj pour sauter), réappuie pour atterrir.", false, null),
							new Attack("La gravité s'abat autour de toi : les créatures sont plaquées au sol, même en vol, et le terrain s'effondre en cuvette.", false, null),
							new Attack("La gravité s'inverse autour de toi : créatures et morceaux de sol s'élèvent, flottent, puis s'écrasent au sol.", false, null),
							new Attack("Charge sur 3 niveaux puis relâche : une météorite tombe du ciel sur le point visé et creuse un grand cratère.", true, null)),
					List.of(), null);
			case GORO_GORO_NO_MI -> new Entry("Logia", "Ener",
					List.of(
							"Corps de foudre : les coups et flèches sans Haki te traversent",
							"Défibrillateur : une fois par vie, tu te relèves avec 20 % de PV"),
					List.of(
							new Attack("Pendant la charge ta main puis ton bras deviennent foudre : éclair. Charge plus longtemps : tout ton corps devient foudre et un dragon de foudre fonce sur la cible et explose.", true, null),
							new Attack("Des nuages noirs se forment sur la zone visée et une colonne de foudre géante s'abat, foudroie tout et fore un puits.", false, null),
							new Attack("Un immense nuage d'orage se forme au-dessus de toi et une pluie d'éclairs frappe toute la zone pendant quelques secondes.", false, null),
							new Attack("Une sphère d'orage géante grossit au-dessus de toi ; relâche pour la lancer : énorme explosion de foudre et cratère.", true, null)),
					List.of(), null);
			case ISHI_ISHI_NO_MI -> new Entry("Paramécia", "Pica",
					List.of(
							"Tes techniques puisent dans la roche du terrain",
							"Haki de l'Armement : ta pierre frappe 15 % plus fort"),
					List.of(
							new Attack("D'énormes pics de pierre surgissent du sol visé et projettent les ennemis en l'air ; une forêt de pics en Titan.", false, null),
							new Attack("Ton bras se change en pierre et frappe : onde de choc, cratère et ennemis repoussés ; le poing du titan en Titan.", false, null),
							new Attack("Deux mains de pierre géantes sortent du sol, saisissent ta cible, l'écrasent puis se claquent sur elle.", false, null),
							new Attack("Tu fusionnes avec la roche en titan géant jusqu'à 2 min : la pierre encaisse les coups à ta place. V pour te libérer.", false, null)),
					List.of(), null);
			case BARA_BARA_NO_MI -> new Entry("Paramécia", "Baggy le Clown",
					List.of(
							"Les lames te font 90 % de dégâts en moins, sauf avec le Haki",
							"Techniques débloquées aux niveaux 1, 4, 8 et 18",
							"Haki de l'Armement : poing fusée durci, plus fort"),
					List.of(
							new Attack("Ton bras se détache et file vers la cible, avec l'arme que tu tiens, puis revient à sa place.", false, null),
							new Attack("Tes bras tournoient en rafale autour de toi, puis tout ton corps se sépare et tourbillonne sur une zone plus large.", false, null),
							new Attack("Ton buste vole librement autour de tes pieds et percute les créatures à pleine vitesse ; C pour te rassembler.", false, null),
							new Attack("Tous tes morceaux tourbillonnent en une tornade qui aspire et soulève les créatures autour de toi.", false, null)),
					List.of(), null);
			case GURA_GURA_NO_MI -> new Entry("Paramécia", "Barbe Blanche",
					List.of(
							"Coup chargé au corps à corps : petite onde de choc autour",
							"Techniques débloquées aux niveaux 1, 5, 12 et 25",
							"Haki de l'Armement : dégâts x1,2"),
					List.of(
							new Attack("Ton poing fracture l'air : l'onde perce un couloir de destruction en ligne droite et frappe tout sur son passage.", false, null),
							new Attack("Tu saisis par la tête l'ennemi le plus proche devant toi, le soulèves et l'écrases dans le sol.", false, null),
							new Attack("Un séisme en trois pulsations s'étend autour de toi : le sol se fend en anneaux et les ennemis sont frappés.", false, null),
							new Attack("Près d'un océan, tu fissures l'air des deux poings : un tsunami colossal emporte tout et démolit les constructions.", false, null)),
					List.of(), null);
			case TORI_TORI_NO_MI_PHOENIX -> new Entry("Zoan mythique", "Marco",
					List.of(
							"Vol en hybride et phénix : double Saut pour décoller, et en vol pour couper le vol",
							"En vol : lâche Avancer en vitesse pour planer, touche le sol pour te poser",
							"Flammes bleues : une partie des dégâts reçus se régénère",
							"Phénix complet : +4 d'armure et +4 cœurs",
							"Haki de l'Armement : Hoo-in et ultime 20 % plus forts"),
					List.of(
							new Attack("Tu pointes ta cible : une grosse boule de feu bleue se forme au bout de ton aile, la poursuit et explose.", false, "Hybride et phénix"),
							new Attack("Tu fonds sur la cible comme un météore bleu, après un bond si tu es au sol : impact violent, onde de choc, puis rebond.", false, "Hybride et phénix"),
							new Attack("Des dizaines de plumes enflammées partent de tes ailes et s'abattent par vagues sur la zone visée.", false, "Hybride et phénix"),
							new Attack("Combo en cinématique sur ta cible : griffe de grue et piqué en hybride ; tempête, griffe, Blue Bird et météore en phénix.", false, "Hybride et phénix")),
					List.of(), "B : humain -> hybride -> phénix -> humain");
			case MOKU_MOKU_NO_MI -> new Entry("Logia", "Smoker",
					List.of(
							"Corps de fumée : les coups et flèches sans Haki te traversent",
							"Aucun dégât de chute",
							"Techniques débloquées aux niveaux 1, 5, 12 et 25",
							"Haki de l'Armement : dégâts x1,2"),
					List.of(
							new Attack("Ton poing de fumée s'étire, saisit la première créature sur sa route et la ramène jusqu'à toi.", false, null),
							new Attack("Tes jambes deviennent fumée et te propulsent : les ennemis sur ta route sont frappés et projetés sur le côté.", false, null),
							new Attack("Des serpents de fumée filent vers les ennemis proches, s'enroulent autour d'eux, les immobilisent et les étouffent.", false, null),
							new Attack("Une mer de fumée engloutit la zone : les ennemis sont soulevés dans des cocons, aveuglés, étouffés, puis projetés.", false, null)),
					List.of(), null);
			case YAMI_YAMI_NO_MI -> new Entry("Logia", "Barbe Noire",
					List.of(
							"Pas d'intangibilité : tu subis 10 % de dégâts en plus",
							"Tes coups touchent les Logia et scellent 3 s le fruit de ta cible",
							"Techniques débloquées aux niveaux 1, 6, 12 et 25",
							"Haki de l'Armement : dégâts x1,2"),
					List.of(
							new Attack("Un tourbillon de ténèbres attire la cible dans ta main, scelle son fruit, puis tu la frappes. Il avale aussi les attaques de fruit.", false, null),
							new Attack("Main au sol, une marée de ténèbres s'étend et engloutit plantes, arbres, blocs et créatures dans ta réserve.", true, null),
							new Attack("Une tornade noire sort de ton dos et projette un par un, sur tes ennemis, les blocs de ta réserve. Sans réserve, rien ne part.", false, null),
							new Attack("Une sphère de ténèbres grossit au-dessus de ta main ; relâche pour la lancer : explosion gravitationnelle et cratère.", true, null)),
					List.of(), null);
			case MOCHI_MOCHI_NO_MI -> new Entry("Paramécia spécial", "Charlotte Katakuri",
					List.of(
							"Corps de mochi : les coups sans Haki passent par un trou",
							"Ton mochi colle : il ralentit ou immobilise ce qu'il touche",
							"Haki de l'Armement : poings et masses noirs, dégâts x1,25"),
					List.of(
							new Attack("Ton bras de mochi s'étire en poing géant : il percute la cible et tout sur son trajet, la repousse et la laisse collée.", false, null),
							new Attack("Une rivière de mochi avance au sol : des bras en sortent, saisissent les ennemis, puis une masse de mochi les projette.", false, null),
							new Attack("Des anneaux de mochi tirent une rafale de poings collants sur ta cible, puis un poing géant final la projette.", false, null),
							new Attack("Ton poing colle à l'ennemi et gonfle, le fait tourner en rasant tout, puis l'écrase au fond d'un cratère.", false, null)),
					List.of(), null);
			case SORU_SORU_NO_MI -> new Entry("Paramécia", "Charlotte Linlin (Big Mom)",
					List.of(
							"Prometheus (feu) et Zeus (orage) flottent à tes côtés",
							"Haki de l'Armement : dégâts x1,25"),
					List.of(
							new Attack("Prometheus gonfle et crache une énorme boule de feu qui explose en dôme de flammes sur ta cible.", false, null),
							new Attack("Un mur de feu géant part devant toi et s'élargit en avançant sur 18 blocs.", false, null),
							new Attack("Prometheus gonfle et fonce sur 24 blocs : tout ce qu'il traverse brûle, et sa traînée de feu reste 3 s.", false, null),
							new Attack("Prometheus crache un énorme laser de feu qui suit ton viseur jusqu'à 6 s ; relâche pour l'arrêter dans une explosion.", true, null)),
					List.of(new Extra("Kit Zeus (R)",
							List.of(fruit.abilityName(4), fruit.abilityName(5), fruit.abilityName(6), fruit.abilityName(7)),
							List.of(
									new Attack("Zeus grossit sous tes pieds : tu voles en le dirigeant et il électrocute ce qu'il touche ; W pour descendre.", false, null),
									new Attack("Zeus charge puis tire un énorme rayon de foudre qui traverse tout sur 36 blocs, jusqu'au premier bloc.", false, null),
									new Attack("Zeus fonce sur jusqu'à 6 ennemis proches pour les électrocuter, puis un réseau d'éclairs les relie et explose.", false, null),
									new Attack("Zeus devient un nuage géant : 6 s de pluie d'éclairs autour de toi, puis une colonne de foudre gigantesque.", false, null)))),
					"R : passe du kit Prometheus au kit Zeus, et inversement");
			case DOKU_DOKU_NO_MI -> new Entry("Paramécia", "Magellan",
					List.of(
							"Immunisé au poison, au Wither, à la faim et à la nausée",
							"Tes coups de poing empoisonnent",
							"Qui te frappe au corps à corps sans Haki s'empoisonne",
							"Haki de l'Armement : dégâts x1,25"),
					List.of(
							new Attack("Tu lances trois boules de poison en rafale : elles éclatent et laissent des flaques bouillonnantes qui empoisonnent.", false, null),
							new Attack("Tu craches un torrent de poison qui blesse tout sur son passage et retombe en nuage toxique pendant 9 s.", false, null),
							new Attack("Une, deux puis trois têtes de dragon de poison sortent de ton dos ; relâche pour qu'elles mordent et empoisonnent.", true, null),
							new Attack("Un démon de venin se dresse derrière toi 30 s : attaques plus fortes, plus larges, avec Wither et -30 % de recharge. V pour finir.", false, null)),
					List.of(), null);
			case BUKI_BUKI_NO_MI -> new Entry("Paramécia", "Baby 5",
					List.of(
							"Invulnérable dans le missile et pendant que tu te reformes",
							"Pas de dégâts de chute après la Missile Girl",
							"Haki de l'Armement : armes noires, dégâts x1,25"),
					List.of(
							new Attack("Ton bras se tend vers le viseur et devient un gros revolver : un seul tir puissant sur la première cible touchée.", false, null),
							new Attack("Ta jambe droite devient une mitrailleuse Gatling qui tire en rafale là où tu vises ; tu ralentis pendant le tir.", true, null),
							new Attack("Le haut de ton corps devient une immense épée qui s'abat devant toi ; l'impact lance une onde tranchante au ras du sol.", false, null),
							new Attack("Tu deviens un missile dirigé par ton regard, 3 s au plus : il explose à l'impact et brûle, puis tu te reformes indemne.", false, null)),
					List.of(), null);
			case GOMU_GOMU_NO_MI -> new Entry("Paramécia", "Monkey D. Luffy",
					List.of(
							"Corps en caoutchouc : insensible aux chutes et à la foudre",
							"Haki de l'Armement : bras noirs, dégâts x1,25",
							"Haki des Rois : dégâts encore x1,15"),
					List.of(
							new Attack("Ton bras s'étire vers le viseur, jusqu'à 16 blocs, frappe le premier ennemi ou obstacle, puis revient comme un élastique.", false, "Forme de base"),
							new Attack("Une pluie de poings étirés frappe tout dans un cône devant toi ; quand tu lâches, un dernier coup projette les cibles.", true, "Forme de base"),
							new Attack("Tes bras s'étirent loin derrière toi, puis tes deux paumes jaillissent : gros dégâts et très forte projection.", false, "Forme de base"),
							new Attack("Tes mains s'accrochent au bloc visé, jusqu'à 35 blocs, et tu es catapulté dessus en percutant les créatures sur ta route.", false, "Forme de base")),
					List.of(new Extra("Gear Second (B)",
							List.of("Gomu Gomu no Jet Pistol", "Gomu Gomu no Jet Rafale", "Gomu Gomu no Jet Bazooka", "Gomu Gomu no Red Hawk"),
							List.of(
									new Attack("Ton poing part presque instantanément vers le viseur, plus loin et plus fort que le Pistol.", false, "Gear Second"),
									new Attack("Une rafale encore plus rapide de poings étirés dans un cône devant toi, terminée par un coup qui projette.", true, "Gear Second"),
									new Attack("Tes deux paumes jaillissent presque sans élan : double impact plus large, avec un souffle d'air autour.", false, "Gear Second"),
									new Attack("Ton bras se couvre de Haki et ton poing s'embrase en filant : explosion de feu, cible enflammée et forte projection.", false, "Gear Second")))),
					"B : forme de base <-> Gear Second");
			case MAGU_MAGU_NO_MI -> new Entry("Logia", "Akainu",
					List.of(
							"Corps de magma : les coups sans Haki te traversent et fondent",
							"Insensible au feu et à la lave ; qui te frappe se brûle",
							"L'eau, la pluie et le granit marin touchent ton vrai corps",
							"Haki de l'Armement : dégâts x1,25"),
					List.of(
							new Attack("Ton bras devient un poing de magma géant projeté comme une éruption : il écrase et creuse ce qu'il frappe.", false, null),
							new Attack("Une tête de chien de magma jaillit de ton bras, mord sa cible, puis explose en arrachant le terrain.", false, null),
							new Attack("Frappe de magma foudroyante à bout portant : une explosion concentrée au contact perce une trouée profonde.", false, null),
							new Attack("Tu frappes le ciel : une pluie de poings de magma retombe en météores, creuse des cratères et laisse de la lave en feu.", false, null)),
					List.of(), null);
			case NEKO_NEKO_NO_MI -> new Entry("Zoan", "Rob Lucci",
					List.of(
							"Hybride : +15 % vitesse, +40 % de dégâts en mêlée",
							"Léopard : +40 % vitesse, bonds plus puissants",
							"Haki de l'Armement : dégâts x1,25"),
					List.of(
							new Attack("D'une pichenette, tu tires une balle d'air vers le viseur qui perce jusqu'à 3 ennemis.", false, null),
							new Attack("D'un revers de griffes, une grande lame d'air en forme d'oiseau part droit devant et tranche tout sur sa route.", false, "Hybride et léopard"),
							new Attack("Hybride : rafale de 10 coups de doigt. Léopard : bond sur la proie, puis 7 coups de griffes et de crocs.", false, "Hybride et léopard"),
							new Attack("Ta queue saisit l'ennemi le plus proche devant toi et le soulève, puis une onde le traverse et frappe ceux derrière.", false, "Hybride et léopard")),
					List.of(), "B : humain -> hybride -> léopard -> humain");
			case OPE_OPE_NO_MI -> new Entry("Paramécia", "Trafalgar Law",
					List.of(
							"ROOM (B) : dôme bleu de 10 à 30 blocs (maintiens B), 40 s",
							"Techniques seulement si toi et ta cible êtes dans la ROOM",
							"Recharge de la ROOM : 20 s après sa fermeture"),
					List.of(
							new Attack("Tu échanges ta place avec la créature visée dans la ROOM ; visant un bloc, tu t'y téléportes ; accroupi, le bloc prend ta place.", false, "Dans la ROOM"),
							new Attack("La cible, ou les blocs autour du point visé, s'élèvent puis suivent ton regard ; relâche pour les lancer : ils frappent ce qu'ils touchent.", true, "Dans la ROOM"),
							new Attack("Tes paumes libèrent une décharge de défibrillateur à bout portant : gros dégâts, recul, cible étourdie, arcs sur ses voisins.", false, "Dans la ROOM"),
							new Attack("Une courte lame d'énergie verte se forme dans ta main et transperce la cible : dégâts internes qui ignorent l'armure, puis saignement.", false, "Dans la ROOM")),
					List.of(), "B : ouvrir / fermer la ROOM (maintenir : l'agrandir)");
		};
	}

	private FruitGuide() {}
}
