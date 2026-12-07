# Tori Tori no Mi, modèle Phénix — documentation

Fruit Zoan mythique de Marco pour MinePiece (Minecraft 26.3, Fabric Loader 0.20.1, Fabric API 0.166.2+26.3, Java 25,
mappings Mojang). Aucune bibliothèque externe : pas de GeckoLib (aucune version fiable pour 26.3) ; le mod lit
directement les fichiers **Blockbench** (`.bbmodel`) et joue leurs animations.

## V2 (05/12/2026) : modèles lisses et feu simulé dans Blender — état actuel

Demande : tout refaire (phénix complet, forme hybride, effets des 4 techniques, transformations et régénération) dans le
style du Mera V2 : maillages lisses modelés par script dans Blender, feu **simulé** (Mantaflow) rendu en planches
d'animation, bleu cyan et jaune, semi-réaliste. Ailes de la forme hybride : « de pure flamme ». Référence : description
et images du One Piece Wiki (huppe de flammes jaunes, corps de flammes bleues en partie jaunes, serres, trois longues
plumes de queue jaunes faites d'anneaux liés). Vol, touches et réglages inchangés.

| Rôle | Fichier |
|---|---|
| Feu simulé (Mantaflow, Cycles) | `tools/blender/make_phoenix_fire.py` → `textures/fx/phoenix/v2/flames.png` (même flamme en boucle, 3 couleurs côte à côte : cyan, doré, mêlé ; 24 × 4 images de 128 × 256) et `explosion.png` (32 images de 256 × 256) ; planches séparées et aperçus dans `tools/blender/out/phoenix_fire/` |
| Modèles, poids, animations | `tools/blender/make_phoenix_models.py` → `phoenix/phoenix_{full,hybrid,feathers}_v2.phx` (maillage texte : sommets dans la pose de repos affichée, 3 os par sommet, points de flamme), `phoenix/phoenix_{full,hybrid}_v2.bbmodel` (squelettes de l'ancien modèle sans cubes ; animations de vol et de repos refaites, les autres reprises), `textures/fx/phoenix/v2/{body,scroll}.png` ; aperçus et `.blend` dans `tools/blender/out/phoenix_v2/` |
| Rendu | `PhxMesh` (lecture, skinning `S_i = M_i · repos_i⁻¹`, passe de base, feu qui défile, fondu, plumes isolées, points de flamme), `PhoenixFire` (flammes et explosions simulées triées du loin au près, lueurs), `PhoenixLayer` (formes, transformations, régénération), `PhoenixFx` (4 techniques, traînées de vol), `PhoenixModels` |
| Test en jeu | `src/gametest/.../PhoenixV2Test.java` (vraies touches B, Z, X, C, V ; captures `v2_*`) |

Lancer : `blender -b --factory-startup --python tools/blender/make_phoenix_fire.py [-- flamme planche explosion]` (~3 min,
GPU), puis `blender -b --factory-startup --python tools/blender/make_phoenix_models.py [-- modeles anims apercus]`
(~10 s). Les os gardent leurs noms : `PhoenixView` (animations, mouvements secondaires), le serveur et le vol n'ont pas
changé. Les anciens modèles Blockbench et `PhoenixFlames` restent utilisés seulement pour les repères de visée (anneaux
au sol), les griffures et la chaîne dorée des traînées.

**Plumes de feu « Marco »** (retour du joueur : « les ailes font pas assez plume de feu », « le corps est pas assez
détaillé »). Références du wiki : Hoo-in, King contre Marco, forme bête. Ce qui a changé :
- **Ailes** (`build_wing`) : la nappe lisse n'est plus qu'un fond caché. Par-dessus :
  - trois rangées de **couvertures** en écailles de flamme sur chaque face, la rangée du bord d'attaque par-dessus ;
  - de longues **rémiges** de flamme : secondaires au bord de fuite, primaires en éventail sur les os `prim_*` ;
  - une **mèche fourchue** qui se détache de chaque rémige aux deux tiers et s'enroule à l'opposé.

  Chaque plume (`feather`) est une langue large à pointe effilée. Son cœur est cyan très clair (presque blanc vers la
  pointe) et elle a un liseré bleu plus profond. Des **taches de flamme jaune orangé** en forme de virgule sont posées
  dessus (petit maillage, pas de bruit de couleur).
- **Corps du phénix** : le cou, le poitrail, le dos et le ventre portent un **plumage** de plumes de flamme couchées
  (`surface_feathers` : réparties sans chevauchement, elles suivent le flux tête → queue et se relèvent au bout). La
  tête reste lisse sous sa huppe et la croix du poitrail reste visible. S'y ajoutent :
  - une « culotte » de plumes sur les cuisses ;
  - quatre longues traînées de queue fourchues, avec taches dorées ;
  - un éventail de couvertures à la naissance de la queue.
- **Hybride** : une touffe de huit plumes de flamme en éventail sur chaque épaule, là où naissent les ailes.
- **Contour d'encre** comme dans l'anime : `PhxMesh.emitOutline`, une coque gonflée le long des normales et dessinée à
  l'envers, si bien que seul son bord dépasse autour de chaque plume. L'épaisseur est `PhoenixLayer.INK` (0,22 pixel du
  modèle). Le trait est bleu soutenu sous le cyan, orange brûlé sous l'or, et il n'est pas dessiné de loin.
- **Faces en quads** : `finish()` ne triangule plus que les polygones de plus de 4 côtés. Le `.phx` accepte des faces de
  3 ou 4 sommets, et `PhxMesh` les envoie telles quelles : il y a deux fois moins de sommets à émettre qu'avec des
  triangles dégénérés.
- Le feu qui défile n'éclaircit plus qu'à 30 % (l'effet « glace » disparaît). Il est coupé sur le plumage du corps.
  Les flammes simulées sont plus grandes (×2,1 sur l'hybride, ×1,9 sur le phénix) et plus nombreuses : pointes des
  rémiges et de leurs mèches, dernière rangée de couvertures, épaules, queue.

**Retouches suivantes** (« ailes plus flamme », « tête et corps », « forme hybride », « la queue pas assez longue »,
« le visage fait trop poulet ») :
- **Plumes ondulées** : bord festonné (`tongue_line(wave=…)`), mèches qui s'enroulent, et **frémissement** en jeu
  (colonne 19 du `.phx` = poids ; `PhxMesh.flutter`, amplitude `PhoenixLayer.FLUTTER`).
- **Tête du phénix complet** refaite d'après les images du wiki : crâne fin et allongé prolongé par un museau, **bec de
  flamme bleu clair**, fin et à peine crochu (l'ancien bec jaune et court faisait « poulet »), œil mi-clos de Marco sous
  une lourde paupière. La huppe est une **torche** : une grande flamme dressée, deux qui s'ouvrent sur les côtés, deux
  vers la nuque, chacune doublée d'une flamme croisée pour avoir du volume de profil (l'ancienne rangée de plumes
  d'avant en arrière faisait crête de coq). Joues et sourcils en flammes d'or. Marque de Barbe Blanche en relief.
- **Queue** : les trois chaînes d'anneaux dorés passent de 9 à **20 maillons** (os `chain_k_9…19` ajoutés au squelette
  par `extend_chains` ; `FULL_CHAIN` dans le script et `PhoenixView`), les traînées de feu de 44-52 à 64-74 pixels.
  Posé, la courbure de chaque maillon (`PhoenixView.CHAIN_PERCH`) fait descendre la queue en arc jusqu'au sol puis
  traîner à plat. Hybride : 9 maillons au bas du dos (`HYB_CHAIN`).
- **Hybride** : les ailes sortent vraiment des bras (ligne du bras), touffe de flammes sur chaque épaule, manchon de
  plumes de flamme sur les tibias.

**ULTIME (touche V, 4e technique)** : un **combo en cinématique**, différent selon la forme (il remplace la ruée
d'Ongle, dont il reprend les griffures). Code : `PhoenixUlt` (trajectoires et instants PARTAGÉS par le serveur et le
client), `PhoenixAttacks.ult/tickUlt` (coups, cible tenue, effets), `PhoenixUltClient` (pilotage du lanceur, plans de
caméra avec `CinematicCamera`, si `/confort cinematiques` est actif), `PhoenixView` (poses par phase).
- **Hybride (5 s)** : ailes ouvertes → ruée, 1re griffure → la cible est projetée en l'air, coup de pied montant → quatre
  traversées en croix, une griffure à chaque passage → il monte au-dessus → Hoo-in : piqué en météore → impact au sol
  (explosion, onde, cratère) → rebond.
- **Phénix complet (6,5 s)** : il se dresse et s'élève → Tempête de plumes qui cloue la cible → ruée qui la traverse,
  griffe géante → demi-tour, **Blue Bird** qui explose sur la cible en l'air → montée dans le ciel → **météore** géant →
  impact colossal → il renaît de la colonne de flammes.
- La créature visée est tenue sur sa trajectoire jusqu'à l'impact (jamais un joueur). Sans cible : un point au sol
  devant. Réglages (`config/minepiece-phoenix.json`) : `ultHitDamage*`, `ultFinisherDamage*`, `ultRange*`,
  `ultHitRadius`, `ultImpactRadius*`, `ultKnockback`, `ultHoldTarget`, `ultCooldown` (900 ticks = 45 s).

## 1. Fichiers

| Rôle | Fichier |
|---|---|
| Générateur (textures, modèles, animations, icônes, aperçus) | `tools/phoenix/*.java` → `java tools/phoenix/MakePhoenix.java` |
| Modèles Blockbench (livrables, textures intégrées) | `tools/phoenix/models/tori_tori_phoenix_{fruit,hybrid,full,blue_bird,feathers,talons,fx}.bbmodel` |
| Modèles lus par le jeu | `src/client/resources/assets/minepiece/phoenix/*.bbmodel` (hybride, complet, Blue Bird, plumes) |
| Textures des modèles | `textures/entity/phoenix/phoenix_hybrid_atlas.png` (hybride), `phoenix_full_atlas.png` (phénix complet), images 512×512 pour un espace UV 256×256 ; `phoenix_atlas.png` (256×256 : Blue Bird, plumes de la Tempête) |
| Fruit : modèle d'objet 3D + icône | `models/item/tori_tori_no_mi_phoenix_3d.json`, `textures/item/tori_phoenix_fruit_3d.png`, `textures/item/tori_tori_no_mi_phoenix.png` (64×64) |
| Icônes HUD | `textures/gui/fruit/phoenix_0.png` (Blue Bird), `phoenix_1.png` (Hoo-in), `phoenix_2.png` (Tempête) |
| Flammes bleues / dorées | `textures/fx/phoenix/*.png`, particules `textures/particle/phoenix_{feather,spark}.png` |
| Serveur | `src/main/java/minepiece/noah/ability/phoenix/` (`PhoenixAbilities`, `PhoenixAttacks`, `PhoenixRegen`, `PhoenixState`, `PhoenixAnim`, `PhoenixConfig`), `mixin/PhoenixKickMixin` |
| Client | `src/client/java/minepiece/noah/client/phoenix/` (`BbModel`, `PhoenixView`, `PhoenixLayer`, `PhoenixFlames`, `PhoenixFx`, `PhoenixFlightClient`, `PhoenixModels`, `PhoenixClient`), mixins `FirstPersonPhoenixMixin`, `CameraPhoenixMixin`, ajouts dans `AvatarRendererMixin` / `PlayerModelMixin` |
| Réglages | `config/minepiece-phoenix.json` (créé au premier lancement) |
| Aperçus | `tools/phoenix/previews/*.png` (rendus logiciels des vrais modèles) et captures en jeu `build/run/clientGameTest/screenshots/phenix_*.png` |

## 2. Enregistrement du fruit

- `DevilFruit.TORI_TORI_NO_MI_PHOENIX` (nom, description, 3 techniques, recharges affichées, non Logia).
- `ModItems.TORI_TORI_NO_MI_PHOENIX` (`minepiece:tori_tori_no_mi_phoenix`), palier légendaire (couleur cyan), consommable
  comme les autres fruits (`DevilFruitItem`), présent dans l'onglet créatif et le Coffre à Fruits (poids par défaut).
- Affichage : `items/tori_tori_no_mi_phoenix.json` choisit l'icône 2D en inventaire / barre rapide et le modèle 3D
  partout ailleurs (main droite / gauche, 1re et 3e personne, au sol, cadre, tête).
- Commande de test : `/fruit` du mod, ou `/give @s minepiece:tori_tori_no_mi_phoenix`.

## Refonte « Marco » (29/11/2026) — état actuel

Demande : modèles et animations de la forme hybride, du phénix complet et des transformations plus fidèles à Marco,
plus beaux / plus détaillés, animations plus fluides. Références : images de l'anime (Wano pour l'hybride, Marineford
pour le phénix) et la description du One Piece Wiki (« oiseau vaguement en forme de paon, entièrement de flammes bleues
(en partie jaunes), huppe de flammes jaunes, ailes à ocelles, serres, trois longues plumes de queue jaunes faites de
cercles liés »). Les sections plus bas décrivent les versions précédentes (historique).

- **Style « anime »** : nouvelles textures peintes 2 fois plus fines (image 512×512 pour un espace UV 256×256) par
  `tools/phoenix/Cel.java` (formes en distance signée : aplats nets, 3 à 4 tons, trait fin, aucun bruit de pixel) et
  `tools/phoenix/Toon.java` (flammes, taches de flamme jaune-orangé, plumes, écailles, serres).
- **Forme hybride** (`Hybrid.java`, texture propre `phoenix_hybrid_atlas.png` + surcouche `phoenix_hybrid_fire_0..7.png`,
  générées par `HybridAtlas.java`) : comme Marco à Wano, de vraies **ailes de plumes cyan pâle** cernées d'un trait cyan :
  sur chaque section, deux couches de couvertures en écailles (devant et derrière, `mem_*`) qui recouvrent la racine
  des longues rémiges (secondaires `fs_`, primaires `fp_` en éventail), taches de flamme jaune-orangé peintes sur les
  plumes ; petites langues de feu vives à la pointe des plumes et sur le bord d'attaque (`fe_` invisibles,
  `PhoenixFlames.Style.HYBRID` raccourci : l'aile reste lisible), éclats de flamme dorés qui montent des ailes
  (`loc_gold_*`). Tête et torse humains (plus de huppe ni de plumes de dos, comme Marco). **Trois chaînes d'anneaux
  dorés** pendent du bas du dos (`tail_h` / `chain_k_j`) et se balancent, filent derrière en courant ou en vol.
  Serres **cyan à griffes blanches**, manchette de plumes pâles.
- **Phénix complet** (`Full.java`, `FullAtlas.java`) : feu cyan vif à reflets blanc bleuté traversé de taches de flamme
  jaune-orangé ; huppe de **grandes flammes orangées** en plaques croisées (visibles de face comme de profil) et flammes
  orangées aux joues ; œil mi-clos de Marco ; marque bleu sombre en croix sur le poitrail ; plumes des ailes en
  langues de feu qui se divisent ; **queue : trois longues chaînes d'anneaux dorés** (`chain_k_0..8`, 9 maillons
  articulés) au milieu de quatre traînées de feu cyan ; serres cyan à griffes blanches.
- **Taille** (retour de l'utilisateur : « on dirait juste un paon ») : le phénix complet est affiché à l'échelle
  `PhoenixAnim.FULL_SCALE = 1,5` (au lieu de 0,85) : ~13 blocs d'envergure, ~4 blocs de haut posé ; corps, poitrail,
  cou et cuisses épaissis, éventail de la queue resserré. Les effets réglés pour l'ancien oiseau suivent le rapport
  `FULL_GROWTH` (cocon et explosion de la transformation, halo, étincelles, régénération, départ du Blue Bird, traînée
  de vol, pivot du tangage). Caméra : `fullCameraDistance` passe à 7 (config v2 : un ancien fichier resté à 3,5 est
  mis à jour, une valeur choisie à la main est gardée). La hitbox reste celle du joueur. Pour changer la taille :
  modifier `FULL_SCALE` (une seule constante).
- **Techniques (4) et touches** : W Blue Bird, X Hoo-in, C Tempête du Phénix, **V Ongle** (nouvelle) ; pour le Phénix,
  **B = forme suivante** (humain -> hybride -> phénix -> humain ; comme les autres fruits à 4 techniques, V est la 4e
  technique ; le bandeau de forme de la HUD affiche B). Plus de touche dédiée au retour humain (retirée à la demande de
  l'utilisateur) : depuis le phénix, B ramène à la forme humaine.
  - *(Historique : depuis la V2, V lance l'ULTIME en cinématique, voir la section « Phénix V2 » plus haut ; la ruée
    d'Ongle décrite ici n'existe plus, ses griffures servent dans le combo.)*
    **Ongle** (鶴爪, « griffe de grue », technique canon de Marco à Wano) : ruée en vol vers la cible, serre droite tendue
    (créature suivie, sinon droit devant), puis lacération en cône devant la serre (gros recul) : trois griffures de
    flamme qui se tracent l'une après l'autre (texture `fx/phoenix/claw.png` : cœur blanc, corps cyan, liseré doré),
    onde de choc nette (`fx/phoenix/shock_cel.png`), sillage de trois griffes pendant la ruée, serre qui brûle.
    Serveur `PhoenixAttacks.ongle` (même pilotage client que le piqué du Hoo-in : `ONGLE_DASH`, fin par `HOOIN_REBOUND`),
    animation `ongle` (hybride et phénix), réglages `ongle*` dans la config (dégâts 9 / 13, portée 12 / 16, vitesse,
    portée de la lacération, recul, recharge 160 ticks).
  - **Blue Bird** : la masse de feu canon se forme toujours au bout de l'aile ; en vol elle prend la forme d'un **oiseau
    de feu** qui bat des ailes (comme dans l'anime) : le modèle du phénix complet réduit, avec ses flammes et ses chaînes
    dorées, la boule bleue et jaune devient son cœur.
  - **Hoo-in** : ondes de choc nettes au style anime ; à l'impact du météore, une **empreinte de serre** (trois griffes
    et l'ergot) se grave en feu sur le sol dans le sens du lanceur, puis s'éteint.
  - **Tempête du Phénix** : les plumes sont celles des ailes de Marco (cyan pâle cernées, flamme dorée : texture de la
    forme hybride, lumineuses des deux côtés), langues de feu claires, onde nette au sol.
  - **Icônes HUD** `gui/fruit/phoenix_0..3.png` refaites au nouveau style (`Icons.java`).
  - Test en jeu : `PhoenixAttaquesTest` (préfixe `attaque_`, ralenti `/tick rate 7`, caméra fixe de côté).
- **Chaînes d'anneaux** : localisateurs sans face `fr_*` (segment + diamètre = épaisseur en X) ; le jeu dessine des
  anneaux qui se touchent (`textures/fx/phoenix/tail_ring.png`), chacun tourné vers la caméra mais incliné dans le
  sens de la chaîne (`PhoenixFlames.rings`) ; `PhoenixView` les fait onduler (onde de la racine à la pointe), pendre en
  courbe derrière l'oiseau posé et s'étirer avec la vitesse.
- **Animations plus fluides** : interpolation catmull-rom **bouclée** (`BbModel.Track.cyclic`, `Bb.Anim.sample`) :
  vitesse continue au raccord de chaque cycle (battements, repos) au lieu d'un à-coup ; fondu entre modes de vol
  allongé à ~0,45 s ; repos de l'hybride qui respire (4 s, main en retard sur le bras) ; transformation en hybride
  chorégraphiée (les ailes se ramassent, puis se déploient section par section — bras, avant-bras, main — l'éventail
  des primaires dépasse et se pose, grand battement vers l'avant) ; retour humain qui replie la main d'abord ; vers le
  phénix, les ailes battent une fois puis s'enroulent dans le cocon.
- Test en jeu : `src/gametest/.../PhoenixRefonteTest.java` (préfixe `refonte_` : transformations image par image,
  monde figé par `/tick freeze` ; séquences `refonte_gif_*` pour des GIF).

## Forme hybride (version retravaillée)

Les bras deviennent les ailes (comme Marco) : ailes plus grandes (x1,28) qui naissent aux épaules, bras humains cachés en
3e et 1re personne. Chaque section d aile porte des plumes ET des masses de flammes peintes (plumage de feu, taches
dorées, langues de flamme courbes) ; une crête de flammes remonte le long du bord d attaque et plusieurs langues de feu
animées jaillissent sur tout le bas des ailes. Au sol, ailes repliées en cape ; marche et course calées sur les pas
(ailes en balancier, rejetées en arrière en courant), passage marche / course lissé. Huppe de flammes bleues et
dorées, flammes aux tempes. Jambes : la jambe humaine s arrête au genou, puis manchette de plumes, tarse d oiseau fin et
serres à trois doigts articulés + ergot ; les deux jambes sont séparées.

### Ailes de feu (refonte)

Les ailes hybrides ne sont plus des plumes peintes mais du **feu** (comme Marco) :
- régions propres à l hybride dans l atlas (`H_PRIMARY`, `H_SECONDARY`, `H_COVERT`, `H_SMALL`, `H_EDGE`, y ≥ 176) : chaque
  plume est une langue de flamme effilée qui s enroule (contour azur, corps cyan, cœur blanc bleuté, éclats dorés) ; les
  masses de feu (`WING_FLAME`) sont des rangées de langues imbriquées terminées par de grandes langues enroulées. Le
  phénix complet garde ses plumes (régions d origine inchangées) ;
- **surcouche de feu animée** : `textures/entity/phoenix/phoenix_fire_0..7.png` (mêmes UV que l atlas, générées par
  `Atlas.fire`) jouées en boucle en fondu enchaîné par-dessus toute la forme hybride : des filaments de flamme coulent de
  la racine vers la pointe des flammes ;
- langues de feu procédurales plus grandes, plus larges et plus denses (`PhoenixFlames.Style.HYBRID`) qui montent et
  filent vers l arrière, étincelles qui s échappent des ailes, lueur sur chaque masse de feu (plus forte la nuit) ;
- transformation : feu en spirale autour des bras, les ailes naissent comme du **feu pur translucide** puis deviennent
  pleines (`PhoenixView.wingSolid` / `wingHeat`), éclair de lumière au déploiement ; au retour, elles se dissolvent dans
  le brasier.

### Phénix complet (refonte « Marco »)

L oiseau entier est du **feu bleu** (le phénix complet a sa propre texture : la forme hybride, le Blue Bird et les plumes
de la Tempête ne sont pas touchés) :
- texture `textures/entity/phoenix/phoenix_full_atlas.png` (générée par `tools/phoenix/FullAtlas.java`) et surcouche de
  feu animée `phoenix_full_fire_0..7.png` (les flammes cyan ET dorées coulent) ;
- silhouette (`Full.java`) : corps fin, long cou en S (4 segments), petite tête élégante (grands yeux cerclés, bec fin
  crème, huppe de flammes dorées), cœur de flammes dorées au poitrail, flammes autour du cou ; ailes gigantesques
  (~140 px d envergure, ~7 blocs en jeu) en trois zones : base dense à éclats d or (`WING_BASE`), couches centrales
  étirées cyan / or (`WING_MID`), extrémités en langues de feu divisées en plusieurs pointes (`WING_TIP`, 7 os en
  éventail) ; queue de 5 traînées de feu de 3 segments articulés (`trail_i_0..2`, cyan ou à cœur doré) ; pattes fines bien
  séparées, serres dorées (3 doigts + ergot), repliées en vol ;
- au repos les ailes restent à demi ouvertes et abaissées (port majestueux) ;
- jeu : surfaces jamais assombries par l éclairage des entités (`BbModel.flatFire`), langues de feu
  `PhoenixFlames.Style.FULL` / `FULL_FAST` (étirées vers l arrière en vol rapide), étincelles, lueurs ; chaque traînée de
  la queue ondule de son côté et s étire avec la vitesse (`PhoenixView`), la huppe bouge même immobile ;
- vitrine en jeu : `src/gametest/.../PhoenixFullShowcaseTest.java` (captures 1600 x 900 et séquences pour GIF).

## 3. Formes et transformations (architecture Zoan réutilisée)

Même architecture que le Ushi Ushi no Mi : un état synchronisé à tous les clients (`PhoenixState`, attachement
`ModAttachments.PHOENIX`, jamais sauvegardé) ne contient que des instants en temps de jeu ; chaque client calcule les
animations localement, donc identiques pour tout le monde sans paquet par tick.

- **V** : forme suivante (Humaine → Hybride → Phénix → Humaine), **B** : retour humain (touches du mod, modifiables).
- Durées (config) : hybride 40 ticks (2 s), phénix 60 ticks (3 s), retour 30 / 40 ticks.
- Transformation hybride : flammes enroulées autour des bras, les ailes poussent repliées, les plumes sortent rangée par
  rangée (couvertures, secondaires, primaires une à une), les serres apparaissent, puis déploiement violent avec onde de
  flammes au sol, pose finale. Les bras humains sont cachés dès que les ailes ont pris de l'ampleur (jamais de bras
  visibles à travers les ailes, pas de double modèle).
- Transformation en phénix : aura, les ailes s'ouvrent en grand et se dissolvent, **cocon de flammes** dans lequel le
  changement de corps a lieu (le phénix grandit replié, tête rentrée, queue fermée), puis il dresse la tête, crie (bec
  ouvert), explosion de flammes, battement. Retour : les ailes l'enveloppent, il se résorbe dans le cocon.
- Statistiques : hybride +8 % de vitesse ; phénix +8 PV, +4 armure ; distance de caméra 3e personne +1 / +3,5 blocs
  (attribut `camera_distance` du jeu : la caméra ne traverse pas les murs). La hitbox reste celle du joueur.
- Nettoyage : déconnexion, mort, réapparition, changement de dimension, fruit retiré ou scellé (eau) → humain, vol coupé,
  attributs retirés.

## 4. Vol (hybride et phénix seulement)

Le client déplace son joueur (comme Minecraft) ; le serveur valide tout. Pas d'« allowFlying » : le vol créatif reste
impossible ; seul l'anti-« vol interdit » est neutralisé pendant un vol validé (`PhoenixKickMixin`).

Le phénix n'a aucune touche à lui (plus de catégorie dans Options > Commandes) : tout passe par les touches normales.

| Action | Touche |
|---|---|
| Décoller | double appui sur **Saut** |
| Couper le vol en l'air | double appui sur **Saut** en vol (comme le vol créatif) ; la chute est amortie jusqu'au sol |
| Se poser | descendre jusqu'au sol : atterrissage automatique |
| Monter / descendre | **Saut** / **S'accroupir** |
| Avancer / vol rapide | **Avancer** / **Sprint** |
| Planer | lâcher **Avancer** en vitesse (sans monter ni descendre) : on glisse sur sa lancée |
| Piqué | regarder vers le bas en avançant (ou en planant) |
| Freinage | **Reculer** en vitesse, puis vol sur place |

États : au sol, décollage (accroupi + deux battements puissants), montée, vol stationnaire, vol normal (battements),
rapide (ailes rabattues, traînées), plané (perte d'altitude progressive, on regagne de la vitesse en piquant), virages
avec roulis (corps incliné, queue en gouvernail), piqué, freinage, atterrissage automatique.
Physique : accélération et inertie (maniabilité selon la maîtrise), vitesse maximale, endurance (coût selon le mode,
plané gratuit, recharge au sol, épuisement = plané seulement), contrôle de vitesse côté serveur, chute amortie à
l'atterrissage. Caméra : roulis très léger (≤ 6°), 1re personne sans bras ni objet (le bec et les ailes ne masquent
rien), 3e personne plus éloignée en phénix.

## 5. Techniques (touches des techniques du mod : Z / X / C par défaut)

| | Blue Bird | Hoo-in | Tempête du Phénix |
|---|---|---|---|
| Lancement | balayage de l'aile droite (hybride) / grande aile (phénix) | coup de pied de serre | les deux ailes s'arment puis projettent |
| Effet | petit phénix d'énergie animé (tête, bec, yeux, ailes qui battent, queue en flammes), traînée cyan, plumes ; à l'impact ses ailes s'ouvrent, explosion bleue, recul ; jamais d'incendie | au sol : élan puis impact + onde de choc ; en vol : **vrai piqué** vers la cible (pas de téléportation), impact, rebond vers le haut ; débris, fort recul, petit cratère (réglable, jamais en zone protégée) | des dizaines de plumes (3 modèles) en éventail qui convergent sur la zone, dégâts par vagues ; un seul objet réseau / rendu groupé |
| Forme | plus gros et plus rapide en phénix | onde plus large en phénix ; +20 % avec le Haki de l'Armement | plus large et plus de plumes en phénix, recharge plus longue |

Les animations des techniques sont **additives** : une attaque n'interrompt pas le vol.

## 6. Régénération (passif)

Toutes formes, jamais d'intangibilité (les coups touchent normalement). Après un délai, une part des dégâts reçus se
régénère progressivement ; flammes bleues sur la zone touchée (tête, torse, côté gauche / droit, jambes), plumes
lumineuses, ailes qui enveloppent le corps. Limites : plafond par coup, **réserve de flammes** qui se vide et se
recharge lentement ; coups portés avec le Haki de l'Armement : seule une petite part se régénère.

## 7. Maîtrise

Réutilise le niveau du joueur (système de progression du mod) : 0 au niveau 1, maximale au niveau `masteryMaxLevel`
(50). Elle augmente endurance, dégâts, portée, régénération et maniabilité, et réduit coûts de vol et recharges.

## 8. Régler dégâts et recharges

Tout est dans `config/minepiece-phoenix.json` (relu au lancement du serveur) : `blueBirdDamageHybrid / Full`,
`hooinGroundDamage*`, `hooinAirDamage*`, `stormWaveDamage*` (PV, 2 = 1 cœur), `blueBirdCooldown`, `hooinCooldown`,
`stormCooldown` (ticks), portées, rayons, vitesses, `hooinCrater` / `hooinCraterRadius`, endurance (`staminaBase`,
`cost*`), régénération (`regen*`), statistiques des formes, durées des transformations, bonus de maîtrise.

## 9. Animations (noms dans les .bbmodel)

`transform_hybrid`, `transform_full`, `transform_human`, `idle`, `walk`, `run`, `wing_fold`, `wing_spread`, `takeoff`,
`flight_idle`, `flight_flap`, `flight_fast`, `flight_glide`, `flight_turn_left`, `flight_turn_right`, `flight_dive`,
`flight_brake`, `landing`, `blue_bird_cast`, `hoo_in_ground`, `hoo_in_air`, `phoenix_storm_cast`,
`regeneration_start`, `regeneration_loop`, `regeneration_end` (Blue Bird : `fly`, `impact_open`).
Le jeu les mélange (`PhoenixView`) : locomotion + techniques additives + régénération, fondus entre modes de vol, puis
mouvements secondaires procéduraux (les rangées de plumes et les primaires suivent le bras de l'aile avec retard et
frémissent, la queue et les plumes de traîne ondulent et servent de gouvernail, la crête vibre). Les flammes sont
procédurales (rubans animés) et jaillissent de la pointe des plumes : elles suivent donc toute retouche des modèles.

## 10. Ouvrir et modifier dans Blockbench

1. Blockbench 4.x → *Fichier > Ouvrir* → `tools/phoenix/models/tori_tori_phoenix_hybrid.bbmodel` (format « Generic
   Model »). Les groupes sont les os (pivots aux articulations : épaule, coude, poignet, chaque primaire, cou, tête,
   queue, cuisses, tarses, doigts, griffes) ; l'onglet *Animer* contient toutes les animations ci-dessus.
2. Après retouche, enregistrer et copier le fichier dans `src/client/resources/assets/minepiece/phoenix/` (même nom).
   Le jeu le relit au chargement du monde. (Un pack de ressources peut aussi remplacer
   `assets/minepiece/phoenix/*.bbmodel`.)
3. Conventions lues par le jeu : os racines `body`, `leg_r`, `leg_l` de l'hybride rattachés au torse et aux jambes du
   joueur ; cubes `fp_ / fs_ / ft_ / fg_ / fw_` = plumes avec flamme à la pointe (`fg_` dorée) ; cubes sans face `loc_*`
   = points d'où jaillit une flamme (direction = du début à la fin du cube) ; cubes `toe / claw / pad / shin / tarsus /
   cuff / thigh` éclairés normalement, le reste brille (flammes).
4. **Ne pas relancer `MakePhoenix.java` après une retouche manuelle** : il réécrit les fichiers.

## 11. Remplacer les textures

- Modèles : `textures/entity/phoenix/phoenix_atlas.png` (256×256 ; régions documentées dans `tools/phoenix/Atlas.java`).
  Dans Blockbench, la texture intégrée au .bbmodel peut être exportée, retouchée, puis copiée à cet emplacement.
- Fruit : `textures/item/tori_phoenix_fruit_3d.png` (modèle 3D) et `textures/item/tori_tori_no_mi_phoenix.png` (icône).
- Flammes : `textures/fx/phoenix/*.png` ; icônes de HUD : `textures/gui/fruit/phoenix_*.png` (64×64, transparentes).

## 12. Limites connues

- Les expressions Molang dans les animations Blockbench ne sont pas interprétées (valeurs numériques seulement).
- Les flammes sont des rubans translucides : avec certains packs de shaders, l'ordre de rendu des transparences peut
  différer (aucune dépendance aux shaders ni à OptiFine).
- Les .bbmodel sont « Generic Model » (UV par face) : c'est le format attendu par le chargeur du jeu.
