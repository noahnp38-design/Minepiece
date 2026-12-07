"""Épéistes : animations de dégainage et de rangement (Ittoryu, Nitoryu, Santoryu, arme portée dans le dos).

Lancer (depuis la racine du projet, APRÈS make_sword_gear.py qui écrit les fiches des sabres) :
  blender -b --factory-startup --python tools/blender/make_sword_anims.py [-- --no-render]

Le joueur garde son skin : seules les pièces du modèle Minecraft bougent (torse penché/tourné autour de la taille, tête,
bras), comme en jeu. Les clés sont posées ici (KEYS) ; les bras sont résolus à chaque tick (cinématique inverse) pour que
la main tombe VRAIMENT sur la poignée du sabre qui glisse hors du fourreau (ou sur la bouche du fourreau, ou dans la
bouche du personnage), puis tout est échantillonné tick par tick.

Sabres « tenus » (ordre des emplacements) : 0 = main droite, 1 = main gauche, 2 = bouche (Santoryu).
Pose d'un sabre à chaque tick : mélange de deux poses (a, b, w) autour du point tenu, parmi
  SLIDE (dans l'axe de son fourreau, sorti de la fraction f de la lame), RHAND, LHAND, MOUTH, LHAND2 (2e sabre dans la
  main gauche, pendant la passe du Santoryu).

Produit :
  src/main/java/minepiece/noah/sword/SwordMoves.java   tables des poses (GÉNÉRÉ ; lues par le client, claquements lus
                                                        par le serveur)
  tools/blender/out/sword/<style>_<draw|sheathe>.blend  animation clé par clé (le perso, la ceinture, les fourreaux et les
                                                        sabres), à ouvrir pour la relire (REFAIT à chaque lancement :
                                                        reporter d'abord les changements dans KEYS ci-dessous)
  tools/blender/out/sword/<style>_<draw|sheathe>_planche.png   images clés (3/4 avant et profil gauche)
"""
import json
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Quaternion

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402
import sword_gear_common as sg  # noqa: E402
import sword_preview as rs  # noqa: E402

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS
OUT = os.path.join(HERE, "out", "sword")
os.makedirs(OUT, exist_ok=True)
MOVES_JAVA = os.path.join(sg.ROOT, "src", "main", "java", "minepiece", "noah", "sword", "SwordMoves.java")

SLIDE, RHAND, LHAND, MOUTH, LHAND2 = 0, 1, 2, 3, 4
WAIST = np.array([0.0, 12.0, 0.0])
H_RIGHT = sg.hand_origin_local(False)
H_LEFT = sg.hand_origin_local(True)
LHAND2_OFF = np.array([-0.9, 0.6, 0.0])      # 2e sabre dans la main gauche : décalé et tourné autour du bras
LHAND2_ROT_Y = -0.45
REST = (0.0, 0.0, 0.0)
STANCE_R = (-0.3142, 0.0, 0.0)             # pose « objet en main » de Minecraft (xRot * 0,5 - pi / 10, bras au repos)
STANCE_L = (-0.3142, 0.0, 0.0)

T = sg.read_timings()
BELT = sg.load_belt()
PROFILES = {}
for sid in ("wado_ichimonji", "sandai_kitetsu", "shisui", "yoru"):
    with open(os.path.join(sg.GEAR_DIR, sid + ".json"), encoding="utf-8") as fh:
        PROFILES[sid] = json.load(fh)
A = {sid: sg.analyze(sid) for sid in PROFILES}
# sabres de référence pour poser les animations (Wado d'abord) ; les tables servent à tous les sabres
REF = {"katana": ["wado_ichimonji", "sandai_kitetsu", "shisui"], "back": ["yoru"]}


# --------------------------------------------------------------------------- cinématique

def torso_matrix(lean, twist, roll):
    Rt = sg.ry(twist) @ sg.rx(lean) @ sg.rz(roll)
    return sg.m4(None, WAIST) @ sg.m4(Rt) @ sg.m4(None, -WAIST)


def arm_matrix(Tm, left, ang):
    pivot = sg.LEFT_ARM_PIVOT if left else sg.RIGHT_ARM_PIVOT
    return Tm @ sg.part_matrix(pivot, ang)


def hand_point(Tm, left, ang):
    return sg.apply(arm_matrix(Tm, left, ang), H_LEFT if left else H_RIGHT)


def head_matrix(Tm, hx, hy):
    pivot = sg.apply(Tm, sg.HEAD_PIVOT)
    return sg.part_matrix(pivot, (hx, hy, 0.0))


def sheath_of(kind, slot, a, prof):
    if kind == "back":
        b = prof["back"]
        return sg.back_matrix(a, np.array(b["anchor"]), b["down"], b["edge"])
    hs = BELT["hip_slots"][slot]
    bo = prof["belt"]
    return sg.sheath_matrix(a, np.array(hs["anchor"]) + np.array(bo["offset"]), hs["pitch"] + bo["pitch"],
                            hs["yaw"] + bo["yaw"], hs["roll"] + bo["roll"])


def slide_matrix(S, a, f):
    return S @ sg.m4(None, -f * a["blade_len"] * a["eA"])


def carrier_matrix(c, ctx, a, f, S):
    if c == SLIDE:
        return slide_matrix(S, a, f)
    if c == RHAND:
        return ctx["rarm"] @ sg.hand_matrix(a, False)
    if c == LHAND:
        return ctx["larm"] @ sg.hand_matrix(a, True)
    if c == LHAND2:
        return ctx["larm"] @ sg.m4(sg.ry(LHAND2_ROT_Y), LHAND2_OFF) @ sg.hand_matrix(a, True)
    if c == MOUTH:
        return ctx["head"] @ sg.mouth_matrix(a, np.array(BELT["mouth"]["anchor"]))
    raise ValueError(c)


def pivot_of(c, a):
    return a["mouth_grip"] if c == MOUTH else a["grip"]


def quat(R):
    return Matrix([list(r) for r in R]).to_quaternion()


def blend_pose(Ma, Mb, w, pivot):
    """Mélange de deux poses autour du point tenu (pivot, repère de l'objet) : rotation sphérique, point tenu en ligne."""
    if w <= 0.0:
        return Ma
    if w >= 1.0:
        return Mb
    qa, qb = quat(Ma[:3, :3] / np.cbrt(np.linalg.det(Ma[:3, :3]))), quat(Mb[:3, :3] / np.cbrt(np.linalg.det(Mb[:3, :3])))
    s = np.cbrt(np.linalg.det(Ma[:3, :3]))
    q = qa.slerp(qb, w)
    R = np.array(q.to_matrix()) * s
    pa, pb = sg.apply(Ma, pivot), sg.apply(Mb, pivot)
    p = pa + (pb - pa) * w
    return sg.m4(R, p - R @ pivot)


# --------------------------------------------------------------------------- clés

def smooth(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def sample_track(keys, t):
    """keys : [(tick, valeur)] ; valeurs numériques ou tuples, interpolation douce entre clés."""
    if t <= keys[0][0]:
        return keys[0][1]
    for (t0, v0), (t1, v1) in zip(keys, keys[1:]):
        if t0 <= t <= t1:
            k = smooth((t - t0) / max(1e-9, t1 - t0))
            if isinstance(v0, tuple):
                return tuple(a + (b - a) * k for a, b in zip(v0, v1))
            return v0 + (v1 - v0) * k
    return keys[-1][1]


def sword_state(keys, t):
    """Clés d'un sabre : (tick, a, b, w, f[, p]). a et b sont ceux de la clé précédente ; w, f et p (recul du fourreau,
    saya-biki, px vers l'arrière le long du fourreau) interpolés."""
    def full(k):
        return tuple(k) + (0.0,) * (6 - len(k))
    keys = [full(k) for k in keys]
    if t <= keys[0][0]:
        k = keys[0]
        return k[1], k[2], k[3], k[4], k[5]
    for k0, k1 in zip(keys, keys[1:]):
        if k0[0] <= t <= k1[0]:
            x = smooth((t - k0[0]) / max(1e-9, k1[0] - k0[0]))
            if (k0[1], k0[2]) != (k1[1], k1[2]):
                return k0[1], k0[2], k0[3], k0[4], k0[5]
            return (k0[1], k0[2], k0[3] + (k1[3] - k0[3]) * x, k0[4] + (k1[4] - k0[4]) * x,
                    k0[5] + (k1[5] - k0[5]) * x)
    k = keys[-1]
    return k[1], k[2], k[3], k[4], k[5]


# Cible d'une main : ("ang", (x, y, z)) pose du bras ; ("grip", k) main sur la poignée du sabre k là où il glisse ;
# ("mouth_grip", k) main sur la poignée du sabre k serré dans la bouche ; ("lhand2_grip", k) poignée du sabre k tenu en 2e
# dans la main gauche ; ("koiguchi", k) main gauche sur la bouche du fourreau du sabre k ; ("pt", (x, y, z)) point du
# bassin (px). Une clé = (tick, cible, rotation du bras autour de son axe (yRot)).

def KEYS_ITTORYU_DRAW():
    return {
        "torso": [(0, (0, 0, 0)), (3, (0.46, -0.52, 0.04)), (7, (0.34, -0.30, 0.02)), (10, (0.08, 0.06, 0)), (14, (0, 0, 0))],
        "head": [(0, (0, 0)), (3, (0.38, 0.10)), (8, (0.20, 0.05)), (11, (0, 0)), (14, (0, 0))],
        "rhand": [(0, ("ang", REST), 0.0), (3, ("grip", 0), -0.3), (7, ("grip", 0), -0.1), (10, ("ang", (-1.55, 0.25, 0.10)), 0.25),
                  (14, ("ang", STANCE_R), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (2, ("koiguchi", 0), 0.2), (7, ("koiguchi", 0), 0.2), (10, ("ang", (-0.10, 0, -0.12)), 0.0),
                  (14, ("ang", REST), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 0.0, 0.0), (3, SLIDE, RHAND, 0.0, 0.0), (7, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (11, SLIDE, RHAND, 1.0, 1.0), (14, SLIDE, RHAND, 1.0, 1.0)]},
        "design": 14,
    }


def KEYS_ITTORYU_SHEATHE():
    return {
        "torso": [(0, (0, 0, 0)), (4, (0.22, -0.30, 0.02)), (12, (0.46, -0.52, 0.04)), (14, (0.30, -0.30, 0.02)), (16, (0, 0, 0))],
        "head": [(0, (0, 0)), (5, (0.36, 0.10)), (12, (0.30, 0.08)), (16, (0, 0))],
        "rhand": [(0, ("ang", STANCE_R), 0.0), (2, ("ang", (-1.2, 0.3, 0.1)), 0.2), (5, ("grip", 0), -0.1), (12, ("grip", 0), -0.3),
                  (13, ("grip", 0), -0.3), (16, ("ang", REST), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (4, ("koiguchi", 0), 0.2), (13, ("koiguchi", 0), 0.2), (16, ("ang", REST), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 1.0, 1.0), (2, SLIDE, RHAND, 1.0, 1.0), (5, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (12, SLIDE, RHAND, 0.0, 0.0), (16, SLIDE, RHAND, 0.0, 0.0)]},
        "clicks": [12],
        "design": 16,
    }


def KEYS_NITORYU_DRAW():
    return {
        "torso": [(0, (0, 0, 0)), (3, (0.46, -0.52, 0.04)), (7, (0.36, -0.20, 0.02)), (10, (0.34, 0.18, -0.02)),
                  (14, (0.12, 0.20, 0)), (20, (0, 0, 0))],
        "head": [(0, (0, 0)), (3, (0.38, 0.10)), (9, (0.30, -0.05)), (14, (0.05, 0)), (20, (0, 0))],
        "rhand": [(0, ("ang", REST), 0.0), (3, ("grip", 0), -0.3), (7, ("grip", 0), -0.1), (10, ("ang", (-1.5, 0.45, 0.15)), 0.3),
                  (15, ("ang", (-0.7, 0.2, 0.05)), 0.1), (20, ("ang", STANCE_R), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (2, ("koiguchi", 0), 0.2), (6, ("koiguchi", 0), 0.2), (8, ("grip", 1), 0.0),
                  (13, ("grip", 1), 0.0), (16, ("ang", (-1.2, -0.3, -0.15)), -0.2), (20, ("ang", STANCE_L), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 0.0, 0.0), (3, SLIDE, RHAND, 0.0, 0.0), (7, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (11, SLIDE, RHAND, 1.0, 1.0), (20, SLIDE, RHAND, 1.0, 1.0)],
                   1: [(0, SLIDE, LHAND, 0.0, 0.0), (8, SLIDE, LHAND, 0.0, 0.0), (13, SLIDE, LHAND, 0.0, 1.0, 5.0),
                       (17, SLIDE, LHAND, 1.0, 1.0), (20, SLIDE, LHAND, 1.0, 1.0)]},
        "design": 20,
    }


def KEYS_NITORYU_SHEATHE():
    return {
        "torso": [(0, (0, 0, 0)), (4, (0.22, -0.30, 0.02)), (11, (0.46, -0.52, 0.04)), (14, (0.30, 0.10, 0)),
                  (18, (0.34, 0.16, -0.02)), (22, (0, 0, 0))],
        "head": [(0, (0, 0)), (5, (0.36, 0.10)), (11, (0.30, 0.08)), (16, (0.32, -0.05)), (22, (0, 0))],
        "rhand": [(0, ("ang", STANCE_R), 0.0), (2, ("ang", (-1.2, 0.3, 0.1)), 0.2), (5, ("grip", 0), -0.1), (11, ("grip", 0), -0.3),
                  (12, ("grip", 0), -0.3), (15, ("ang", REST), 0.0), (22, ("ang", REST), 0.0)],
        "lhand": [(0, ("ang", STANCE_L), 0.0), (4, ("koiguchi", 0), 0.2), (12, ("koiguchi", 0), 0.2), (14, ("ang", (-0.9, -0.2, -0.1)), 0.0),
                  (16, ("grip", 1), 0.0), (19, ("grip", 1), 0.0), (22, ("ang", REST), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 1.0, 1.0), (2, SLIDE, RHAND, 1.0, 1.0), (5, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (11, SLIDE, RHAND, 0.0, 0.0), (22, SLIDE, RHAND, 0.0, 0.0)],
                   1: [(0, SLIDE, LHAND, 1.0, 1.0), (12, SLIDE, LHAND, 1.0, 1.0), (15, SLIDE, LHAND, 0.0, 1.0, 5.0),
                       (19, SLIDE, LHAND, 0.0, 0.0), (22, SLIDE, LHAND, 0.0, 0.0)]},
        "clicks": [11, 19],
        "design": 22,
    }


def KEYS_SANTORYU_DRAW():
    return {
        "torso": [(0, (0, 0, 0)), (3, (0.46, -0.52, 0.04)), (7, (0.30, -0.30, 0.02)), (11, (0.05, -0.05, 0)),
                  (15, (0.46, -0.50, 0.04)), (19, (0.34, -0.10, 0.02)), (22, (0.34, 0.18, -0.02)), (25, (0.12, 0.15, 0)),
                  (30, (0, 0, 0))],
        "head": [(0, (0, 0)), (3, (0.38, 0.10)), (8, (0.20, 0.05)), (12, (-0.05, 0)), (15, (0.20, 0.05)), (22, (0.10, -0.05)),
                 (30, (0, 0))],
        "rhand": [(0, ("ang", REST), 0.0), (3, ("grip", 2), -0.3), (7, ("grip", 2), -0.1), (10, ("ang", (-1.75, 0.55, 0.25)), 0.3),
                  (12, ("mouth_grip", 2), 0.4), (13, ("mouth_grip", 2), 0.4), (15, ("grip", 0), -0.3), (19, ("grip", 0), -0.1),
                  (22, ("ang", (-1.5, 0.45, 0.15)), 0.3), (26, ("ang", (-0.7, 0.2, 0.05)), 0.1), (30, ("ang", STANCE_R), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (2, ("koiguchi", 2), 0.2), (7, ("koiguchi", 2), 0.2), (10, ("ang", REST), 0.0),
                  (14, ("koiguchi", 0), 0.2), (18, ("koiguchi", 0), 0.2), (20, ("grip", 1), 0.0), (24, ("grip", 1), 0.0),
                  (27, ("ang", (-1.2, -0.3, -0.15)), -0.2), (30, ("ang", STANCE_L), 0.0)],
        "swords": {2: [(0, SLIDE, RHAND, 0.0, 0.0), (3, SLIDE, RHAND, 0.0, 0.0), (7, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (10, SLIDE, RHAND, 1.0, 1.0), (10.01, RHAND, MOUTH, 0.0, 1.0), (12.5, RHAND, MOUTH, 1.0, 1.0),
                       (30, RHAND, MOUTH, 1.0, 1.0)],
                   0: [(0, SLIDE, RHAND, 0.0, 0.0), (15, SLIDE, RHAND, 0.0, 0.0), (19, SLIDE, RHAND, 0.0, 1.0, 6.0),
                       (23, SLIDE, RHAND, 1.0, 1.0), (30, SLIDE, RHAND, 1.0, 1.0)],
                   1: [(0, SLIDE, LHAND, 0.0, 0.0), (20, SLIDE, LHAND, 0.0, 0.0), (24, SLIDE, LHAND, 0.0, 1.0, 5.0),
                       (27, SLIDE, LHAND, 1.0, 1.0), (30, SLIDE, LHAND, 1.0, 1.0)]},
        "design": 30,
    }


def KEYS_SANTORYU_SHEATHE():
    """Le sabre de la bouche part EN PREMIER : la main droite confie d'abord son sabre à la main gauche (qui en tient
    alors deux), prend le sabre de la bouche et le range ; puis elle reprend son sabre et le range ; la main gauche range
    le sien en dernier."""
    return {
        "torso": [(0, (0, 0, 0)), (5, (0.10, -0.10, 0)), (9, (0.10, -0.15, 0)), (12, (0.30, -0.35, 0.02)), (16, (0.46, -0.52, 0.04)),
                  (19, (0.20, -0.20, 0.02)), (22, (0.30, -0.35, 0.02)), (26, (0.46, -0.52, 0.04)), (29, (0.30, 0.10, 0)),
                  (32, (0.34, 0.16, -0.02)), (34, (0, 0, 0))],
        "head": [(0, (0, 0)), (8, (-0.05, 0.0)), (12, (0.30, 0.08)), (17, (0.20, 0)), (22, (0.32, 0.08)), (28, (0.30, -0.05)),
                 (34, (0, 0))],
        "rhand": [(0, ("ang", STANCE_R), 0.0), (3, ("lhand2_grip", 0), 0.3), (5, ("lhand2_grip", 0), 0.3), (7, ("mouth_grip", 2), 0.4),
                  (9, ("mouth_grip", 2), 0.4), (11, ("ang", (-1.2, 0.3, 0.1)), 0.2), (12.5, ("grip", 2), -0.1), (16, ("grip", 2), -0.3),
                  (18, ("lhand2_grip", 0), 0.3), (19, ("lhand2_grip", 0), 0.3), (21, ("ang", (-1.2, 0.3, 0.1)), 0.2),
                  (22.5, ("grip", 0), -0.1), (26, ("grip", 0), -0.3), (27, ("grip", 0), -0.3), (30, ("ang", REST), 0.0),
                  (34, ("ang", REST), 0.0)],
        "lhand": [(0, ("ang", STANCE_L), 0.0), (3, ("pt", (1.2, 8.4, -6.4)), -0.3), (19, ("pt", (1.2, 8.4, -6.4)), -0.3),
                  (22, ("koiguchi", 0), 0.2), (26, ("koiguchi", 0), 0.2), (28, ("ang", (-0.9, -0.2, -0.1)), 0.0),
                  (29.5, ("grip", 1), 0.0), (32, ("grip", 1), 0.0), (34, ("ang", REST), 0.0)],
        "swords": {0: [(0, RHAND, LHAND2, 0.0, 1.0), (2, RHAND, LHAND2, 0.0, 1.0), (5, RHAND, LHAND2, 1.0, 1.0),
                       (18, RHAND, LHAND2, 1.0, 1.0), (18.01, LHAND2, RHAND, 0.0, 1.0), (19.5, LHAND2, RHAND, 1.0, 1.0),
                       (19.51, SLIDE, RHAND, 1.0, 1.0), (22.5, SLIDE, RHAND, 0.0, 1.0, 6.0), (26, SLIDE, RHAND, 0.0, 0.0),
                       (34, SLIDE, RHAND, 0.0, 0.0)],
                   2: [(0, MOUTH, RHAND, 0.0, 1.0), (7, MOUTH, RHAND, 0.0, 1.0), (9, MOUTH, RHAND, 1.0, 1.0),
                       (9.01, SLIDE, RHAND, 1.0, 1.0), (12.5, SLIDE, RHAND, 0.0, 1.0, 6.0), (16, SLIDE, RHAND, 0.0, 0.0),
                       (34, SLIDE, RHAND, 0.0, 0.0)],
                   1: [(0, SLIDE, LHAND, 1.0, 1.0), (27, SLIDE, LHAND, 1.0, 1.0), (29.5, SLIDE, LHAND, 0.0, 1.0, 5.0),
                       (32, SLIDE, LHAND, 0.0, 0.0), (34, SLIDE, LHAND, 0.0, 0.0)]},
        "clicks": [16, 26, 32],
        "design": 34,
    }


def KEYS_BACK_DRAW():
    """Arme portée dans le dos (Yoru…) : la main droite passe au-dessus de l'épaule, soulève l'arme et la ramène devant."""
    return {
        "torso": [(0, (0, 0, 0)), (4, (-0.10, -0.25, 0.05)), (8, (0.05, -0.15, 0)), (11, (0.18, 0.10, 0)), (14, (0, 0, 0))],
        "head": [(0, (0, 0)), (4, (-0.15, -0.1)), (10, (0.05, 0)), (14, (0, 0))],
        "rhand": [(0, ("ang", REST), 0.0), (4, ("grip", 0), 0.6), (7, ("grip", 0), 0.6), (10, ("ang", (-2.4, 0.3, 0.3)), 0.4),
                  (14, ("ang", STANCE_R), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (14, ("ang", REST), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 0.0, 0.0), (4, SLIDE, RHAND, 0.0, 0.0), (7, SLIDE, RHAND, 0.0, 0.30),
                       (11, SLIDE, RHAND, 1.0, 0.30), (14, SLIDE, RHAND, 1.0, 0.30)]},
        "design": 14,
    }


def KEYS_BACK_SHEATHE():
    return {
        "torso": [(0, (0, 0, 0)), (4, (0.10, 0.08, 0)), (9, (-0.10, -0.25, 0.05)), (13, (-0.05, -0.20, 0.04)), (16, (0, 0, 0))],
        "head": [(0, (0, 0)), (8, (-0.15, -0.1)), (16, (0, 0))],
        "rhand": [(0, ("ang", STANCE_R), 0.0), (4, ("ang", (-2.4, 0.3, 0.3)), 0.4), (8, ("grip", 0), 0.6), (12, ("grip", 0), 0.6),
                  (16, ("ang", REST), 0.0)],
        "lhand": [(0, ("ang", REST), 0.0), (16, ("ang", REST), 0.0)],
        "swords": {0: [(0, SLIDE, RHAND, 1.0, 0.30), (4, SLIDE, RHAND, 1.0, 0.30), (8, SLIDE, RHAND, 0.0, 0.30),
                       (12, SLIDE, RHAND, 0.0, 0.0), (16, SLIDE, RHAND, 0.0, 0.0)]},
        "clicks": [12],
        "design": 16,
    }


ANIMS = [  # nom Java, durée (SwordTimings), clés, type de port, nombre de sabres
    ("ITTORYU_DRAW", T["DRAW_ITTORYU"], KEYS_ITTORYU_DRAW, "katana", 1),
    ("ITTORYU_SHEATHE", T["SHEATHE_ITTORYU"], KEYS_ITTORYU_SHEATHE, "katana", 1),
    ("NITORYU_DRAW", T["DRAW_NITORYU"], KEYS_NITORYU_DRAW, "katana", 2),
    ("NITORYU_SHEATHE", T["SHEATHE_NITORYU"], KEYS_NITORYU_SHEATHE, "katana", 2),
    ("SANTORYU_DRAW", T["DRAW_SANTORYU"], KEYS_SANTORYU_DRAW, "katana", 3),
    ("SANTORYU_SHEATHE", T["SHEATHE_SANTORYU"], KEYS_SANTORYU_SHEATHE, "katana", 3),
    ("BACK_DRAW", T["DRAW_ITTORYU"], KEYS_BACK_DRAW, "back", 1),
    ("BACK_SHEATHE", T["SHEATHE_ITTORYU"], KEYS_BACK_SHEATHE, "back", 1),
]


def retime(keys, dur):
    """Les clés sont posées pour la durée « design » : on les étire si SwordTimings change."""
    k = dur / keys["design"]
    out = dict(keys)
    for name in ("torso", "head"):
        out[name] = [(t * k, v) for t, v in keys[name]]
    for name in ("rhand", "lhand"):
        out[name] = [(t * k, c, y) for t, c, y in keys[name]]
    out["swords"] = {s: [(t * k,) + tuple(r) for t, *r in ks] for s, ks in keys["swords"].items()}
    out["clicks"] = [int(round(c * k)) for c in keys.get("clicks", [])]
    return out


# --------------------------------------------------------------------------- cinématique inverse du bras

def solve_arm(Tm, left, target, y_pref, start):
    h = H_LEFT if left else H_RIGHT
    th = np.array(start, dtype=np.float64)

    def resid(v):
        p = hand_point(Tm, left, v)
        return np.concatenate([p - target, [0.35 * (v[1] - y_pref), 0.25 * v[2]]])

    for _ in range(40):
        r = resid(th)
        J = np.zeros((len(r), 3))
        for i in range(3):
            d = np.zeros(3)
            d[i] = 1e-4
            J[:, i] = (resid(th + d) - r) / 1e-4
        step = np.linalg.lstsq(J.T @ J + 1e-3 * np.eye(3), -J.T @ r, rcond=None)[0]
        th = th + np.clip(step, -0.4, 0.4)
        if np.linalg.norm(step) < 1e-6:
            break
    err = np.linalg.norm(hand_point(Tm, left, th) - target)
    _ = h
    return th, err


def pulled(S, a, p):
    """Fourreau reculé de p px le long de son axe (la main gauche le tire vers l'arrière : saya-biki)."""
    axis = S[:3, :3] @ a["eA"]
    axis = axis / np.linalg.norm(axis)
    return sg.m4(None, axis * p) @ S


def run_anim(name, dur, keys, kind, n_swords):
    keys = retime(keys(), dur)
    sids = REF[kind][:n_swords] if kind == "katana" else REF["back"]
    # sabre k (ordre tenu) -> place sur la ceinture : le k-ième sabre équipé (1 sabre : place 0 ; etc.)
    an = {k: A[sids[k] if k < len(sids) else sids[0]] for k in range(3)}
    pr = {k: PROFILES[sids[k] if k < len(sids) else sids[0]] for k in range(3)}
    S0 = {k: sheath_of(kind, k, an[k], pr[k]) for k in range(3)}
    rows, frames = [], []
    prev = None
    worst = 0.0
    for i in range(int(dur) + 1):
        t = float(i)
        key_torso = np.array(sample_track(keys["torso"], t))
        hx, hy = sample_track(keys["head"], t)
        sw = {k: sword_state(keys["swords"][k], t) for k in keys["swords"]}
        S = {k: pulled(S0[k], an[k], sw[k][4]) if k in sw else S0[k] for k in range(3)}

        def context(par):
            Tm = torso_matrix(*par[0:3])
            ctx = {"torso": Tm, "head": head_matrix(Tm, hx, hy)}
            ctx["larm"] = arm_matrix(Tm, True, par[6:9])
            ctx["rarm"] = arm_matrix(Tm, False, par[3:6])
            return ctx

        def resolve(spec, left, ctx):
            kind_, arg = spec
            Tm = ctx["torso"]
            if kind_ == "ang":
                return hand_point(Tm, left, arg)
            if kind_ == "pt":
                return np.array(arg)
            k = arg
            a = an[k]
            f = sw[k][3] if k in sw else 0.0
            if kind_ == "grip":
                return sg.apply(slide_matrix(S[k], a, f), a["grip"])
            if kind_ == "koiguchi":
                return sg.apply(S[k], a["O"] + np.array([0.6, -0.9, -0.9]))
            if kind_ == "mouth_grip":
                return sg.apply(carrier_matrix(MOUTH, ctx, a, 1.0, S[k]), a["grip"])
            if kind_ == "lhand2_grip":
                return sg.apply(carrier_matrix(LHAND2, ctx, a, 1.0, S[k]), a["grip"])
            raise ValueError(kind_)

        def hand_target(track, left, ctx):
            ks = keys[track]
            if t <= ks[0][0]:
                return resolve(ks[0][1], left, ctx), ks[0][2]
            for (t0, c0, y0), (t1, c1, y1) in zip(ks, ks[1:]):
                if t0 <= t <= t1:
                    k = smooth((t - t0) / max(1e-9, t1 - t0))
                    p0, p1 = resolve(c0, left, ctx), resolve(c1, left, ctx)
                    # trajet sur la sphère de l'épaule (direction interpolée, distance en ligne) : la main reste à portée
                    sh = sg.apply(ctx["torso"], sg.LEFT_ARM_PIVOT if left else sg.RIGHT_ARM_PIVOT)
                    d0, d1 = p0 - sh, p1 - sh
                    r0, r1 = np.linalg.norm(d0), np.linalg.norm(d1)
                    u0, u1 = d0 / r0, d1 / r1
                    om = math.acos(max(-1.0, min(1.0, float(np.dot(u0, u1)))))
                    if om < 1e-4:
                        u = u0 + (u1 - u0) * k
                    else:
                        u = (math.sin((1 - k) * om) * u0 + math.sin(k * om) * u1) / math.sin(om)
                    return sh + u * (r0 + (r1 - r0) * k), y0 + (y1 - y0) * k
            return resolve(ks[-1][1], left, ctx), ks[-1][2]

        def resid(par):
            ctx = context(par)
            out = []
            for left, track, sl in ((True, "lhand", slice(6, 9)), (False, "rhand", slice(3, 6))):
                tgt, ypref = hand_target(track, left, ctx)
                out += list(hand_point(ctx["torso"], left, par[sl]) - tgt)
                out += [0.35 * (par[sl][1] - ypref), 0.25 * par[sl][2]]
            out += list(1.6 * (par[0:3] - key_torso))
            return np.array(out)

        par = np.concatenate([key_torso, np.zeros(6)]) if prev is None else prev.copy()
        par[0:3] = key_torso if prev is None else par[0:3]
        for _ in range(60):
            r = resid(par)
            J = np.zeros((len(r), 9))
            for j in range(9):
                d = np.zeros(9)
                d[j] = 1e-4
                J[:, j] = (resid(par + d) - r) / 1e-4
            step = np.linalg.solve(J.T @ J + 1e-3 * np.eye(9), -J.T @ r)
            par = par + np.clip(step, -0.3, 0.3)
            if np.linalg.norm(step) < 1e-6:
                break
        prev = par
        ctx = context(par)
        for left, track, sl in ((True, "lhand", slice(6, 9)), (False, "rhand", slice(3, 6))):
            tgt, _y = hand_target(track, left, ctx)
            err = np.linalg.norm(hand_point(ctx["torso"], left, par[sl]) - tgt)
            worst = max(worst, err)
            if err > 0.8:
                print("   %s tick %d main %s : cible à %.2f px" % (name, i, "gauche" if left else "droite", err))
        poses = {}
        for k in range(3):
            if k not in sw:
                continue
            a_, b_, w, f, _p = sw[k]
            Ma = carrier_matrix(a_, ctx, an[k], f, S[k])
            Mb = carrier_matrix(b_, ctx, an[k], f, S[k])
            poses[k] = blend_pose(Ma, Mb, w, pivot_of(b_, an[k]))
        le, tw, ro = par[0:3]
        row = [le, tw, ro, hx, hy] + list(par[3:6]) + list(par[6:9])
        for k in range(3):
            row += list(sw[k]) if k in sw else [SLIDE, SLIDE, 0.0, 0.0, 0.0]
        rows.append(row)
        frames.append({"Tm": ctx["torso"], "head": ctx["head"], "rarm": par[3:6], "larm": par[6:9], "poses": poses,
                       "S": S, "an": an, "sids": sids, "n": n_swords})
    print("%-17s %2d ticks  écart main/poignée max %.2f px  claquements %s" % (name, dur, worst, keys.get("clicks", [])))
    return rows, frames, keys.get("clicks", [])


# --------------------------------------------------------------------------- Java

def fmt(v):
    s = ("%.4f" % v).rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    return s + "F"


def write_java(results):
    out = []
    out.append("package minepiece.noah.sword;\n")
    out.append("/**")
    out.append(" * Dégainage et rangement des sabres, tick par tick (GÉNÉRÉ par tools/blender/make_sword_anims.py : ne pas")
    out.append(" * modifier à la main ; les clés sont dans le script, les durées dans SwordTimings).")
    out.append(" *")
    out.append(" * Une ligne par tick (0 .. durée inclus), " + str(ROW) + " nombres :")
    out.append(" *   torse (penché, tourné, incliné ; radians, autour de la taille (0, 12, 0)), tête (x, y),")
    out.append(" *   bras droit (x, y, z), bras gauche (x, y, z) dans le repère du torse,")
    out.append(" *   puis pour les sabres tenus 0 (main droite), 1 (main gauche), 2 (bouche) : pose a, pose b, mélange w,")
    out.append(" *   sortie f (fraction de la lame hors du fourreau), recul p du")
    out.append(" *   fourreau (px vers l'arrière, la main gauche le tire : saya-biki). Poses : 0 fourreau, 1 main droite, 2 main gauche,")
    out.append(" *   3 bouche, 4 2e sabre de la main gauche. CLICKS : ticks où une garde rejoint son fourreau (claquement).")
    out.append(" */")
    out.append("public final class SwordMoves {")
    out.append("\tprivate SwordMoves() {}\n")
    out.append("\tpublic static final int ROW = %d;" % ROW)
    out.append("\tpublic static final int SLIDE = 0, RHAND = 1, LHAND = 2, MOUTH = 3, LHAND2 = 4;")
    out.append("\t/** 2e sabre tenu dans la main gauche : décalage (px) et rotation autour de l'axe du bras. */")
    out.append("\tpublic static final float LHAND2_X = %s, LHAND2_Y = %s, LHAND2_Z = %s, LHAND2_ROT_Y = %s;" % (
        fmt(LHAND2_OFF[0]), fmt(LHAND2_OFF[1]), fmt(LHAND2_OFF[2]), fmt(LHAND2_ROT_Y)))
    out.append("")
    out.append("\tpublic record Anim(int ticks, float[] data, int[] clicks) {")
    out.append("\t\tpublic float get(int tick, int index) {")
    out.append("\t\t\treturn this.data[Math.max(0, Math.min(this.ticks, tick)) * ROW + index];")
    out.append("\t\t}")
    out.append("\t}\n")
    for name, (rows, _frames, clicks) in results.items():
        flat = [fmt(v) for r in rows for v in r]
        lines = []
        for i in range(0, len(flat), ROW):
            lines.append("\t\t\t" + ", ".join(flat[i:i + ROW]) + ",")
        out.append("\tpublic static final Anim %s = new Anim(%d, new float[] {" % (name, len(rows) - 1))
        out += lines
        out.append("\t\t}, new int[] {%s});" % ", ".join(str(c) for c in clicks))
    out.append("}")
    with open(MOVES_JAVA, "w", encoding="utf-8") as fh:
        fh.write("\n".join(out) + "\n")


ROW = 5 + 6 + 15


# --------------------------------------------------------------------------- Blender : scène animée + planches

PLAYER = [("head", (0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0), (32, 0)),
          ("body", (0, 0, 0), (-4, 0, -2), (8, 12, 4), (16, 16), (16, 32)),
          ("right_arm", (-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16), (40, 32)),
          ("left_arm", (5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48), (48, 48)),
          ("right_leg", (-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16), (0, 32)),
          ("left_leg", (1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48), (0, 48))]
SKIN = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "annexe", "pirate_0.png")
MC_BL = np.array([[1 / 16, 0, 0, 0], [0, 0, 1 / 16, 0], [0, -1 / 16, 0, 1.5], [0, 0, 0, 1]])


def to_bl(M):
    return Matrix([list(r) for r in (MC_BL @ M)])


def part_object(name, origin, size, uv, uv2):
    """Une pièce du joueur, sommets dans son repère (px), placée ensuite par matrix_world."""
    parts = [(name, (0, 0, 0), (0, 0, 0), [rs.GCube(name, origin, size, uv), rs.GCube(name + "_2", origin, size, uv2, 0.25)], None)]
    obj = rs.build_object(parts, 64, 64, SKIN, "p_" + name, {})
    # build_object applique MODEL_TO_BL aux sommets : on les ramène en px pour animer l'objet entier
    inv = me.MODEL_TO_BL.inverted()
    for v in obj.data.vertices:
        v.co = (inv @ v.co.to_4d()).xyz
    return obj


def faces_object(name, faces, tex):
    verts, polys, uvs = [], [], []
    for _n, vs in faces:
        idx = []
        for p, uv in vs:
            verts.append(tuple(float(c) for c in p))
            uvs.append((uv[0], 1.0 - uv[1]))
            idx.append(len(verts) - 1)
        polys.append(idx)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata(verts, [], polys)
    uvl = mesh.uv_layers.new(name="UV")
    for poly in mesh.polygons:
        for li in poly.loop_indices:
            uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    mat = bpy.data.materials.new(name + "_mat")
    mat.use_nodes = True
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    tx = mat.node_tree.nodes.new("ShaderNodeTexImage")
    tx.image = bpy.data.images.load(tex, check_existing=True)
    tx.interpolation = "Closest"
    mat.node_tree.links.new(tx.outputs["Color"], bsdf.inputs["Base Color"])
    obj.data.materials.append(mat)
    return obj


def read_quads(path):
    import struct
    with open(path, "rb") as fh:
        data = fh.read()
    n = struct.unpack(">i", data[:4])[0]
    faces, off = [], 4
    for _ in range(n):
        nn = struct.unpack(">3f", data[off:off + 12]); off += 12
        vs = []
        for _k in range(4):
            x, y, z, u, v = struct.unpack(">5f", data[off:off + 20]); off += 20
            vs.append(((x, y, z), (u, v)))
        faces.append((nn, vs))
    return faces


def item_object(sid):
    import mcmodel
    obj, _m = mcmodel.import_json(os.path.join(sg.ITEM_MODELS, sid + ".json"),
                                  os.path.join(sg.CLIENT_ASSETS, "textures", "item", sid + ".png"), "item_" + sid)
    back = Matrix(((16, 0, 0, 0), (0, 0, 16, 0), (0, -16, 0, 0), (0, 0, 0, 1)))
    obj.data.transform(back)
    return obj


def key_matrix(obj, M, frame):
    obj.matrix_world = to_bl(M)
    obj.keyframe_insert("location", frame=frame)
    obj.keyframe_insert("rotation_quaternion", frame=frame)
    obj.keyframe_insert("scale", frame=frame)


def scene_for(name, frames, kind):
    sc = rs.setup_scene()
    objs = {}
    for pname, pivot, origin, size, uv, uv2 in PLAYER:
        o = part_object(pname, origin, size, uv, uv2)
        o.rotation_mode = "QUATERNION"
        objs[pname] = o
    belt = None
    if kind == "katana":
        import make_sword_gear as gear   # (son main() ne tourne qu'en script)
        belt_tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", "sword_belt.png")
        root, cubes = gear.belt_parts(BELT["belt"])
        me.pack(cubes, 64)
        belt = me.build_blender(root, 64, 16, belt_tex, "belt")
    f0 = frames[0]
    sids = f0["sids"]
    saya, swords = {}, {}
    for k in range(f0["n"]):
        sid = sids[k] if k < len(sids) else sids[0]
        if kind == "katana":
            q = os.path.join(sg.CLIENT_ASSETS, "models", "sword", sid + "_scabbard.quads")
            tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", sid + "_scabbard.png")
            saya[k] = faces_object("saya_%d" % k, read_quads(q), tex)
            saya[k].rotation_mode = "QUATERNION"
        swords[k] = item_object(sid)
        swords[k].rotation_mode = "QUATERNION"
    for i, fr in enumerate(frames):
        Tm = fr["Tm"]
        key_matrix(objs["body"], Tm, i)
        key_matrix(objs["head"], fr["head"], i)
        key_matrix(objs["right_arm"], sg.m4() @ Tm @ sg.part_matrix(sg.RIGHT_ARM_PIVOT, fr["rarm"]), i)
        key_matrix(objs["left_arm"], Tm @ sg.part_matrix(sg.LEFT_ARM_PIVOT, fr["larm"]), i)
        key_matrix(objs["right_leg"], sg.m4(None, [-1.9, 12, 0]), i)
        key_matrix(objs["left_leg"], sg.m4(None, [1.9, 12, 0]), i)
        for k, M in fr["poses"].items():
            if k in swords:
                key_matrix(swords[k], M, i)
        for k, o in saya.items():
            key_matrix(o, fr["S"][k], i)
    sc.frame_start, sc.frame_end = 0, len(frames) - 1
    sc.render.fps = 20
    return sc, objs


def render_sheet(name, frames, kind, sc):
    picks = sorted(set(int(round(x)) for x in np.linspace(0, len(frames) - 1, 6)))
    views = [("trois_quarts", (2.3, -2.4, 1.7)), ("gauche", (3.3, 0.0, 1.1))]
    paths = []
    for vname, loc in views:
        cam = rs.camera("cam_" + vname, loc, (0, 0, 0.95), ortho=2.9)
        row = []
        for fr in picks:
            sc.frame_set(fr)
            p = os.path.join(OUT, "frames", "%s_%s_%02d.png" % (name.lower(), vname, fr))
            os.makedirs(os.path.dirname(p), exist_ok=True)
            rs.render(sc, cam, p, 360, 440)
            row.append(p)
        rp = os.path.join(OUT, "frames", "%s_%s.png" % (name.lower(), vname))
        rs.sheet(row, rp)
        paths.append(rp)
    # deux rangées l'une sous l'autre
    imgs = [rs.load_rgba(p) for p in paths]
    W = max(a.shape[1] for a in imgs)
    stack = np.concatenate([np.pad(a, ((0, 0), (0, W - a.shape[1]), (0, 0))) for a in imgs[::-1]], axis=0)
    rs.write_rgba(stack, os.path.join(OUT, "%s_planche.png" % name.lower()))


def main():
    results = {}
    for name, dur, keys, kind, n in ANIMS:
        results[name] = run_anim(name, dur, keys, kind, n)
    write_java(results)
    print("écrit", MOVES_JAVA)
    for name, dur, keys, kind, n in ANIMS:
        rows, frames, clicks = results[name]
        sc, _objs = scene_for(name, frames, kind)
        bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, name.lower() + ".blend"))
        if RENDER:
            render_sheet(name, frames, kind, sc)


if __name__ == "__main__":
    main()
