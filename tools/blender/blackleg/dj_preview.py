"""Jambe Noire : scène d'aperçu Blender (Workbench, skin texturé, sol quadrillé d'un bloc, ombres), planches d'images
clés et vidéos des animations. Ce sont des rendus Blender du vrai squelette, pas des captures du jeu."""
import os

import bpy
import numpy as np
from mathutils import Vector


def clear_scene():
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o, do_unlink=True)


def setup_scene(fps=60):
    sc = bpy.context.scene
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_backface_culling = False
    sh.show_shadows = True
    sh.shadow_intensity = 0.45
    try:
        sh.show_cavity = False
    except Exception:
        pass
    sc.display.light_direction = (0.45, -0.35, 0.82)
    sc.view_settings.view_transform = "Standard"
    sc.render.film_transparent = False
    world = sc.world or bpy.data.worlds.new("w")
    sc.world = world
    world.color = (0.42, 0.58, 0.78)
    sc.render.resolution_percentage = 100
    sc.render.fps = fps
    ground(sc)
    return sc


def ground(sc, size=48):
    """Sol : damier d'un bloc (repère d'échelle et de glissement des pieds)."""
    n = 16
    px = np.zeros((size * n, size * n, 4), dtype=np.float32)
    for j in range(size):
        for i in range(size):
            c = (0.36, 0.55, 0.30) if (i + j) % 2 == 0 else (0.32, 0.50, 0.27)
            px[j * n:(j + 1) * n, i * n:(i + 1) * n, :3] = c
    px[:, :, 3] = 1.0
    px[::n, :, :3] *= 0.75
    px[:, ::n, :3] *= 0.75
    img = bpy.data.images.new("dj_ground", size * n, size * n)
    img.pixels.foreach_set(px.ravel())
    mat = bpy.data.materials.new("dj_ground")
    mat.use_nodes = True
    tex = mat.node_tree.nodes.new("ShaderNodeTexImage")
    tex.image = img
    tex.interpolation = "Closest"
    bsdf = mat.node_tree.nodes.get("Principled BSDF")
    mat.node_tree.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    me = bpy.data.meshes.new("dj_ground")
    h = size / 2
    me.from_pydata([(-h, -h, 0), (h, -h, 0), (h, h, 0), (-h, h, 0)], [], [(0, 1, 2, 3)])
    uv = me.uv_layers.new(name="UV")
    for li, (u, v) in zip(range(4), ((0, 0), (1, 0), (1, 1), (0, 1))):
        uv.data[li].uv = (u, v)
    me.materials.append(mat)
    ob = bpy.data.objects.new("dj_ground", me)
    sc.collection.objects.link(ob)
    return ob


def look_at(obj, target):
    d = Vector(target) - obj.location
    obj.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def camera(name, loc, target, lens=50):
    cd = bpy.data.cameras.new(name)
    cd.lens = lens
    cd.sensor_fit = "VERTICAL"
    cd.sensor_height = 24
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    look_at(cam, target)
    return cam


# vues : 3/4 avant gauche du perso (il regarde vers -Y, sa gauche est +X), profil gauche, face, 3/4 arrière droit
VIEWS = {
    "34": ((3.1, -4.6, 1.55), (0.0, 0.0, 0.95)),
    "profil": ((5.4, 0.0, 1.2), (0.0, 0.0, 0.95)),
    "face": ((0.0, -5.4, 1.2), (0.0, 0.0, 0.95)),
    "dos34": ((-3.4, 4.3, 1.6), (0.0, 0.0, 0.95)),
}


def make_cameras(lens=40):
    return {k: camera("cam_" + k, v[0], v[1], lens) for k, v in VIEWS.items()}


def render_png(sc, cam, path, w, h):
    sc.camera = cam
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.image_settings.media_type = "IMAGE"
    sc.render.image_settings.file_format = "PNG"
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


def load_rgba(path):
    im = bpy.data.images.load(path, check_existing=False)
    w, h = im.size
    a = np.array(im.pixels[:], dtype=np.float32).reshape(h, w, 4)
    bpy.data.images.remove(im)
    return a


def write_rgba(arr_bottom_up, out):
    hh, ww = arr_bottom_up.shape[:2]
    img = bpy.data.images.new(os.path.basename(out), ww, hh, alpha=True)
    img.pixels.foreach_set(np.ascontiguousarray(arr_bottom_up).ravel())
    img.filepath_raw = out
    img.file_format = "PNG"
    img.save()
    bpy.data.images.remove(img)


def grid(paths, cols, out, gap=4):
    """Planche : images en grille (lignes du haut vers le bas), séparées d'un filet sombre."""
    imgs = [load_rgba(p) for p in paths]
    h, w = imgs[0].shape[:2]
    rows = (len(imgs) + cols - 1) // cols
    H, W = rows * h + (rows - 1) * gap, cols * w + (cols - 1) * gap
    sheet = np.zeros((H, W, 4), dtype=np.float32)
    sheet[..., 3] = 1.0
    sheet[..., :3] = 0.12
    for i, a in enumerate(imgs):
        r, c = divmod(i, cols)
        y0 = H - (r + 1) * h - r * gap          # pixels Blender : ligne 0 en bas
        x0 = c * (w + gap)
        sheet[y0:y0 + h, x0:x0 + w] = a
    write_rgba(sheet, out)


def frame_label(sc, cam, text, w, h):
    """Texte collé devant la caméra, en bas à gauche de l'image (image et temps)."""
    name = "dj_label_" + cam.name
    ob = bpy.data.objects.get(name)
    if ob is None:
        cu = bpy.data.curves.new(name, "FONT")
        ob = bpy.data.objects.new(name, cu)
        sc.collection.objects.link(ob)
        mat = bpy.data.materials.new(name)
        mat.diffuse_color = (1, 1, 1, 1)
        cu.materials.append(mat)
        ob.parent = cam
        ob.color = (1, 1, 1, 1)
    half_h = 0.5 * (cam.data.sensor_height / 2) / cam.data.lens
    half_w = half_h * w / h
    ob.data.size = half_h * 0.13
    ob.location = (-half_w + half_h * 0.05, -half_h + half_h * 0.05, -0.5)
    ob.data.body = text
    # bandeau sombre derrière le texte (lisible sur le ciel comme sur le sol)
    bname = "dj_label_bg_" + cam.name
    bg = bpy.data.objects.get(bname)
    if bg is None:
        me = bpy.data.meshes.new(bname)
        me.from_pydata([(0, 0, 0), (1, 0, 0), (1, 1, 0), (0, 1, 0)], [], [(0, 1, 2, 3)])
        bg = bpy.data.objects.new(bname, me)
        sc.collection.objects.link(bg)
        mat = bpy.data.materials.new(bname)
        mat.diffuse_color = (0.05, 0.05, 0.06, 1)
        me.materials.append(mat)
        bg.parent = cam
    bg.location = (-half_w, -half_h, -0.501)
    bg.scale = (2 * half_w, half_h * 0.2, 1)
    for o in sc.objects:
        if o.name.startswith("dj_label_"):
            o.hide_render = o not in (ob, bg)
    return ob


def render_video(sc, cam, path, start, end, w, h):
    sc.camera = cam
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.frame_start, sc.frame_end = start, end
    im = sc.render.image_settings
    im.media_type = "VIDEO"
    im.file_format = "FFMPEG"
    sc.render.ffmpeg.format = "MPEG4"
    sc.render.ffmpeg.codec = "H264"
    sc.render.ffmpeg.constant_rate_factor = "HIGH"
    sc.render.filepath = path
    bpy.ops.render.render(animation=True)
    im.media_type = "IMAGE"
    im.file_format = "PNG"
