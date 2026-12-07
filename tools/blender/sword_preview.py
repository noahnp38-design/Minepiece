"""Aperçus Blender des épéistes : joueur cubique texturé, scène Workbench, caméras, planches.
(Fonctions reprises de make_roger_skin.py, qui ne peut pas être importé : il se relance à l'import.)"""
import os

import bpy
import numpy as np
from mathutils import Matrix, Vector

import mcentity as me

class GCube(me.Cube):
    """Cube dont la géométrie est gonflée de « grow » de chaque côté mais dont les UV restent ceux de la taille de base
    (CubeDeformation de Minecraft)."""

    def __init__(self, name, origin, size, tex, grow=0.0):
        super().__init__(name, origin, size, None)
        self.tex = tex
        self.grow = grow


def build_object(parts, tex_w, tex_h, tex_path, name, pose):
    """parts : liste de (nom, pivot, rotation, cubes, parent) ; le parent doit précéder l'enfant."""
    verts, faces, uvs = [], [], []
    mats = {}
    for pname, pivot, rot, cubes, parent in parts:
        r = pose.get(pname, rot)
        L = (mats[parent] if parent else Matrix.Identity(4)) @ Matrix.Translation(Vector(pivot)) @ me._rot(*r)
        mats[pname] = L
        for c in cubes:
            g = c.grow
            big = me.Cube(c.name, tuple(v - g for v in c.origin), tuple(v + 2 * g for v in c.size), None)
            big.tex = c.tex
            geo_uv = me.face_geometry(c)
            geo_xyz = me.face_geometry(big)
            ctr = Vector(big.origin) + Vector(big.size) / 2
            for face in me.FACES:
                vs = geo_xyz[face][0]
                u1, v1, u2, v2 = geo_uv[face][1]
                quad = list(zip(vs, ((u2, v1), (u1, v1), (u1, v2), (u2, v2))))
                p = [Vector(q[0]) for q in quad]
                n = (p[1] - p[0]).cross(p[2] - p[0])
                fc = sum(p, Vector()) / 4
                if n.dot(fc - ctr) < 0:
                    quad.reverse()
                idx = []
                for q, (u, v) in quad:
                    verts.append(L @ Vector(q))
                    uvs.append((u / tex_w, 1.0 - v / tex_h))
                    idx.append(len(verts) - 1)
                faces.append(idx)
    base = me.MODEL_TO_BL
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(base @ v) for v in verts], [], faces)
    uvl = mesh.uv_layers.new(name="UV")
    for poly in mesh.polygons:
        for li in poly.loop_indices:
            uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    mesh.update()
    obj = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(obj)
    mat = bpy.data.materials.new(name + "_mat")
    mat.use_nodes = True
    nt = mat.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = bpy.data.images.load(tex_path, check_existing=False)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    for attr, val in (("blend_method", "CLIP"), ("surface_render_method", "DITHERED")):
        if hasattr(mat, attr):
            try:
                setattr(mat, attr, val)
            except Exception:
                pass
    obj.data.materials.append(mat)
    return obj


def look_at(obj, target):
    d = Vector(target) - obj.location
    obj.rotation_euler = d.to_track_quat("-Z", "Y").to_euler()


def setup_scene():
    sc = bpy.context.scene
    for o in list(bpy.data.objects):
        bpy.data.objects.remove(o, do_unlink=True)
    sc.render.engine = "BLENDER_WORKBENCH"
    sh = sc.display.shading
    sh.light = "STUDIO"
    sh.color_type = "TEXTURE"
    sh.show_backface_culling = False
    try:
        sh.show_cavity = False
    except Exception:
        pass
    sc.view_settings.view_transform = "Standard"
    sc.render.film_transparent = False
    world = bpy.data.worlds.new("w") if not sc.world else sc.world
    sc.world = world
    world.color = (0.36, 0.52, 0.72)
    sc.render.resolution_percentage = 100
    return sc


def render(sc, cam, path, w, h):
    sc.camera = cam
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.render.filepath = path
    bpy.ops.render.render(write_still=True)


def camera(name, loc, target, ortho=None, lens=50):
    cd = bpy.data.cameras.new(name)
    if ortho:
        cd.type = "ORTHO"
        cd.ortho_scale = ortho
    else:
        cd.lens = lens
    cam = bpy.data.objects.new(name, cd)
    bpy.context.scene.collection.objects.link(cam)
    cam.location = loc
    look_at(cam, target)
    return cam


def load_rgba(path):
    im = bpy.data.images.load(path, check_existing=False)
    w, h = im.size
    return np.array(im.pixels[:], dtype=np.float32).reshape(h, w, 4)


def write_rgba(arr_bottom_up, out):
    hh, ww = arr_bottom_up.shape[:2]
    img = bpy.data.images.new(os.path.basename(out), ww, hh, alpha=True)
    img.pixels.foreach_set(np.ascontiguousarray(arr_bottom_up).ravel())
    img.filepath_raw = out
    img.file_format = "PNG"
    img.save()


def sheet(paths, out):
    imgs = [load_rgba(p) for p in paths]
    H = max(a.shape[0] for a in imgs)
    row = np.concatenate([np.pad(a, ((H - a.shape[0], 0), (0, 0), (0, 0)), constant_values=0) for a in imgs], axis=1)
    write_rgba(row, out)


