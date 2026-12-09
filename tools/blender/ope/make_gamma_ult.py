"""Gamma Knife (Ope Ope no Mi, touche V) : cinématique du coup ultime, construite et animée dans Blender, exportée pour le jeu.

D'après l'anime (GIF envoyé par le joueur) : la lame d'énergie verte se forme dans la main de Law, il bondit et la plante
dans la poitrine de la cible ; grand anneau vert, flash blanc, puis des éclairs verts jaillissent du corps dans la fumée
blanche pendant que la cible se tord, plan large en contre-plongée ; ses veines deviennent vertes (dégâts de l'intérieur).

Lancer (depuis la racine du projet) :
  "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/ope/make_gamma_ult.py -- [--preview DOSSIER] [--no-smoke]

Ce que fait le script :
  - la LANCE-ÉCLAIR (maillage) : tenue par le milieu sous le poing droit, axe en zigzag, une pointe à chaque bout ; la
    pointe vise la poitrine de la cible ; Law la lâche (« pull ») : elle reste plantée et frappe 3 fois (« plant ») ;
  - la SCÈNE : lanceur (joueur, échelle 0,9375) et cible (husk / joueur) en pièces Minecraft (tête, corps, bras, jambes)
    avec leurs vrais pivots, la cible à REF blocs devant ; caméra réelle (contrainte « Track To » sur un point visé) ;
  - l'ANIMATION : courbes de Blender (Bézier, ou entrées / sorties marquées pour le coup sec du coup de lame) sur des
    propriétés d'un pilote : rotations des pièces au format du jeu (xRot / yRot / zRot de ModelPart, radians), déplacement
    du lanceur, longueur et éclat de la lame, secousses et veines de la cible, caméra ; événements (marqueurs) ;
  - la FUMÉE : 4 bouffées de nuage style anime (EEVEE, ombrage en aplats blanc / bleu pâle, fond transparent) ;
  - un aperçu (Workbench) de quelques images, pour vérifier les poses et les plans (--preview).

Repères :
  - « scène » (export) : blocs, origine aux pieds du lanceur au départ, r à SA droite, u en haut, f devant (vers la cible) ;
  - modèle Minecraft : px, cou en (0, 0, 0), y vers le BAS, avant vers -z, gauche du personnage vers +x ;
  - Blender : blocs, Z en haut, le lanceur regarde vers -Y, sa gauche vers +X  =>  bl = (-r, -f, u).
Le jeu recale la scène sur la vraie distance : position = départ + cap(r, u, f) + w * (cible réelle - cible de référence),
w (0 ou 1, ou entre les deux pendant l'élan) donné pour le lanceur et pour la caméra.

Fichiers écrits :
  src/client/resources/assets/minepiece/ope/gamma_knife.mesh     maillage de la lance (repère de la lance, px)
  src/client/resources/assets/minepiece/ope/gamma_ult.json       images (20 / s) : lanceur, lame, cible, caméra ; coupes ; événements
  src/main/resources/data/minepiece/ope/gamma_ult.json           serveur : durée, déplacement du lanceur, événements
  src/client/resources/assets/minepiece/textures/fx/ope/smoke.png   4 bouffées de fumée (512 x 128)
  tools/blender/ope/blend/gamma_ult.blend
"""
import json
import math
import os
import sys

import bpy
import bmesh
from mathutils import Matrix, Quaternion, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.normpath(os.path.join(HERE, "..", "..", ".."))
OUT_ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
OUT_DATA = os.path.join(ROOT, "src", "main", "resources", "data", "minepiece", "ope")

FPS = 20
TICKS = 72
REF = 3.0           # distance lanceur - cible de la scène (blocs)
PLAYER = 0.9375     # échelle du modèle de joueur
PX = 1.0 / 16.0

PARTS = ("head", "body", "rarm", "larm", "rleg", "lleg")
# pivot (px du modèle) et boîte relative au pivot (min, max)
GEOM = {
    "head": ((0, 0, 0), (-4, -8, -4), (4, 0, 4)),
    "body": ((0, 0, 0), (-4, 0, -2), (4, 12, 2)),
    "rarm": ((-5, 2, 0), (-3, -2, -2), (1, 10, 2)),
    "larm": ((5, 2, 0), (-1, -2, -2), (3, 10, 2)),
    "rleg": ((-1.9, 12, 0), (-2, 0, -2), (2, 12, 2)),
    "lleg": ((1.9, 12, 0), (-2, 0, -2), (2, 12, 2)),
}
# directions : bl = A * mc (x gauche -> +X, y bas -> -Z, z arrière -> +Y)
A = Matrix(((1, 0, 0), (0, 0, 1), (0, -1, 0)))


def mc_point(p, scale):
    """Point du modèle (px) -> Blender, relatif aux pieds du personnage (qui regarde vers -Y)."""
    return Vector((p[0] * PX * scale, p[2] * PX * scale, (24 - p[1]) * PX * scale))


def mc_rot(x, y, z):
    """Rotation d'une pièce (ModelPart : Z puis Y puis X, radians, axes du modèle) -> quaternion Blender."""
    q = Quaternion((0, 0, 1), z) @ Quaternion((0, 1, 0), y) @ Quaternion((1, 0, 0), x)
    return (A @ q.to_matrix() @ A.transposed()).to_quaternion()


def scene_to_bl(r, u, f):
    return Vector((-r, -f, u))


# --------------------------------------------------------------------------------------------- animation (clés)

# interpolation de la clé (vaut pour le segment qui part d'elle) : B Bézier, L linéaire, C constante (coupe),
# I entrée (lent puis vite : le coup de lame), O sortie (vite puis lent)
K = {}


def key(name, *pts):
    K[name] = [p if len(p) == 3 else (p[0], p[1], "B") for p in pts]


# ---- lanceur : création de la lance (0-14), armé (14-17), élan (15-22), coup (22-24), lance plantée (24-58), lâchée (59), recul
key("root_r", (0, 0.0))
key("root_u", (0, 0.0), (15, 0.0), (18, 0.32), (22, 0.04), (23, 0.0))
key("root_f", (0, 0.0), (14, 0.0), (15, -0.12), (22, REF - 1.12, "O"), (24, REF - 1.0), (58, REF - 1.0), (64, REF - 1.7), (72, REF - 1.7))
key("root_w", (0, 0.0), (15, 0.0), (22, 1.0), (72, 1.0))
key("yaw", (0, 0.0), (14, 0.0), (15, 0.12), (22, 0.1), (24, -0.08), (58, -0.08), (66, 0.0))
key("head_x", (0, 0.0), (4, 0.45), (13, 0.4), (15, -0.15), (21, 0.05), (24, 0.35), (56, 0.3), (64, 0.1), (72, 0.0))
key("head_y", (0, 0.0), (4, -0.2), (13, -0.2), (15, 0.0))
key("body_x", (0, 0.0), (4, 0.12), (13, 0.1), (15, -0.18), (21, 0.15), (23, 0.22, "I"), (24, 0.5), (56, 0.45), (62, 0.1), (72, 0.0))
key("body_y", (0, 0.0), (13, 0.0), (15, 0.28), (22, 0.22, "I"), (24, -0.18), (56, -0.15), (72, 0.0))
# LANCE tenue par le milieu (demandé par le joueur) : armée en arrière à la hanche pendant l'élan, puis poussée droit
# devant jusqu'à l'horizontale (la pointe vise toujours la poitrine : contrainte « Track To ») ; Law la LÂCHE au tick 59
key("rarm_x", (0, -0.15), (4, -1.3), (13, -1.38), (15, -0.3), (17, 0.45), (21, 0.5), (22, 0.5, "I"), (24, -1.5),
    (28, -1.44), (32, -1.55), (36, -1.46), (40, -1.56), (44, -1.45), (48, -1.55), (52, -1.46), (56, -1.52),
    (59, -1.5), (64, -0.5), (72, -0.15))
key("rarm_y", (0, 0.0), (4, -0.38), (13, -0.32), (15, 0.0), (22, 0.05, "I"), (24, -0.25), (59, -0.25), (66, 0.0))
key("rarm_z", (0, 0.05), (4, 0.12), (13, 0.12), (15, 0.2), (22, 0.22, "I"), (24, 0.05), (72, 0.05))
key("larm_x", (0, 0.1), (4, -0.4), (13, -0.35), (15, 0.75), (21, 0.85), (22, 0.85, "I"), (24, -1.15), (56, -1.05), (62, -0.3), (72, 0.1))
key("larm_y", (0, 0.0), (24, 0.25), (56, 0.25), (64, 0.0))
key("larm_z", (0, -0.05), (4, -0.25), (15, -0.4), (24, -0.15), (72, -0.05))
key("rleg_x", (0, 0.0), (13, 0.0), (15, 0.38), (17, -0.75), (19, 0.62), (21, -0.5), (24, 0.58), (56, 0.52), (64, 0.1), (72, 0.0))
key("lleg_x", (0, 0.0), (13, 0.0), (15, -0.32), (17, 0.72), (19, -0.62), (21, 0.5), (24, -0.78), (56, -0.72), (64, -0.1), (72, 0.0))
key("rleg_z", (0, 0.0), (24, 0.1), (56, 0.1), (64, 0.0))
key("lleg_z", (0, 0.0), (24, -0.08), (56, -0.08), (64, 0.0))
# lance : se forme (4-13), éclat plus fort au moment où elle entre ; elle RESTE plantée (le jeu la dessine sur la cible
# après le tick 59, jusqu'à « vanish »)
key("blade_len", (0, 0.0), (4, 0.0), (13, 1.0, "O"), (72, 1.0))
key("blade_glow", (0, 0.0), (4, 0.6), (12, 1.0), (23, 1.0), (24, 1.7), (28, 1.0), (72, 1.0))
# au coup, la lance glisse dans la main et s'enfonce jusqu'à ce que la poitrine tombe en son milieu : elle ressort
# autant dans le dos qu'elle dépasse devant (0 : tenue au milieu, 1 : centrée sur la poitrine)
key("blade_push", (0, 0.0), (23, 0.0, "O"), (26, 1.0), (72, 1.0))
# ---- cible : figée, puis cambrée bras écartés (le coup), secouée par les éclairs, veines ; s'affaisse à la fin
key("t_shake", (0, 0.0), (23, 0.0), (24, 1.0), (27, 0.8), (30, 0.45), (32, 0.9), (35, 0.4), (38, 0.85), (41, 0.4),
    (44, 0.9), (47, 0.45), (50, 0.8), (53, 0.4), (56, 0.7), (60, 0.3), (66, 0.08), (72, 0.0))
key("t_veins", (0, 0.0), (25, 0.0), (56, 1.0, "L"), (72, 1.0))
key("t_lift", (0, 0.0), (23, 0.0), (25, 0.18), (56, 0.12), (62, 0.0))
key("t_body_x", (0, 0.0), (23, 0.0), (25, -0.42), (56, -0.3), (62, 0.35), (72, 0.4))
key("t_head_x", (0, 0.0), (23, 0.0), (25, -0.72), (56, -0.55), (62, 0.6), (72, 0.65))
key("t_rarm_x", (0, 0.0), (23, 0.0), (25, -0.42), (56, -0.35), (62, 0.15), (72, 0.2))
key("t_rarm_z", (0, 0.0), (23, 0.0), (25, 1.25), (56, 1.1), (62, 0.25), (72, 0.15))
key("t_larm_x", (0, 0.0), (23, 0.0), (25, -0.42), (56, -0.35), (62, 0.15), (72, 0.2))
key("t_larm_z", (0, 0.0), (23, 0.0), (25, -1.25), (56, -1.1), (62, -0.25), (72, -0.15))
key("t_rleg_z", (0, 0.0), (24, 0.0), (26, 0.2), (56, 0.2), (64, 0.05))
key("t_lleg_z", (0, 0.0), (24, 0.0), (26, -0.2), (56, -0.2), (64, -0.05))

# ---- caméra : plans (r, u, f, point visé, champ vertical en degrés, roulis, w) ; une coupe = clé « C » juste avant
CUTS = [14, 22, 27, 48, 60]
SHOTS = [
    # création de la lame : gros plan sur la main, la caméra s'approche
    (0, (1.6, 1.35, 1.9), (0.22, 1.2, 0.5), 55, 0, 0.0),
    (13, (0.95, 1.3, 1.35), (0.22, 1.22, 0.65), 42, 0, 0.0, "C"),
    # armé et élan : travelling de côté
    (14, (3.4, 1.0, 0.4), (0.0, 1.3, 0.9), 60, 0, 0.0),
    (18, (3.3, 1.1, 1.3), (0.0, 1.3, 1.6), 61, 0, 0.5),
    (21, (3.1, 1.15, 2.0), (0.0, 1.35, 2.4), 62, 0, 1.0, "C"),
    # le coup : contre-plongée sur la lame qui entre dans la poitrine (anneau vert, flash)
    (22, (2.3, 0.35, 1.9), (0.0, 1.35, 2.9), 50, 6, 1.0),
    (24, (2.1, 0.4, 2.05), (0.0, 1.4, 2.95), 42, 8, 1.0, "O"),
    (26, (2.05, 0.4, 2.1), (0.0, 1.4, 2.95), 44, 8, 1.0, "C"),
    # éclairs : plan large très bas, la cible se tord dans la fumée (comme l'anime)
    (27, (-2.4, 0.15, 2.3), (0.0, 1.5, 2.6), 66, -5, 1.0),
    (47, (-2.0, 0.2, 2.5), (0.0, 1.55, 2.65), 60, -4, 1.0, "C"),
    # les veines vertes : plan rapproché de trois quarts sur la cible (le bras et la lame du lanceur au bord gauche)
    (48, (2.4, 1.65, 1.55), (0.0, 1.3, 3.0), 52, 0, 1.0),
    (59, (2.15, 1.6, 1.8), (0.0, 1.35, 3.0), 46, 0, 1.0, "C"),
    # retrait : on s'éloigne (le jeu rend ensuite la caméra au joueur)
    (60, (2.4, 1.7, 0.4), (0.0, 1.3, 2.4), 60, 0, 1.0),
    (72, (2.8, 2.0, -0.6), (0.0, 1.2, 2.0), 62, 0, 1.0),
]
for s in SHOTS:
    t, pos, tgt, fov, roll, w = s[:6]
    interp = s[6] if len(s) > 6 else "B"
    for name, v in (("cam_r", pos[0]), ("cam_u", pos[1]), ("cam_f", pos[2]), ("cam_tr", tgt[0]), ("cam_tu", tgt[1]),
                    ("cam_tf", tgt[2]), ("cam_fov", fov), ("cam_roll", roll), ("cam_w", w)):
        K.setdefault(name, []).append((t, v, interp))

EVENTS = {"charge": 0, "form": 4, "dash": 15, "stab": 24, "flash": 24, "bolts": 25, "veins": 25,
          "internal": [30, 38, 46, 54], "pull": 59, "end": TICKS,
          # après la cinématique : la lance plantée frappe 3 fois (une décharge par seconde) puis se dissout
          "plant": [92, 112, 132], "vanish": 136}

CASTER = ["root_r", "root_u", "root_f", "root_w", "yaw"] + [p + "_" + a for p in PARTS for a in "xyz"]
BLADE = ["blade_len", "blade_glow", "blade_push"]
TARGET = ["t_shake", "t_veins", "t_lift"] + ["t_" + p + "_" + a for p in PARTS for a in "xyz"]
CAMERA = ["cam_r", "cam_u", "cam_f", "cam_tr", "cam_tu", "cam_tf", "cam_fov", "cam_roll", "cam_w"]


# --------------------------------------------------------------------------------------------- Blender

def fcurves(action):
    if hasattr(action, "fcurves"):
        try:
            return list(action.fcurves)
        except Exception:
            pass
    out = []
    for layer in action.layers:
        for strip in layer.strips:
            for cb in strip.channelbags:
                out.extend(cb.fcurves)
    return out


def build_driver():
    """Pilote : une propriété par courbe, clés + interpolations de K."""
    drv = bpy.data.objects.new("gamma_driver", None)
    bpy.context.scene.collection.objects.link(drv)
    for name in CASTER + BLADE + TARGET + CAMERA:
        drv[name] = 0.0
    for name, pts in K.items():
        for t, v, _ in pts:
            drv[name] = float(v)
            drv.keyframe_insert(data_path='["%s"]' % name, frame=t)
    modes = {"B": ("BEZIER", "AUTO"), "L": ("LINEAR", "AUTO"), "C": ("CONSTANT", "AUTO"),
             "I": ("CUBIC", "EASE_IN"), "O": ("CUBIC", "EASE_OUT")}
    for fc in fcurves(drv.animation_data.action):
        name = fc.data_path[2:-2]
        pts = {t: m for t, _, m in K.get(name, [])}
        for kp in fc.keyframe_points:
            interp, easing = modes[pts.get(int(round(kp.co[0])), "B")]
            kp.interpolation = interp
            kp.easing = easing
            kp.handle_left_type = "AUTO_CLAMPED"
            kp.handle_right_type = "AUTO_CLAMPED"
        fc.update()
    return drv


def curves_of(drv):
    return {fc.data_path[2:-2]: fc for fc in fcurves(drv.animation_data.action)}


def value(curves, name, f):
    fc = curves.get(name)
    return float(fc.evaluate(f)) if fc is not None else 0.0


def box_mesh(name, lo, hi, scale):
    me = bpy.data.meshes.new(name)
    bm = bmesh.new()
    vs = []
    for x in (lo[0], hi[0]):
        for y in (lo[1], hi[1]):
            for z in (lo[2], hi[2]):
                vs.append(bm.verts.new((x * PX * scale, z * PX * scale, -y * PX * scale)))
    for f in ((0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)):
        bm.faces.new([vs[i] for i in f])
    bm.normal_update()
    bm.to_mesh(me)
    bm.free()
    return me


def build_figure(prefix, scale, color):
    """Personnage Minecraft en 6 pièces ; renvoie la racine (aux pieds) et les pièces (origine au pivot)."""
    root = bpy.data.objects.new(prefix + "_root", None)
    bpy.context.scene.collection.objects.link(root)
    parts = {}
    for p in PARTS:
        pivot, lo, hi = GEOM[p]
        ob = bpy.data.objects.new(prefix + "_" + p, box_mesh(prefix + "_" + p, lo, hi, scale))
        bpy.context.scene.collection.objects.link(ob)
        ob.parent = root
        ob.location = mc_point(pivot, scale)
        ob.rotation_mode = "QUATERNION"
        ob.color = color
        parts[p] = ob
    return root, parts


# --------------------------------------------------------------------------------------------- la lame

# LANCE-ÉCLAIR tenue par le milieu (demandé par le joueur : « comme une lance, pas comme une épée où il y a juste un
# bout »). Repère de la lance (px) : y le long de la lance (vers la pointe +, la queue -), 0 au poing ; z la largeur,
# gardée verticale (« Track To » haut = Z : le zigzag se voit de côté) ; x l'épaisseur. Le jeu refait le même repère.
# Au coup, elle glisse dans la main (blade_push) : plantée, elle sort autant dans le dos qu'elle dépasse devant.
SPEAR_BACK = 14.0     # px derrière le poing (la queue passe sous l'avant-bras)
SPEAR_FRONT = 20.0    # px devant (la pointe traverse la poitrine et ressort dans le dos)
SPEAR_GRIP = (-1.0, 9.0, 2.2)   # px du bras droit : sous le poing (bras à l'horizontale : z du bras = vers le bas)


def spear_profile(y):
    """Demi-largeur (axe z) et demi-épaisseur (axe x) à y px du poing : fer de lance élargi vers l'avant, queue effilée."""
    if y >= 0.0:
        w = (1.25 + 0.45 * math.exp(-((y - 12.0) / 3.5) ** 2)) * min(1.0, (SPEAR_FRONT - y) / 6.0) ** 0.9
    else:
        w = 1.15 * min(1.0, (y + SPEAR_BACK) / 4.5) ** 0.9
    return max(0.0, w), max(0.0, w * 0.34)


# l'axe zigzague par coudes nets dans le plan de la largeur, comme un éclair stylisé : (y px, décalage en px le long
# de z). Passe par 0 au poing. Copié dans client/ope/OpeGamma.ZIGZAG.
ZIGZAG = ((-14.0, 0.0), (-9.0, -1.0), (-4.0, 0.9), (4.0, -0.9), (10.0, 1.0), (15.0, -0.8), (20.0, 0.0))


def spear_zig(y):
    for (y0, z0), (y1, z1) in zip(ZIGZAG, ZIGZAG[1:]):
        if y <= y1:
            return z0 + (z1 - z0) * (y - y0) / (y1 - y0)
    return 0.0


def build_blade(arm, aim):
    """Lance-éclair en losange : anneaux de 4 sommets (plat, tranchant, plat, tranchant) le long de y (à chaque coude
    du zigzag et tous les 2 px), une pointe à chaque bout. Accrochée sous le poing, la pointe vise « aim »."""
    me = bpy.data.meshes.new("gamma_knife")
    bm = bmesh.new()
    s = PX * PLAYER
    ys = sorted(set([z[0] for z in ZIGZAG] + [float(v) for v in range(-12, 20, 2)]))
    ys = [y for y in ys if -SPEAR_BACK < y < SPEAR_FRONT]
    back = bm.verts.new((0.0, -SPEAR_BACK * s, spear_zig(-SPEAR_BACK) * s))
    front = bm.verts.new((0.0, SPEAR_FRONT * s, spear_zig(SPEAR_FRONT) * s))
    prev = None
    for y in ys:
        w, t = spear_profile(y)
        zz = spear_zig(y)
        ring = [bm.verts.new((dx * s, y * s, (dz + zz) * s)) for (dx, dz) in ((t, 0.0), (0.0, w), (-t, 0.0), (0.0, -w))]
        if prev is None:
            for k in range(4):
                bm.faces.new((ring[(k + 1) % 4], ring[k], back))
        else:
            for k in range(4):
                bm.faces.new((prev[k], prev[(k + 1) % 4], ring[(k + 1) % 4], ring[k]))
        prev = ring
    for k in range(4):
        bm.faces.new((prev[k], prev[(k + 1) % 4], front))
    bmesh.ops.triangulate(bm, faces=bm.faces[:])
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces[:])   # normales vers l'extérieur (le halo gonfle le long d'elles)
    bm.normal_update()
    bm.to_mesh(me)
    bm.free()
    ob = bpy.data.objects.new("gamma_knife", me)
    bpy.context.scene.collection.objects.link(ob)
    ob.parent = arm   # repère du bras (origine au pivot de l'épaule)
    ob.location = mc_point_local(SPEAR_GRIP)
    ob.color = (0.45, 1.0, 0.6, 1.0)
    c = ob.constraints.new("TRACK_TO")
    c.target = aim
    c.track_axis = "TRACK_Y"
    c.up_axis = "UP_Z"
    return ob


def export_blade(ob, path):
    """Triangles dans le repère de la lance (px, 0 au poing : x épaisseur, y le long, z largeur), avec normales.
    v n / x y z nx ny nz s (s : -1 au bout de la queue, 0 au poing, 1 à la pointe) ; t n / a b c."""
    me = ob.data
    lines = []
    verts = []
    for v in me.vertices:
        p = v.co / (PX * PLAYER)
        n = v.normal
        s = p.y / SPEAR_FRONT if p.y >= 0.0 else p.y / SPEAR_BACK
        verts.append("%.4f %.4f %.4f %.4f %.4f %.4f %.3f" % (p.x, p.y, p.z, n.x, n.y, n.z, max(-1.0, min(1.0, s))))
    tris = []
    for p in me.polygons:
        tris.append("%d %d %d" % tuple(p.vertices))
    lines.append("# Gamma Knife : lance-éclair tenue par le milieu (tools/blender/ope/make_gamma_ult.py). Repère de la lance, "
                 "px : x épaisseur, y le long (pointe +), z largeur ; 0 au poing.")
    lines.append("v %d" % len(verts))
    lines.extend(verts)
    lines.append("t %d" % len(tris))
    lines.extend(tris)
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write("\n".join(lines) + "\n")
    return len(verts), len(tris)


# --------------------------------------------------------------------------------------------- export de l'animation

def r4(x):
    return round(float(x), 4)


def export_anim(curves, client_path, server_path):
    frames = []
    for f in range(TICKS + 1):
        frames.append({
            "c": [r4(value(curves, n, f)) for n in CASTER],
            "b": [r4(value(curves, n, f)) for n in BLADE],
            "t": [r4(value(curves, n, f)) for n in TARGET],
            "cam": [r4(value(curves, n, f)) for n in CAMERA],
        })
    doc = ("Gamma Knife (V) : cinématique, 20 images / s (une par tick). Construite et animée dans Blender "
           "(tools/blender/ope/make_gamma_ult.py). c : " + " ".join(CASTER) + " ; b : " + " ".join(BLADE) + " ; t : "
           + " ".join(TARGET) + " ; cam : " + " ".join(CAMERA) + ". Repère scène : blocs, r à droite du lanceur, u en haut, "
           "f vers la cible (à ref blocs) ; w = part recalée sur la vraie cible. Rotations au format ModelPart (radians).")
    client = {"_doc": doc, "fps": FPS, "ticks": TICKS, "ref": REF, "cuts": CUTS, "events": EVENTS, "frames": frames}
    os.makedirs(os.path.dirname(client_path), exist_ok=True)
    with open(client_path, "w", encoding="utf-8") as fh:
        json.dump(client, fh, separators=(",", ":"), ensure_ascii=False)
    server = {"_doc": "Gamma Knife (V) : chronologie serveur, tirée de la même animation Blender que la cinématique. "
                      "caster : [r, u, f, w] par tick (scène : blocs, f vers la cible à ref blocs).",
              "ticks": TICKS, "ref": REF, "events": EVENTS,
              "caster": [[r4(value(curves, n, f)) for n in ("root_r", "root_u", "root_f", "root_w")] for f in range(TICKS + 1)]}
    os.makedirs(os.path.dirname(server_path), exist_ok=True)
    with open(server_path, "w", encoding="utf-8") as fh:
        json.dump(server, fh, separators=(",", ":"), ensure_ascii=False)


# --------------------------------------------------------------------------------------------- pose d'une image (aperçu)

def pose_frame(curves, f, caster, target, blade, cam, cam_tgt):
    croot, cparts = caster
    troot, tparts = target
    w = value(curves, "root_w", f)
    croot.location = scene_to_bl(value(curves, "root_r", f), value(curves, "root_u", f), value(curves, "root_f", f))
    croot.rotation_euler = (0, 0, value(curves, "yaw", f))
    for p in PARTS:
        cparts[p].rotation_quaternion = mc_rot(*(value(curves, p + "_" + a, f) for a in "xyz"))
        tparts[p].rotation_quaternion = mc_rot(*(value(curves, "t_" + p + "_" + a, f) for a in "xyz"))
    shake = value(curves, "t_shake", f)
    j = math.sin(f * 2.7) * 0.03 * shake
    troot.location = scene_to_bl(j, value(curves, "t_lift", f), REF + math.cos(f * 3.1) * 0.02 * shake)
    troot.rotation_euler = (0, 0, math.pi)
    ln = max(0.001, value(curves, "blade_len", f))
    ws = 0.35 + 0.65 * ln
    blade.location = mc_point_local(SPEAR_GRIP)
    blade.scale = (ws, ln, ws)   # la lance pousse depuis le poing vers ses deux bouts (comme dans le jeu)
    blade.hide_render = ln < 0.01
    push = value(curves, "blade_push", f)
    if push > 0.0:
        # enfoncée : glisse le long d'elle-même pour que la poitrine (spear_aim) tombe en son milieu (même calcul que
        # OpeGamma.spear) ; la main reste sur la queue
        bpy.context.view_layer.update()
        gw = blade.matrix_world.translation.copy()
        d = blade.constraints[0].target.matrix_world.translation - gw
        s = PX * PLAYER
        mid = (SPEAR_FRONT - SPEAR_BACK) * 0.5 * ln * s
        sh = max(0.0, min(d.length - mid, (SPEAR_BACK - 3.0) * ln * s)) * push
        blade.location = blade.parent.matrix_world.inverted() @ (gw + d.normalized() * sh)
    cam.location = scene_to_bl(value(curves, "cam_r", f), value(curves, "cam_u", f), value(curves, "cam_f", f))
    cam_tgt.location = scene_to_bl(value(curves, "cam_tr", f), value(curves, "cam_tu", f), value(curves, "cam_tf", f))
    cam.data.angle_y = math.radians(value(curves, "cam_fov", f))


def mc_point_local(p):
    return Vector((p[0] * PX * PLAYER, p[2] * PX * PLAYER, -p[1] * PX * PLAYER))


def preview(curves, caster, target, blade, out_dir):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sc.display.shading.light = "STUDIO"
    sc.display.shading.color_type = "OBJECT"
    sc.render.resolution_x, sc.render.resolution_y = 480, 270
    sc.render.film_transparent = False
    sc.world = bpy.data.worlds.new("w") if sc.world is None else sc.world
    cam = bpy.data.objects.new("cam", bpy.data.cameras.new("cam"))
    sc.collection.objects.link(cam)
    cam.data.sensor_fit = "VERTICAL"
    tgt = bpy.data.objects.new("cam_target", None)
    sc.collection.objects.link(tgt)
    c = cam.constraints.new("TRACK_TO")
    c.target = tgt
    c.track_axis = "TRACK_NEGATIVE_Z"
    c.up_axis = "UP_Y"
    sc.camera = cam
    # sol
    me = bpy.data.meshes.new("ground")
    me.from_pydata([(-8, -8, 0), (8, -8, 0), (8, 8, 0), (-8, 8, 0)], [], [(0, 1, 2, 3)])
    g = bpy.data.objects.new("ground", me)
    g.color = (0.35, 0.55, 0.3, 1.0)
    sc.collection.objects.link(g)
    os.makedirs(out_dir, exist_ok=True)
    for f in (2, 10, 14, 18, 22, 24, 30, 44, 52, 62, 70):
        pose_frame(curves, f, caster, target, blade, cam, tgt)
        sc.frame_set(f)
        sc.render.filepath = os.path.join(out_dir, "gamma_%02d.png" % f)
        bpy.ops.render.render(write_still=True)


# --------------------------------------------------------------------------------------------- fumée (style anime)

def render_smoke(path):
    """4 bouffées de nuage : sphères fondues (métaballes), ombrage en aplats (blanc, bleu pâle, bleu ombre), fond
    transparent ; rendues l'une après l'autre en 128 x 128 puis mises côte à côte (512 x 128)."""
    import random
    sc = bpy.context.scene
    for eng in ("BLENDER_EEVEE", "BLENDER_EEVEE_NEXT"):
        try:
            sc.render.engine = eng
            break
        except TypeError:
            continue
    sc.render.film_transparent = True
    sc.render.resolution_x = sc.render.resolution_y = 128
    sc.view_settings.view_transform = "Standard"
    for ob in list(sc.collection.objects):
        ob.hide_render = True
    cam = bpy.data.objects.new("smoke_cam", bpy.data.cameras.new("smoke_cam"))
    cam.data.type = "ORTHO"
    cam.data.ortho_scale = 2.0
    cam.location = (0, -6, 0)
    cam.rotation_euler = (math.radians(90), 0, 0)
    sc.collection.objects.link(cam)
    sc.camera = cam
    sun = bpy.data.objects.new("smoke_sun", bpy.data.lights.new("smoke_sun", "SUN"))
    sun.rotation_euler = (math.radians(55), math.radians(-35), math.radians(-30))
    sun.data.energy = 4.0
    sc.collection.objects.link(sun)
    mat = bpy.data.materials.new("smoke_toon")
    mat.use_nodes = True
    nt = mat.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    dif = nt.nodes.new("ShaderNodeBsdfDiffuse")
    s2r = nt.nodes.new("ShaderNodeShaderToRGB")
    ramp = nt.nodes.new("ShaderNodeValToRGB")
    emi = nt.nodes.new("ShaderNodeEmission")
    nt.links.new(dif.outputs[0], s2r.inputs[0])
    nt.links.new(s2r.outputs[0], ramp.inputs[0])
    nt.links.new(ramp.outputs[0], emi.inputs[0])
    nt.links.new(emi.outputs[0], out.inputs[0])
    ramp.color_ramp.interpolation = "CONSTANT"
    els = ramp.color_ramp.elements
    els[0].position = 0.0
    els[0].color = (0.50, 0.62, 0.78, 1.0)
    els[1].position = 0.12
    els[1].color = (0.74, 0.84, 0.94, 1.0)
    e = els.new(0.38)
    e.color = (0.97, 0.98, 1.0, 1.0)
    tiles = []
    for k in range(4):
        rnd = random.Random(31 + k * 7)
        mb = bpy.data.metaballs.new("puff%d" % k)
        mb.resolution = 0.04
        mb.render_resolution = 0.03
        ob = bpy.data.objects.new("puff%d" % k, mb)
        sc.collection.objects.link(ob)
        n = 11 + k * 3
        for i in range(n):
            el = mb.elements.new()
            a = rnd.uniform(0, math.pi * 2)
            rr = rnd.uniform(0.12, 0.62)
            el.co = (math.cos(a) * rr, rnd.uniform(-0.2, 0.2), math.sin(a) * rr * 0.8 - 0.1 + (0.25 if i == 0 else 0))
            el.radius = rnd.uniform(0.24, 0.4) if i else 0.5
        ob.data.materials.append(mat)
        ob.hide_render = False
        sc.render.filepath = os.path.join(os.path.dirname(path), "_smoke_%d.png" % k)
        bpy.ops.render.render(write_still=True)
        ob.hide_render = True
        tiles.append(sc.render.filepath)
    # assemblage 512 x 128
    sheet = bpy.data.images.new("smoke", 512, 128, alpha=True)
    px = [0.0] * (512 * 128 * 4)
    for k, tp in enumerate(tiles):
        img = bpy.data.images.load(tp)
        src = list(img.pixels)
        for y in range(128):
            for x in range(128):
                si = (y * 128 + x) * 4
                di = (y * 512 + k * 128 + x) * 4
                px[di:di + 4] = src[si:si + 4]
        bpy.data.images.remove(img)
        os.remove(tp)
    sheet.pixels = px
    sheet.filepath_raw = path
    sheet.file_format = "PNG"
    sheet.save()


# --------------------------------------------------------------------------------------------- principal

def main():
    argv = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
    preview_dir = argv[argv.index("--preview") + 1] if "--preview" in argv else None
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.fps = FPS
    sc.frame_start, sc.frame_end = 0, TICKS
    drv = build_driver()
    curves = curves_of(drv)
    caster = build_figure("caster", PLAYER, (0.25, 0.28, 0.4, 1.0))
    target = build_figure("target", 1.0, (0.6, 0.5, 0.35, 1.0))
    aim = bpy.data.objects.new("spear_aim", None)   # la pointe vise la poitrine de la cible
    sc.collection.objects.link(aim)
    aim.parent = target[0]
    aim.location = (0.0, 0.0, 1.25)
    blade = build_blade(caster[1]["rarm"], aim)

    nv, nt = export_blade(blade, os.path.join(OUT_ASSETS, "ope", "gamma_knife.mesh"))
    export_anim(curves, os.path.join(OUT_ASSETS, "ope", "gamma_ult.json"), os.path.join(OUT_DATA, "gamma_ult.json"))
    print("[gamma] lame : %d sommets, %d triangles ; animation : %d images" % (nv, nt, TICKS + 1))
    os.makedirs(os.path.join(HERE, "blend"), exist_ok=True)
    if preview_dir:
        preview(curves, caster, target, blade, preview_dir)
        print("[gamma] aperçus dans", preview_dir)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(HERE, "blend", "gamma_ult.blend"))
    if "--no-smoke" not in argv:
        render_smoke(os.path.join(OUT_ASSETS, "textures", "fx", "ope", "smoke.png"))
        print("[gamma] fumée : textures/fx/ope/smoke.png")


main()
