"""
Textures des nuages du Milky Dial (blocs minepiece:dial_cloud) : 16 x 16, blanc nacré légèrement bleuté, bords plus
transparents (le bloc est rendu en translucide : la transparence de la texture le décide en 26.3).
  dial_cloud.png        corps du nuage (opaque à ~90 %)
  dial_cloud_soft.png   bosses (plus douces)
  dial_cloud_fading.png nuage qui se dissipe (~45 %)
Lancer : blender -b --factory-startup --python tools/blender/dials/make_cloud_textures.py
"""
import bpy, os
import numpy as np

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
OUT = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures", "block")

def noise(rng, n, scale):
    base = rng.random((n // scale + 2, n // scale + 2))
    y = np.linspace(0, base.shape[0] - 2, n)
    x = np.linspace(0, base.shape[1] - 2, n)
    yi, xi = np.floor(y).astype(int), np.floor(x).astype(int)
    fy, fx = (y - yi)[:, None], (x - xi)[None, :]
    a = base[yi][:, xi]; b = base[yi][:, xi + 1]; c = base[yi + 1][:, xi]; d = base[yi + 1][:, xi + 1]
    fx = fx * fx * (3 - 2 * fx); fy = fy * fy * (3 - 2 * fy)
    return a * (1 - fx) * (1 - fy) + b * fx * (1 - fy) + c * (1 - fx) * fy + d * fx * fy

def make(name, alpha, seed, soft):
    n = 16
    rng = np.random.default_rng(seed)
    v = 0.6 * noise(rng, n, 4) + 0.4 * noise(rng, n, 2)
    shade = 0.86 + 0.14 * v
    r = np.clip(shade * 0.97, 0, 1); g = np.clip(shade * 0.985, 0, 1); b = np.clip(shade * 1.0 + 0.02, 0, 1)
    yy, xx = np.mgrid[0:n, 0:n] / (n - 1)
    edge = np.minimum(np.minimum(xx, 1 - xx), np.minimum(yy, 1 - yy))
    a = alpha * (0.82 + 0.18 * v) * (1.0 - soft * np.clip(0.25 - edge, 0, 0.25) / 0.25 * 0.35)
    px = np.stack([r, g, b, a], axis=-1)[::-1].reshape(-1)
    img = bpy.data.images.new(name, n, n, alpha=True)
    img.pixels = px.astype(np.float32)
    img.filepath_raw = os.path.join(OUT, name + ".png")
    img.file_format = 'PNG'
    img.save()
    print("ok", name)

os.makedirs(OUT, exist_ok=True)
make("dial_cloud", 0.9, 11, 1.0)
make("dial_cloud_soft", 0.8, 12, 1.0)
make("dial_cloud_fading", 0.45, 13, 1.0)
