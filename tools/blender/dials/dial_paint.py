"""Dials : peinture des textures (pixel art 128 x 128) et du masque lumineux.

On peint en PARAMÈTRES : chaque texel d'une surface correspond à un (T, PHI) du coquillage (T : avancée le long de la
croissance, PHI : tour de la section, voir dial_geo.Surface) ; les fonctions de peinture reçoivent des tableaux numpy
T, PHI et renvoient la couleur (H x W x 3, 0..1) et la lumière (H x W, 0..1 : là où l'énergie stockée brille).
La couleur finale est ramenée à une palette limitée (teintes de la référence, 5 nuances chacune) : rendu pixel art net,
sans dégradé « plastique ».
"""
import math

import numpy as np

TAU = 2.0 * math.pi
SIZE = 128


def rgb(h):
    return np.array([(h >> 16 & 255) / 255.0, (h >> 8 & 255) / 255.0, (h & 255) / 255.0])


def mix(a, b, f):
    f = np.clip(f, 0.0, 1.0)[..., None]
    return a * (1.0 - f) + b * f


def ramp(cols, x):
    """Couleur le long d'une rampe de couleurs (liste d'entiers 0xRRGGBB), x dans 0..1 (tableau)."""
    C = np.array([rgb(c) for c in cols])
    x = np.clip(x, 0.0, 1.0) * (len(cols) - 1)
    i = np.clip(np.floor(x).astype(int), 0, len(cols) - 2)
    f = (x - i)[..., None]
    return C[i] * (1.0 - f) + C[i + 1] * f


def hash2(a, b, seed=0):
    h = np.sin(a * 127.1 + b * 311.7 + seed * 74.7) * 43758.5453
    return h - np.floor(h)


def vnoise(T, PHI, ft, fp, seed=0):
    """Bruit lisse, périodique en PHI (fp entier) ; ft = fréquence le long de T."""
    x = T * ft
    y = PHI / TAU * fp
    xi, yi = np.floor(x), np.floor(y)
    xf, yf = x - xi, y - yi
    u, v = xf * xf * (3 - 2 * xf), yf * yf * (3 - 2 * yf)
    def h(i, j):
        return hash2(i, np.mod(j, fp), seed)
    a, b, c, d = h(xi, yi), h(xi + 1, yi), h(xi, yi + 1), h(xi + 1, yi + 1)
    return a * (1 - u) * (1 - v) + b * u * (1 - v) + c * (1 - u) * v + d * u * v


def lines(x, period, width, jitter=None):
    """Lignes fines (1 sur les lignes, 0 ailleurs) : x / period entier à width près."""
    y = x / period
    if jitter is not None:
        y = y + jitter
    d = np.abs(y - np.round(y)) * period
    return (d < width).astype(float)


def dashes(T, PHI, period_t, n_phi, width, seed, density=0.65):
    """Traits d'encre interrompus (hachures façon anime) le long des lignes de croissance."""
    on = lines(T, period_t, width)
    seg = np.floor(PHI / TAU * n_phi * 3.0)
    keep = hash2(np.floor(T / period_t + 0.5), seg, seed) < density
    return on * keep


def shades(c):
    base = rgb(c)
    return [np.clip(base * k, 0, 1) for k in (0.52, 0.68, 0.84, 1.0)] + [np.clip(base + (1 - base) * 0.35, 0, 1)]


def quantize(img, palette_hex):
    """Ramène chaque texel à la couleur la plus proche d'une palette (nuances des couleurs données)."""
    pal = np.array([s for c in palette_hex for s in shades(c)])
    flat = img.reshape(-1, 3)
    w = np.array([0.30, 0.59, 0.11]) * 3.0
    d = (((flat[:, None, :] - pal[None, :, :]) ** 2) * w).sum(axis=2)
    idx = d.argmin(axis=1)
    return pal[idx].reshape(img.shape)


class Canvas:
    """Texture en cours : couleur, lumière, et masque des texels peints."""

    def __init__(self, size=SIZE):
        self.size = size
        self.col = np.zeros((size, size, 3))
        self.glow = np.zeros((size, size))
        self.used = np.zeros((size, size), dtype=bool)

    def paint_surface(self, surf, fn, info):
        """Peint le rectangle d'UV de la surface avec fn(paint, T, PHI, info) -> (couleur, lumière)."""
        u0, v0, u1, v1 = surf.uv_rect
        x0, x1 = int(round(u0 * self.size)), int(round(u1 * self.size))
        y0, y1 = int(round(v0 * self.size)), int(round(v1 * self.size))
        if y1 <= y0:
            y1 = y0 + 1
        if x1 <= x0:
            x1 = x0 + 1
        ys = (np.arange(y0, y1) + 0.5) / self.size
        xs = (np.arange(x0, x1) + 0.5) / self.size
        # t de chaque rangée : interpolation des t des anneaux (v linéaire en t)
        tmin, tmax = surf.ts[0], surf.ts[-1]
        span = (tmax - tmin) or 1.0
        vv = (ys - v0) / max(1e-9, (v1 - v0))
        T1 = tmin + vv * span
        PHI1 = (xs - u0) / max(1e-9, (u1 - u0)) * TAU
        T, PHI = np.meshgrid(T1, PHI1, indexing="ij")
        c, g = fn(surf.paint, T, PHI, info)
        self.col[y0:y1, x0:x1] = c
        self.glow[y0:y1, x0:x1] = np.clip(g, 0, 1)
        self.used[y0:y1, x0:x1] = True

    def finish(self, palette_hex, glow_hex):
        col = quantize(np.clip(self.col, 0, 1), palette_hex)
        # texels jamais utilisés : couleur moyenne (pas de bord noir si le filtrage déborde)
        if self.used.any():
            col[~self.used] = col[self.used].mean(axis=0)
        a = np.ones((self.size, self.size))
        tex = np.dstack([col, a])
        g = np.round(np.clip(self.glow, 0, 1) * 4.0) / 4.0      # paliers nets
        gc = rgb(glow_hex)
        glow = np.dstack([np.broadcast_to(gc, (self.size, self.size, 3)) * (0.75 + 0.25 * g[..., None]), g])
        return tex, glow
