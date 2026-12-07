"""Mera Mera no Mi : feu SIMULÉ dans Blender (Mantaflow), rendu en Cycles en planches d'animation pour le jeu.

Lancer :  blender -b --factory-startup --python tools/blender/make_mera_fire.py [-- flamme explosion]
Produit (textures/fx/mera/) :
  flame_flip.png      flamme qui brûle en boucle : 32 images de 128 x 256 (8 colonnes x 4 lignes, 1024 x 1024)
  explosion_flip.png  explosion : boule de feu qui gonfle, monte et devient fumée : 32 images de 256 x 256 (2048 x 1024)
et des aperçus dans tools/blender/out/mera_fire/ (planches sur fond clair).

Chaque image est rendue deux fois : sur fond noir avec le feu et la fumée (couleur), puis sur fond transparent sans
émission (opacité de la fumée). L'opacité finale est le maximum de la luminosité du feu et de l'opacité de la fumée ;
la couleur est divisée par cette opacité (alpha non prémultiplié) : en jeu, la flamme garde ses couleurs vives sur
n'importe quel fond et la fumée reste sombre et opaque.
Boucle de la flamme : 48 images simulées, les 16 dernières fondues dans les 16 premières (raccord invisible).
"""
import os
import sys
import time

import bpy
import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out", "mera_fire")
FX_DIR = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "textures", "fx", "mera")
os.makedirs(OUT, exist_ok=True)
os.makedirs(FX_DIR, exist_ok=True)
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["flamme", "explosion"]


# =========================================================================== outils

def reset():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.engine = "CYCLES"
    sc.cycles.samples = 32
    sc.cycles.use_denoising = False
    sc.cycles.volume_bounces = 0
    sc.render.image_settings.file_format = "PNG"
    sc.render.image_settings.color_mode = "RGBA"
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
                    print("[mera] rendu GPU :", dev)
                    break
            except Exception:
                pass
    except Exception as e:
        print("[mera] rendu CPU :", e)
    return sc


def fire_material(emission=12.0, smoke=(0.06, 0.05, 0.045)):
    """Volume de feu : la flamme émet (rampe rouge sombre -> orange -> jaune), la fumée absorbe (gris très sombre)."""
    m = bpy.data.materials.new("feu_mera")
    m.use_nodes = True
    nt = m.node_tree
    for n in list(nt.nodes):
        nt.nodes.remove(n)
    out = nt.nodes.new("ShaderNodeOutputMaterial")
    pv = nt.nodes.new("ShaderNodeVolumePrincipled")
    att_d = nt.nodes.new("ShaderNodeAttribute")
    att_d.attribute_name = "density"
    att_f = nt.nodes.new("ShaderNodeAttribute")
    att_f.attribute_name = "flame"
    ramp = nt.nodes.new("ShaderNodeValToRGB")
    cr = ramp.color_ramp
    cr.interpolation = "EASE"
    cr.elements[0].position = 0.0
    cr.elements[0].color = (0.0, 0.0, 0.0, 1.0)
    cr.elements[1].position = 1.0
    cr.elements[1].color = (1.0, 0.86, 0.5, 1.0)
    for pos, col in ((0.08, (0.35, 0.03, 0.0, 1.0)), (0.25, (0.95, 0.16, 0.01, 1.0)), (0.5, (1.0, 0.42, 0.05, 1.0)),
                     (0.78, (1.0, 0.68, 0.2, 1.0))):
        e = cr.elements.new(pos)
        e.color = col
    mul = nt.nodes.new("ShaderNodeMath")
    mul.operation = "MULTIPLY"
    mul.inputs[1].default_value = emission
    mul.name = "force_emission"
    nt.links.new(att_f.outputs["Fac"], ramp.inputs["Fac"])
    nt.links.new(ramp.outputs["Color"], pv.inputs["Emission Color"])
    nt.links.new(att_f.outputs["Fac"], mul.inputs[0])
    nt.links.new(mul.outputs[0], pv.inputs["Emission Strength"])
    dmul = nt.nodes.new("ShaderNodeMath")
    dmul.operation = "MULTIPLY"
    dmul.inputs[1].default_value = 7.0
    dmul.name = "densite"
    nt.links.new(att_d.outputs["Fac"], dmul.inputs[0])
    nt.links.new(dmul.outputs[0], pv.inputs["Density"])
    pv.inputs["Color"].default_value = (*smoke, 1.0)
    nt.links.new(pv.outputs["Volume"], out.inputs["Volume"])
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


def render_frame(sc, mat, f, tag):
    """Une image : couleur sur fond noir + opacité de la fumée (sans émission) -> RGBA non prémultiplié."""
    sc.frame_set(f)
    force = mat.node_tree.nodes["force_emission"]
    emis = force.inputs[1].default_value
    sc.render.film_transparent = False
    sc.render.filepath = os.path.join(OUT, f"_c_{tag}.png")
    bpy.ops.render.render(write_still=True)
    col = read_png(sc.render.filepath)
    force.inputs[1].default_value = 0.0
    sc.render.film_transparent = True
    sc.render.filepath = os.path.join(OUT, f"_a_{tag}.png")
    bpy.ops.render.render(write_still=True)
    smoke = read_png(sc.render.filepath)[..., 3]
    force.inputs[1].default_value = emis
    rgb = col[..., :3]
    glow = np.clip(rgb.max(axis=2) * 1.15, 0, 1)
    alpha = np.maximum(glow, smoke)
    alpha = np.clip((alpha - 0.035) / 0.965, 0, 1)   # voile presque invisible du fond : coupé
    out = np.zeros_like(col)
    safe = np.maximum(alpha, 1e-4)[..., None]
    out[..., :3] = np.clip(rgb / safe, 0, 1)
    out[..., 3] = alpha
    return out


def fit_camera(sc, mat, cam, f, full_scale, center_z, res):
    """Cadrage automatique : petit rendu de mesure (feu et fumée), boîte englobante du contenu, puis caméra resserrée
    (carrée) dessus. Le jeu gère lui-même la taille apparente : chaque image remplit sa case."""
    sc.frame_set(f)
    cam.data.ortho_scale = full_scale
    cam.location.x, cam.location.z = 0.0, center_z
    sc.render.resolution_x = sc.render.resolution_y = 64
    sc.render.film_transparent = True
    sc.render.filepath = os.path.join(OUT, "_m_fit.png")
    bpy.ops.render.render(write_still=True)
    a = read_png(sc.render.filepath)
    m = np.maximum(a[..., 3], a[..., :3].max(axis=2) * a[..., 3])
    ys, xs = np.nonzero(m > 0.03)
    sc.render.resolution_x = sc.render.resolution_y = res
    if len(xs) == 0:
        return
    # pixels -> monde (ligne 0 en BAS : convention Blender)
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
        # ligne 0 de l'atlas en HAUT de l'image (convention du jeu) ; tableaux Blender de bas en haut
        y0 = (rows - 1 - r) * h
        a[y0:y0 + h, c * w:(c + 1) * w] = fr
    write_png(a, out_path)
    # aperçu sur fond clair
    bg = np.ones_like(a)
    bg[..., :3] = (0.45, 0.55, 0.7)
    al = a[..., 3:4]
    prev = bg.copy()
    prev[..., :3] = a[..., :3] * al + bg[..., :3] * (1 - al)
    write_png(prev, os.path.join(OUT, "apercu_" + os.path.basename(out_path)))


# =========================================================================== flamme en boucle

def flamme():
    t0 = time.time()
    sc = reset()
    bpy.ops.mesh.primitive_uv_sphere_add(radius=0.3, location=(0, 0, 0.18))
    em = bpy.context.active_object
    em.scale = (1.0, 1.0, 0.45)
    bpy.ops.object.quick_smoke()
    dom = bpy.data.objects["Smoke Domain"]
    fs = em.modifiers["Fluid"].flow_settings
    fs.flow_type = "BOTH"
    fs.fuel_amount = 1.3
    fs.temperature = 1.8
    fs.density = 0.5
    fs.surface_distance = 0.25
    fs.use_initial_velocity = True
    fs.velocity_coord = (0, 0, 0.9)
    dom.location = (0, 0, 1.25)
    dom.scale = (0.62, 0.62, 1.3)
    ds = dom.modifiers["Fluid"].domain_settings
    ds.resolution_max = 128
    ds.use_noise = False
    ds.vorticity = 0.55
    ds.burning_rate = 0.78
    ds.flame_vorticity = 1.6
    ds.flame_smoke = 0.12
    ds.flame_ignition = 1.25
    ds.flame_max_temp = 1.75
    ds.alpha = 0.4
    ds.beta = 1.6
    ds.dissolve_speed = 18
    ds.use_dissolve_smoke = True
    ds.cache_type = "ALL"
    ds.cache_directory = os.path.join(OUT, "cache_flamme")
    ds.cache_frame_start = 1
    ds.cache_frame_end = 130
    sc.frame_start, sc.frame_end = 1, 130
    bake(dom)
    print(f"[mera] flamme simulée en {time.time() - t0:.0f} s")
    em.hide_render = True
    mat = fire_material(emission=7.0)
    dom.data.materials.clear()
    dom.data.materials.append(mat)
    sc.render.resolution_x, sc.render.resolution_y = 128, 256
    ortho_camera(sc, (0, -10, 1.0), 2.0)
    raw = [render_frame(sc, mat, 82 + i, f"fl{i}") for i in range(48)]
    loop = []
    for i in range(32):
        if i < 16:
            loop.append(raw[16 + i])
        else:
            w = (i - 15) / 16.0
            loop.append(raw[16 + i] * (1 - w) + raw[i - 16] * w)
    # la base (l'émetteur, une galette trop brillante) s'efface : la flamme naît dans un fondu
    hh = loop[0].shape[0]
    yy = (np.arange(hh) + 0.5) / hh   # 0 = bas de l'image (lignes de bas en haut)
    fade = np.clip((yy - 0.07) / 0.15, 0, 1)
    fade = fade * fade * (3 - 2 * fade)
    for fr in loop:
        fr[..., 3] *= fade[:, None]
    atlas(loop, 8, os.path.join(FX_DIR, "flame_flip.png"))
    print(f"[mera] flame_flip.png écrit ({time.time() - t0:.0f} s)")


# =========================================================================== explosion

def explosion():
    t0 = time.time()
    sc = reset()
    bpy.ops.mesh.primitive_ico_sphere_add(radius=0.38, subdivisions=3, location=(0, 0, 0.0))
    em = bpy.context.active_object
    bpy.ops.object.quick_smoke()
    dom = bpy.data.objects["Smoke Domain"]
    fs = em.modifiers["Fluid"].flow_settings
    fs.flow_type = "BOTH"
    fs.temperature = 3.5
    fs.surface_distance = 0.5
    fs.use_initial_velocity = True
    fs.velocity_normal = 9.0
    fs.velocity_coord = (0, 0, 0.6)
    # bouffée : beaucoup de combustible pendant 4 images, puis plus rien (la boule s'étend, monte, devient fumée)
    for f, fuel, dens in ((1, 5.0, 0.6), (3, 5.0, 0.6), (5, 0.0, 0.0)):
        fs.fuel_amount = fuel
        fs.density = dens
        fs.keyframe_insert("fuel_amount", frame=f)
        fs.keyframe_insert("density", frame=f)
    # l'émetteur disparaît après la bouffée (sinon une petite flamme continue de brûler à la base)
    for f, s in ((4, 1.0), (6, 0.001)):
        em.scale = (s, s, s)
        em.keyframe_insert("scale", frame=f)
    dom.location = (0, 0, 0.85)
    dom.scale = (1.55, 1.55, 1.55)
    ds = dom.modifiers["Fluid"].domain_settings
    ds.resolution_max = 128
    ds.use_noise = False
    ds.vorticity = 0.45
    ds.burning_rate = 0.55
    ds.flame_vorticity = 1.0
    ds.flame_smoke = 2.6
    ds.flame_smoke_color = (0.2, 0.18, 0.16)
    ds.flame_ignition = 1.2
    ds.flame_max_temp = 2.6
    ds.alpha = 0.6
    ds.beta = 1.0
    ds.use_dissolve_smoke = False
    ds.cache_type = "ALL"
    ds.cache_directory = os.path.join(OUT, "cache_explosion")
    ds.cache_frame_start = 1
    ds.cache_frame_end = 70
    sc.frame_start, sc.frame_end = 1, 70
    bake(dom)
    print(f"[mera] explosion simulée en {time.time() - t0:.0f} s")
    em.hide_render = True
    mat = fire_material(emission=14.0, smoke=(0.05, 0.045, 0.04))
    mat.node_tree.nodes["densite"].inputs[1].default_value = 16.0   # fumée plus épaisse
    dom.data.materials.clear()
    dom.data.materials.append(mat)
    sc.render.resolution_x, sc.render.resolution_y = 256, 256
    cam = ortho_camera(sc, (0, -10, 0.85), 3.1)
    # rythme : vite au début (l'éclosion), plus lent ensuite (la fumée)
    frames = [4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 18, 20, 22, 24, 26, 28, 30, 32, 34, 36, 39, 42, 45, 48, 52, 56, 60, 64, 69]
    shots = []
    for f in frames:
        fit_camera(sc, mat, cam, f, 3.1, 0.85, 256)
        shots.append(render_frame(sc, mat, f, f"ex{f}"))
    atlas(shots, 8, os.path.join(FX_DIR, "explosion_flip.png"))
    print(f"[mera] explosion_flip.png écrit ({time.time() - t0:.0f} s)")


if __name__ == "__main__":
    if "flamme" in ARGS:
        flamme()
    if "explosion" in ARGS:
        explosion()
    for f in os.listdir(OUT):
        if f.startswith("_c_") or f.startswith("_a_"):
            os.remove(os.path.join(OUT, f))
    print("[mera] terminé")
