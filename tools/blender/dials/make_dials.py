"""Dials de Skypiea : construit les douze modèles dans Blender, les exporte vers le jeu et rend les planches de contrôle.

Lancer depuis la racine du projet :
  "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/dials/make_dials.py -- [options]
Options : --only impact,reject (seulement ces Dials) ; --no-render (pas d'aperçus) ; --no-blend (pas de .blend).

Produit, pour chaque Dial <id> :
  src/client/resources/assets/minepiece/models/dial/<id>.quads      maillage (px du modèle d'objet, 0..16)
  src/client/resources/assets/minepiece/textures/dial/<id>.png      texture 128 x 128
  src/client/resources/assets/minepiece/textures/dial/<id>_glow.png masque lumineux (énergie stockée)
  src/client/resources/assets/minepiece/dial/<id>.json              points d'attache (emission_point, direction...)
  src/client/resources/assets/minepiece/textures/item/<id>_dial.png icône d'inventaire 64 x 64 (rendu du modèle)
  tools/blender/dials/blend/<id>_dial.blend                         source modifiable : root, shell_body, shell_spiral,
                                                                    activation_point (+ os du même nom) et les vides
                                                                    energy_core, emission_point, grip_socket, particle_socket
  tools/dials/icons/<id>_dial_512.png                               icône source haute résolution
  tools/dials/preview/<id>_vues.png                                  face, dos, côté, 3/4, texture, tenu en main
  tools/dials/preview/planche_dials.png                              les douze côte à côte, même échelle
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.join(HERE, "..", "blackleg"))

import bpy  # noqa: E402
import numpy as np  # noqa: E402
from mathutils import Matrix, Vector  # noqa: E402

import dial_defs as D  # noqa: E402
import dial_geo as G  # noqa: E402
import dial_paint as PT  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
OUT_TOOLS = os.path.join(ROOT, "tools", "dials")
BLEND_DIR = os.path.join(HERE, "blend")
PREVIEW = os.path.join(OUT_TOOLS, "preview")
ICONS = os.path.join(OUT_TOOLS, "icons")
TMP = os.path.join(PREVIEW, "_tmp")
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
ONLY = None
for i, a in enumerate(ARGS):
    if a == "--only":
        ONLY = ARGS[i + 1].split(",")
RENDER = "--no-render" not in ARGS
BLEND = "--no-blend" not in ARGS
for d in (os.path.join(ASSETS, "models", "dial"), os.path.join(ASSETS, "textures", "dial"), os.path.join(ASSETS, "dial"),
          os.path.join(ASSETS, "textures", "item"), BLEND_DIR, PREVIEW, ICONS, TMP):
    os.makedirs(d, exist_ok=True)


# ============================================================================================ construction

def build(dial_id):
    spec = D.DIALS[dial_id]()
    shell = spec["shell"]
    shell.transform(spec["orient"])
    if spec.get("scale"):
        shell.transform((np.eye(3) * spec["scale"], (0, 0, 0)))
    shell.snap(spec.get("snap", 0.25))
    lo, hi = shell.bounds()
    center = (lo + hi) / 2.0
    size = hi - lo
    # prise en main : le dos du coquillage (côté +Y), à mi-hauteur
    shell.sockets["grip_socket"] = (float(center[0]), float(hi[1] - size[1] * 0.18), float(center[2] - size[2] * 0.08))
    shell.sockets["root"] = (float(center[0]), float(center[1]), float(center[2]))
    return spec, shell, center, size


def paint(spec, shell):
    cv = PT.Canvas(PT.SIZE)
    for s in shell.surfaces:
        cv.paint_surface(s, spec["paint"], spec)
    return cv.finish(spec["palette"], spec["glow"])


def save_png(arr_top_down, path):
    """arr : H x W x 4 (ligne 0 = haut) en 0..1."""
    h, w = arr_top_down.shape[:2]
    img = bpy.data.images.new(os.path.basename(path), w, h, alpha=True)
    img.pixels.foreach_set(np.ascontiguousarray(np.flipud(arr_top_down)).astype(np.float32).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def load_png(path):
    im = bpy.data.images.load(path, check_existing=False)
    w, h = im.size
    a = np.array(im.pixels[:], dtype=np.float32).reshape(h, w, 4)
    bpy.data.images.remove(im)
    return np.flipud(a)


def export_game(dial_id, shell, center, size, tex, glow):
    faces = shell.faces()
    n = G.write_quads(os.path.join(ASSETS, "models", "dial", dial_id + ".quads"), faces, center)
    save_png(tex, os.path.join(ASSETS, "textures", "dial", dial_id + ".png"))
    save_png(glow, os.path.join(ASSETS, "textures", "dial", dial_id + "_glow.png"))
    sock = {}
    for k, p in shell.sockets.items():
        sock[k] = [round(v, 3) for v in G.to_mc(p, center)]
    dirs = {k: [round(float(v[0]), 4), round(float(v[2]), 4), round(float(v[1]), 4)] for k, v in shell.dirs.items()}
    meta = {"comment": "GÉNÉRÉ par tools/blender/dials/make_dials.py (px du modèle d'objet, 0..16, y vers le haut, "
                       "avant = -z)", "id": dial_id, "quads": n,
            "size": [round(float(size[0]), 3), round(float(size[2]), 3), round(float(size[1]), 3)],
            "sockets": sock, "directions": dirs}
    with open(os.path.join(ASSETS, "dial", dial_id + ".json"), "w", encoding="utf-8") as fh:
        json.dump(meta, fh, ensure_ascii=False, indent=1)
    print(f"[dials] {dial_id} : {n} faces, taille {size.round(2)} px")
    return faces


# ============================================================================================ Blender

def clear():
    GLOW_NODES.clear()
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    for coll in (bpy.data.meshes, bpy.data.materials, bpy.data.images, bpy.data.armatures, bpy.data.cameras,
                 bpy.data.lights, bpy.data.actions):
        for b in list(coll):
            coll.remove(b)


def image_from(arr, name, path=None):
    h, w = arr.shape[:2]
    img = bpy.data.images.new(name, w, h, alpha=True)
    img.pixels.foreach_set(np.ascontiguousarray(np.flipud(arr)).astype(np.float32).ravel())
    if path:
        img.filepath_raw = path
        img.file_format = "PNG"
    img.pack()
    return img


def material(dial_id, tex_img, glow_img):
    mat = bpy.data.materials.new(dial_id + "_dial")
    try:
        mat.use_nodes = True
    except Exception:
        pass
    nt = mat.node_tree
    nodes, links = nt.nodes, nt.links
    bsdf = next((n for n in nodes if n.type == "BSDF_PRINCIPLED"), None)
    if bsdf is None:
        bsdf = nodes.new("ShaderNodeBsdfPrincipled")
        out = next(n for n in nodes if n.type == "OUTPUT_MATERIAL")
        links.new(bsdf.outputs[0], out.inputs[0])
    t = nodes.new("ShaderNodeTexImage")
    t.image = tex_img
    t.interpolation = "Closest"
    links.new(t.outputs["Color"], bsdf.inputs["Base Color"])
    g = nodes.new("ShaderNodeTexImage")
    g.image = glow_img
    g.interpolation = "Closest"
    g.location = (-300, -300)
    try:
        mul = nodes.new("ShaderNodeMath")
        mul.operation = "MULTIPLY"
        mul.inputs[1].default_value = 0.0
        links.new(g.outputs["Color"], bsdf.inputs["Emission Color"])
        links.new(g.outputs["Alpha"], mul.inputs[0])
        links.new(mul.outputs[0], bsdf.inputs["Emission Strength"])
        GLOW_NODES.append(mul)
    except Exception:
        pass
    bsdf.inputs["Roughness"].default_value = 0.8
    try:
        bsdf.inputs["Specular IOR Level"].default_value = 0.25
    except Exception:
        pass
    nodes.active = t
    return mat


def mesh_object(name, faces, mat, scale=1.0):
    verts, polys, uvs = [], [], []
    index = {}
    for _g, _p, corners in faces:
        poly = []
        for p, uv in corners:
            key = tuple(round(c, 5) for c in p)
            if key not in index:
                index[key] = len(verts)
                verts.append(tuple(c * scale for c in p))
            poly.append(index[key])
            uvs.append((uv[0], 1.0 - uv[1]))
        polys.append(poly)
    me = bpy.data.meshes.new(name)
    me.from_pydata(verts, [], polys)
    uvl = me.uv_layers.new(name="UVMap")
    for li, uv in enumerate(uvs):
        uvl.data[li].uv = uv
    me.materials.append(mat)
    me.update()
    ob = bpy.data.objects.new(name, me)
    bpy.context.scene.collection.objects.link(ob)
    return ob


def build_scene_dial(dial_id, shell, faces, tex, glow, scale=1.0, prefix=""):
    """Objets du Dial (px x scale) : root (vide) > shell_body, shell_spiral, activation_point + vides des points
    d'attache. Renvoie la racine."""
    timg = image_from(tex, prefix + dial_id + "_tex")
    gimg = image_from(glow, prefix + dial_id + "_glow")
    mat = material(prefix + dial_id, timg, gimg)
    root = bpy.data.objects.new(prefix + "root", None)
    root.empty_display_type = "PLAIN_AXES"
    root.empty_display_size = 1.0 * scale
    bpy.context.scene.collection.objects.link(root)
    groups = {}
    for f in faces:
        g = f[0] if f[0] in ("shell_spiral", "activation_point") else "shell_body"
        groups.setdefault(g, []).append(f)
    for g, fl in groups.items():
        ob = mesh_object(prefix + g, fl, mat, scale)
        ob.parent = root
    for k in ("energy_core", "emission_point", "grip_socket", "particle_socket"):
        p = shell.sockets.get(k)
        if p is None:
            continue
        e = bpy.data.objects.new(prefix + k, None)
        e.empty_display_type = "SINGLE_ARROW" if k == "emission_point" else "SPHERE"
        e.empty_display_size = 0.6 * scale
        e.location = Vector(p) * scale
        if k == "emission_point" and k in shell.dirs:
            d = Vector(shell.dirs[k])
            e.rotation_euler = d.to_track_quat("Z", "Y").to_euler()
        bpy.context.scene.collection.objects.link(e)
        e.parent = root
    return root


def build_armature(shell, name="dial_rig"):
    """Os nommés comme les groupes : root > shell_body > shell_spiral, activation_point ; energy_core, emission_point,
    grip_socket, particle_socket (têtes sur les points d'attache) : pour animer le Dial (vibrations) dans Blender."""
    arm = bpy.data.armatures.new(name)
    ob = bpy.data.objects.new(name, arm)
    bpy.context.scene.collection.objects.link(ob)
    bpy.context.view_layer.objects.active = ob
    bpy.ops.object.mode_set(mode="EDIT")
    root_p = Vector(shell.sockets["root"])
    bones = {}

    def bone(n, head, parent=None, tail_off=(0, 0, 1.0)):
        b = arm.edit_bones.new(n)
        b.head = Vector(head)
        b.tail = Vector(head) + Vector(tail_off)
        if parent:
            b.parent = bones[parent]
        bones[n] = b
        return b

    bone("root", root_p - Vector((0, 0, 3)))
    bone("shell_body", root_p, "root")
    bone("shell_spiral", shell.sockets.get("energy_core", root_p), "shell_body")
    bone("activation_point", shell.sockets["activation_point"], "shell_body")
    for k in ("energy_core", "emission_point", "grip_socket", "particle_socket"):
        if k in shell.sockets:
            d = shell.dirs.get(k, (0, 0, 1))
            bone(k, shell.sockets[k], "shell_body", tuple(0.8 * v for v in d))
    bpy.ops.object.mode_set(mode="OBJECT")
    return ob


def setup_render():
    """EEVEE : soleil (haut, avant gauche) + lumière d'ambiance claire, comme l'éclairage des objets en jeu ; la
    lumière du masque (énergie stockée) n'est allumée que pour la vue « chargé » (GLOW_NODES)."""
    sc = bpy.context.scene
    for eng in ("BLENDER_EEVEE", "BLENDER_EEVEE_NEXT"):
        try:
            sc.render.engine = eng
            break
        except Exception:
            continue
    sc.view_settings.view_transform = "Standard"
    sc.view_settings.look = "None"
    sc.render.film_transparent = True
    sc.render.resolution_percentage = 100
    sc.render.filter_size = 0.6
    if not sc.world:
        sc.world = bpy.data.worlds.new("w")
    w = sc.world
    try:
        w.use_nodes = True
    except Exception:
        pass
    bg = next((n for n in w.node_tree.nodes if n.type == "BACKGROUND"), None)
    if bg:
        bg.inputs["Color"].default_value = (0.78, 0.80, 0.84, 1.0)
        bg.inputs["Strength"].default_value = 0.7
    sun_d = bpy.data.lights.new("sun", "SUN")
    sun_d.energy = 2.5
    try:
        sun_d.angle = math.radians(8)
    except Exception:
        pass
    sun = bpy.data.objects.new("sun", sun_d)
    sun.rotation_euler = (math.radians(42), math.radians(-28), math.radians(-35))
    sc.collection.objects.link(sun)
    return sc


GLOW_NODES = []


def set_glow(on):
    for n in GLOW_NODES:
        try:
            n.inputs[1].default_value = 2.2 if on else 0.0
        except Exception:
            pass


def camera(name, loc, target, ortho):
    cd = bpy.data.cameras.new(name)
    cd.type = "ORTHO"
    cd.ortho_scale = ortho
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = Vector(loc)
    d = Vector(target) - cam.location
    cam.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()
    return cam


def render(cam, path, w, h, transparent=True):
    sc = bpy.context.scene
    sc.camera = cam
    sc.render.film_transparent = transparent
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


VIEWS = {
    "face": (0.0, -1.0, 0.0),
    "dos": (0.0, 1.0, 0.0),
    "cote": (1.0, 0.0, 0.0),
    "34": (-0.9, -1.0, 0.75),
}


def tile_bg(arr, color=(0.86, 0.88, 0.9)):
    out = arr.copy()
    a = out[..., 3:4]
    out[..., :3] = out[..., :3] * a + np.array(color) * (1 - a)
    out[..., 3] = 1.0
    return out


def label(arr, text_rows):
    return arr


def upscale(arr, k):
    return np.repeat(np.repeat(arr, k, axis=0), k, axis=1)


def write_sheet(tiles, path, cols):
    h = max(t.shape[0] for t in tiles)
    w = max(t.shape[1] for t in tiles)
    rows = (len(tiles) + cols - 1) // cols
    out = np.ones((rows * h, cols * w, 4))
    out[..., :3] = 0.95
    for i, t in enumerate(tiles):
        r, c = divmod(i, cols)
        out[r * h:r * h + t.shape[0], c * w:c * w + t.shape[1]] = t
    save_png(out, path)


def render_views(dial_id, root, tex, glow, ortho, tile=256, view=None):
    tiles = []
    vv = dict(VIEWS)
    if view:
        vv["34"] = view
    for k, d in list(vv.items()) + [("charge", vv["34"])]:
        dv = Vector(d).normalized()
        cam = camera("cam_" + k, dv * 40.0, (0, 0, 0), ortho)
        p = os.path.join(TMP, f"{dial_id}_{k}.png")
        set_glow(k == "charge")
        render(cam, p, tile, tile)
        tiles.append(tile_bg(load_png(p), (0.16, 0.18, 0.24) if k == "charge" else (0.86, 0.88, 0.9)))
    set_glow(False)
    # texture et masque lumineux, agrandis (pixels nets)
    tx = upscale(tex, 2)
    gl = glow.copy()
    gl_rgb = gl[..., :3] * gl[..., 3:4] + np.array([0.08, 0.08, 0.1]) * (1 - gl[..., 3:4])
    gl = np.dstack([gl_rgb, np.ones(gl.shape[:2])])
    t2 = np.ones((tile, tile, 4))
    t2[:128, :128] = tex
    t2[:128, 128:] = gl
    t2[128:, :128] = upscale(tex[32:96, 32:96], 2)
    t2[128:, 128:] = upscale(gl[32:96, 32:96], 2)
    tiles.append(t2)
    return tiles


# ============================================================================================ icône

def make_icon(dial_id, ortho, view=None):
    v = Vector(view or (-0.9, -1.0, 0.62)).normalized()
    cam = camera("cam_icon", v * 40.0, (0, 0, 0), ortho * 0.92)
    p = os.path.join(ICONS, f"{dial_id}_dial_512.png")
    sc = bpy.context.scene
    old = sc.display.shading.light
    render(cam, p, 512, 512)
    src = load_png(p)
    # réduction 512 -> 64 : moyenne pondérée par l'alpha, puis contour sombre d'un pixel (comme les fruits)
    k = 8
    a = src[..., 3]
    rgbp = src[..., :3] * a[..., None]
    A = a.reshape(64, k, 64, k).mean(axis=(1, 3))
    C = rgbp.reshape(64, k, 64, k, 3).sum(axis=(1, 3)) / np.maximum(1e-6, a.reshape(64, k, 64, k).sum(axis=(1, 3)))[..., None]
    A = np.where(A > 0.45, 1.0, np.where(A > 0.12, A, 0.0))
    icon = np.dstack([C, A])
    solid = A > 0.5
    edge = np.zeros_like(solid)
    edge[1:, :] |= solid[:-1, :]
    edge[:-1, :] |= solid[1:, :]
    edge[:, 1:] |= solid[:, :-1]
    edge[:, :-1] |= solid[:, 1:]
    edge &= ~solid
    # contour : teinte sombre de la couleur voisine
    neigh = np.zeros((64, 64, 3))
    cnt = np.zeros((64, 64, 1))
    for dy, dx in ((1, 0), (-1, 0), (0, 1), (0, -1)):
        sh = np.roll(np.roll(C * solid[..., None], dy, axis=0), dx, axis=1)
        sm = np.roll(np.roll(solid, dy, axis=0), dx, axis=1)[..., None]
        neigh += sh
        cnt += sm
    neigh = neigh / np.maximum(1, cnt)
    out = icon.copy()
    out[edge, :3] = neigh[edge] * 0.32
    out[edge, 3] = 1.0
    out[(~solid) & (~edge), 3] = 0.0
    save_png(out, os.path.join(ASSETS, "textures", "item", f"{dial_id}_dial.png"))
    return out


# ============================================================================================ tenu en main

HELD_SCALE = 0.55   # taille en main : comme le rendu en jeu (display « thirdperson »)
HAND_PITCH = float(os.environ.get("DIAL_HAND_PITCH", "75"))


def hand_preview(dial_id, shell, faces, tex, glow, tile=256):
    """Personnage Minecraft (rig articulé de la Jambe Noire, skin de Steve) qui présente le Dial devant lui, ouverture
    vers l'avant (le Dial est accroché à l'os hand.R)."""
    import dj_pose as P
    import dj_rig as R
    skin = os.path.join(OUT_TOOLS, "steve.png")
    rig = R.build_armature("preview_rig")
    R.build_body(rig, skin, slim=False, name="preview_body")
    p = P.pose(P.neutral(),
               chest=(0, -12, 0), head=(-6, 10, 0),
               arm_R=P.arm(dir=(0.05, 0.05, 1.0), elbow=18, twist=0, hand=(HAND_PITCH, 0, 0)),
               arm_L=P.arm(dir=(0.3, -1.0, 0.1), elbow=12))
    P.apply_pose(rig, p)
    bpy.context.view_layer.update()
    pb = rig.pose.bones["hand.R"]
    M_pose = rig.matrix_world @ pb.matrix
    M_rest = rig.matrix_world @ rig.data.bones["hand.R"].matrix_local
    # paume au repos (repère modèle MC : bras droit x -8..-4, bas y = 12, avant z = -2)
    palm_rest = R.mc_to_bl((-6.0, 10.6, -2.6))
    grip = Vector(shell.sockets["grip_socket"])
    D_rest = Matrix.Translation(palm_rest) @ Matrix.Scale(HELD_SCALE / 16.0, 4) @ Matrix.Translation(-grip)
    hidden = [o for o in bpy.data.objects if not o.name.startswith(("preview_", "sun"))]
    for o in hidden:
        o.hide_render = True
    root = build_scene_dial(dial_id, shell, faces, tex, glow, scale=1.0, prefix="held_")
    root.matrix_world = M_pose @ M_rest.inverted() @ D_rest
    bpy.context.view_layer.update()
    target = (M_pose @ M_rest.inverted() @ Vector((palm_rest.x, palm_rest.y, palm_rest.z))).copy()
    cam = camera("cam_hand", target + Vector((-1.6, -2.2, 0.9)), target + Vector((0.12, 0, -0.1)), 1.25)
    pth = os.path.join(TMP, f"{dial_id}_main.png")
    render(cam, pth, tile, tile)
    t = tile_bg(load_png(pth), (0.62, 0.74, 0.86))
    for o in list(bpy.data.objects):
        if o.name.startswith(("held_", "preview_", "cam_hand")):
            bpy.data.objects.remove(o, do_unlink=True)
    for o in hidden:
        try:
            o.hide_render = False
        except ReferenceError:
            pass
    return t


# ============================================================================================ principal

def main():
    ids = ONLY or D.ORDER
    board = []
    ortho = 15.0
    for dial_id in ids:
        clear()
        sc = setup_render()
        spec, shell, center, size = build(dial_id)
        tex, glow = paint(spec, shell)
        faces = export_game(dial_id, shell, center, size, tex, glow)
        # le Dial centré sur l'origine (px) pour les vues et le .blend
        shell.transform((np.eye(3), -center))
        faces = shell.faces()
        root = build_scene_dial(dial_id, shell, faces, tex, glow)
        if BLEND:
            rig = build_armature(shell)
            rig.parent = root
            bpy.ops.wm.save_as_mainfile(filepath=os.path.join(BLEND_DIR, f"{dial_id}_dial.blend"), copy=True)
            bpy.data.objects.remove(rig, do_unlink=True)
        if RENDER:
            tiles = render_views(dial_id, root, tex, glow, ortho, view=spec.get("view"))
            make_icon(dial_id, max(size) * 1.25, spec.get("view"))
            try:
                tiles.append(hand_preview(dial_id, shell, faces, tex, glow))
            except Exception as e:  # noqa: BLE001
                print("[dials] aperçu en main impossible :", e)
            write_sheet(tiles, os.path.join(PREVIEW, f"{dial_id}_vues.png"), 6)
            board.append(tiles[3])
    if RENDER and len(board) > 1:
        write_sheet(board, os.path.join(PREVIEW, "planche_dials.png"), 6)
    print("[dials] terminé :", ", ".join(ids))


main()
