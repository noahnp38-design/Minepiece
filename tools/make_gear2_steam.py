"""
Textures de la vapeur du Gear Second (Gomu Gomu no Mi), dessinées par programme :
  - gear2_steam_0..7 (32 x 32, dessinées en 64 x 64) : bouffée de vapeur blanche laiteuse ; les images se jouent pendant la vie de la particule
    (bouffée dense et ronde -> volutes qui s'étirent -> filaments qui se dissipent) ;
  - gear2_wisp_0..3 (16 x 16, dessinées en 32 x 32) : petites volutes en virgule (avant-bras, vue à la 1re personne, chaleur).
Ombrage doux (lumière venant d'en haut à gauche), nuances gris clair, bords diffus.

    python3 tools/make_gear2_steam.py        (depuis la racine du projet)
"""
import json
import os

import numpy as np
from PIL import Image

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEX = os.path.join(ROOT, "src/client/resources/assets/minepiece/textures/particle")
PART = os.path.join(ROOT, "src/client/resources/assets/minepiece/particles")


def value_noise(n, cells, seed):
    rng = np.random.default_rng(seed)
    g = rng.random((cells + 1, cells + 1))
    xs = np.linspace(0, cells, n, endpoint=False)
    x0 = np.floor(xs).astype(int)
    f = xs - x0
    f = f * f * (3 - 2 * f)
    a = g[x0][:, x0]
    b = g[x0][:, x0 + 1]
    c = g[x0 + 1][:, x0]
    d = g[x0 + 1][:, x0 + 1]
    fx = f[None, :]
    fy = f[:, None]
    return (a * (1 - fx) + b * fx) * (1 - fy) + (c * (1 - fx) + d * fx) * fy


def fbm(n, seed, octaves=4):
    out = np.zeros((n, n))
    amp, total = 1.0, 0.0
    for o in range(octaves):
        out += amp * value_noise(n, 3 * 2 ** o, seed + o * 17)
        total += amp
        amp *= 0.5
    return out / total


def shade_and_save(density, path, grey=0.84, size=None):
    """density 0..1 -> image RGBA : blanc laiteux, ombré gris clair du côté opposé à la lumière, bords diffus."""
    gy, gx = np.gradient(density)
    light = np.clip(0.5 + 2.6 * (gx * 0.7 + gy * 0.7), 0, 1)        # face à la lumière (haut gauche) : plus clair
    lum = grey + (1.0 - grey) * light
    lum = lum * (0.96 + 0.04 * density)
    alpha = np.clip(density, 0, 1) ** 1.15
    rgb = np.clip(lum * 255, 0, 255)
    img = np.dstack([rgb, rgb * 0.995, rgb * 0.99, alpha * 255]).astype(np.uint8)
    im = Image.fromarray(img, "RGBA")
    if size:
        im = im.resize((size, size), Image.LANCZOS)   # plus petite : pas de « neige » quand la particule est petite à l'écran
    im.save(path)


def steam_frame(f, frames=8, n=64):
    t = f / (frames - 1)
    rng = np.random.default_rng(1234 + f)
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    d = np.zeros((n, n))
    # bouffée en lobes (chou-fleur) : quelques grosses boules qui s'écartent au fil des images
    blobs = 6 + int(t * 4)
    for i in range(blobs):
        ang = rng.random() * 2 * np.pi
        r = (0.18 + 0.28 * t) * rng.random() ** 0.6
        cx, cy = r * np.cos(ang), r * np.sin(ang) * 0.85
        s = (0.24 + 0.14 * rng.random()) * (1 + 0.25 * t)
        d = np.maximum(d, np.exp(-((xx - cx) ** 2 + (yy - cy) ** 2) / (2 * s * s)) * (0.75 + 0.25 * rng.random()))
    noise = fbm(n, 77 + f * 5)
    # contour net mais doux, puis le bruit creuse la bouffée en volutes et filaments
    d = d * (0.8 + 0.4 * noise)
    lo, hi = 0.30 + 0.12 * t, 0.62 + 0.05 * t
    d = np.clip((d - lo) / (hi - lo), 0, 1)
    d = d * d * (3 - 2 * d)
    d = d * (1 - (0.15 + 0.6 * t) * (1 - noise) ** 1.5)
    window = np.clip(1 - (xx ** 2 + yy ** 2) ** 2, 0, 1)
    return np.clip(d * window * (1.0 - 0.35 * t), 0, 1)


def wisp_frame(f, frames=4, n=32):
    t = f / (frames - 1)
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1) * 2 - 1
    d = np.zeros((n, n))
    # virgule de vapeur : un filet qui s'enroule (spirale), plus large en bas, effilé en haut
    for k in range(60):
        u = k / 59
        ang = 1.2 + u * (2.6 + 0.8 * t)
        rad = 0.55 * (1 - 0.6 * u)
        cx = rad * np.cos(ang) * 0.9
        cy = 0.55 - u * 1.1 + rad * np.sin(ang) * 0.35
        w = 0.16 * (1 - 0.7 * u) * (1 + 0.5 * t)
        d = np.maximum(d, np.exp(-((xx - cx) ** 2 + (yy - cy) ** 2) / (2 * w * w)) * (1 - 0.4 * u))
    noise = fbm(n, 300 + f * 3, octaves=3)
    d = np.clip(d * (0.75 + 0.45 * noise) * (1 - 0.35 * t), 0, 1)
    return d


def main():
    os.makedirs(TEX, exist_ok=True)
    steam = []
    for f in range(8):
        name = "gear2_steam_%d" % f
        shade_and_save(steam_frame(f), os.path.join(TEX, name + ".png"), size=32)
        steam.append("minepiece:" + name)
    wisp = []
    for f in range(4):
        name = "gear2_wisp_%d" % f
        shade_and_save(wisp_frame(f), os.path.join(TEX, name + ".png"), grey=0.9, size=16)
        wisp.append("minepiece:" + name)
    for key, textures in (("gear2_steam", steam), ("gear2_burst", steam), ("gear2_wisp", wisp)):
        with open(os.path.join(PART, key + ".json"), "w") as fp:
            json.dump({"textures": textures}, fp, indent=1)
            fp.write("\n")
    print("vapeur du Gear Second : 8 + 4 images ->", TEX)


if __name__ == "__main__":
    main()
