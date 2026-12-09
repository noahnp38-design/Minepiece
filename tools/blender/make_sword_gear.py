"""Épéistes : fourreaux de chaque sabre, ceinture, fiches des sabres (registre JSON) et aperçus.

Lancer (depuis la racine du projet) :
  blender -b --factory-startup --python tools/blender/make_sword_gear.py [-- --no-render]

Références officielles (One Piece Wiki, sections « Appearance ») :
  Wado Ichimonji   fourreau entièrement blanc, kojiri modeste ; poignée blanche, tsuba ronde dorée.
  Sandai Kitetsu   fourreau rouge profond, deux fermoirs dorés rapprochés au milieu, kojiri doré.
  Shusui           fourreau noir orné de cercles rouge sombre partagés en trois, kojiri doré.
  Enma             saya laquée lilas, fleurs dorées à cinq pétales sur chaque face, grand kojiri ajouré de trèfles avec
                   un large anneau à boutons au-dessus, sageo sous la bouche avec deux glands pendants, 2e cordon plus bas.
  Yubashiri        fourreau laqué noir aux fins motifs dorés.
  Ame no Habakiri  saya laquée blanc uni, fleurs claires à cinq pétales sur les deux faces, kojiri doré.
  Shigure          1re moitié verte et bosselée, 2e moitié blanche et lisse, motifs circulaires sur tout le fourreau.
  Kikoku           saya laquée noire, kojiri doré, ligne de croix blanches sur les deux faces, sageo rouge sur un quart.
  Yakuza Kasen     canne de bois toute simple (shikomizue), sans garde.
  Ace              fourreau noir (sabre d'abordage).  Gryphon : fourreau bleu.
  Yoru             PAS de fourreau : tenu tête en bas contre le dos par deux boucles. Kiribachi, Funkfreed : dans le dos.

Produit :
  src/client/resources/assets/minepiece/models/sword/<id>_scabbard.quads    fourreau (unités du modèle d'objet)
  src/client/resources/assets/minepiece/textures/entity/sword/<id>_scabbard.png
  src/main/resources/assets/minepiece/sword_gear/<id>.json                 fiche du sabre (registre) : les champs réglables
        à la main (mount, belt, styles, draw_animation, back) sont CONSERVÉS d'un lancement à l'autre ; les champs
        « generated » sont recalculés depuis le modèle du sabre.
  src/client/java/minepiece/noah/client/sword/SwordBeltModel.java          ceinture (GÉNÉRÉ) + textures/entity/sword/sword_belt.png
  tools/sword_gear/*.bbmodel                                                fourreaux et ceinture pour Blockbench
  tools/blender/out/sword/                                                  aperçus (face, profil, dos, 3/4) + sword_gear.blend
"""
import base64
import json
import math
import os
import sys
import uuid

import bpy
import numpy as np
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402
import sword_gear_common as sg  # noqa: E402

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS
OUT = os.path.join(HERE, "out", "sword")
BB_DIR = os.path.join(sg.ROOT, "tools", "sword_gear")
QUADS_DIR = os.path.join(sg.CLIENT_ASSETS, "models", "sword")
TEX_DIR = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword")
BELT_JAVA = os.path.join(sg.ROOT, "src", "client", "java", "minepiece", "noah", "client", "sword", "SwordBeltModel.java")
for d in (OUT, BB_DIR, QUADS_DIR, TEX_DIR, sg.GEAR_DIR, os.path.dirname(BELT_JAVA)):
    os.makedirs(d, exist_ok=True)

TEX_W, TEX_H, BODY_ROWS = 1024, 128, 96

GOLD = ((0.86, 0.67, 0.24), (0.55, 0.37, 0.10), (0.99, 0.88, 0.50))
SILVER_WHITE = ((0.84, 0.84, 0.81), (0.60, 0.60, 0.58), (0.98, 0.98, 0.96))
IRON = ((0.46, 0.46, 0.49), (0.26, 0.26, 0.29), (0.68, 0.68, 0.72))
BRASS = ((0.78, 0.60, 0.27), (0.48, 0.34, 0.12), (0.95, 0.82, 0.48))
BEIGE_GOLD = ((0.86, 0.76, 0.52), (0.58, 0.48, 0.28), (0.97, 0.91, 0.72))

# kind : katana (saya laquée, kurikata, sageo), saber (fourreau occidental : chape, bracelet), cane (canne de bois)
DESIGNS = {
    "wado_ichimonji": dict(kind="katana", lacquer=(0.93, 0.93, 0.90), metal=SILVER_WHITE, cord=(0.97, 0.97, 0.95),
                           kojiri=0.035, kojiri_dh=0.035),
    "sandai_kitetsu": dict(kind="katana", lacquer=(0.50, 0.06, 0.07), metal=GOLD, cord=(0.13, 0.08, 0.07),
                           clasps=((0.405, 0.43), (0.47, 0.495))),
    "shisui": dict(kind="katana", lacquer=(0.075, 0.07, 0.085), metal=GOLD, cord=(0.16, 0.15, 0.17), motif="tomoe"),
    "enma": dict(kind="katana", lacquer=(0.60, 0.47, 0.76), metal=GOLD, cord=(0.90, 0.86, 0.96), motif="flower",
                 motif_col=GOLD, kojiri=0.075, kojiri_dh=0.11, ring=(0.885, 0.905), tufts=True, cord2=0.55),
    "yubashiri": dict(kind="katana", lacquer=(0.07, 0.065, 0.07), metal=GOLD, cord=(0.12, 0.11, 0.10), motif="vine"),
    "ame_no_habakiri": dict(kind="katana", lacquer=(0.95, 0.95, 0.93), metal=GOLD, cord=(0.97, 0.96, 0.93),
                            motif="flower", motif_col=((0.86, 0.80, 0.62), (0.70, 0.62, 0.42), (0.96, 0.93, 0.80))),
    "shigure": dict(kind="katana", lacquer=(0.94, 0.94, 0.92), lacquer_front=(0.20, 0.47, 0.30), metal=SILVER_WHITE,
                    cord=(0.20, 0.35, 0.25), motif="rings"),
    "kikoku": dict(kind="katana", lacquer=(0.07, 0.065, 0.075), metal=GOLD, cord=(0.72, 0.09, 0.11), motif="plus",
                   sageo=(0.07, 0.32)),
    "yakuza_kasen": dict(kind="cane", lacquer=(0.50, 0.34, 0.19), metal=((0.30, 0.24, 0.17), (0.18, 0.14, 0.10),
                                                                         (0.42, 0.34, 0.24)), cord=(0.30, 0.22, 0.14)),
    "kikoku_": None,
    "ace": dict(kind="saber", lacquer=(0.08, 0.08, 0.09), metal=GOLD, cord=(0.10, 0.10, 0.11)),
    "gryphon": dict(kind="saber", lacquer=(0.15, 0.29, 0.62), metal=BEIGE_GOLD, cord=(0.12, 0.20, 0.42)),
    "marine_saber": dict(kind="saber", lacquer=(0.09, 0.085, 0.09), metal=BRASS, cord=(0.11, 0.10, 0.10)),
    # épées des officiers de la Marine (tools/MakeMarineOfficerSwords.java) : cuir bleu marine et or (lieutenant),
    # cuir noir et argent (commandant), fourreau blanc et or (capitaine)
    "sabre_lieutenant": dict(kind="saber", lacquer=(0.09, 0.14, 0.33), metal=GOLD, cord=(0.08, 0.10, 0.22)),
    "rapiere_commandant": dict(kind="saber", lacquer=(0.07, 0.07, 0.08), metal=SILVER_WHITE, cord=(0.10, 0.10, 0.12)),
    "sabre_capitaine": dict(kind="saber", lacquer=(0.93, 0.93, 0.91), metal=GOLD, cord=(0.10, 0.14, 0.34)),
    "sabre_forge": dict(kind="katana", lacquer=(0.25, 0.15, 0.10), metal=IRON, cord=(0.16, 0.11, 0.08),
                        geometry_from="wado_ichimonji"),
}
DESIGNS.pop("kikoku_")

# armes portées dans le dos (pas de fourreau) : garde au point anchor (px, repère du torse), lame vers down
BACK = {
    "yoru": dict(anchor=[0.0, -1.2, 3.25], down=[0.10, 1.0, 0.0], edge=[1.0, 0.0, 0.0],
                 loops=[0.30, 0.72], draw_animation="back"),
    "kiribachi": dict(anchor=[-3.0, 0.2, 3.0], down=[0.62, 1.0, 0.0], edge=[1.0, -0.62, 0.0],
                      loops=[0.28, 0.66], draw_animation="back"),
    "funkfreed": dict(anchor=[-3.0, 0.2, 3.0], down=[0.62, 1.0, 0.0], edge=[1.0, -0.62, 0.0],
                      loops=[0.30, 0.70], draw_animation="back"),
    "cloud_sword": dict(anchor=[3.0, 0.2, 3.0], down=[-0.62, 1.0, 0.0], edge=[1.0, 0.62, 0.0],
                        loops=[0.30, 0.70], draw_animation="back"),
}


# --------------------------------------------------------------------------- géométrie du fourreau

class Patch:
    """Petits carrés de couleur unie dans le bas de la texture (intérieur, métal, cordon, laque, gland)."""
    COLS = ("interior", "metal", "cord", "lacquer", "tuft", "metal_dark")

    @staticmethod
    def uv(name):
        i = Patch.COLS.index(name)
        return ((i * 16 + 8) / TEX_W, (BODY_ROWS + 8) / TEX_H)


def ring_dirs(K, n_exp):
    out = []
    for k in range(K + 1):
        phi = 2 * math.pi * k / K
        c, s = math.cos(phi), math.sin(phi)
        sy = -math.copysign(abs(c) ** (2.0 / n_exp), c)
        sz = -math.copysign(abs(s) ** (2.0 / n_exp), s)
        out.append((sy, sz, k / K))
    return out


def scabbard_geometry(a, d):
    """Fourreau dans le repère de l'objet. Renvoie (faces, infos) ; face = (normale, [(p, uv) x 3 ou 4])."""
    kind = d["kind"]
    kx, tip, z0 = a["kx"], a["tip"], a["z0"]
    yc = a["yc"]
    ext = {"katana": 0.55, "saber": 0.35, "cane": 0.45}[kind]
    xa, xb = kx + 0.05, tip + ext
    L = xb - xa
    # besoin de place station par station (+ marge), maximum glissant depuis la pointe : le fourreau s'affine
    need = np.maximum.accumulate(a["need_h"][::-1])[::-1]

    def H_need(x):
        return float(np.interp(x, a["xs"], need, left=need[0], right=need[-1]))

    t_need = float(np.max(a["need_t"]))
    T0 = {"katana": max(0.44, t_need + 0.17), "saber": max(0.34, t_need + 0.14), "cane": 0.0}[kind]
    n_exp = {"katana": 2.4, "saber": 3.2, "cane": 2.0}[kind]
    margin = {"katana": 0.20, "saber": 0.16, "cane": 0.0}[kind]
    if kind == "cane":
        R0 = max(0.62, H_need(kx + 0.3) + 0.18, t_need + 0.3)

    bands = []                                  # (s0, s1, dh, matériau)
    if kind == "katana":
        bands.append((0.0, 0.028, 0.06, "metal"))
        kl = d.get("kojiri", 0.045)
        bands.append((1.0 - kl, 1.0, d.get("kojiri_dh", 0.06), "metal"))
        for c0, c1 in d.get("clasps", ()):
            bands.append((c0, c1, 0.05, "metal"))
        if "ring" in d:
            bands.append((d["ring"][0], d["ring"][1], 0.085, "metal"))
    elif kind == "saber":
        bands.append((0.0, 0.085, 0.05, "metal"))           # bouterolle de bouche (chape haute)
        bands.append((0.30, 0.33, 0.04, "metal"))           # bracelet du milieu
        bands.append((0.86, 1.0, 0.05, "metal"))            # chape de la pointe
    else:
        bands.append((0.0, 0.02, 0.03, "metal"))
        bands.append((0.975, 1.0, 0.02, "metal"))

    def radii(s, x, inside_band=True):
        if kind == "cane":
            r = R0
            return r, r
        h = max(0.42 if kind == "katana" else 0.36, H_need(min(x, tip - 0.2)) + margin)
        t = T0 * (1.0 - 0.10 * s)
        if kind == "saber" and s > 0.86:          # la chape se termine en pointe arrondie
            k = (s - 0.86) / 0.14
            h *= 1.0 - 0.35 * k * k
        dh = 0.0
        if inside_band:
            for s0, s1, b, _m in bands:
                if s0 <= s <= s1:
                    dh = max(dh, b)
        return h + dh, t + dh

    # stations : régulières + bords des bagues (marche nette : deux anneaux au même x)
    base = list(np.linspace(0.0, 1.0, 64))
    edges = sorted({e for s0, s1, _b, _m in bands for e in (s0, s1)})
    stations = []
    for s in sorted(set(base) | set(edges)):
        if any(abs(s - e) < 1e-9 for e in edges):
            stations.append((s, False))
            stations.append((s, True))
        else:
            stations.append((s, True))
    # ordre des deux anneaux d'une marche : on passe d'abord par l'anneau « hors bague » si on entre dans une bague
    fixed = []
    for i, (s, inb) in enumerate(stations):
        fixed.append([s, inb])
    rings = []
    for s, inb in fixed:
        x = xa + s * L
        if inb:
            h, t = radii(s, x, True)
        else:
            h, t = radii(s, x, False)
        rings.append((s, x, h, t))
    # trie : pour un x de bord, mettre l'anneau dont le rayon prolonge le précédent en premier
    ordered = []
    i = 0
    while i < len(rings):
        if i + 1 < len(rings) and abs(rings[i][0] - rings[i + 1][0]) < 1e-9:
            r1, r2 = rings[i], rings[i + 1]
            prev = ordered[-1] if ordered else None
            if prev is not None and abs(r1[2] - prev[2]) > abs(r2[2] - prev[2]):
                r1, r2 = r2, r1
            ordered += [r1, r2]
            i += 2
        else:
            ordered.append(rings[i])
            i += 1
    rings = ordered

    K = 16
    dirs = ring_dirs(K, n_exp)
    faces = []

    def ring_pts(x, h, t):
        y = yc(min(x, tip))
        if kind == "cane":
            y = yc(kx + 0.3)
        return [np.array([x, y + h * sy, z0 + t * sz]) for sy, sz, _v in dirs]

    def add(vs, centre):
        p = [np.array(v[0]) for v in vs]
        n = np.cross(p[1] - p[0], p[2] - p[0])
        if np.linalg.norm(n) < 1e-12 and len(p) == 4:
            n = np.cross(p[2] - p[0], p[3] - p[0])
        if np.linalg.norm(n) < 1e-12:
            return
        n = n / np.linalg.norm(n)
        fc = sum(p) / len(p)
        if np.dot(n, fc - centre) < 0:
            vs = vs[::-1]
            n = -n
        faces.append((n, vs))

    prev = None
    for s, x, h, t in rings:
        pts = ring_pts(x, h, t)
        if prev is not None:
            ps, ppts = prev
            for k in range(K):
                v0, v1 = dirs[k][2], dirs[k + 1][2]
                u0 = ps * (TEX_W - 0.0) / TEX_W
                u1 = s
                quad = [(ppts[k], (u0, v0 * BODY_ROWS / TEX_H)), (pts[k], (u1, v0 * BODY_ROWS / TEX_H)),
                        (pts[k + 1], (u1, v1 * BODY_ROWS / TEX_H)), (ppts[k + 1], (u0, v1 * BODY_ROWS / TEX_H))]
                centre = np.array([0.5 * (x + xa + ps * L), yc(min(x, tip)), z0])
                if all(np.linalg.norm(quad[0][0] - q[0]) < 1e-9 for q in quad[1:2]) and \
                        np.linalg.norm(quad[2][0] - quad[3][0]) < 1e-9:
                    continue
                add(quad, centre)
        prev = (s, pts)

    # bout (kojiri / chape / embout) arrondi
    s_end, x_end, h_end, t_end = rings[-1]
    cap_mat = "metal"
    last = ring_pts(x_end, h_end, t_end)
    steps = 4
    rnd = {"katana": 0.35, "saber": 0.55, "cane": 0.30}[kind]
    for j in range(1, steps + 1):
        th = (math.pi / 2) * j / steps
        xx = x_end + rnd * math.sin(th) * (h_end if kind != "katana" else 0.7)
        k_r = math.cos(th)
        cur = ring_pts(xx, max(h_end * k_r, 0.02), max(t_end * k_r, 0.02))
        uvm = Patch.uv(cap_mat)
        for k in range(K):
            quad = [(last[k], uvm), (cur[k], uvm), (cur[k + 1], uvm), (last[k + 1], uvm)]
            add(quad, np.array([x_end, yc(min(x_end, tip)), z0]))
        last = cur

    # bouche : fond sombre légèrement en retrait
    _s0, x0, h0, t0 = rings[0]
    rim = ring_pts(x0, h0, t0)
    inner = ring_pts(x0 + 0.02, h0 * 0.82, t0 * 0.72)
    deep = np.array([x0 + 0.6, yc(x0), z0])
    for k in range(K):
        add([(rim[k], Patch.uv("metal")), (inner[k], Patch.uv("metal")), (inner[k + 1], Patch.uv("metal")),
             (rim[k + 1], Patch.uv("metal"))], np.array([x0 - 1.0, yc(x0), z0]))
        add([(inner[k], Patch.uv("interior")), (deep, Patch.uv("interior")), (inner[k + 1], Patch.uv("interior"))],
            np.array([x0 - 1.0, yc(x0), z0]))

    # kurikata (bouton du cordon) sur la face extérieure (-z), côté tranchant ; point d'attache de la ceinture
    s_k = 0.115 if kind != "saber" else 0.045
    x_k = xa + s_k * L
    h_k, t_k = radii(s_k, x_k)
    yk = yc(x_k) - 0.40 * h_k
    attach = np.array([x_k, yk, z0 - t_k - 0.30])
    if kind == "katana":
        box(faces, (x_k - 0.30, yk - 0.20, z0 - t_k - 0.30), (x_k + 0.30, yk + 0.20, z0 - t_k + 0.05), "lacquer")
        if d.get("tufts"):
            # Enma : deux glands pendants (vers le bas une fois porté : +y de l'objet, côté du dos de la lame)
            for i, dx in enumerate((-0.18, 0.22)):
                y_top = yc(x_k) + 0.3 * h_k
                box(faces, (x_k + dx - 0.07, y_top, z0 - t_k - 0.32), (x_k + dx + 0.07, y_top + 2.4 + 0.4 * i,
                                                                         z0 - t_k - 0.18), "cord")
                yb = y_top + 2.4 + 0.4 * i
                box(faces, (x_k + dx - 0.22, yb, z0 - t_k - 0.42), (x_k + dx + 0.22, yb + 0.9, z0 - t_k - 0.08), "tuft")
    elif kind == "saber":
        # anneau de suspension du bracelet haut
        box(faces, (x_k - 0.12, yc(x_k) - h_k - 0.35, z0 - 0.10), (x_k + 0.12, yc(x_k) - h_k + 0.02, z0 + 0.10), "metal")
        attach = np.array([x_k, yc(x_k) - h_k - 0.3, z0])
    else:
        attach = np.array([x_k, yc(kx + 0.3) - R0, z0])

    info = {"xa": xa, "xb": xb, "L": L, "s_kurikata": s_k, "attach": attach, "bands": bands, "n_exp": n_exp,
            "H_mouth": rings[0][2], "T_mouth": rings[0][3]}
    return faces, info


def box(faces, lo, hi, mat):
    x0, y0, z0 = lo
    x1, y1, z1 = hi
    c = np.array([(x0 + x1) / 2, (y0 + y1) / 2, (z0 + z1) / 2])
    P = [np.array(p, dtype=np.float64) for p in ((x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
                                                  (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1))]
    uv = Patch.uv(mat)
    for idx in ((0, 1, 2, 3), (4, 5, 6, 7), (0, 1, 5, 4), (3, 2, 6, 7), (0, 3, 7, 4), (1, 2, 6, 5)):
        vs = [(P[i], uv) for i in idx]
        p = [P[i] for i in idx]
        n = np.cross(p[1] - p[0], p[2] - p[0])
        n /= np.linalg.norm(n)
        if np.dot(n, sum(p) / 4 - c) < 0:
            vs = vs[::-1]
            n = -n
        faces.append((n, vs))


# --------------------------------------------------------------------------- texture (pixel art)

def shade(col, k):
    return tuple(min(1.0, max(0.0, c * k)) for c in col)


def paint_scabbard(a, d, info):
    rng = np.random.default_rng(abs(hash(a["id"])) % (2 ** 32))
    W, H = TEX_W, BODY_ROWS
    L = info["L"]
    per = 2 * math.pi * math.sqrt((info["H_mouth"] ** 2 + info["T_mouth"] ** 2) / 2)
    img = np.zeros((TEX_H, TEX_W, 4), dtype=np.float32)
    S = (np.arange(W) + 0.5) / W                       # le long du fourreau (0 bouche -> 1 bout)
    V = (np.arange(H) + 0.5) / H                       # autour (0 tranchant/haut, 0.25 face ext., 0.5 dos, 0.75 face int.)
    SS, VV = np.meshgrid(S, V)
    A = SS * L                                         # unités le long
    B = VV * per                                       # unités autour
    lac = np.array(d["lacquer"], dtype=np.float32)
    col = np.broadcast_to(lac, (H, W, 3)).copy()
    if "lacquer_front" in d:                           # Shigure : 1re moitié verte bosselée
        front = SS < 0.5
        col[front] = d["lacquer_front"]
        bump = (np.sin(A * 9.0) * np.sin(B * 9.0) > 0.35) & front
        col[bump] *= 1.18
        pit = (np.sin(A * 9.0 + 1.6) * np.sin(B * 9.0 + 1.6) > 0.55) & front
        col[pit] *= 0.78
    # brillance de la laque : un filet clair en haut de la face extérieure, un plus discret sur la face intérieure
    for v0, k in ((0.13, 1.22), (0.14, 1.12), (0.62, 1.10)):
        rows = np.abs(VV - v0) < 0.5 / H + 1e-6
        col[rows] *= k
    noise = rng.normal(1.0, 0.022, (H, W, 1)).astype(np.float32)
    col *= noise

    def disk(ca, cb, r):
        return (A - ca) ** 2 + (B - cb) ** 2 <= r * r

    side_b = (0.25 * per, 0.75 * per)
    motif = d.get("motif")
    if motif:
        mc = d.get("motif_col", GOLD)
        step = {"tomoe": 2.6, "flower": 3.0, "plus": 1.7, "rings": 1.9, "vine": 1.0}[motif]
        a0 = 0.16 * L
        centers = np.arange(a0, 0.90 * L, step)
        for cb in side_b:
            if motif == "vine":
                # rinceau doré : fine ligne ondulée + petites volutes
                wave = cb + 0.20 * np.sin(A / 1.1)
                line = (np.abs(B - wave) < 0.045) & (SS > 0.10) & (SS < 0.92)
                col[line] = GOLD[0]
                for ca in np.arange(0.14 * L, 0.90 * L, 2.2):
                    cbb = cb + 0.20 * math.sin(ca / 1.1) + 0.16
                    ring = disk(ca, cbb, 0.14) & ~disk(ca, cbb, 0.08)
                    col[ring] = GOLD[2]
                continue
            for ca in centers:
                if motif == "tomoe":
                    r = 0.40
                    m = disk(ca, cb, r)
                    col[m] = (0.46, 0.05, 0.06)
                    ang = np.arctan2(B - cb, A - ca)
                    for th in (math.pi / 2, math.pi / 2 + 2 * math.pi / 3, math.pi / 2 + 4 * math.pi / 3):
                        dl = np.abs(np.sin(ang - th)) * np.sqrt((A - ca) ** 2 + (B - cb) ** 2)
                        along = np.cos(ang - th) > 0
                        col[m & (dl < 0.035) & along] = (0.10, 0.02, 0.03)
                    col[disk(ca, cb, r) & ~disk(ca, cb, r - 0.05)] = (0.30, 0.03, 0.04)
                elif motif == "flower":
                    ang = np.arctan2(B - cb, A - ca)
                    rr = np.sqrt((A - ca) ** 2 + (B - cb) ** 2)
                    petal = rr < 0.34 * (0.55 + 0.45 * np.abs(np.cos(2.5 * ang)))
                    col[petal] = mc[0]
                    col[petal & (rr > 0.26 * (0.55 + 0.45 * np.abs(np.cos(2.5 * ang))))] = mc[1]
                    col[disk(ca, cb, 0.08)] = mc[2]
                elif motif == "plus":
                    m = ((np.abs(A - ca) < 0.22) & (np.abs(B - cb) < 0.07)) | ((np.abs(A - ca) < 0.07) & (np.abs(B - cb) < 0.22))
                    col[m] = (0.96, 0.96, 0.95)
                elif motif == "rings":
                    m = disk(ca, cb, 0.26) & ~disk(ca, cb, 0.19)
                    col[m] = shade(col[int(np.clip(cb / per * H, 0, H - 1)), int(np.clip(ca / L * W, 0, W - 1))], 0.72)
    # sageo rouge (Kikoku) : cordon croisé sur un quart du fourreau
    if "sageo" in d:
        s0, s1 = d["sageo"]
        zone = (SS > s0) & (SS < s1)
        diag = ((np.mod(A * 3.2 + B * 3.2, 1.0) < 0.42) | (np.mod(A * 3.2 - B * 3.2, 1.0) < 0.42)) & zone
        col[diag] = d["cord"]
        col[diag & ((np.mod(A * 3.2 + B * 3.2, 1.0) < 0.06) | (np.mod(A * 3.2 - B * 3.2, 1.0) < 0.06))] = shade(d["cord"], 0.6)
    # cordon (sageo) noué au kurikata, 2e cordon (Enma)
    for sc in [info["s_kurikata"]] + ([d["cord2"]] if "cord2" in d else []):
        band = np.abs(SS - sc) < 0.012
        braid = band & (np.mod(np.floor(A * 24) + np.floor(B * 24), 2) == 0)
        col[band] = d["cord"]
        col[braid] = shade(d["cord"], 0.82)
    # bagues de métal : contour sombre, reflet au milieu
    metal, dark, light = d["metal"]
    for s0, s1, _dh, _m in info["bands"]:
        m = (SS >= s0) & (SS <= s1)
        col[m] = metal
        col[m & (np.abs(VV - 0.13) < 1.5 / H)] = light
        col[m & ((np.abs(SS - s0) < 1.0 / W) | (np.abs(SS - s1) < 1.0 / W))] = dark
        if "ring" in d and abs(s0 - d["ring"][0]) < 1e-9:      # Enma : boutons de l'anneau
            for vb in np.arange(0.0625, 1.0, 0.125):
                col[m & (np.abs(VV - vb) < 1.2 / H)] = light
        if s1 >= 0.999 and d.get("motif") == "flower" and "ring" in d:   # Enma : trèfles ajourés du kojiri
            for cb in side_b:
                ca = (s0 + 0.5 * (s1 - s0)) * L
                for k in range(3):
                    th = k * 2 * math.pi / 3 + math.pi / 2
                    col[m & disk(ca + 0.20 * math.cos(th), cb + 0.20 * math.sin(th), 0.12)] = (0.20, 0.13, 0.30)
    if d["kind"] == "cane":   # veines du bois
        grain = np.sin(B * 7.0 + 0.8 * np.sin(A * 0.9)) > 0.6
        col[grain] *= 0.82
    img[:H, :, :3] = np.clip(col, 0, 1)
    img[:H, :, 3] = 1.0
    # carrés unis (bas de la texture)
    patches = {"interior": (0.05, 0.04, 0.04), "metal": metal, "cord": d["cord"], "lacquer": d["lacquer"],
               "tuft": shade(d["cord"], 0.9), "metal_dark": dark}
    for name, c in patches.items():
        i = Patch.COLS.index(name)
        img[BODY_ROWS:BODY_ROWS + 16, i * 16:(i + 1) * 16, :3] = c
        img[BODY_ROWS:BODY_ROWS + 16, i * 16:(i + 1) * 16, 3] = 1.0
    return img


# --------------------------------------------------------------------------- écritures

def quads_file(faces):
    out = []
    for n, vs in faces:
        if len(vs) == 3:
            vs = list(vs) + [vs[2]]
        out.append((tuple(float(c) for c in n), [(tuple(float(c) for c in p), (float(uv[0]), float(uv[1]))) for p, uv in vs]))
    return out


def png_b64(path):
    with open(path, "rb") as fh:
        return "data:image/png;base64," + base64.b64encode(fh.read()).decode("ascii")


def bb_texture(path, w, h):
    return {"name": os.path.basename(path), "id": "0", "width": w, "height": h, "uv_width": w, "uv_height": h,
            "particle": False, "render_mode": "default", "visible": True, "mode": "bitmap", "saved": True,
            "uuid": str(uuid.uuid4()), "source": png_b64(path)}


def write_bbmodel_mesh(path, name, faces, tex_path):
    verts, bfaces = {}, {}
    for fi, (_n, vs) in enumerate(faces):
        keys = []
        for p, _uv in vs:
            k = "v%d" % len(verts)
            verts[k] = [round(float(c), 5) for c in p]
            keys.append(k)
        bfaces["f%d" % fi] = {"uv": {k: [round(uv[0] * TEX_W, 4), round(uv[1] * TEX_H, 4)] for k, (_p, uv) in zip(keys, vs)},
                              "vertices": keys, "texture": 0}
    el = {"name": name, "type": "mesh", "uuid": str(uuid.uuid4()), "origin": [0, 0, 0], "rotation": [0, 0, 0],
          "export": True, "visibility": True, "locked": False, "render_order": "default", "allow_mirror_modeling": True,
          "vertices": verts, "faces": bfaces}
    doc = {"meta": {"format_version": "4.10", "model_format": "free", "box_uv": False}, "name": name,
           "model_identifier": "", "visible_box": [1, 1, 0], "variable_placeholders": "", "variable_placeholder_buttons": [],
           "timeline_setups": [], "unhandled_root_fields": {}, "resolution": {"width": TEX_W, "height": TEX_H},
           "elements": [el], "outliner": [el["uuid"]], "textures": [bb_texture(tex_path, TEX_W, TEX_H)]}
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(doc, fh)


def write_profile(sid, gen, defaults):
    """Fiche du sabre : les champs réglables existants sont gardés, « generated » est recalculé."""
    path = os.path.join(sg.GEAR_DIR, sid + ".json")
    old = {}
    if os.path.exists(path):
        with open(path, encoding="utf-8") as fh:
            old = json.load(fh)
    doc = {"_doc": "Fiche de sabre (registre des épéistes). Réglable à la main : mount, belt, back, styles, "
                   "draw_animation, single_sword_only. « generated » est recalculé par tools/blender/make_sword_gear.py "
                   "depuis le modèle du sabre (unités du modèle d'objet).",
           "id": "minepiece:" + sid}
    for k, v in defaults.items():
        doc[k] = old.get(k, v)
    doc["generated"] = gen
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(doc, fh, indent=2, ensure_ascii=False)
    return doc


def r5(v):
    return [round(float(c), 4) for c in v]


def disp(a, ctx):
    r, t, s = sg.display(a["model"], ctx)
    return {"rotation": r5(r), "translation": r5(t), "scale": round(float(s[0]), 4)}


# --------------------------------------------------------------------------- ceinture (modèle Java + texture)

LEATHER = (0.21, 0.135, 0.085)
LEATHER_D = (0.12, 0.075, 0.045)
STITCH = (0.50, 0.38, 0.24)
BUCKLE = (0.74, 0.69, 0.55)
BUCKLE_D = (0.42, 0.38, 0.30)


def belt_paint(face, a, b, W, H, P):
    edge = b < 0.25 or b > H - 0.25 or a < 0.25 or a > W - 0.25
    if face in ("top", "bottom"):
        return shade(LEATHER, 0.8)
    if edge:
        return LEATHER_D
    if abs(b - 0.45) < 0.08 or abs(b - (H - 0.45)) < 0.08:
        return STITCH if int(a * 4) % 2 == 0 else LEATHER
    k = 1.0 + 0.05 * math.sin(a * 2.3 + b * 1.7)
    return shade(LEATHER, k)


def buckle_paint(face, a, b, W, H, P):
    frame = a < 0.5 or a > W - 0.5 or b < 0.5 or b > H - 0.5
    if frame:
        if a < 0.25 or a > W - 0.25 or b < 0.25 or b > H - 0.25:
            return BUCKLE_D
        return BUCKLE if (a + b) % 1.0 > 0.2 else shade(BUCKLE, 1.15)
    if abs(a - W / 2) < 0.16:
        return BUCKLE_D                      # ardillon
    return LEATHER


def plate_paint(face, a, b, W, H, P):
    if face in ("top", "bottom"):
        return LEATHER_D
    if a < 0.25 or a > W - 0.25 or b < 0.25 or b > H - 0.25:
        return LEATHER_D
    for ra, rb in ((0.5, 0.5), (W - 0.5, 0.5), (0.5, H - 0.5), (W - 0.5, H - 0.5)):
        if (a - ra) ** 2 + (b - rb) ** 2 < 0.04:
            return BUCKLE                     # rivets
    return shade(LEATHER, 1.08)


def ring_paint(face, a, b, W, H, P):
    return BUCKLE if (a + b) % 0.5 > 0.12 else BUCKLE_D


def belt_parts(belt):
    y0, y1 = belt["y0"], belt["y1"]
    h = round((y1 - y0) * 4) / 4
    hw, hd = 4.5, 2.5
    cubes = [
        me.Cube("belt_front", (-hw, y0, -hd), (2 * hw, h, 0.25), belt_paint),
        me.Cube("belt_back", (-hw, y0, hd - 0.25), (2 * hw, h, 0.25), belt_paint),
        me.Cube("belt_right", (-hw, y0, -hd + 0.25), (0.25, h, 2 * hd - 0.5), belt_paint),
        me.Cube("belt_left", (hw - 0.25, y0, -hd + 0.25), (0.25, h, 2 * hd - 0.5), belt_paint),
        me.Cube("buckle", (-1.0, y0 - 0.25, -hd - 0.25), (2.0, h + 0.5, 0.25), buckle_paint),
        me.Cube("frog", (hw, y0 - 0.25, -1.25), (0.25, h + 1.75, 2.0), plate_paint),
    ]
    for i, z in enumerate((-1.0, -0.5, 0.0)):
        cubes.append(me.Cube("ring_%d" % i, (hw, y0 + h + 1.25, z), (0.5, 0.5, 0.5), ring_paint))
    root = me.Part("root")
    root.add(me.Part("belt", (0, 0, 0), (0, 0, 0), cubes))
    return root, cubes


def write_belt_java(root, tex_w, tex_h):
    lines = me.java_mesh_lines(root)
    src = f"""package minepiece.noah.client.sword;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.PartPose;
import net.minecraft.client.model.geom.builders.CubeListBuilder;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.client.model.geom.builders.MeshDefinition;
import net.minecraft.client.model.geom.builders.PartDefinition;

/**
 * Ceinture des épéistes (GÉNÉRÉ par tools/blender/make_sword_gear.py : ne pas modifier à la main).
 * Repère du torse (px, y vers le bas, avant vers -z) ; texture textures/entity/sword/sword_belt.png ({tex_w} x {tex_h}
 * unités, 4 pixels par unité). La plaque « frog » sur la hanche gauche porte les anneaux d'où partent les attaches des fourreaux.
 */
public final class SwordBeltModel {{
\tprivate SwordBeltModel() {{}}

\tpublic static LayerDefinition createLayer() {{
\t\tMeshDefinition mesh = new MeshDefinition();
\t\tPartDefinition root = mesh.getRoot();
{chr(10).join(lines)}
\t\treturn LayerDefinition.create(mesh, {tex_w}, {tex_h});
\t}}

\tpublic static ModelPart belt(ModelPart root) {{
\t\treturn root.getChild("belt");
\t}}
}}
"""
    with open(BELT_JAVA, "w", encoding="utf-8") as fh:
        fh.write(src)


def write_belt_bbmodel(cubes, tex_path, tex_w, tex_h, ppu):
    els = []
    for c in cubes:
        x, y, z = c.origin
        w, h, d = c.size
        # repère du jeu (y vers le bas, gauche +x) -> Blockbench (y vers le haut, vu comme en jeu) : rotation de 180° autour de z
        frm = [-(x + w), 24 - (y + h), z]
        to = [-x, 24 - y, z + d]
        u, v = c.tex
        els.append({"name": c.name, "box_uv": True, "rescale": False, "locked": False, "render_order": "default",
                    "from": frm, "to": to, "autouv": 0, "color": 0, "origin": [0, 24, 0], "uv_offset": [u, v],
                    "faces": {}, "type": "cube", "uuid": str(uuid.uuid4())})
    doc = {"meta": {"format_version": "4.10", "model_format": "modded_entity", "box_uv": True}, "name": "sword_belt",
           "model_identifier": "sword_belt", "visible_box": [1, 1, 0], "variable_placeholders": "",
           "variable_placeholder_buttons": [], "timeline_setups": [], "unhandled_root_fields": {},
           "resolution": {"width": tex_w, "height": tex_h}, "elements": els,
           "outliner": [{"name": "belt", "origin": [0, 24, 0], "rotation": [0, 0, 0], "uuid": str(uuid.uuid4()),
                         "export": True, "isOpen": True, "visibility": True, "children": [e["uuid"] for e in els]}],
           "textures": [bb_texture(tex_path, tex_w * ppu, tex_h * ppu) | {"uv_width": tex_w, "uv_height": tex_h}]}
    with open(os.path.join(BB_DIR, "sword_belt.bbmodel"), "w", encoding="utf-8") as fh:
        json.dump(doc, fh)


# --------------------------------------------------------------------------- aperçus Blender

SKIN = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "annexe", "pirate_0.png")
PLAYER = [  # nom, pivot, origine du cube, taille, uv, uv de la 2e couche
    ("head", (0, 0, 0), (-4, -8, -4), (8, 8, 8), (0, 0), (32, 0)),
    ("body", (0, 0, 0), (-4, 0, -2), (8, 12, 4), (16, 16), (16, 32)),
    ("right_arm", (-5, 2, 0), (-3, -2, -2), (4, 12, 4), (40, 16), (40, 32)),
    ("left_arm", (5, 2, 0), (-1, -2, -2), (4, 12, 4), (32, 48), (48, 48)),
    ("right_leg", (-1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (0, 16), (0, 32)),
    ("left_leg", (1.9, 12, 0), (-2, 0, -2), (4, 12, 4), (16, 48), (0, 48)),
]
MC_BL = np.array([[1 / 16, 0, 0, 0], [0, 0, 1 / 16, 0], [0, -1 / 16, 0, 1.5], [0, 0, 0, 1]])


def to_bl(M):
    return Matrix([list(r) for r in (MC_BL @ M)])


def player_object(pose):
    import sword_preview as rs
    parts = []
    for name, pivot, origin, size, uv, uv2 in PLAYER:
        cubes = [rs.GCube(name, origin, size, uv), rs.GCube(name + "_2", origin, size, uv2, 0.25)]
        parts.append((name, pivot, (0, 0, 0), cubes, None))
    return rs.build_object(parts, 64, 64, SKIN, "player", pose)


def mesh_object(name, faces, tex_path, M):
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
    nt = mat.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(tex_path, check_existing=True)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    obj.data.materials.append(mat)
    obj.matrix_world = to_bl(M)
    return obj


def item_object(sid, M):
    """Le vrai modèle d'objet du sabre (unités de l'objet), placé par la matrice M (objet -> px du modèle)."""
    import mcmodel
    obj, _m = mcmodel.import_json(os.path.join(sg.ITEM_MODELS, sid + ".json"),
                                  os.path.join(sg.CLIENT_ASSETS, "textures", "item", sid + ".png"), "item_" + sid)
    # import_json : bl = MC_TO_BL * p / 16 ; on revient aux unités de l'objet puis on applique M
    back = np.array([[16, 0, 0, 0], [0, 0, 16, 0], [0, -16, 0, 0], [0, 0, 0, 1]], dtype=np.float64)
    obj.matrix_world = to_bl(M @ back)
    return obj


def main():
    belt = sg.load_belt()
    analyses, gear = {}, {}
    for sid, d in DESIGNS.items():
        a = sg.analyze(sid, d.get("geometry_from"))
        analyses[sid] = a
        faces, info = scabbard_geometry(a, d)
        img = paint_scabbard(a, d, info)
        tex_path = os.path.join(TEX_DIR, sid + "_scabbard.png")
        me.save_png(img, tex_path)
        sg.write_quads(os.path.join(QUADS_DIR, sid + "_scabbard.quads"), quads_file(faces))
        write_bbmodel_mesh(os.path.join(BB_DIR, sid + "_scabbard.bbmodel"), sid + "_scabbard", faces, tex_path)
        gen = {"koiguchi": r5(a["O"]), "axis": r5(a["eA"]), "edge": r5(a["eU"]), "scale": round(a["scale"], 4),
               "blade_length": round(a["blade_len"], 3), "scabbard_length": round(info["L"], 3),
               "hand_grip": r5(a["grip"]), "mouth_grip": r5(a["mouth_grip"]), "attach": r5(info["attach"]),
               "scabbard_model": "minepiece:models/sword/%s_scabbard.quads" % sid,
               "scabbard_texture": "minepiece:textures/entity/sword/%s_scabbard.png" % sid,
               "item_model": "minepiece:item/" + sid, "kind": d["kind"],
               "display_right": disp(a, "thirdperson_righthand"), "display_left": disp(a, "thirdperson_lefthand")}
        long_blade = a["blade_len"] * a["scale"] > 21.0
        defaults = {"mount": "hip",
                    "belt": {"offset": [0.0, 0.0, 0.0], "pitch": -6.0 if long_blade else 0.0, "yaw": 0.0, "roll": 0.0},
                    "styles": ["ittoryu", "nitoryu", "santoryu"] if d["kind"] != "cane" else ["ittoryu", "nitoryu"],
                    "single_sword_only": False, "draw_animation": "katana"}
        gear[sid] = (write_profile(sid, gen, defaults), faces, tex_path)
        print("fourreau %-16s lame %.1f u  fourreau %.1f u  faces %d  koiguchi x %.2f  échelle %.3f" % (
            sid, a["blade_len"], info["L"], len(faces), a["kx"], a["scale"]))
    for sid, b in BACK.items():
        a = sg.analyze(sid)
        analyses[sid] = a
        gen = {"koiguchi": r5(a["O"]), "axis": r5(a["eA"]), "edge": r5(a["eU"]), "scale": round(a["scale"], 4),
               "blade_length": round(a["blade_len"], 3), "hand_grip": r5(a["grip"]), "mouth_grip": r5(a["mouth_grip"]),
               "item_model": "minepiece:item/" + sid, "kind": "back",
               "display_right": disp(a, "thirdperson_righthand"), "display_left": disp(a, "thirdperson_lefthand")}
        defaults = {"mount": "back", "back": {"anchor": b["anchor"], "down": b["down"], "edge": b["edge"], "loops": b["loops"]},
                    "styles": ["ittoryu"], "single_sword_only": True, "draw_animation": b["draw_animation"]}
        write_profile(sid, gen, defaults)
        print("dans le dos %-12s lame %.1f u  koiguchi x %.2f" % (sid, a["blade_len"], a["kx"]))

    # ceinture
    root, cubes = belt_parts(belt["belt"])
    tex_w = 64
    tex_h = me.pack(cubes, tex_w)
    tex_h = 1 << max(4, math.ceil(math.log2(tex_h)))
    ppu = 4
    arr = me.paint_texture(cubes, tex_w, tex_h, ppu)
    belt_tex = os.path.join(TEX_DIR, "sword_belt.png")
    me.save_png(arr, belt_tex)
    write_belt_java(root, tex_w, tex_h)
    write_belt_bbmodel(cubes, belt_tex, tex_w, tex_h, ppu)
    print("ceinture : texture %d x %d unités (x%d)" % (tex_w, tex_h, ppu))

    if RENDER:
        previews(belt, analyses, gear, root, tex_w, tex_h, belt_tex)


def previews(belt, analyses, gear, root, tex_w, tex_h, belt_tex):
    import sword_preview as rs
    sets = [("1", ["wado_ichimonji"]), ("2", ["wado_ichimonji", "sandai_kitetsu"]),
            ("3", ["wado_ichimonji", "sandai_kitetsu", "shisui"])]
    for tag, swords in sets:
        sc = rs.setup_scene()
        player_object({})
        me.build_blender(root, tex_w, tex_h, belt_tex, "belt")
        for i, sid in enumerate(swords):
            prof, faces, tex = gear[sid]
            slot = belt["hip_slots"][i]
            bo = prof["belt"]
            M = sg.sheath_matrix(analyses[sid], np.array(slot["anchor"]) + np.array(bo["offset"]),
                                 slot["pitch"] + bo["pitch"], slot["yaw"] + bo["yaw"], slot["roll"] + bo["roll"])
            mesh_object("saya_" + sid, faces, tex, M)
            item_object(sid, M)
        views = [("face", (0, -3.2, 1.2), 2.6), ("gauche", (3.2, 0, 1.1), 2.6), ("dos", (0, 3.2, 1.2), 2.6),
                 ("trois_quarts", (2.4, -2.2, 1.6), 2.6)]
        paths = []
        for name, loc, ortho in views:
            cam = rs.camera("cam_" + name, loc, (0, 0, 0.95), ortho=ortho)
            p = os.path.join(OUT, "ceinture_%s_%s.png" % (tag, name))
            rs.render(sc, cam, p, 520, 640)
            paths.append(p)
        rs.sheet(paths, os.path.join(OUT, "ceinture_%s_sabres.png" % tag))
        if tag == "3":
            bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "sword_gear.blend"))
    # tous les fourreaux côte à côte (vue de la face extérieure)
    sc = rs.setup_scene()
    for i, sid in enumerate(DESIGNS):
        prof, faces, tex = gear[sid]
        a = analyses[sid]
        M = sg.m4(None, [0, 0, 0]) @ sg.m4(np.diag([1, 1, 1]) * 1.0) @ sg.m4(None, [-a["O"][0], -a["O"][1] + i * 3.2, -a["O"][2]])
        mesh_object("lineup_" + sid, faces, tex, M)
    cam = rs.camera("cam_lineup", (0.9, -1.2, 1.5 - 0.1 * len(DESIGNS)), (0.9, 0, 1.5 - 0.1 * len(DESIGNS)), ortho=3.4)
    rs.render(sc, cam, os.path.join(OUT, "fourreaux_tous.png"), 1400, 1500)


if __name__ == "__main__":
    main()
