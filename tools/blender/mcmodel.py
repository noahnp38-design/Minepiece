"""Outils Blender <-> modèles JSON Minecraft (MinePiece).

- Element / paint_and_export : décrire des cubes en unités Minecraft (0-16), peindre la texture
  pixel par pixel à partir de fonctions, empaqueter les faces dans une texture et écrire le JSON.
- import_json : recréer un modèle JSON (avec ses UV et sa texture) dans Blender pour le rendu.

Conventions UV identiques à Minecraft / Blockbench (u1 = côté gauche de la face vue de l'extérieur).
"""
import json
import math
import os

import bpy
import numpy as np
from mathutils import Matrix, Vector

FACE_NAMES = ("north", "south", "east", "west", "up", "down")
# face -> (axe u, sens u), (axe v, sens v), (axe fixe, côté)  ; "hi" = part de la valeur max
FACE_AXES = {
    "north": ((0, "hi"), (1, "hi"), (2, 0)),
    "south": ((0, "lo"), (1, "hi"), (2, 1)),
    "east": ((2, "hi"), (1, "hi"), (0, 1)),
    "west": ((2, "lo"), (1, "hi"), (0, 0)),
    "up": ((0, "lo"), (2, "lo"), (1, 1)),
    "down": ((0, "lo"), (2, "hi"), (1, 0)),
}


def rgb(h, a=1.0):
    return ((h >> 16 & 255) / 255.0, (h >> 8 & 255) / 255.0, (h & 255) / 255.0, a)


class Element:
    def __init__(self, frm, to, paint, angle_z=0.0, origin=None, faces=FACE_NAMES, name=""):
        self.frm = [float(v) for v in frm]
        self.to = [float(v) for v in to]
        self.size = [self.to[k] - self.frm[k] for k in range(3)]
        self.paint = paint
        self.angle_z = angle_z
        self.origin = origin or [(self.frm[k] + self.to[k]) / 2 for k in range(3)]
        self.faces = faces
        self.name = name
        self.uv = {}


def _face_px(el, face, ppu):
    (ua, _), (va, _), _ = FACE_AXES[face]
    return max(1, round(el.size[ua] * ppu)), max(1, round(el.size[va] * ppu))


def _local_point(el, face, i, j, w, h):
    (ua, ud), (va, vd), (fa, fs) = FACE_AXES[face]
    p = [0.0, 0.0, 0.0]
    tu = (i + 0.5) / w * el.size[ua]
    tv = (j + 0.5) / h * el.size[va]
    p[ua] = el.size[ua] - tu if ud == "hi" else tu
    p[va] = el.size[va] - tv if vd == "hi" else tv
    p[fa] = el.size[fa] * fs
    return p


def paint_and_export(elements, tex_size, ppu, tex_png, json_path, tex_ref, display=None):
    """Empaquette chaque face dans la texture, la peint, enregistre le PNG et le JSON."""
    for el in elements:   # Minecraft refuse tout le modèle si un cube sort de [-16, 32]
        for v in el.frm + el.to:
            if v < -16 - 1e-6 or v > 32 + 1e-6:
                raise ValueError(f"Cube '{el.name}' hors des limites Minecraft [-16, 32] : {el.frm} -> {el.to}")
    jobs = []
    for el in elements:
        for f in el.faces:
            w, h = _face_px(el, f, ppu)
            jobs.append((h, w, el, f))
    jobs.sort(key=lambda t: (-t[0], -t[1]))
    x = y = shelf = 0
    arr = np.zeros((tex_size, tex_size, 4), dtype=np.float32)
    for h, w, el, f in jobs:
        if x + w > tex_size:
            x, y, shelf = 0, y + shelf, 0
        if y + h > tex_size:
            raise RuntimeError("Texture trop petite pour toutes les faces")
        for j in range(h):
            for i in range(w):
                lp = _local_point(el, f, i, j, w, h)
                wp = [el.frm[k] + lp[k] for k in range(3)]
                arr[y + j, x + i] = rgb(el.paint(f, lp, wp, i, j, w, h))
        s = 16.0 / tex_size
        el.uv[f] = [x * s, y * s, (x + w) * s, (y + h) * s]
        x += w
        shelf = max(shelf, h)

    img = bpy.data.images.new(os.path.basename(tex_png), tex_size, tex_size, alpha=True)
    img.pixels.foreach_set(np.flipud(arr).ravel())
    img.filepath_raw = tex_png
    img.file_format = "PNG"
    img.save()

    r = lambda v: round(v, 4)
    out_el = []
    for el in elements:
        e = {"from": [r(v) for v in el.frm], "to": [r(v) for v in el.to]}
        if abs(el.angle_z) > 1e-6:
            e["rotation"] = {"origin": [r(v) for v in el.origin], "x": 0, "y": 0, "z": r(el.angle_z)}
        e["faces"] = {f: {"uv": [r(v) for v in el.uv[f]], "texture": "#0"} for f in el.faces}
        out_el.append(e)
    model = {"textures": {"0": tex_ref, "particle": tex_ref}, "elements": out_el}
    if display:
        model["display"] = display
    with open(json_path, "w", encoding="utf-8") as fh:
        fh.write("{\n")
        fh.write('  "textures": ' + json.dumps(model["textures"]) + ",\n")
        fh.write('  "elements": [\n')
        fh.write(",\n".join("    " + json.dumps(e) for e in out_el))
        fh.write("\n  ]")
        if display:
            fh.write(',\n  "display": ' + json.dumps(display))
        fh.write("\n}\n")
    return model


# --------------------------------------------------------------------------- import pour le rendu

_MC_TO_BL = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))


def _corner(face, el_from, el_to, a, b):
    """Sommet de la face pour u = u1 (a=0) / u2 (a=1), v = v1 (b=0) / v2 (b=1)."""
    (ua, ud), (va, vd), (fa, fs) = FACE_AXES[face]
    p = [0.0, 0.0, 0.0]
    lo, hi = el_from, el_to
    p[ua] = (hi[ua] if a == 0 else lo[ua]) if ud == "hi" else (lo[ua] if a == 0 else hi[ua])
    p[va] = (hi[va] if b == 0 else lo[va]) if vd == "hi" else (lo[va] if b == 0 else hi[va])
    p[fa] = hi[fa] if fs else lo[fa]
    return p


def import_json(json_path, tex_path, name, offset=(0, 0, 0)):
    with open(json_path, encoding="utf-8") as fh:
        m = json.load(fh)
    verts, faces, uvs = [], [], []
    for el in m["elements"]:
        rot = el.get("rotation", {})
        if "axis" in rot:
            ang = {rot["axis"]: rot.get("angle", 0)}
        else:
            ang = {k: rot.get(k, 0) for k in ("x", "y", "z")}
        R = (Matrix.Rotation(math.radians(ang.get("z", 0)), 3, "Z")
             @ Matrix.Rotation(math.radians(ang.get("y", 0)), 3, "Y")
             @ Matrix.Rotation(math.radians(ang.get("x", 0)), 3, "X"))
        org = Vector(rot.get("origin", (8, 8, 8)))
        center = (Vector(el["from"]) + Vector(el["to"])) / 2
        for fname, fd in el.get("faces", {}).items():
            u1, v1, u2, v2 = fd["uv"]
            quad = []
            for a, b in ((0, 1), (1, 1), (1, 0), (0, 0)):
                p = Vector(_corner(fname, el["from"], el["to"], a, b))
                quad.append((p, ((u1, u2)[a] / 16.0, 1.0 - (v1, v2)[b] / 16.0)))
            # orienter la normale vers l'extérieur du cube
            n = (quad[1][0] - quad[0][0]).cross(quad[2][0] - quad[0][0])
            fc = sum((q[0] for q in quad), Vector()) / 4
            if n.dot(fc - center) < 0:
                quad.reverse()
            idx = []
            for p, uv in quad:
                wp = R @ (p - org) + org
                bp = _MC_TO_BL @ wp / 16.0 + Vector(offset)
                verts.append(bp)
                uvs.append(uv)
                idx.append(len(verts) - 1)
            faces.append(idx)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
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
    tex.image = bpy.data.images.load(tex_path, check_existing=True)
    tex.interpolation = "Closest"
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    if hasattr(mat, "blend_method"):
        mat.blend_method = "CLIP"
    obj.data.materials.append(mat)
    return obj, m
