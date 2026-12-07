"""Neko Neko no Mi, modèle Léopard (Rob Lucci), forme hybride : V « Sai Dai Rin : Rokuōgan », cinématique faite dans Blender.

Référence : l'anime (Lucci contre Luffy, Enies Lobby). En fente avant, Lucci enroule sa queue autour de la taille de
l'adversaire, le soulève du sol jusque devant lui, pose ses deux poings sur son torse et lâche le Rokuōgan (l'onde de choc
traverse le corps). Déroulé (ticks, 20 par seconde) :
   0- 6  il plonge en fente avant ; la queue s'allonge et file au ras du sol, contourne sa jambe droite, vers l'ennemi
      6  la queue saisit la cible ; jusqu'au tick 10 elle la tire à 2,25 blocs devant lui
   6-17  la queue s'enroule deux fois autour de sa taille
  18-34  il la soulève : elle monte jusqu'à près d'un bloc du sol, devant lui
  34-42  il tend les bras : les deux poings se posent sur son torse (contact au tick 42)
  42-50  tension (gros plan du visage jusqu’au tick 48), petit recul des poings, puis l’élan (plan large)
     50  Rokuōgan : l'onde part, la cible est projetée
  51-60  la queue relâche et se rétracte ; il se redresse (fin au tick 80)

Le modèle n'est pas touché (neko_hybrid.bbmodel, fait par tools/neko/MakeNekoHybrid.java) : on l'anime ici (cinématique
inverse des bras et des jambes, clés du buste, des oreilles, de la mâchoire et des doigts), puis on écrit les valeurs
Blockbench de chaque os, tick par tick. La queue du modèle n'a que 10 segments (1,7 bloc) : pendant la technique elle est
cachée et remplacée par une longue queue (jusqu'à 10 blocs), posée sur un chemin qui va de sa base jusqu'autour de la
taille de la cible. Le jeu refait ce chemin à chaque image autour de la VRAIE cible (minepiece.noah.client.neko.NekoTail :
même calcul que tail_path / tail_points ci-dessous) et la dessine en petits cubes à la texture de la queue.

Lancer :  blender -b --factory-startup --python tools/blender/make_neko_rokuogan.py [-- --no-render]
Produit :
  tools/neko/blender/rokuogan_hybride.txt    valeurs Blockbench des os par tick (lues par tools/neko/NekoAttackAnims.java,
                                             qui en fait l'animation « rokuogan » du .bbmodel de l'hybride)
  src/client/resources/assets/minepiece/neko/rokuogan_hybride.json   queue du modèle par tick (raccord de la longue queue)
                                             et caméra de la cinématique (position, point visé, champ de vision)
  src/main/java/minepiece/noah/ability/neko/NekoRokuogan.java   (GÉNÉRÉ) instants et centre de la cible tenue, par tick
  tools/blender/out/neko/                    images (caméra de la cinématique, profil), rokuogan.blend
Repère des données : pixels du modèle (Blockbench : +X à droite de Lucci, +Y en haut, -Z devant), pieds de Lucci en 0.
"""
import json
import math
import os
import sys

import bpy
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import neko_rig as nr  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out", "neko")
os.makedirs(OUT, exist_ok=True)
BBMODEL = os.path.join(ROOT, "tools", "neko", "models", "neko_hybrid.bbmodel")
ANIM_TXT = os.path.join(ROOT, "tools", "neko", "blender", "rokuogan_hybride.txt")
CLIENT_JSON = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "neko", "rokuogan_hybride.json")
SERVER_JAVA = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "neko", "NekoRokuogan.java")
os.makedirs(os.path.dirname(ANIM_TXT), exist_ok=True)

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS

FPS = 20
LEN = 80
GRAB, PULLED, WRAPPED, LIFTED, CONTACT, BLAST, FREE = 6, 10, 18, 34, 42, 50, 64
TUBE_ON, TUBE_OFF = 3, 66   # longue queue affichée (la queue du modèle est cachée entre les deux)


def bl(p):
    """Point Blockbench (pixels) -> Blender (blocs)."""
    return nr.bl_point(np.array(p, dtype=float))


def bb(v):
    return np.array([v.x * 16.0, v.z * 16.0, -v.y * 16.0])


def smooth(x):
    x = max(0.0, min(1.0, x))
    return x * x * (3 - 2 * x)


def keys_at(keys, t):
    """Courbe d'Hermite par clés (tick, valeur) : tangentes de Catmull-Rom (non uniformes), nulles aux bouts et sur les
    paliers (deux clés égales : la valeur tient, sans dépassement)."""
    ts = [k[0] for k in keys]
    vs = [np.array(k[1], dtype=float) for k in keys]
    if t <= ts[0]:
        return vs[0].copy()
    if t >= ts[-1]:
        return vs[-1].copy()
    i = max(j for j in range(len(ts) - 1) if ts[j] <= t)

    def tan(j):
        if j == 0 or j == len(ts) - 1 or np.allclose(vs[j], vs[j - 1]) or np.allclose(vs[j], vs[j + 1]):
            return 0 * vs[j]
        return (vs[j + 1] - vs[j - 1]) / (ts[j + 1] - ts[j - 1])

    h = ts[i + 1] - ts[i]
    f = (t - ts[i]) / h
    f2, f3 = f * f, f * f * f
    return ((2 * f3 - 3 * f2 + 1) * vs[i] + (f3 - 2 * f2 + f) * h * tan(i) + (-2 * f3 + 3 * f2) * vs[i + 1]
            + (f3 - f2) * h * tan(i + 1))


def mirror(keys):
    return [(t, (-p[0], p[1], p[2])) for t, p in keys]


# ------------------------------------------------------------------ chorégraphie (pixels Blockbench, ticks)

# centre de la cible (zombie de 0,6 x 1,95 bloc : centre à 15,6 px au-dessus de ses pieds), démonstration à 4 blocs
TARGET = [
    (0, (0, 15.6, -64)), (GRAB, (0, 15.6, -64)), (PULLED, (0, 15.6, -36)), (WRAPPED, (0, 16.4, -36)),
    (LIFTED, (0, 29, -32.2)), (CONTACT, (0, 29, -32.2)), (46, (0, 29.6, -32.2)), (BLAST, (0, 29, -32.8)),
]
# poignets (pivot de la main) : bras au repos (cinématique inverse coupée), puis poings sur le torse
WRIST_R = [(LIFTED, (9, 24, -18)), (38, (6, 29, -22)), (CONTACT, (2.8, 30, -25.5)), (46, (2.8, 30.4, -23.5)),
           (BLAST, (2.8, 30, -26.5)), (54, (2.8, 30, -26)), (60, (8, 24, -18))]
ARM_IK = [(0, 0.0), (30, 0.0), (38, 1.0), (56, 1.0), (64, 0.0)]
ELBOW_R = (24, 18, -8)
# chevilles (pivot du pied) : fente avant (gauche devant, droite derrière), puis retour
REST_ANKLE = (5.83, 7.69, 1.05)
ANKLE_R = [(0, REST_ANKLE), (3, (6.2, 10, 4)), (6, (6.6, 7.69, 9.5)), (58, (6.6, 7.69, 9.5)), (64, (6.2, 9.5, 5)), (70, REST_ANKLE)]
ANKLE_L = [(0, (-5.83, 7.69, 1.05)), (2, (-6.2, 9.8, -3)), (5, (-6.8, 7.69, -8)), (60, (-6.8, 7.69, -8)), (66, (-6.2, 9.5, -3)),
           (72, (-5.83, 7.69, 1.05))]
KNEE_R = (6, 10, -40)

# clés du buste (valeurs Blockbench ajoutées au repos) : rx < 0 penché en avant ; ry > 0 tourné vers sa gauche
BODY = {
    "pelvis": {"rot": [(0, (0, 0, 0)), (6, (-4, 0, 0)), (WRAPPED, (-3, 0, 0)), (LIFTED, (0, 0, 0)), (CONTACT, (-3, 0, 0)), (BLAST, (-5, 0, 0)),
                       (58, (-3, 0, 0)), (74, (0, 0, 0))],
               "pos": [(0, (0, 0, 0)), (6, (0, -4, -1)), (WRAPPED, (0, -4, -1)), (LIFTED, (0, -3, 0)), (CONTACT, (0, -3.5, -1)),
                       (BLAST, (0, -4, -2.5)), (58, (0, -3.5, -1)), (74, (0, 0, 0))]},
    "torso": {"rot": [(0, (0, 0, 0)), (6, (-6, 0, 0)), (WRAPPED, (-4, 0, 0)), (LIFTED, (0, 0, 0)), (CONTACT, (-3, 0, 0)), (46, (-1, 0, 0)),
                      (BLAST, (-5, 0, 0)), (58, (-3, 0, 0)), (74, (0, 0, 0))]},
    "chest": {"rot": [(0, (0, 0, 0)), (6, (-4, -8, 0)), (WRAPPED, (-3, -4, 0)), (LIFTED, (0, 0, 0)), (CONTACT, (-2, 0, 0)), (46, (0, 0, 0)),
                      (BLAST, (-5, 0, 0)), (58, (-3, 0, 0)), (74, (0, 0, 0))]},
    "neck": {"rot": [(0, (0, 0, 0)), (6, (10, 0, 0)), (LIFTED, (6, 0, 0)), (CONTACT, (10, 0, 0)), (46, (14, 0, 0)), (BLAST, (8, 0, 0)), (74, (0, 0, 0))]},
    "head": {"rot": [(0, (0, 0, 0)), (6, (8, 4, 0)), (WRAPPED, (4, 0, 0)), (LIFTED, (2, 0, 0)), (CONTACT, (8, 0, 0)), (46, (12, 0, 0)),
                     (BLAST, (6, 0, 0)), (74, (0, 0, 0))]},
    "jaw": {"rot": [(0, (0, 0, 0)), (4, (-14, 0, 0)), (10, (-6, 0, 0)), (CONTACT, (-2, 0, 0)), (46, (-4, 0, 0)), (BLAST, (-30, 0, 0)),
                    (56, (-26, 0, 0)), (64, (-6, 0, 0)), (74, (0, 0, 0))]},
}
EARS = [(0, 0.0), (4, 24.0), (CONTACT, 20.0), (46, 28.0), (BLAST, 32.0), (62, 18.0), (76, 0.0)]
FIST = [(0, 0.0), (LIFTED, 0.2), (38, 1.0), (58, 1.0), (68, 0.0)]

# caméra de la cinématique : plans (coupes franches entre eux) ; dans un plan, de (position, point visé, champ de vision
# vertical) au début à ceux de la fin, en douceur
SHOTS = [
    # la queue part, saisit la cible et la tire (de derrière lui, trois quarts droit)
    (0, 9.99, ((64, 30, 44), (0, 18, -24), 58), ((52, 24, 28), (0, 16, -36), 54)),
    # gros plan de côté : la queue l'enroule
    (10, 17.99, ((-42, 24, -30), (0, 18, -36), 44), ((-36, 22, -28), (0, 18, -36), 40)),
    # contre-plongée de côté : il la soulève
    (18, 33.99, ((54, 4, -10), (0, 22, -32), 62), ((48, 8, -4), (0, 30, -30), 58)),
    # de profil, à hauteur des poings : ils se posent sur son torse
    (34, 41.99, ((44, 31, -20), (0, 31, -24), 46), ((38, 31, -24), (0, 31, -24), 40)),
    # gros plan du visage, d'en haut entre les bras levés de la cible (tension) ; coupé avant qu'il baisse la tête
    (42, 47.99, ((-6, 52, -30), (0, 37, -15), 48), ((-5, 50, -28), (0, 36, -16), 44)),
    # l'onde : plan large de côté (élan puis coup), la cible part
    (48, 61.99, ((84, 30, -26), (0, 28, -28), 60), ((90, 34, -40), (0, 28, -64), 64)),
    # retour derrière lui (le jeu reprend ensuite la vue du joueur)
    (62, 80, ((40, 44, 34), (0, 30, -24), 66), ((0, 48, 52), (0, 40, -40), 70)),
]


def cam_at(t, shots=None):
    shots = shots or SHOTS
    for t0, t1, a, b in shots:
        if t0 <= t <= t1:
            f = (t - t0) / (t1 - t0)
            f = 0.5 * (f + smooth(f))
            return (np.array(a[0]) + (np.array(b[0]) - np.array(a[0])) * f, np.array(a[1]) + (np.array(b[1]) - np.array(a[1])) * f,
                    a[2] + (b[2] - a[2]) * f)
    t0, t1, a, b = shots[-1]
    return np.array(b[0], dtype=float), np.array(b[1], dtype=float), b[2]


def cam_times(shots=None):
    """Instants des clés de caméra exportées : chaque tick, plus la fin de chaque plan (coupe franche)."""
    ts = set(range(0, LEN + 1))
    for t0, t1, a, b in shots or SHOTS:
        ts.add(t1)
    return sorted(ts)


def target_center(t):
    if t >= BLAST:
        d = (t - BLAST) / FPS
        return np.array(TARGET[-1][1], dtype=float) + np.array([0, 90 * d - 160 * d * d, -260 * d])
    return keys_at(TARGET, t)


def body_values(t):
    vals = {}
    for name, ch in BODY.items():
        r = keys_at(ch["rot"], t) if "rot" in ch else np.zeros(3)
        p = keys_at(ch["pos"], t) if "pos" in ch else np.zeros(3)
        vals[name] = [r[0], r[1], r[2], p[0], p[1], p[2], 1.0]
    e = float(keys_at(EARS, t))
    for sd in ("right_", "left_"):
        vals[sd + "ear"] = [e, 0, 0, 0, 0, 0, 1]
    k = float(keys_at(FIST, t))
    for s in (1, -1):
        sd = "right_" if s > 0 else "left_"
        for f in range(1, 5):
            vals[sd + "finger%d" % f] = [0, 0, -s * 70 * k, 0, 0, 0, 1]
            vals[sd + "finger%d_tip" % f] = [0, 0, -s * 75 * k, 0, 0, 0, 1]
        vals[sd + "thumb"] = [25 * k, 0, -s * 30 * k, 0, 0, 0, 1]
        vals[sd + "thumb_tip"] = [0, 0, -s * 30 * k, 0, 0, 0, 1]
    return vals


# ------------------------------------------------------------------ longue queue (même calcul que NekoTail.java)

N_TAIL = 56           # points (55 cubes)
PER = 8               # points de Catmull-Rom par intervalle de contrôle
# chemin de la queue de l'hybride : un point relatif à sa base, deux points fixes (derrière la jambe droite, au ras du sol
# devant), l'approche (relative à la cible : à sa droite, devant, sous la taille), puis les tours autour de sa taille
PATH = {"via_rel": [[1.5, -5.0, 6.0]], "via": [[9.0, 5.0, 6.0], [11.0, 3.5, -10.0]], "approach": [10.0, -8.0, 9.0], "waist": 3.6,
        "coil": {"r": 6.0, "turns": 2.0, "rise": 4.0, "phi0": 50.0, "n": 28}, "half": [1.75, 1.0], "n": N_TAIL, "per": PER}


def tail_half(i, P=None):
    h0, h1 = (P or PATH)["half"]
    return h0 + (h1 - h0) * (i / (N_TAIL - 1)) ** 0.8


def tail_path(base, c, P=None):
    """Chemin (pixels) : de la base, par les points de passage, vers la cible, puis deux tours autour de sa taille
    (centre c). Renvoie (points, indice où le chemin atteint la cible)."""
    P = P or PATH
    cw = c[1] - P["waist"]
    ap = P["approach"]
    ctl = [np.array(base, dtype=float)] + [np.array(base, dtype=float) + np.array(v) for v in P["via_rel"]]
    ctl += [np.array(v, dtype=float) for v in P["via"]]
    ctl.append(np.array([c[0] + ap[0], max(4.0, cw + ap[1]), c[2] + ap[2]]))
    reach_i = (len(ctl) - 1) * PER
    co = P["coil"]
    for k in range(co["n"] + 1):
        f = k / co["n"]
        phi = math.radians(co["phi0"]) + f * 2 * math.pi * co["turns"]
        ctl.append(np.array([c[0] + co["r"] * math.sin(phi), cw - 1.5 + co["rise"] * f, c[2] + co["r"] * math.cos(phi)]))
    pts = []
    for i in range(len(ctl) - 1):
        p0, p1, p2, p3 = ctl[max(0, i - 1)], ctl[i], ctl[i + 1], ctl[min(len(ctl) - 1, i + 2)]
        for k in range(PER):
            f = k / PER
            f2, f3 = f * f, f * f * f
            pts.append(0.5 * ((2 * p1) + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f2 + (-p0 + 3 * p1 - 3 * p2 + p3) * f3))
    pts.append(ctl[-1])
    return np.array(pts), reach_i


def cumlen(pts):
    return np.concatenate([[0.0], np.cumsum(np.linalg.norm(np.diff(pts, axis=0), axis=1))])


def resample(pts, cum, length, n):
    out = []
    length = min(length, cum[-1])
    j = 0
    for i in range(n):
        s = length * i / (n - 1)
        while j < len(cum) - 2 and cum[j + 1] < s:
            j += 1
        seg = cum[j + 1] - cum[j]
        f = 0.0 if seg < 1e-9 else (s - cum[j]) / seg
        out.append(pts[j] + (pts[j + 1] - pts[j]) * min(1.0, max(0.0, f)))
    return np.array(out)


def tail_points(t, rest, c, P=None):
    """Longue queue au tick t (fractions comprises) : rest = queue du modèle (11 points), c = centre de la cible (figé à
    l'onde). None hors de [TUBE_ON, TUBE_OFF]."""
    if t < TUBE_ON or t > TUBE_OFF:
        return None
    rest = np.array(rest, dtype=float)
    rcum = cumlen(rest)
    rest_len = rcum[-1]
    path, reach_i = tail_path(rest[0], c, P)
    cum = cumlen(path)
    reach, full = cum[reach_i], cum[-1]
    # la queue file jusqu'à la cible (3 -> 6), s'enroule (6 -> 17) ; après l'onde elle se rétracte (51 -> 60)
    length = rest_len + (reach - rest_len) * smooth((t - 3) / 3.0) + (full - reach) * smooth((t - 6) / 11.0)
    length = length + (rest_len - length) * smooth((t - (BLAST + 1)) / 9.0)
    along = resample(path, cum, length, N_TAIL)
    # raccord : forme de la queue du modèle au début et à la fin
    w = smooth((t - TUBE_ON) / 1.5) * (1 - smooth((t - 60) / 5.0))
    straight = resample(rest, rcum, rest_len, N_TAIL)
    return straight + (along - straight) * w


# ------------------------------------------------------------------ scène

def setup():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.fps = FPS
    sc.frame_start, sc.frame_end = 0, LEN
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_backface_culling = False
    sc.view_settings.view_transform = "Standard"
    w = bpy.data.worlds.new("ciel")
    w.color = (0.55, 0.7, 0.92)
    sc.world = w
    sc.render.resolution_x, sc.render.resolution_y = 640, 360
    return sc


def box(name, coll, lo, hi, color, parent=None):
    """Boîte (pixels Blockbench, repère du parent) d'une couleur."""
    me = bpy.data.meshes.new(name)
    a, b = lo, hi
    v = [(a[0], a[1], a[2]), (b[0], a[1], a[2]), (b[0], b[1], a[2]), (a[0], b[1], a[2]), (a[0], a[1], b[2]), (b[0], a[1], b[2]),
         (b[0], b[1], b[2]), (a[0], b[1], b[2])]
    me.from_pydata([tuple(bl(p)) for p in v], [], [(0, 1, 2, 3), (4, 7, 6, 5), (0, 4, 5, 1), (1, 5, 6, 2), (2, 6, 7, 3), (3, 7, 4, 0)])
    ob = bpy.data.objects.new(name, me)
    coll.objects.link(ob)
    mat = bpy.data.materials.new(name + "_m")
    mat.diffuse_color = color
    me.materials.append(mat)
    if parent:
        ob.parent = parent
    return ob


def empty(name, coll, size=0.08):
    e = bpy.data.objects.new(name, None)
    e.empty_display_size = size
    coll.objects.link(e)
    return e


def make_target(coll):
    """Cible de démonstration : un zombie en boîtes (repère : son centre), bras et jambes articulés."""
    root = empty("cible", coll)
    skin, shirt, pants = (0.33, 0.55, 0.3, 1), (0.2, 0.55, 0.62, 1), (0.25, 0.22, 0.55, 1)
    box("cible_tete", coll, (-4, 8.4, -4), (4, 15.6, 4), skin, root)
    box("cible_corps", coll, (-4, -3.6, -2), (4, 8.4, 2), shirt, root)
    legs, arms = [], []
    for s in (1, -1):
        hip = empty("cible_hanche_%d" % s, coll)
        hip.parent = root
        hip.location = bl((s * 2, -3.6, 0))
        box("cible_jambe_%d" % s, coll, (-2, -12, -2), (2, 0, 2), pants, hip)
        legs.append(hip)
        sh = empty("cible_epaule_%d" % s, coll)
        sh.parent = root
        sh.location = bl((s * 6, 6.4, 0))
        box("cible_bras_%d" % s, coll, (-2, -10, -2), (2, 2, 2), skin, sh)
        arms.append(sh)
    return root, legs, arms


# ------------------------------------------------------------------ cinématique inverse

def basis(rig, m, name, v):
    """matrix_basis de l'os pour les valeurs Blockbench v (indépendant de la pose des parents)."""
    g = m.groups[name]
    wp = g.parent.w_rest if g.parent else np.eye(4)
    d = wp @ nr.local(g, v) @ np.linalg.inv(nr.local(g, None)) @ np.linalg.inv(wp)
    ml = nr.arr(rig.data.bones[name].matrix_local)
    return nr.mat(np.linalg.inv(ml) @ nr.to_bl(d) @ ml)


def chain_error(rig, names):
    err = 0.0
    for n in names:
        pm = nr.arr(rig.pose.bones[n].matrix)
        ml = nr.arr(rig.data.bones[n].matrix_local)
        err += np.linalg.norm(pm[:3, :3] - ml[:3, :3]) + np.linalg.norm(pm[:3, 3] - ml[:3, 3]) * 4
    return err


def add_ik(rig, m):
    """Cinématique inverse des bras (avant-bras, chaîne de 2) et des jambes (tibia, chaîne de 2), pieds à plat ; l'angle
    du pôle est calé pour que la pose de repos soit reproduite exactement."""
    coll = bpy.context.scene.collection
    tg = {}
    for s, side in ((1, "d"), (-1, "g")):
        sd = "right_" if s > 0 else "left_"
        for ik_bone, chain, tname, pname in ((sd + "forearm", [sd + "upper_arm", sd + "forearm"], "poignet_" + side, "coude_" + side),
                                             (sd + "shin", [sd + "thigh", sd + "shin"], "cheville_" + side, "genou_" + side)):
            t_e, p_e = empty(tname, coll), empty(pname, coll)
            tg[tname], tg[pname] = t_e, p_e
            b = rig.data.bones[ik_bone]
            root_b = rig.data.bones[chain[0]]
            t_e.location = b.tail_local
            # pôle de calage : du côté où plie l'articulation au repos
            mid = (root_b.head_local + b.tail_local) / 2
            out = b.head_local - mid
            if out.length < 1e-4:
                out = root_b.matrix_local.to_3x3().col[2]
            p_e.location = b.head_local + out.normalized() * 1.0
            k = rig.pose.bones[ik_bone].constraints.new("IK")
            k.name = "ik"
            k.target, k.pole_target, k.chain_count = t_e, p_e, 2
            bpy.context.view_layer.update()
            best = (1e9, 0.0)
            for deg in range(-180, 180, 5):
                k.pole_angle = math.radians(deg)
                bpy.context.view_layer.update()
                best = min(best, (chain_error(rig, chain), deg))
            d0 = best[1]
            for k10 in range(-50, 51):
                deg = d0 + k10 * 0.1
                k.pole_angle = math.radians(deg)
                bpy.context.view_layer.update()
                best = min(best, (chain_error(rig, chain), deg))
            k.pole_angle = math.radians(best[1])
            bpy.context.view_layer.update()
            print("  pôle %-14s %7.1f°  écart au repos %.4f" % (ik_bone, best[1], best[0]))
        # pied à plat : garde son orientation du repos
        rest = empty("pied_" + side, coll)
        rest.matrix_world = rig.data.bones[sd + "foot"].matrix_local.copy()
        k = rig.pose.bones[sd + "foot"].constraints.new("COPY_ROTATION")
        k.target = rest
        k.name = "pied_plat"
    return tg


# ------------------------------------------------------------------ clés (une par tick)

def key_all(rig, m, tg, target, legs, arms, cam, aim):
    fk = ["pelvis", "torso", "chest", "neck", "head", "jaw", "right_ear", "left_ear"]
    for s in ("right_", "left_"):
        fk += [s + "thumb", s + "thumb_tip"] + [s + "finger%d" % k for k in range(1, 5)] + [s + "finger%d_tip" % k for k in range(1, 5)]
    for pb in rig.pose.bones:
        pb.rotation_mode = "QUATERNION"
    for t in range(0, LEN + 1):
        vals = body_values(t)
        for name in fk:
            pb = rig.pose.bones[name]
            pb.matrix_basis = basis(rig, m, name, vals.get(name))
            pb.keyframe_insert("location", frame=t)
            pb.keyframe_insert("rotation_quaternion", frame=t)
        tg["poignet_d"].location = bl(keys_at(WRIST_R, t))
        tg["poignet_g"].location = bl(keys_at(mirror(WRIST_R), t))
        tg["coude_d"].location = bl(ELBOW_R)
        tg["coude_g"].location = bl((-ELBOW_R[0], ELBOW_R[1], ELBOW_R[2]))
        tg["cheville_d"].location = bl(keys_at(ANKLE_R, t))
        tg["cheville_g"].location = bl(keys_at(ANKLE_L, t))
        tg["genou_d"].location = bl(KNEE_R)
        tg["genou_g"].location = bl((-KNEE_R[0], KNEE_R[1], KNEE_R[2]))
        for e in tg.values():
            e.keyframe_insert("location", frame=t)
        ik = max(0.0, min(1.0, float(keys_at(ARM_IK, t))))
        for sd in ("right_", "left_"):
            k = rig.pose.bones[sd + "forearm"].constraints["ik"]
            k.influence = ik
            k.keyframe_insert("influence", frame=t)
        c = target_center(t)
        target.location = bl(c)
        target.rotation_euler = (0, 0, math.pi)
        target.keyframe_insert("location", frame=t)
        target.keyframe_insert("rotation_euler", frame=t)
        lift = max(0.0, min(1.0, (c[1] - 16) / 13))
        for i, hip in enumerate(legs):
            hip.rotation_euler = (math.radians(14 * lift * math.sin(t * 0.5 + 2 * i)), 0, 0)
            hip.keyframe_insert("rotation_euler", frame=t)
        for i, sh in enumerate(arms):
            # bras de zombie agressif (comme le husk du jeu) : droits devant, levés à 30° au-dessus de l'horizontale
            sh.rotation_euler = (math.radians(120 + 5 * math.sin(t * 0.3 + 2 * i)), 0, 0)
            sh.keyframe_insert("rotation_euler", frame=t)
        p, a, fov = cam_at(t)
        cam.location = bl(p)
        aim.location = bl(a)
        cam.data.angle_y = math.radians(fov)
        cam.keyframe_insert("location", frame=t)
        aim.keyframe_insert("location", frame=t)
        cam.data.keyframe_insert("lens", frame=t)


# ------------------------------------------------------------------ cuisson et exports

def model_tail(vals, m):
    """Queue du modèle (pivots de ses segments + bout), pixels, dans la pose vals."""
    w = {}
    for g in m.order:
        par = w[g.parent.name] if g.parent else np.eye(4)
        w[g.name] = par @ nr.local(g, vals.get(g.name))
    pts = []
    n = max(int(k[5:]) for k in m.groups if k.startswith("tail_"))
    for i in range(1, n + 1):
        g = m.groups["tail_%02d" % i]
        pts.append((w[g.name] @ np.append(g.origin, 1.0))[:3])
    g = m.groups["tail_%02d" % n]
    pts.append((w[g.name] @ np.array([g.origin[0], g.origin[1], g.cubes[0]["to"][2], 1.0]))[:3])
    return np.array(pts)


def bake(rig, m):
    sc = bpy.context.scene
    frames, rests = [], []
    prev = None
    for t in range(0, LEN + 1):
        sc.frame_set(t)
        vals = nr.bb_from_pose(rig, m, prev)
        prev = {k: list(v) for k, v in vals.items()}
        rests.append(model_tail(vals, m))
        if TUBE_ON <= t <= TUBE_OFF:
            vals["tail_01"] = vals["tail_01"][:6] + [0.001]
        frames.append(vals)
    # contrôles : poings contre le torse, pieds au sol
    report = {}
    for t in (CONTACT, BLAST):
        sc.frame_set(t)
        ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
        c = target_center(t)
        for sd in ("right_", "left_"):
            front = min(bb(ev.matrix_world @ ev.pose.bones[sd + "finger%d" % f].tail)[2] for f in range(1, 5))
            wrist = bb(ev.matrix_world @ ev.pose.bones[sd + "hand"].head)
            want = keys_at(WRIST_R if sd == "right_" else mirror(WRIST_R), t)
            report["%s%d" % (sd, t)] = "poing devant à z=%.1f (torse de la cible à z=%.1f), poignet à %.1f px de sa cible" % (
                front, c[2] + 2, np.linalg.norm(wrist - want))
    sc.frame_set(BLAST)
    ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
    fists = [bb(ev.matrix_world @ ev.pose.bones[sd + "finger2"].tail) for sd in ("right_", "left_")]
    fist = (fists[0] + fists[1]) / 2
    for t in (6, 30, BLAST):
        sc.frame_set(t)
        ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
        for sd, keys in (("right_", ANKLE_R), ("left_", ANKLE_L)):
            got = bb(ev.matrix_world @ ev.pose.bones[sd + "foot"].head)
            report["pied %s%d" % (sd, t)] = "cheville à %.2f px de sa cible" % np.linalg.norm(got - keys_at(keys, t))
    for k, v in report.items():
        print("  ", k, ":", v)
    return frames, rests, fist


def write_outputs(frames, rests, fist):
    bones = [b for b in frames[0] if any(any(abs(f[b][k]) > 1e-3 for k in range(6)) or abs(f[b][6] - 1) > 1e-4 for f in frames)]
    with open(ANIM_TXT, "w", encoding="utf-8", newline="\n") as f:
        f.write("# Rokuogan de l'hybride : valeurs Blockbench par tick (rx ry rz px py pz s), tools/blender/make_neko_rokuogan.py\n")
        f.write("length %.2f frames %d\n" % (LEN / FPS, len(frames)))
        for b in bones:
            f.write("bone %s\n" % b)
            for fr in frames:
                f.write(" ".join("%.3f" % x for x in fr[b]) + "\n")
    cams = []
    for t in cam_times():
        p, a, fov = cam_at(t)
        cams.append([round(float(t), 2)] + [round(float(x), 2) for x in list(p) + list(a)] + [round(float(fov), 2)])
    cj = {
        "comment": "Rokuogan de l'hybride (GÉNÉRÉ par tools/blender/make_neko_rokuogan.py) : queue du modèle par tick (raccord de la "
                   "longue queue, pixels du modèle) et caméra [tick, position, point visé, champ de vision vertical]",
        "ticks": LEN, "tail_on": TUBE_ON, "tail_off": TUBE_OFF,
        "rest": [[round(float(x), 2) for x in rests[t].flatten()] for t in range(TUBE_ON, TUBE_OFF + 1)],
        "camera": cams,
        "path": PATH,
    }
    with open(CLIENT_JSON, "w", encoding="utf-8", newline="\n") as f:
        json.dump(cj, f, separators=(",", ":"), ensure_ascii=False)
    rows = ",\n\t\t\t".join("{%s}" % ", ".join("%.2fF" % x for x in target_center(t)) for t in range(0, BLAST + 1))
    java = f"""package minepiece.noah.ability.neko;

/**
 * GÉNÉRÉ par tools/blender/make_neko_rokuogan.py (ne pas modifier à la main) : Sai Dai Rin : Rokuōgan de l'hybride,
 * cinématique faite dans Blender. Instants (ticks) et centre de la cible tenue par la queue, tick par tick, en pixels du
 * modèle (Blockbench : +X à droite, +Y en haut, -Z devant ; pieds du lanceur en 0).
 */
public final class NekoRokuogan {{
	/** Durée de la technique (ticks). */
	public static final int TICKS = {LEN};
	/** La queue saisit la cible ; l'a tirée devant lui ; l'a enroulée ; soulevée ; poings posés ; onde ; queue rentrée. */
	public static final int GRAB = {GRAB}, PULLED = {PULLED}, WRAPPED = {WRAPPED}, LIFTED = {LIFTED}, CONTACT = {CONTACT}, BLAST = {BLAST}, FREE = {FREE};
	/** Longue queue affichée (la queue du modèle est cachée entre les deux). */
	public static final int TAIL_ON = {TUBE_ON}, TAIL_OFF = {TUBE_OFF};
	/** Milieu des deux poings au moment de l'onde (pixels du modèle). */
	public static final float FIST_X = {fist[0]:.2f}F, FIST_Y = {fist[1]:.2f}F, FIST_Z = {fist[2]:.2f}F;

	/** Centre de la cible tenue, du tick 0 au tick de l'onde (avant PULLED : position de démonstration, à 4 blocs). */
	private static final float[][] HOLD = {{
			{rows}}};

	private NekoRokuogan() {{}}

	/** Centre de la cible tenue au tick t (fractions comprises, borné à [0, BLAST]), pixels du modèle. */
	public static float[] hold(float t) {{
		t = Math.max(0.0F, Math.min(BLAST, t));
		int i = (int) Math.floor(t);
		int j = Math.min(BLAST, i + 1);
		float f = t - i;
		float[] a = HOLD[i], b = HOLD[j];
		return new float[] {{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f}};
	}}
}}
"""
    with open(SERVER_JAVA, "w", encoding="utf-8", newline="\n") as f:
        f.write(java)
    print("écrit :", ANIM_TXT, CLIENT_JSON, SERVER_JAVA)
    print("os animés :", len(bones), "; poings à l'onde", [round(float(x), 2) for x in fist])


def tail_mesh(coll, m, pts, mat_, prev=None, P=None):
    """Longue queue en petits cubes, à la texture du cube de tail_03 (comme le jeu)."""
    if prev is not None:
        bpy.data.objects.remove(prev, do_unlink=True)
    if pts is None:
        return None
    cube = m.groups["tail_03"].cubes[0]
    inf = cube.get("inflate", 0.0)
    a0 = np.array(cube["from"], dtype=float) - inf
    b0 = np.array(cube["to"], dtype=float) + inf
    verts, faces, uvs = [], [], []
    up = np.array([0.0, 1.0, 0.0])
    for i in range(len(pts) - 1):
        a, b = pts[i], pts[i + 1]
        d = b - a
        L = np.linalg.norm(d)
        if L < 1e-6:
            continue
        d = d / L
        u = up - d * np.dot(d, up)
        if np.linalg.norm(u) < 1e-4:
            u = np.array([1.0, 0, 0]) - d * d[0]
        up = u / np.linalg.norm(u)
        side = np.cross(up, d)
        h = tail_half(i, P)
        for fi, fname in enumerate(nr.FACES):
            fo = cube["faces"].get(fname)
            if not fo or fo.get("texture") is None:
                continue
            base = len(verts)
            for p in nr.corners(fi, a0, b0):
                q = (np.array(p) - a0) / (b0 - a0)
                w = a + side * (2 * q[0] - 1) * h + up * (2 * q[1] - 1) * h + d * (q[2] * (L + 0.6) - 0.3)
                verts.append(tuple(bl(w)))
            u1, v1, u2, v2 = fo["uv"]
            quv = [(u1, v1), (u2, v1), (u2, v2), (u1, v2)]
            rot = (fo.get("rotation", 0) // 90) % 4
            quv = quv[rot:] + quv[:rot] if rot else quv
            faces.append((base, base + 1, base + 2, base + 3))
            uvs.append([(x / m.tex_w, 1.0 - y / m.tex_h) for x, y in quv])
    me = bpy.data.meshes.new("longue_queue")
    me.from_pydata(verts, [], faces)
    me.update()
    uvl = me.uv_layers.new(name="uv")
    for fi, poly in enumerate(me.polygons):
        for k, li in enumerate(poly.loop_indices):
            uvl.data[li].uv = uvs[fi][k]
    ob = bpy.data.objects.new("longue_queue", me)
    coll.objects.link(ob)
    me.materials.append(mat_)
    return ob


def render_frames(sc, m, frames, rests, cam, side_cam, target_fn=None, P=None, rig_name="lucci", prefix="f_"):
    """Images tous les 2 ticks : caméra de la cinématique et profil fixe, avec le rig CUIT (les valeurs exportées)."""
    coll = sc.collection
    target_fn = target_fn or target_center
    rig = bpy.data.objects[rig_name]
    rig.hide_render = True
    for c in rig.children:
        c.hide_render = True
    baked = nr.build(m, coll, os.path.join(OUT, prefix + "cuit.png" if prefix != "f_" else "lucci_cuit.png"))
    mat_ = baked.children[0].data.materials[0]
    paths = {"cine": [], "profil": []}
    tube = None
    for t in range(0, LEN + 1, 2):
        sc.frame_set(t)
        nr.pose_from_bb(baked, m, frames[t])
        c = target_fn(t) if t < BLAST else target_fn(BLAST - 1e-3)
        tube = tail_mesh(coll, m, tail_points(t, rests[t], c, P), mat_, tube, P)
        for name, cm in (("cine", cam), ("profil", side_cam)):
            sc.camera = cm
            path = os.path.join(OUT, "%s%s_%03d.png" % (prefix, name, t))
            sc.render.filepath = path
            bpy.ops.render.render(write_still=True)
            paths[name].append(path)
    return paths


def main():
    sc = setup()
    coll = sc.collection
    m = nr.load(BBMODEL)
    rig = nr.build(m, coll, os.path.join(OUT, "lucci.png"))
    print("cinématique inverse :")
    tg = add_ik(rig, m)
    target, legs, arms = make_target(coll)
    box("sol", coll, (-400, -1, -400), (400, 0, 400), (0.36, 0.55, 0.28, 1))
    cd = bpy.data.cameras.new("cine")
    cd.sensor_fit = "VERTICAL"
    cam = bpy.data.objects.new("cine", cd)
    coll.objects.link(cam)
    aim = empty("cine_vise", coll)
    tr = cam.constraints.new("TRACK_TO")
    tr.target = aim
    tr.track_axis = "TRACK_NEGATIVE_Z"
    tr.up_axis = "UP_Y"
    sd = bpy.data.cameras.new("profil")
    sd.sensor_fit = "VERTICAL"
    sd.angle_y = math.radians(50)
    side_cam = bpy.data.objects.new("profil", sd)
    coll.objects.link(side_cam)
    side_cam.location = bl((96, 28, -20))
    side_cam.rotation_euler = (bl((0, 26, -22)) - side_cam.location).to_track_quat("-Z", "Y").to_euler()
    key_all(rig, m, tg, target, legs, arms, cam, aim)
    for ob in list(bpy.data.objects) + list(bpy.data.cameras):
        ad = getattr(ob, "animation_data", None)
        act = ad.action if ad else None
        if act is not None and hasattr(act, "fcurves"):
            for fc in act.fcurves:
                for kp in fc.keyframe_points:
                    kp.interpolation = "LINEAR"
    frames, rests, fist = bake(rig, m)
    write_outputs(frames, rests, fist)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "rokuogan.blend"))
    if RENDER:
        paths = render_frames(sc, m, frames, rests, cam, side_cam)
        with open(os.path.join(OUT, "images.txt"), "w", encoding="utf-8") as f:
            for name, ps in paths.items():
                f.write(name + " " + " ".join(ps) + "\n")
    print("fini")


if __name__ == "__main__":
    main()
