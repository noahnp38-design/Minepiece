"""Neko Neko no Mi, modèle Léopard (Rob Lucci) : modèles, squelettes, poids, textures, animations, effets, icônes.

Lancer :  blender -b --factory-startup --python tools/blender/make_leopard.py [-- modeles anims effets icones apercus]

D'après les images officielles du One Piece Wiki (pages « Neko Neko no Mi, Model: Leopard » et « Rob Lucci ») :
  - forme léopard complète : grand léopard jaune doré, taches et rosettes noires, ventre, museau et pattes blancs, griffes
    noires, longue queue tachetée ;
  - forme hybride : colosse voûté en costume noir (manches retroussées, revers gris), cravate et pochette blanches, torse
    de fourrure blanche, avant-bras tachetés au dedans blanc, mains et pieds griffus, tête de léopard, crinière de cheveux
    noirs bouclés, longue queue ;
  - le fruit : une tête de léopard tachetée, oreilles à spirales, tige verte en T recourbée.

Repères : Blender en blocs (taille de l'entité 1), Z en haut, le personnage regarde vers -Y (sa droite est en -X).
Exportés en « repère E » = (X, Z, Y) : y en haut, l'avant vers -z, la droite vers -x. Le jeu (client/neko/NekoMesh) passe
de E au repère du modèle du joueur par (x, y, z) -> (x / 0.9375, 1.501 - y / 0.9375, z / 0.9375).

Produit :
  assets/minepiece/neko/leopard.nmesh, hybrid.nmesh   maillages à peau (binaire, gros-boutiste, voir write_nmesh)
  assets/minepiece/neko/leopard.nanim, hybrid.nanim   animations : matrices de peau par os et par tick (voir write_nanim)
  assets/minepiece/neko/fx_*.nfx                      maillages des effets (lame « Gaichō » en oiseau, onde du Rokugan...)
  textures/entity/neko/leopard.png, hybrid.png        textures peintes ici (taches calculées en 3D, sans couture)
  textures/fx/neko/atlas.png                          atlas des effets
  textures/item/neko_neko_no_mi.png, textures/gui/fruit/neko_0..3.png   fruit et logos des techniques (rendus ici)
  src/main/java/minepiece/noah/ability/neko/NekoTimeline.java   GÉNÉRÉ : durées et instants des techniques, trajectoire
                                                                 de la cible de Sai Dai Rin (serveur et client d'accord)
Aperçus : tools/blender/out/neko/.
"""
import math
import os
import struct
import sys
import time

import bpy
import bmesh
import numpy as np
from mathutils import Euler, Matrix, Quaternion, Vector
from mathutils.bvhtree import BVHTree

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
NEKO = os.path.join(ASSETS, "neko")
TEX_E = os.path.join(ASSETS, "textures", "entity", "neko")
TEX_FX = os.path.join(ASSETS, "textures", "fx", "neko")
TEX_GUI = os.path.join(ASSETS, "textures", "gui", "fruit")
TEX_ITEM = os.path.join(ASSETS, "textures", "item")
JAVA_TL = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "neko", "NekoTimeline.java")
OUT = os.path.join(HERE, "out", "neko")
for d in (NEKO, TEX_E, TEX_FX, OUT, os.path.dirname(JAVA_TL)):
    os.makedirs(d, exist_ok=True)
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["modeles", "anims", "effets", "icones", "apercus"]
TEX_SIZE = 1024

T0 = time.time()


def log(*a):
    print(f"[neko {time.time() - T0:6.1f}s]", *a, flush=True)


# =========================================================================== outils

def sm(e0, e1, x):
    t = np.clip((np.asarray(x, float) - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3 - 2 * t)


def hsh(i):
    """Pseudo-hasard stable 0..1."""
    x = math.sin(i * 12.9898 + 78.233) * 43758.5453
    return x - math.floor(x)


def V(*a):
    return np.array(a, float)


def norm(v):
    v = np.asarray(v, float)
    return v / (np.linalg.norm(v) + 1e-12)


COLL = None


def clear_scene():
    global COLL
    for ob in list(bpy.data.objects):
        bpy.data.objects.remove(ob, do_unlink=True)
    for coll in (bpy.data.meshes, bpy.data.materials, bpy.data.armatures, bpy.data.actions, bpy.data.curves, bpy.data.images):
        for b in list(coll):
            coll.remove(b)
    COLL = bpy.context.scene.collection


def new_obj(name, verts, faces):
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(map(float, v)) for v in verts], [], [tuple(int(i) for i in f) for f in faces])
    me.update()
    ob = bpy.data.objects.new(name, me)
    COLL.objects.link(ob)
    return ob


def activate(ob):
    for o in bpy.context.selected_objects:
        o.select_set(False)
    bpy.context.view_layer.objects.active = ob
    ob.select_set(True)


def apply_mod(ob, mod):
    activate(ob)
    bpy.ops.object.modifier_apply(modifier=mod.name)


def remesh(ob, voxel, smooth_iter=8, ratio=None):
    r = ob.modifiers.new("fusion", "REMESH")
    r.mode = "VOXEL"
    r.voxel_size = voxel
    r.adaptivity = 0.0
    apply_mod(ob, r)
    if smooth_iter:
        s = ob.modifiers.new("lisse", "CORRECTIVE_SMOOTH")
        s.factor = 0.6
        s.iterations = smooth_iter
        s.smooth_type = "LENGTH_WEIGHTED"
        s.use_only_smooth = True
        apply_mod(ob, s)
    if ratio:
        d = ob.modifiers.new("allege", "DECIMATE")
        d.ratio = ratio
        apply_mod(ob, d)


def frames_along(pts, up=(0, 0, 1)):
    """Repères le long d'une polyligne : tangente, côté (horizontal autant que possible), « haut » de la section."""
    pts = np.asarray(pts, float)
    k = len(pts)
    tan = np.zeros_like(pts)
    tan[1:-1] = pts[2:] - pts[:-2]
    tan[0] = pts[1] - pts[0]
    tan[-1] = pts[-1] - pts[-2]
    tan /= np.linalg.norm(tan, axis=1, keepdims=True) + 1e-9
    side = np.zeros_like(pts)
    upv = np.asarray(up, float)
    prev = None
    for i in range(k):
        s = np.cross(tan[i], upv)
        if np.linalg.norm(s) < 0.25:
            # tangente presque verticale : on garde le côté précédent (ou l'axe X)
            s = prev if prev is not None else np.array((1.0, 0, 0))
            s = s - tan[i] * np.dot(s, tan[i])
        s = s / (np.linalg.norm(s) + 1e-9)
        if prev is not None and np.dot(s, prev) < 0:
            s = -s
        side[i] = s
        prev = s
    vert = np.cross(side, tan)
    return tan, side, vert


def tube(pts, rs, rv=None, segs=16, cap=True, up=(0, 0, 1)):
    """Tube fermé le long d'une polyligne ; section elliptique : rs sur le côté, rv en « hauteur » (défaut rs)."""
    pts = np.asarray(pts, float)
    rs = np.broadcast_to(np.asarray(rs, float), (len(pts),))
    rv = rs if rv is None else np.broadcast_to(np.asarray(rv, float), (len(pts),))
    tan, side, vert = frames_along(pts, up)
    verts, faces = [], []
    for i, p in enumerate(pts):
        for j in range(segs):
            a = j / segs * 2 * math.pi
            verts.append(p + side[i] * math.cos(a) * max(rs[i], 0.004) + vert[i] * math.sin(a) * max(rv[i], 0.004))
    k = len(pts)
    for i in range(k - 1):
        for j in range(segs):
            a, b = i * segs + j, i * segs + (j + 1) % segs
            faces.append((a, a + segs, b + segs, b))
    if cap:
        c0 = len(verts)
        verts.append(pts[0] - tan[0] * min(rs[0], rv[0]) * 0.5)
        c1 = len(verts)
        verts.append(pts[-1] + tan[-1] * min(rs[-1], rv[-1]) * 0.5)
        for j in range(segs):
            faces.append((c0, j, (j + 1) % segs))
            faces.append((c1, (k - 1) * segs + (j + 1) % segs, (k - 1) * segs + j))
    return np.array(verts), faces


def ellipsoid(c, r, rot=None, segs=20, rings=12):
    verts, faces = [], []
    for i in range(rings + 1):
        th = i / rings * math.pi
        for j in range(segs):
            ph = j / segs * 2 * math.pi
            verts.append((math.sin(th) * math.cos(ph) * r[0], math.sin(th) * math.sin(ph) * r[1], math.cos(th) * r[2]))
    for i in range(rings):
        for j in range(segs):
            a, b = i * segs + j, i * segs + (j + 1) % segs
            faces.append((a, b, b + segs, a + segs))
    v = np.array(verts)
    if rot is not None:
        v = v @ np.asarray(rot, float).T
    return v + np.asarray(c, float), faces


def rot_x(deg):
    a = math.radians(deg)
    return np.array(((1, 0, 0), (0, math.cos(a), -math.sin(a)), (0, math.sin(a), math.cos(a))))


def rot_y(deg):
    a = math.radians(deg)
    return np.array(((math.cos(a), 0, math.sin(a)), (0, 1, 0), (-math.sin(a), 0, math.cos(a))))


def rot_z(deg):
    a = math.radians(deg)
    return np.array(((math.cos(a), -math.sin(a), 0), (math.sin(a), math.cos(a), 0), (0, 0, 1)))


def cone(base, tip, r, segs=10):
    base, tip = np.asarray(base, float), np.asarray(tip, float)
    d = norm(tip - base)
    a = norm(np.cross(d, (0, 0, 1) if abs(d[2]) < 0.9 else (1, 0, 0)))
    b = np.cross(d, a)
    verts = [base + (a * math.cos(t) + b * math.sin(t)) * r for t in np.linspace(0, 2 * math.pi, segs, endpoint=False)]
    verts += [tip, base - d * r * 0.3]
    faces = []
    for j in range(segs):
        faces.append((j, (j + 1) % segs, segs))
        faces.append(((j + 1) % segs, j, segs + 1))
    return np.array(verts), faces


def mirror_x(v):
    v = np.array(v, float)
    v[..., 0] *= -1
    return v


class Part:
    """Morceau de modèle avant la fusion : géométrie fermée, région (couleurs), os permis pour ses poids, groupe de fusion."""

    def __init__(self, name, verts, faces, region, bones, group="body", flip=False):
        self.name = name
        self.verts = np.asarray(verts, float)
        self.faces = [tuple(f[::-1]) if flip else tuple(f) for f in faces]
        self.region = region
        self.bones = bones
        self.group = group
        self.bvh = BVHTree.FromPolygons([tuple(map(float, v)) for v in self.verts], self.faces)


# =========================================================================== squelettes

def chain(prefix, parent, pts):
    """Os enchaînés le long de points : prefix_0 .. prefix_n-2."""
    out = []
    for i in range(len(pts) - 1):
        out.append((f"{prefix}_{i}", parent if i == 0 else f"{prefix}_{i - 1}", tuple(pts[i]), tuple(pts[i + 1])))
    return out


def tail_points(base, n, seg, angles):
    """Queue : n+1 points espacés de seg ; angles (degrés, sous l'horizontale vers l'arrière) interpolés le long."""
    pts = [np.asarray(base, float)]
    for i in range(n):
        a = math.radians(np.interp(i / max(1, n - 1), np.linspace(0, 1, len(angles)), angles))
        d = np.array((0.0, math.cos(a), -math.sin(a)))
        pts.append(pts[-1] + d * seg)
    return pts


# ---- léopard (forme complète) : massif, pattes épaisses, grosse tête (dessin animé)
L_TAIL_N = 14
L_TAIL = tail_points((0, 0.7, 0.92), L_TAIL_N, 0.112, [20, 45, 62, 70, 66, 50, 25, -5])


def leopard_bones():
    b = [
        ("root", None, (0, 0, 0), (0, -0.25, 0)),
        ("hips", "root", (0, 0.5, 0.88), (0, 0.12, 0.88)),
        ("spine", "hips", (0, 0.12, 0.88), (0, -0.3, 0.86)),
        ("chest", "spine", (0, -0.3, 0.86), (0, -0.56, 0.88)),
        ("neck", "chest", (0, -0.54, 0.95), (0, -0.84, 1.1)),
        ("head", "neck", (0, -0.84, 1.1), (0, -1.2, 1.1)),
        ("jaw", "head", (0, -0.98, 1.0), (0, -1.15, 0.97)),
    ]
    for s, x in (("L", 1), ("R", -1)):
        b += [
            (f"ear_{s}", "head", (0.15 * x, -0.87, 1.24), (0.16 * x, -0.86, 1.37)),
            (f"fl_up_{s}", "chest", (0.17 * x, -0.4, 0.92), (0.19 * x, -0.36, 0.48)),
            (f"fl_lo_{s}", f"fl_up_{s}", (0.19 * x, -0.36, 0.48), (0.2 * x, -0.44, 0.12)),
            (f"fl_paw_{s}", f"fl_lo_{s}", (0.2 * x, -0.44, 0.12), (0.2 * x, -0.62, 0.05)),
            (f"hl_up_{s}", "hips", (0.17 * x, 0.52, 0.84), (0.2 * x, 0.3, 0.48)),
            (f"hl_mid_{s}", f"hl_up_{s}", (0.2 * x, 0.3, 0.48), (0.2 * x, 0.6, 0.22)),
            (f"hl_lo_{s}", f"hl_mid_{s}", (0.2 * x, 0.6, 0.22), (0.2 * x, 0.56, 0.07)),
            (f"hl_paw_{s}", f"hl_lo_{s}", (0.2 * x, 0.56, 0.07), (0.2 * x, 0.4, 0.05)),
        ]
    b += chain("tail", "hips", L_TAIL)
    return b


def leopard_parts():
    P = []
    # ---- tronc : section elliptique (plus haute que large), poitrail profond, ventre qui remonte vers les hanches
    spine = [V(0, 0.76, 0.86), V(0, 0.52, 0.88), V(0, 0.26, 0.88), V(0, 0.0, 0.87), V(0, -0.26, 0.84), V(0, -0.46, 0.84), V(0, -0.6, 0.86)]
    rs = [0.14, 0.23, 0.21, 0.22, 0.27, 0.26, 0.19]
    rv = [0.14, 0.21, 0.18, 0.21, 0.28, 0.28, 0.21]
    v, f = tube(spine, rs, rv, segs=22)
    P.append(Part("torso", v, f, "body", ["hips", "spine", "chest"]))
    for s, x in (("L", 1), ("R", -1)):
        v, f = ellipsoid((0.17 * x, -0.38, 0.8), (0.13, 0.19, 0.25), rot_x(-15))
        P.append(Part(f"shoulder_{s}", v, f, "body", ["chest", f"fl_up_{s}"]))
        v, f = ellipsoid((0.17 * x, 0.48, 0.7), (0.15, 0.22, 0.27), rot_x(20))
        P.append(Part(f"thigh_{s}", v, f, "body", ["hips", f"hl_up_{s}"]))
    # ---- cou et tête
    v, f = tube([V(0, -0.5, 0.92), V(0, -0.68, 1.02), V(0, -0.84, 1.1)], [0.19, 0.17, 0.15], [0.24, 0.2, 0.17], segs=20)
    P.append(Part("neck", v, f, "body", ["chest", "neck", "head"]))
    v, f = ellipsoid((0, -0.94, 1.14), (0.2, 0.2, 0.17), rot_x(6))
    P.append(Part("skull", v, f, "head", ["neck", "head"]))
    v, f = ellipsoid((0, -1.0, 1.22), (0.15, 0.1, 0.08))
    P.append(Part("forehead", v, f, "head", ["head"]))
    for s, x in (("L", 1), ("R", -1)):
        v, f = ellipsoid((0.115 * x, -1.05, 1.06), (0.11, 0.1, 0.09))
        P.append(Part(f"cheek_{s}", v, f, "head", ["head", "jaw"]))
        v, f = ellipsoid((0.15 * x, -0.87, 1.3), (0.08, 0.032, 0.085), rot_y(-20 * x) @ rot_x(-15))
        P.append(Part(f"ear_{s}", v, f, "ear", ["head", f"ear_{s}"]))
        v, f = ellipsoid((0.08 * x, -1.08, 1.205), (0.075, 0.045, 0.035), rot_y(16 * x))
        P.append(Part(f"brow_{s}", v, f, "head", ["head"]))
    v, f = ellipsoid((0, -1.12, 1.06), (0.095, 0.085, 0.08))
    P.append(Part("muzzle", v, f, "head", ["head"]))
    v, f = ellipsoid((0, -1.2, 1.1), (0.048, 0.03, 0.032))
    P.append(Part("nose", v, f, "head", ["head"]))
    v, f = ellipsoid((0, -1.1, 0.96), (0.075, 0.065, 0.045))
    P.append(Part("chin", v, f, "head", ["jaw"]))
    for s, x in (("L", 1), ("R", -1)):
        # crocs blancs qui dépassent de la lèvre, favoris de fourrure sur les joues
        v, f = cone((0.036 * x, -1.188, 1.047), (0.033 * x, -1.2, 0.988), 0.013, segs=8)
        P.append(Part(f"fang_{s}", v, f, "fang", ["head"], group="claw"))
        v, f = cone((0.15 * x, -1.0, 1.05), (0.25 * x, -0.94, 1.0), 0.05, segs=10)
        P.append(Part(f"ctuft_{s}0", v, f, "head", ["head", "jaw"]))
        v, f = cone((0.16 * x, -0.97, 1.11), (0.26 * x, -0.9, 1.1), 0.045, segs=10)
        P.append(Part(f"ctuft_{s}1", v, f, "head", ["head"]))
    # ---- pattes avant : épaule -> coude -> poignet, grosse patte ronde
    for s, x in (("L", 1), ("R", -1)):
        pts = [V(0.17 * x, -0.4, 0.92), V(0.18 * x, -0.38, 0.68), V(0.19 * x, -0.36, 0.48), V(0.2 * x, -0.41, 0.28), V(0.2 * x, -0.44, 0.12)]
        v, f = tube(pts, [0.15, 0.14, 0.115, 0.095, 0.088], segs=16)
        P.append(Part(f"fleg_{s}", v, f, "leg", ["chest", f"fl_up_{s}", f"fl_lo_{s}"]))
        v, f = ellipsoid((0.2 * x, -0.54, 0.068), (0.11, 0.14, 0.072))
        P.append(Part(f"fpaw_{s}", v, f, "leg", [f"fl_lo_{s}", f"fl_paw_{s}"]))
        for k in range(4):
            a = (k - 1.5) * 0.05
            v, f = ellipsoid((0.2 * x + a, -0.64, 0.055), (0.032, 0.04, 0.04))
            P.append(Part(f"ftoe_{s}{k}", v, f, "leg", [f"fl_paw_{s}"]))
        # ---- pattes arrière : cuisse -> genou -> jarret -> métatarse
        pts = [V(0.17 * x, 0.52, 0.84), V(0.19 * x, 0.38, 0.6), V(0.2 * x, 0.3, 0.48), V(0.2 * x, 0.46, 0.34), V(0.2 * x, 0.6, 0.22),
               V(0.2 * x, 0.58, 0.13), V(0.2 * x, 0.56, 0.07)]
        v, f = tube(pts, [0.165, 0.145, 0.115, 0.095, 0.08, 0.072, 0.07], segs=16)
        P.append(Part(f"hleg_{s}", v, f, "leg", ["hips", f"hl_up_{s}", f"hl_mid_{s}", f"hl_lo_{s}"]))
        v, f = ellipsoid((0.2 * x, 0.47, 0.06), (0.095, 0.125, 0.065))
        P.append(Part(f"hpaw_{s}", v, f, "leg", [f"hl_lo_{s}", f"hl_paw_{s}"]))
        for k in range(4):
            a = (k - 1.5) * 0.047
            v, f = ellipsoid((0.2 * x + a, 0.38, 0.05), (0.03, 0.038, 0.036))
            P.append(Part(f"htoe_{s}{k}", v, f, "leg", [f"hl_paw_{s}"]))
    # ---- queue
    r = np.interp(np.linspace(0, 1, len(L_TAIL)), [0, 0.3, 0.85, 1], [0.09, 0.07, 0.06, 0.055])
    v, f = tube(L_TAIL, r, segs=14)
    P.append(Part("tail", v, f, "tail", ["hips"] + [f"tail_{i}" for i in range(L_TAIL_N)]))
    # ---- griffes noires (hors fusion)
    for s, x in (("L", 1), ("R", -1)):
        for k in range(4):
            a = (k - 1.5) * 0.05
            v, f = cone((0.2 * x + a, -0.665, 0.05), (0.2 * x + a * 1.1, -0.725, 0.012), 0.016, segs=8)
            P.append(Part(f"fclaw_{s}{k}", v, f, "claw", [f"fl_paw_{s}"], group="claw"))
            a = (k - 1.5) * 0.047
            v, f = cone((0.2 * x + a, 0.355, 0.045), (0.2 * x + a * 1.1, 0.3, 0.01), 0.015, segs=8)
            P.append(Part(f"hclaw_{s}{k}", v, f, "claw", [f"hl_paw_{s}"], group="claw"))
    return P


# ---- forme hybride (Lucci) : colosse voûté, épaules énormes, longs bras, petite tête dans une crinière noire
H_TAIL_N = 12
H_TAIL = tail_points((0, 0.2, 0.9), H_TAIL_N, 0.1, [25, 55, 78, 80, 55, 20, 0, -8])
# grosse tête de léopard (image du wiki) : les morceaux de la tête sont dessinés à l'échelle humaine puis grossis autour
# de la base du crâne ; le visage est peint dans les coordonnées d'avant le grossissement (head_unscale)
HEAD_S = 1.45
HEAD_P = np.array((0.0, -0.12, 1.69))
HEAD_PARTS = ("skull", "forehead", "cheek_", "ear_", "brow_", "muzzle", "nose", "chin", "curl_", "ctuft_", "fang_")


def head_scale(v):
    return HEAD_P + (np.asarray(v, float) - HEAD_P) * HEAD_S


def head_unscale(v):
    return HEAD_P + (np.asarray(v, float) - HEAD_P) / HEAD_S


def hybrid_bones():
    b = [
        ("root", None, (0, 0, 0), (0, -0.25, 0)),
        ("hips", "root", (0, 0.02, 0.88), (0, 0.0, 1.1)),
        ("spine", "hips", (0, 0.0, 1.1), (0, -0.05, 1.35)),
        ("chest", "spine", (0, -0.05, 1.35), (0, -0.08, 1.58)),
        ("neck", "chest", (0, -0.08, 1.58), (0, -0.12, 1.7)),
        ("head", "neck", (0, -0.12, 1.7), tuple(head_scale((0, -0.14, 1.95)))),
        ("jaw", "head", tuple(head_scale((0, -0.16, 1.7))), tuple(head_scale((0, -0.3, 1.66)))),
    ]
    for s, x in (("L", 1), ("R", -1)):
        b += [
            (f"ear_{s}", "head", tuple(head_scale((0.1 * x, -0.17, 1.89))), tuple(head_scale((0.115 * x, -0.17, 2.0)))),
            (f"sh_{s}", "chest", (0.1 * x, -0.06, 1.52), (0.42 * x, -0.02, 1.5)),
            (f"arm_up_{s}", f"sh_{s}", (0.42 * x, -0.02, 1.5), (0.52 * x, 0.02, 1.12)),
            (f"arm_lo_{s}", f"arm_up_{s}", (0.52 * x, 0.02, 1.12), (0.55 * x, -0.06, 0.74)),
            (f"hand_{s}", f"arm_lo_{s}", (0.55 * x, -0.06, 0.74), (0.56 * x, -0.09, 0.57)),
            (f"index_{s}", f"hand_{s}", (0.56 * x, -0.15, 0.57), (0.545 * x, -0.17, 0.42)),
            (f"fing_{s}", f"hand_{s}", (0.56 * x, -0.06, 0.57), (0.545 * x, -0.08, 0.42)),
            (f"leg_up_{s}", "hips", (0.17 * x, 0.02, 0.88), (0.2 * x, -0.08, 0.5)),
            (f"leg_lo_{s}", f"leg_up_{s}", (0.2 * x, -0.08, 0.5), (0.22 * x, 0.12, 0.17)),
            (f"foot_{s}", f"leg_lo_{s}", (0.22 * x, 0.12, 0.17), (0.22 * x, -0.05, 0.05)),
            (f"toe_{s}", f"foot_{s}", (0.22 * x, -0.05, 0.05), (0.22 * x, -0.2, 0.03)),
        ]
    b += chain("tail", "hips", H_TAIL)
    return b


def hybrid_parts():
    """Lucci hybride (images du joueur) : colosse voûté en costume noir, épaules énormes, manches retroussées (revers gris),
    avant-bras de léopard, grandes mains jaunes griffues, large V de fourrure blanche, cravate claire, pochette, crinière
    noire bouclée, tête de léopard aux oreilles dressées, queue tachetée, pieds de léopard."""
    P = []
    # ---- veste : torse énorme (bosse des trapèzes), épaulettes, manches retroussées jusque sous le coude
    v, f = tube([V(0, 0.03, 0.84), V(0, 0.02, 1.02), V(0, -0.02, 1.22), V(0, -0.06, 1.43), V(0, -0.08, 1.58)],
                [0.26, 0.28, 0.36, 0.43, 0.3], [0.19, 0.2, 0.25, 0.26, 0.2], segs=24)
    P.append(Part("jacket", v, f, "suit", ["hips", "spine", "chest"], group="suit"))
    v, f = ellipsoid((0, 0.06, 1.5), (0.32, 0.17, 0.17))
    P.append(Part("hump", v, f, "suit", ["chest", "neck"], group="suit"))
    for s, x in (("L", 1), ("R", -1)):
        v, f = ellipsoid((0.39 * x, -0.04, 1.5), (0.18, 0.18, 0.17))
        P.append(Part(f"shoulderpad_{s}", v, f, "suit", ["chest", f"sh_{s}", f"arm_up_{s}"], group="suit"))
        v, f = tube([V(0.42 * x, -0.02, 1.5), V(0.48 * x, 0.0, 1.3), V(0.52 * x, 0.02, 1.12), V(0.53 * x, 0.0, 1.05)],
                    [0.16, 0.15, 0.135, 0.13], segs=16)
        P.append(Part(f"sleeve_{s}", v, f, "suit", [f"sh_{s}", f"arm_up_{s}", f"arm_lo_{s}"], group="suit"))
        v, f = tube([V(0.528 * x, 0.005, 1.08), V(0.535 * x, -0.01, 0.99)], [0.145, 0.142], segs=16)
        P.append(Part(f"cuff_{s}", v, f, "cuff", [f"arm_up_{s}", f"arm_lo_{s}"], group="suit"))
        v, f = tube([V(0.15 * x, 0.03, 0.95), V(0.18 * x, 0.0, 0.7), V(0.2 * x, -0.08, 0.5), V(0.21 * x, 0.02, 0.33), V(0.22 * x, 0.1, 0.21)],
                    [0.17, 0.16, 0.14, 0.13, 0.115], segs=16)
        P.append(Part(f"pants_{s}", v, f, "pants", ["hips", f"leg_up_{s}", f"leg_lo_{s}"], group="suit"))
    # ---- fourrure : cou, avant-bras (longs, nus), mains, pieds
    v, f = tube([V(0, -0.05, 1.5), V(0, -0.1, 1.64), V(0, -0.13, 1.74)], [0.15, 0.13, 0.115], [0.13, 0.115, 0.105], segs=18)
    P.append(Part("neck", v, f, "skin", ["chest", "neck", "head"]))
    for s, x in (("L", 1), ("R", -1)):
        v, f = tube([V(0.53 * x, 0.0, 1.05), V(0.545 * x, -0.04, 0.88), V(0.55 * x, -0.06, 0.74)], [0.112, 0.105, 0.08], segs=16)
        P.append(Part(f"forearm_{s}", v, f, "forearm", [f"arm_lo_{s}", f"hand_{s}"]))
        v, f = ellipsoid((0.555 * x, -0.09, 0.65), (0.078, 0.108, 0.1))
        P.append(Part(f"palm_{s}", v, f, "hand", [f"arm_lo_{s}", f"hand_{s}"]))
        for k, yo in enumerate((-0.15, -0.09, -0.035, 0.02)):
            bone = f"index_{s}" if k == 0 else f"fing_{s}"
            pts = [V(0.56 * x, yo, 0.58), V(0.555 * x, yo - 0.012, 0.5), V(0.545 * x, yo - 0.022, 0.43)]
            v, f = tube(pts, [0.036, 0.032, 0.027], segs=10)
            P.append(Part(f"finger_{s}{k}", v, f, "hand", [f"hand_{s}", bone]))
            v, f = cone((0.545 * x, yo - 0.022, 0.43), (0.54 * x, yo - 0.05, 0.355), 0.018, segs=8)
            P.append(Part(f"claw_{s}{k}", v, f, "claw", [bone], group="claw"))
        v, f = tube([V(0.53 * x, -0.15, 0.68), V(0.535 * x, -0.2, 0.62), V(0.54 * x, -0.22, 0.57)], [0.038, 0.032, 0.028], segs=10)
        P.append(Part(f"thumb_{s}", v, f, "hand", [f"hand_{s}", f"fing_{s}"]))
        # pieds de léopard (digitigrades) qui sortent du pantalon
        v, f = tube([V(0.22 * x, 0.12, 0.24), V(0.22 * x, 0.04, 0.11), V(0.22 * x, -0.06, 0.05)], [0.088, 0.082, 0.078], segs=14)
        P.append(Part(f"foot_{s}", v, f, "foot", [f"leg_lo_{s}", f"foot_{s}"]))
        for k in range(4):
            a = (k - 1.5) * 0.047
            v, f = ellipsoid((0.22 * x + a, -0.13, 0.04), (0.032, 0.052, 0.037))
            P.append(Part(f"toe_{s}{k}", v, f, "foot", [f"foot_{s}", f"toe_{s}"]))
            v, f = cone((0.22 * x + a, -0.175, 0.04), (0.22 * x + a * 1.1, -0.245, 0.008), 0.015, segs=8)
            P.append(Part(f"tclaw_{s}{k}", v, f, "claw", [f"toe_{s}"], group="claw"))
    # ---- tête de léopard (dessinée à l'échelle humaine, grossie plus bas)
    v, f = ellipsoid((0, -0.15, 1.8), (0.125, 0.13, 0.125), rot_x(5))
    P.append(Part("skull", v, f, "head", ["neck", "head"]))
    v, f = ellipsoid((0, -0.2, 1.86), (0.1, 0.07, 0.06))
    P.append(Part("forehead", v, f, "head", ["head"]))
    for s, x in (("L", 1), ("R", -1)):
        v, f = ellipsoid((0.07 * x, -0.24, 1.73), (0.072, 0.065, 0.06))
        P.append(Part(f"cheek_{s}", v, f, "head", ["head", "jaw"]))
        v, f = ellipsoid((0.1 * x, -0.17, 1.94), (0.056, 0.024, 0.062), rot_y(-22 * x) @ rot_x(-12))
        P.append(Part(f"ear_{s}", v, f, "ear", ["head", f"ear_{s}"]))
        v, f = ellipsoid((0.05 * x, -0.265, 1.83), (0.05, 0.03, 0.022), rot_y(18 * x))
        P.append(Part(f"brow_{s}", v, f, "head", ["head"]))
        # favoris de fourrure blanche sur les joues
        v, f = cone((0.095 * x, -0.2, 1.725), (0.175 * x, -0.16, 1.685), 0.034, segs=10)
        P.append(Part(f"ctuft_{s}0", v, f, "head", ["head", "jaw"]))
        v, f = cone((0.1 * x, -0.17, 1.765), (0.18 * x, -0.13, 1.75), 0.03, segs=10)
        P.append(Part(f"ctuft_{s}1", v, f, "head", ["head"]))
        # crocs qui dépassent de la lèvre
        v, f = cone((0.024 * x, -0.314, 1.72), (0.023 * x, -0.323, 1.682), 0.009, segs=8)
        P.append(Part(f"fang_{s}", v, f, "fang", ["head"], group="claw"))
    v, f = ellipsoid((0, -0.275, 1.735), (0.062, 0.055, 0.055))
    P.append(Part("muzzle", v, f, "head", ["head"]))
    v, f = ellipsoid((0, -0.33, 1.765), (0.032, 0.02, 0.022))
    P.append(Part("nose", v, f, "head", ["head"]))
    v, f = ellipsoid((0, -0.26, 1.66), (0.055, 0.05, 0.04))
    P.append(Part("chin", v, f, "head", ["jaw"]))
    # ---- queue
    r = np.interp(np.linspace(0, 1, len(H_TAIL)), [0, 0.3, 1], [0.065, 0.052, 0.045])
    v, f = tube(H_TAIL, r, segs=12)
    P.append(Part("tail", v, f, "tail", ["hips"] + [f"tail_{i}" for i in range(H_TAIL_N)]))
    # ---- crinière de cheveux noirs bouclés : dessus, arrière et côtés de la tête (ni sur le visage ni devant les oreilles)
    k = 0
    for i in range(150):
        u = hsh(i * 3 + 1) * 2 - 1
        a = hsh(i * 3 + 2) * 2 * math.pi
        d = np.array((math.sqrt(1 - u * u) * math.cos(a), math.sqrt(1 - u * u) * math.sin(a), u))
        if (d[1] < -0.35 and d[2] < 0.75) or (d[1] < -0.05 and d[2] > 0.25):
            continue
        if d[2] < -0.45:
            continue
        c = np.array((0, -0.11, 1.82)) + d * np.array((0.17, 0.16, 0.15))
        if d[2] < 0.1 and d[1] > -0.2:
            c[2] -= 0.05 * (0.1 - d[2]) / 0.55
        rr = 0.034 + 0.02 * hsh(i * 7 + 5)
        v, f = ellipsoid(c, (rr, rr, rr), segs=12, rings=8)
        P.append(Part(f"curl_{k}", v, f, "hair", ["head"], group="hair"))
        k += 1
    for i, p in enumerate(P):
        if p.name.startswith(HEAD_PARTS):
            P[i] = Part(p.name, head_scale(p.verts), p.faces, p.region, p.bones, p.group)
    return P


C_SUIT = V(0.085, 0.085, 0.10)
C_LAPEL = V(0.17, 0.17, 0.2)
C_CUFF = V(0.42, 0.42, 0.46)
C_TIE = V(0.84, 0.85, 0.95)
C_TAN = V(0.98, 0.87, 0.52)
C_HAIR = V(0.05, 0.05, 0.06)


def paint_hybrid(P, N, R):
    """Renvoie (couleur complète, couleur sans taches, révélation des taches 0..1 : 0 = pas de tache)."""
    reg = np.array(REGIONS)[R]
    n = len(P)
    ax = np.abs(P[:, 0])
    z = P[:, 2]
    side = N[:, 0] * np.sign(P[:, 0] + 1e-9)
    col = np.tile(C_GOLD, (n, 1))
    fur = np.isin(reg, ["skin", "forearm", "tail", "head"])
    # fourrure blanche : devant du cou, bande intérieure des avant-bras (images), bas des joues
    w = (reg == "skin") * sm(0.1, -0.3, N[:, 1])
    w = np.maximum(w, (reg == "forearm") * sm(-0.05, -0.45, side))
    col = col * (1 - w[:, None]) + C_WHITE * w[:, None]
    col[np.isin(reg, ["hand", "foot"])] = C_TAN
    # costume
    suit = np.isin(reg, ["suit", "pants"])
    col[suit] = C_SUIT
    col[reg == "cuff"] = C_CUFF
    front = suit & (N[:, 1] < -0.2) & (P[:, 1] < 0.05)
    # grand V ouvert sur la fourrure blanche (bord en mèches), revers à peine plus clairs
    half = 0.25 * np.clip((z - 1.24) / 0.36, 0, 1) + 0.016 * np.abs(np.sin(z * 70.0))
    vee = front & (ax < half) & (z > 1.24)
    lapel = front & (ax >= half) & (ax < half + 0.05) & (z > 1.12)
    col[lapel] = C_LAPEL
    # haut du V : fourrure dorée tachetée sur les côtés du cou (images), blanc au milieu
    gold_v = vee & (ax > 0.13 + 0.12 * np.clip((1.62 - z) / 0.25, 0, 1))
    col[vee] = C_WHITE
    col[gold_v] = C_GOLD
    # cravate claire (nœud au fond du V), pochette à gauche du personnage (+X)
    tie = front & (ax < 0.022 + 0.016 * np.clip((1.24 - z) / 0.2, 0, 1)) & (z > 1.04) & (z < 1.27)
    col[tie] = C_TIE
    knot = front & (ax < 0.034) & (z > 1.22) & (z < 1.28)
    col[knot] = C_TIE * 0.92
    pocket = front & (P[:, 0] > 0.2) & (P[:, 0] < 0.31) & (z > 1.28) & (z < 1.315 + 0.014 * np.abs(np.sin(P[:, 0] * 90)))
    col[pocket] = C_TIE
    # crinière, griffes, crocs, oreilles (dos doré, dedans clair : images)
    hair = reg == "hair"
    col[hair] = C_HAIR + 0.06 * sm(0.3, 0.9, vnoise3(P, 40.0, 7))[hair, None]
    col[reg == "claw"] = C_CLAW
    col[reg == "fang"] = C_WHITE
    ear = reg == "ear"
    col[ear] = C_GOLD
    col[ear & (N[:, 1] < -0.25)] = C_EAR_IN
    headish = np.isin(reg, ["head", "ear", "hair"])
    Ph = np.where(headish[:, None], head_unscale(P), P)
    axh = np.abs(Ph[:, 0])
    plain = col.copy()
    # taches : fourrure dorée (avant-bras, cou, tête, queue) et haut doré du V ; beaucoup de rosettes en « C » (images)
    s, inside, rid = rosettes(P, N, 0.058, 3, 0.5)
    face_front = (reg == "head") & (Ph[:, 1] < -0.19) & (N[:, 1] < -0.3) & (axh < 0.08) & (Ph[:, 2] > 1.76)
    keep = (fur * (1 - sm(0.3, 0.6, w)) + gold_v * 1.0) * (reg != "ear") * ~face_front
    s = s * np.clip(keep, 0, 1)
    darker = inside * keep * 0.2
    col = col * (1 - darker[:, None]) + C_GOLD_D * 0.85 * darker[:, None]
    col = col * (1 - s[:, None]) + C_BLACK * s[:, None]
    reveal = np.where(s > 0.5, 0.12 + 0.88 * rid, 0.0)
    before = col.copy()
    out = []
    for c in (col, plain):
        out.append(face_features(Ph, N, c, eye_c=(0.052, 1.79), eye_r=(0.03, 0.017), tilt=20, nose_c=(-0.31, 1.765), nose_r=(0.034, 0.02),
                                 mouth=([(0.0, 1.745), (0.0, 1.715), (0.03, 1.705), (0.06, 1.715)], 0.005),
                                 tears=[([(0.03, 1.775), (0.035, 1.75), (0.042, 1.725)], 0.005)],
                                 brows=[((0.015, 1.815), (0.09, 1.835), 0.009),
                                        # rayures noires du front (images)
                                        ((0.0, 1.85), (0.0, 1.905), 0.007), ((0.03, 1.85), (0.02, 1.9), 0.006)],
                                 front_y=-0.2,
                                 white_face=(Ph[:, 2] < 1.745 - 0.35 * np.maximum(0, axh - 0.035)) & (axh < 0.1) & (reg == "head")))
    reveal[np.any(out[0] != before, axis=1)] = 0.0
    return out[0], out[1], reveal


# =========================================================================== fusion, régions, poids

def fuse(name, parts, voxel, ratio):
    """Fusionne les morceaux d'un groupe (remaillage voxel lissé, puis allégé) ; renvoie l'objet."""
    verts, faces = [], []
    for p in parts:
        off = len(verts)
        verts.extend(p.verts)
        faces.extend([tuple(i + off for i in fc) for fc in p.faces])
    ob = new_obj(name, verts, faces)
    remesh(ob, voxel, 10, ratio)
    return ob


def join_raw(name, parts):
    verts, faces = [], []
    for p in parts:
        off = len(verts)
        verts.extend(p.verts)
        faces.extend([tuple(i + off for i in fc) for fc in p.faces])
    ob = new_obj(name, verts, faces)
    return ob


def assign_parts(points, parts):
    """Pour chaque point, le morceau dont la surface est la plus proche."""
    best = np.full(len(points), -1)
    bd = np.full(len(points), 1e9)
    for pi, p in enumerate(parts):
        for i, q in enumerate(points):
            hit = p.bvh.find_nearest(Vector(q))
            if hit[0] is not None and hit[3] < bd[i]:
                bd[i] = hit[3]
                best[i] = pi
    return best


def seg_dist(p, a, b):
    ab = b - a
    t = np.clip(((p - a) @ ab) / max(1e-9, ab @ ab), 0, 1)
    q = a + t[:, None] * ab
    return np.linalg.norm(p - q, axis=1)


def weights(points, owner, parts, bones, nmax=4):
    """Poids d'os : inverse de la distance aux segments des os permis par le morceau du sommet ; 4 os au plus."""
    names = [b[0] for b in bones]
    idx = {n: i for i, n in enumerate(names)}
    heads = {b[0]: np.asarray(b[2], float) for b in bones}
    tails = {b[0]: np.asarray(b[3], float) for b in bones}
    n = len(points)
    bi = np.zeros((n, nmax), int)
    bw = np.zeros((n, nmax), float)
    for pi, p in enumerate(parts):
        sel = np.where(owner == pi)[0]
        if len(sel) == 0:
            continue
        P = points[sel]
        D = np.stack([seg_dist(P, heads[b], tails[b]) for b in p.bones], axis=1)
        W = 1.0 / (D + 0.015) ** 4
        order = np.argsort(-W, axis=1)[:, :nmax]
        Wk = np.take_along_axis(W, order, axis=1)
        Wk /= Wk.sum(axis=1, keepdims=True)
        Wk[Wk < 0.02] = 0
        Wk /= Wk.sum(axis=1, keepdims=True)
        for k in range(min(nmax, order.shape[1])):
            bi[sel, k] = [idx[p.bones[o]] for o in order[:, k]]
            bw[sel, k] = Wk[:, k]
    return bi, bw


# =========================================================================== UV et texture peinte

def uv_unwrap(ob, margin=0.004):
    activate(ob)
    bpy.ops.object.mode_set(mode="EDIT")
    bpy.ops.mesh.select_all(action="SELECT")
    bpy.ops.uv.smart_project(angle_limit=math.radians(55), island_margin=margin, area_weight=0.0, scale_to_bounds=True)
    bpy.ops.object.mode_set(mode="OBJECT")


def mesh_data(ob):
    """Sommets d'export (un par couple sommet / UV) : positions, normales, UV (v vers le bas), indice du sommet Blender ;
    faces (quads ; un triangle répète son dernier sommet)."""
    me = ob.data
    me.calc_loop_triangles()
    uvl = me.uv_layers.active.data
    key_to = {}
    src, uvs, faces = [], [], []
    for poly in me.polygons:
        if len(poly.vertices) > 4:
            continue
        ids = []
        for li in poly.loop_indices:
            vi = me.loops[li].vertex_index
            u, v = uvl[li].uv
            k = (vi, round(u, 5), round(v, 5))
            if k not in key_to:
                key_to[k] = len(src)
                src.append(vi)
                uvs.append((u, 1.0 - v))
            ids.append(key_to[k])
        if len(ids) == 3:
            ids.append(ids[2])
        faces.append(ids)
    co = np.array([v.co[:] for v in me.vertices], float)
    nr = np.array([v.normal[:] for v in me.vertices], float)
    src = np.array(src)
    return co, nr, src, np.array(uvs, float), np.array(faces, int)


def rasterize(uvs, faces, attrs, size, nearest_cols=None):
    """Peint les triangles en espace UV : pour chaque texel couvert, interpolation des attributs (N, K) des sommets.
    Renvoie (indices des texels (y, x), valeurs (M, K))."""
    W = H = size
    owner = np.full((H, W), -1, np.int32)
    out_ys, out_xs, out_vals = [], [], []
    tris = []
    for f in faces:
        tris.append((f[0], f[1], f[2]))
        if f[3] != f[2]:
            tris.append((f[0], f[2], f[3]))
    P = uvs * np.array((W, H))
    for (a, b, c) in tris:
        pa, pb, pc = P[a], P[b], P[c]
        x0, x1 = int(max(0, math.floor(min(pa[0], pb[0], pc[0]) - 1))), int(min(W - 1, math.ceil(max(pa[0], pb[0], pc[0]) + 1)))
        y0, y1 = int(max(0, math.floor(min(pa[1], pb[1], pc[1]) - 1))), int(min(H - 1, math.ceil(max(pa[1], pb[1], pc[1]) + 1)))
        if x1 < x0 or y1 < y0:
            continue
        xs, ys = np.meshgrid(np.arange(x0, x1 + 1) + 0.5, np.arange(y0, y1 + 1) + 0.5)
        d = (pb[1] - pc[1]) * (pa[0] - pc[0]) + (pc[0] - pb[0]) * (pa[1] - pc[1])
        if abs(d) < 1e-12:
            continue
        l0 = ((pb[1] - pc[1]) * (xs - pc[0]) + (pc[0] - pb[0]) * (ys - pc[1])) / d
        l1 = ((pc[1] - pa[1]) * (xs - pc[0]) + (pa[0] - pc[0]) * (ys - pc[1])) / d
        l2 = 1 - l0 - l1
        e = -0.02
        inside = (l0 >= e) & (l1 >= e) & (l2 >= e)
        if not inside.any():
            continue
        iy, ix = np.nonzero(inside)
        gy, gx = iy + y0, ix + x0
        L0, L1, L2 = l0[inside][:, None], l1[inside][:, None], l2[inside][:, None]
        vals = attrs[a] * L0 + attrs[b] * L1 + attrs[c] * L2
        if nearest_cols:
            pick = np.argmax(np.concatenate([L0, L1, L2], axis=1), axis=1)
            near = np.stack([attrs[a], attrs[b], attrs[c]])[pick]
            vals[:, nearest_cols] = near[:, nearest_cols]
        out_ys.append(gy)
        out_xs.append(gx)
        out_vals.append(vals)
    ys = np.concatenate(out_ys)
    xs = np.concatenate(out_xs)
    vals = np.concatenate(out_vals)
    # un texel peint plusieurs fois (bords) : la dernière valeur gagne, c'est sans importance
    return ys, xs, vals


def dilate(img, mask, n=6):
    """Étend les couleurs des îlots dans les marges (pas de liseré au filtrage ni aux mipmaps)."""
    img = img.copy()
    m = mask.copy()
    for _ in range(n):
        acc = np.zeros_like(img)
        cnt = np.zeros(m.shape, float)
        for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1), (1, 1), (-1, -1), (1, -1), (-1, 1)):
            sh = np.roll(np.roll(m, dy, 0), dx, 1)
            acc += np.roll(np.roll(img, dy, 0), dx, 1) * sh[..., None]
            cnt += sh
        grow = (~m) & (cnt > 0)
        img[grow] = acc[grow] / cnt[grow][:, None]
        m = m | grow
    return img


def write_png(path, rgba):
    """rgba : tableau (H, W, 4) 0..1, ligne 0 en haut."""
    h, w = rgba.shape[:2]
    img = bpy.data.images.new(os.path.basename(path), w, h, alpha=True)
    img.pixels.foreach_set(np.flipud(np.clip(rgba, 0, 1)).astype(np.float32).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def vnoise3(p, freq, seed=0):
    """Bruit lisse 3D bon marché (somme de sinus déphasés), environ -1..1."""
    p = np.asarray(p, float) * freq
    s = 0.0
    for k in range(4):
        a = np.array((hsh(seed + k * 3), hsh(seed + k * 3 + 1), hsh(seed + k * 3 + 2))) * 2 - 1
        a = a / (np.linalg.norm(a) + 1e-9)
        s = s + np.sin(p @ a * (1.0 + k * 0.73) + hsh(seed + 40 + k) * 6.28) / (1.0 + k * 0.6)
    return s / 2.2


def rosettes(P, N, cell, seed, solid_share=0.62, accept=None):
    """Taches de léopard calculées en 3D (aucune couture) : taches pleines ovales et irrégulières, rosettes ouvertes en
    « C ». Les centres des taches sont des points de la surface (un texel tiré au hasard par cellule de la grille) : une
    tache coupe toujours la peau en disque, même sur une patte fine. cell : taille des cellules ; accept(points) -> bool :
    taches gardées selon la position de leur centre (une tache est entière ou absente, jamais coupée).
    Renvoie (masque 0..1, intérieur des rosettes, hasard de la tache 0..1)."""
    q = P / cell
    base = np.floor(q).astype(np.int64)

    def key(c):
        return ((c[:, 0] + 4096) * 8192 + (c[:, 1] + 4096)) * 8192 + (c[:, 2] + 4096)

    # un centre par cellule occupée : le premier texel d'un ordre mélangé (une cellule sur sept reste vide)
    rng = np.random.default_rng(seed)
    order = rng.permutation(len(P))
    k_all = key(base)
    uk, first = np.unique(k_all[order], return_index=True)
    centers = q[order[first]]
    hk = (uk * 2654435761 + seed * 97531) & 0x7FFFFFFF
    alive = (hk % 7) != 0
    if accept is not None:
        alive &= accept(centers * cell)
    best = np.full(len(P), 1e9)
    bvec = np.zeros_like(P)
    bid = np.zeros(len(P), np.int64)
    for dx in (-1, 0, 1):
        for dy in (-1, 0, 1):
            for dz in (-1, 0, 1):
                kk = key(base + np.array((dx, dy, dz)))
                pos = np.clip(np.searchsorted(uk, kk), 0, len(uk) - 1)
                ok = (uk[pos] == kk) & alive[pos]
                d = q - centers[pos]
                dist = np.where(ok, np.linalg.norm(d, axis=1), 1e9)
                better = dist < best
                best[better] = dist[better]
                bvec[better] = d[better]
                bid[better] = hk[pos][better]
    rnd = (bid % 997) / 997.0
    rnd2 = (bid % 991) / 991.0
    rnd3 = (bid % 983) / 983.0
    # repère tangent pour l'angle autour du centre de la tache
    t = np.cross(N, np.array((0.0, 0.0, 1.0)))
    bad = np.linalg.norm(t, axis=1) < 1e-3
    t[bad] = (1.0, 0, 0)
    t /= np.linalg.norm(t, axis=1, keepdims=True)
    b = np.cross(N, t)
    ang = np.arctan2(np.einsum("ij,ij->i", bvec, b), np.einsum("ij,ij->i", bvec, t))
    wob = 0.07 * vnoise3(q, 1.7, seed + 5)
    # tache pleine : ovale orienté au hasard, bord irrégulier
    stretch = 1.0 + 0.3 * np.cos(2 * (ang - rnd3 * 6.28))
    rad = 0.2 + 0.12 * rnd2
    d_solid = best * stretch + wob
    m_solid = 1.0 - sm(rad - 0.03, rad + 0.03, d_solid)
    # rosette : anneau épais ouvert en « C » (1 ou 2 trous), centre à peine plus sombre (fait par l'appelant)
    lobes = 1 + (bid % 2)
    gap = np.cos(lobes * ang + rnd2 * 6.28 + 0.8 * vnoise3(q, 0.9, seed + 9))
    r_in, r_out = 0.17 + 0.05 * rnd2, 0.36 + 0.06 * rnd2
    d = best + wob
    ring = (1.0 - sm(r_out - 0.03, r_out + 0.03, d)) * sm(r_in - 0.03, r_in + 0.03, d)
    ring *= sm(-0.75, -0.5, gap)
    solid = rnd < solid_share
    inside = (~solid) * (1.0 - sm(r_in - 0.03, r_in + 0.02, d))
    rid = (bid % 977) / 977.0
    return np.where(solid, m_solid, ring), inside, rid


# =========================================================================== couleurs

C_GOLD = V(0.93, 0.68, 0.17)
C_GOLD_D = V(0.84, 0.53, 0.11)
C_WHITE = V(0.97, 0.95, 0.90)
C_BLACK = V(0.07, 0.055, 0.05)
C_NOSE = V(0.17, 0.1, 0.1)
C_EAR_IN = V(0.98, 0.92, 0.86)
C_CLAW = V(0.10, 0.10, 0.11)
C_EYE = V(1.0, 0.99, 0.95)
C_IRIS = V(0.99, 0.80, 0.16)
C_IRIS_D = V(0.95, 0.58, 0.08)


def seg2(px, pz, a, b):
    """Distance de (px, pz) au segment a-b (plan XZ)."""
    ax, az = a
    bx, bz = b
    vx, vz = bx - ax, bz - az
    t = np.clip(((px - ax) * vx + (pz - az) * vz) / max(1e-9, vx * vx + vz * vz), 0, 1)
    return np.hypot(px - (ax + t * vx), pz - (az + t * vz))


def polyline2(px, pz, pts):
    d = np.full(np.shape(px), 1e9)
    for a, b in zip(pts[:-1], pts[1:]):
        d = np.minimum(d, seg2(px, pz, a, b))
    return d


def face_features(P, N, col, eye_c, eye_r, tilt, nose_c, nose_r, mouth, tears, brows, front_y, white_face=None):
    """Visage de dessin animé peint par position (aucune dépendance aux morceaux) : yeux furieux (iris doré, pupille fendue,
    paupière noire), sourcils en biais, nez, bouche, traits de larmes. Seulement sur la face avant (y < front_y, normale vers -Y)."""
    front = (P[:, 1] < front_y) & (N[:, 1] < -0.15)
    ax = np.abs(P[:, 0])
    z = P[:, 2]
    if white_face is not None:
        col[front & white_face] = C_WHITE
    # yeux : ellipse penchée (coin intérieur plus bas : regard furieux)
    ca, sa = math.cos(math.radians(tilt)), math.sin(math.radians(tilt))
    ex, ez = ax - eye_c[0], z - eye_c[1]
    u = (ex * ca + ez * sa) / eye_r[0]
    w = (-ex * sa + ez * ca) / eye_r[1]
    r = np.sqrt(u * u + w * w)
    eye_in = front & (r < 1.0)
    rim = front & (r >= 1.0) & (r < 1.38 + 0.5 * (w > 0))
    col[rim] = C_BLACK
    # iris doré dégradé (plus orangé en haut), pupille fendue verticale, reflet blanc
    col[eye_in] = C_IRIS
    top = eye_in & (w > 0.25)
    col[top] = C_IRIS_D
    pupil = front & (np.hypot((ax - (eye_c[0] - eye_r[0] * 0.18)) / (eye_r[1] * 0.3), (z - eye_c[1]) / (eye_r[1] * 0.95)) < 1.0)
    col[pupil & eye_in] = C_BLACK
    glint = front & (np.hypot((ax - (eye_c[0] + eye_r[0] * 0.22)) / (eye_r[1] * 0.32), (z - eye_c[1] - eye_r[1] * 0.3) / (eye_r[1] * 0.32)) < 1.0)
    col[glint & eye_in] = C_EYE
    # sourcils
    for a, b, th in brows:
        col[front & (seg2(ax, z, a, b) < th)] = C_BLACK
    # nez
    nd = np.hypot(ax / nose_r[0], (z - nose_c[1]) / nose_r[1])
    col[front & (nd < 1.0) & (P[:, 1] < nose_c[0])] = C_NOSE
    # bouche et larmes
    col[front & (polyline2(ax, z, mouth[0]) < mouth[1])] = C_BLACK
    for pts, th in tears:
        col[front & (polyline2(ax, z, pts) < th)] = C_BLACK
    return col


def paint_leopard(P, N, R):
    """Couleur de chaque texel du léopard : P position de repos (Blender), N normale, R région (indice dans REGIONS)."""
    reg = np.array(REGIONS)[R]
    n = len(P)
    col = np.tile(C_GOLD, (n, 1))
    dorsal = 0.45 * sm(0.1, 0.7, N[:, 2]) * sm(0.85, 1.05, P[:, 2]) * (P[:, 1] > -0.85)
    col = col * (1 - dorsal[:, None]) + C_GOLD_D * dorsal[:, None]
    ax = np.abs(P[:, 0])
    white = np.zeros(n)
    # ventre, dessous du cou et poitrail
    white = np.maximum(white, sm(-0.1, -0.5, N[:, 2]) * sm(0.3, 0.55, P[:, 2]) * (P[:, 1] > -0.95))
    white = np.maximum(white, sm(-0.25, -0.65, N[:, 1]) * sm(0.98, 0.86, P[:, 2]) * sm(-0.42, -0.55, P[:, 1]) * (P[:, 1] > -0.85)
                       * sm(0.45, 0.6, P[:, 2]))
    # intérieur des pattes, bas des pattes et pattes (blancs comme sur l'image du wiki)
    inner = sm(-0.25, -0.6, N[:, 0] * np.sign(P[:, 0] + 1e-9)) * sm(0.62, 0.5, P[:, 2]) * (ax < 0.21)
    white = np.maximum(white, inner)
    white = np.maximum(white, sm(0.2, 0.13, P[:, 2]) * (ax > 0.1))
    # bas du visage : museau, menton, joues sous les yeux
    face = (P[:, 1] < -0.98) & (P[:, 2] < 1.115 - 0.25 * np.maximum(0, ax - 0.06)) & (ax < 0.22)
    white = np.maximum(white, face * 1.0)
    white = np.where(np.isin(reg, ["ear", "claw"]), 0.0, white)
    col = col * (1 - white[:, None]) + C_WHITE * white[:, None]
    # taches : grandes sur le corps, petites sur la tête, les pattes et la queue (deux champs, chaque tache entière)
    def small(X):
        return (X[:, 1] < -0.78) | (X[:, 2] < 0.55) | (X[:, 1] > 0.8)
    # bout de la queue : anneaux noirs (aussi sur la version sans taches)
    ring = (np.sin((P[:, 1] - 1.2) * 48.0) > 0.45) * sm(1.32, 1.5, P[:, 1]) * (reg == "tail")
    col = col * (1 - ring[:, None]) + C_BLACK * ring[:, None]
    plain = col.copy()
    s1, i1, r1 = rosettes(P, N, 0.13, 1, 0.55, lambda X: ~small(X))
    s2, i2, r2 = rosettes(P, N, 0.062, 2, 0.96, small)
    spots, inside = np.maximum(s1, s2), np.maximum(i1, i2)
    keep = (1 - sm(0.3, 0.6, white)) * (~np.isin(reg, ["ear", "claw", "fang"])) * (ring < 0.5)
    spots *= keep
    darker = inside * keep * 0.25
    col = col * (1 - darker[:, None]) + C_GOLD_D * 0.85 * darker[:, None]
    col = col * (1 - spots[:, None]) + C_BLACK * spots[:, None]
    reveal = np.where(spots > 0.5, 0.12 + 0.88 * np.where(s1 >= s2, r1, r2), 0.0)
    out = []
    before = col.copy()
    for c in (col, plain):
        # oreilles (dos noir, dedans clair), griffes, crocs ; visage
        ear = reg == "ear"
        c[ear] = C_BLACK
        c[ear & (N[:, 1] < -0.25)] = C_EAR_IN
        c[reg == "claw"] = C_CLAW
        c[reg == "fang"] = C_WHITE
        out.append(face_features(P, N, c, eye_c=(0.082, 1.158), eye_r=(0.046, 0.026), tilt=18, nose_c=(-1.16, 1.1), nose_r=(0.05, 0.03),
                                 mouth=([(0.0, 1.07), (0.0, 1.04), (0.035, 1.03), (0.075, 1.045)], 0.007),
                                 tears=[([(0.045, 1.13), (0.052, 1.1), (0.06, 1.07)], 0.007)],
                                 brows=[((0.03, 1.19), (0.13, 1.215), 0.012)], front_y=-1.0))
    reveal[np.any(out[0] != before, axis=1)] = 0.0
    return out[0], out[1], reveal


REGIONS = ["body", "head", "cheek", "ear", "eye", "muzzle", "nose", "leg", "paw", "tail", "claw",
           "suit", "cuff", "shirt", "tie", "hair", "skin", "pants", "forearm", "hand", "foot",
           "chest", "belly", "fang", "shin", "belt"]


def texture_for(co, nr, src, uvs, faces, region_of_vertex, painter, path):
    """Trois images : <nom>.png (pelage complet), <nom>_plain.png (sans taches) et <nom>_spots.png (taches seules, alpha =
    instant d'apparition de chaque tache pendant la transformation : 0.12 la première, 1 la dernière ; 0 hors des taches)."""
    attrs = np.concatenate([co[src], nr[src], region_of_vertex[src][:, None].astype(float)], axis=1)
    ys, xs, vals = rasterize(uvs, faces, attrs, TEX_SIZE, nearest_cols=[6])
    P = vals[:, 0:3]
    N = vals[:, 3:6]
    N /= np.linalg.norm(N, axis=1, keepdims=True) + 1e-9
    R = np.clip(np.rint(vals[:, 6]).astype(int), 0, len(REGIONS) - 1)
    full, plain, reveal = painter(P, N, R)
    mask = np.zeros((TEX_SIZE, TEX_SIZE), bool)
    mask[ys, xs] = True
    out = None
    for col, suffix in ((full, ""), (plain, "_plain")):
        img = np.zeros((TEX_SIZE, TEX_SIZE, 3))
        img[ys, xs] = col
        img = dilate(img, mask, 8)
        # coin réservé blanc pur (contour d'encre : la couleur du sommet donne le noir)
        img[0:4, 0:4] = 1.0
        rgba = np.concatenate([img, np.ones((TEX_SIZE, TEX_SIZE, 1))], axis=2)
        write_png(path.replace(".png", suffix + ".png"), rgba)
        if out is None:
            out = rgba
    sp = np.zeros((TEX_SIZE, TEX_SIZE, 4))
    sp[..., 0:3] = C_BLACK
    sp[ys, xs, 3] = reveal
    write_png(path.replace(".png", "_spots.png"), sp)
    log("textures", os.path.relpath(path, ROOT), f"{mask.mean() * 100:.0f}% couverte")
    return out


# =========================================================================== modèle complet (une forme)

class Model:
    pass


def build_model(tag, bones, parts, voxel, ratio, painter):
    log(f"{tag} : {len(parts)} morceaux")
    groups = {}
    for p in parts:
        groups.setdefault(p.group, []).append(p)
    obs = []
    for g, ps in groups.items():
        if g == "claw" or g.startswith("raw"):
            ob = join_raw(f"{tag}_{g}", ps)
        else:
            ob = fuse(f"{tag}_{g}", ps, voxel, ratio)
        obs.append((ob, ps))
    # un seul objet (les groupes restent séparés : rien ne se recoud entre eux)
    activate(obs[0][0])
    for ob, _ in obs[1:]:
        ob.select_set(True)
    bpy.ops.object.join()
    ob = obs[0][0]
    ob.name = tag
    # recalcul des normales vers l'extérieur
    bm = bmesh.new()
    bm.from_mesh(ob.data)
    bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 4])
    bm.to_mesh(ob.data)
    bm.free()
    for poly in ob.data.polygons:
        poly.use_smooth = True
    ob.data.update()
    uv_unwrap(ob)
    co, nr, src, uvs, faces = mesh_data(ob)
    log(f"{tag} : {len(co)} sommets Blender, {len(src)} sommets exportés, {len(faces)} faces")
    owner = assign_parts(co, parts)
    reg_idx = np.array([REGIONS.index(parts[o].region) for o in owner])
    bi, bw = weights(co, owner, parts, bones)
    tex = texture_for(co, nr, src, uvs, faces, reg_idx, painter, os.path.join(TEX_E, f"{tag}.png"))
    m = Model()
    m.tag, m.ob, m.bones, m.co, m.nr, m.src, m.uvs, m.faces = tag, ob, bones, co, nr, src, uvs, faces
    m.region, m.bi, m.bw, m.tex = reg_idx, bi, bw, tex
    return m


# =========================================================================== export

def E(v):
    """Blender (X, Y, Z) -> repère E (X, Z, Y)."""
    v = np.asarray(v, float)
    return v[..., [0, 2, 1]]


def write_nmesh(m, path):
    """NMSH v1 (gros-boutiste) : nb os, puis par os nom (UTF), parent (int), tête de repos E (3 float) ;
    nb sommets, nb faces ; positions E (3 f), normales E (3 f), UV (2 f), 4 indices d'os (u8), 4 poids (f), région (u8) ;
    faces : 4 indices (int) chacune (un triangle répète son dernier sommet ; ordre des sommets de Blender)."""
    names = [b[0] for b in m.bones]
    with open(path, "wb") as f:
        f.write(b"NMSH")
        f.write(struct.pack(">i", 1))
        f.write(struct.pack(">i", len(names)))
        for b in m.bones:
            nb = b[0].encode("utf-8")
            f.write(struct.pack(">H", len(nb)))
            f.write(nb)
            f.write(struct.pack(">i", names.index(b[1]) if b[1] else -1))
            f.write(E(b[2]).astype(">f4").tobytes())
        n = len(m.src)
        f.write(struct.pack(">ii", n, len(m.faces)))
        f.write(E(m.co[m.src]).astype(">f4").tobytes())
        f.write(E(m.nr[m.src]).astype(">f4").tobytes())
        f.write(m.uvs.astype(">f4").tobytes())
        f.write(m.bi[m.src].astype(np.uint8).tobytes())
        f.write(m.bw[m.src].astype(">f4").tobytes())
        f.write(m.region[m.src].astype(np.uint8).tobytes())
        f.write(m.faces.astype(">i4").tobytes())
    log("écrit", os.path.relpath(path, ROOT), f"{os.path.getsize(path) // 1024} Kio")


# =========================================================================== aperçus (Workbench)

def tex_material(name, path):
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    tn = nt.nodes.new("ShaderNodeTexImage")
    tn.image = bpy.data.images.load(path, check_existing=True)
    tn.interpolation = "Closest"
    nt.links.new(tn.outputs["Color"], nt.nodes.get("Principled BSDF").inputs["Base Color"])
    return mat


def setup_render(w, h, bg=(0.55, 0.62, 0.7)):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sc.display.shading.light = "STUDIO"
    sc.display.shading.color_type = "TEXTURE"
    sc.display.shading.show_object_outline = True
    sc.display.shading.object_outline_color = (0, 0, 0)
    sc.display.shading.show_cavity = False
    sc.display.shading.background_type = "VIEWPORT"
    sc.display.shading.background_color = bg
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.resolution_percentage = 100
    sc.render.film_transparent = False
    sc.view_settings.view_transform = "Standard"


def look_cam(name, loc, target, lens=50.0, ortho=None):
    cam = bpy.data.objects.get(name)
    if cam is None:
        cam = bpy.data.objects.new(name, bpy.data.cameras.new(name))
        COLL.objects.link(cam)
    cam.location = Vector(loc)
    d = Vector(target) - Vector(loc)
    cam.rotation_mode = "QUATERNION"
    cam.rotation_quaternion = d.to_track_quat("-Z", "Y")
    if ortho:
        cam.data.type = "ORTHO"
        cam.data.ortho_scale = ortho
    else:
        cam.data.type = "PERSP"
        cam.data.lens = lens
    bpy.context.scene.camera = cam
    return cam


def render_to(path):
    bpy.context.scene.render.filepath = path
    bpy.ops.render.render(write_still=True)


def preview_views(tag, center, dist, height=0.4, views=((-60, "34"), (-90, "cote"), (0, "face"), (-150, "dos"))):
    """Vues autour du modèle (angle depuis -Y, sens horaire vu de dessus)."""
    for ang, name in views:
        a = math.radians(ang)
        loc = (center[0] + math.sin(a) * dist, center[1] - math.cos(a) * dist, center[2] + height)
        look_cam("cam", loc, center, 50)
        render_to(os.path.join(OUT, f"{tag}_{name}.png"))


# =========================================================================== animations

# Chaque os a, au repos, l'orientation de l'armature (repère commun) : une pose donne, par os, une rotation relative à son
# parent exprimée dans les axes de l'armature (X = gauche du personnage, Y = arrière, Z = haut), une échelle uniforme (autour
# de sa tête) et un décalage pour la racine. La cinématique directe donne par os (R, s, tête posée) ; la matrice de peau est
# T(tête posée) · R · s · T(-tête de repos). Rappel des signes (os vers le bas : jambe, bras) : rx < 0 = vers l'avant ;
# os vers le haut (dos) : rx > 0 = penché en avant ; os vers l'avant (cou du léopard) : rx > 0 = nez vers le bas ;
# rz > 0 = tourne vers la gauche du personnage ; os vers l'arrière (queue) : rx > 0 = relève.

SIDES = (("L", 1), ("R", -1))


def deg_rot(rx=0.0, ry=0.0, rz=0.0):
    return rot_z(rz) @ rot_y(ry) @ rot_x(rx)


class Pose:
    def __init__(self):
        self.ang = {}
        self.sc = {}
        self.loc = np.zeros(3)
        self.lift = 0.0       # hauteur ajoutée après la mise au sol (phase de vol)
        self.ground = 1.0     # 1 = pattes d'appui posées au sol, 0 = en l'air (saut)

    def r(self, bone, rx=0.0, ry=0.0, rz=0.0):
        a = self.ang.setdefault(bone, np.zeros(3))
        a += (rx, ry, rz)
        return self

    def s(self, bone, k):
        self.sc[bone] = self.sc.get(bone, 1.0) * k
        return self


def mix(a, b, t):
    """Pose intermédiaire (angles, échelles, décalages interpolés linéairement)."""
    p = Pose()
    for k in set(a.ang) | set(b.ang):
        p.ang[k] = a.ang.get(k, np.zeros(3)) * (1 - t) + b.ang.get(k, np.zeros(3)) * t
    for k in set(a.sc) | set(b.sc):
        p.sc[k] = a.sc.get(k, 1.0) * (1 - t) + b.sc.get(k, 1.0) * t
    p.loc = a.loc * (1 - t) + b.loc * t
    p.lift = a.lift * (1 - t) + b.lift * t
    p.ground = a.ground * (1 - t) + b.ground * t
    return p


def ease(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def keyed(t, keys):
    """keys : [(instant, pose), ...] croissants ; passage adouci (smoothstep) d'une clé à la suivante."""
    if t <= keys[0][0]:
        return keys[0][1]
    for (t0, p0), (t1, p1) in zip(keys[:-1], keys[1:]):
        if t <= t1:
            return mix(p0, p1, ease((t - t0) / max(1e-6, t1 - t0)))
    return keys[-1][1]


def kv(t, keys, period=None):
    """Valeur scalaire par clés adoucies (boucle si period)."""
    if period:
        t = t % period
    if t <= keys[0][0]:
        return keys[0][1]
    for (t0, v0), (t1, v1) in zip(keys[:-1], keys[1:]):
        if t <= t1:
            return v0 + (v1 - v0) * ease((t - t0) / max(1e-6, t1 - t0))
    return keys[-1][1]


def bump(t, a, b):
    """0 -> 1 -> 0 entre a et b."""
    if t <= a or t >= b:
        return 0.0
    return math.sin(math.pi * (t - a) / (b - a))


def fk(bones, pose):
    rest = {b[0]: np.asarray(b[2], float) for b in bones}
    out = {}
    for name, parent, head, tail in bones:
        a = pose.ang.get(name)
        Rl = deg_rot(*a) if a is not None else np.eye(3)
        sl = pose.sc.get(name, 1.0)
        if parent is None:
            R, s, h = Rl, sl, rest[name] + pose.loc
        else:
            Rp, sp, hp = out[parent]
            R, s, h = Rp @ Rl, sp * sl, hp + sp * (Rp @ (rest[name] - rest[parent]))
        out[name] = (R, s, h)
    return out


def xform(out, rest, bone, p):
    R, s, h = out[bone]
    return h + s * (R @ (np.asarray(p, float) - rest[bone]))


def solve(bones, pose, contacts, rest_z):
    """Cinématique directe puis mise au sol : la plus basse des pattes de contact revient à sa hauteur de repos."""
    rest = {b[0]: np.asarray(b[2], float) for b in bones}
    out = fk(bones, pose)
    zs = [xform(out, rest, b, p)[2] for b, p in contacts]
    dz = (rest_z - min(zs)) * pose.ground + pose.lift
    return {k: (R, s, h + np.array((0.0, 0.0, dz))) for k, (R, s, h) in out.items()}


def leg_cycle(p, beta):
    """Cycle d'une patte (p 0..1) : appui (p < beta) de l'avant (+1) vers l'arrière (-1), puis retour en l'air.
    Renvoie (balancement -1..1, levée 0..1)."""
    p = p % 1.0
    if p < beta:
        return 1.0 - 2.0 * p / beta, 0.0
    u = (p - beta) / (1.0 - beta)
    return -1.0 + 2.0 * (0.5 - 0.5 * math.cos(math.pi * u)), math.sin(math.pi * u)


def tail_wave(P, n, t, period, amp, lift=0.0, phase=0.0, lag=0.45, curl=0.0, tip=0.0):
    """Queue souple : ondulation latérale qui se propage vers le bout, levée à la base, bout recourbé."""
    for i in range(n):
        k = (i + 1) / n
        w = math.sin(2 * math.pi * (t / period + phase) - i * lag)
        P.r(f"tail_{i}", rx=lift * (1 - k) / max(1.0, (n - 1) / 2.0) + curl * k * k + tip * (k > 0.7),
            rz=amp * (0.35 + 0.65 * k) * w)


# ----------------------------------------------------------------------------------------------- hybride (Lucci)

H_CONTACTS = [(f"toe_{s}", (0.22 * x, -0.2, 0.03)) for s, x in SIDES] + [(f"foot_{s}", (0.22 * x, -0.05, 0.05)) for s, x in SIDES]
H_GROUND = 0.03


def h_stance(P, low=0.0, lean=0.0, arms=1.0):
    """Posture de prédateur des images : voûté, genoux fléchis et écartés, bras ballants vers l'avant, griffes prêtes."""
    hip, sp, ch = 8 + 10 * low + 0.3 * lean, 8 + 10 * low + 0.35 * lean, 6 + 8 * low + 0.35 * lean
    P.r("hips", rx=hip)
    P.r("spine", rx=sp)
    P.r("chest", rx=ch)
    tot = hip + sp + ch
    P.r("neck", rx=-0.42 * tot)
    P.r("head", rx=-0.5 * tot + 6)
    for s, x in SIDES:
        thigh, knee = -30 - 42 * low, 48 + 66 * low
        P.r(f"leg_up_{s}", rx=thigh - hip, ry=-12 * x)
        P.r(f"leg_lo_{s}", rx=knee, ry=10 * x)
        P.r(f"foot_{s}", rx=-(thigh + knee))
        P.r(f"sh_{s}", rz=-7 * x * arms)
        P.r(f"arm_up_{s}", rx=(-tot - 12) * arms, ry=-14 * x * arms)
        P.r(f"arm_lo_{s}", rx=-30 * arms)
        P.r(f"hand_{s}", rx=-8 * arms, ry=8 * x * arms)
        P.r(f"index_{s}", ry=22 * x * arms)
        P.r(f"fing_{s}", ry=28 * x * arms)
    return tot


def h_idle(t):
    P = Pose()
    h_stance(P)
    b = math.sin(2 * math.pi * t / 40)                 # respiration
    P.r("chest", rx=-2.0 * b)
    P.r("neck", rx=1.2 * b)
    for s, x in SIDES:
        P.r(f"sh_{s}", ry=-2.0 * x * b)                # épaules qui se soulèvent
        P.r(f"arm_up_{s}", rx=1.5 * b)
        g = 0.5 + 0.5 * math.sin(2 * math.pi * (t / 80 + (0.25 if x > 0 else 0.6)))
        P.r(f"index_{s}", ry=12 * x * g)               # griffes qui se serrent
        P.r(f"fing_{s}", ry=14 * x * g)
    look = kv(t, [(0, 0), (12, 0), (20, 18), (36, 18), (44, -14), (60, -14), (68, 0), (80, 0)])
    P.r("head", rz=look, rx=-0.15 * abs(look))
    P.r("neck", rz=0.35 * look)
    P.r("ear_L", rx=-28 * bump(t, 28, 33))             # frémissements d'oreilles
    P.r("ear_R", rx=-28 * bump(t, 54, 59) - 18 * bump(t, 61, 65))
    tail_wave(P, H_TAIL_N, t, 80, 11)
    return P


def h_walk(t, L=32, low=0.0, amp=1.0, lean=6.0):
    P = Pose()
    h_stance(P, low=low, lean=lean)
    ph = 2 * math.pi * t / L
    sn, cs = math.sin(ph), math.cos(ph)
    for s, x in SIDES:
        sw = x * sn
        lf = max(0.0, x * cs)
        th = -28 * amp * sw - 12 * amp * lf
        kn = 42 * amp * lf + 6 * amp * max(0.0, -sw)
        P.r(f"leg_up_{s}", rx=th)
        P.r(f"leg_lo_{s}", rx=kn)
        P.r(f"foot_{s}", rx=-(th + kn) * 0.8 - 18 * amp * lf)
        P.r(f"arm_up_{s}", rx=26 * amp * sw)
        P.r(f"arm_lo_{s}", rx=-14 * amp * max(0.0, -sw))
    P.r("hips", rz=-6 * amp * sn, ry=3 * amp * cs)
    P.r("spine", rz=2 * amp * sn)
    P.r("chest", rz=8 * amp * sn)
    P.r("head", rz=-7 * amp * sn)
    P.r("neck", rx=2.5 * math.cos(2 * ph))
    tail_wave(P, H_TAIL_N, t, L, 13, phase=0.5)
    return P


def h_run(t, L=20, amp=1.0, lean=26.0):
    P = Pose()
    h_stance(P, low=0.15, lean=lean, arms=0.6)
    ph = 2 * math.pi * t / L
    sn, cs = math.sin(ph), math.cos(ph)
    for s, x in SIDES:
        sw = x * sn
        lf = max(0.0, x * cs)
        th = -40 * amp * sw - 20 * amp * lf
        kn = 75 * amp * lf + 10 * amp * max(0.0, -sw)
        P.r(f"leg_up_{s}", rx=th)
        P.r(f"leg_lo_{s}", rx=kn)
        P.r(f"foot_{s}", rx=-(th + kn) * 0.7 - 25 * amp * lf)
        P.r(f"arm_up_{s}", rx=38 * amp * sw - 10)
        P.r(f"arm_lo_{s}", rx=-55 - 25 * amp * max(0.0, -sw))
        P.r(f"index_{s}", ry=10 * x)
    P.r("hips", rz=-8 * amp * sn)
    P.r("chest", rz=12 * amp * sn)
    P.r("head", rz=-10 * amp * sn)
    P.lift = 0.05 * amp * abs(math.sin(ph))
    tail_wave(P, H_TAIL_N, t, L, 8, lift=28, phase=0.5)
    return P


def h_crouch(t):
    P = Pose()
    tot = h_stance(P, low=1.0, lean=12)
    b = math.sin(2 * math.pi * t / 30)
    P.r("chest", rx=-1.5 * b)
    P.r("head", rx=-8)
    for s, x in SIDES:
        P.r(f"arm_up_{s}", rx=-22)                     # griffes près du sol
        P.r(f"arm_lo_{s}", rx=-10)
    P.r("ear_L", rx=-10)
    P.r("ear_R", rx=-10)
    tail_wave(P, H_TAIL_N, t, 60, 6, curl=10)
    return P


def h_fall_pose(t):
    P = Pose()
    h_stance(P, lean=-6, arms=0.4)
    for s, x in SIDES:
        P.r(f"leg_up_{s}", rx=-18)
        P.r(f"leg_lo_{s}", rx=26)
        P.r(f"arm_up_{s}", rx=-30, ry=-50 * x)          # bras écartés, griffes ouvertes
        P.r(f"arm_lo_{s}", rx=-30)
        P.r(f"index_{s}", ry=-10 * x)
        P.r(f"fing_{s}", ry=-12 * x)
        P.r(f"ear_{s}", rx=-30)
    P.ground = 0.0
    tail_wave(P, H_TAIL_N, t, 16, 14, lift=45)
    return P


def h_jump(t):
    crouch = Pose()
    h_stance(crouch, low=0.9, lean=10)
    for s, x in SIDES:
        crouch.r(f"arm_up_{s}", rx=40)
    tail_wave(crouch, H_TAIL_N, t, 16, 8)
    push = Pose()
    h_stance(push, low=0.0, lean=-4, arms=0.2)
    for s, x in SIDES:
        push.r(f"leg_up_{s}", rx=26)
        push.r(f"leg_lo_{s}", rx=-40)
        push.r(f"foot_{s}", rx=30)
        push.r(f"arm_up_{s}", rx=-120, ry=-20 * x)
        push.r(f"arm_lo_{s}", rx=-20)
    push.ground = 0.6
    tail_wave(push, H_TAIL_N, t, 16, 6, lift=30)
    return keyed(t, [(0, h_stance_pose()), (3, crouch), (5, push), (10, h_fall_pose(t))])


def h_stance_pose():
    P = Pose()
    h_stance(P)
    return P


def h_land(t):
    hit = Pose()
    h_stance(hit, low=1.25, lean=28)
    for s, x in SIDES:
        hit.r(f"arm_up_{s}", rx=-35, ry=-12 * x)
        hit.r(f"arm_lo_{s}", rx=-20)
    tail_wave(hit, H_TAIL_N, t, 16, 10, lift=-10)
    return keyed(t, [(0, h_fall_pose(t)), (2, hit), (12, h_idle(t))])


def h_transform(t, L=30):
    """Métamorphose humain -> hybride : petit et droit (taille humaine), se recroqueville, explose en rugissant (pecs en
    avant, bras écartés, tête en arrière), la queue jaillit et les oreilles poussent, puis retombe en garde."""
    human = Pose()
    human.s("root", 0.8).s("sh_L", 0.72).s("sh_R", 0.72).s("hand_L", 0.7).s("hand_R", 0.7)
    human.s("tail_0", 0.02).s("ear_L", 0.05).s("ear_R", 0.05).s("head", 0.85)
    for s, x in SIDES:
        human.r(f"arm_up_{s}", ry=4 * x)
    hunch = Pose()
    hunch.s("root", 0.86).s("sh_L", 0.85).s("sh_R", 0.85).s("hand_L", 0.85).s("hand_R", 0.85)
    hunch.s("tail_0", 0.25).s("ear_L", 0.3).s("ear_R", 0.3).s("head", 0.9)
    hunch.r("spine", rx=24).r("chest", rx=18).r("neck", rx=10).r("head", rx=20)
    for s, x in SIDES:
        hunch.r(f"leg_up_{s}", rx=-30, ry=-6 * x).r(f"leg_lo_{s}", rx=50).r(f"foot_{s}", rx=-20)
        hunch.r(f"arm_up_{s}", rx=-60, ry=10 * x).r(f"arm_lo_{s}", rx=-80).r(f"hand_{s}", ry=20 * x)
        hunch.r(f"index_{s}", ry=40 * x).r(f"fing_{s}", ry=45 * x)
    tail_wave(hunch, H_TAIL_N, 0, 10, 0, curl=60)
    roar = Pose()
    roar.s("root", 1.05).s("sh_L", 1.12).s("sh_R", 1.12).s("hand_L", 1.1).s("hand_R", 1.1)
    roar.s("ear_L", 1.25).s("ear_R", 1.25).s("head", 1.04)
    roar.r("hips", rx=-4).r("spine", rx=-10).r("chest", rx=-14).r("neck", rx=-12).r("head", rx=-30)
    for s, x in SIDES:
        roar.r(f"leg_up_{s}", rx=-24, ry=-16 * x).r(f"leg_lo_{s}", rx=44, ry=12 * x).r(f"foot_{s}", rx=-20)
        roar.r(f"sh_{s}", rz=8 * x)
        roar.r(f"arm_up_{s}", rx=-10, ry=-62 * x).r(f"arm_lo_{s}", rx=-95).r(f"hand_{s}", ry=-10 * x)
        roar.r(f"index_{s}", ry=-15 * x).r(f"fing_{s}", ry=-18 * x)
    tail_wave(roar, H_TAIL_N, 0, 10, 0, lift=70, curl=-20)
    settle = h_idle(0)
    settle.s("root", 0.98)
    return keyed(t, [(0, human), (6, hunch), (13, roar), (20, settle), (L, h_idle(0))])


H_CLIPS = [
    ("idle", 80, True, h_idle),
    ("walk", 32, True, lambda t: h_walk(t)),
    ("run", 20, True, lambda t: h_run(t, 20, 0.8, 18)),
    ("sprint", 16, True, lambda t: h_run(t, 16, 1.0, 34)),
    ("crouch", 60, True, h_crouch),
    ("crouch_walk", 40, True, lambda t: h_walk(t, 40, low=1.0, amp=0.7, lean=14)),
    ("jump", 10, False, h_jump),
    ("fall", 16, True, h_fall_pose),
    ("land", 12, False, h_land),
    ("transform", 30, False, h_transform),
]


# ----------------------------------------------------------------------------------------------- léopard complet

L_CONTACTS = ([(f"fl_paw_{s}", (0.2 * x, -0.54, 0.0)) for s, x in SIDES] + [(f"fl_paw_{s}", (0.2 * x, -0.64, 0.02)) for s, x in SIDES]
              + [(f"hl_paw_{s}", (0.2 * x, 0.47, 0.0)) for s, x in SIDES] + [(f"hl_paw_{s}", (0.2 * x, 0.38, 0.02)) for s, x in SIDES])
L_GROUND = 0.0


def l_stance(P, low=0.0, front_low=None):
    fl = low if front_low is None else front_low
    for s, x in SIDES:
        P.r(f"fl_up_{s}", rx=12 + 28 * fl)
        P.r(f"fl_lo_{s}", rx=-22 - 52 * fl)
        P.r(f"fl_paw_{s}", rx=10 + 24 * fl)
        P.r(f"hl_up_{s}", rx=-8 - 26 * low)
        P.r(f"hl_mid_{s}", rx=14 + 44 * low)
        P.r(f"hl_lo_{s}", rx=-8 - 22 * low)
    P.r("neck", rx=4 + 14 * fl)
    P.r("head", rx=-6 - 12 * fl)


def l_stance_pose():
    P = Pose()
    l_stance(P)
    return P


def l_idle(t):
    P = Pose()
    l_stance(P)
    b = math.sin(2 * math.pi * t / 34)               # respiration
    P.r("spine", rx=-1.2 * b)
    P.r("chest", rx=1.5 * b)
    look = kv(t, [(0, 0), (16, 0), (24, 22), (44, 22), (52, -8), (60, -8), (66, -26), (84, -26), (92, 0), (100, 0)])
    tilt = kv(t, [(0, 0), (44, 0), (48, 10), (56, 10), (60, 0), (100, 0)])
    P.r("neck", rz=0.45 * look)
    P.r("head", rz=0.55 * look, ry=tilt)
    P.r("ear_L", rx=-30 * bump(t, 20, 25) - 20 * bump(t, 70, 74))
    P.r("ear_R", rx=-30 * bump(t, 48, 53))
    tail_wave(P, L_TAIL_N, t, 50, 12, curl=8 * math.sin(2 * math.pi * t / 100))
    return P


def l_gait(P, t, L, phases, beta, af, ah, lf_f=1.0, lf_h=1.0):
    for s, x in SIDES:
        sw, lf = leg_cycle(t / L + phases[("f", s)], beta)
        P.r(f"fl_up_{s}", rx=-af * sw + 8 * lf)
        P.r(f"fl_lo_{s}", rx=60 * lf * lf_f)
        P.r(f"fl_paw_{s}", rx=50 * lf * lf_f)
        sw, lf = leg_cycle(t / L + phases[("h", s)], beta)
        P.r(f"hl_up_{s}", rx=-ah * sw - 12 * lf * lf_h)
        P.r(f"hl_mid_{s}", rx=34 * lf * lf_h)
        P.r(f"hl_lo_{s}", rx=-26 * lf * lf_h)
        P.r(f"hl_paw_{s}", rx=34 * lf * lf_h)


def l_walk(t, L=40, low=0.0, amp=1.0):
    P = Pose()
    l_stance(P, low=low)
    l_gait(P, t, L, {("h", "L"): 0.0, ("f", "L"): 0.25, ("h", "R"): 0.5, ("f", "R"): 0.75}, 0.65, 22 * amp, 20 * amp)
    ph = 2 * math.pi * t / L
    P.r("spine", rz=3.5 * math.sin(ph))
    P.r("chest", rz=-3.5 * math.sin(ph))
    P.r("neck", rz=2 * math.sin(ph), rx=2.5 * math.sin(2 * ph))
    P.r("head", rz=-3 * math.sin(ph), rx=-2.5 * math.sin(2 * ph))
    tail_wave(P, L_TAIL_N, t, L, 10, phase=0.25)
    return P


def l_run(t, L=22):
    """Trot : paires diagonales, deux suspensions par cycle."""
    P = Pose()
    l_stance(P, low=0.15)
    l_gait(P, t, L, {("f", "L"): 0.0, ("h", "R"): 0.0, ("f", "R"): 0.5, ("h", "L"): 0.5}, 0.45, 32, 30)
    ph = 2 * math.pi * t / L
    P.lift = 0.035 * abs(math.sin(ph))
    P.r("neck", rx=-3 * math.cos(2 * ph))
    tail_wave(P, L_TAIL_N, t, L, 7, lift=18, phase=0.25)
    return P


def l_sprint(t, L=14):
    """Galop rotatoire : le dos se plie (pattes rassemblées) et s'étire (pattes tendues), longue suspension."""
    P = Pose()
    l_stance(P, low=0.1)
    l_gait(P, t, L, {("f", "L"): 0.0, ("f", "R"): 0.08, ("h", "R"): 0.5, ("h", "L"): 0.58}, 0.32, 50, 46, 1.1, 1.1)
    p = t / L
    flex = 13 * math.cos(2 * math.pi * (p - 0.42))
    P.r("spine", rx=0.5 * flex)
    P.r("chest", rx=0.5 * flex)
    for s, x in SIDES:
        P.r(f"fl_up_{s}", rx=-flex)
    P.r("neck", rx=-0.8 * flex - 6)
    P.r("head", rx=4)
    P.lift = 0.09 * (0.5 + 0.5 * math.cos(2 * math.pi * (p - 0.42)))
    for s, x in SIDES:
        P.r(f"ear_{s}", rx=-25)
    tail_wave(P, L_TAIL_N, t, L, 5, lift=42, phase=0.1, curl=-10 * math.cos(2 * math.pi * p))
    return P


def l_crouch(t):
    """Affût : tout bas, tête tendue vers l'avant, bout de queue qui frétille."""
    P = Pose()
    l_stance(P, low=1.0)
    P.r("neck", rx=8)
    P.r("head", rx=-10)
    b = math.sin(2 * math.pi * t / 30)
    P.r("chest", rx=1.2 * b)
    for i in range(L_TAIL_N):
        k = (i + 1) / L_TAIL_N
        P.r(f"tail_{i}", rx=-6 * (1 - k), rz=(k > 0.6) * 14 * math.sin(2 * math.pi * t / 15 - i * 0.8))
    P.r("ear_L", rx=10)
    P.r("ear_R", rx=10)
    return P


def l_fall_pose(t):
    P = Pose()
    for s, x in SIDES:
        P.r(f"fl_up_{s}", rx=-42)
        P.r(f"fl_lo_{s}", rx=-12)
        P.r(f"fl_paw_{s}", rx=20)
        P.r(f"hl_up_{s}", rx=-26)
        P.r(f"hl_mid_{s}", rx=26)
        P.r(f"hl_lo_{s}", rx=-10)
        P.r(f"ear_{s}", rx=-30)
    P.r("spine", rx=-4)
    P.r("neck", rx=-6)
    P.ground = 0.0
    tail_wave(P, L_TAIL_N, t, 14, 12, lift=36)
    return P


def l_jump(t):
    crouch = Pose()
    l_stance(crouch, low=1.0)
    crouch.r("neck", rx=10)
    tail_wave(crouch, L_TAIL_N, t, 20, 6)
    push = Pose()
    for s, x in SIDES:
        push.r(f"fl_up_{s}", rx=-78).r(f"fl_lo_{s}", rx=-12).r(f"fl_paw_{s}", rx=30)
        push.r(f"hl_up_{s}", rx=46).r(f"hl_mid_{s}", rx=-34).r(f"hl_lo_{s}", rx=26).r(f"hl_paw_{s}", rx=30)
        push.r(f"ear_{s}", rx=-30)
    push.r("spine", rx=-10).r("chest", rx=-6).r("neck", rx=-14)
    push.ground = 0.5
    tail_wave(push, L_TAIL_N, t, 20, 3, lift=46)
    return keyed(t, [(0, l_stance_pose()), (3, crouch), (5, push), (10, l_fall_pose(t))])


def l_land(t):
    hit = Pose()
    l_stance(hit, low=0.7, front_low=1.3)
    hit.r("neck", rx=14).r("head", rx=-8).r("spine", rx=6)
    tail_wave(hit, L_TAIL_N, t, 20, 10, lift=20)
    return keyed(t, [(0, l_fall_pose(t)), (2, hit), (12, l_idle(t))])


def l_transform(t, L=34):
    """Métamorphose vers le léopard : debout sur les pattes arrière comme un humain (taille humaine), il se plie, bascule en
    avant, retombe sur les pattes avant, la queue jaillit, puis il s'ébroue et se met en garde."""
    up = Pose()
    up.s("root", 0.85).s("tail_0", 0.02).s("ear_L", 0.1).s("ear_R", 0.1)
    up.r("hips", rx=-78)
    up.r("spine", rx=-4).r("neck", rx=58).r("head", rx=22)
    for s, x in SIDES:
        up.r(f"hl_up_{s}", rx=74).r(f"hl_mid_{s}", rx=-14).r(f"hl_lo_{s}", rx=6)
        up.r(f"fl_up_{s}", rx=80, ry=-6 * x).r(f"fl_lo_{s}", rx=-10).r(f"fl_paw_{s}", rx=-10)
    bend = Pose()
    bend.s("root", 0.9).s("tail_0", 0.2).s("ear_L", 0.4).s("ear_R", 0.4)
    bend.r("hips", rx=-58)
    bend.r("spine", rx=18).r("chest", rx=14).r("neck", rx=30).r("head", rx=10)
    for s, x in SIDES:
        bend.r(f"hl_up_{s}", rx=40).r(f"hl_mid_{s}", rx=24).r(f"hl_lo_{s}", rx=-14)
        bend.r(f"fl_up_{s}", rx=-10).r(f"fl_lo_{s}", rx=-60).r(f"fl_paw_{s}", rx=30)
    tail_wave(bend, L_TAIL_N, 0, 10, 0, curl=50)
    reach = Pose()
    reach.s("root", 0.96).s("tail_0", 0.6).s("ear_L", 0.9).s("ear_R", 0.9)
    reach.r("hips", rx=-16)
    reach.r("spine", rx=-6).r("neck", rx=6)
    for s, x in SIDES:
        reach.r(f"hl_up_{s}", rx=8).r(f"hl_mid_{s}", rx=6)
        reach.r(f"fl_up_{s}", rx=-44).r(f"fl_lo_{s}", rx=-10).r(f"fl_paw_{s}", rx=20)
    tail_wave(reach, L_TAIL_N, 0, 10, 0, lift=30)
    land = Pose()
    l_stance(land, low=0.5, front_low=1.2)
    land.s("root", 1.05).s("ear_L", 1.2).s("ear_R", 1.2)
    land.r("neck", rx=12).r("head", rx=-14)
    tail_wave(land, L_TAIL_N, 0, 10, 0, lift=50, curl=-20)

    def shake(tt):
        P = l_idle(0)
        k = max(0.0, 1.0 - (tt - 22) / 10.0)
        w = math.sin((tt - 22) * 2.4)
        P.r("spine", rz=9 * k * w).r("chest", rz=-12 * k * w).r("neck", rz=14 * k * w).r("head", rz=10 * k * w)
        P.r("ear_L", rx=-20 * k * abs(w)).r("ear_R", rx=-20 * k * abs(w))
        return P
    if t <= 22:
        return keyed(t, [(0, up), (6, bend), (12, reach), (16, land), (22, shake(22))])
    return shake(t)


L_CLIPS = [
    ("idle", 100, True, l_idle),
    ("walk", 40, True, lambda t: l_walk(t)),
    ("run", 22, True, l_run),
    ("sprint", 14, True, l_sprint),
    ("crouch", 60, True, l_crouch),
    ("crouch_walk", 56, True, lambda t: l_walk(t, 56, low=1.0, amp=0.75)),
    ("jump", 10, False, l_jump),
    ("fall", 14, True, l_fall_pose),
    ("land", 12, False, l_land),
    ("transform", 34, False, l_transform),
]


# ----------------------------------------------------------------------------------------------- cuisson et export

def bake(bones, clips, contacts, rest_z):
    """Par clip : liste de trames (une par tick ; une de plus pour les clips sans boucle), chaque trame = par os (R, s, h)."""
    out = []
    for name, length, loop, fn in clips:
        n = length if loop else length + 1
        frames = [solve(bones, fn(float(t)), contacts, rest_z) for t in range(n)]
        out.append((name, length, loop, frames))
    return out


M_E = np.array(((1.0, 0, 0), (0, 0, 1.0), (0, 1.0, 0)))


def write_nanim(bones, baked, path):
    """NANM v1 (gros-boutiste) : nb os, nb clips ; noms des os (contrôle) ; par clip : nom, longueur (ticks), boucle (octet),
    nb trames, puis par trame et par os : quaternion x y z w, échelle, tête posée x y z (repère E)."""
    names = [b[0] for b in bones]
    with open(path, "wb") as f:
        f.write(b"NANM")
        f.write(struct.pack(">iii", 1, len(names), len(baked)))
        for nm in names:
            e = nm.encode("utf-8")
            f.write(struct.pack(">H", len(e)))
            f.write(e)
        for name, length, loop, frames in baked:
            e = name.encode("utf-8")
            f.write(struct.pack(">H", len(e)))
            f.write(e)
            f.write(struct.pack(">ib i", length, 1 if loop else 0, len(frames)))
            buf = []
            for fr in frames:
                for nm in names:
                    R, s, h = fr[nm]
                    q = Matrix((M_E @ R @ M_E).tolist()).to_quaternion()
                    he = M_E @ h
                    buf.extend((q.x, q.y, q.z, q.w, s, he[0], he[1], he[2]))
            f.write(np.asarray(buf, ">f4").tobytes())
    log("écrit", os.path.relpath(path, ROOT), f"{os.path.getsize(path) // 1024} Kio", f"{len(baked)} clips")


def posed_coords(m, frame):
    """Sommets Blender du modèle dans une trame (peau à 4 os)."""
    rest = {b[0]: np.asarray(b[2], float) for b in m.bones}
    names = [b[0] for b in m.bones]
    Rs = np.stack([frame[nm][0] for nm in names])
    Ss = np.array([frame[nm][1] for nm in names])
    Hs = np.stack([frame[nm][2] for nm in names])
    RH = np.stack([rest[nm] for nm in names])
    out = np.zeros_like(m.co)
    for k in range(m.bi.shape[1]):
        idx = m.bi[:, k]
        w = m.bw[:, k]
        local = m.co - RH[idx]
        v = Hs[idx] + Ss[idx, None] * np.einsum("nij,nj->ni", Rs[idx], local)
        out += w[:, None] * v
    return out


def clip_sheet(m, baked, tag, picks, spacing, center_z, side=True, ortho=4.0):
    """Planche d'aperçu : quelques trames de chaque clip côte à côte (vue de profil et de 3/4)."""
    for name, length, loop, frames in baked:
        sel = picks.get(name)
        if sel is None:
            sel = [int(round(i * (len(frames) - 1) / 5)) for i in range(6)]
        obs = []
        for j, fi in enumerate(sel):
            me = m.ob.data.copy()
            me.vertices.foreach_set("co", posed_coords(m, frames[fi]).astype(np.float32).ravel())
            me.update()
            ob = bpy.data.objects.new(f"{tag}_{name}_{j}", me)
            COLL.objects.link(ob)
            ob.location = (0.0, -(j - (len(sel) - 1) / 2) * spacing, 0.0) if side else ((j - (len(sel) - 1) / 2) * spacing, 0.0, 0.0)
            obs.append(ob)
        m.ob.hide_render = True
        w = len(sel) * spacing
        if side:
            look_cam("cam", (-12.0, 0.0, center_z), (0.0, 0.0, center_z), ortho=max(w * 1.02, ortho * 1800 / 560))
        else:
            look_cam("cam", (-3.5, -8.0, center_z + 1.2), (0.0, 0.0, center_z), ortho=max(ortho, w * 0.6))
        render_to(os.path.join(OUT, f"anim_{tag}_{name}.png"))
        for ob in obs:
            me = ob.data
            bpy.data.objects.remove(ob)
            bpy.data.meshes.remove(me)
        m.ob.hide_render = False


# =========================================================================== principal

def main():
    clear_scene()
    log("ARGS", ARGS)
    leo = hyb = None
    if "modeles" in ARGS:
        leo = build_model("leopard", leopard_bones(), leopard_parts(), 0.016, 0.25, paint_leopard)
        write_nmesh(leo, os.path.join(NEKO, "leopard.nmesh"))
        hyb = build_model("hybrid", hybrid_bones(), hybrid_parts(), 0.012, 0.22, paint_hybrid)
        write_nmesh(hyb, os.path.join(NEKO, "hybrid.nmesh"))
        leo.ob.data.materials.append(tex_material("leopard_mat", os.path.join(TEX_E, "leopard.png")))
        hyb.ob.data.materials.append(tex_material("hybrid_mat", os.path.join(TEX_E, "hybrid.png")))
        if "apercus" in ARGS:
            setup_render(900, 640)
            hyb.ob.hide_render = True
            preview_views("leopard_repos", (0, 0.1, 0.75), 4.2, 0.6)
            hyb.ob.hide_render = False
            leo.ob.hide_render = True
            preview_views("hybrid_repos", (0, 0, 1.1), 4.9, 0.5)
            leo.ob.hide_render = False
    if "anims" in ARGS:
        bh = bake(hybrid_bones(), H_CLIPS, H_CONTACTS, H_GROUND)
        write_nanim(hybrid_bones(), bh, os.path.join(NEKO, "hybrid.nanim"))
        bl = bake(leopard_bones(), L_CLIPS, L_CONTACTS, L_GROUND)
        write_nanim(leopard_bones(), bl, os.path.join(NEKO, "leopard.nanim"))
        if hyb is not None and "planches" in ARGS:
            setup_render(1800, 560)
            only = [a.split("=", 1)[1] for a in ARGS if a.startswith("clip=")]
            leo.ob.hide_render = True
            clip_sheet(hyb, [c for c in bh if not only or c[0] in only], "hybrid", {}, 1.5, 1.1, ortho=2.7)
            leo.ob.hide_render = False
            hyb.ob.hide_render = True
            clip_sheet(leo, [c for c in bl if not only or c[0] in only], "leopard", {}, 3.3, 0.75, ortho=2.0)
            hyb.ob.hide_render = False
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "neko.blend"))
    log("fini")


main()
