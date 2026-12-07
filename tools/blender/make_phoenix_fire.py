"""Tori Tori no Mi (Phénix) V2 : feu bleu SIMULÉ dans Blender (Mantaflow), rendu en Cycles en planches d'animation.

Lancer :  blender -b --factory-startup --python tools/blender/make_phoenix_fire.py [-- flamme planche explosion]
Produit (assets/minepiece/textures/fx/phoenix/v2/) :
  (out/) flame_cyan.png flamme bleu cyan qui brûle en boucle : 32 images de 128 x 256 (8 colonnes x 4 lignes, 1024 x 1024)
  (out/) flame_gold.png même flamme, jaune orangé (huppe, taches dorées des ailes, cœur du Blue Bird)
  (out/) flame_phoenix.png même flamme, cyan au corps et cœur jaune (flammes « mêlées » de Marco)
  flames.png           les trois flammes côte à côte (cyan, doré, mêlé : 24 colonnes x 4 lignes, 3072 x 1024) : une
                       seule texture pour trier toutes les flammes ensemble, du loin au près
  explosion.png        explosion de feu bleu à cœur doré : 32 images de 256 x 256 (2048 x 1024), cadrage auto
et des aperçus dans tools/blender/out/phoenix_fire/ (planches sur fond sombre).

Le feu du phénix ne fume pas : on ne rend que l'ÉMISSION de la flamme, en niveaux de gris (une seule passe par image),
puis on la colore en Python par une rampe (chaleur intégrée -> couleur). Les trois couleurs viennent donc de la même
simulation, image pour image. Alpha non prémultiplié : la flamme garde ses couleurs vives sur n'importe quel fond.
Boucle de la flamme : 48 images simulées, les 16 dernières fondues dans les 16 premières (raccord invisible).
"""
import os
import sys
import time

import bpy
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out", "phoenix_fire")
FX_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures", "fx", "phoenix", "v2")
os.makedirs(OUT, exist_ok=True)
os.makedirs(FX_DIR, exist_ok=True)
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["flamme", "planche", "explosion"]

# rampes (chaleur 0..1 -> couleur) : le phénix est bleu cyan, traversé de flammes jaune orangé
CYAN = [(0.0, (0.0, 0.08, 0.42)), (0.22, (0.0, 0.36, 0.92)), (0.45, (0.05, 0.72, 1.0)), (0.7, (0.45, 0.94, 1.0)),
        (0.88, (0.82, 1.0, 1.0)), (1.0, (1.0, 1.0, 1.0))]
GOLD = [(0.0, (0.45, 0.08, 0.0)), (0.25, (0.92, 0.36, 0.02)), (0.5, (1.0, 0.66, 0.12)), (0.75, (1.0, 0.86, 0.38)),
        (1.0, (1.0, 0.99, 0.85))]
MIXED = [(0.0, (0.0, 0.1, 0.48)), (0.25, (0.0, 0.45, 0.98)), (0.5, (0.18, 0.85, 1.0)), (0.68, (0.7, 0.98, 1.0)),
         (0.8, (1.0, 0.9, 0.42)), (0.92, (1.0, 0.76, 0.22)), (1.0, (1.0, 0.97, 0.8))]


# =========================================================================== outils

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.engine = "CYCLES"
    sc.cycles.samples = 48
    sc.cycles.use_denoising = False
    sc.cycles.volume_bounces = 0
    sc.render.image_settings.file_format = "PNG"
    sc.render.image_settings.color_mode = "RGBA"
    sc.render.image_settings.color_depth = "16"
    sc.view_settings.view_transform = "Standard"
    world = bpy.data.worlds.new("noir")
    world.use_nodes = True
    world.node_tree.nodes["Background"].inputs["Color"].default_value = (0, 0, 0, 1)
    sc.world = world
    try:
        prefs = bpy.context.preferences.addons["cycles"].preferences
        for dev in ("OPTIX", "CUDA"):
            try:
                prefs.compute_device_type = dev
                prefs.get_devices()
                if any(d.type == dev for d in prefs.devices):
                    for d in prefs.devices:
                        d.use = True
                    sc.cycles.device = "GPU"
                    print("[phenix] rendu GPU :", dev)
                    break
            except Exception:
                pass
    except Exception as e:
        print("[phenix] rendu CPU :", e)
    return sc


def heat_material(emission):
    """Volume qui n'émet que la flamme, en blanc (la couleur est posée après coup) ; aucune absorption."""
    m = bpy.data.materials.new("feu_phenix")
    m.use_nodes = True
    nt = m.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    em = nt.nodes.new("ShaderNodeEmission")
    att = nt.nodes.new("ShaderNodeAttribute")
    att.attribute_name = "flame"
    pw = nt.nodes.new("ShaderNodeMath")
    pw.operation = "POWER"
    pw.inputs[1].default_value = 1.4         # cœur plus net, bords plus doux
    mul = nt.nodes.new("ShaderNodeMath")
    mul.operation = "MULTIPLY"
    mul.inputs[1].default_value = emission
    em.inputs["Color"].default_value = (1, 1, 1, 1)
    nt.links.new(att.outputs["Fac"], pw.inputs[0])
    nt.links.new(pw.outputs[0], mul.inputs[0])
    nt.links.new(mul.outputs[0], em.inputs["Strength"])
    nt.links.new(em.outputs["Emission"], out.inputs["Volume"])
    return m


def ortho_camera(sc, loc, scale):
    cd = bpy.data.cameras.new("cam")
    cd.type = "ORTHO"
    cd.ortho_scale = scale
    cam = bpy.data.objects.new("cam", cd)
    sc.collection.objects.link(cam)
    cam.location = loc
    cam.rotation_euler = (1.5708, 0, 0)
    sc.camera = cam
    return cam


def bake(dom):
    bpy.context.view_layer.objects.active = dom
    with bpy.context.temp_override(object=dom, active_object=dom):
        bpy.ops.fluid.bake_all()


def read_png(path):
    img = bpy.data.images.load(path, check_existing=False)
    w, h = img.size
    a = np.array(img.pixels[:], dtype=np.float32).reshape(h, w, 4)
    bpy.data.images.remove(img)
    return a   # lignes de bas en haut (convention Blender)


def write_png(a, path):
    h, w = a.shape[:2]
    img = bpy.data.images.new("out", w, h, alpha=True)
    img.pixels.foreach_set(np.clip(a, 0, 1).astype(np.float32).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def render_heat(sc, f, tag):
    """Une image : luminosité de la flamme (0..1) sur fond noir."""
    sc.frame_set(f)
    sc.render.film_transparent = False
    sc.render.filepath = os.path.join(OUT, f"_h_{tag}.png")
    bpy.ops.render.render(write_still=True)
    a = read_png(sc.render.filepath)
    return blur(a[..., :3].max(axis=2))


def blur(h):
    """Flou 3 x 3 léger : efface le grain du rendu (peu d'échantillons) sans adoucir la forme des flammes."""
    p = np.pad(h, 1, mode="edge")
    k = (p[:-2, :-2] + p[:-2, 2:] + p[2:, :-2] + p[2:, 2:]) * 0.0625 + (p[:-2, 1:-1] + p[2:, 1:-1] + p[1:-1, :-2] + p[1:-1, 2:]) * 0.125
    return k + p[1:-1, 1:-1] * 0.25


def ramp(x, stops):
    x = np.clip(x, 0, 1)
    out = np.zeros(x.shape + (3,), np.float32)
    for k in range(3):
        out[..., k] = np.interp(x, [s[0] for s in stops], [s[1][k] for s in stops])
    return out


def colorize(heat, stops, gain=1.0, cut=0.03):
    """Chaleur -> RGBA non prémultiplié : couleur selon la rampe, opacité qui monte vite dans les bords."""
    h = np.clip(heat * gain, 0, 1)
    out = np.zeros(h.shape + (4,), np.float32)
    out[..., :3] = ramp(h ** 0.8, stops)
    a = np.clip((h - cut) / (0.42 - cut), 0, 1)
    out[..., 3] = a * a * (3 - 2 * a)
    return out


def fit_camera(sc, cam, f, full_scale, center_z, res):
    """Cadrage automatique : petit rendu de mesure, boîte englobante de la flamme, caméra carrée resserrée dessus."""
    sc.frame_set(f)
    cam.data.ortho_scale = full_scale
    cam.location.x, cam.location.z = 0.0, center_z
    sc.render.resolution_x = sc.render.resolution_y = 64
    sc.render.film_transparent = False
    sc.render.filepath = os.path.join(OUT, "_m_fit.png")
    bpy.ops.render.render(write_still=True)
    a = read_png(sc.render.filepath)
    m = a[..., :3].max(axis=2)
    ys, xs = np.nonzero(m > 0.04)
    sc.render.resolution_x = sc.render.resolution_y = res
    if len(xs) == 0:
        return
    px = full_scale / 64.0
    x0, x1 = (xs.min() - 32) * px, (xs.max() + 1 - 32) * px
    z0, z1 = (ys.min() - 32) * px + center_z, (ys.max() + 1 - 32) * px + center_z
    size = max(x1 - x0, z1 - z0) * 1.12 + px * 2
    cam.data.ortho_scale = min(full_scale, max(0.3, size))
    cam.location.x = (x0 + x1) / 2
    cam.location.z = (z0 + z1) / 2


def atlas(frames, cols, out_path):
    rows = (len(frames) + cols - 1) // cols
    h, w = frames[0].shape[:2]
    a = np.zeros((rows * h, cols * w, 4), np.float32)
    for i, fr in enumerate(frames):
        r, c = divmod(i, cols)
        y0 = (rows - 1 - r) * h     # ligne 0 de l'atlas en HAUT (convention du jeu) ; tableaux Blender de bas en haut
        a[y0:y0 + h, c * w:(c + 1) * w] = fr
    write_png(a, out_path)
    bg = np.ones_like(a)
    bg[..., :3] = (0.08, 0.1, 0.16)
    al = a[..., 3:4]
    prev = bg.copy()
    prev[..., :3] = a[..., :3] * al + bg[..., :3] * (1 - al)
    write_png(prev, os.path.join(OUT, "apercu_" + os.path.basename(out_path)))


# =========================================================================== flamme en boucle

def flamme():
    t0 = time.time()
    sc = reset()
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.22, location=(0, 0, 0.16))
    em = bpy.context.active_object
    em.scale = (1.0, 1.0, 0.45)
    bpy.ops.object.quick_smoke()
    dom = bpy.data.objects["Smoke Domain"]
    fs = em.modifiers["Fluid"].flow_settings
    fs.flow_type = "FIRE"
    fs.fuel_amount = 1.4
    fs.temperature = 1.9
    fs.surface_distance = 0.25
    fs.use_initial_velocity = True
    fs.velocity_coord = (0, 0, 1.0)
    dom.location = (0, 0, 1.25)
    dom.scale = (0.62, 0.62, 1.3)
    ds = dom.modifiers["Fluid"].domain_settings
    ds.resolution_max = 128
    ds.use_noise = False
    ds.vorticity = 0.6
    ds.burning_rate = 0.72
    ds.flame_vorticity = 1.9
    ds.flame_smoke = 0.0
    ds.flame_ignition = 1.25
    ds.flame_max_temp = 1.8
    ds.alpha = 0.3
    ds.beta = 1.8
    ds.cache_type = "ALL"
    ds.cache_directory = os.path.join(OUT, "cache_flamme")
    ds.cache_frame_start = 1
    ds.cache_frame_end = 130
    sc.frame_start, sc.frame_end = 1, 130
    bake(dom)
    print(f"[phenix] flamme simulée en {time.time() - t0:.0f} s")
    em.hide_render = True
    mat = heat_material(emission=1.4)
    dom.data.materials.clear()
    dom.data.materials.append(mat)
    sc.render.resolution_x, sc.render.resolution_y = 128, 256
    ortho_camera(sc, (0, -10, 1.0), 2.0)
    raw = [render_heat(sc, 82 + i, f"fl{i}") for i in range(48)]
    loop = []
    for i in range(32):
        if i < 16:
            loop.append(raw[16 + i])
        else:
            w = (i - 15) / 16.0
            loop.append(raw[16 + i] * (1 - w) + raw[i - 16] * w)
    hh = loop[0].shape[0]
    yy = (np.arange(hh) + 0.5) / hh    # 0 = bas de l'image
    fade = np.clip((yy - 0.07) / 0.15, 0, 1)
    fade = fade * fade * (3 - 2 * fade)
    peak = np.percentile(np.stack(loop), 99.7)
    gain = 1.0 / max(1e-3, peak)
    print(f"[phenix] flamme : pic {peak:.3f}")
    for name, stops in (("flame_cyan.png", CYAN), ("flame_gold.png", GOLD), ("flame_phoenix.png", MIXED)):
        frames = []
        for h in loop:
            fr = colorize(h, stops, gain)
            fr[..., 3] *= fade[:, None]
            frames.append(fr)
        atlas(frames, 8, os.path.join(OUT, name))   # planches séparées : sources de flames.png
        print(f"[phenix] {name} écrit")
    print(f"[phenix] flammes ({time.time() - t0:.0f} s)")


# =========================================================================== explosion

def explosion():
    t0 = time.time()
    sc = reset()
    bpy.ops.mesh.primitive_ico_sphere_add(radius=0.38, subdivisions=3, location=(0, 0, 0.0))
    em = bpy.context.active_object
    bpy.ops.object.quick_smoke()
    dom = bpy.data.objects["Smoke Domain"]
    fs = em.modifiers["Fluid"].flow_settings
    fs.flow_type = "FIRE"
    fs.temperature = 3.5
    fs.surface_distance = 0.5
    fs.use_initial_velocity = True
    fs.velocity_normal = 9.0
    fs.velocity_coord = (0, 0, 0.5)
    for f, fuel in ((1, 5.0), (3, 5.0), (5, 0.0)):
        fs.fuel_amount = fuel
        fs.keyframe_insert("fuel_amount", frame=f)
    for f, s in ((4, 1.0), (6, 0.001)):
        em.scale = (s, s, s)
        em.keyframe_insert("scale", frame=f)
    dom.location = (0, 0, 0.7)
    dom.scale = (1.55, 1.55, 1.55)
    ds = dom.modifiers["Fluid"].domain_settings
    ds.resolution_max = 128
    ds.use_noise = False
    ds.vorticity = 0.5
    ds.burning_rate = 0.28
    ds.flame_vorticity = 1.2
    ds.flame_smoke = 0.0
    ds.flame_ignition = 1.2
    ds.flame_max_temp = 2.6
    ds.alpha = 0.4
    ds.beta = 1.0
    ds.cache_type = "ALL"
    ds.cache_directory = os.path.join(OUT, "cache_explosion")
    ds.cache_frame_start = 1
    ds.cache_frame_end = 70
    sc.frame_start, sc.frame_end = 1, 70
    bake(dom)
    print(f"[phenix] explosion simulée en {time.time() - t0:.0f} s")
    em.hide_render = True
    mat = heat_material(emission=2.2)
    dom.data.materials.clear()
    dom.data.materials.append(mat)
    sc.render.resolution_x, sc.render.resolution_y = 256, 256
    cam = ortho_camera(sc, (0, -10, 0.7), 3.1)
    # durée de vie réelle du feu : petite mesure de chaque image, on garde celles où il brûle encore (> 4 % du pic)
    sc.render.resolution_x = sc.render.resolution_y = 48
    cam.data.ortho_scale = 3.1
    life = []
    for f in range(3, 70):
        life.append((f, float(render_heat(sc, f, "mes").sum())))
    top = max(v for _, v in life)
    alive = [f for f, v in life if v > top * 0.04]
    first, last = alive[0], alive[-1]
    # rythme : images rapprochées au début (l'éclosion), plus espacées ensuite (le feu qui se dissipe)
    frames = sorted({int(round(first + (last - first) * (i / 31.0) ** 1.6)) for i in range(32)})
    while len(frames) < 32:
        frames.append(frames[-1] + 1)
    print(f"[phenix] explosion : images {first}..{last} -> {frames}")
    heats = []
    for f in frames[:32]:
        fit_camera(sc, cam, f, 3.1, 0.7, 256)
        heats.append(render_heat(sc, f, f"ex{f}"))
    peak = max(np.percentile(h, 99.5) for h in heats)
    gain = 1.0 / max(1e-3, peak)
    shots = []
    n = len(heats)
    for i, h in enumerate(heats):
        # la boule s'éteint : sa chaleur baisse un peu image après image (pas de fumée : le feu bleu se dissipe)
        fade = 1.0 - 0.35 * (i / (n - 1)) ** 1.5
        shots.append(colorize(h * fade, MIXED, gain))
    atlas(shots, 8, os.path.join(FX_DIR, "explosion.png"))
    print(f"[phenix] explosion.png écrit ({time.time() - t0:.0f} s)")


def planche():
    """Les trois flammes dans une seule texture (cyan | doré | mêlé), mêmes images aux mêmes lignes."""
    parts = [read_png(os.path.join(OUT, n)) for n in ("flame_cyan.png", "flame_gold.png", "flame_phoenix.png")]
    write_png(np.concatenate(parts, axis=1), os.path.join(FX_DIR, "flames.png"))
    print("[phenix] flames.png écrit (3072 x 1024)")


if __name__ == "__main__":
    if "flamme" in ARGS:
        flamme()
    if "planche" in ARGS:
        planche()
    if "explosion" in ARGS:
        explosion()
    for f in os.listdir(OUT):
        if f.startswith("_h_") or f.startswith("_m_"):
            os.remove(os.path.join(OUT, f))
    print("[phenix] terminé")
