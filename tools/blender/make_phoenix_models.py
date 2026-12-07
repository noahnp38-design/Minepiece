"""Tori Tori no Mi (Phénix) V2 : modèles lisses en flammes, poids d'os, couleurs, points de flamme et animations,
fabriqués dans Blender pour le jeu.

Lancer :  blender -b --factory-startup --python tools/blender/make_phoenix_models.py [-- modeles anims apercus]

Principe : les SQUELETTES des formes restent ceux du jeu (mêmes os, mêmes pivots : le vol, les techniques et les
mouvements secondaires de PhoenixView continuent de marcher). Ils sont relus dans les anciens .bbmodel ; autour d'eux,
le script modèle des maillages lisses (le phénix est FAIT de feu : grandes ailes de pure flamme qui se terminent en
langues de feu, corps fin, long cou, huppe de flammes dorées, croix sombre au poitrail, serres cyan à griffes blanches,
queue de trois chaînes d'anneaux dorés et de traînées de feu), d'après les images officielles du One Piece Wiki
(forme Phénix de Marineford, forme hybride de Wano).

Produit (assets/minepiece/phoenix/) :
  phoenix_full_v2.phx, phoenix_hybrid_v2.phx, phoenix_feathers_v2.phx
      maillages à peau (texte) : "bones n" + noms, "v n" puis x y z nx ny nz u v r g b a k i0 w0 i1 w1 i2 w2
      (repère Blockbench : pixels, y en haut, avant vers -z ; pose de repos AFFICHÉE ; u v = coordonnées de
      défilement du feu ; k = 0 flamme, 1 matière éclairée (serres, bec, yeux), 2 or (chaînes)), "t n" puis a b c,
      "l n" puis os x y z dx dy dz taille type graine (points d'où jaillissent les flammes simulées : 0 cyan, 1 or,
      2 mêlée) ; lus par client/phoenix/PhxMesh.
  phoenix_full_v2.bbmodel, phoenix_hybrid_v2.bbmodel
      squelette (os, pivots) et animations ; les animations refaites ici remplacent les anciennes, les autres sont
      reprises telles quelles.
  textures/fx/phoenix/v2/body.png, scroll.png   texture de base du corps et feu qui défile (tuilées 4 x 4)
Aperçus : tools/blender/out/phoenix_v2/ (rendus des modèles posés par le MÊME calcul que le jeu) et phoenix_v2.blend.
"""
import json
import math
import os
import sys
import time

import bpy
import bmesh
import numpy as np
from mathutils import Vector, noise

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
PHX = os.path.join(ASSETS, "phoenix")
TEX = os.path.join(ASSETS, "textures", "fx", "phoenix", "v2")
OUT = os.path.join(HERE, "out", "phoenix_v2")
for d in (OUT, TEX):
    os.makedirs(d, exist_ok=True)
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["modeles", "anims", "apercus"]
# maillons des chaînes d'anneaux dorés (queue du phénix, bas du dos de l'hybride) : PhoenixView.FULL_CHAIN / HYBRID_CHAIN
FULL_CHAIN = 20
HYB_CHAIN = 9

# couleurs (linéaires 0..1, écrites telles quelles dans les sommets : le jeu les lit comme des couleurs sRGB)
C_DEEP = np.array((0.02, 0.40, 0.92))
C_MID = np.array((0.16, 0.74, 1.00))
C_LIGHT = np.array((0.62, 0.95, 1.00))
C_WHITE = np.array((0.90, 1.00, 1.00))
C_GOLD = np.array((1.00, 0.70, 0.12))
C_GOLD_L = np.array((1.00, 0.90, 0.42))
C_CROSS = np.array((0.05, 0.16, 0.42))
C_TALON = np.array((0.30, 0.78, 0.96))
C_TALON_D = np.array((0.12, 0.50, 0.80))
C_CLAW = np.array((0.95, 0.97, 1.00))
C_BEAK = np.array((0.98, 0.90, 0.62))
C_EYE = np.array((0.04, 0.07, 0.20))


def sm(x):
    x = np.clip(x, 0.0, 1.0)
    return x * x * (3 - 2 * x)


def lerp(a, b, t):
    t = np.asarray(t)[..., None] if np.ndim(t) else t
    return a + (b - a) * t


def hsh(i):
    """Pseudo-hasard reproductible (0..1)."""
    x = math.sin(i * 12.9898 + 78.233) * 43758.5453
    return x - math.floor(x)


# =========================================================================== squelette (même calcul que BbModel)

def rmat(deg):
    x, y, z = np.radians(deg)
    cx, sx, cy, sy, cz, sz = math.cos(x), math.sin(x), math.cos(y), math.sin(y), math.cos(z), math.sin(z)
    rx = np.array(((1, 0, 0), (0, cx, -sx), (0, sx, cx)))
    ry = np.array(((cy, 0, sy), (0, 1, 0), (-sy, 0, cy)))
    rz = np.array(((cz, -sz, 0), (sz, cz, 0), (0, 0, 1)))
    m = np.eye(4)
    m[:3, :3] = rz @ ry @ rx          # Blockbench : rotateZ.rotateY.rotateX (X appliqué d'abord)
    return m


def tmat(v):
    m = np.eye(4)
    m[:3, 3] = v
    return m


def xform(m, pts):
    pts = np.asarray(pts, float)
    return pts @ m[:3, :3].T + m[:3, 3]


def extend_chains(src, n_want):
    """Allonge les trois chaînes d'anneaux dorés jusqu'à n_want maillons : chaque nouvel os est l'enfant du dernier, au
    même pas que les deux derniers (rien à faire si la chaîne est déjà assez longue : relecture d'un _v2.bbmodel)."""
    groups = {}

    def walk(g):
        if isinstance(g, dict):
            groups[g["name"]] = g
            for c in g["children"]:
                walk(c)
    for g in src["outliner"]:
        walk(g)
    for k in range(3):
        n = 0
        while f"chain_{k}_{n}" in groups:
            n += 1
        if n < 2:
            continue
        last, prev = groups[f"chain_{k}_{n - 1}"], groups[f"chain_{k}_{n - 2}"]
        step = np.array(last["origin"], float) - np.array(prev["origin"], float)
        for j in range(n, n_want):
            g = {key: val for key, val in last.items() if key not in ("children", "rotation")}
            g.update(name=f"chain_{k}_{j}", origin=[round(float(c), 4) for c in np.array(last["origin"], float) + step],
                     uuid="%08x-%04x-%04x-%04x-%012x" % (0x5eed0000 + k * 64 + j, k, j, 0x9000, 0x123456 + 97 * j + 13 * k), children=[])
            last["children"].append(g)
            last = g


class Skel:
    """Os d'un .bbmodel : nom, parent, pivot, rotation de repos ; matrices de pose comme BbModel.matrices."""

    def __init__(self, path, chain_links=0):
        with open(path, encoding="utf-8") as fh:
            self.src = json.load(fh)
        if chain_links:
            extend_chains(self.src, chain_links)
        self.names, self.parent, self.origin, self.rot = [], [], [], []
        for g in self.src["outliner"]:
            if isinstance(g, dict):
                self._walk(g, -1)
        self.idx = {n: i for i, n in enumerate(self.names)}
        self.rest = self.matrices({})
        self.anims = parse_anims(self.src, self)

    def _walk(self, g, p):
        i = len(self.names)
        self.names.append(g["name"])
        self.parent.append(p)
        self.origin.append(np.array(g["origin"], float))
        self.rot.append(np.array(g.get("rotation", [0, 0, 0]), float))
        for c in g["children"]:
            if isinstance(c, dict):
                self._walk(c, i)

    def matrices(self, pose, root=None):
        out = []
        for i, n in enumerate(self.names):
            base = (np.eye(4) if root is None else root) if self.parent[i] < 0 else out[self.parent[i]]
            r, p, s = pose.get(n, (np.zeros(3), np.zeros(3), 1.0))
            o = self.origin[i]
            sc = np.diag((max(s, 1e-4),) * 3 + (1,))
            out.append(base @ tmat(o + p) @ rmat(self.rot[i] + r) @ sc @ tmat(-o))
        return out

    def M(self, name):
        return self.rest[self.idx[name]]

    def pivot(self, name):
        i = self.idx[name]
        base = np.eye(4) if self.parent[i] < 0 else self.rest[self.parent[i]]
        return xform(base, self.origin[i])

    def local(self, name, pts):
        """Points donnés dans le repère NON tourné de l'os (comme les cubes d'un .bbmodel) -> pose de repos affichée."""
        return xform(self.M(name), pts)

    def ldir(self, name, d):
        return np.asarray(d, float) @ self.M(name)[:3, :3].T


# --------------------------------------------------------------------------- animations (lecture, échantillonnage)

def parse_anims(src, skel):
    out = {}
    for a in src.get("animations", []):
        an = {"name": a["name"], "length": float(a["length"]), "loop": a.get("loop", "once"), "tracks": {}}
        for _, ao in (a.get("animators") or {}).items():
            bone = ao.get("name")
            if bone not in skel.idx:
                continue
            chans = {}
            for k in ao.get("keyframes", []):
                ch = k["channel"]
                if ch not in ("rotation", "position", "scale"):
                    continue
                dp = k["data_points"][0]
                x, y, z = (float(dp.get(c, 0) or 0) for c in "xyz")
                if ch == "rotation":
                    x, y = -x, -y
                elif ch == "position":
                    x = -x
                chans.setdefault(ch, []).append((float(k["time"]), (x, y, z), k.get("interpolation") == "catmullrom"))
            tr = {}
            for ch, ks in chans.items():
                ks.sort(key=lambda q: q[0])
                tr[ch] = ks
            an["tracks"][bone] = tr
        out[an["name"]] = an
    return out


def catmull(p0, p1, p2, p3, t):
    t2, t3 = t * t, t * t * t
    return 0.5 * (2 * p1 + (-p0 + p2) * t + (2 * p0 - 5 * p1 + 4 * p2 - p3) * t2 + (-p0 + 3 * p1 - 3 * p2 + p3) * t3)


def sample_keys(ks, t, cyclic):
    n = len(ks)
    vals = [np.array(k[1]) for k in ks]
    if n == 1 or t <= ks[0][0]:
        return vals[0]
    if t >= ks[-1][0]:
        return vals[-1]
    i = 0
    while i < n - 2 and t > ks[i + 1][0]:
        i += 1
    f = (t - ks[i][0]) / max(1e-6, ks[i + 1][0] - ks[i][0])
    if ks[i][2] or ks[i + 1][2]:
        p0 = vals[i - 1] if i > 0 else (vals[n - 2] if cyclic else vals[0])
        p3 = vals[i + 2] if i + 2 < n else (vals[1] if cyclic else vals[n - 1])
        return catmull(p0, vals[i], vals[i + 1], p3, f)
    return vals[i] + (vals[i + 1] - vals[i]) * f


def pose_of(skel, layers):
    """layers : liste (animation, temps en s, poids) -> pose {os: (rot, pos, échelle)} comme BbModel.Pose.add."""
    pose = {}
    for name, t, w in layers:
        a = skel.anims.get(name)
        if a is None:
            continue
        L = a["length"]
        if a["loop"] == "loop" and L > 0:
            t = t % L
        else:
            t = min(max(t, 0), L)
        for bone, tr in a["tracks"].items():
            r, p, s = pose.get(bone, (np.zeros(3), np.zeros(3), 1.0))
            for ch, ks in tr.items():
                cyc = a["loop"] == "loop" and len(ks) >= 3 and ks[0][0] <= 1e-4 and abs(ks[-1][0] - L) < 1e-3
                v = sample_keys(ks, t, cyc)
                if ch == "rotation":
                    r = r + v * w
                elif ch == "position":
                    p = p + v * w
                else:
                    s = s * (1 + (v[0] - 1) * w)
            pose[bone] = (r, p, s)
    return pose


# =========================================================================== maillages (Blender)

COLL = None


def new_obj(name, verts, faces):
    me = bpy.data.meshes.new(name)
    me.from_pydata([tuple(map(float, v)) for v in verts], [], [tuple(int(i) for i in f) for f in faces])
    me.update()
    ob = bpy.data.objects.new(name, me)
    COLL.objects.link(ob)
    return ob


def finish(ob, recalc=True):
    """Normales cohérentes vers l'extérieur, triangles et quads ; renvoie (sommets, normales, faces)."""
    bm = bmesh.new()
    bm.from_mesh(ob.data)
    if recalc:
        bmesh.ops.recalc_face_normals(bm, faces=bm.faces)
    bmesh.ops.triangulate(bm, faces=[f for f in bm.faces if len(f.verts) > 4])   # quads gardés (rendu en quads)
    bm.to_mesh(ob.data)
    bm.free()
    me = ob.data
    for p in me.polygons:
        p.use_smooth = True
    me.update()
    v = np.array([vv.co[:] for vv in me.vertices], float)
    n = np.array([vv.normal[:] for vv in me.vertices], float)
    t = [tuple(p.vertices[:]) for p in me.polygons]
    return v, n, t


def apply_mod(ob, mod):
    bpy.context.view_layer.objects.active = ob
    for o in bpy.context.selected_objects:
        o.select_set(False)
    ob.select_set(True)
    bpy.ops.object.modifier_apply(modifier=mod.name)


def remesh(ob, voxel, smooth_iter=6, decimate=None):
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
    if decimate:
        d = ob.modifiers.new("allege", "DECIMATE")
        d.ratio = decimate
        apply_mod(ob, d)


def frames_along(pts):
    """Repères qui suivent une courbe (transport parallèle) : tangentes, normales, binormales."""
    pts = np.asarray(pts, float)
    k = len(pts)
    tan = np.zeros_like(pts)
    tan[1:-1] = pts[2:] - pts[:-2]
    tan[0] = pts[1] - pts[0]
    tan[-1] = pts[-1] - pts[-2]
    tan /= np.linalg.norm(tan, axis=1, keepdims=True) + 1e-9
    ref = np.array((0, 1, 0)) if abs(tan[0][1]) < 0.9 else np.array((1, 0, 0))
    nrm = np.zeros_like(pts)
    n = np.cross(tan[0], ref)
    n /= np.linalg.norm(n)
    for i in range(k):
        n = n - tan[i] * np.dot(n, tan[i])
        n /= np.linalg.norm(n) + 1e-9
        nrm[i] = n
    bin_ = np.cross(tan, nrm)
    return tan, nrm, bin_


def tube(pts, radii, segs=14, cap=True):
    """Tube fermé le long d'une polyligne (rayon par point) ; renvoie (sommets, faces)."""
    pts = np.asarray(pts, float)
    tan, nrm, bn = frames_along(pts)
    verts, faces = [], []
    for i, (p, r) in enumerate(zip(pts, radii)):
        r = max(r, 0.02)
        for j in range(segs):
            a = j / segs * 2 * math.pi
            verts.append(p + (nrm[i] * math.cos(a) + bn[i] * math.sin(a)) * r)
    k = len(pts)
    for i in range(k - 1):
        for j in range(segs):
            a, b = i * segs + j, i * segs + (j + 1) % segs
            faces.append((a, b, b + segs, a + segs))
    if cap:
        c0 = len(verts)
        verts.append(pts[0] - tan[0] * radii[0] * 0.6)
        c1 = len(verts)
        verts.append(pts[-1] + tan[-1] * radii[-1] * 0.6)
        for j in range(segs):
            faces.append((c0, (j + 1) % segs, j))
            faces.append((c1, (k - 1) * segs + j, (k - 1) * segs + (j + 1) % segs))
    return np.array(verts), faces


def ellipsoid(c, r, rot=None, segs=20, rings=10):
    verts, faces = [], []
    for i in range(rings + 1):
        th = i / rings * math.pi
        for j in range(segs):
            ph = j / segs * 2 * math.pi
            verts.append((math.sin(th) * math.cos(ph) * r[0], math.cos(th) * r[1], math.sin(th) * math.sin(ph) * r[2]))
    for i in range(rings):
        for j in range(segs):
            a, b = i * segs + j, i * segs + (j + 1) % segs
            faces.append((a, b, b + segs, a + segs))
    v = np.array(verts)
    if rot is not None:
        v = v @ rot.T
    return v + np.asarray(c, float), faces


def torus(c, axis_u, axis_v, R, r, segs=18, sides=8):
    """Anneau : plan (axis_u, axis_v), grand rayon R, petit rayon r."""
    u, v = np.asarray(axis_u, float), np.asarray(axis_v, float)
    n = np.cross(u, v)
    verts, faces = [], []
    for i in range(segs):
        a = i / segs * 2 * math.pi
        d = u * math.cos(a) + v * math.sin(a)
        for j in range(sides):
            b = j / sides * 2 * math.pi
            verts.append(np.asarray(c) + d * (R + r * math.cos(b)) + n * r * math.sin(b))
    for i in range(segs):
        for j in range(sides):
            a0, a1 = i * sides + j, i * sides + (j + 1) % sides
            b0, b1 = ((i + 1) % segs) * sides + j, ((i + 1) % segs) * sides + (j + 1) % sides
            faces.append((a0, b0, b1, a1))
    return np.array(verts), faces


def ribbon2d(center, side, half, J, th):
    """Bande épaisse fermée dans un plan (a, b) : centre (K,2), côté unitaire (K,2), demi-largeur (K,), J points en
    travers, épaisseur th le long de t. Renvoie (sommets (N,3) en (a, b, t), faces, paramètres (N,2) = (s, w))."""
    K = len(center)
    verts, params, faces = [], [], []
    for face_t in (0.5, -0.5):
        for k in range(K):
            for j in range(J):
                w = 2 * j / (J - 1) - 1
                q = center[k] + side[k] * half[k] * w
                verts.append((q[0], q[1], th[k] * face_t if np.ndim(th) else th * face_t))
                params.append((k / (K - 1), w))
    off = K * J
    for k in range(K - 1):
        for j in range(J - 1):
            a, b, c, d = k * J + j, k * J + j + 1, (k + 1) * J + j + 1, (k + 1) * J + j
            faces.append((a, b, c, d))
            faces.append((off + d, off + c, off + b, off + a))
    for k in range(K - 1):          # bords latéraux
        for j in (0, J - 1):
            a, b = k * J + j, (k + 1) * J + j
            faces.append((a, b, off + b, off + a) if j == 0 else (b, a, off + a, off + b))
    for k in (0, K - 1):            # extrémités
        for j in range(J - 1):
            a, b = k * J + j, k * J + j + 1
            faces.append((b, a, off + a, off + b) if k == 0 else (a, b, off + b, off + a))
    return np.array(verts, float), faces, np.array(params, float)


# =========================================================================== pièces d'un modèle

class Part:
    """Morceau de maillage prêt à exporter : sommets (repos affiché), normales, triangles, attributs par sommet."""

    def __init__(self, name, v, n, t, kind):
        self.name = name
        self.v, self.n, self.t = v, n, t
        N = len(v)
        self.kind = np.full(N, kind, int)
        self.col = np.ones((N, 4))
        self.uv = np.zeros((N, 2))
        self.bi = np.zeros((N, 3), int)
        self.bw = np.zeros((N, 3))
        self.bw[:, 0] = 1.0
        self.flut = np.zeros(N)       # ondulation du feu en jeu (0 = immobile)

    def weights(self, skel, contrib):
        """contrib : {os: poids (N,)} -> 3 os les plus lourds par sommet, normalisés."""
        names = list(contrib.keys())
        W = np.stack([np.broadcast_to(np.asarray(contrib[k], float), (len(self.v),)) for k in names], 1)
        W = np.maximum(W, 0)
        order = np.argsort(-W, axis=1)[:, :3]
        top = np.take_along_axis(W, order, 1)
        if top.shape[1] < 3:
            pad = 3 - top.shape[1]
            top = np.concatenate([top, np.zeros((len(top), pad))], 1)
            order = np.concatenate([order, np.zeros((len(order), pad), int)], 1)
        s = top.sum(1, keepdims=True)
        s[s < 1e-9] = 1
        self.bw = top / s
        self.bi = np.vectorize(lambda k: skel.idx[names[k]])(order)

    def rigid(self, skel, bone):
        self.bi[:] = skel.idx[bone]
        self.bw[:] = (1, 0, 0)


def obj_part(name, verts, faces, kind, recalc=True):
    ob = new_obj(name, verts, faces)
    v, n, t = finish(ob, recalc)
    return Part(name, v, n, t, kind), ob


# --------------------------------------------------------------------------- ailes de pure flamme

class WingSpec:
    def __init__(self, **kw):
        self.__dict__.update(kw)


def tongue_line(base, d, L, curl, K, w, wbase=0.75, taper=0.85, wave=0.0, nwave=2.5, phase=0.0):
    """Langue de feu dans le plan (a, b) : base, direction, longueur, enroulement ; centre (K,2), côté, demi-largeur.
    wave : bord festonné comme une flamme (amplitude relative, nwave festons sur la longueur)."""
    d = np.asarray(d, float) / np.linalg.norm(d)
    perp = np.array((-d[1], d[0]))
    s = np.linspace(0, 1, K)
    # forme en S : l'enroulement s'accentue vers la pointe (flamme qui ondule)
    off = curl * L * (0.16 * np.sin(math.pi * s) * (1 - s) + 0.2 * s ** 2.4)
    c = base + np.outer(s * L, d) + np.outer(off, perp)
    tan = np.gradient(c, axis=0)
    tan /= np.linalg.norm(tan, axis=1, keepdims=True) + 1e-9
    side = np.stack((-tan[:, 1], tan[:, 0]), 1)
    half = w * (wbase + (1.25 - wbase) * np.sin(math.pi * np.minimum(s * 1.7, 1.0))) * (1 - s) ** taper
    half = half * (1 + wave * np.sin(2 * math.pi * nwave * s + phase) * np.sin(math.pi * np.minimum(s * 1.4, 1.0))) + 0.04
    return c, side, half, s


def feather(base, d, L, curl, w, th, K, J, fork=0, decal=None, wave=0.22):
    """Plume de flamme dans le plan (a, b) : langue en S au bord festonné ; des mèches s'en détachent et flottent en
    s'enroulant (fork : 1 = une mèche aux deux tiers, du côté opposé à l'enroulement ; 2 = une seconde, plus courte, de
    l'autre côté vers la pointe) ; une tache de feu doré en forme de flamme est posée dessus (decal = (s0, faces t ±1)).
    Renvoie [(sommets (a, b, t), faces, s, w, g)] : s de 0 (base) à 1 (pointe), w de -1 à 1 en travers,
    g = 0 plume, 1 tache dorée, 2 mèche."""
    ph = (float(base[0]) * 1.7 + float(base[1]) * 2.3 + L) % (2 * math.pi)
    c, s2, h, s = tongue_line(base, d, L, curl, K, w, 0.8, 0.5, wave, 2.5, ph)   # large, pointe effilée au bout
    v, f, prm = ribbon2d(c, s2, h, J, th)
    out = [(v, f, prm[:, 0], prm[:, 1], 0.0)]
    tan = np.gradient(c, axis=0)
    tan /= np.linalg.norm(tan, axis=1, keepdims=True) + 1e-9
    for m, (s0, sg, ang, ln, wid, cu) in enumerate(((0.5, -1.0, 30, 0.55, 0.55, 2.4), (0.72, 1.0, 24, 0.38, 0.5, 2.0))[:int(fork)]):
        k0 = int(round(s0 * (K - 1)))
        sg = sg * (1.0 if curl > 0 else -1.0)     # 1re mèche : du côté opposé à l'enroulement
        a_ = math.radians(ang) * sg
        t0 = tan[k0]
        dd = (t0[0] * math.cos(a_) - t0[1] * math.sin(a_), t0[0] * math.sin(a_) + t0[1] * math.cos(a_))
        p0 = c[k0] + sg * s2[k0] * h[k0] * 0.5
        cf, sf, hf, _ = tongue_line(p0, dd, L * ln, -sg * abs(curl) * cu, 11, h[k0] * wid, 0.85, 0.7, 0.25, 1.5, ph + m)
        vf, ff, pf = ribbon2d(cf, sf, hf, 4, th * 0.7)
        vf[:, 2] -= th * (0.2 + 0.15 * m)
        out.append((vf, ff, s0 + (1 - s0) * pf[:, 0], pf[:, 1], 2.0))
    if decal is not None:
        s0, faces = decal
        k0 = int(round(s0 * (K - 1)))
        for face in faces:
            cd, sd, hd, _ = tongue_line(c[k0], tan[k0], 0.34 * L, 0.9 if curl < 0 else -0.9, 7, h[k0] * 0.42, 0.85)
            vd, fd, pd = ribbon2d(cd, sd, hd, 3, 0.08)
            vd[:, 2] += face * (th / 2 + 0.06)
            out.append((vd, fd, s0 + 0.34 * pd[:, 0], pd[:, 1], 1.0))
    return out


def build_wing(skel, spec, side):
    """Aile de plumes de feu (Marco) : nappe de fond, rangées de couvertures en écailles de flamme sur les deux faces (la
    rangée du bord d'attaque par-dessus), longues rémiges de flamme fourchues au bord de fuite (secondaires) et en éventail
    (primaires, une par os prim_*), taches de feu doré en forme de flamme. Repère de l'aile : a = vers l'extérieur,
    b = vers le bord de fuite, t = épaisseur."""
    sname = "r" if side > 0 else "l"
    pieces = []   # (sommets (a, b, t), faces, info (N, 5) : type, indice, s, w, g)
    # types : 0 nappe, 1 rémige secondaire, 2 rémige primaire, 3 couverture

    def add(typ, idx, plumes):
        for v, f, s, w, g in plumes:
            pieces.append((v, f, np.column_stack((np.full(len(v), typ), np.full(len(v), idx), s, w, np.full(len(v), g)))))

    def gold_pick(key, p):
        return hsh(key * 3.1 + side * 0.37) < p

    # -- nappe de fond (cachée sous les plumes : elle bouche les trous)
    K = 36
    a = np.linspace(spec.a_root, spec.a_tip, K)
    le, ch = spec.le(a), spec.chord(a)
    v, f, prm = ribbon2d(np.stack((a, (le + ch) / 2), 1), np.tile((0.0, 1.0), (K, 1)), (ch - le) / 2, 10, spec.thick)
    add(0, -1, [(v, f, prm[:, 0], prm[:, 1], 0.0)])

    # -- couvertures : écailles de flamme en rangées décalées sur chaque face
    nrow = len(spec.cov_rows)
    cov = []      # (rangée, rang, face, longueur) par plume
    st = spec.cov_step
    for r, (bf, lf) in enumerate(spec.cov_rows):
        for k, aa in enumerate(np.arange(spec.a_root + 0.6 + (st / 2 if r % 2 else 0.0), spec.a_tip - 2.0, st)):
            le_a, ch_a = spec.le(np.array([aa]))[0], spec.chord(np.array([aa]))[0]
            b0 = le_a + 0.2 + bf * (ch_a - le_a)
            L = lf * (ch_a - le_a) + 1.6
            ang = math.radians(spec.cov_angle(aa))
            for face in (1, -1):
                fid = len(cov)
                dec = (0.22 + 0.25 * hsh(fid + 0.5), [face]) if gold_pick(500 + fid, 0.3) else None
                pl = feather(np.array((aa, b0)), (math.sin(ang), math.cos(ang)), L, 0.6 if (k + r) % 2 else -0.6, st * 0.85, 0.28,
                             11, 3, 0, dec)
                lift = face * (spec.thick / 2 + 0.1 + (nrow - 1 - r) * 0.2 + 0.07 * (k % 2))
                for p in pl:
                    p[0][:, 2] += lift
                add(3, fid, pl)
                cov.append((r, k, face, L))

    # -- rémiges secondaires : longues plumes de flamme fourchues le long du bord de fuite
    for k, (ta, L, curl, w, dirx) in enumerate(spec.tongues):
        b0 = spec.chord(np.array([ta]))[0] - 3.0
        dec = (0.2 + 0.3 * hsh(k + 7.0), [1, -1]) if gold_pick(100 + k, 0.55) else None
        pl = feather(np.array((ta, b0)), (dirx, 1.0), L, curl, w * 1.25, spec.thick * 0.62, 22, 5, 2, dec)
        for p in pl:
            p[0][:, 2] += 0.1 * (k % 2) - 0.05
        add(1, k, pl)

    # -- rémiges primaires (une par os prim_i, depuis son pivot, dans sa direction de repos)
    for i, (L, w, curl) in enumerate(spec.prims):
        pa, pb = spec.to_ab(skel.pivot(f"prim_{sname}_{i}"), side)
        ang = math.radians(spec.prim_angle(i))
        dec = (0.2 + 0.3 * hsh(i + 31.0), [1, -1]) if gold_pick(200 + i, 0.45) else None
        pl = feather(np.array((pa, pb - 1.0)), (math.sin(ang), math.cos(ang)), L, curl, w * 1.2, spec.thick * 0.7, 26, 5, 2, dec)
        for p in pl:
            p[0][:, 2] += 0.08 * (i % 2) - 0.04
        add(2, i, pl)

    verts, faces, info = [], [], []
    off = 0
    for v, f, inf in pieces:
        verts.append(v)
        faces += [tuple(i + off for i in q) for q in f]
        info.append(inf)
        off += len(v)
    ab = np.concatenate(verts)
    info = np.concatenate(info)
    typ, idx, S_, W_, G = (info[:, i] for i in range(5))
    # cambrure : l'aile se bombe, les rémiges retombent (phénix) ou filent en arrière (hybride)
    A, B, T = ab[:, 0], ab[:, 1], ab[:, 2]
    lef, chf = spec.le(A), spec.chord(A)
    u = np.clip((B - lef) / np.maximum(chf - lef, 1e-3), 0, 1.6)
    T = T + spec.camber * np.sin(math.pi * np.minimum(u, 1.0)) * (1 - 0.55 * np.clip((A - spec.a_root) / (spec.a_tip - spec.a_root), 0, 1))
    remige = (typ == 1) | (typ == 2)
    T = T + spec.droop * np.where(remige, S_ ** 2, 0) * (1 + 0.5 * (typ == 2))
    xyz = spec.to3d(A, B, T, side)
    part, ob = obj_part(f"aile_{sname}", xyz, faces, 0)
    # (finish() garde l'ordre des sommets : les infos de génération restent valables)

    # -- poids : bras / avant-bras / main le long de l'envergure, rangées de plumes vers le bord de fuite, rémiges
    j_fore, j_hand = spec.a_fore, spec.a_hand
    arm_w = 1 - sm((A - j_fore + 1.5) / 3.0)
    hand_w = sm((A - j_hand + 1.5) / 3.0)
    fore_w = 1 - arm_w - hand_w
    trail = sm((u - 0.35) / 0.6) * 0.85
    trail = np.where(typ == 1, np.maximum(trail, 0.55 + 0.4 * S_), trail)
    trail = np.minimum(trail, 0.92)
    contrib = {}

    def addw(name, w):
        if name in skel.idx:
            contrib[name] = contrib.get(name, 0) + w
        else:
            fallback = spec.fallback.get(name)
            if fallback:
                addw(fallback.format(s=sname), w)

    is_prim = typ == 2
    prim_t = np.where(is_prim, sm(S_ / 0.3), 0.0)
    base = 1 - prim_t
    addw(f"wing_{sname}_arm", arm_w * (1 - trail) * base)
    addw(f"sec_{sname}_arm", arm_w * trail * base)
    addw(f"wing_{sname}_fore", fore_w * (1 - trail) * base)
    addw(f"sec_{sname}_fore", fore_w * trail * base)
    addw(f"wing_{sname}_hand", hand_w * base)
    for i in range(len(spec.prims)):
        addw(f"prim_{sname}_{i}", np.where(is_prim & (idx == i), prim_t, 0.0))
    part.weights(skel, contrib)

    # -- couleurs : chaque plume a un cœur cyan très clair (presque blanc vers la pointe) et un liseré bleu plus profond,
    # ce qui détache les plumes les unes des autres comme dans l'anime ; taches de flamme jaune orangé
    feat = typ > 0
    gold = G == 1
    col_f, al_f = plume_colors(S_, W_, G, 0.3 * (typ != 3))
    col_m = lerp(C_MID, C_LIGHT, sm((0.3 - W_) / 1.3) * 0.7)       # nappe de fond : plus claire au bord d'attaque
    part.col[:, :3] = np.where(feat[:, None], col_f, col_m)
    part.col[:, 3] = np.where(feat, al_f, 0.5)                      # alpha = force du feu qui défile
    part.uv[:, 0] = A / 11.0
    part.uv[:, 1] = B / 9.0 + np.where(feat, S_ * 0.6, 0)
    # ondulation en jeu (PhxMesh) : forte au bout des rémiges et sur les mèches, légère sur les couvertures
    part.flut = np.where(remige, S_ ** 1.5, np.where(typ == 3, 0.5 * S_ ** 2, 0.0))
    part.flut = np.where(G == 2, np.maximum(part.flut, S_), part.flut)

    # -- points de flamme (planches simulées) : pointes des rémiges et de leurs mèches, dernière rangée de couvertures,
    # bord d'attaque, taches dorées
    locs = []

    def tip_loc(t, i, g, s_mid, size, ftyp, seed):
        sel = np.where((typ == t) & (idx == i) & (G == g))[0]
        if len(sel) == 0:
            return
        tip = sel[np.argmax(S_[sel] - np.abs(W_[sel]) * 0.01)]
        mid_i = sel[np.argmin(np.abs(S_[sel] - s_mid) + np.abs(W_[sel]) * 0.1)]
        locs.append(loc_from(part, mid_i, tip, size, ftyp, seed))

    for k, (ta, L, curl, w, dirx) in enumerate(spec.tongues):
        tip_loc(1, k, 0, 0.6, L * 0.5, 0 if k % 3 else 2, k)
        tip_loc(1, k, 2, 0.75, L * 0.3, 0, 20 + k)
    for i, (L, w, curl) in enumerate(spec.prims):
        tip_loc(2, i, 0, 0.65, L * 0.45, 2 if i % 2 else 0, 40 + i)
        tip_loc(2, i, 2, 0.75, L * 0.26, 0, 50 + i)
    for fid, (r, k, face, L) in enumerate(cov):
        if face == 1 and (k + r) % 2 == 0:
            tip_loc(3, fid, 0, 0.5, L * 0.55, 2 if k % 4 else 0, 300 + fid)
    # bord d'attaque : flammes qui montent (vers le dessus de l'aile)
    db, dt = getattr(spec, "le_dir", (3.0, 4.0))
    for k in range(spec.le_flames):
        aa = spec.a_root + (spec.a_tip - spec.a_root) * (0.12 + 0.8 * k / max(1, spec.le_flames - 1))
        q = np.argmin(np.abs(A - aa) + np.abs(B - spec.le(np.array([aa]))[0]) + np.abs(T) * 0.3 + (typ != 0) * 9)   # sur le bord même
        up = spec.to3d(np.array([aa]), np.array([B[q] + db]), np.array([T[q] + dt]), side)[0] - xyz[q]
        locs.append((int(part.bi[q, 0]), xyz[q], up / np.linalg.norm(up), spec.le_size, 2 if k % 2 else 0, 60 + k))
    # au cœur des taches dorées : quelques flammes jaunes
    gold_ids = np.where(gold & (np.abs(W_) < 0.01) & (T > 0))[0]
    rng = np.random.default_rng(7 if side > 0 else 8)
    for k, q in enumerate(rng.choice(gold_ids, size=min(spec.gold_flames, len(gold_ids)), replace=False) if len(gold_ids) else []):
        up = spec.to3d(np.array([A[q]]), np.array([B[q] + db]), np.array([T[q] + dt]), side)[0] - xyz[q]
        locs.append((int(part.bi[q, 0]), xyz[q], up / np.linalg.norm(up), spec.le_size * 0.8, 1, 80 + k))
    part.locs = locs
    return part, ob


def loc_from(part, i0, i1, size, typ, seed):
    p0, p1 = part.v[i0], part.v[i1]
    d = p1 - p0
    d = d / (np.linalg.norm(d) + 1e-9)
    return (int(part.bi[i1, 0]), p0 + 0.5 * (p1 - p0), d, size, typ, seed)   # la flamme prolonge la pointe


# --------------------------------------------------------------------------- langues de feu libres (huppe, joues, queue)

def flame_tongue_3d(name, base, d, up, L, w, curl, th, K=16, J=5):
    """Langue de feu épaisse en 3D : base, direction d, plan de la langue contenant d et 'up' ; renvoie (Part, ob, s)."""
    d = np.asarray(d, float) / np.linalg.norm(d)
    nrm = np.cross(d, up)
    nrm /= np.linalg.norm(nrm)
    sidev = np.cross(nrm, d)
    c2, s2, h, s = tongue_line(np.array((0.0, 0.0)), (0.0, 1.0), L, curl, K, w)
    v2, f, prm = ribbon2d(c2, s2, h, J, th * (1 - 0.6 * np.linspace(0, 1, K)))
    xyz = np.asarray(base) + np.outer(v2[:, 1], d) + np.outer(v2[:, 0], sidev) + np.outer(v2[:, 2], nrm)
    part, ob = obj_part(name, xyz, f, 0)
    return part, ob, prm[:, 0]


# --------------------------------------------------------------------------- plumes de flamme posées en 3D

def plume_colors(S_, W_, G, base_mid=0.3):
    """Couleurs d'une plume de flamme (s : base -> pointe, w : en travers, g : 1 = tache dorée) : cœur cyan très clair,
    presque blanc vers la pointe, liseré bleu plus profond (les plumes se détachent les unes des autres comme dans
    l'anime), taches de flamme jaune orangé. Renvoie (couleurs, alpha du feu qui défile)."""
    core = 1 - np.abs(W_)
    edge = lerp(C_DEEP, C_MID, 0.45 + 0.35 * S_)
    heart = lerp(C_LIGHT, C_WHITE, sm((S_ - 0.5) / 0.5) * 0.65)
    col = lerp(edge, heart, sm((core - 0.05) / 0.6))
    col = lerp(col, C_MID, (1 - sm(S_ / 0.3)) * base_mid)
    gold = G == 1
    col_g = lerp(np.array((1.0, 0.58, 0.10)), np.array((1.0, 0.93, 0.55)), sm((core - 0.1) / 0.7))
    col = np.where(gold[:, None], col_g, col)
    col = lerp(col, C_WHITE, (G == 2) * 0.2)          # mèches plus pâles
    return col, np.where(gold, 0.08, 0.12 + 0.25 * core)


def feathers_3d(items):
    """Plumes de flamme en 3D : items = [(base, axe, sens de la largeur, L, enroulement, demi-largeur, épaisseur, K, J,
    mèche, tache)]. La face +t (taches « [1] ») regarde vers cross(largeur, axe).
    Renvoie (sommets, faces, info (N, 4) : n° de plume, s, w, g)."""
    V, F, I, off = [], [], [], 0
    for k, (base, d, side, L, curl, w, th, K, J, fork, decal) in enumerate(items):
        d = np.asarray(d, float)
        d = d / np.linalg.norm(d)
        side = np.asarray(side, float)
        side = side - (side @ d) * d
        side /= np.linalg.norm(side)
        nrm = np.cross(side, d)
        for v2, f, s, w2, g in feather(np.zeros(2), (0.0, 1.0), L, curl, w, th, K, J, fork, decal):
            V.append(np.asarray(base, float) + np.outer(v2[:, 0], side) + np.outer(v2[:, 1], d) + np.outer(v2[:, 2], nrm))
            F += [tuple(i + off for i in q) for q in f]
            I.append(np.column_stack((np.full(len(v2), k), s, w2, np.full(len(v2), g))))
            off += len(v2)
    return np.concatenate(V), F, np.concatenate(I)


def surface_feathers(v, n, ok, flow, spacing, L0, L1, w, seed, gold_p=0.1, lift=14.0):
    """Plumage : plumes de flamme couchées sur une surface (sommets v, normales n), réparties sans se chevaucher parmi
    les sommets ok ; chacune suit le flux projeté sur la surface et se relève un peu au bout. Renvoie des items pour
    feathers_3d."""
    rng = np.random.default_rng(seed)
    flow = np.asarray(flow, float)
    P = np.zeros((0, 3))
    picked = []
    for q in rng.permutation(np.where(ok)[0]):
        if len(P) and np.min(np.sum((P - v[q]) ** 2, 1)) < spacing * spacing:
            continue
        P = np.vstack((P, v[q]))
        picked.append(q)
    lc, ls = math.cos(math.radians(lift)), math.sin(math.radians(lift))
    items = []
    for q in picked:
        nn = n[q] / (np.linalg.norm(n[q]) + 1e-9)
        t = flow - (flow @ nn) * nn
        if np.linalg.norm(t) < 0.3:
            t = np.array((0.0, -1.0, 0.0)) + nn[1] * nn
        t /= np.linalg.norm(t)
        d = t * lc + nn * ls
        L = L0 + (L1 - L0) * rng.random()
        dec = (0.25, [1]) if rng.random() < gold_p else None
        items.append((v[q] - t * L * 0.2 + nn * 0.05, d, np.cross(d, nn), L, 0.45 if rng.random() < 0.5 else -0.45, w, 0.22, 7, 3,
                      False, dec))
    return items


def plume_part(name, items, base_mid=0.3, scroll=True, flut=0.7):
    """Une pièce faite de plumes de flamme (items de feathers_3d), colorée ; p.info garde (n° de plume, s, w, g)."""
    fv, ff, fi = feathers_3d(items)
    p, ob = obj_part(name, fv, ff, 0)
    col, al = plume_colors(fi[:, 1], fi[:, 2], fi[:, 3], base_mid)
    p.col[:, :3] = col
    p.col[:, 3] = al if scroll else 0.0
    p.uv[:, 0] = fi[:, 2] * 0.3 + fi[:, 0] * 0.37
    p.uv[:, 1] = fi[:, 1] * 2.5
    p.info = fi
    p.flut = np.where(fi[:, 3] == 2, fi[:, 1], flut * fi[:, 1] ** 1.5)
    return p, ob


def plume_at(p, k, ss):
    """Sommet de la plume k (corps de la plume, au milieu de sa largeur) le plus proche de s = ss."""
    fi = p.info
    return int(np.argmin(np.abs(fi[:, 1] - ss) + np.abs(fi[:, 2]) * 0.2 + (fi[:, 0] != k) * 99 + (fi[:, 3] != 0) * 99))


def gold_colors(p):
    """Plumes d'or (huppe, joues, sourcils) : liseré orange, cœur jaune clair, pointe presque blanche, mèches pâles."""
    fi = p.info
    S_, core = fi[:, 1], 1 - np.abs(fi[:, 2])
    col = lerp(np.array((1.0, 0.52, 0.08)), np.array((1.0, 0.86, 0.36)), sm((core - 0.05) / 0.6))
    col = lerp(col, np.array((1.0, 0.98, 0.8)), sm((S_ - 0.6) / 0.4) * 0.6 * core)
    col = lerp(col, np.array((1.0, 0.95, 0.7)), (fi[:, 3] == 2) * 0.3)
    p.col[:, :3] = col
    p.col[:, 3] = 0.45


def chest_mark(v, n):
    """Marque de Barbe Blanche que porte Marco (croix et moustache en croissant), en relief sur le poitrail : chaque trait
    est un ruban posé sur la surface avant du corps (sommets v, normales n), un peu au-dessus d'elle."""
    front = (n[:, 2] < -0.3) & (v[:, 2] < -4.0)
    F, FN = v[front], n[front]
    strokes = []
    yv = np.linspace(25.2, 17.0, 14)
    strokes.append((np.stack((np.zeros(14), yv), 1), 0.62 - 0.12 * np.abs(yv - 22.8) / 6))     # barre verticale
    xh = np.linspace(-3.5, 3.5, 14)
    strokes.append((np.stack((xh, np.full(14, 22.8)), 1), 0.55 - 0.1 * np.abs(xh) / 3.5))       # barre horizontale
    xc = np.linspace(-4.0, 4.0, 18)
    strokes.append((np.stack((xc, 21.0 + 0.13 * xc ** 2), 1), 0.48 * (1 - (xc / 4.0) ** 2) ** 0.6 + 0.06))   # croissant
    V, Fc, off = [], [], 0
    for c, half in strokes:
        tan = np.gradient(c, axis=0)
        tan /= np.linalg.norm(tan, axis=1, keepdims=True)
        side = np.stack((-tan[:, 1], tan[:, 0]), 1)
        rv, rf, _ = ribbon2d(c, side, half, 3, 0.35)
        for q in rv:
            k = np.argmin((F[:, 0] - q[0]) ** 2 + (F[:, 1] - q[1]) ** 2)
            V.append(np.array((q[0], q[1], F[k, 2])) + FN[k] * (0.32 + q[2]))
        Fc += [tuple(i + off for i in f) for f in rf]
        off += len(rv)
    p, ob = obj_part("marque", np.array(V), Fc, 0)
    p.col[:, :3] = C_CROSS
    p.col[:, 3] = 0.0
    return p, ob


# =========================================================================== phénix complet

def build_full(skel):
    parts, objs = [], []
    # ---------------------------------------------------------------- tronc, cou et crâne (fusionnés)
    nk = ["neck_1", "neck_2", "neck_3", "head"]
    neck_pts = [skel.pivot(n) for n in nk]
    head_c = skel.local("head", (0, 24.7, -29.6))
    pieces = []
    spine = [((0, 21.2, 9.5), 2.3), ((0, 21.3, 6.5), 3.6), ((0, 21.5, 2.5), 4.7), ((0, 22.0, -2.0), 5.1),
             ((0, 22.8, -6.5), 4.8), ((0, 23.6, -10.0), 3.7)]
    sp = np.array([p for p, _ in spine])
    rr = [r for _, r in spine]
    v, f = tube(sp, rr, 20)
    pieces.append((v, f))
    # poitrail bombé
    v, f = ellipsoid((0, 21.2, -6.2), (4.6, 4.4, 4.2), segs=20, rings=12)
    pieces.append((v, f))
    # cou en S jusqu'au crâne
    npts = [np.array((0, 23.6, -10.0))] + neck_pts + [head_c]
    dense = []
    for i in range(len(npts) - 1):
        for s in np.linspace(0, 1, 4, endpoint=False):
            dense.append(npts[i] * (1 - s) + npts[i + 1] * s)
    dense.append(npts[-1])
    nr = np.interp(np.linspace(0, 1, len(dense)), [0, 0.3, 0.7, 1], [3.4, 2.3, 1.8, 2.2])
    v, f = tube(np.array(dense), nr, 16)
    pieces.append((v, f))
    # crâne fin et allongé (tête de rapace, pas de poule), prolongé par un museau effilé qui porte le bec (repère de la tête)
    sv, sf = ellipsoid((0, 24.85, -30.0), (2.05, 2.05, 3.6), segs=20, rings=12)
    pieces.append((skel.local("head", sv), sf))
    sv, sf = ellipsoid((0, 24.5, -32.4), (1.35, 1.2, 1.9), segs=16, rings=10)
    pieces.append((skel.local("head", sv), sf))
    verts, faces, off = [], [], 0
    for v, f in pieces:
        verts.append(v)
        faces += [tuple(i + off for i in q) for q in f]
        off += len(v)
    ob = new_obj("corps", np.concatenate(verts), faces)
    remesh(ob, 0.42, 8)
    v, n, t = finish(ob, False)
    body = Part("corps", v, n, t, 0)
    objs.append(ob)
    # poids le long de la colonne : queue, corps, cou (3 os), tête
    chain = [(skel.pivot("tail"), "tail"), (np.array((0, 21.5, 2.0)), "body"), (skel.pivot("neck_1"), "neck_1"),
             (skel.pivot("neck_2"), "neck_2"), (skel.pivot("neck_3"), "neck_3"), (skel.pivot("head"), "head"),
             (skel.local("head", (0, 24.5, -33.0)), "head")]
    body.weights(skel, chain_weights(v, chain))
    # couleurs : corps blanc bleuté devant, cyan, bleu profond sur le dos ; croix sombre au poitrail ; joues dorées
    y, z, x = v[:, 1], v[:, 2], v[:, 0]
    front = sm((-n[:, 2] - 0.1) / 0.7)
    top = sm((n[:, 1] - 0.2) / 0.6)
    col = lerp(C_MID, C_LIGHT, sm(front * 0.9 + 0.2 - top * 0.3))
    col = lerp(col, C_DEEP, top * 0.45 * sm((z + 4) / 10))
    col = lerp(col, C_WHITE, sm((front - 0.6) / 0.4) * sm((22.5 - y) / 4) * 0.6)
    # croix (marque de Barbe Blanche que porte Marco) sur le poitrail
    cross = ((np.abs(x) < 0.85) & (y > 17.8) & (y < 24.6)) | ((np.abs(y - 22.6) < 0.8) & (np.abs(x) < 3.0))
    cross &= (z < -7.0) & (n[:, 2] < -0.35)
    col[cross] = C_CROSS
    body.col[:, :3] = col
    body.col[:, 3] = 0.0          # le plumage couvre le corps : pas de feu qui défile dessous
    body.uv[:, 0] = np.arctan2(x, y - 21) / 1.6
    body.uv[:, 1] = z / 10.0
    parts.append(body)

    # ---------------------------------------------------------------- plumage de flammes : cou, poitrail, dos, ventre, nuque
    # (la face reste lisse sous sa huppe ; la marque du poitrail reste dégagée)
    head_c = skel.local("head", np.array((0, 24.7, -29.6)))
    fwd = skel.ldir("head", (0, 0, -1.0))
    fwd = fwd / np.linalg.norm(fwd)
    near_head = (np.linalg.norm(v - head_c, axis=1) < 3.4) | (np.linalg.norm(v - skel.local("head", np.array((0, 24.5, -32.4))), axis=1) < 2.4)
    nape = near_head & ((v - head_c) @ fwd < -0.7)            # arrière du crâne : petites plumes vers la nuque
    cross_zone = (np.abs(x) < 4.2) & (y > 16.6) & (y < 25.8) & (z < -5.5) & (n[:, 2] < -0.25)
    items = surface_feathers(v, n, ~near_head & ~cross_zone, (0, -0.3, 1.0), 2.3, 3.2, 4.8, 1.2, 21, lift=20.0)
    items += surface_feathers(v, n, nape, (0, -0.2, 1.0), 1.7, 2.2, 3.0, 0.9, 22, gold_p=0.0, lift=16.0)
    p, ob = plume_part("plumage", items, 0.2, False, 0.5)
    blue = p.info[:, 3] != 1
    p.col[blue, :3] = lerp(p.col[blue, :3], C_LIGHT, 0.15)
    p.weights(skel, chain_weights(p.v, chain))
    parts.append(p)
    objs.append(ob)

    # ---------------------------------------------------------------- marque de Barbe Blanche en relief sur le poitrail
    p, ob = chest_mark(v, n)
    p.weights(skel, chain_weights(p.v, chain))
    parts.append(p)
    objs.append(ob)

    # ---------------------------------------------------------------- bec de flamme, œil mi-clos, sourcils de flamme (tête)
    # comme dans l'anime, le bec fait partie de la tête de feu : bleu clair, fin et pointu, à peine crochu au bout (le bec
    # jaune et court d'avant faisait « poulet »)
    bv, bf = tube(np.array([(0, 24.45, -32.6), (0, 24.3, -34.8), (0, 23.95, -36.8), (0, 23.45, -38.3), (0, 22.9, -39.0), (0, 22.5, -38.9)]),
                  [1.05, 0.75, 0.48, 0.27, 0.12, 0.03], 14)
    p, ob = obj_part("bec", skel.local("head", bv), bf, 0)
    sb = np.clip((-32.6 - bv[:, 2]) / 6.4, 0, 1)
    p.col[:, :3] = lerp(lerp(C_MID, C_LIGHT, sm(sb / 0.3) * 0.8 + 0.2), C_WHITE, sm((sb - 0.45) / 0.55) * 0.55)
    p.rigid(skel, "beak")
    parts.append(p)
    objs.append(ob)
    jv, jf = tube(np.array([(0, 23.55, -32.4), (0, 23.3, -34.8), (0, 23.0, -36.6)]), [0.65, 0.42, 0.06], 10)
    p, ob = obj_part("machoire", skel.local("head", jv), jf, 0)
    p.col[:, :3] = lerp(C_MID, C_LIGHT, 0.45)
    p.rigid(skel, "jaw")
    parts.append(p)
    objs.append(ob)
    for sx in (1, -1):
        R = rmat((0, 0, -12 * sx))[:3, :3]
        # œil de Marco : amande sombre, reflet blanc, lourde paupière cyan qui en couvre le haut (regard mi-clos)
        for name, c, r, col, kind in (("oeil", (1.72 * sx, 25.15, -30.9), (0.45, 0.42, 0.95), C_EYE, 1),
                                      ("reflet", (2.03 * sx, 25.27, -31.35), (0.12, 0.14, 0.2), np.array((1.0, 1.0, 1.0)), 0),
                                      ("paupiere", (1.8 * sx, 25.5, -30.9), (0.56, 0.32, 1.12), C_LIGHT * 0.96, 0)):
            ev, ef = ellipsoid(c, r, R, 12, 6)
            p, ob = obj_part(name, skel.local("head", ev), ef, kind)
            p.col[:, :3] = col
            p.rigid(skel, "head")
            parts.append(p)
            objs.append(ob)

    # ---------------------------------------------------------------- huppe, sourcils et flammes des joues (flammes d'or)
    # huppe en TORCHE comme sur les images officielles : une grande flamme dressée sur le crâne, deux flammes qui s'ouvrent
    # de chaque côté et deux plus petites vers la nuque (l'ancienne rangée de plumes d'avant en arrière faisait crête de coq)
    locs = []
    items, crest_n = [], 0
    crest_spec = [((0, 26.55, -30.2), (0, 1.0, 0.32), 15.0, 0.55, 2.3, 2),
                  ((0, 26.4, -29.0), (0, 0.85, 0.75), 11.0, -0.5, 1.7, 1)]
    for sx in (1, -1):
        crest_spec.append(((0.95 * sx, 26.35, -30.0), (0.55 * sx, 0.9, 0.4), 10.0, 0.5 * sx, 1.6, 1))
        crest_spec.append(((0.8 * sx, 26.0, -28.6), (0.35 * sx, 0.55, 1.0), 7.5, -0.45 * sx, 1.2, 0))
    for c, d0, L, curl, w, fork in crest_spec:
        d = skel.ldir("head", d0)
        side_v = np.cross(d, skel.ldir("head", (0, 0, 1.0)))
        if np.linalg.norm(side_v) < 0.3:
            side_v = skel.ldir("head", (1.0, 0, 0))
        items.append((skel.local("head", np.array(c)), d, side_v / np.linalg.norm(side_v), L, curl, w, 0.75, 18, 4, fork, None))
        crest_n += 1
        # flamme croisée (même base, plan tourné de 90°) : la torche a du volume vue de profil
        side2 = np.cross(d / np.linalg.norm(d), side_v / np.linalg.norm(side_v))
        items.append((skel.local("head", np.array(c)), d, side2 / np.linalg.norm(side2), L * 0.85, -curl, w * 0.75, 0.6, 16, 4, max(0, fork - 1), None))
        crest_n += 1
    for sx in (1, -1):
        for c, d0, L in (((1.6 * sx, 24.3, -29.2), (0.55 * sx, 0.45, 1.0), 6.0), ((1.55 * sx, 23.5, -28.9), (0.5 * sx, 0.0, 1.0), 4.8)):  # joues
            items.append((skel.local("head", np.array(c)), skel.ldir("head", d0), skel.ldir("head", (0, 1.0, 0)), L, 0.5 * sx, 0.9, 0.5, 12, 3, 1, None))
        b = skel.local("head", np.array((1.55 * sx, 25.95, -31.2)))                     # sourcil au-dessus de l'œil
        items.append((b, skel.ldir("head", (0.4 * sx, 0.5, 1.0)), skel.ldir("head", (0, 1.0, 0)), 4.2, -0.6 * sx, 0.75, 0.4, 12, 3, 1, None))
    p, ob = plume_part("huppe", items, 0.0, True, 0.9)
    gold_colors(p)
    fi = p.info
    crest = fi[:, 0] < crest_n
    p.weights(skel, {"crest": np.where(crest, sm(fi[:, 1] / 0.25) + 0.001, 0.0), "head": np.where(crest, 1 - sm(fi[:, 1] / 0.25), 0.0),
                     "cheek_flames": np.where(crest, 0.0, 1.0)})
    parts.append(p)
    objs.append(ob)
    for i in range(0, crest_n, 2):
        locs.append((skel.idx["crest"], p.v[plume_at(p, i, 0.55)], items[i][1] / np.linalg.norm(items[i][1]), items[i][3] * 0.6, 1, 100 + i))

    # ---------------------------------------------------------------- ailes
    spec = WingSpec(
        a_root=3.0, a_fore=19.2, a_hand=33.2, a_tip=39.0, thick=1.3, camber=2.4, droop=-1.8,
        le=lambda a: -1.6 - 1.3 * np.sin(np.clip(a / 40.0, 0, 1) * math.pi),
        chord=lambda a: np.interp(a, [3, 12, 19, 27, 33, 39], [14.0, 16.5, 15.0, 12.0, 8.5, 3.0]),
        to3d=lambda A, B, T, side: np.stack((side * A, 25.0 + T, -6.0 + B), -1),
        to_ab=lambda p, side: (side * p[0], p[2] + 6.0),
        # rémiges secondaires : (position, longueur, enroulement, largeur, inclinaison vers l'extérieur)
        tongues=[(5.0 + 27.0 * t, 14.0 + 4.5 * math.sin(math.pi * t) + 1.5 * (k % 2), 0.85 if k % 2 else -0.85, 2.8 - 0.8 * t,
                  0.05 + 0.45 * t) for k, t in enumerate(np.linspace(0, 1, 12))],
        prims=[(22, 2.7, 0.8), (25.5, 2.8, -0.75), (29, 2.9, 0.8), (32, 2.9, -0.8), (35, 2.8, 0.75), (37, 2.6, -0.7), (38, 2.3, 0.65)],
        prim_angle=lambda i: 8 + 10 * i,
        # couvertures : (début en fraction de corde, longueur en fraction de corde) par rangée, pas le long de l'envergure
        cov_rows=[(0.0, 0.42), (0.26, 0.48), (0.52, 0.56)], cov_step=2.9,
        cov_angle=lambda a: 4 + 36 * np.clip((a - 3.0) / 36.0, 0, 1) ** 1.6,
        fallback={}, le_flames=8, le_size=7.0, gold_flames=6,
    )
    for side in (1, -1):
        p, ob = build_wing(skel, spec, side)
        locs += p.locs
        parts.append(p)
        objs.append(ob)

    # ---------------------------------------------------------------- queue : longues plumes de flamme fourchues (traînées)
    # et éventail de couvertures plus courtes à leur naissance, taches dorées
    items, bones = [], []
    for i in range(4):
        bone = f"trail_{i}_0"
        d = skel.ldir(bone, (0, 0, 1))
        L = 64 + 10 * (1 - abs(i - 1.5) / 1.5)     # très longues traînées comme dans l'anime
        items.append((skel.pivot(bone) + np.array((0, 0.3, 0)), d, np.cross(d, (0.0, 1.0, 0.0)), L, 0.6 if i % 2 else -0.6, 3.0, 1.0,
                      40, 5, 2, (0.3 + 0.12 * (i % 2), [1, -1])))
        bones.append(bone)
    tp = skel.pivot("tail_1")
    for i in range(5):
        ang = math.radians(-44 + 22 * i)
        d = np.array((math.sin(ang), -0.12, math.cos(ang)))
        items.append((tp + np.array((0, 0.9, -1.5)), d, np.cross(d, (0.0, 1.0, 0.0)), 15 + 5 * (1 - abs(i - 2) / 2), 0.5 if i % 2 else -0.5,
                      2.3, 0.6, 14, 4, 1, (0.3, [1, -1]) if i % 2 == 0 else None))
        bones.append("tail_1")
    p, ob = plume_part("queue", items)
    fi = p.info
    contrib = {}
    for k, bone in enumerate(bones):
        m = (fi[:, 0] == k).astype(float)
        if bone == "tail_1":
            contrib["tail_1"] = contrib.get("tail_1", 0) + m
        else:
            contrib[bone] = contrib.get(bone, 0) + m * (sm(fi[:, 1] / 0.15) + 1e-3)
            contrib["tail_1"] = contrib.get("tail_1", 0) + m * (1 - sm(fi[:, 1] / 0.15))
    p.weights(skel, contrib)
    parts.append(p)
    objs.append(ob)
    for i in range(4):
        d = skel.ldir(f"trail_{i}_0", (0, 0, 1))
        for k, ss in enumerate((0.35, 0.6, 0.85)):
            locs.append((skel.idx[f"trail_{i}_0"], p.v[plume_at(p, i, ss)], d, 6.0 + 2.5 * k, 0 if (i + k) % 2 else 2, 170 + i * 3 + k))
    for i in (0, 2, 4):
        q0, q1 = plume_at(p, 4 + i, 0.55), plume_at(p, 4 + i, 1.0)
        locs.append(loc_from(p, q0, q1, 5.0, 2 if i == 2 else 0, 130 + i))
    # flammes du dos (masse de feu sur l'échine)
    for k, zz in enumerate((-4.0, 0.5, 5.0)):
        locs.append((skel.idx["body"], np.array((0, 25.5 - abs(zz) * 0.12, zz)), np.array((0, 0.8, 0.6)) / 1.0, 6.5, 2 if k % 2 else 0, 140 + k))

    # ---------------------------------------------------------------- chaînes d'anneaux dorés
    for k in range(3):
        for j in range(FULL_CHAIN):
            bone = f"chain_{k}_{j}"
            M = skel.M(bone)
            o = skel.origin[skel.idx[bone]]
            c = o + np.array((0, 0, 2.8))
            ax = (np.array((1, 0, 0)), np.array((0, 0, 1))) if j % 2 == 0 else (np.array((0, 1, 0)), np.array((0, 0, 1)))
            tv, tf = torus(c, ax[1], ax[0], 2.9 - 0.05 * j, 0.62 - 0.017 * j, 16, 7)
            p, ob = obj_part(f"anneau_{k}_{j}", xform(M, tv), tf, 2)
            ring_colors(p, xform(M, c))
            p.rigid(skel, bone)
            parts.append(p)
            objs.append(ob)

    # ---------------------------------------------------------------- pattes : cuisses de feu, tarses cyan, serres
    for side, sname in ((1, "r"), (-1, "l")):
        x = 3.0 * side
        tv, tf = tube(np.array([(x, 19.5, 0.5), (x, 16.5, 0.6), (x, 13.0, 0.6), (x, 11.0, 0.5)]), [2.6, 2.4, 1.7, 1.0], 14)
        p, ob = obj_part(f"cuisse_{sname}", tv, tf, 0)
        s = np.clip((19.5 - p.v[:, 1]) / 8.5, 0, 1)
        flame_colors(p, s, gold=False, light=0.25)
        p.weights(skel, {f"leg_{sname}": np.ones(len(s))})
        parts.append(p)
        objs.append(ob)
        # « culotte » de plumes de flamme qui retombent sur la cuisse
        q_ok = p.v[:, 1] > 12.0
        p, ob = plume_part(f"plumes_cuisse_{sname}", surface_feathers(p.v, p.n, q_ok, (0, -1.0, 0.25), 1.7, 2.6, 3.8, 0.95, 40 + side, 0.0, 18.0),
                           0.2, False)
        p.weights(skel, {f"leg_{sname}": np.ones(len(p.v))})
        parts.append(p)
        objs.append(ob)
        locs.append((skel.idx[f"leg_{sname}"], np.array((x, 12.0, 0.8)), np.array((0, -0.3, 1.0)), 4.0, 0, 150 + side))
        leg_parts(skel, sname, side, parts, objs, full=True)

    return parts, locs, objs


def chain_weights(v, chain):
    """Poids le long d'une colonne d'os (points, nom) : segment le plus proche, fondu autour de chaque articulation."""
    P = np.array([c[0] for c in chain])
    names = [c[1] for c in chain]
    N = len(v)
    best_d = np.full(N, 1e9)
    best_seg = np.zeros(N, int)
    best_t = np.zeros(N)
    for i in range(len(P) - 1):
        a, b = P[i], P[i + 1]
        ab = b - a
        t = np.clip(((v - a) @ ab) / max(1e-9, ab @ ab), 0, 1)
        d = np.linalg.norm(v - (a + np.outer(t, ab)), axis=1)
        m = d < best_d
        best_d[m], best_seg[m], best_t[m] = d[m], i, t[m]
    contrib = {n: np.zeros(N) for n in names}
    for i in range(len(P) - 1):
        m = best_seg == i
        t = best_t[m]
        own = names[i]
        nxt = names[i + 1]
        prv = names[i - 1] if i > 0 else own
        # fondu de ±25 % autour des articulations
        w_next = sm((t - 0.75) / 0.5) * 0.5
        w_prev = sm((0.25 - t) / 0.5) * 0.5 if i > 0 else 0 * t
        contrib[own][m] += 1 - w_next - w_prev
        contrib[nxt][m] += w_next
        contrib[prv][m] += w_prev
    return contrib


def flame_colors(p, s, gold, light=0.0):
    """Langue de feu : couleur selon la position le long d'elle (s : 0 base -> 1 pointe)."""
    if gold:
        col = lerp(C_GOLD, C_GOLD_L, sm(s / 0.7))
        col = lerp(col, np.array((1.0, 0.98, 0.8)), sm((s - 0.75) / 0.25) * 0.6)
    else:
        col = lerp(C_MID, C_LIGHT, sm(s / 0.6) * 0.7 + light)
        col = lerp(col, C_DEEP, sm((s - 0.55) / 0.3) * 0.35)
        col = lerp(col, C_WHITE, sm((s - 0.85) / 0.15) * 0.5)
    p.col[:, :3] = col
    p.col[:, 3] = 0.5 if gold else 1.0
    p.uv[:, 0] = 0.0
    p.uv[:, 1] = s * 2.5
    ext = p.v - p.v.mean(0)
    p.uv[:, 0] = (ext[:, 0] + ext[:, 2]) / 8.0


def ring_colors(p, center):
    d = p.v - center
    out = np.linalg.norm(d, axis=1)
    k = sm((out - out.min()) / max(1e-6, out.max() - out.min()))
    up = sm((p.n[:, 1] + 0.2) / 1.2)
    p.col[:, :3] = lerp(lerp(np.array((0.98, 0.66, 0.12)), C_GOLD_L, k), np.array((1.0, 0.98, 0.78)), up * 0.5)
    p.col[:, 3] = 0.0


def leg_parts(skel, sname, side, parts, objs, full):
    """Tarse écailleux cyan, doigts et grosses griffes blanches recourbées ; chaque segment suit son os."""
    if full:
        shin, foot = f"shin_{sname}", f"foot_{sname}"
        o = skel.origin[skel.idx[shin]]
        tv, tf = tube(np.array([o + (0, 0.5, 0), o + (0, -3.5, 0), o + (0, -7.3, 0.1)]), [1.25, 1.0, 0.95], 12)
        p, ob = obj_part(f"tarse_{sname}", skel.local(shin, tv), tf, 1)
        scales(p)
        p.rigid(skel, shin)
        parts.append(p)
        objs.append(ob)
        fo = skel.origin[skel.idx[foot]]
        pv, pf = ellipsoid(fo + (0, -1.4, -0.3), (1.5, 1.0, 1.7), segs=12, rings=6)
        p, ob = obj_part(f"pied_{sname}", skel.local(foot, pv), pf, 1)
        scales(p)
        p.rigid(skel, foot)
        parts.append(p)
        objs.append(ob)
        toes = [(f"toe_{sname}_{i}", f"toe_{sname}_{i}_tip", f"claw_{sname}_{i}") for i in range(3)]
        back = (f"toe_{sname}_back", None, f"claw_{sname}_back")
        seg_len, claw_len, toe_r = 3.8, 3.4, 0.72
    else:
        tal = f"talon_{sname}"
        o = skel.origin[skel.idx[tal]]
        # manchette de flammes au genou (là où la jambe humaine s'arrête) puis tarse écailleux
        tv, tf = tube(np.array([o + (0, 1.2, 0), o + (0, -0.2, 0), o + (0, -1.6, 0)]), [2.5, 2.3, 1.5], 14)
        p, ob = obj_part(f"manchette_{sname}", skel.local(tal, tv), tf, 0)
        flame_colors(p, np.clip((o[1] + 1.2 - p.v[:, 1]) / 2.8, 0, 1), gold=False, light=0.35)
        p.rigid(skel, tal)
        parts.append(p)
        objs.append(ob)
        tv, tf = tube(np.array([o + (0, -1.0, 0), o + (0, -3.2, 0.1), o + (0, -5.2, 0.2)]), [1.25, 1.1, 1.15], 12)
        p, ob = obj_part(f"tarse_{sname}", skel.local(tal, tv), tf, 1)
        scales(p)
        p.rigid(skel, tal)
        parts.append(p)
        objs.append(ob)
        toes = [(f"toe_{sname}_{i}", f"toe_{sname}_{i}_mid", f"claw_{sname}_{i}") for i in range(3)]
        back = (f"toe_{sname}_back", None, f"claw_{sname}_back")
        seg_len, claw_len, toe_r = 2.9, 3.2, 0.62
    for base_b, mid_b, claw_b in toes + [back]:
        o0 = skel.origin[skel.idx[base_b]]
        dirz = -1.0 if mid_b is not None else 1.0
        if mid_b is not None:
            o1 = skel.origin[skel.idx[mid_b]]
            tv, tf = tube(np.array([o0 + (0, 0.1, 0), o1 + (0, 0.05, 0)]), [toe_r, toe_r * 0.9], 10)
            p, ob = obj_part(base_b, skel.local(base_b, tv), tf, 1)
            scales(p)
            p.rigid(skel, base_b)
            parts.append(p)
            objs.append(ob)
            oc = skel.origin[skel.idx[claw_b]]
            tv, tf = tube(np.array([o1, (o1 + oc) / 2, oc + (0, 0.05, 0)]), [toe_r * 0.9, toe_r * 0.85, toe_r * 0.75], 10)
            p, ob = obj_part(mid_b, skel.local(mid_b, tv), tf, 1)
            scales(p)
            p.rigid(skel, mid_b)
            parts.append(p)
            objs.append(ob)
        oc = skel.origin[skel.idx[claw_b]]
        if mid_b is None:
            # doigt arrière (pouce) : court segment jusqu'à la griffe
            tv, tf = tube(np.array([o0 + (0, 0.1, 0), (o0 + oc) / 2 + (0, 0.1, 0), oc + (0, 0.05, 0)]), [toe_r, toe_r * 0.92, toe_r * 0.8], 10)
            p, ob = obj_part(base_b, skel.local(base_b, tv), tf, 1)
            scales(p)
            p.rigid(skel, base_b)
            parts.append(p)
            objs.append(ob)
        # griffe : corne recourbée vers le bas, épaisse à la base, pointue
        s = np.linspace(0, 1, 9)
        pts = np.stack((np.full(9, oc[0]), oc[1] + 0.25 - 0.6 * s ** 2 * claw_len * 0.35, oc[2] + dirz * s * claw_len), 1)
        rad = toe_r * 0.95 * (1 - s) ** 0.8 + 0.03
        tv, tf = tube(pts, rad, 10)
        p, ob = obj_part(claw_b, skel.local(claw_b, tv), tf, 1)
        p.col[:, :3] = lerp(np.array((0.78, 0.86, 0.92)), C_CLAW, sm(np.linspace(0, 1, len(p.v))))
        p.rigid(skel, claw_b)
        parts.append(p)
        objs.append(ob)


def scales(p):
    """Écailles cyan : bandes plus sombres le long de la patte (sur les sommets), dessus plus clair."""
    y = p.v[:, 1]
    band = 0.5 + 0.5 * np.sin(y * 3.2 + p.v[:, 2] * 1.5)
    p.col[:, :3] = lerp(C_TALON_D, C_TALON, 0.45 + 0.55 * band)


# =========================================================================== forme hybride

def build_hybrid(skel):
    parts, objs, locs = [], [], []
    spec = WingSpec(
        a_root=4.6, a_fore=16.9, a_hand=27.4, a_tip=31.0, thick=0.95, camber=1.6, droop=1.4,
        le=lambda a: -1.3 - 0.8 * np.sin(np.clip(a / 31.0, 0, 1) * math.pi),
        chord=lambda a: np.interp(a, [3.6, 9, 16.9, 22, 27.4, 31], [11.5, 12.5, 11.0, 9.0, 6.5, 2.5]),
        to3d=lambda A, B, T, side: np.stack((side * A, 22.6 - B, 1.0 + T), -1),
        to_ab=lambda p, side: (side * p[0], 22.6 - p[1]),
        tongues=[(5.6 + 20.4 * t, 9.5 + 3.5 * math.sin(math.pi * t) + 1.2 * (k % 2), 0.85 if k % 2 else -0.85, 2.1 - 0.5 * t,
                  0.18 + 0.35 * t) for k, t in enumerate(np.linspace(0, 1, 11))],
        prims=[(13.5, 2.0, 0.8), (15.5, 2.1, -0.75), (17.0, 2.1, 0.8), (18.5, 2.1, -0.8), (19.5, 2.0, 0.75), (20.5, 1.8, -0.7)],
        prim_angle=lambda i: 28 + 10 * i,
        cov_rows=[(0.0, 0.42), (0.26, 0.48), (0.52, 0.56)], cov_step=2.3,
        cov_angle=lambda a: 4 + 30 * np.clip((a - 3.6) / 27.4, 0, 1) ** 1.6,
        fallback={"sec_{s}_hand": "wing_{s}_hand"}, le_flames=7, le_size=4.8, gold_flames=5, le_dir=(-3.0, 0.8),
    )
    for side in (1, -1):
        p, ob = build_wing(skel, spec, side)
        locs += p.locs
        parts.append(p)
        objs.append(ob)
        sname = "r" if side > 0 else "l"
        # touffe de plumes de flamme sur l'épaule, là où le bras devient aile (le bras humain est caché) : éventail de la
        # verticale vers le dehors et le bas en deux couches (devant / derrière), et trois plumes couchées sur l'omoplate
        sh = skel.pivot(f"shoulder_{sname}")
        items = []
        for i, th_deg in enumerate((112, 96, 80, 65, 50, 36, 22, 8, -6, -20, -34)):
            th_ = math.radians(th_deg)
            d = np.array((math.cos(th_) * side, math.sin(th_), 0.2 * ((i % 3) - 1)))
            L = 4.8 + 2.7 * math.sin(math.pi * i / 10)
            items.append((sh + np.array((-0.7 * side, 1.2, 0.9 + (0.4 if i % 2 else -0.4))), d, np.cross(d, (0.0, 0.0, 1.0)), L,
                          0.55 * side if i % 2 else -0.55 * side, 1.35, 0.35, 12, 3, 1 if L > 5.5 else 0,
                          (0.3, [1, -1]) if i in (2, 6, 9) else None))
        for i, dx in enumerate((-0.2, 0.25, 0.7)):
            d = np.array((dx * side, 0.35, 1.0))
            items.append((sh + np.array((-1.6 * side + dx * side, 1.6, 1.6)), d, np.cross(d, (0.0, 1.0, 0.0)), 5.0 + i, 0.5 * side, 1.3,
                          0.35, 12, 3, 1, None))
        p, ob = plume_part(f"epaule_{sname}", items)
        p.weights(skel, {f"shoulder_{sname}": np.ones(len(p.v))})
        parts.append(p)
        objs.append(ob)
        for k, i in enumerate((0, 2, 4, 6, 8, 12)):
            locs.append(loc_from(p, plume_at(p, i, 0.5), plume_at(p, i, 1.0), items[i][3] * 0.7, 1 if k == 2 else 2 if k % 2 else 0,
                                 200 + k + (6 if side < 0 else 0)))
        leg_parts(skel, sname, side, parts, objs, full=False)
        # tibias : manchon de plumes de flamme qui retombent du genou sur le tarse, avec leurs flammes
        tal = f"talon_{sname}"
        o = skel.origin[skel.idx[tal]]
        tv, tf = tube(np.array([o + (0, 3.6, 0), o + (0, 1.6, 0), o + (0, -0.6, 0)]), [2.45, 2.4, 2.0], 16)
        tv = skel.local(tal, tv)
        tn = tv - skel.local(tal, np.array([o + (0, 1.5, 0)]))[0]
        tn[:, 1] = 0.0
        ok = np.linalg.norm(tn, axis=1) > 0.5          # pas les centres des bouchons (sur l'axe)
        tn /= np.linalg.norm(tn, axis=1, keepdims=True) + 1e-9
        p, ob = plume_part(f"tibia_{sname}", surface_feathers(tv, tn, ok, (0, -1.0, 0.25), 1.45, 2.6, 3.6, 0.95,
                                                              60 + side, 0.08, 24.0), 0.2, True, 0.8)
        yy = p.v[:, 1]
        p.weights(skel, {f"leg_{sname}": sm((yy - o[1]) / 2.0), tal: 1 - sm((yy - o[1]) / 2.0) + 1e-3})
        parts.append(p)
        objs.append(ob)
        nfe = int(p.info[:, 0].max()) + 1
        for k in range(0, nfe, max(1, nfe // 4)):
            locs.append(loc_from(p, plume_at(p, k, 0.5), plume_at(p, k, 1.0), 3.0, 0 if k % 2 else 2, 220 + k + (20 if side < 0 else 0)))
    # chaînes d'anneaux dorés au bas du dos
    for k in range(3):
        for j in range(HYB_CHAIN):
            bone = f"chain_{k}_{j}"
            M = skel.M(bone)
            o = skel.origin[skel.idx[bone]]
            c = o + np.array((0, -1.25, 0))
            ax = (np.array((1, 0, 0)), np.array((0, 1, 0))) if j % 2 == 0 else (np.array((0, 0, 1)), np.array((0, 1, 0)))
            tv, tf = torus(c, ax[1], ax[0], 1.32 - 0.02 * j, 0.33 - 0.006 * j, 14, 6)
            p, ob = obj_part(f"anneau_{k}_{j}", xform(M, tv), tf, 2)
            ring_colors(p, xform(M, c))
            p.rigid(skel, bone)
            parts.append(p)
            objs.append(ob)
    return parts, locs, objs


# =========================================================================== plumes de la Tempête

def build_feathers():
    """Trois plumes de flamme (pointe vers -z, longueur ~11) : vexille cyan pâle en flamme, rachis clair, pointe dorée."""
    names = ["feather_a", "feather_b", "feather_c"]
    parts, objs = [], []
    for i, name in enumerate(names):
        L, w, curl = [(11.0, 2.6, 0.5), (8.5, 2.3, -0.6), (10.5, 2.8, 0.7)][i]
        p, ob, s = flame_tongue_3d(name, np.array((0, 0, L / 2)), np.array((0, 0, -1)), np.array((0, 1, 0)), L, w, curl, 0.45, 18, 7)
        s = 1 - s       # la pointe de la plume (avant, -z) est dorée ; la base (arrière) s'effiloche en feu
        col = lerp(C_LIGHT, C_MID, sm(s / 0.8))
        col = lerp(col, C_GOLD, sm((0.25 - s) / 0.25))
        p.col[:, :3] = col
        p.col[:, 3] = 1.0
        p.uv[:, 1] = (1 - s) * 2.0
        p.bone_name = name
        parts.append(p)
        objs.append(ob)
    return parts, names, objs


# =========================================================================== export

def export_phx(path, skel_names, parts, locs, bone_of=None):
    lines = ["phx 1", f"bones {len(skel_names)}"] + list(skel_names)
    V, T = [], []
    off = 0
    for p in parts:
        bi, bw = p.bi, p.bw
        if bone_of is not None:
            bi = np.full_like(bi, bone_of(p))
        for q in range(len(p.v)):
            x, y, z = p.v[q]
            nx, ny, nz = p.n[q]
            u, v = p.uv[q]
            r, g, b, a = np.clip(p.col[q], 0, 1)
            V.append(f"{x:.3f} {y:.3f} {z:.3f} {nx:.2f} {ny:.2f} {nz:.2f} {u:.3f} {v:.3f} {r:.3f} {g:.3f} {b:.3f} {a:.2f} {p.kind[q]} "
                     f"{bi[q, 0]} {bw[q, 0]:.3f} {bi[q, 1]} {bw[q, 1]:.3f} {bi[q, 2]} {bw[q, 2]:.3f} {p.flut[q]:.2f}")
        for fc in p.t:
            T.append(" ".join(str(int(i) + off) for i in fc))
        off += len(p.v)
    lines.append(f"v {len(V)}")
    lines += V
    lines.append(f"t {len(T)}")
    lines += T
    lines.append(f"l {len(locs)}")
    for bone, pos, d, size, typ, seed in locs:
        lines.append(f"{bone} {pos[0]:.3f} {pos[1]:.3f} {pos[2]:.3f} {d[0]:.3f} {d[1]:.3f} {d[2]:.3f} {size:.2f} {typ} {seed}")
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")
    print(f"[phenix] {os.path.basename(path)} : {len(V)} sommets, {len(T)} faces, {len(locs)} flammes")


def write_bbmodel(skel, path, new_anims):
    """Squelette du .bbmodel d'origine, sans cubes ; animations : celles refaites ici remplacent les anciennes."""
    src = json.loads(json.dumps(skel.src))
    src["elements"] = []
    src["textures"] = []
    anims = [a for a in src.get("animations", []) if a["name"] not in new_anims]
    for name, a in new_anims.items():
        anims.append(a)
    src["animations"] = anims
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        json.dump(src, fh, separators=(",", ":"))
    print(f"[phenix] {os.path.basename(path)} : {len(anims)} animations ({len(new_anims)} refaites)")


# =========================================================================== textures du corps

def write_png(a, path):
    h, w = a.shape[:2]
    img = bpy.data.images.new("out", w, h, alpha=True)
    img.pixels.foreach_set(np.clip(a[::-1], 0, 1).astype(np.float32).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def periodic_noise(n, seed, beta=1.6, cut=2, stretch=1.0):
    rng = np.random.default_rng(seed)
    fy = np.fft.fftfreq(n)[:, None] * n
    fx = np.fft.fftfreq(n)[None, :] * n
    f = np.sqrt(fx * fx + (fy * stretch) ** 2)
    f[0, 0] = 1.0
    amp = 1.0 / f ** beta
    amp[f < cut] = 0.0
    a = np.real(np.fft.ifft2(amp * np.exp(2j * np.pi * rng.random((n, n)))))
    return (a - a.min()) / (a.max() - a.min())


def textures():
    n = 256
    # base : grain de flamme très doux (le corps garde ses couleurs de sommets, à peine veiné)
    b = periodic_noise(n, 11, 1.4, 3, 0.35)
    base = np.ones((n, n, 4))
    base[..., :3] = (0.95 + 0.05 * b)[..., None]
    write_png(np.tile(base, (4, 4, 1)), os.path.join(TEX, "body.png"))
    # feu qui défile : langues étirées le long de v (vers le bord de fuite), blanches, alpha = intensité
    t1 = periodic_noise(n, 5, 1.5, 2, 0.45)
    t2 = periodic_noise(n, 9, 1.2, 4, 0.5)
    heat = np.clip(0.75 * t1 + 0.35 * t2 - 0.18, 0, 1)
    heat = sm((heat - 0.35) / 0.45)
    sc = np.ones((n, n, 4))
    sc[..., :3] = 1.0
    sc[..., 3] = heat * 0.95
    write_png(np.tile(sc, (4, 4, 1)), os.path.join(TEX, "scroll.png"))
    print("[phenix] textures body.png, scroll.png")


# =========================================================================== animations refaites dans Blender

FPS = 20


def build_rig(skel, name):
    """Os du squelette en Empties (même repère que le jeu : rotation_euler = repos + animation, ordre XYZ)."""
    root = bpy.data.objects.new(f"rig_{name}", None)
    COLL.objects.link(root)
    root.rotation_euler = (math.pi / 2, 0, 0)     # Blockbench (y en haut) -> Blender (z en haut)
    emp = {}
    for i, n in enumerate(skel.names):
        e = bpy.data.objects.new(f"{name}:{n}", None)
        COLL.objects.link(e)
        e.empty_display_size = 0.8
        p = skel.parent[i]
        e.parent = root if p < 0 else emp[skel.names[p]]
        po = np.zeros(3) if p < 0 else skel.origin[p]
        e.location = tuple(skel.origin[i] - po)
        e.rotation_mode = "XYZ"
        e.rotation_euler = tuple(np.radians(skel.rot[i]))
        emp[n] = e
    return root, emp


def fcurves_of(ob):
    ad = ob.animation_data
    if ad is None or ad.action is None:
        return []
    act = ad.action
    try:
        return list(act.fcurves)
    except Exception:
        out = []
        for layer in getattr(act, "layers", []):
            for strip in layer.strips:
                for bag in getattr(strip, "channelbags", []):
                    out.extend(bag.fcurves)
        return out


def key_anim(skel, emp, keys, length, loop):
    """keys : {os: [(temps s, (rx, ry, rz) en degrés ajoutés au repos)]} -> images clés Blender (Bézier, boucle)."""
    for e in emp.values():
        e.animation_data_clear()
        e.rotation_euler = tuple(np.radians(skel.rot[skel.idx[e.name.split(":")[1]]]))
    for bone, ks in keys.items():
        if bone not in emp:
            continue
        e = emp[bone]
        rest = skel.rot[skel.idx[bone]]
        for t, r in ks:
            e.rotation_euler = tuple(np.radians(rest + np.asarray(r, float)))
            e.keyframe_insert("rotation_euler", frame=t * FPS)
        for fc in fcurves_of(e):
            for kp in fc.keyframe_points:
                kp.interpolation = "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
            if loop:
                fc.modifiers.new("CYCLES")
            fc.update()


def sample_anim(skel, emp, keys, name, length, loop):
    """Échantillonne l'animation de Blender à chaque tick -> animation Blockbench (clés linéaires)."""
    sc = bpy.context.scene
    n = int(round(length * FPS))
    animators = {}
    for bone in keys:
        if bone not in emp:
            continue
        e = emp[bone]
        rest = skel.rot[skel.idx[bone]]
        kf = []
        for f in range(n + 1):
            sc.frame_set(f)
            r = np.degrees(np.array(e.rotation_euler)) - rest
            kf.append({"channel": "rotation", "data_points": [{"x": float(-r[0]), "y": float(-r[1]), "z": float(r[2])}],
                       "time": round(f / FPS, 4), "interpolation": "linear"})
        animators[bone] = {"name": bone, "type": "bone", "keyframes": kf}
    return {"name": name, "loop": "loop" if loop else "hold", "length": length, "animators": animators}


def wave_keys(bones_phase, length, n, fn):
    """Clés en boucle : pour chaque os, n clés sur la période, valeur fn(os, phase 0..1) (phase décalée par os)."""
    keys = {}
    for bone, lag in bones_phase:
        ks = []
        for i in range(n + 1):
            ph = i / n
            ks.append((ph * length, fn(bone, (ph - lag) % 1.0)))
        keys[bone] = ks
    return keys


def full_anims():
    """Phénix complet : vol battu ample (l'aile ondule de l'épaule à la pointe, les langues suivent en retard), plané,
    vol stationnaire, repos majestueux (ailes à demi ouvertes qui respirent)."""
    A = {}
    # battement : bras -> avant-bras -> main -> rémiges avec un retard croissant (onde qui court vers la pointe)
    def flap(bone, ph):
        c = math.cos(ph * 2 * math.pi)
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone.startswith("wing_") and bone.endswith("_arm"):
            return (-8 * s, 4 * side * s, side * (8 + 46 * c))
        if bone.endswith("_fore"):
            return (0, 8 * side * c, side * (-6 + 18 * c))
        if bone.endswith("_hand"):
            return (0, 10 * side * c, side * (-8 + 22 * c))
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, side * (4 + 2.5 * i) * c, 0)
        if bone.startswith("sec_"):
            return (10 * s, 0, 0)
        if bone == "body":
            return (3 * s, 0, 0)
        if bone == "neck_1":
            return (-3 * s, 0, 0)
        if bone == "head":
            return (3 * s, 0, 0)
        return (0, 0, 0)
    bones = []
    for sd in "rl":
        bones += [(f"wing_{sd}_arm", 0.0), (f"wing_{sd}_fore", 0.06), (f"wing_{sd}_hand", 0.12), (f"sec_{sd}_arm", 0.1), (f"sec_{sd}_fore", 0.16)]
        bones += [(f"prim_{sd}_{i}", 0.16 + 0.015 * i) for i in range(7)]
    bones += [("body", 0.25), ("neck_1", 0.3), ("head", 0.4)]
    A["flight_flap"] = (0.8, True, wave_keys(bones, 0.8, 8, flap))

    def glide(bone, ph):
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone.startswith("wing_") and bone.endswith("_arm"):
            return (2 * s, 0, side * (6 + 2.5 * s))
        if bone.endswith("_fore"):
            return (0, 2 * side, side * (-2 - 1.5 * s))
        if bone.endswith("_hand"):
            return (0, 4 * side, side * (-3 + 2 * s))
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, side * (3 + 1.2 * i + 1.5 * s), 0)
        if bone.startswith("sec_"):
            return (3 * s, 0, 0)
        return (0, 0, 0)
    A["flight_glide"] = (2.4, True, wave_keys([b for b in bones if not b[0] in ("body", "neck_1", "head")], 2.4, 6, glide))

    def hover(bone, ph):
        c = math.cos(ph * 2 * math.pi)
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone.startswith("wing_") and bone.endswith("_arm"):
            return (-14 * s, side * (-18 + 26 * s), side * (12 + 34 * c))
        if bone.endswith("_fore"):
            return (0, side * 10 * c, side * (-10 + 14 * c))
        if bone.endswith("_hand"):
            return (0, side * 12 * c, side * (-10 + 16 * c))
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, side * (6 + 2 * i) * c, 0)
        if bone.startswith("sec_"):
            return (12 * s, 0, 0)
        if bone == "body":
            return (-4 + 2 * s, 0, 0)
        return (0, 0, 0)
    A["flight_idle"] = (0.9, True, wave_keys(bones, 0.9, 8, hover))

    def idle(bone, ph):
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone.startswith("wing_") and bone.endswith("_arm"):
            return (0, side * (34 + 10 * s), side * (-26 + 10 * s))
        if bone.endswith("_fore"):
            return (0, side * 8, side * (-12 + 3 * s))
        if bone.endswith("_hand"):
            return (0, side * 8, side * (-10 + 3 * s))
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, side * (6 + 3.5 * i + 2 * s), 0)
        if bone.startswith("sec_"):
            return (-4 + 3 * s, 0, 0)
        if bone == "neck_1":
            return (-3 * s, 0, 0)
        if bone == "head":
            return (2 * s, 6 * math.sin(ph * 4 * math.pi), 0)
        if bone == "tail":
            return (-2 * s, 3 * s, 0)
        return (0, 0, 0)
    A["idle"] = (3.0, True, wave_keys(bones + [("tail", 0.2)], 3.0, 6, idle))
    return A


def hybrid_anims():
    """Forme hybride : battement (l'aile entière balaie, la main fouette en retard), repos (ailes de feu à demi
    déployées qui respirent, comme Marco à Wano), plané."""
    A = {}

    def flap(bone, ph):
        c = math.cos(ph * 2 * math.pi)
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone in ("wing_r", "wing_l"):
            return (6 + 8 * s, side * (4 + 46 * c), side * (6 + 4 * s))
        if bone.endswith("_fore"):
            return (0, side * (2 + 26 * c), 0)
        if bone.endswith("_hand"):
            return (0, side * (2 + 24 * c), 0)
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, 0, side * -(4 + 3.5 * i) * c)
        if bone.startswith("sec_"):
            return (12 * s, 0, 0)
        return (0, 0, 0)
    bones = []
    for sd in "rl":
        bones += [(f"wing_{sd}", 0.0), (f"wing_{sd}_fore", 0.07), (f"wing_{sd}_hand", 0.13), (f"sec_{sd}_arm", 0.12), (f"sec_{sd}_fore", 0.18)]
        bones += [(f"prim_{sd}_{i}", 0.17 + 0.015 * i) for i in range(6)]
    A["flight_flap"] = (0.66, True, wave_keys(bones, 0.66, 8, flap))

    def idle(bone, ph):
        s = math.sin(ph * 2 * math.pi)
        side = 1 if "_r" in bone else -1
        if bone in ("wing_r", "wing_l"):
            return (6 + 2 * s, side * (16 + 5 * s), side * (30 + 6 * s))
        if bone.endswith("_fore"):
            return (0, side * (10 + 3 * s), side * (-26 + 4 * s))
        if bone.endswith("_hand"):
            return (0, side * (8 + 2 * s), side * (-22 + 4 * s))
        if bone.startswith("prim_"):
            i = int(bone[-1])
            return (0, 0, side * -(2 + 1.2 * i) * (1 + 0.6 * s))
        if bone.startswith("sec_"):
            return (-3 + 4 * s, 0, 0)
        return (0, 0, 0)
    A["idle"] = (4.0, True, wave_keys(bones, 4.0, 6, idle))
    return A


def make_anims(skel, name, defs):
    root, emp = build_rig(skel, name)
    out = {}
    for an, (length, loop, keys) in defs.items():
        key_anim(skel, emp, keys, length, loop)
        out[an] = sample_anim(skel, emp, keys, an, length, loop)
        print(f"[phenix] animation {name}/{an} : {length} s")
    return out, root


# =========================================================================== aperçus (même calcul que le jeu)

def skin(skel, v, bi, bw, mats):
    S = [m @ np.linalg.inv(r) for m, r in zip(mats, skel.rest)]
    out = np.zeros_like(v)
    for k in range(3):
        idx = bi[:, k]
        w = bw[:, k]
        Ms = np.stack([S[i] for i in range(len(S))])
        R = Ms[idx, :3, :3]
        t = Ms[idx, :3, 3]
        out += w[:, None] * (np.einsum("nij,nj->ni", R, v) + t)
    return out


def preview_mesh(name, skel, parts, pose):
    mats = skel.matrices(pose)
    V, F, C = [], [], []
    off = 0
    for p in parts:
        V.append(skin(skel, p.v, p.bi, p.bw, mats))
        F += [tuple(int(i) + off for i in tri) for tri in p.t]
        C.append(p.col[:, :3])
        off += len(p.v)
    V = np.concatenate(V)
    ob = new_obj(name, V[:, [0, 2, 1]] * np.array((1, -1, 1)), F)
    C = np.concatenate(C)
    attr = ob.data.color_attributes.new("Col", "FLOAT_COLOR", "POINT")
    C = np.where(C > 0.04045, ((C + 0.055) / 1.055) ** 2.4, C / 12.92)   # le jeu lit des couleurs sRGB
    cols = np.concatenate([C, np.ones((len(C), 1))], 1).astype(np.float32)
    attr.data.foreach_set("color", cols.ravel())
    return ob


def render_views(ob, tag, views, focus=None, fsize=None):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sc.display.shading.light = "FLAT"
    sc.display.shading.color_type = "VERTEX"
    sc.render.resolution_x, sc.render.resolution_y = 900, 600
    sc.render.film_transparent = False
    if sc.world is None:
        sc.world = bpy.data.worlds.new("w")
    sc.display.shading.background_type = "VIEWPORT"
    sc.display.shading.background_color = (0.07, 0.09, 0.15)
    cam = bpy.data.objects.get("cam")
    if cam is None:
        cd = bpy.data.cameras.new("cam")
        cam = bpy.data.objects.new("cam", cd)
        COLL.objects.link(cam)
    sc.camera = cam
    cam.data.type = "ORTHO"
    bb = np.array([tuple(v.co) for v in ob.data.vertices])
    center = Vector(((bb[:, 0].min() + bb[:, 0].max()) / 2, (bb[:, 1].min() + bb[:, 1].max()) / 2, (bb[:, 2].min() + bb[:, 2].max()) / 2))
    size = max(np.ptp(bb[:, 0]), np.ptp(bb[:, 1]), np.ptp(bb[:, 2]))
    if focus is not None:
        center, size = Vector((float(focus[0]), -float(focus[2]), float(focus[1]))), fsize      # gros plan (repère .bbmodel)
    for o in COLL.objects:
        if o.type == "MESH":
            o.hide_render = o is not ob
    for vname, d in views:
        d = Vector(d).normalized()
        cam.data.ortho_scale = size * 1.08
        cam.location = center + d * size * 3
        cam.rotation_euler = (center - cam.location).to_track_quat("-Z", "Y").to_euler()
        sc.render.filepath = os.path.join(OUT, f"{tag}_{vname}.png")
        bpy.ops.render.render(write_still=True)


VIEWS = [("face", (0, 1, 0.25)), ("profil", (1, 0, 0.15)), ("trois_quarts", (0.8, 0.7, 0.5)), ("dessus", (0.05, -0.4, 1)), ("dos", (0.1, -1, 0.4))]


# =========================================================================== principal

def main():
    global COLL
    t0 = time.time()
    bpy.ops.wm.read_factory_settings(use_empty=True)
    COLL = bpy.context.scene.collection
    bpy.context.scene.render.fps = FPS
    full = Skel(os.path.join(PHX, "tori_tori_phoenix_full.bbmodel"), FULL_CHAIN)
    hyb = Skel(os.path.join(PHX, "tori_tori_phoenix_hybrid.bbmodel"), HYB_CHAIN)
    hide = []
    if "modeles" in ARGS or "apercus" in ARGS:
        textures()
        fparts, flocs, fobjs = build_full(full)
        hparts, hlocs, hobjs = build_hybrid(hyb)
        feathers, fnames, featobjs = build_feathers()
        hide = fobjs + hobjs + featobjs
        export_phx(os.path.join(PHX, "phoenix_full_v2.phx"), full.names, fparts, flocs)
        export_phx(os.path.join(PHX, "phoenix_hybrid_v2.phx"), hyb.names, hparts, hlocs)
        export_phx(os.path.join(PHX, "phoenix_feathers_v2.phx"), fnames, feathers, [], bone_of=lambda p: fnames.index(p.bone_name))
    new_full, new_hyb = {}, {}
    if "anims" in ARGS:
        new_full, _ = make_anims(full, "phenix", full_anims())
        new_hyb, _ = make_anims(hyb, "hybride", hybrid_anims())
    write_bbmodel(full, os.path.join(PHX, "phoenix_full_v2.bbmodel"), new_full)
    write_bbmodel(hyb, os.path.join(PHX, "phoenix_hybrid_v2.bbmodel"), new_hyb)
    if "apercus" in ARGS:
        for o in hide:
            o.hide_render = True
            o.hide_set(True)
        full2 = Skel(os.path.join(PHX, "phoenix_full_v2.bbmodel"))
        hyb2 = Skel(os.path.join(PHX, "phoenix_hybrid_v2.bbmodel"))
        for tag, sk, parts, layers in (("phenix_repos", full2, fparts, []),
                                         ("phenix_idle", full2, fparts, [("idle", 0.8, 1)]),
                                         ("phenix_vol_haut", full2, fparts, [("flight_flap", 0.0, 1)]),
                                         ("phenix_vol_bas", full2, fparts, [("flight_flap", 0.4, 1)]),
                                         ("hybride_repos", hyb2, hparts, []),
                                         ("hybride_idle", hyb2, hparts, [("idle", 1.0, 1)]),
                                         ("hybride_vol", hyb2, hparts, [("flight_flap", 0.2, 1)])):
            ob = preview_mesh(tag, sk, parts, pose_of(sk, layers))
            render_views(ob, tag, VIEWS if tag.endswith("repos") or tag.endswith("idle") else VIEWS[:3])
            if tag == "phenix_repos":
                hc = full2.local("head", np.array((0, 25.5, -32.0)))
                render_views(ob, "phenix_tete", [("face", (0, 1, 0.15)), ("profil", (1, 0, 0.1)), ("trois_quarts", (0.75, 0.75, 0.3))], hc, 30.0)
            ob.hide_render = True
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "phoenix_v2.blend"))
    print(f"[phenix] terminé en {time.time() - t0:.0f} s")


main()
