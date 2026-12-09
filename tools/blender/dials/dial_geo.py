"""Dials de Skypiea : géométrie des coquillages (low-poly anguleuse), UV, export vers le jeu.

Deux générateurs, comme les vrais coquillages :
  - coil()    : spirale hélicoïdale de Raup (conques, buccins, turbans, tarières, ammonites) ; une section (polygone
                de n côtés) tourne autour de l'axe en grandissant ; la dernière section est l'OUVERTURE, prolongée par
                une lèvre (évasée ou non) puis par la gorge (intérieur nacré) qui rentre dans le coquillage ; l'APEX
                (pointe de la spire) est fermé par un petit bouton : c'est la surface qu'on presse pour activer le Dial ;
  - revolve() : surface de révolution d'un profil (patelles, disques, dômes, cônes, puces en balle).
Le relief (côtes, rainures, nodules, épines, ailettes) est une fonction relief(t, phi) qui déforme le rayon : la
MÊME fonction sert à peindre la texture (creux sombres, crêtes claires), donc la peinture suit le modelé.

Repère de travail (Blender, px du modèle Minecraft, 1 px = 1/16 de bloc) : Z vers le haut ; chaque Dial est ensuite
orienté (orient) pour que son OUVERTURE regarde vers -Y (l'avant : vue de face de Blender) et son bouton d'activation
vers l'arrière (+Y) ou le haut.

UV : chaque surface est une grille (anneaux x côtés) posée dans un rectangle de la texture (u = tour de la section,
v = avancée le long de la croissance) : un texel de la texture correspond toujours à la même position (t, phi) du
coquillage, ce qui permet de peindre en « paramètres » (dial_paint).
"""
import math
import struct

import numpy as np

TAU = 2.0 * math.pi


class Surface:
    """Grille de sommets pts[i][j] (i : anneau, j : côté, j boucle) avec ses paramètres et son rectangle d'UV."""

    def __init__(self, name, pts, ts, uv_rect, group, flip=False, closed_j=True, paint="outer"):
        self.name = name
        self.pts = pts                  # liste d'anneaux ; un anneau = liste de n points (x, y, z)
        self.ts = ts                    # paramètre t de chaque anneau (0..1 dans la surface)
        self.uv_rect = uv_rect          # (u0, v0, u1, v1) dans [0, 1], v = 0 en HAUT de l'image (Minecraft)
        self.group = group              # shell_body, shell_spiral, activation_point, inner, lens...
        self.flip = flip
        self.closed_j = closed_j
        self.paint = paint


class Shell:
    """Un Dial : surfaces + points d'attache (repère de travail, px)."""

    def __init__(self, name):
        self.name = name
        self.surfaces = []
        self.sockets = {}               # nom -> (x, y, z)
        self.dirs = {}                  # nom -> direction (x, y, z)

    # ------------------------------------------------------------------ faces
    def faces(self):
        """Liste de faces : (groupe, peinture, [(p, uv) x 3 ou 4])."""
        out = []
        for s in self.surfaces:
            n_r = len(s.pts)
            u0, v0, u1, v1 = s.uv_rect
            tmin, tmax = s.ts[0], s.ts[-1]
            span = (tmax - tmin) or 1.0
            for i in range(n_r - 1):
                ra, rb = s.pts[i], s.pts[i + 1]
                na, nb = len(ra), len(rb)
                n = max(na, nb)
                jmax = n if s.closed_j else n - 1
                va = v0 + (v1 - v0) * (s.ts[i] - tmin) / span
                vb = v0 + (v1 - v0) * (s.ts[i + 1] - tmin) / span
                for j in range(jmax):
                    j2 = (j + 1) % n
                    ua = u0 + (u1 - u0) * j / n
                    ub = u0 + (u1 - u0) * (j + 1) / n
                    pa = ra[j % na] if na > 1 else ra[0]
                    pa2 = ra[j2 % na] if na > 1 else ra[0]
                    pb = rb[j % nb] if nb > 1 else rb[0]
                    pb2 = rb[j2 % nb] if nb > 1 else rb[0]
                    corners = [(pa, (ua, va)), (pb, (ua, vb)), (pb2, (ub, vb)), (pa2, (ub, va))]
                    # anneau réduit à un point (apex, fond) : triangle
                    clean = []
                    for c in corners:
                        if not clean or _dist(clean[-1][0], c[0]) > 1e-6:
                            clean.append(c)
                    if len(clean) > 1 and _dist(clean[0][0], clean[-1][0]) < 1e-6:
                        clean.pop()
                    if len(clean) < 3:
                        continue
                    if s.flip:
                        clean.reverse()
                    out.append((s.group, s.paint, clean))
        return out

    def transform(self, m):
        """Applique une matrice 3x3 (rotation) puis une translation : m = (R, t)."""
        R, t = m
        R = np.asarray(R, dtype=float)
        t = np.asarray(t, dtype=float)
        for s in self.surfaces:
            s.pts = [[tuple(R @ np.asarray(p) + t) for p in ring] for ring in s.pts]
        self.sockets = {k: tuple(R @ np.asarray(v) + t) for k, v in self.sockets.items()}
        self.dirs = {k: tuple(R @ np.asarray(v)) for k, v in self.dirs.items()}

    def bounds(self):
        P = np.array([p for s in self.surfaces for ring in s.pts for p in ring])
        return P.min(axis=0), P.max(axis=0)

    def snap(self, step):
        """Arrondit les sommets à une grille fine (aspect « légèrement cubique » sans pixeliser)."""
        if step <= 0:
            return
        for s in self.surfaces:
            s.pts = [[tuple(round(c / step) * step for c in p) for p in ring] for ring in s.pts]


def _dist(a, b):
    return math.sqrt(sum((a[k] - b[k]) ** 2 for k in range(3)))


# ====================================================================================== spirale de Raup

class Coil:
    """Paramètres d'une spirale hélicoïdale.

    turns    nombre de tours de la spire (de l'apex à l'ouverture)
    W        agrandissement par tour (2 = la section double à chaque tour)
    A        rayon de l'axe d'enroulement à l'ouverture (px)
    B        descente le long de l'axe à l'ouverture (px) : 0 = ammonite plate, grand = spire haute (tarière)
    S        rayon de la section à l'ouverture (px)
    shape    fonction phi -> (sx, sz) : forme de la section (rayon radial, rayon axial), 1 = cercle
    relief   fonction (t, phi) -> multiplicateur du rayon (côtes, épines...)
    """

    def __init__(self, turns, W, A, B, S, shape=None, relief=None, sides=8, rings_per_turn=9, t0=0.0, sense=1.0):
        self.turns, self.W, self.A, self.B, self.S = turns, W, A, B, S
        self.shape = shape or (lambda phi: (1.0, 1.0))
        self.relief = relief or (lambda t, phi: 1.0)
        self.sides = sides
        self.rpt = rings_per_turn
        self.t0 = t0
        self.sense = sense

    def g(self, t):
        return self.W ** (self.turns * (t - 1.0))

    def theta(self, t):
        return self.sense * TAU * self.turns * t

    def center(self, t):
        g, th = self.g(t), self.theta(t)
        return np.array([self.A * g * math.cos(th), self.A * g * math.sin(th), -self.B * g])

    def frame(self, t):
        th = self.theta(t)
        return np.array([math.cos(th), math.sin(th), 0.0]), np.array([0.0, 0.0, 1.0])

    def point(self, t, phi, scale=1.0, relief=True):
        c = self.center(t)
        er, ez = self.frame(t)
        sx, sz = self.shape(phi)
        r = self.S * self.g(t) * scale * (self.relief(t, phi) if relief else 1.0)
        return c + r * (sx * math.cos(phi) * er + sz * math.sin(phi) * ez)

    def tangent(self, t):
        e = 1e-3
        d = self.center(t + e) - self.center(t - e)
        return d / np.linalg.norm(d)

    def ring(self, t, scale=1.0, relief=True):
        n = self.sides
        return [tuple(self.point(t, TAU * j / n, scale, relief)) for j in range(n)]


def coil_shell(shell, c, lip=None, throat=0.22, thick=0.16, apex_button=0.06, uv_outer=(0, 0, 1, 0.70),
               uv_inner=(0, 0.72, 1, 0.92), uv_button=(0, 0.92, 1, 1.0), spire_split=None, uv_lip=(0, 0.70, 1, 0.72)):
    """Construit un coquillage enroulé dans `shell` à partir de la spirale `c`.

    lip : None (ouverture simple) ou dict(len=prolongement en t, flare=agrandissement de la lèvre, rings=n) ;
    throat : profondeur de la gorge (en t) ; thick : épaisseur de la coquille (fraction de la section) ;
    apex_button : longueur (en t) du bouton d'activation à la pointe.
    """
    n_rings = max(6, int(round(c.turns * c.rpt)))
    t0 = c.t0
    ts = [t0 + (1.0 - t0) * (i / n_rings) for i in range(n_rings + 1)]
    # ----- spire et dernier tour (surface extérieure)
    split = spire_split if spire_split is not None else max(t0, 1.0 - 1.0 / c.turns)
    outer = [c.ring(t) for t in ts]
    # lèvre : on prolonge la croissance au-delà de t = 1 en évasant
    lip_rings, lip_ts = [], []
    if lip:
        L, F, n = lip.get("len", 0.06), lip.get("flare", 1.3), lip.get("rings", 2)
        for k in range(1, n + 1):
            f = k / n
            t = 1.0 + L * f
            lip_rings.append(c.ring(t, scale=1.0 + (F - 1.0) * (f ** 1.4)))
            lip_ts.append(t)
    t_end = lip_ts[-1] if lip_ts else 1.0
    end_scale = (1.0 + (lip["flare"] - 1.0)) if lip else 1.0
    # surfaces extérieures : spire (t < split) et dernier tour
    i_split = max(1, min(len(ts) - 2, int(round((split - t0) / (1.0 - t0) * n_rings))))
    all_rings = outer + lip_rings
    all_ts = ts + lip_ts
    shell.surfaces.append(Surface("spire", outer[:i_split + 1], ts[:i_split + 1],
                                  (uv_outer[0], uv_outer[1], uv_outer[2], uv_outer[1] + (uv_outer[3] - uv_outer[1]) * (i_split / len(all_ts))),
                                  "shell_spiral", paint="outer"))
    shell.surfaces.append(Surface("body", all_rings[i_split:], all_ts[i_split:],
                                  (uv_outer[0], uv_outer[1] + (uv_outer[3] - uv_outer[1]) * (i_split / len(all_ts)), uv_outer[2], uv_outer[3]),
                                  "shell_body", paint="outer"))
    # ----- rebord de la lèvre puis gorge (intérieur, faces vers l'intérieur)
    inner_ts, inner_rings = [], []
    t = t_end
    inner_rings.append(c.ring(t, scale=end_scale * (1.0 - thick * 0.6), relief=False))
    inner_ts.append(0.0)
    n_th = 4
    for k in range(1, n_th + 1):
        tt = t_end - (t_end - (1.0 - throat)) * (k / n_th)
        sc = (1.0 - thick) * (1.0 if tt <= 1.0 else 1.0 + (end_scale - 1.0) * ((tt - 1.0) / max(1e-6, t_end - 1.0)))
        inner_rings.append(c.ring(tt, scale=sc, relief=False))
        inner_ts.append(k / (n_th + 1))
    # fond de la gorge : un point (sombre)
    inner_rings.append([tuple(c.center(1.0 - throat))])
    inner_ts.append(1.0)
    rim = [all_rings[-1], inner_rings[0]]
    shell.surfaces.append(Surface("lip", rim, [0.0, 1.0], uv_lip, "shell_body", paint="lip"))
    shell.surfaces.append(Surface("throat", inner_rings, inner_ts, uv_inner, "inner", paint="inner"))
    # ----- apex : bouton d'activation (petit dôme qui dépasse)
    ap = c.center(t0)
    axis = np.array([0.0, 0.0, 1.0])
    s0 = c.S * c.g(t0)
    tip = ap + axis * (s0 * 1.6 + 0.35)
    ring0 = outer[0]
    knob = [tuple(np.asarray(p) * 0.55 + (ap + axis * (s0 * 1.2 + 0.2)) * 0.45) for p in ring0]
    shell.surfaces.append(Surface("button", [ring0, knob, [tuple(tip)]], [0.0, 0.6, 1.0], uv_button,
                                  "activation_point", flip=True, paint="button"))
    # ----- points d'attache
    mouth = np.mean(np.array(all_rings[-1]), axis=0)
    tan = c.tangent(1.0)
    shell.sockets["emission_point"] = tuple(mouth + tan * 0.3)
    shell.dirs["emission_point"] = tuple(tan)
    shell.sockets["particle_socket"] = tuple(mouth + tan * 1.5)
    shell.sockets["activation_point"] = tuple(tip)
    shell.sockets["energy_core"] = tuple(c.center(0.88))
    return shell


# ====================================================================================== révolution

def revolve_surface(name, profile, sides, relief=None, uv_rect=(0, 0, 1, 1), group="shell_body", flip=False, paint="outer",
                    phase=0.0):
    """profile : liste de (r, z, t) ; relief(t, phi) -> (multiplicateur du rayon, décalage en z)."""
    rings, ts = [], []
    for r, z, t in profile:
        if r <= 1e-6:
            rings.append([(0.0, 0.0, z)])
        else:
            ring = []
            for j in range(sides):
                phi = TAU * j / sides + phase
                m, dz = relief(t, phi) if relief else (1.0, 0.0)
                ring.append((r * m * math.cos(phi), r * m * math.sin(phi), z + dz))
            rings.append(ring)
        ts.append(t)
    return Surface(name, rings, ts, uv_rect, group, flip=flip, paint=paint)


def smooth_profile(points, n):
    """Profil lissé (Catmull-Rom) de n points à partir de points de contrôle (r, z) ; t = abscisse curviligne 0..1."""
    P = [np.array(p, dtype=float) for p in points]
    P = [P[0]] + P + [P[-1]]
    pts = []
    segs = len(points) - 1
    for k in range(n + 1):
        u = k / n * segs
        i = min(segs - 1, int(u))
        f = u - i
        p0, p1, p2, p3 = P[i], P[i + 1], P[i + 2], P[i + 3]
        q = 0.5 * ((2 * p1) + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f * f + (-p0 + 3 * p1 - 3 * p2 + p3) * f ** 3)
        pts.append(q)
    L = [0.0]
    for k in range(1, len(pts)):
        L.append(L[-1] + float(np.linalg.norm(pts[k] - pts[k - 1])))
    tot = L[-1] or 1.0
    return [(max(0.0, float(p[0])), float(p[1]), L[k] / tot) for k, p in enumerate(pts)]


# ====================================================================================== reliefs utiles

def tri(x):
    """Onde triangulaire 0..1..0 de période 1 (crêtes vives)."""
    x = x - math.floor(x)
    return 1.0 - abs(2.0 * x - 1.0)


def bump(x, width):
    """Bosse étroite centrée sur les entiers (0 ailleurs)."""
    d = abs(x - round(x))
    return max(0.0, 1.0 - d / width)


# ====================================================================================== exports

def rot_x(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


def rot_y(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])


def rot_z(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def to_mc(p, center):
    """Repère de travail (Z haut, avant -Y) -> modèle d'objet Minecraft (px, 0..16, y haut, avant = nord -Z) centré sur
    (8, 8, 8) : x -> x, z -> y, y -> z (l'avant -Y devient -Z, le nord)."""
    x, y, z = p[0] - center[0], p[1] - center[1], p[2] - center[2]
    return (8.0 + x, 8.0 + z, 8.0 + y)


def face_normal(pts):
    a, b, c = (np.asarray(p, dtype=float) for p in pts[:3])
    n = np.cross(b - a, c - a)
    if len(pts) == 4:
        d = np.asarray(pts[3], dtype=float)
        n = np.cross(c - a, d - b)
    ln = np.linalg.norm(n)
    return n / ln if ln > 1e-9 else np.array([0.0, 1.0, 0.0])


def write_quads(path, faces, center):
    """Format .quads du mod : int n ; par face : normale (3 float) puis 4 x (x, y, z, u, v) ; un triangle répète son
    dernier sommet. Coordonnées en px du modèle d'objet (0..16), UV en 0..1."""
    data = []
    for _g, _p, corners in faces:
        pts = [to_mc(p, center) for p, _uv in corners]
        uvs = [uv for _p2, uv in corners]
        if len(pts) == 3:
            pts.append(pts[2])
            uvs.append(uvs[2])
        n = face_normal(pts)
        data.append((n, pts, uvs))
    with open(path, "wb") as fh:
        fh.write(struct.pack(">i", len(data)))
        for n, pts, uvs in data:
            fh.write(struct.pack(">3f", *[float(v) for v in n]))
            for p, uv in zip(pts, uvs):
                fh.write(struct.pack(">5f", float(p[0]), float(p[1]), float(p[2]), float(uv[0]), float(uv[1])))
    return len(data)
