"""Textures des effets du Sanzen Sekai, générées dans Blender (numpy, aucune image externe).

Lancement : blender -b --factory-startup --python sz_textures.py -- <dossier de sortie>
(make_sanzen_sekai.py l'appelle avec src/client/resources/assets/minepiece/textures/fx/sword/sanzen).

Toutes les textures sont en RGBA sur fond TRANSPARENT : en 26.3 le rendu « eyes » n'est plus additif, l'intensité passe
par l'alpha (jamais de fond noir). Le RVB reste clair : la couleur finale vient des sommets (palette normale
#FFFFFF #CFDCE8 #8FCEFF #467CA8 #172B48, ou Haki #080509 #75000C #FF1838) multipliée par la texture.

Dispositions (u = horizontale, v = verticale, comme FxDraw) :
  sword_trail_white / sword_trail_silver  256 x 256, 4 images empilées : u = âge le long de la traînée (1 = la lame),
                                          v = de la garde (haut de l'image) à la pointe (bas de l'image)
  rotating_slash                          256 x 256, 4 images : u = retard derrière la lame (0 = la lame), v = rayon
  windmill_pressure                       256 x 256 : u = angle du disque, v = rayon (centre -> bord)
  triple_slash                            256 x 256, 4 images : u = le long de l'arc, v = du bord vif vers l'intérieur
  air_compression                         256 x 256 : u = angle de l'onde, v = épaisseur (bord avant -> arrière)
  speed_lines                             256 x 256, 4 images : traits le long de u
  impact_flash                            256 x 256 : éclat centré (panneau face caméra)
  metallic_sparks                         128 x 32  : étincelle allongée le long de u
  ground_dust                             256 x 256, 2 x 2 cases : quatre bouffées de poussière
  haki_lightning_glow                     128 x 128 : halo crépitant (Haki des Rois)
"""
import math
import os
import sys

import bpy
import numpy as np

RNG = np.random.default_rng(3000)


def hexrgb(h):
    h = h.lstrip("#")
    return np.array([int(h[i:i + 2], 16) / 255.0 for i in (0, 2, 4)])


WHITE, SILVER, SKY, STEEL, NIGHT = (hexrgb(c) for c in ("#FFFFFF", "#CFDCE8", "#8FCEFF", "#467CA8", "#172B48"))
HAKI_RED = hexrgb("#FF1838")


def smooth(x):
    x = np.clip(x, 0.0, 1.0)
    return x * x * (3 - 2 * x)


def noise(h, w, cells_y, cells_x, wrap_x=True, seed=None):
    """Bruit de valeur lissé (bicubique simple), périodique en x si wrap_x."""
    rng = np.random.default_rng(seed) if seed is not None else RNG
    g = rng.random((cells_y + 3, cells_x + 3))
    if wrap_x:
        g[:, cells_x:] = g[:, :3]
    ys = np.linspace(0, cells_y, h, endpoint=False) + 1
    xs = np.linspace(0, cells_x, w, endpoint=False) + 1
    y0 = np.floor(ys).astype(int)
    x0 = np.floor(xs).astype(int)
    fy = smooth(ys - y0)[:, None]
    fx = smooth(xs - x0)[None, :]
    a = g[y0][:, x0]
    b = g[y0][:, x0 + 1]
    c = g[y0 + 1][:, x0]
    d = g[y0 + 1][:, x0 + 1]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def fbm(h, w, base_y, base_x, octaves=4, seed=0):
    out = np.zeros((h, w))
    amp, tot = 1.0, 0.0
    for o in range(octaves):
        out += amp * noise(h, w, base_y * 2 ** o, base_x * 2 ** o, seed=seed + o)
        tot += amp
        amp *= 0.5
    return out / tot


def fibers(h, w, count, seed, length=(0.3, 1.0), thick=(0.6, 2.2)):
    """Fibres horizontales (flou de mouvement) : traits fins de longueur aléatoire le long de u."""
    rng = np.random.default_rng(seed)
    out = np.zeros((h, w))
    xs = np.arange(w)
    for _ in range(count):
        y = rng.uniform(0, h)
        t = rng.uniform(*thick)
        l = rng.uniform(*length) * w
        x1 = rng.uniform(l * 0.6, w)
        x0 = x1 - l
        amp = rng.uniform(0.35, 1.0)
        ys = np.arange(h)[:, None]
        prof = np.exp(-((ys - y) / t) ** 2)
        along = smooth((xs - x0) / max(1.0, l * 0.7)) * (xs <= x1) * (1 - smooth((xs - x1 + 6) / 6.0))
        out = np.maximum(out, amp * prof * along[None, :])
    return out


def save(name, rgb, alpha, folder):
    """rgb (h, w, 3) ou couleur (3,), alpha (h, w) ; ligne 0 = HAUT de l'image (v = 0 dans le jeu)."""
    h, w = alpha.shape
    if np.ndim(rgb) == 1 or np.shape(rgb)[:2] != (h, w):
        rgb = np.broadcast_to(rgb, (h, w, 3))
    img = np.dstack([np.clip(rgb, 0, 1), np.clip(alpha, 0, 1)])[::-1]   # Blender : lignes de bas en haut
    im = bpy.data.images.new(name, w, h, alpha=True)
    im.alpha_mode = "STRAIGHT"
    im.pixels.foreach_set(img.astype(np.float32).ravel())
    path = os.path.join(folder, name + ".png")
    im.filepath_raw = path
    im.file_format = "PNG"
    im.save()
    bpy.data.images.remove(im)
    return path


def stacked(frames):
    return np.vstack(frames)


# ---------------------------------------------------------------------------------------------------- textures

def sword_trail(folder, name, tint, seed):
    fr_rgb, fr_a = [], []
    for k in range(4):
        h, w = 64, 256
        u = np.linspace(0, 1, w)[None, :]
        v = np.linspace(0, 1, h)[:, None]           # 0 = garde, 1 = pointe
        age = u ** 1.6                              # u = 1 : la lame (vif), u = 0 : bout de la traînée
        radial = smooth((v - 0.05) / 0.55) * (0.55 + 0.45 * v)   # plus dense vers la pointe
        edge = np.exp(-((v - 0.94) / 0.05) ** 2)                # liseré vif à la pointe
        fib = fibers(h, w, 70, seed + k, length=(0.25, 0.95), thick=(0.5, 1.6))
        nz = fbm(h, w, 2, 8, 3, seed + 10 * k)
        a = age * (0.45 * radial * (0.6 + 0.8 * nz) + 0.55 * fib * radial + 0.9 * edge * (0.4 + 0.6 * u))
        a *= smooth(u / 0.08)
        a *= 1 - smooth((v - 0.985) / 0.015)
        rgb = np.broadcast_to(tint, (h, w, 3)) * (0.85 + 0.15 * np.dstack([edge] * 3))
        fr_rgb.append(np.minimum(1, rgb + 0.15 * np.dstack([edge * u] * 3)))
        fr_a.append(np.clip(a * 1.25, 0, 1))
    return save(name, stacked(fr_rgb), stacked(fr_a), folder)


def rotating_slash(folder):
    fr_rgb, fr_a = [], []
    for k in range(4):
        h, w = 64, 256
        u = np.linspace(0, 1, w)[None, :]           # retard derrière la lame
        v = np.linspace(0, 1, h)[:, None]           # rayon (0 = centre, 1 = bout de la lame)
        lag = np.exp(-4.2 * u) * (1 - smooth((u - 0.85) / 0.15))
        ring = smooth((v - 0.25) / 0.5) * (0.35 + 0.65 * v ** 2)
        lip = np.exp(-((v - 0.95) / 0.04) ** 2)
        fib = fibers(h, w, 60, 40 + k, length=(0.3, 1.0), thick=(0.5, 1.4))
        a = lag * (0.4 * ring + 0.5 * fib * ring + 0.8 * lip) + 0.6 * np.exp(-((u - 0.0) / 0.03) ** 2) * ring
        fr_rgb.append(np.broadcast_to(SILVER * 0.6 + WHITE * 0.4, (h, w, 3)))
        fr_a.append(np.clip(a, 0, 1))
    return save("rotating_slash", stacked(fr_rgb), stacked(fr_a), folder)


def windmill_pressure(folder):
    h, w = 256, 256
    u = np.linspace(0, 1, w, endpoint=False)[None, :]
    v = np.linspace(0, 1, h)[:, None]
    # tourbillon : bandes en spirale (u + v décalé), bruit périodique
    sw = np.sin(2 * math.pi * (6 * u + 2.5 * v)) * 0.5 + 0.5
    nz = noise(h, w, 6, 12, seed=77)
    band = smooth((v - 0.12) / 0.3) * (1 - smooth((v - 0.92) / 0.08))
    a = band * (0.18 + 0.32 * sw ** 3 + 0.25 * nz) * (0.6 + 0.4 * v)
    rgb = np.dstack([SKY[i] * (1 - v) + WHITE[i] * v for i in range(3)]) * np.ones((h, w, 1))
    return save("windmill_pressure", rgb, a, folder)


def triple_slash(folder):
    fr_rgb, fr_a = [], []
    for k in range(4):
        h, w = 64, 256
        u = np.linspace(0, 1, w)[None, :]
        v = np.linspace(0, 1, h)[:, None]           # 0 = bord vif (extérieur), 1 = intérieur
        edge = np.exp(-(v / 0.07) ** 2)
        body = (1 - smooth(v / 0.95)) ** 1.6
        brk = fbm(h, w, 3, 14, 3, 300 + k)
        fib = fibers(h, w, 50, 310 + k, length=(0.15, 0.6), thick=(0.4, 1.2))
        taper = np.sin(math.pi * np.clip(u, 0, 1)) ** 0.35
        a = taper * (1.0 * edge + 0.55 * body * (0.55 + 0.9 * brk) + 0.4 * fib * body)
        rgb = np.dstack([WHITE[i] * edge + (SILVER[i] * 0.5 + SKY[i] * 0.5) * (1 - edge) for i in range(3)])
        fr_rgb.append(rgb)
        fr_a.append(np.clip(a, 0, 1))
    return save("triple_slash", stacked(fr_rgb), stacked(fr_a), folder)


def air_compression(folder):
    h, w = 128, 256
    u = np.linspace(0, 1, w, endpoint=False)[None, :]
    v = np.linspace(0, 1, h)[:, None]               # 0 = front de l'onde, 1 = arrière
    front = np.exp(-((v - 0.08) / 0.06) ** 2)
    wake = (1 - smooth((v - 0.05) / 0.9)) * smooth(v / 0.05)
    nz = noise(h, w, 4, 16, seed=91)
    wisps = fibers(h, w, 40, 92, length=(0.08, 0.3), thick=(1.0, 3.0))
    a = 0.95 * front * (0.7 + 0.3 * nz) + 0.45 * wake * (0.4 + 0.8 * nz) + 0.35 * wisps * wake
    rgb = np.dstack([WHITE[i] * front + SKY[i] * (1 - front) for i in range(3)])
    return save("air_compression", rgb, np.clip(a, 0, 1), folder)


def speed_lines(folder):
    fr_rgb, fr_a = [], []
    for k in range(4):
        h, w = 64, 256
        fib = fibers(h, w, 22, 500 + k, length=(0.35, 1.0), thick=(0.4, 1.3))
        u = np.linspace(0, 1, w)[None, :]
        a = fib * (0.3 + 0.7 * u)                   # u = 1 : tête du trait
        fr_rgb.append(np.broadcast_to(WHITE, (h, w, 3)))
        fr_a.append(np.clip(a, 0, 1))
    return save("speed_lines", stacked(fr_rgb), stacked(fr_a), folder)


def impact_flash(folder):
    n = 256
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(x, y)
    th = np.arctan2(y, x)
    core = np.exp(-(r / 0.13) ** 2)
    halo = np.exp(-(r / 0.42) ** 2) * 0.55
    rays = np.zeros_like(r)
    rng = np.random.default_rng(700)
    for k in range(14):
        a0 = rng.uniform(-math.pi, math.pi)
        width = rng.uniform(0.015, 0.05)
        length = rng.uniform(0.5, 1.0)
        d = np.angle(np.exp(1j * (th - a0)))
        rays = np.maximum(rays, np.exp(-(d / width) ** 2) * (1 - smooth(r / length)) * rng.uniform(0.5, 1.0))
    ring = np.exp(-((r - 0.62) / 0.03) ** 2) * 0.35
    a = np.clip(core + halo + rays * 0.9 + ring, 0, 1) * (1 - smooth((r - 0.92) / 0.08))
    mix = np.clip(core * 2, 0, 1)[..., None]
    rgb = WHITE * mix + (SKY * 0.5 + SILVER * 0.5) * (1 - mix)
    return save("impact_flash", rgb, a, folder)


def metallic_sparks(folder):
    h, w = 32, 128
    u = np.linspace(0, 1, w)[None, :]
    v = np.linspace(-1, 1, h)[:, None]
    head = smooth((u - 0.0) / 0.9)                 # u = 1 : tête de l'étincelle
    thin = np.exp(-(v / (0.12 + 0.25 * u)) ** 2)
    hot = np.exp(-(v / 0.12) ** 2) * np.exp(-((u - 0.93) / 0.06) ** 2)
    a = np.clip(head * thin * (1 - smooth((u - 0.97) / 0.03)) + hot, 0, 1)
    mix = np.clip(hot * 2 + 0.2 * head, 0, 1)[..., None]
    rgb = WHITE * mix + SKY * (1 - mix)
    return save("metallic_sparks", rgb, a, folder)


def ground_dust(folder):
    n = 128
    cells = []
    for k in range(4):
        y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
        r = np.hypot(x * (1 + 0.2 * k % 2), y)
        nz = fbm(n, n, 3, 3, 4, 800 + 7 * k)
        blob = 1 - smooth((r - 0.25 - 0.35 * nz) / 0.45)
        a = blob * (0.35 + 0.65 * nz) * 0.85
        shade = (0.75 + 0.25 * (1 - (y + 1) / 2))[..., None]
        dust = np.array([0.93, 0.89, 0.83])
        rgb = dust * shade * np.ones((n, n, 1))
        cells.append((rgb, a))
    top_rgb = np.hstack([cells[0][0], cells[1][0]])
    bot_rgb = np.hstack([cells[2][0], cells[3][0]])
    top_a = np.hstack([cells[0][1], cells[1][1]])
    bot_a = np.hstack([cells[2][1], cells[3][1]])
    return save("ground_dust", np.vstack([top_rgb, bot_rgb]), np.vstack([top_a, bot_a]), folder)


def haki_lightning_glow(folder):
    n = 128
    y, x = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    r = np.hypot(x, y)
    th = np.arctan2(y, x)
    nz = noise(n, n, 8, 8, seed=900)
    crackle = np.zeros_like(r)
    rng = np.random.default_rng(901)
    for k in range(9):
        a0 = rng.uniform(-math.pi, math.pi)
        wig = 0.12 * np.sin(r * rng.uniform(9, 16) + rng.uniform(0, 6))
        d = np.angle(np.exp(1j * (th - a0 - wig)))
        crackle = np.maximum(crackle, np.exp(-(d / 0.035) ** 2) * (1 - smooth(r / rng.uniform(0.6, 0.95))))
    glow = np.exp(-(r / 0.35) ** 2)
    a = np.clip(0.8 * glow + 0.8 * crackle * (0.6 + 0.4 * nz), 0, 1) * (1 - smooth((r - 0.9) / 0.1))
    mix = np.clip(np.exp(-(r / 0.12) ** 2) * 1.5 + crackle * 0.4, 0, 1)[..., None]
    rgb = WHITE * mix + HAKI_RED * (1 - mix)
    return save("haki_lightning_glow", rgb, a, folder)


def build_all(folder):
    os.makedirs(folder, exist_ok=True)
    return [
        sword_trail(folder, "sword_trail_white", WHITE, 100),
        sword_trail(folder, "sword_trail_silver", SILVER, 200),
        rotating_slash(folder),
        windmill_pressure(folder),
        triple_slash(folder),
        air_compression(folder),
        speed_lines(folder),
        impact_flash(folder),
        metallic_sparks(folder),
        ground_dust(folder),
        haki_lightning_glow(folder),
    ]


if __name__ == "__main__":
    out = sys.argv[sys.argv.index("--") + 1] if "--" in sys.argv else os.path.join(os.path.dirname(__file__), "textures")
    for p in build_all(out):
        print("texture", p)
