"""Ushi Ushi no Mi, modèle Girafe (Kaku) : tout ce qui se fabrique dans Blender pour les quatre techniques.

Références officielles (One Piece Wiki, Ushi Ushi no Mi, Model: Giraffe > Techniques) :
  W Rankyaku « Sen »         Kaku frappe le sol du pied : une lame d'air cyan part droit devant, comme une balle.
  X Kyoku Bigan « Kirimanjaro »  Kirin Hōdai (le cou rentre dans le corps, à quatre pattes) puis le cou part comme un
                             boulet de canon, museau carré : onde de choc carrée, trou carré.
  C Henchikirin / Mōchikirin le cou fouette (pluie de coups de tête) puis un coup de tête droit devant.
  V Rankyaku « Amane Dachi »  en équilibre sur une main, Kaku tourne de plus en plus vite (le cou sert de contrepoids),
                             puis lâche un Rankyaku des deux jambes : un cercle tranchant part à l'horizontale tout autour
                             (il a coupé la tour de la Justice) et une énorme masse de Rankyaku file sur l'adversaire
                             (contre Zoro, épisode 300). Image de référence : Rankyaku_Amane_Dachi.png (anneau cyan très
                             fin, traînées de vent blanches qui partent vers l'extérieur, débris).

Lancer :  blender -b --factory-startup --python tools/blender/make_giraffe_attacks.py [-- --no-render]
Produit :
  src/main/java/minepiece/noah/ability/giraffe/GiraffeMoves.java   poses des quatre techniques, image par image (GÉNÉRÉ :
                                     clés posées ici sur deux squelettes, celui du joueur (humain et hybride) et celui de
                                     la girafe complète, échantillonnées à chaque tick). Lu par le serveur (base du cou,
                                     donc les coups) et par le client (rendu du corps).
  assets/minepiece/ushi/*.gmesh      maillages des effets (lame en croissant, tourbillon, traînées de vent du cercle,
                                     onde de choc carrée, cône de vitesse), en texte : repère « local » de GiraffeAnim
                                     (x à droite, y en haut, z devant), tailles unitaires mises à l'échelle par le jeu.
  textures/fx/ushi/atlas.png         UNE texture pour tous les effets translucides (ils sont triés ensemble du loin au
                                     près : en 26.3 les rendus translucides écrivent la profondeur).
  tools/blender/out/giraffe/         planches des poses (images clés, vue de trois quarts et de côté), atlas agrandi,
                                     giraffe_attacks.blend (squelettes animés et effets, à ouvrir pour régler les poses ;
                                     REFAIT à chaque lancement : reporter d'abord ses changements dans KEYS ci-dessous).

Les temps (ticks) viennent de GiraffeAnim.java (source unique du serveur, du client et de ce script).
"""
import math
import os
import re
import sys

import bpy
import numpy as np
from mathutils import Euler, Matrix, Quaternion, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out", "giraffe")
os.makedirs(OUT, exist_ok=True)
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
MESH_DIR = os.path.join(ASSETS, "ushi")
ATLAS = os.path.join(ASSETS, "textures", "fx", "ushi", "atlas.png")
GIRAFFE_TEX = os.path.join(ASSETS, "textures", "entity", "giraffe.png")
ANIM_SRC = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "giraffe", "GiraffeAnim.java")
MOVES_JAVA = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "giraffe", "GiraffeMoves.java")
os.makedirs(MESH_DIR, exist_ok=True)

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS
PI = math.pi


def read_anim():
    with open(ANIM_SRC, encoding="utf-8") as fh:
        src = fh.read()
    c = {k: int(v) for k, v in re.findall(r"public static final int (\w+) = (\d+);", src)}
    m = re.search(r"HENCHI_STRIKES = \{([\d, ]+)\}", src)
    c["HENCHI_STRIKES"] = [int(x) for x in m.group(1).split(",")]
    m = re.search(r"HENCHI_X = \{([-\d., ]+)\}", src)
    c["HENCHI_X"] = [float(x) for x in m.group(1).split(",")]
    c["BIGAN_TICKS"] = c["BIGAN_HODAI"] + c["BIGAN_FLY"] + c["BIGAN_HOLD"] + c["BIGAN_RETRACT"]
    return c


A = read_anim()
SEN, BIGAN, HENCHI, AMANE = A["ANIM_SEN"], A["ANIM_BIGAN"], A["ANIM_HENCHI"], A["ANIM_AMANE"]
TICKS = {SEN: A["SEN_TICKS"], BIGAN: A["BIGAN_TICKS"], HENCHI: A["HENCHI_TICKS"], AMANE: A["AMANE_TICKS"]}
NAMES = {SEN: "sen", BIGAN: "bigan", HENCHI: "henchi", AMANE: "amane"}
F_SEN = A["SEN_FIRE"]
H_HODAI = A["BIGAN_HODAI"]
STRIKES, HX = A["HENCHI_STRIKES"], A["HENCHI_X"]
THRUST = A["HENCHI_THRUST"]
R_FLIP, R_REL, R_END = A["AMANE_FLIP"], A["AMANE_RELEASE"], A["AMANE_SPIN_END"]


def amane_spin(t):
    """Rotation du corps (degrés), comme GiraffeAnim.amaneSpin : accélère jusqu'au lâcher puis ralentit, 3 tours exacts."""
    s0, r, e = A["AMANE_SPIN"], R_REL, R_END
    w = 3.0 * 360.0 * 3.0 / (e - s0)
    if t <= s0:
        return 0.0
    if t <= r:
        u = (t - s0) / (r - s0)
        return w * (r - s0) * u ** 3 / 3.0
    if t <= e:
        v = (t - r) / (e - r)
        return w * (r - s0) / 3.0 + w * (e - r) * (1.0 - (1.0 - v) ** 3) / 3.0
    return 1080.0


# =========================================================================== 1. poses (images clés)
# Repère du modèle Minecraft : unités de 1/16 de bloc, y vers le BAS, l'avant vers -z, la droite du personnage vers -x.
# Angles en radians, ordre de ModelPart (x puis y puis z).
#   hanches / torse  x > 0 : penché en avant ; z < 0 : bascule vers sa droite ; y > 0 : tourné vers sa droite
#   bras / jambes    x < 0 : vers l'avant (bras levé : -pi) ; z > 0 : bras ou jambe DROITE vers l'extérieur
#                    (gauche : z < 0)
# Joueur (humain et hybride) : hl = déplacement des hanches (pixels), hr = rotation du corps entier autour des hanches,
#   to = torse (autour des hanches), he = tête, ra / la = bras droit / gauche, rl / ll = jambes.
#   « plant » : la main droite est replacée exactement sur l'axe de rotation (pieds du joueur, au sol).
# Girafe : gl / gr = déplacement / rotation du corps entier (pivot au milieu du tronc), tl / to = tronc, fr fl br bl =
#   pattes (avant droite, avant gauche, arrière droite, arrière gauche), sfr... = genoux ; « plant » : les sabots avant
#   sont replacés sous l'axe de rotation.
# Chaque clé part de la pose de repos (les champs absents valent 0). lin = vrai : le passage vers la clé SUIVANTE est
# linéaire (coup sec, sans amorti) ; sinon courbe de Bézier.

H_FIELDS = ("hl", "hr", "to", "he", "ra", "la", "rl", "ll")
G_FIELDS = ("gl", "gr", "tl", "to", "fr", "fl", "br", "bl")
G_SHINS = ("sfr", "sfl", "sbr", "sbl")
Z3 = (0.0, 0.0, 0.0)


def P(**kw):
    return kw


def sgn(x):
    return 0.0 if abs(x) < 1e-6 else (1.0 if x > 0 else -1.0)


# ------------------------------------------------------------------ joueur (humain, hybride)
H_KEYS = {}

H_KEYS[SEN] = [
    (0, P(), False),
    # élan : la jambe droite monte très haut, le corps se cambre, les bras s'écartent
    (3, P(hl=(0, -1, 0.5), hr=(-0.1, 0, 0), to=(-0.08, 0.1, 0), he=(-0.15, 0, 0), ra=(0.55, 0, 0.55), la=(-0.95, 0, -0.4),
          rl=(-1.7, 0, 0.12), ll=(0.12, 0, 0)), False),
    (F_SEN - 1, P(hl=(0, -1.5, 0.8), hr=(-0.16, 0, 0), to=(-0.14, 0.14, 0), he=(-0.2, 0, 0), ra=(0.85, 0, 0.75),
                  la=(-1.25, 0, -0.5), rl=(-2.45, 0, 0.1), ll=(0.18, 0, 0)), True),
    # frappe : le pied s'abat devant, tout le corps plonge vers l'avant (la lame part)
    (F_SEN, P(hl=(0, 2.5, -1.6), hr=(0.2, 0, 0), to=(0.26, -0.12, 0), he=(0.2, 0, 0), ra=(-0.7, 0, 0.35), la=(0.75, 0, -0.35),
              rl=(-0.35, 0, 0.05), ll=(0.32, 0, -0.05)), False),
    (F_SEN + 3, P(hl=(0, 2.0, -1.3), hr=(0.16, 0, 0), to=(0.2, -0.08, 0), he=(0.15, 0, 0), ra=(-0.5, 0, 0.3), la=(0.55, 0, -0.3),
                  rl=(-0.42, 0, 0.05), ll=(0.28, 0, -0.05)), False),
    (TICKS[SEN], P(), False),
]

# Kirin Hōdai : à quatre pattes (le corps pivote de 90° autour des hanches, les membres pointent vers le sol)
AF = P(hr=(PI / 2, 0, 0), ra=(-PI / 2, 0, 0.08), la=(-PI / 2, 0, -0.08), rl=(-PI / 2, 0, 0.06), ll=(-PI / 2, 0, -0.06))
COIL = dict(AF, hr=(1.62, 0, 0), ra=(-1.3, 0, 0.14), la=(-1.3, 0, -0.14), rl=(-1.85, 0, 0.12), ll=(-1.85, 0, -0.12))
LUNGE = dict(AF, hr=(1.48, 0, 0), ra=(-2.05, 0, 0.12), la=(-2.05, 0, -0.12), rl=(-1.15, 0, 0.06), ll=(-1.15, 0, -0.06))
H_KEYS[BIGAN] = [
    (0, P(), False),
    (6, AF, False),
    # ressort comprimé : le corps se ramasse en arrière et tremble
    (9, dict(COIL, hl=(0, 1.5, 1.5)), False),
    (10, dict(COIL, hl=(0, 2.3, 1.9)), False),
    (11, dict(COIL, hl=(0, 1.5, 1.7)), False),
    (H_HODAI - 1, dict(COIL, hl=(0, 2.1, 2.1)), True),
    # détente : tout le corps se jette en avant avec le cou
    (H_HODAI + 1, dict(LUNGE, hl=(0, 0.5, -4.0)), False),
    (H_HODAI + A["BIGAN_FLY"] + A["BIGAN_HOLD"], dict(LUNGE, hl=(0, 0.6, -4.4)), False),
    (TICKS[BIGAN] - 6, AF, False),
    (TICKS[BIGAN], P(), False),
]

BRACE = P(hl=(0, 1.5, 0), to=(0.1, 0, 0), ra=(-0.25, 0, 1.0), la=(-0.25, 0, -1.0), rl=(-0.05, 0, 0.3), ll=(0.05, 0, -0.3))
H_KEYS[HENCHI] = [(0, P(), False), (5, BRACE, False)]
for i, s in enumerate(STRIKES):
    k = sgn(HX[i])
    # la tête monte (le torse se redresse), puis s'abat : le torse plonge et se tourne vers le coup
    H_KEYS[HENCHI].append((s - 2, dict(BRACE, hl=(0, 1.0, 0.3), to=(-0.06, 0.15 * k, 0), ra=(-0.6, 0, 1.15), la=(-0.6, 0, -1.15)), False))
    H_KEYS[HENCHI].append((s, dict(BRACE, hl=(0, 2.4, -0.5), to=(0.34, 0.25 * k, 0.06 * k), ra=(0.2, 0, 0.85), la=(0.2, 0, -0.85)), False))
H_KEYS[HENCHI] += [
    # Mōchikirin : armé en arrière, puis fente vers l'avant avec le coup de tête droit devant
    (THRUST - 3, P(hl=(0, 1.2, 1.6), to=(-0.28, 0, 0), ra=(0.6, 0, 0.85), la=(0.6, 0, -0.85), rl=(0.1, 0, 0.3), ll=(-0.25, 0, -0.3)), True),
    (THRUST, P(hl=(0, 2.4, -3.0), hr=(0.12, 0, 0), to=(0.42, 0, 0), ra=(0.95, 0, 0.55), la=(0.95, 0, -0.55), rl=(0.55, 0, 0.12),
               ll=(-0.6, 0, -0.12)), False),
    (THRUST + 4, P(hl=(0, 2.2, -2.8), hr=(0.1, 0, 0), to=(0.36, 0, 0), ra=(0.8, 0, 0.5), la=(0.8, 0, -0.5), rl=(0.5, 0, 0.12),
                   ll=(-0.55, 0, -0.12)), False),
    (TICKS[HENCHI], P(), False),
]

# Amane Dachi : roue sur la main droite, équilibre tête en bas, grand écart ; rotation (dans le jeu, autour de la main) ;
# les deux jambes se ferment puis frappent en s'ouvrant ; la roue continue et il retombe sur ses pieds.
HS = P(hr=(0, 0, -PI), ra=(-PI, 0, 0), la=(0, 0, -1.25), rl=(0, 0, 1.25), ll=(0, 0, -1.25), plant=True)
H_KEYS[AMANE] = [
    (0, P(), False),
    (3, P(hl=(0, 2.2, 0), to=(0.35, 0, 0), ra=(-0.9, 0, 0.35), la=(0.4, 0, -0.45), rl=(-0.45, 0, 0.05), ll=(-0.45, 0, -0.05)), False),
    (6, P(hr=(0, 0, -1.75), ra=(-PI, 0, 0), la=(0, 0, -0.9), rl=(0, 0, 0.7), ll=(0, 0, -0.7), plant=True), False),
    (R_FLIP, HS, False),
    (24, dict(HS, hr=(0.06, 0, -PI), rl=(0.15, 0, 1.32), ll=(-0.15, 0, -1.32)), False),
    (36, dict(HS, hr=(-0.05, 0, -PI), rl=(-0.12, 0, 1.35), ll=(0.12, 0, -1.35)), False),
    (R_REL - 3, dict(HS, rl=(-0.35, 0, 0.8), ll=(0.35, 0, -0.8), la=(0, 0, -1.0)), True),
    (R_REL, dict(HS, rl=(0.4, 0, 1.62), ll=(-0.4, 0, -1.62), la=(0, 0, -1.5)), False),
    (R_REL + 6, dict(HS, rl=(0.25, 0, 1.5), ll=(-0.25, 0, -1.5), la=(0, 0, -1.4)), False),
    (R_END, dict(HS, rl=(0, 0, 1.15), ll=(0, 0, -1.15)), False),
    (R_END + 6, P(hl=(-7, 8, 0), hr=(0, 0, -1.5 * PI), ra=(-PI, 0, 0), la=(0, 0, -0.8), rl=(0, 0, 0.6), ll=(0, 0, -0.6)), False),
    (TICKS[AMANE] - 3, P(hl=(0, 2.5, 0), hr=(0, 0, -2 * PI), to=(0.25, 0, 0), ra=(-0.4, 0, 0.4), la=(0.2, 0, -0.4),
                         rl=(-0.3, 0, 0.1), ll=(-0.3, 0, -0.1)), False),
    (TICKS[AMANE], P(hr=(0, 0, -2 * PI)), False),
]

# ------------------------------------------------------------------ girafe complète
G_KEYS = {}
G_KEYS[SEN] = [
    (0, P(), False),
    # la patte avant droite monte très haut (genou plié), l'avant du corps se lève
    (3, P(gl=(0, -0.6, 0), gr=(-0.08, 0, 0), fr=(-1.4, 0, 0), sfr=1.2, fl=(0.1, 0, 0), br=(0.08, 0, 0), bl=(0.08, 0, 0)), False),
    (F_SEN - 1, P(gl=(0, -1.0, 0), gr=(-0.14, 0, 0), fr=(-1.95, 0, 0.05), sfr=1.45, fl=(0.12, 0, 0), br=(0.1, 0, 0), bl=(0.1, 0, 0)), True),
    # le sabot s'abat
    (F_SEN, P(gl=(0, 1.2, -0.8), gr=(0.1, 0, 0), fr=(-0.25, 0, 0), sfr=0.0, fl=(0.18, 0, 0), br=(0.12, 0, 0), bl=(0.12, 0, 0)), False),
    (F_SEN + 3, P(gl=(0, 0.8, -0.5), gr=(0.06, 0, 0), fr=(-0.3, 0, 0), fl=(0.12, 0, 0)), False),
    (TICKS[SEN], P(), False),
]

CR = P(gl=(0, 3.0, 1.0), fr=(0.35, 0, 0.16), sfr=-0.75, fl=(0.35, 0, -0.16), sfl=-0.75,
       br=(-0.4, 0, 0.16), sbr=0.8, bl=(-0.4, 0, -0.16), sbl=0.8)
GLUNGE = P(gl=(0, 0.5, -3.0), gr=(0.1, 0, 0), fr=(-0.45, 0, 0.1), fl=(-0.45, 0, -0.1), br=(0.55, 0, 0.1), sbr=-0.2,
           bl=(0.55, 0, -0.1), sbl=-0.2)
G_KEYS[BIGAN] = [
    (0, P(), False),
    (6, CR, False),
    (9, dict(CR, gl=(0, 3.4, 1.4)), False),
    (10, dict(CR, gl=(0, 2.7, 1.1)), False),
    (H_HODAI - 1, dict(CR, gl=(0, 3.4, 1.4)), True),
    (H_HODAI + 1, GLUNGE, False),
    (H_HODAI + A["BIGAN_FLY"] + A["BIGAN_HOLD"], dict(GLUNGE, gl=(0, 0.6, -3.3)), False),
    (TICKS[BIGAN] - 5, dict(CR, gl=(0, 1.2, 0.4)), False),
    (TICKS[BIGAN], P(), False),
]

GB = P(gl=(0, 1.5, 0), fr=(-0.15, 0, 0.2), fl=(-0.15, 0, -0.2), br=(0.1, 0, 0.2), bl=(0.1, 0, -0.2), sfr=0.2, sfl=0.2,
       sbr=-0.2, sbl=-0.2)
G_KEYS[HENCHI] = [(0, P(), False), (5, GB, False)]
for i, s in enumerate(STRIKES):
    k = sgn(HX[i])
    G_KEYS[HENCHI].append((s - 2, dict(GB, gr=(-0.06, 0.06 * k, 0), gl=(0, 1.0, 0.3)), False))
    G_KEYS[HENCHI].append((s, dict(GB, gr=(0.08, 0.1 * k, -0.04 * k), gl=(0, 2.2, -0.4)), False))
G_KEYS[HENCHI] += [
    (THRUST - 3, dict(GB, gr=(-0.1, 0, 0), gl=(0, 1.2, 1.2)), True),
    (THRUST, P(gl=(0, 1.5, -2.2), gr=(0.1, 0, 0), fr=(-0.5, 0, 0.15), fl=(-0.5, 0, -0.15), br=(0.45, 0, 0.15), bl=(0.45, 0, -0.15)), False),
    (THRUST + 4, P(gl=(0, 1.3, -2.0), gr=(0.08, 0, 0), fr=(-0.45, 0, 0.15), fl=(-0.45, 0, -0.15), br=(0.4, 0, 0.15), bl=(0.4, 0, -0.15)), False),
    (TICKS[HENCHI], P(), False),
]

# Amane Dachi de la girafe : elle se dresse sur ses pattes avant (arrière-train en l'air, pattes arrière écartées), tourne
# sur les sabots avant, ramène les pattes arrière sous elle puis rue des deux pattes : la lame part.
GHS = P(gr=(0.95, 0, 0), fr=(-0.95, 0, 0.04), fl=(-0.95, 0, -0.04), br=(-0.3, 0, 0.45), bl=(-0.3, 0, -0.45), plant=True)
G_KEYS[AMANE] = [
    (0, P(), False),
    (4, P(gl=(0, 2.0, 0), gr=(-0.08, 0, 0), fr=(0.15, 0, 0), fl=(0.15, 0, 0), br=(-0.2, 0, 0), bl=(-0.2, 0, 0),
          sbr=0.4, sbl=0.4), False),
    (R_FLIP, GHS, False),
    (24, dict(GHS, gr=(0.98, 0, 0.04), br=(-0.25, 0, 0.55), bl=(-0.35, 0, -0.55)), False),
    (36, dict(GHS, gr=(0.92, 0, -0.04), br=(-0.35, 0, 0.5), bl=(-0.25, 0, -0.5)), False),
    (R_REL - 3, dict(GHS, br=(-0.95, 0, 0.18), bl=(-0.95, 0, -0.18), sbr=0.95, sbl=0.95), True),
    (R_REL, dict(GHS, gr=(1.05, 0, 0), br=(1.0, 0, 0.7), bl=(1.0, 0, -0.7), sbr=-0.2, sbl=-0.2), False),
    (R_REL + 6, dict(GHS, gr=(1.0, 0, 0), br=(0.7, 0, 0.6), bl=(0.7, 0, -0.6)), False),
    (R_END, GHS, False),
    (R_END + 8, P(gl=(0, 1.5, 0), fr=(0.1, 0, 0), fl=(0.1, 0, 0), br=(-0.15, 0, 0), bl=(-0.15, 0, 0), sbr=0.3, sbl=0.3), False),
    (TICKS[AMANE], P(), False),
]


# =========================================================================== 2. squelettes, clés, échantillonnage

def empty(name, parent, loc, coll, size=0.05):
    o = bpy.data.objects.new(name, None)
    coll.objects.link(o)
    o.parent = parent
    o.location = loc
    o.rotation_mode = "XYZ"
    o.empty_display_size = size
    return o


def mrot(r):
    return Euler(r, "XYZ").to_matrix().to_4x4()


def T(v):
    return Matrix.Translation(Vector(v))


def full(keys, fields, shins=()):
    out = []
    for t, k, lin in keys:
        q = {f: tuple(k.get(f, Z3)) for f in fields}
        for s in shins:
            q[s] = float(k.get(s, 0.0))
        q["plant"] = bool(k.get("plant", False))
        out.append((t, q, lin))
    return out


def fk_hand(q):
    """Main droite (repère du modèle) pour une pose du joueur : hanches > torse > bras droit > poing."""
    M = T(Vector((0, 12, 0)) + Vector(q["hl"])) @ mrot(q["hr"]) @ mrot(q["to"]) @ T((-5, -10, 0)) @ mrot(q["ra"])
    return M @ Vector((-1, 10, 0))


def fk_front_hooves(q):
    """Milieu des deux sabots avant de la girafe (repère du modèle)."""
    pts = []
    for name, x in (("fr", -3.0), ("fl", 3.0)):
        M = (T(Vector((0, 1, 0)) + Vector(q["gl"])) @ mrot(q["gr"]) @ T((x, 4, -7)) @ mrot(q[name])
             @ T((0, 9, 0)) @ mrot((q["s" + name], 0, 0)))
        pts.append(M @ Vector((0, 10, 0)))
    return (pts[0] + pts[1]) / 2


def planted(keys, form):
    """Clés « plant » : on déplace le corps pour que la main (le joueur) ou les sabots avant (la girafe) soient sur l'axe."""
    out = []
    for t, q, lin in keys:
        if q["plant"]:
            if form == "H":
                d = Vector((0, 24, 0)) - fk_hand(q)
                q = dict(q, hl=tuple(Vector(q["hl"]) + d))
            else:
                d = Vector((0, 24, 0)) - fk_front_hooves(q)
                q = dict(q, gl=tuple(Vector(q["gl"]) + d))
        out.append((t, q, lin))
    return out


def fcurves(action):
    if hasattr(action, "fcurves"):
        try:
            return list(action.fcurves)
        except Exception:
            pass
    out = []
    for layer in getattr(action, "layers", []):
        for strip in layer.strips:
            for bag in getattr(strip, "channelbags", []):
                out.extend(bag.fcurves)
    return out


def set_interp(objs, lin_frames):
    for ob in objs:
        ad = ob.animation_data
        if ad is None or ad.action is None:
            continue
        for fc in fcurves(ad.action):
            for kp in fc.keyframe_points:
                f = int(round(kp.co.x))
                kp.interpolation = "LINEAR" if f in lin_frames else "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
            fc.update()


H_PARTS = ("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")


def build_hybrid(coll, tag):
    spin = empty(f"{tag}_spin", None, (0, 0, 0), coll, 0.3)
    root = empty(f"{tag}_root", spin, (0, 0, 0), coll)
    root.matrix_basis = me.MODEL_TO_BL
    hips = empty(f"{tag}_hips", root, (0, 12, 0), coll)
    torso = empty(f"{tag}_torso", hips, (0, 0, 0), coll)
    J = {
        "head": empty(f"{tag}_head", torso, (0, -12, 0), coll),
        "body": empty(f"{tag}_body", torso, (0, -12, 0), coll),
        "right_arm": empty(f"{tag}_right_arm", torso, (-5, -10, 0), coll),
        "left_arm": empty(f"{tag}_left_arm", torso, (5, -10, 0), coll),
        "right_leg": empty(f"{tag}_right_leg", hips, (-1.9, 0, 0), coll),
        "left_leg": empty(f"{tag}_left_leg", hips, (1.9, 0, 0), coll),
    }
    sock = empty(f"{tag}_socket", torso, (0, -12, 0), coll)
    tip = empty(f"{tag}_socket_tip", torso, (0, -13, 0), coll)
    return dict(spin=spin, root=root, hips=hips, torso=torso, J=J, sock=sock, tip=tip)


def key_hybrid(rig, keys):
    lin = set()
    for t, q, l in keys:
        rig["hips"].location = Vector((0, 12, 0)) + Vector(q["hl"])
        rig["hips"].rotation_euler = q["hr"]
        rig["torso"].rotation_euler = q["to"]
        rig["J"]["head"].rotation_euler = q["he"]
        for name, f in (("right_arm", "ra"), ("left_arm", "la"), ("right_leg", "rl"), ("left_leg", "ll")):
            rig["J"][name].rotation_euler = q[f]
        rig["hips"].keyframe_insert("location", frame=t)
        for ob in [rig["hips"], rig["torso"]] + list(rig["J"].values()):
            if ob is not rig["J"]["body"]:
                ob.keyframe_insert("rotation_euler", frame=t)
        if l:
            lin.add(t)
    set_interp([rig["hips"], rig["torso"]] + list(rig["J"].values()), lin)


G_LEGS = (("fr", -3.0, -7.0), ("fl", 3.0, -7.0), ("br", -3.0, 7.0), ("bl", 3.0, 7.0))


def build_giraffe(coll, tag):
    spin = empty(f"{tag}_spin", None, (0, 0, 0), coll, 0.3)
    root = empty(f"{tag}_root", spin, (0, 0, 0), coll)
    root.matrix_basis = me.MODEL_TO_BL
    gb = empty(f"{tag}_body", root, (0, 1, 0), coll)
    torso = empty(f"{tag}_torso", gb, (0, 0, 0), coll)
    legs, shins = {}, {}
    for name, x, z in G_LEGS:
        legs[name] = empty(f"{tag}_{name}", gb, (x, 4, z), coll)
        shins[name] = empty(f"{tag}_{name}_shin", legs[name], (0, 9, 0), coll)
    sock = empty(f"{tag}_socket", torso, (0, -3, -9), coll)
    tip = empty(f"{tag}_socket_tip", torso, (0, -3 - 0.88, -9 - 0.47), coll)
    return dict(spin=spin, root=root, gb=gb, torso=torso, legs=legs, shins=shins, sock=sock, tip=tip)


def key_giraffe(rig, keys):
    lin = set()
    for t, q, l in keys:
        rig["gb"].location = Vector((0, 1, 0)) + Vector(q["gl"])
        rig["gb"].rotation_euler = q["gr"]
        rig["torso"].location = q["tl"]
        rig["torso"].rotation_euler = q["to"]
        for name, _, _ in G_LEGS:
            rig["legs"][name].rotation_euler = q[name]
            rig["shins"][name].rotation_euler = (q["s" + name], 0, 0)
        for ob in [rig["gb"], rig["torso"]]:
            ob.keyframe_insert("location", frame=t)
            ob.keyframe_insert("rotation_euler", frame=t)
        for name, _, _ in G_LEGS:
            rig["legs"][name].keyframe_insert("rotation_euler", frame=t)
            rig["shins"][name].keyframe_insert("rotation_euler", frame=t)
        if l:
            lin.add(t)
    set_interp([rig["gb"], rig["torso"]] + list(rig["legs"].values()) + list(rig["shins"].values()), lin)


# repère de Blender (comme mcentity : avant vers -y, droite du personnage vers -x, haut z) ->
#   repère de rendu du joueur (après sa rotation de lacet, avant la mise à l'échelle du modèle) : x à droite, y en haut,
#   z vers l'ARRIÈRE ; et repère « local » de GiraffeAnim : x à droite, y en haut, z DEVANT. Le modèle du joueur est
#   dessiné à 15/16 (K).
C3 = Matrix(((-1, 0, 0), (0, 0, 1), (0, 1, 0)))
K = 0.9375


def to_render(B):
    R = C3 @ B.to_3x3() @ C3.transposed()
    t = (C3 @ B.translation) * K
    return t, R.to_quaternion()


def to_ga(p):
    return Vector((-p.x, p.z, -p.y)) * K


def dir_ga(d):
    return Vector((-d.x, d.z, -d.y)).normalized()


def sample_hybrid(rig, n):
    sc = bpy.context.scene
    R0 = me.MODEL_TO_BL.copy()   # (matrix_world du parent n'est pas encore à jour ici)
    inv_root = R0.inverted()
    rest_inv = (R0 @ T((0, 12, 0))).inverted()
    rows, prev, qprev = [], {}, None
    for t in range(n):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        B = rig["hips"].matrix_world @ rest_inv
        tr, q = to_render(B)
        if qprev is not None and qprev.dot(q) < 0:
            q.negate()
        qprev = q
        row = [tr.x, tr.y, tr.z, q.x, q.y, q.z, q.w]
        Binv = B.inverted()
        for name in H_PARTS:
            M = inv_root @ Binv @ rig["J"][name].matrix_world
            e = M.to_3x3().to_euler("XYZ", prev[name]) if name in prev else M.to_3x3().to_euler("XYZ")
            prev[name] = e
            row += [M.translation.x, M.translation.y, M.translation.z, e.x, e.y, e.z]
        s = rig["sock"].matrix_world.translation
        d = rig["tip"].matrix_world.translation - s
        p, dd = to_ga(s), dir_ga(d)
        row += [p.x, p.y, p.z, dd.x, dd.y, dd.z]
        rows.append(row)
    return rows


def sample_giraffe(rig, n):
    sc = bpy.context.scene
    R0 = me.MODEL_TO_BL.copy()   # (matrix_world du parent n'est pas encore à jour ici)
    inv_root = R0.inverted()
    rest_inv = (R0 @ T((0, 1, 0))).inverted()
    rows, prev, qprev = [], {}, None
    for t in range(n):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        B = rig["gb"].matrix_world @ rest_inv
        tr, q = to_render(B)
        if qprev is not None and qprev.dot(q) < 0:
            q.negate()
        qprev = q
        row = [tr.x, tr.y, tr.z, q.x, q.y, q.z, q.w]
        Binv = B.inverted()
        M = inv_root @ Binv @ rig["torso"].matrix_world
        e = M.to_3x3().to_euler("XYZ", prev.get("torso", Euler()))
        prev["torso"] = e
        row += [M.translation.x, M.translation.y, M.translation.z, e.x, e.y, e.z]
        for name, _, _ in G_LEGS:
            M = inv_root @ Binv @ rig["legs"][name].matrix_world
            e = M.to_3x3().to_euler("XYZ", prev.get(name, Euler()))
            prev[name] = e
            row += [e.x, e.y, e.z]
        for name, _, _ in G_LEGS:
            rel = rig["legs"][name].matrix_world.inverted() @ rig["shins"][name].matrix_world
            row += [rel.to_3x3().to_euler("XYZ").x]
        s = rig["sock"].matrix_world.translation
        d = rig["tip"].matrix_world.translation - s
        p, dd = to_ga(s), dir_ga(d)
        row += [p.x, p.y, p.z, dd.x, dd.y, dd.z]
        rows.append(row)
    return rows


def model_to_rl(p):
    """Point du modèle (pixels) -> repère de rendu (comme LivingEntityRenderer : 15/16, translate(0, -1.501, 0))."""
    return Vector((-p.x / 16, 1.501 - p.y / 16, p.z / 16)) * K


def check_tables(anim, hrig, hrows, grig, grows):
    """Recalcule, comme le jeu, la main droite (joueur) et un sabot arrière (girafe) depuis les tables, et compare au
    squelette Blender : l'écart doit rester sous le millimètre de bloc."""
    sc = bpy.context.scene
    worst = 0.0
    for t in range(0, len(hrows), 3):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        r = hrows[t]
        o = 7 + 6 * 2   # bras droit
        arm = Vector(r[o:o + 3]) + Euler(r[o + 3:o + 6], "XYZ").to_matrix() @ Vector((-1, 10, 0))
        q = Quaternion((r[6], r[3], r[4], r[5]))
        got = q @ model_to_rl(arm) + Vector(r[0:3])
        want = (C3 @ (hrig["J"]["right_arm"].matrix_world @ Vector((-1, 10, 0)))) * K
        worst = max(worst, (got - want).length)
        r = grows[t]
        o = 13 + 3 * 2   # patte arrière droite
        leg = Vector((-3, 5, 7)) + Euler(r[o:o + 3], "XYZ").to_matrix() @ (Vector((0, 9, 0)) + Euler((r[25 + 2], 0, 0), "XYZ").to_matrix() @ Vector((0, 10, 0)))
        q = Quaternion((r[6], r[3], r[4], r[5]))
        got = q @ model_to_rl(leg) + Vector(r[0:3])
        want = (C3 @ (grig["shins"]["br"].matrix_world @ Vector((0, 10, 0)))) * K
        worst = max(worst, (got - want).length)
    print(f"[girafe] contrôle {NAMES[anim]} : écart max {worst:.5f} bloc")
    if anim == AMANE:
        hip = (C3 @ hrig["hips"].matrix_world.translation) * K
        sc.frame_set(R_REL)
        bpy.context.view_layer.update()
        hip = (C3 @ hrig["hips"].matrix_world.translation) * K
        back = (C3 @ grig["legs"]["br"].matrix_world.translation) * K
        print(f"[girafe] V au lâcher : hanches du joueur à {hip.y:.2f} bloc, hanches de la girafe à {back.y:.2f} bloc")
    if worst > 0.01:
        raise SystemExit("tables fausses")


H_STRIDE = 7 + 36 + 6
G_STRIDE = 7 + 6 + 12 + 4 + 6


def encode(rows):
    def f(v):
        s = f"{v:.4f}".rstrip("0").rstrip(".")
        return "0" if s in ("-0", "") else s
    return " ".join(f(v) for r in rows for v in r)


def write_moves(hyb, gir):
    def block(tables):
        parts = ["null"]
        for anim in (SEN, BIGAN, HENCHI, AMANE):
            parts.append('"' + encode(tables[anim]) + '"')
        return ",\n\t\t\t".join(parts)

    src = f"""package minepiece.noah.ability.giraffe;

/**
 * Ushi Ushi no Mi : poses des quatre techniques, image par image (W Rankyaku « Sen », X Kirimanjaro, C Henchikirin,
 * V Amane Dachi). FICHIER GÉNÉRÉ par tools/blender/make_giraffe_attacks.py (ne pas modifier à la main : changer les clés
 * dans le script et le relancer). Les clés sont posées dans Blender sur deux squelettes (le joueur, humain et hybride ; la
 * girafe complète) puis échantillonnées à chaque tick ; les instants viennent de GiraffeAnim.
 *
 * <p>Une ligne par tick (0 à la durée de la technique comprise). Joueur, {H_STRIDE} valeurs :
 * <ul>
 *   <li>0-6 : corps entier, à appliquer après la rotation de lacet du rendu (repère : x à droite, y en haut, z vers
 *       l'arrière, en blocs avant la taille du joueur) : translation x y z, puis quaternion x y z w ;</li>
 *   <li>7-42 : parties du modèle vanilla (head, body, right_arm, left_arm, right_leg, left_leg), chacune x y z (pixels du
 *       modèle) et xRot yRot zRot (radians) ;</li>
 *   <li>43-48 : base du cou (haut du torse) dans le repère local de GiraffeAnim (x à droite, y en haut, z devant, blocs pour
 *       une taille 1) puis sa direction (unitaire).</li>
 * </ul>
 * Girafe, {G_STRIDE} valeurs : 0-6 corps entier (pivot au milieu du tronc) ; 7-12 tronc x y z xRot yRot zRot ; 13-24
 * pattes (avant droite, avant gauche, arrière droite, arrière gauche) xRot yRot zRot ; 25-28 genoux xRot ; 29-34 base du
 * cou et direction.
 */
public final class GiraffeMoves {{
	public static final int H_STRIDE = {H_STRIDE};
	public static final int G_STRIDE = {G_STRIDE};
	public static final int ROOT = 0;
	public static final int H_PARTS = 7;
	public static final int H_SOCKET = 43;
	public static final int G_TORSO = 7;
	public static final int G_LEGS = 13;
	public static final int G_SHINS = 25;
	public static final int G_SOCKET = 29;

	private static final String[] HYBRID = {{
			{block(hyb)}
	}};
	private static final String[] GIRAFFE = {{
			{block(gir)}
	}};
	private static final float[][][] H = parse(HYBRID, H_STRIDE);
	private static final float[][][] G = parse(GIRAFFE, G_STRIDE);

	private GiraffeMoves() {{}}

	/** Table du joueur (humain et hybride) pour une technique (GiraffeAnim.ANIM_*), ou null. */
	public static float[][] hybrid(int anim) {{
		return anim > 0 && anim < H.length ? H[anim] : null;
	}}

	/** Table de la girafe complète pour une technique, ou null. */
	public static float[][] giraffe(int anim) {{
		return anim > 0 && anim < G.length ? G[anim] : null;
	}}

	private static float[][][] parse(String[] src, int stride) {{
		float[][][] out = new float[src.length][][];
		for (int a = 0; a < src.length; a++) {{
			if (src[a] == null) {{
				continue;
			}}
			String[] tok = src[a].split(" ");
			int n = tok.length / stride;
			out[a] = new float[n][stride];
			for (int i = 0; i < n * stride; i++) {{
				out[a][i / stride][i % stride] = Float.parseFloat(tok[i]);
			}}
		}}
		return out;
	}}
}}
"""
    with open(MOVES_JAVA, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(src)


# =========================================================================== 3. maillages des effets
# Repère « local » de GiraffeAnim : x à droite, y en haut, z devant. Sommet : x y z u v genre alpha.
# Genres (le jeu choisit la zone de l'atlas et la couleur) : 0 lame (nappe), 1 lame (bande verticale), 2 lueur de la lame,
# 3 vent, 4 onde de choc carrée, 5 trait de vitesse.

def strip_mesh(V, Q, pts, sides, widths, kind, alphas, u0=0.0, u1=1.0):
    """Bande le long de pts (liste de Vector), étalée selon sides (unitaires) de +/- widths."""
    n = len(pts)
    base = len(V)
    for i in range(n):
        u = u0 + (u1 - u0) * i / (n - 1)
        a = alphas[i]
        p0 = pts[i] - sides[i] * widths[i]
        p1 = pts[i] + sides[i] * widths[i]
        V.append((p0.x, p0.y, p0.z, u, 0.0, kind, a))
        V.append((p1.x, p1.y, p1.z, u, 1.0, kind, a))
    for i in range(n - 1):
        a, b = base + 2 * i, base + 2 * (i + 1)
        Q.append((a, b, b + 1, a + 1))


def mesh_crescent():
    """Lame de Rankyaku en croissant, à plat, qui file vers +z : demi-envergure 1, bord avant en z = 0."""
    V, Q = [], []
    tm = math.radians(62.0)
    Ro = 1.0 / math.sin(tm)
    n = 40
    th = [-tm + 2 * tm * i / n for i in range(n + 1)]

    def arc(r, t, y=0.0):
        return Vector((r * math.sin(t), y, r * math.cos(t) - Ro))

    w = [0.42 * max(0.0, 1.0 - (t / tm) ** 2) ** 0.7 + 0.004 for t in th]
    hgt = [0.2 * max(0.0, 1.0 - (t / tm) ** 2) ** 0.6 + 0.004 for t in th]
    fade = [max(0.0, 1.0 - abs(t / tm) ** 6) for t in th]
    # nappe horizontale : v = 0 au bord intérieur, 1 au bord avant
    base = len(V)
    for i, t in enumerate(th):
        pi_, po = arc(Ro - w[i], t), arc(Ro, t)
        V.append((pi_.x, pi_.y, pi_.z, i / n, 0.0, 0, fade[i]))
        V.append((po.x, po.y, po.z, i / n, 1.0, 0, fade[i]))
    for i in range(n):
        a, b = base + 2 * i, base + 2 * (i + 1)
        Q.append((a, b, b + 1, a + 1))
    # bande verticale le long du tranchant
    pts = [arc(Ro - w[i] * 0.25, t) for i, t in enumerate(th)]
    strip_mesh(V, Q, pts, [Vector((0, 1, 0))] * len(pts), hgt, 1, fade)
    # lueur large, à plat
    base = len(V)
    for i, t in enumerate(th):
        pi_, po = arc(Ro - w[i] - 0.3, t), arc(Ro + 0.22, t)
        V.append((pi_.x, pi_.y, pi_.z, i / n, 0.0, 2, fade[i] * 0.8))
        V.append((po.x, po.y, po.z, i / n, 1.0, 2, fade[i] * 0.8))
    for i in range(n):
        a, b = base + 2 * i, base + 2 * (i + 1)
        Q.append((a, b, b + 1, a + 1))
    return V, Q


def mesh_whirl():
    """Tourbillon de vent autour du corps qui tourne : rubans en hélice, rayon ~1, hauteur 0..1, sens horaire vu du dessus."""
    V, Q = [], []
    rng = np.random.default_rng(11)
    for j in range(8):
        phi0 = j * 2 * PI / 8 + rng.uniform(-0.3, 0.3)
        turns = rng.uniform(0.45, 0.7)
        y0 = 0.06 + 0.9 * j / 7 + rng.uniform(-0.04, 0.04)
        r0 = rng.uniform(0.82, 1.1)
        n = 28
        pts, sides, wid, al = [], [], [], []
        for i in range(n + 1):
            s = i / n
            ph = phi0 - s * turns * 2 * PI     # sens horaire (vu du dessus, x à droite et z devant)
            r = r0 * (1.0 + 0.12 * math.sin(PI * s))
            radial = Vector((math.sin(ph), 0, math.cos(ph)))
            pts.append(radial * r + Vector((0, y0 + 0.12 * s, 0)))
            sides.append((Vector((0, 1, 0)) * 0.85 + radial * 0.5).normalized())
            wid.append(0.035 + 0.07 * math.sin(PI * s))
            al.append(math.sin(PI * s) ** 0.7)
        strip_mesh(V, Q, pts, sides, wid, 3, al)
    return V, Q


def mesh_wind_arcs():
    """Traînées de vent blanches qui partent du cercle vers l'extérieur et le haut (cercle de rayon 1 en y = 0)."""
    V, Q = [], []
    rng = np.random.default_rng(5)
    for j in range(22):
        phi = j * 2 * PI / 22 + rng.uniform(-0.12, 0.12)
        h = rng.uniform(0.18, 0.62) * (1 if j % 3 else -0.5)
        reach = rng.uniform(0.25, 0.55)
        twist = rng.uniform(-0.18, 0.18)
        n = 16
        pts, sides, wid, al = [], [], [], []
        for i in range(n + 1):
            s = i / n
            ph = phi + twist * s
            r = 0.94 + reach * s
            pts.append(Vector((math.sin(ph) * r, h * math.sin(0.5 * PI * s), math.cos(ph) * r)))
            sides.append(Vector((math.cos(ph), 0, -math.sin(ph))))
            wid.append(0.012 + 0.03 * (1 - s) * math.sin(PI * min(1.0, s * 3)))
            al.append((1 - s ** 2) * min(1.0, s * 6))
        strip_mesh(V, Q, pts, sides, wid, 3, al)
    return V, Q


def mesh_square():
    """Onde de choc carrée (museau de Kaku) : cadre biseauté face à +z, demi-côté extérieur 1, intérieur 0.72."""
    V, Q = [], []
    o, i_, d = 1.0, 0.72, 0.16
    corners = [(-1, -1), (1, -1), (1, 1), (-1, 1)]
    for k in range(4):
        a, b = corners[k], corners[(k + 1) % 4]
        base = len(V)
        for (cx, cy), u in ((a, k / 4), (b, (k + 1) / 4)):
            V.append((cx * i_, cy * i_, 0.0, u, 0.0, 4, 1.0))
            V.append((cx * o, cy * o, 0.0, u, 1.0, 4, 1.0))
        Q.append((base, base + 2, base + 3, base + 1))
        # biseau extérieur (vers l'arrière, plus large)
        base = len(V)
        for (cx, cy), u in ((a, k / 4), (b, (k + 1) / 4)):
            V.append((cx * o, cy * o, 0.0, u, 1.0, 4, 1.0))
            V.append((cx * (o + 0.1), cy * (o + 0.1), -d, u, 0.55, 4, 0.6))
        Q.append((base, base + 2, base + 3, base + 1))
    return V, Q


def mesh_speed_cone():
    """Cône de traits de vitesse le long de -z (derrière ce qui file vers +z), rayon 0.3 -> 1."""
    V, Q = [], []
    rng = np.random.default_rng(3)
    for j in range(20):
        ph = j * 2 * PI / 20 + rng.uniform(-0.1, 0.1)
        r0, r1 = rng.uniform(0.25, 0.45), rng.uniform(0.8, 1.1)
        z1 = -rng.uniform(0.7, 1.0)
        n = 6
        pts, sides, wid, al = [], [], [], []
        for i in range(n + 1):
            s = i / n
            r = r0 + (r1 - r0) * s
            pts.append(Vector((math.sin(ph) * r, math.cos(ph) * r, z1 * s)))
            sides.append(Vector((math.cos(ph), -math.sin(ph), 0)))
            wid.append(0.03 * (1 - s) + 0.004)
            al.append(1 - s)
        strip_mesh(V, Q, pts, sides, wid, 5, al)
    return V, Q


MESHES = {
    "crescent": mesh_crescent,
    "whirl": mesh_whirl,
    "wind_arcs": mesh_wind_arcs,
    "square": mesh_square,
    "speed_cone": mesh_speed_cone,
}


def write_gmesh(name, V, Q):
    with open(os.path.join(MESH_DIR, name + ".gmesh"), "w", encoding="utf-8", newline="\n") as fh:
        fh.write(f"gmesh 1 {name}\n")
        fh.write(f"v {len(V)}\n")
        for x, y, z, u, v, k, a in V:
            fh.write(f"{x:.4f} {y:.4f} {z:.4f} {u:.4f} {v:.4f} {k} {a:.3f}\n")
        fh.write(f"q {len(Q)}\n")
        for q in Q:
            fh.write(f"{q[0]} {q[1]} {q[2]} {q[3]}\n")


def mesh_object(name, V, Q, coll, mat=None, loc=(0, 0, 0)):
    """Objet Blender (repère local de GiraffeAnim -> Blender : avant vers -y, droite vers -x)."""
    m = bpy.data.meshes.new(name)
    m.from_pydata([(-x, -z, y) for x, y, z, *_ in V], [], [tuple(q) for q in Q])
    uvl = m.uv_layers.new(name="UV")
    for poly in m.polygons:
        for li in poly.loop_indices:
            vv = V[m.loops[li].vertex_index]
            uvl.data[li].uv = (vv[3], vv[4])
    m.update()
    ob = bpy.data.objects.new(name, m)
    coll.objects.link(ob)
    ob.location = loc
    if mat:
        ob.data.materials.append(mat)
    return ob


# =========================================================================== 4. atlas des effets (512 x 512)
# Zones (pixels : x0, y0, x1, y1 ; y vers le bas). Recopiées dans GiraffeFx (REG_*).
REG = {
    "blade": (0, 0, 256, 64), "band": (256, 0, 512, 64),
    "glow": (0, 64, 256, 128), "wind": (256, 64, 512, 128),
    "ring": (0, 128, 512, 160),
    "shock": (0, 160, 256, 192), "cut": (256, 160, 512, 192),
    "streak": (0, 192, 256, 208), "spark": (256, 192, 320, 256), "disc": (320, 192, 384, 256),
    "dust0": (0, 256, 128, 384), "dust1": (128, 256, 256, 384), "dust2": (256, 256, 384, 384),
    "shockring": (384, 256, 512, 384), "dust3": (0, 384, 128, 512), "crack": (128, 384, 256, 512),
    "squarecrack": (256, 384, 384, 512),
}

CYAN = np.array([0.42, 0.9, 1.0])
DEEP = np.array([0.1, 0.62, 0.95])
WHITE = np.array([1.0, 1.0, 1.0])


def vnoise(w, h, fx, fy, seed, octaves=3, wrap_u=False):
    """Bruit de valeur fractal (numpy), w x h, fréquences fx, fy (cellules) ; wrap_u : raccord en u."""
    rng = np.random.default_rng(seed)
    out = np.zeros((h, w))
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        cx, cy = int(fx * 2 ** o), int(fy * 2 ** o)
        grid = rng.random((cy + 2, cx + 2))
        if wrap_u:
            grid[:, cx] = grid[:, 0]
            grid[:, cx + 1] = grid[:, 1]
        xs = np.linspace(0, cx, w, endpoint=not wrap_u) if not wrap_u else np.arange(w) * cx / w
        ys = np.linspace(0, cy, h)
        x0 = np.floor(xs).astype(int)
        y0 = np.floor(ys).astype(int)
        tx = xs - x0
        ty = ys - y0
        tx = tx * tx * (3 - 2 * tx)
        ty = ty * ty * (3 - 2 * ty)
        a = grid[np.ix_(y0, x0)]
        b = grid[np.ix_(y0, x0 + 1)]
        c = grid[np.ix_(y0 + 1, x0)]
        d = grid[np.ix_(y0 + 1, x0 + 1)]
        top = a + (b - a) * tx[None, :]
        bot = c + (d - c) * tx[None, :]
        out += amp * (top + (bot - top) * ty[:, None])
        tot += amp
        amp *= 0.5
    return out / tot


def sm(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0, 1)
    return t * t * (3 - 2 * t)


def rgba(col, a):
    h, w = a.shape
    out = np.zeros((h, w, 4), np.float32)
    out[..., :3] = col if col.ndim == 3 else col[None, None, :]
    out[..., 3] = np.clip(a, 0, 1)
    return out


def paint_blade(w, h, front_edge):
    """Lame : v en travers (0 en haut de la zone). front_edge : pic de lumière près de v = 0.82 (nappe), sinon au centre."""
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    if front_edge:
        core = np.exp(-((v - 0.8) / 0.07) ** 2)
        body = sm(0.0, 0.75, v) * (1 - sm(0.9, 1.0, v))
    else:
        core = np.exp(-((v - 0.5) / 0.09) ** 2)
        body = 1 - sm(0.0, 0.5, np.abs(v - 0.5))
    n = vnoise(w, h, 18, 2, 7)
    streak = 0.7 + 0.3 * sm(0.35, 0.75, n)
    tips = np.sin(np.pi * u) ** 0.35
    # trois tons en aplat (style anime) : cœur blanc, cyan, cyan profond au bord
    tone = np.where(core > 0.55, 2, np.where(body > 0.45, 1, 0))
    col = np.where(tone[..., None] == 2, WHITE, np.where(tone[..., None] == 1, CYAN, DEEP))
    a = np.clip(np.maximum(core, body * 0.85) * streak * tips, 0, 1)
    return rgba(col, a)


def paint_glow(w, h):
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    a = np.exp(-((v - 0.5) / 0.26) ** 2) * np.sin(np.pi * u) ** 0.5 * 0.55
    return rgba(CYAN, np.broadcast_to(a, (h, w)).copy())


def paint_wind(w, h):
    """Traînée de vent blanche à liseré bleu-gris (aplats), effilée, avec des trous."""
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    d = np.abs(v - 0.5) * 2
    n = vnoise(w, h, 10, 1, 21)
    width = 0.55 + 0.35 * (n - 0.5)
    inner = d < width * 0.62
    rim = (d < width) & ~inner
    col = np.where(inner[..., None], np.array([0.98, 0.99, 1.0]), np.array([0.66, 0.78, 0.92]))
    taper = sm(0.0, 0.12, u) * (1 - sm(0.55, 1.0, u))
    holes = sm(0.25, 0.4, vnoise(w, h, 14, 1, 33))
    a = (inner | rim).astype(float) * taper * (0.4 + 0.6 * holes)
    return rgba(col, a)


def paint_ring(w, h):
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    core = np.exp(-((v - 0.5) / 0.08) ** 2)
    glow = np.exp(-((v - 0.5) / 0.3) ** 2)
    n = vnoise(w, h, 24, 2, 9, wrap_u=True)
    col = np.where(core[..., None] > 0.5, WHITE, CYAN)
    a = np.clip(core + glow * (0.35 + 0.4 * n), 0, 1)
    return rgba(np.broadcast_to(col, (h, w, 3)).copy(), np.broadcast_to(a, (h, w)).copy())


def paint_shock(w, h):
    """Bord de l'onde de choc carrée : v = 0 intérieur (doux), 1 extérieur (crème vif, liseré orangé)."""
    v = np.linspace(0, 1, h)[:, None]
    u = np.linspace(0, 1, w)[None, :]
    core = (v > 0.45) & (v < 0.86)
    edge = v >= 0.86
    col = np.where(edge[..., None], np.array([1.0, 0.72, 0.36]), np.array([1.0, 0.97, 0.88]))
    a = np.where(core | edge, 1.0, sm(0.0, 0.45, v) * 0.5) * np.ones_like(u)
    return rgba(np.broadcast_to(col, (h, w, 3)).copy(), a)


def paint_cut(w, h):
    """Entaille au sol : trait sombre irrégulier, bords de terre plus claire, bouts effilés."""
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    n = vnoise(w, h, 16, 1, 44)
    half = (0.12 + 0.14 * n) * np.sin(np.pi * u) ** 0.4
    d = np.abs(v - 0.5 - 0.06 * (n - 0.5))
    dark = d < half
    rim = (d < half * 1.9) & ~dark
    col = np.where(dark[..., None], np.array([0.1, 0.08, 0.07]), np.array([0.52, 0.42, 0.3]))
    a = np.where(dark, 0.92, np.where(rim, 0.55, 0.0))
    return rgba(col, a)


def paint_streak(w, h):
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    a = np.exp(-((v - 0.5) / 0.22) ** 2) * sm(0.0, 0.2, u) * (1 - sm(0.5, 1.0, u))
    return rgba(WHITE, a)


def paint_spark(n):
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(x, y)
    star = np.maximum(np.exp(-(np.abs(x) / 0.06) - (np.abs(y) / 0.7)), np.exp(-(np.abs(y) / 0.06) - (np.abs(x) / 0.7)))
    a = np.clip(star + np.exp(-(r / 0.18) ** 2), 0, 1)
    col = np.where((a > 0.6)[..., None], WHITE, CYAN)
    return rgba(col, a)


def paint_disc(n):
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(x, y)
    return rgba(WHITE, np.exp(-(r / 0.5) ** 2) * (r < 1))


def paint_dust(n, frame):
    """Bouffée de poussière en aplats (clair dessus, ombre dessous), de plus en plus dispersée (frame 0..3)."""
    rng = np.random.default_rng(100 + frame)
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    field = np.zeros((n, n))
    spread = 0.25 + 0.12 * frame
    for _ in range(7):
        cx, cy = rng.normal(0, spread, 2)
        rr = rng.uniform(0.28, 0.42) * (1 - 0.13 * frame)
        field = np.maximum(field, 1 - np.hypot(x - cx, y - cy) / rr)
    erosion = vnoise(n, n, 6, 6, 200 + frame)
    inside = (field > 0) & (erosion > 0.18 * frame)
    shade = (field > 0) & (y + 0.25 * x > 0.05)
    col = np.where(shade[..., None], np.array([0.76, 0.69, 0.58]), np.array([0.97, 0.94, 0.87]))
    edge = inside & (field < 0.12)
    col = np.where(edge[..., None], np.array([0.55, 0.48, 0.4]), col)
    return rgba(col, inside.astype(float))


def paint_shockring(n):
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(x, y)
    a = np.exp(-((r - 0.82) / 0.07) ** 2) + 0.35 * np.exp(-((r - 0.75) / 0.16) ** 2)
    return rgba(np.array([1.0, 0.98, 0.92]), np.clip(a * (r < 1), 0, 1))


def paint_crack(n, square):
    """Fissures au sol (étoile de traits sombres) ou cratère carré (cadre de fissures)."""
    rng = np.random.default_rng(77 if square else 78)
    img = np.zeros((n, n))
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    if square:
        d = np.maximum(np.abs(x), np.abs(y))
        img = np.maximum(img, np.exp(-((d - 0.42) / 0.035) ** 2))
    for k in range(9):
        ang = k * 2 * PI / 9 + rng.uniform(-0.3, 0.3)
        px, py = 0.0, 0.0
        if square:
            px, py = 0.42 * np.sign(math.cos(ang)) * min(1, abs(math.cos(ang)) * 1.5), 0.42 * np.sign(math.sin(ang)) * min(1, abs(math.sin(ang)) * 1.5)
        L = rng.uniform(0.5, 0.9)
        for s in range(12):
            nx = px + math.cos(ang) * L / 12 + rng.uniform(-0.04, 0.04)
            ny = py + math.sin(ang) * L / 12 + rng.uniform(-0.04, 0.04)
            # segment (px,py)-(nx,ny)
            dx, dy = nx - px, ny - py
            tt = np.clip(((x - px) * dx + (y - py) * dy) / (dx * dx + dy * dy + 1e-9), 0, 1)
            dist = np.hypot(x - px - tt * dx, y - py - tt * dy)
            wdt = 0.03 * (1 - s / 12) + 0.006
            img = np.maximum(img, np.clip(1 - dist / wdt, 0, 1))
            px, py = nx, ny
    a = np.clip(img * 1.4, 0, 1) * (np.hypot(x, y) < 1)
    return rgba(np.array([0.12, 0.09, 0.07]), a)


def build_atlas():
    S = 512
    atlas = np.zeros((S, S, 4), np.float32)

    def put(name, arr):
        x0, y0, x1, y1 = REG[name]
        assert arr.shape[:2] == (y1 - y0, x1 - x0), name
        atlas[y0:y1, x0:x1] = arr

    put("blade", paint_blade(256, 64, True))
    put("band", paint_blade(256, 64, False))
    put("glow", paint_glow(256, 64))
    put("wind", paint_wind(256, 64))
    put("ring", paint_ring(512, 32))
    put("shock", paint_shock(256, 32))
    put("cut", paint_cut(256, 32))
    put("streak", paint_streak(256, 16))
    put("spark", paint_spark(64))
    put("disc", paint_disc(64))
    for k in range(4):
        put(f"dust{k}", paint_dust(128, k))
    put("shockring", paint_shockring(128))
    put("crack", paint_crack(128, False))
    put("squarecrack", paint_crack(128, True))
    # marge transparente d'un pixel autour de chaque zone (pas de fuite par le filtrage)
    for x0, y0, x1, y1 in REG.values():
        atlas[y0, x0:x1, 3] = 0
        atlas[y1 - 1, x0:x1, 3] = 0
        atlas[y0:y1, x0, 3] = 0
        atlas[y0:y1, x1 - 1, 3] = 0
    os.makedirs(os.path.dirname(ATLAS), exist_ok=True)
    me.save_png(atlas, ATLAS)
    # aperçu agrandi sur fond sombre
    big = np.repeat(np.repeat(atlas, 2, axis=0), 2, axis=1)
    bg = np.array([0.16, 0.2, 0.26])
    comp = big.copy()
    comp[..., :3] = big[..., :3] * big[..., 3:4] + bg * (1 - big[..., 3:4])
    comp[..., 3] = 1
    me.save_png(comp, os.path.join(OUT, "atlas_apercu.png"))
    return atlas


# =========================================================================== 5. aperçus (rendu Workbench)

def flat_mat(name, rgb_):
    m = bpy.data.materials.new(name)
    m.diffuse_color = (*rgb_, 1.0)
    return m


def tex_mat(name, path):
    m = bpy.data.materials.new(name)
    m.use_nodes = True
    nt = m.node_tree
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(path, check_existing=True)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], nt.nodes.get("Principled BSDF").inputs["Base Color"])
    return m


def box_object(name, origin, size, parent, coll, mat, tex=None, tw=128, th=128, infl=0.0):
    """Cube du modèle (repère de la pièce, pixels) ; UV « box » de Minecraft si tex (texOffs) est donné."""
    c = me.Cube(name, origin, size, None)
    c.tex = tex or (0, 0)
    ctr = Vector(origin) + Vector(size) / 2
    sc = Vector([(s + 2 * infl) / s for s in size])
    verts, faces, uvs = [], [], []
    for face, (vs, (u1, v1, u2, v2)) in me.face_geometry(c).items():
        quad = list(zip(vs, ((u2, v1), (u1, v1), (u1, v2), (u2, v2))))
        p = [Vector(q[0]) for q in quad]
        nrm = (p[1] - p[0]).cross(p[2] - p[0])
        if nrm.dot(sum(p, Vector()) / 4 - ctr) < 0:
            quad.reverse()
        idx = []
        for q, (u, v) in quad:
            d = Vector(q) - ctr
            verts.append(ctr + Vector((d.x * sc.x, d.y * sc.y, d.z * sc.z)))
            uvs.append((u / tw, 1 - v / th))
            idx.append(len(verts) - 1)
        faces.append(idx)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
    if tex:
        uvl = mesh.uv_layers.new(name="UV")
        for poly in mesh.polygons:
            for li in poly.loop_indices:
                uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    ob = bpy.data.objects.new(name, mesh)
    ob.data.materials.append(mat)
    coll.objects.link(ob)
    ob.parent = parent
    return ob


PLAYER_CUBES = {
    "head": ((-4, -8, -4), (8, 8, 8)), "body": ((-4, 0, -2), (8, 12, 4)),
    "right_arm": ((-3, -2, -2), (4, 12, 4)), "left_arm": ((-1, -2, -2), (4, 12, 4)),
    "right_leg": ((-2, 0, -2), (4, 12, 4)), "left_leg": ((-2, 0, -2), (4, 12, 4)),
}
# coques de l'hybride (GiraffeModels.hybrid) : pièce, origine, taille, texOffs, gonflement
HYBRID_SHELLS = [
    ("body", (-5, 0, -3), (10, 8, 6), (0, 0), 0.45), ("body", (-4, 8, -2), (8, 4, 4), (32, 0), 0.35),
    ("body", (-3, -2, -3), (6, 2, 6), (56, 0), 0.1),
    ("right_arm", (-3, -2, -2), (4, 10, 4), (0, 14), 0.75), ("right_arm", (-3, 8, -2), (4, 3, 4), (16, 14), 0.95),
    ("left_arm", (-1, -2, -2), (4, 10, 4), (0, 14), 0.75), ("left_arm", (-1, 8, -2), (4, 3, 4), (16, 14), 0.95),
    ("right_leg", (-2, 0, -2), (4, 10, 4), (32, 14), 0.55), ("right_leg", (-2, 10, -2), (4, 2, 4), (48, 14), 0.8),
    ("left_leg", (-2, 0, -2), (4, 10, 4), (32, 14), 0.55), ("left_leg", (-2, 10, -2), (4, 2, 4), (48, 14), 0.8),
]


def dress_hybrid(rig, coll, mats):
    for name, (o, s) in PLAYER_CUBES.items():
        if name != "head":
            box_object(f"{rig['tag']}_{name}_m", o, s, rig["J"][name], coll, mats["suit"])
    for part, o, s, tex, infl in HYBRID_SHELLS:
        box_object(f"{rig['tag']}_{part}_shell", o, s, rig["J"][part], coll, mats["giraffe"], tex, infl=infl)


def dress_giraffe(rig, coll, mats):
    box_object(f"{rig['tag']}_torso_m", (-5, -5, -10), (10, 10, 20), rig["torso"], coll, mats["giraffe"], (0, 30))
    box_object(f"{rig['tag']}_hump_m", (-4.5, -7, -10), (9, 3, 8), rig["torso"], coll, mats["giraffe"], (60, 30))
    for name, _, _ in G_LEGS:
        box_object(f"{rig['tag']}_{name}_m", (-2, 0, -2), (4, 9, 4), rig["legs"][name], coll, mats["giraffe"], (0, 60), infl=-0.1)
        box_object(f"{rig['tag']}_{name}_shin_m", (-1.5, 0, -1.5), (3, 8, 3), rig["shins"][name], coll, mats["giraffe"], (16, 60))
        box_object(f"{rig['tag']}_{name}_hoof_m", (-1.5, 8, -1.5), (3, 2, 3), rig["shins"][name], coll, mats["giraffe"], (28, 60), infl=0.2)


def neck_objects(coll, mats, tag, width_px):
    """Cou (boîte unitaire le long de +z local) et tête, placés à la main à chaque image d'aperçu."""
    w = width_px / 16 * K / 2
    m = bpy.data.meshes.new(tag + "_neck")
    vs = [(-w, -w, 0), (w, -w, 0), (w, w, 0), (-w, w, 0), (-w, -w, 1), (w, -w, 1), (w, w, 1), (-w, w, 1)]
    fs = [(0, 1, 2, 3), (4, 7, 6, 5), (0, 4, 5, 1), (1, 5, 6, 2), (2, 6, 7, 3), (3, 7, 4, 0)]
    m.from_pydata(vs, [], fs)
    neck = bpy.data.objects.new(tag + "_neck", m)
    neck.data.materials.append(mats["neck"])
    coll.objects.link(neck)
    hm = bpy.data.meshes.new(tag + "_headm")
    hw, hh, hl = 0.19, 0.16, 0.5
    vs = [(-hw, -hh, -0.1), (hw, -hh, -0.1), (hw, hh, -0.1), (-hw, hh, -0.1),
          (-hw, -hh, hl), (hw, -hh, hl), (hw, hh, hl), (-hw, hh, hl)]
    hm.from_pydata(vs, [], fs)
    head = bpy.data.objects.new(tag + "_headm", hm)
    head.data.materials.append(mats["neck"])
    coll.objects.link(head)
    return neck, head


def place_neck(neck, head, base_bl, dir_bl, length):
    z = dir_bl.normalized()
    x = Vector((0, 0, 1)).cross(z)
    if x.length < 1e-4:
        x = Vector((1, 0, 0))
    x.normalize()
    y = z.cross(x)
    R = Matrix((x, y, z)).transposed().to_4x4()
    neck.matrix_world = T(base_bl) @ R @ Matrix.Diagonal((1, 1, length, 1))
    f = Vector((z.x, z.y, 0)) if abs(z.z) < 0.95 else Vector((0, -1, 0))
    f.normalize()
    hx = Vector((0, 0, 1)).cross(f).normalized()
    hy = f.cross(hx)
    head.matrix_world = T(base_bl + z * length) @ Matrix((hx, hy, f)).transposed().to_4x4()


def ga_to_bl(p):
    return Vector((-p.x, -p.z, p.y))


def code_neck(form, anim, t, row, base_i, scale):
    """Cou de l'aperçu, comme GiraffeAnim.attackNeck (simplifié) : base et direction de la table ; V : contrepoids."""
    base = Vector(row[base_i:base_i + 3]) * scale
    d = Vector(row[base_i + 3:base_i + 6])
    idle = 26 / 16 * K * scale
    length = idle
    if anim == AMANE:
        ext = float(sm(2, 10, t) * (1 - sm(R_REL + 4, TICKS[AMANE] - 6, t)))
        target = Vector((0, 0.08, 1)) if form == "G" else Vector((1, 0.05, 0))
        d = (d.lerp(target, ext)).normalized()
        length = idle + (3.2 * (1.3 if form == "G" else 1.0) - idle) * ext
    return base, d, length


def setup_render():
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_backface_culling = False
    sh.show_shadows = True
    sc.view_settings.view_transform = "Standard"
    world = sc.world or bpy.data.worlds.new("w")
    sc.world = world
    world.color = (0.45, 0.62, 0.85)
    sc.render.resolution_x, sc.render.resolution_y = 480, 360
    sc.render.fps = 20
    return sc


def camera(name, coll, loc, target, lens=35):
    cd = bpy.data.cameras.new(name)
    cd.lens = lens
    cam = bpy.data.objects.new(name, cd)
    coll.objects.link(cam)
    cam.location = loc
    cam.rotation_euler = (Vector(target) - Vector(loc)).to_track_quat("-Z", "Y").to_euler()
    return cam


def contact_sheet(paths, cols, out):
    imgs = []
    for p in paths:
        im = bpy.data.images.load(p, check_existing=False)
        w, h = im.size
        imgs.append(np.array(im.pixels[:], dtype=np.float32).reshape(h, w, 4))
    h, w = imgs[0].shape[:2]
    rows = (len(imgs) + cols - 1) // cols
    sheet = np.zeros((rows * h, cols * w, 4), np.float32)
    sheet[..., 3] = 1
    for k, im in enumerate(imgs):
        r, c = divmod(k, cols)
        y0 = (rows - 1 - r) * h
        sheet[y0:y0 + h, c * w:(c + 1) * w] = im
    img = bpy.data.images.new(os.path.basename(out), cols * w, rows * h, alpha=True)
    img.pixels.foreach_set(sheet.ravel())
    img.filepath_raw = out
    img.file_format = "PNG"
    img.save()


PREVIEW_FRAMES = {
    SEN: [0, 3, F_SEN - 1, F_SEN, F_SEN + 3, TICKS[SEN]],
    BIGAN: [0, 6, H_HODAI - 1, H_HODAI + 2, H_HODAI + 8, TICKS[BIGAN] - 4],
    HENCHI: [5, STRIKES[0] - 2, STRIKES[0], STRIKES[1], THRUST - 3, THRUST],
    AMANE: [3, 6, R_FLIP, 30, R_REL - 3, R_REL, R_END, R_END + 6, TICKS[AMANE] - 3],
}


def render_previews(sc, rigs, tables, coll_of, mats):
    for o in bpy.data.objects:
        o.hide_render = False
    cams = bpy.data.collections.new("Cameras")
    sc.collection.children.link(cams)
    bpy.ops.mesh.primitive_plane_add(size=12, location=(0, 0, 0))
    ground = bpy.context.active_object
    ground.data.materials.append(flat_mat("ground", (0.36, 0.55, 0.28)))
    for (form, anim), rig in rigs.items():
        for c in coll_of.values():
            c.hide_render = True
        coll_of[(form, anim)].hide_render = False
        k = 1.85 if form == "G" else 1.0
        rig["spin"].scale = (k, k, k)
        cam_tq = camera(f"cam_{form}{anim}_tq", cams, (3.6 * k, -4.6 * k, 2.2 * k), (0, 0, 0.9 * k))
        cam_side = camera(f"cam_{form}{anim}_side", cams, (6.0 * k, 0.4, 1.3 * k), (0, 0, 0.9 * k))
        neck, head = rig["neck"]
        paths = []
        rows = tables[(form, anim)]
        for t in PREVIEW_FRAMES[anim]:
            sc.frame_set(t)
            spin = amane_spin(t) if anim == AMANE else 0.0
            rig["spin"].rotation_euler = (0, 0, -math.radians(spin))
            bpy.context.view_layer.update()
            row = rows[min(t, len(rows) - 1)]
            bi = H_STRIDE - 6 if form == "H" else G_STRIDE - 6
            base, d, length = code_neck(form, anim, t, row, bi, k)
            Rz = Matrix.Rotation(-math.radians(spin), 3, "Z")
            place_neck(neck, head, Rz @ ga_to_bl(base), Rz @ ga_to_bl(d), length)
            for name, cam in (("tq", cam_tq), ("side", cam_side)):
                sc.camera = cam
                p = os.path.join(OUT, f"_{form}_{NAMES[anim]}_{t:02d}_{name}.png")
                sc.render.filepath = p
                bpy.ops.render.render(write_still=True)
                paths.append(p)
        rig["spin"].rotation_euler = (0, 0, 0)
        rig["spin"].scale = (1, 1, 1)
        contact_sheet(paths, 2, os.path.join(OUT, f"poses_{'hybride' if form == 'H' else 'girafe'}_{NAMES[anim]}.png"))
        for p in paths:
            try:
                os.remove(p)
            except OSError:
                pass


# =========================================================================== main

def main():
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    sc = setup_render()
    mats = {
        "suit": flat_mat("suit", (0.06, 0.06, 0.07)),
        "neck": flat_mat("neck", (0.86, 0.66, 0.38)),
        "giraffe": tex_mat("giraffe", GIRAFFE_TEX),
    }
    rigs, tables, coll_of = {}, {}, {}
    hyb, gir = {}, {}
    for anim in (SEN, BIGAN, HENCHI, AMANE):
        n = TICKS[anim] + 1
        sc.frame_start, sc.frame_end = 0, n - 1
        coll = bpy.data.collections.new(f"Joueur_{NAMES[anim]}")
        sc.collection.children.link(coll)
        rig = build_hybrid(coll, f"h{anim}")
        rig["tag"] = f"h{anim}"
        key_hybrid(rig, planted(full(H_KEYS[anim], H_FIELDS), "H"))
        hyb[anim] = sample_hybrid(rig, n)
        dress_hybrid(rig, coll, mats)
        rig["neck"] = neck_objects(coll, mats, f"h{anim}", 5.0)
        rigs[("H", anim)], tables[("H", anim)], coll_of[("H", anim)] = rig, hyb[anim], coll

        coll = bpy.data.collections.new(f"Girafe_{NAMES[anim]}")
        sc.collection.children.link(coll)
        rig = build_giraffe(coll, f"g{anim}")
        rig["tag"] = f"g{anim}"
        key_giraffe(rig, planted(full(G_KEYS[anim], G_FIELDS, G_SHINS), "G"))
        gir[anim] = sample_giraffe(rig, n)
        dress_giraffe(rig, coll, mats)
        rig["neck"] = neck_objects(coll, mats, f"g{anim}", 6.5)
        rigs[("G", anim)], tables[("G", anim)], coll_of[("G", anim)] = rig, gir[anim], coll
        check_tables(anim, rigs[("H", anim)], hyb[anim], rig, gir[anim])
    write_moves(hyb, gir)
    print("[girafe] GiraffeMoves.java écrit")

    fx = bpy.data.collections.new("Effets")
    sc.collection.children.link(fx)
    build_atlas()
    atlas_mat = tex_mat("atlas", ATLAS) if os.path.exists(ATLAS) else None
    for i, (name, fn) in enumerate(MESHES.items()):
        V, Q = fn()
        write_gmesh(name, V, Q)
        mesh_object("fx_" + name, V, Q, fx, atlas_mat, loc=(10 + 3 * i, 0, 1.5))
        print(f"[girafe] maillage {name} : {len(V)} sommets, {len(Q)} quads")

    if RENDER:
        render_previews(sc, rigs, tables, coll_of, mats)
    # .blend : chaque technique côte à côte (le sol des aperçus en dessous), à ouvrir pour régler les poses
    for (form, anim), rig in rigs.items():
        rig["spin"].location = ((anim - 1) * 6.0, 0 if form == "H" else 8.0, 0)
    for c in coll_of.values():
        c.hide_render = False
    sc.frame_start, sc.frame_end = 0, TICKS[AMANE]
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "giraffe_attacks.blend"))
    print("[girafe] terminé")


main()
