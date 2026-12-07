"""Mera Mera no Mi : modèles 3D, textures animées et animations du joueur, fabriqués dans Blender.

Lancer :  blender -b --factory-startup --python tools/blender/make_mera_models.py
Produit :
  assets/minepiece/mera/fist.mesh, tornado.mesh, sun.mesh       maillages (texte : "v n" puis x y z nx ny nz u v, puis
                                                                "t n" puis a b c) lus par client/mera/MeraMesh
      fist     : poing fermé modelé en metaballs (paume, quatre doigts repliés en trois phalanges, pouce, poignet),
                 avant vers +z, haut vers +y, ~1 de large ;
      tornado  : entonnoir (hauteur 1, rayon 0,42 au sol -> 1 en haut) creusé de rainures en spirale ;
      sun      : sphère de rayon 1 à la surface bosselée.
  textures/fx/mera/fire_scroll.png   feu qui se répète sans raccord (256 x 256), à faire défiler sur les maillages
  textures/fx/mera/sun_flip.png      surface de plasma du soleil, 16 images équirectangulaires 256 x 128 (1024 x 512)
  client/mera/MeraBlenderAnim.java   animations du joueur (GÉNÉRÉ : clés posées ici sur le squelette de joueur de
                                     tools/blender/make_galaxy_style.py, échantillonnées à chaque tick)
  tools/blender/out/mera_models/     aperçus (rendus des maillages, planches des animations) et mera_models.blend
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector, noise

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import mcentity as me  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
OUT = os.path.join(HERE, "out", "mera_models")
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
MESH_DIR = os.path.join(ASSETS, "mera")
FX_DIR = os.path.join(ASSETS, "textures", "fx", "mera")
ANIM_JAVA = os.path.join(ROOT, "src", "client", "java", "minepiece", "noah", "client", "mera", "MeraBlenderAnim.java")
for d in (OUT, MESH_DIR, FX_DIR):
    os.makedirs(d, exist_ok=True)


def write_png(a, path):
    """a : tableau (h, w, 4), ligne 0 = HAUT de l'image."""
    h, w = a.shape[:2]
    img = bpy.data.images.new("out", w, h, alpha=True)
    img.pixels.foreach_set(np.clip(a[::-1], 0, 1).astype(np.float32).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def ramp(x, stops):
    """Couleur (rgb) selon x (0..1) le long d'arrêts (position, (r, g, b)) ; x : tableau numpy."""
    x = np.clip(x, 0, 1)
    out = np.zeros(x.shape + (3,), np.float32)
    for k in range(3):
        out[..., k] = np.interp(x, [s[0] for s in stops], [s[1][k] for s in stops])
    return out


# =========================================================================== maillages

def export_mesh(ob, path, uv_mode):
    """Écrit le maillage (triangulé, normales lissées) ; uv_mode : 'sphere' (angle autour de y, hauteur) ou 'funnel'."""
    dg = bpy.context.evaluated_depsgraph_get()
    me_ = ob.evaluated_get(dg).to_mesh()
    me_.calc_loop_triangles()
    verts = [(v.co.copy(), v.normal.copy()) for v in me_.vertices]
    ys = [v[0].y for v in verts]
    y0, y1 = min(ys), max(ys)
    lines = [f"v {len(verts)}"]
    for co, n in verts:
        if uv_mode == "funnel":
            u = (math.atan2(co.x, co.z) / (2 * math.pi)) % 1.0
            v = (co.y - y0) / max(1e-6, y1 - y0)
        else:
            u = (math.atan2(co.x, co.z) / (2 * math.pi)) % 1.0
            v = 0.5 - math.asin(max(-1.0, min(1.0, co.normalized().y))) / math.pi
        lines.append(f"{co.x:.4f} {co.y:.4f} {co.z:.4f} {n.x:.3f} {n.y:.3f} {n.z:.3f} {u:.4f} {v:.4f}")
    tris = [tuple(t.vertices) for t in me_.loop_triangles]
    lines.append(f"t {len(tris)}")
    lines += [f"{a} {b} {c}" for a, b, c in tris]
    with open(path, "w", encoding="utf-8", newline="\n") as fh:
        fh.write("\n".join(lines) + "\n")
    print(f"[mera] {os.path.basename(path)} : {len(verts)} sommets, {len(tris)} triangles")
    ob.evaluated_get(dg).to_mesh_clear()


def blob(name, a, b, r, rb=None):
    """Volume entre a et b (ellipsoïde allongé, rayon r, rb au bout) : cylindre arrondi par deux sphères."""
    a, b = Vector(a), Vector(b)
    rb = r if rb is None else rb
    parts = []
    for c, rr in ((a, r), (b, rb)):
        bpy.ops.mesh.primitive_uv_sphere_add(radius=rr, location=c, segments=24, ring_count=12)
        parts.append(bpy.context.active_object)
    d = b - a
    if d.length > 1e-4:
        bpy.ops.mesh.primitive_cone_add(vertices=24, radius1=r, radius2=rb, depth=d.length, location=(a + b) / 2)
        cyl = bpy.context.active_object
        cyl.rotation_mode = "QUATERNION"
        cyl.rotation_quaternion = Vector((0, 0, 1)).rotation_difference(d.normalized())
        parts.append(cyl)
    return parts


def make_fist():
    """Poing fermé modelé : volumes (paume, quatre doigts repliés en trois phalanges, pouce, poignet) fusionnés par un
    remaillage voxel puis lissés. Avant vers +z, haut vers +y, droite vers +x (pouce côté -x)."""
    parts = []
    bpy.ops.mesh.primitive_uv_sphere_add(radius=1.0, location=(0.0, 0.03, -0.08), segments=32, ring_count=16)
    palm = bpy.context.active_object
    palm.scale = (0.42, 0.34, 0.33)
    parts.append(palm)
    parts += blob("poignet", (0.0, -0.02, -0.3), (0.0, -0.06, -0.85), 0.27, 0.25)
    for i in range(4):
        x = -0.3 + 0.2 * i
        sh = -0.025 * abs(i - 1.5)
        parts += blob("p1", (x, 0.18, 0.1 + sh), (x, 0.16, 0.42 + sh), 0.108, 0.1)
        parts += blob("p2", (x, 0.13, 0.46 + sh), (x, -0.12, 0.49 + sh), 0.1, 0.095)
        parts += blob("p3", (x, -0.16, 0.44 + sh), (x, -0.19, 0.25 + sh), 0.09, 0.085)
    parts += blob("pouce1", (-0.38, -0.02, -0.06), (-0.35, -0.2, 0.27), 0.125, 0.11)
    parts += blob("pouce2", (-0.33, -0.23, 0.33), (-0.05, -0.26, 0.47), 0.105, 0.095)
    bpy.ops.object.select_all(action="DESELECT")
    for p in parts:
        p.select_set(True)
    bpy.context.view_layer.objects.active = parts[0]
    bpy.ops.object.transform_apply(location=False, rotation=True, scale=True)
    bpy.ops.object.join()
    ob = bpy.context.active_object
    ob.name = "poing"
    rem = ob.modifiers.new("fusion", "REMESH")
    rem.mode = "VOXEL"
    rem.voxel_size = 0.022
    bpy.ops.object.modifier_apply(modifier="fusion")
    sm = ob.modifiers.new("lisse", "CORRECTIVE_SMOOTH")
    sm.factor = 0.6
    sm.iterations = 8
    sm.smooth_type = "LENGTH_WEIGHTED"
    sm.use_only_smooth = True
    bpy.ops.object.modifier_apply(modifier="lisse")
    dec = ob.modifiers.new("allege", "DECIMATE")
    dec.ratio = 0.12
    bpy.ops.object.modifier_apply(modifier="allege")
    bpy.ops.object.shade_smooth()
    export_mesh(ob, os.path.join(MESH_DIR, "fist.mesh"), "sphere")
    return ob


def make_tornado():
    """Entonnoir : hauteur 1, rayon 0,42 au sol -> 1 en haut, rainures en spirale (le tourbillon), bord du haut évasé."""
    rings, segs = 40, 48
    verts, faces = [], []
    for j in range(rings + 1):
        v = j / rings
        r0 = 0.42 + 0.58 * v ** 1.35
        for i in range(segs):
            th = i / segs * 2 * math.pi
            groove = 0.07 * math.sin(th * 5 + v * 14.0) + 0.035 * math.sin(th * 9 - v * 22.0)
            n = noise.noise(Vector((math.cos(th) * 2.0, v * 6.0, math.sin(th) * 2.0)))
            r = r0 * (1.0 + groove + 0.05 * n)
            verts.append((math.sin(th) * r, v, math.cos(th) * r))
    for j in range(rings):
        for i in range(segs):
            a, b = j * segs + i, j * segs + (i + 1) % segs
            faces.append((a, b, b + segs, a + segs))
    mesh = bpy.data.meshes.new("tornade")
    mesh.from_pydata(verts, [], faces)
    mesh.update()
    ob = bpy.data.objects.new("tornade", mesh)
    bpy.context.scene.collection.objects.link(ob)
    for p in mesh.polygons:
        p.use_smooth = True
    export_mesh(ob, os.path.join(MESH_DIR, "tornado.mesh"), "funnel")
    return ob


def make_sun():
    bpy.ops.mesh.primitive_ico_sphere_add(subdivisions=4, radius=1.0)
    ob = bpy.context.active_object
    ob.name = "soleil"
    for v in ob.data.vertices:
        n = v.co.normalized()
        bump = 0.035 * noise.noise(n * 3.0) + 0.018 * noise.noise(n * 7.0)
        v.co = n * (1.0 + bump)
    bpy.ops.object.shade_smooth()
    export_mesh(ob, os.path.join(MESH_DIR, "sun.mesh"), "sphere")
    return ob


# =========================================================================== textures animées

def periodic_noise(n, seed, beta=1.6, octave_cut=2):
    """Bruit fractal qui se répète sans raccord (synthèse spectrale) : n x n, valeurs ~0..1."""
    rng = np.random.default_rng(seed)
    fx = np.fft.fftfreq(n)[:, None] * n
    fy = np.fft.fftfreq(n)[None, :] * n
    f = np.sqrt(fx * fx + fy * fy)
    f[0, 0] = 1.0
    amp = 1.0 / f ** beta
    amp[f < octave_cut] = 0.0
    spec = amp * np.exp(2j * np.pi * rng.random((n, n)))
    a = np.real(np.fft.ifft2(spec))
    a = (a - a.min()) / (a.max() - a.min())
    return a


def tex_fire_scroll():
    """Feu en langues verticales qui se répète dans les deux sens (on le fait défiler vers le haut sur les maillages)."""
    n = 256
    base = periodic_noise(n, 3, beta=1.5)
    fine = periodic_noise(n, 7, beta=1.1, octave_cut=6)
    yy = np.linspace(0, 1, n, endpoint=False)[:, None]
    xx = np.linspace(0, 1, n, endpoint=False)[None, :]
    # langues : bandes verticales déformées par le bruit (étirées vers le haut)
    warp = np.roll(base, n // 3, axis=1)
    tongues = 0.5 + 0.5 * np.sin(2 * np.pi * (xx * 6 + warp * 1.4))
    heat = np.clip(0.55 * tongues + 0.45 * base + 0.25 * (fine - 0.5), 0, 1)
    heat = heat ** 1.25
    col = ramp(heat, [(0.0, (0.25, 0.02, 0.0)), (0.3, (0.85, 0.12, 0.01)), (0.55, (1.0, 0.42, 0.04)),
                      (0.8, (1.0, 0.72, 0.22)), (1.0, (1.0, 0.95, 0.75))])
    a = np.ones((n, n, 4), np.float32)
    a[..., :3] = col
    a[..., 3] = np.clip(0.35 + heat * 0.9, 0, 1)
    # tuilée 4 x 4 : le jeu lit une fenêtre décalée dans le premier quart (défilement sans sortir de [0, 1])
    write_png(np.tile(a, (4, 4, 1)), os.path.join(FX_DIR, "fire_scroll.png"))
    print("[mera] fire_scroll.png")


def tex_sun():
    """Plasma du soleil (Entei), sombre et épique : 16 images équirectangulaires où le plasma tourbillonne et bout."""
    w, h, frames = 512, 256, 16
    lon = (np.arange(w) + 0.5) / w * 2 * np.pi
    lat = (0.5 - (np.arange(h) + 0.5) / h) * np.pi
    LON, LAT = np.meshgrid(lon, lat)
    X, Y, Z = np.cos(LAT) * np.sin(LON), np.sin(LAT), np.cos(LAT) * np.cos(LON)
    atlas = np.zeros((h * 4, w * 4, 4), np.float32)
    for f in range(frames):
        t = f / frames * 2 * math.pi
        val = np.zeros((h, w), np.float32)
        for j in range(h):
            for i in range(w):
                p = Vector((X[j, i], Y[j, i], Z[j, i]))
                # boucle parfaite : le temps parcourt un cercle dans l'espace du bruit
                q = p * 2.2 + Vector((math.cos(t) * 0.6, math.sin(t) * 0.6, 0.0))
                d = noise.noise_vector(q * 0.8)
                val[j, i] = noise.turbulence(q + d * 0.6, 4, True)
        val = (val - val.min()) / (val.max() - val.min())
        cells = np.clip(val ** 0.9, 0, 1)
        col = ramp(cells, [(0.0, (0.35, 0.02, 0.0)), (0.25, (0.75, 0.08, 0.01)), (0.5, (1.0, 0.32, 0.03)),
                           (0.72, (1.0, 0.6, 0.12)), (0.9, (1.0, 0.86, 0.45)), (1.0, (1.0, 0.97, 0.85))])
        r, c = divmod(f, 4)
        atlas[r * h:(r + 1) * h, c * w:(c + 1) * w, :3] = col
        atlas[r * h:(r + 1) * h, c * w:(c + 1) * w, 3] = 1.0
    write_png(atlas, os.path.join(FX_DIR, "sun_flip.png"))
    print("[mera] sun_flip.png")


# =========================================================================== animations du joueur

PARTS = ("head", "body", "right_arm", "left_arm", "right_leg", "left_leg")


def empty(name, parent, loc):
    o = bpy.data.objects.new(name, None)
    bpy.context.scene.collection.objects.link(o)
    o.parent = parent
    o.location = loc
    o.rotation_mode = "XYZ"
    return o


def build_rig():
    """Même squelette que Galaxy Impact : racine > hanches > torse > tête / bras, hanches > jambes (repère du modèle)."""
    root = empty("mera_root", None, (0, 0, 0))
    root.matrix_world = me.MODEL_TO_BL
    rig = empty("rig", root, (0, 0, 0))
    hips = empty("hips", rig, (0, 12, 0))
    torso = empty("torso", hips, (0, 0, 0))
    joints = {
        "body": empty("j_body", torso, (0, -12, 0)),
        "head": empty("j_head", torso, (0, -12, 0)),
        "right_arm": empty("j_right_arm", torso, (-5, -10, 0)),
        "left_arm": empty("j_left_arm", torso, (5, -10, 0)),
        "right_leg": empty("j_right_leg", hips, (-1.9, 0, 0)),
        "left_leg": empty("j_left_leg", hips, (1.9, 0, 0)),
    }
    return root, rig, torso, joints


# pose : (abaissement, torse (x, y, z), tête (x, y, z), bras droit (x, y, z), bras gauche (x, y, z), jambe dr. (x, z), jambe g. (x, z))
# torse x > 0 : penché en avant ; bras / jambes x < 0 : vers l'avant (-pi = levé) ; bras droit z > 0 : vers l'extérieur.
REST = (0.0, (0, 0, 0), (0, 0, 0), (0, 0, 0), (0, 0, 0), (0, 0), (0, 0))


def pose(drop=0.0, torso=(0, 0, 0), head=(0, 0, 0), rarm=(0, 0, 0), larm=(0, 0, 0), rleg=(0, 0), lleg=(0, 0)):
    return (drop, torso, head, rarm, larm, rleg, lleg)


def higan_keys():
    """W Higan : les deux index pointés comme des pistolets, tirs alternés (recul de la main qui tire, épaules qui
    tournent), jambes en garde. Premier tir à 5, puis toutes les 3 ticks (MeraPose.HIGAN_FIRST / HIGAN_INTERVAL)."""
    aim = pose(0.6, (0.06, 0.0, 0), (0, 0, 0), (-1.57, 0.12, 0.0), (-1.5, -0.12, 0.0), (0.28, 0.06), (-0.3, -0.06))
    keys = [(0, REST), (4, aim)]
    for k in range(10):
        t = 5 + 3 * k
        right = k % 2 == 0
        rec = pose(0.7, (0.02, 0.1 if right else -0.1, 0), (0, 0, 0),
                   (-1.57 + (0.3 if right else 0.0), 0.12, 0.0), (-1.5 + (0.0 if right else 0.3), -0.12, 0.0), (0.28, 0.06), (-0.3, -0.06))
        keys.append((t, rec))
        keys.append((t + 2, aim))
    keys += [(36, aim), (40, REST)]
    return 41, keys, set()


def hibashira_keys():
    """X Hibashira : il se ramasse, bras croisés bas devant lui (le feu se concentre, tremblements), puis se redresse d'un
    coup et projette les deux bras vers le ciel quand la colonne jaillit (MeraPose.PILLAR_RELEASE = 16)."""
    crouch = pose(1.6, (0.38, 0, 0), (0.25, 0, 0), (-0.95, -0.5, 0.55), (-0.95, 0.5, -0.55), (-0.5, 0.18), (0.25, -0.18))
    keys = [(0, REST), (7, crouch)]
    for i, t in enumerate((9, 11, 13, 15)):
        s = 0.05 if i % 2 == 0 else -0.05
        keys.append((t, pose(2.0 + 0.1 * i, (0.42, s, 0), (0.28, 0, 0), (-0.9 + s, -0.55, 0.6), (-0.9 - s, 0.55, -0.6), (-0.55, 0.2), (0.3, -0.2))))
    up = pose(-0.4, (-0.18, 0, 0), (-0.35, 0, 0), (-2.95, 0.0, 0.38), (-2.95, 0.0, -0.38), (0.12, 0.12), (-0.12, -0.12))
    keys += [(17, up), (19, pose(-0.6, (-0.2, 0, 0), (-0.4, 0, 0), (-3.05, 0.0, 0.42), (-3.05, 0.0, -0.42), (0.1, 0.14), (-0.1, -0.14))),
             (27, up), (33, REST)]
    return 34, keys, {16, 17}


def hiken_keys():
    """C Hiken : torse tourné, bras droit armé loin en arrière (le bras s'embrase), garde du bras gauche, puis énorme
    coup de poing droit (fente avant, torse qui pivote), recul et retour. Coup à MeraPose.HIKEN_PUNCH = 13."""
    cock = pose(1.0, (-0.08, 0.72, 0.04), (0.1, -0.55, 0), (0.95, 0.35, 0.4), (-1.15, -0.35, -0.25), (0.5, 0.1), (-0.45, -0.1))
    keys = [(0, REST), (6, cock),
            (12, pose(1.2, (-0.12, 0.88, 0.05), (0.12, -0.65, 0), (1.15, 0.4, 0.42), (-1.2, -0.4, -0.28), (0.55, 0.1), (-0.5, -0.1))),
            (13, pose(1.7, (0.28, -0.52, -0.04), (0.0, 0.45, 0), (-1.57, -0.1, 0.06), (0.65, 0.35, -0.3), (-0.6, 0.08), (0.55, -0.08))),
            (16, pose(1.5, (0.2, -0.42, -0.03), (0.0, 0.38, 0), (-1.45, -0.08, 0.06), (0.5, 0.3, -0.28), (-0.5, 0.08), (0.45, -0.08))),
            (24, pose(1.0, (0.12, -0.25, 0), (0.0, 0.2, 0), (-1.3, -0.05, 0.05), (0.25, 0.2, -0.2), (-0.3, 0.08), (0.3, -0.08))),
            (31, REST)]
    return 32, keys, {12, 13}


def entei_charge_keys():
    """V Entei (charge) : les deux bras se lèvent au-dessus de la tête, la tête suit, appui large ; puis il tient le
    soleil en tremblant (boucle de 18 à 39). Bras levés à MeraPose.ENTEI_RAISE = 18."""
    up = pose(0.9, (-0.14, 0, 0), (-0.4, 0, 0), (-2.95, 0.0, -0.22), (-2.95, 0.0, 0.22), (0.15, 0.16), (-0.15, -0.16))
    keys = [(0, REST), (18, up)]
    for i, t in enumerate((22, 26, 30, 34, 39)):
        s = 0.05 if i % 2 == 0 else -0.05
        keys.append((t, pose(1.0 + 0.1 * (i % 2), (-0.16 + s * 0.3, s * 0.4, 0), (-0.42, 0, 0), (-3.0 + s, 0.0, -0.24), (-3.0 - s, 0.0, 0.24),
                             (0.15, 0.16), (-0.15, -0.16))))
    keys[-1] = (39, up)
    return 40, keys, set()


def entei_throw_keys():
    """V Entei (lancer) : des bras levés, il projette le soleil vers l'avant à deux mains (fente, torse penché), puis
    revient. Le soleil part à MeraPose.THROW_RELEASE = 7."""
    up = pose(0.9, (-0.14, 0, 0), (-0.4, 0, 0), (-2.95, 0.0, -0.22), (-2.95, 0.0, 0.22), (0.15, 0.16), (-0.15, -0.16))
    keys = [(0, up),
            (4, pose(1.0, (-0.28, 0, 0), (-0.5, 0, 0), (-3.25, 0.0, -0.2), (-3.25, 0.0, 0.2), (0.2, 0.16), (-0.2, -0.16))),
            (7, pose(1.8, (0.38, 0, 0), (0.15, 0, 0), (-1.35, 0.0, -0.05), (-1.35, 0.0, 0.05), (-0.6, 0.1), (0.5, -0.1))),
            (14, pose(1.4, (0.25, 0, 0), (0.1, 0, 0), (-1.2, 0.0, 0.0), (-1.2, 0.0, 0.0), (-0.45, 0.1), (0.4, -0.1))),
            (21, REST)]
    return 22, keys, {6, 7}


ACTIONS = (("HIGAN", higan_keys), ("HIBASHIRA", hibashira_keys), ("HIKEN", hiken_keys), ("ENTEI_CHARGE", entei_charge_keys),
           ("ENTEI_THROW", entei_throw_keys))


def fcurves(action):
    if hasattr(action, "fcurves"):
        try:
            return list(action.fcurves)
        except Exception:
            pass
    out = []
    for layer in getattr(action, "layers", []):
        for strip in layer.strips:
            for bag in getattr(strip, "channelbags", []):
                out.extend(bag.fcurves)
    return out


def key_rig(rig, torso, joints, keys, snap):
    objs = [rig, torso] + list(joints.values())
    for ob in objs:
        ob.animation_data_clear()
    for t, (drop, tor, head, rarm, larm, rleg, lleg) in keys:
        rig.location = (0, drop, 0)
        rig.keyframe_insert("location", frame=t)
        torso.rotation_euler = tor
        torso.keyframe_insert("rotation_euler", frame=t)
        for name, r in (("head", head), ("right_arm", rarm), ("left_arm", larm)):
            joints[name].rotation_euler = r
            joints[name].keyframe_insert("rotation_euler", frame=t)
        for name, (rx, rz) in (("right_leg", rleg), ("left_leg", lleg)):
            joints[name].rotation_euler = (rx, 0.0, rz)
            joints[name].keyframe_insert("rotation_euler", frame=t)
    for ob in objs:
        ad = ob.animation_data
        if ad is None or ad.action is None:
            continue
        for fc in fcurves(ad.action):
            for kp in fc.keyframe_points:
                f = int(round(kp.co.x))
                kp.interpolation = "LINEAR" if f in snap else "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"


def sample(joints, length):
    sc = bpy.context.scene
    inv = me.MODEL_TO_BL.inverted()
    rows, prev = [], {}
    for t in range(length):
        sc.frame_set(t)
        bpy.context.view_layer.update()
        row = []
        for name in PARTS:
            M = inv @ joints[name].matrix_world
            loc = M.translation
            eul = M.to_3x3().to_euler("XYZ", prev[name]) if name in prev else M.to_3x3().to_euler("XYZ")
            prev[name] = eul
            row += [loc.x, loc.y, loc.z, eul.x, eul.y, eul.z]
        rows.append(row)
    return rows


def write_anim_java(data):
    blocks, cases = [], []
    for name, rows in data:
        lines = "\n".join("\t\t\t{" + ", ".join(f"{v:.3f}F" for v in r) + "},   // " + str(t) for t, r in enumerate(rows))
        blocks.append(f"\t/** {name} : {len(rows)} ticks. */\n\tprivate static final float[][] {name} = {{\n{lines}\n\t}};\n")
    src = f"""package minepiece.noah.client.mera;

import minepiece.noah.ability.mera.MeraPose;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.util.Mth;

/**
 * Mera Mera no Mi : animations du joueur. FICHIER GÉNÉRÉ par tools/blender/make_mera_models.py (ne pas modifier à la
 * main : changer les clés dans le script et le relancer). Les clés sont posées dans Blender sur le squelette de joueur
 * Minecraft de Galaxy Impact puis échantillonnées à chaque tick : pivot et angles de chaque partie du modèle vanilla.
 * La tête n'est pas imposée (elle suit le regard) ; pour viser, l'inclinaison du regard s'ajoute aux bras (Higan, Hiken).
 * Repère du modèle : unités de 1/16 de bloc, y vers le bas, avant vers -z.
 */
public final class MeraBlenderAnim {{
{chr(10).join(blocks)}
	private MeraBlenderAnim() {{}}

	private static float[][] data(int action) {{
		return switch (action) {{
			case MeraPose.HIGAN -> HIGAN;
			case MeraPose.HIBASHIRA -> HIBASHIRA;
			case MeraPose.HIKEN -> HIKEN;
			case MeraPose.ENTEI_CHARGE -> ENTEI_CHARGE;
			case MeraPose.ENTEI_THROW -> ENTEI_THROW;
			default -> null;
		}};
	}}

	public static boolean has(int action) {{
		return data(action) != null;
	}}

	/** Durée de l'animation (ticks). */
	public static int length(int action) {{
		float[][] d = data(action);
		return d == null ? 0 : d.length;
	}}

	private static float at(float[][] d, float t, int i) {{
		t = Mth.clamp(t, 0.0F, d.length - 1);
		int a = (int) Math.floor(t);
		int b = Math.min(d.length - 1, a + 1);
		return Mth.lerp(t - a, d[a][i], d[b][i]);
	}}

	private static float angle(float[][] d, float t, int i) {{
		t = Mth.clamp(t, 0.0F, d.length - 1);
		int a = (int) Math.floor(t);
		int b = Math.min(d.length - 1, a + 1);
		return d[a][i] + Mth.wrapDegrees((d[b][i] - d[a][i]) * Mth.RAD_TO_DEG) * Mth.DEG_TO_RAD * (t - a);
	}}

	private static void set(ModelPart p, float[][] d, float t, int k, float w, float addX) {{
		int i = k * 6;
		p.x = Mth.lerp(w, p.x, at(d, t, i));
		p.y = Mth.lerp(w, p.y, at(d, t, i + 1));
		p.z = Mth.lerp(w, p.z, at(d, t, i + 2));
		p.xRot = Mth.lerp(w, p.xRot, angle(d, t, i + 3) + addX);
		p.yRot = Mth.lerp(w, p.yRot, angle(d, t, i + 4));
		p.zRot = Mth.lerp(w, p.zRot, angle(d, t, i + 5));
	}}

	/**
	 * Pose du modèle pour l'action à l'instant t (ticks, avec fraction) ; w = poids (0 = pose vanilla, 1 = animation) ;
	 * aim = inclinaison du regard (xRot de la tête), ajoutée aux bras qui visent.
	 */
	public static void apply(HumanoidModel<?> m, int action, float t, float w, float aim) {{
		float[][] d = data(action);
		if (d == null) {{
			return;
		}}
		if (action == MeraPose.ENTEI_CHARGE && t > d.length - 1) {{
			t = 18 + (t - 18) % (d.length - 19);   // il tient le soleil : boucle des tremblements
		}}
		boolean aiming = action == MeraPose.HIGAN || action == MeraPose.HIKEN;
		float headX = m.head.xRot, headY = m.head.yRot;
		set(m.body, d, t, 1, w, 0.0F);
		set(m.rightArm, d, t, 2, w, aiming ? aim * w : 0.0F);
		set(m.leftArm, d, t, 3, w, action == MeraPose.HIGAN ? aim * w : 0.0F);
		set(m.rightLeg, d, t, 4, w, 0.0F);
		set(m.leftLeg, d, t, 5, w, 0.0F);
		// la tête garde le regard du joueur, mais suit le pivot et le mouvement du torse
		set(m.head, d, t, 0, w, 0.0F);
		m.head.xRot = Mth.lerp(w, headX, headX + at(d, t, 3) * 0.5F);
		m.head.yRot = Mth.lerp(w, headY, headY + at(d, t, 4));
	}}
}}
"""
    with open(ANIM_JAVA, "w", encoding="utf-8", newline="\n") as fh:
        fh.write(src)
    print("[mera] MeraBlenderAnim.java écrit")


def animations():
    root, rig, torso, joints = build_rig()
    data = []
    for name, fn in ACTIONS:
        length, keys, snap = fn()
        key_rig(rig, torso, joints, keys, snap)
        data.append((name, sample(joints, length)))
        print(f"[mera] animation {name} : {length} ticks")
    write_anim_java(data)


# =========================================================================== aperçus

def previews(objs):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sc.render.resolution_x, sc.render.resolution_y = 512, 512
    sc.display.shading.light = "STUDIO"
    sc.display.shading.color_type = "SINGLE"
    sc.display.shading.single_color = (1.0, 0.55, 0.2)
    cd = bpy.data.cameras.new("cam")
    cam = bpy.data.objects.new("cam", cd)
    sc.collection.objects.link(cam)
    sc.camera = cam
    for ob in objs:
        for o in objs:
            o.hide_render = o is not ob
        c = Vector(ob.location) + Vector((0, 0.5, 0)) if ob.name == "tornade" else Vector(ob.location)
        cam.location = c + Vector((2.2, -2.6, 1.6))
        cam.rotation_euler = (c - cam.location).to_track_quat("-Z", "Y").to_euler()
        sc.render.filepath = os.path.join(OUT, f"apercu_{ob.name}.png")
        bpy.ops.render.render(write_still=True)


def main():
    args = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else ["modeles", "textures", "anims"]
    bpy.ops.wm.read_factory_settings(use_empty=True)
    if "modeles" in args:
        fist = make_fist()
        torn = make_tornado()
        sun = make_sun()
        # les maillages sont en repère du jeu (y en haut) : on les couche pour les aperçus de Blender (z en haut)
        for ob, x in ((fist, -3.0), (torn, 0.0), (sun, 3.0)):
            ob.rotation_euler = (math.pi / 2, 0, 0)
            ob.location = (x, 0, 0)
        previews([fist, torn, sun])
    if "textures" in args:
        tex_fire_scroll()
        tex_sun()
    if "anims" in args:
        animations()
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "mera_models.blend"))
    print("[mera] terminé")


main()
