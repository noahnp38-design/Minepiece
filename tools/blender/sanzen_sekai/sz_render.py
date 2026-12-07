"""Rendus de validation du Sanzen Sekai (Workbench, textures du joueur et des vrais sabres) : images clés vues par la
caméra de la cinématique et par deux caméras témoins (3/4 face et profil) qui suivent la course, trajectoires des
pointes, planche, et film de la caméra (playblast)."""
import math
import os

import bpy
import numpy as np
from mathutils import Vector

import sz_rig as R
import sz_camera as C
import sword_preview as rs

PICKS = [30, 60, 100, 130, 162, 180]


def _img_mat(name, rgba):
    img = bpy.data.images.new(name + "_img", 4, 4, alpha=True)
    img.pixels.foreach_set(np.tile(np.array(rgba, dtype=np.float32), 16))
    mat = bpy.data.materials.new(name)
    mat.use_nodes = True
    nt = mat.node_tree
    tx = nt.nodes.new("ShaderNodeTexImage")
    tx.image = img
    tx.interpolation = "Closest"
    nt.links.new(tx.outputs["Color"], nt.nodes["Principled BSDF"].inputs["Base Color"])
    return mat


def ground():
    if "sol_sanzen" in bpy.data.objects:
        return
    n = 64
    img = bpy.data.images.new("sol_damier", n, n)
    px = np.zeros((n, n, 4), dtype=np.float32)
    yy, xx = np.mgrid[0:n, 0:n]
    chk = ((xx // 8 + yy // 8) % 2).astype(np.float32)
    px[..., 0] = 0.40 + 0.06 * chk
    px[..., 1] = 0.47 + 0.06 * chk
    px[..., 2] = 0.30 + 0.04 * chk
    px[..., 3] = 1
    img.pixels.foreach_set(px.ravel())
    bpy.ops.mesh.primitive_plane_add(size=1, location=(0, -6.0, 0))
    g = bpy.context.active_object
    g.name = "sol_sanzen"
    g.scale = (8, 22, 1)
    mat = bpy.data.materials.new("sol_mat")
    mat.use_nodes = True
    tx = mat.node_tree.nodes.new("ShaderNodeTexImage")
    tx.image = img
    tx.interpolation = "Closest"
    mat.node_tree.links.new(tx.outputs["Color"], mat.node_tree.nodes["Principled BSDF"].inputs["Base Color"])
    g.data.materials.append(mat)
    for poly in g.data.polygons:
        for li in poly.loop_indices:
            uv = g.data.uv_layers[0].data[li].uv
            uv.x *= 8
            uv.y *= 22


def tip_paths(blades, frame, back=8, sub=4):
    """Rubans fins qui suivent les pointes sur les dernières images (aide visuelle seulement)."""
    for o in [o for o in bpy.data.objects if o.name.startswith("trace_")]:
        bpy.data.objects.remove(o, do_unlink=True)
    cols = [(0.95, 0.97, 1.0, 1), (0.75, 0.88, 1.0, 1), (1.0, 0.92, 0.6, 1)]
    root = bpy.data.objects[R.ARM].pose.bones["root"].head.copy()
    for k in range(3):
        verts, faces = [], []
        f0 = max(0, frame - back)
        pts = []
        for f in range(f0, frame):
            for s in range(sub):
                u = s / sub
                b0, t0 = blades[f][k]
                b1, t1 = blades[f + 1][k]
                pts.append(((b0 + (b1 - b0) * u), (t0 + (t1 - t0) * u)))
        pts.append(tuple(blades[frame][k]))
        for i, (b, t) in enumerate(pts):
            w = i / max(1, len(pts) - 1)
            mid = t + (b - t) * (0.04 + 0.12 * w)
            verts += [R.bl(t) + root, R.bl(mid) + root]
            if i:
                j = 2 * i
                faces.append((j - 2, j - 1, j + 1, j))
        me = bpy.data.meshes.new("trace_%d" % k)
        me.from_pydata([tuple(v) for v in verts], [], faces)
        ob = bpy.data.objects.new("trace_%d" % k, me)
        bpy.context.scene.collection.objects.link(ob)
        ob.data.materials.append(_img_mat("trace_mat_%d" % k, cols[k]))


def witness(sc, arm, name, rel_pos, rel_tgt, lens=35):
    cam = bpy.data.objects.get(name)
    if cam is None:
        cd = bpy.data.cameras.new(name)
        cam = bpy.data.objects.new(name, cd)
        sc.collection.objects.link(cam)
    cam.data.lens = lens
    root = arm.matrix_world @ arm.pose.bones["root"].head
    p = root + C.char_to_bl(rel_pos)
    cam.location = p
    rs.look_at(cam, root + C.char_to_bl(rel_tgt))
    return cam


def validation(sc, arm, cam, blades, out):
    ground()
    sc.display.shading.light = "STUDIO"
    os.makedirs(out, exist_ok=True)
    rows = {"cine": [], "face": [], "profil": []}
    for f in PICKS:
        sc.frame_set(f)
        tip_paths(blades, f)
        p = os.path.join(out, "cine_%03d.png" % f)
        rs.render(sc, cam, p, 640, 360)
        rows["cine"].append(p)
        w1 = witness(sc, arm, "temoin_face", (-2.2, 1.3, 3.0), (0, 1.0, 0.3), 30)
        p = os.path.join(out, "face_%03d.png" % f)
        rs.render(sc, w1, p, 360, 360)
        rows["face"].append(p)
        w2 = witness(sc, arm, "temoin_profil", (-4.2, 1.1, 0.4), (0, 1.0, 0.4), 30)
        p = os.path.join(out, "profil_%03d.png" % f)
        rs.render(sc, w2, p, 360, 360)
        rows["profil"].append(p)
    for o in [o for o in bpy.data.objects if o.name.startswith("trace_")]:
        bpy.data.objects.remove(o, do_unlink=True)
    sheets = []
    for k, paths in rows.items():
        sp = os.path.join(out, "planche_%s.png" % k)
        rs.sheet(paths, sp)
        sheets.append(sp)
    return sheets


def playblast(sc, cam, out, w=640, h=360):
    sc.camera = cam
    sc.render.resolution_x, sc.render.resolution_y = w, h
    sc.frame_start, sc.frame_end = 0, 210
    path = os.path.join(out, "film_camera_")
    ok = False
    try:
        st = sc.render.image_settings
        if hasattr(st, "media_type"):
            st.media_type = "VIDEO"
        st.file_format = "FFMPEG"
        sc.render.ffmpeg.format = "MPEG4"
        sc.render.ffmpeg.codec = "H264"
        sc.render.ffmpeg.constant_rate_factor = "HIGH"
        sc.render.filepath = path
        bpy.ops.render.render(animation=True)
        ok = True
    except Exception as e:
        print("film : FFMPEG indisponible (%s), images PNG" % e)
    if not ok:
        st = sc.render.image_settings
        if hasattr(st, "media_type"):
            st.media_type = "IMAGE"
        st.file_format = "PNG"
        sc.render.filepath = os.path.join(out, "film", "f_")
        bpy.ops.render.render(animation=True)
    return path
