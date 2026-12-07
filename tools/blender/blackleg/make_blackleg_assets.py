"""Jambe Noire : textures des effets et logos des techniques.

Lancer (depuis la racine du projet) :
  "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/blackleg/make_blackleg_assets.py

Produit :
  src/client/resources/assets/minepiece/textures/fx/blackleg/diable_leg_heat.png   64 x 64, même disposition que le skin :
      jambe droite (couches intérieure et extérieure) incandescente, rouge sombre à la hanche -> orange -> jaune -> blanc
      chaud au pied, veines de chaleur ; transparente ailleurs. L'intensité passe par l'alpha (rendu « eyes » en 26.3).
  .../textures/fx/blackleg/flame_crescent.png   256 x 64 : croissant de feu (u le long de l'arc, v du bord extérieur 0
      au bord intérieur 1), bord chaud blanc-jaune, cœur orange, traîne rouge qui s'effiloche.
  .../textures/fx/blackleg/pressure_ring.png    128 x 32 : onde de compression (u autour, v de l'intérieur à l'extérieur),
      liseré net à l'extérieur, voile doux vers l'intérieur, stries.
  src/client/resources/assets/minepiece/textures/gui/fruit/blackleg_0..3.png   64 x 64 : logos ronds (bord doré,
      silhouette noire anonyme du vrai squelette posé dans Blender) : Premier Hachis, Extra Hachis, Flambage Shot,
      Diable Jambe.
  tools/blender/out/blackleg/icons_planche.png   les quatre logos agrandis (contrôle).
Palette du feu : #9C1400, #FF3100, #FF7900, #FFC928, #FFF4C2 (jamais de bleu).
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Vector  # noqa: E402

import dj_pose as P  # noqa: E402
import dj_preview as V  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures")
FX = os.path.join(ASSETS, "fx", "blackleg")
GUI = os.path.join(ASSETS, "gui", "fruit")
OUT = os.path.join(ROOT, "tools", "blender", "out", "blackleg")
BLEND = os.path.join(HERE, "blend", "diable_jambe_rig.blend")

DEEP, RED, ORANGE, GOLD, WHITE = (0x9C1400, 0xFF3100, 0xFF7900, 0xFFC928, 0xFFF4C2)
RNG = np.random.default_rng(1964)


def rgb(c):
    return np.array([(c >> 16 & 255) / 255.0, (c >> 8 & 255) / 255.0, (c & 255) / 255.0], dtype=np.float32)


def ramp(u, stops):
    """Couleur le long de stops [(position, couleur)] (u : tableau 0..1)."""
    u = np.clip(u, 0.0, 1.0)
    out = np.zeros(u.shape + (3,), dtype=np.float32)
    pos = [s[0] for s in stops]
    cols = [rgb(s[1]) for s in stops]
    for i in range(len(stops) - 1):
        a, b = pos[i], pos[i + 1]
        m = (u >= a) & (u <= b)
        k = ((u - a) / max(b - a, 1e-6))[..., None]
        out[m] = (cols[i] * (1 - k) + cols[i + 1] * k)[m]
    out[u < pos[0]] = cols[0]
    out[u > pos[-1]] = cols[-1]
    return out


def noise2(h, w, scale, octaves=4, seed=0):
    """Bruit de valeur lissé (0..1), répétable horizontalement."""
    r = np.random.default_rng(seed)
    acc = np.zeros((h, w), dtype=np.float32)
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        gh, gw = max(2, int(h / scale * 2 ** o) + 1), max(2, int(w / scale * 2 ** o))
        g = r.random((gh, gw)).astype(np.float32)
        ys = np.linspace(0, gh - 1, h)
        xs = np.linspace(0, gw, w, endpoint=False)
        y0 = np.floor(ys).astype(int)
        y1 = np.minimum(y0 + 1, gh - 1)
        x0 = np.floor(xs).astype(int) % gw
        x1 = (x0 + 1) % gw
        fy = (ys - np.floor(ys))[:, None]
        fx = (xs - np.floor(xs))[None, :]
        fy = fy * fy * (3 - 2 * fy)
        fx = fx * fx * (3 - 2 * fx)
        v = (g[y0][:, x0] * (1 - fx) + g[y0][:, x1] * fx) * (1 - fy) + (g[y1][:, x0] * (1 - fx) + g[y1][:, x1] * fx) * fy
        acc += amp * v
        tot += amp
        amp *= 0.5
    return acc / tot


def save(arr_top_down, path):
    """arr : (h, w, 4) en lignes du haut vers le bas, 0..1."""
    os.makedirs(os.path.dirname(path), exist_ok=True)
    V.write_rgba(np.flipud(np.clip(arr_top_down, 0, 1)).astype(np.float32), path)
    print("écrit", os.path.relpath(path, ROOT))


# ------------------------------------------------------------------ jambe incandescente

def leg_heat():
    img = np.zeros((64, 64, 4), dtype=np.float32)
    veins = noise2(64, 64, 6, 4, 11)
    veins = 1.0 - np.abs(veins - 0.5) * 2.0          # crêtes : veines
    veins = np.clip((veins - 0.55) / 0.45, 0, 1) ** 1.5
    stops = [(0.0, DEEP), (0.3, RED), (0.55, ORANGE), (0.8, GOLD), (1.0, WHITE)]
    for (x0, y0) in ((0, 16), (0, 32)):   # jambe droite, puis pantalon droit (couche extérieure)
        outer = y0 == 32
        # côtés : y0 + 4 .. y0 + 16 (hanche -> pied), x0 .. x0 + 16
        for y in range(y0 + 4, y0 + 16):
            h = (y - (y0 + 4)) / 11.0        # 0 hanche -> 1 pied
            for x in range(x0, x0 + 16):
                k = 0.18 + 0.82 * h ** 1.3
                v = veins[y, x] * (0.6 + 0.4 * h)
                u = np.clip(h * 0.85 + v * 0.35, 0, 1)
                col = ramp(np.array([u]), stops)[0]
                a = np.clip(k * (0.75 + 0.5 * v), 0, 1) * (0.7 if outer else 1.0)
                img[y, x, :3] = col
                img[y, x, 3] = a
        # dessus (hanche) : faible ; dessous (semelle) : blanc chaud
        img[y0:y0 + 4, x0 + 4:x0 + 8, :3] = rgb(DEEP)
        img[y0:y0 + 4, x0 + 4:x0 + 8, 3] = 0.15
        img[y0:y0 + 4, x0 + 8:x0 + 12, :3] = rgb(GOLD) * 0.5 + rgb(WHITE) * 0.5
        img[y0:y0 + 4, x0 + 8:x0 + 12, 3] = 0.95 * (0.7 if outer else 1.0)
    save(img, os.path.join(FX, "diable_leg_heat.png"))


# ------------------------------------------------------------------ croissant de feu

def crescent():
    h, w = 64, 256
    v = (np.arange(h) / (h - 1))[:, None] * np.ones((1, w))      # 0 bord extérieur -> 1 bord intérieur
    u = np.ones((h, 1)) * (np.arange(w) / (w - 1))[None, :]
    n = noise2(h, w, 10, 4, 5)
    streak = noise2(h, w, 3, 3, 9)
    edge = np.exp(-((v - 0.08) / 0.06) ** 2)                      # liseré chaud près du bord extérieur
    body = np.clip(1.0 - v / (0.55 + 0.35 * n), 0, 1) ** 1.4
    tips = np.sin(np.pi * np.clip(u, 0, 1)) ** 0.7
    tear = np.clip(1.0 - (v - 0.35) * 2.2 * (0.6 + 0.8 * streak), 0, 1)  # la traîne s'effiloche
    a = np.clip((0.9 * edge + 0.75 * body) * tips * tear, 0, 1)
    heat = np.clip(1.0 - v * 1.3 + 0.25 * (n - 0.5), 0, 1)
    col = ramp(heat, [(0.0, DEEP), (0.3, RED), (0.55, ORANGE), (0.8, GOLD), (1.0, WHITE)])
    img = np.concatenate([col, a[..., None]], axis=2).astype(np.float32)
    save(img, os.path.join(FX, "flame_crescent.png"))


# ------------------------------------------------------------------ onde de pression

def pressure_ring():
    h, w = 32, 128
    v = (np.arange(h) / (h - 1))[:, None] * np.ones((1, w))      # lignes : v (0 intérieur -> 1 extérieur)
    stri = noise2(h, w, 2, 3, 21)
    rim = np.exp(-((v - 0.86) / 0.07) ** 2)
    veil = np.clip(v / 0.86, 0, 1) ** 2 * (v < 0.86)
    a = np.clip(0.95 * rim + 0.35 * veil * (0.6 + 0.6 * stri), 0, 1)
    img = np.ones((h, w, 4), dtype=np.float32)
    img[..., 3] = a
    # GuraMesh.ring : v = 0 à l'intérieur, 1 à l'extérieur ; la texture est lue avec v vers le bas : ligne 0 = v 0
    save(img, os.path.join(FX, "pressure_ring.png"))


# ------------------------------------------------------------------ logos

def icon_poses():
    """Poses dessinées pour les logos (repère perso de dj_pose) : [(pose, opacité)], azimut de la caméra, fond chaud.
    Plusieurs poses = traînée de mouvement (membres fantômes plus pâles), le corps reste net."""
    from dj_anims import AIR, STANCE
    from dj_attacks import with_root
    from dj_pose import arm, chamber, leg, pose, reach
    S = STANCE
    # Premier Hachis : coup de pied avant sauté, jambe droite tendue, gauche repliée derrière, bras serrés
    hit = pose(S, hips=(0.6, 0, 1), pelvis=(-18, 6, 0), spine=(-6, 0, 0), chest=(-4, 0, 0), neck=(2, 0, 0),
               head=(8, 0, 0),
               arm_R=arm(dir=(0.2, -0.55, -0.8), elbow=20, twist=10),
               arm_L=arm(dir=(0.2, -0.7, -0.6), elbow=30, twist=10),
               leg_L=leg(pos=(2.0, 5.5, -4.5), lock=0.0, toe=40))
    reach(hit, "R", 12, -4, ext=0.99, toe=60)
    premier = [(with_root(hit, 0, 9, 0), 1.0)]
    # Extra Hachis : en l'air, éventail de coups de pied (jambes fantômes)
    base = pose(AIR, pelvis=(-24, -4, 0), spine=(-4, 0, 0), chest=(4, 0, 0), head=(12, 0, 0),
                arm_R=arm(dir=(0.25, -0.5, -0.8), elbow=30, twist=14),
                arm_L=arm(dir=(0.25, -0.6, -0.7), elbow=30, twist=14))
    extra = []
    for s, elev, w in (("R", 12, 1.0), ("R", 48, 0.75), ("R", -22, 0.75), ("R", 78, 0.5), ("R", -50, 0.5)):
        p = pose(base)
        reach(p, s, elev, -4, ext=0.98, toe=55)
        chamber(p, "L", up=8.0, fwd=1.5, toe=25)
        extra.append((with_root(p, 0, 10, 0), w))
    # Flambage Shot : corps penché en arrière, jambe droite dressée à la verticale, prête à s'abattre
    coil = pose(S, hips=(0, 0.4, 0), pelvis=(-14, 0, 0), spine=(-4, 0, 0), chest=(-2, 0, 0), neck=(4, 0, 0),
                head=(16, 0, 0),
                arm_R=arm(dir=(0.3, -0.3, -0.9), elbow=20, twist=14),
                arm_L=arm(dir=(0.3, -0.4, -0.85), elbow=20, twist=14))
    chamber(coil, "L", up=5.0, fwd=0.5, toe=30)
    flambage = []
    p = pose(coil)
    reach(p, "R", 58, -4, ext=0.99, toe=60)
    flambage.append((with_root(p, 0, 10, 0, pitch=-40), 1.0))
    # Diable Jambe : en garde sur la jambe gauche, genou droit levé haut (la jambe qui brûle)
    guard = pose(S, hips=(0.4, -1.2, 0), pelvis=(-6, -6, 0), spine=(2, 2, 0), chest=(4, 4, 0), head=(-6, 4, 0),
                 arm_R=arm(dir=(0.3, -0.7, -0.5), elbow=40, twist=12),
                 arm_L=arm(dir=(0.3, -0.6, 0.6), elbow=46, twist=10),
                 leg_L=leg(pos=(2.2, 2.0, -0.6), rot=(0, -10, 0)))
    chamber(guard, "R", up=13.5, fwd=6.0, toe=40)
    diable = [(guard, 1.0)]
    return [("blackleg_0", premier, 180.0, False),
            ("blackleg_1", extra, 180.0, False),
            ("blackleg_2", flambage, 180.0, False),
            ("blackleg_3", diable, 158.0, True)]


def body_points(sc):
    dg = bpy.context.evaluated_depsgraph_get()
    pts = []
    for ob in sc.objects:
        if ob.type != "MESH" or ob.name.startswith("dj_ground"):
            continue
        ev = ob.evaluated_get(dg)
        me = ev.to_mesh()
        pts += [ev.matrix_world @ v.co for v in me.vertices]
        ev.to_mesh_clear()
    return pts


def silhouette(rig, poses, azim, size=512):
    """Silhouettes des poses, recadrées en carré sur leur boîte : canal 0 = pose principale (opacité 1),
    canal 1 = poses fantômes (traînée, opacité < 1)."""
    sc = bpy.context.scene
    if rig.animation_data is not None:
        rig.animation_data.action = None
    pts = []
    for p, _ in poses:
        P.apply_pose(rig, p)
        bpy.context.view_layer.update()
        pts += body_points(sc)
    lo = Vector((min(p.x for p in pts), min(p.y for p in pts), min(p.z for p in pts)))
    hi = Vector((max(p.x for p in pts), max(p.y for p in pts), max(p.z for p in pts)))
    c = (lo + hi) / 2
    span = max((hi - lo).length, 0.5)
    a = math.radians(azim)
    cd = bpy.data.cameras.new("icon")
    cd.type = "ORTHO"
    cd.ortho_scale = span * 1.05
    cam = bpy.data.objects.new("icon", cd)
    sc.collection.objects.link(cam)
    cam.location = c + Vector((math.cos(a), -math.sin(a), 0.12)).normalized() * 10.0
    V.look_at(cam, c)
    alpha = np.zeros((size, size, 2), dtype=np.float32)
    path = os.path.join(OUT, "icon_tmp.png")
    for p, w in sorted(poses, key=lambda e: e[1]):
        P.apply_pose(rig, p)
        bpy.context.view_layer.update()
        V.render_png(sc, cam, path, size, size)
        ch = 0 if w >= 1.0 else 1
        alpha[..., ch] = np.maximum(alpha[..., ch], np.flipud(V.load_rgba(path))[..., 3] * w)
    bpy.data.objects.remove(cam, do_unlink=True)
    ys, xs = np.nonzero(alpha.max(axis=2) > 0.02)
    y0, y1, x0, x1 = ys.min(), ys.max(), xs.min(), xs.max()
    s = max(y1 - y0, x1 - x0) + 1
    cy, cx = (y0 + y1) // 2, (x0 + x1) // 2
    out = np.zeros((s, s, 2), dtype=np.float32)
    sy0, sx0 = cy - s // 2, cx - s // 2
    for yy in range(s):
        src_y = sy0 + yy
        if 0 <= src_y < size:
            xs0, xs1 = max(0, sx0), min(size, sx0 + s)
            out[yy, xs0 - sx0:xs1 - sx0] = alpha[src_y, xs0:xs1]
    return out


def resize(a, n):
    """Réduction par moyenne de zones (a carré)."""
    s = a.shape[0]
    idx = (np.arange(n + 1) * s / n).astype(int)
    out = np.zeros((n, n) + a.shape[2:], dtype=np.float32)
    for j in range(n):
        for i in range(n):
            out[j, i] = a[idx[j]:max(idx[j + 1], idx[j] + 1), idx[i]:max(idx[i + 1], idx[i] + 1)].mean(axis=(0, 1))
    return out


def icon(sil, warm):
    """Logo 256 px : disque dégradé chaud, silhouette noire, anneau doré ; puis réduit à 64 px."""
    n = 256
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float32)
    r = np.sqrt((xx - n / 2 + 0.5) ** 2 + (yy - n / 2 + 0.5) ** 2) / (n / 2)
    inner = 0.84
    grad = np.clip(r / inner, 0, 1)
    if warm:
        bg = ramp(1.0 - grad, [(0.0, 0x3A0804), (0.45, DEEP), (0.75, RED), (0.92, ORANGE), (1.0, GOLD)])
    else:
        bg = ramp(1.0 - grad, [(0.0, 0x5A1A0A), (0.45, 0xB4441A), (0.8, 0xF29A48), (1.0, 0xFFE2A6)])
    img = np.zeros((n, n, 4), dtype=np.float32)
    img[..., :3] = bg
    img[..., 3] = (r <= inner).astype(np.float32)
    # silhouette : carré de 66 % du logo, centré dans le disque
    k = int(n * 0.66)
    s = resize(sil, k)
    off = (n - k) // 2
    mask = np.zeros((n, n), dtype=np.float32)
    ghost = np.zeros((n, n), dtype=np.float32)
    mask[off:off + k, off:off + k] = s[..., 0]
    ghost[off:off + k, off:off + k] = s[..., 1]
    mask *= (r <= inner - 0.02)
    ghost *= (r <= inner - 0.02)
    # jambes fantômes : traînées de feu claires (sous la silhouette noire)
    img[..., :3] = img[..., :3] * (1 - ghost[..., None]) + ramp(ghost, [(0.0, ORANGE), (1.0, WHITE)]) * ghost[..., None]
    if warm:   # halo de chaleur autour de la silhouette (Diable Jambe)
        halo = mask.copy()
        for _ in range(10):
            halo = (halo + np.roll(halo, 3, 0) + np.roll(halo, -3, 0) + np.roll(halo, 3, 1) + np.roll(halo, -3, 1)) / 5
        halo = np.clip(halo * 2.2, 0, 1) * (r <= inner)
        img[..., :3] = img[..., :3] * (1 - halo[..., None]) + ramp(halo, [(0.0, ORANGE), (1.0, WHITE)]) * halo[..., None]
    img[..., :3] *= (1.0 - mask[..., None])
    # anneau doré (dégradé vertical, liseré sombre dehors et dedans)
    ring = (r > inner) & (r <= 1.0)
    gold = ramp(1.0 - yy / n, [(0.0, 0x8A5A12), (0.5, 0xE2B040), (1.0, 0xFFF0A8)])
    img[ring, :3] = gold[ring]
    img[ring, 3] = 1.0
    edge = (np.abs(r - inner) < 0.018) | (np.abs(r - 1.0) < 0.022)
    img[edge & (r <= 1.0), :3] = rgb(0x3A2408)
    img[..., 3] *= np.clip((1.0 - r) * n / 2 + 0.5, 0, 1)   # bord extérieur lissé
    return resize(img, 64)


def icons():
    bpy.ops.wm.open_mainfile(filepath=BLEND)
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "FLAT"
    sh.color_type = "SINGLE"
    sh.single_color = (0.0, 0.0, 0.0)
    sh.show_shadows = False
    sc.render.film_transparent = True
    sc.view_settings.view_transform = "Standard"
    for ob in list(sc.objects):
        if ob.type == "MESH" and ob.name.startswith("dj_ground"):
            ob.hide_render = True
        if ob.type == "CAMERA":
            ob.hide_render = True
    rig = next(o for o in sc.objects if o.type == "ARMATURE")
    os.makedirs(OUT, exist_ok=True)
    sheet = []
    for name, poses, azim, warm in icon_poses():
        sil = silhouette(rig, poses, azim)
        ic = icon(sil, warm)
        save(ic, os.path.join(GUI, name + ".png"))
        sheet.append(ic)
    big = np.concatenate([np.kron(i, np.ones((4, 4, 1))) for i in sheet], axis=1)
    save(big, os.path.join(OUT, "icons_planche.png"))


leg_heat()
crescent()
pressure_ring()
icons()
