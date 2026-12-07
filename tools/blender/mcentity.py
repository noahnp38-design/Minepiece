"""Outils Blender <-> modèles d'entité Minecraft (ModelPart / CubeListBuilder) pour MinePiece.

- Part / Cube : décrire un modèle d'entité comme dans le code Java (pivots, rotations, cubes en unités du modèle,
  y vers le bas, l'avant du personnage vers -z, sa droite vers -x).
- pack / paint_texture : placer chaque cube dans la texture (disposition « box UV » de Minecraft, texOffs entiers)
  et peindre chaque pixel avec une fonction paint(face, a, b, W, H, P) :
    face : "front" (-z), "back" (+z), "right" (-x, droite du perso), "left" (+x), "top", "bottom" ;
    a, b : position sur la face vue de l'extérieur (a vers la droite, b vers le bas ; pour "top" : b = 0 à l'arrière,
           pour "bottom" : b = 0 à l'avant), W, H : taille de la face ; P : point 3D du cube (repère de la pièce).
    Retour : couleur (r, g, b) ou (r, g, b, a) entre 0 et 1, ou None (transparent, découpé en jeu).
  La texture peut être plus fine que la grille du modèle (ppu pixels par unité, comme un skin HD).
- write_java : écrire la classe Java (LayerDefinition) qui recrée exactement le même modèle.
- build_blender : recréer le modèle dans Blender (mêmes UV, même texture) pour les aperçus.

Disposition des faces (ModelPart.Cube de Minecraft) : pour un cube (w, h, d) en (U, V) :
  dessus (U+d, V)-(U+d+w, V+d), dessous (U+d+w, V)-(U+d+2w, V+d), puis sur la bande V+d..V+d+h :
  droite (U, ...)-(U+d), avant (U+d)-(U+d+w), gauche (U+d+w)-(U+2d+w), arrière (U+2d+w)-(U+2d+2w).
"""
import math
import os

import bpy
import numpy as np
from mathutils import Matrix, Vector

FACES = ("top", "bottom", "right", "front", "left", "back")


class Cube:
    def __init__(self, name, origin, size, paint):
        for v in size:
            if abs(v * 4 - round(v * 4)) > 1e-6 or v <= 0:
                raise ValueError(f"Cube '{name}' : taille {size} (multiples de 0,25 et > 0 attendus)")
        self.name = name
        self.origin = tuple(float(v) for v in origin)
        self.size = tuple(float(v) for v in size)
        self.paint = paint
        self.tex = None


class Part:
    def __init__(self, name, pivot=(0, 0, 0), rot=(0, 0, 0), cubes=(), children=()):
        self.name = name
        self.pivot = tuple(float(v) for v in pivot)
        self.rot = tuple(float(v) for v in rot)
        self.cubes = list(cubes)
        self.children = list(children)

    def add(self, *parts):
        self.children.extend(parts)
        return self

    def child(self, name):
        for p, _ in self.walk():
            if p.name == name:
                return p
        raise KeyError(name)

    def walk(self, parent=None):
        yield self, parent
        for c in self.children:
            yield from c.walk(self)


def all_cubes(root):
    return [c for p, _ in root.walk() for c in p.cubes]


# --------------------------------------------------------------------------- géométrie des faces

def face_geometry(c):
    """face -> (4 sommets dans l'ordre du Polygon de Minecraft, (u1, v1, u2, v2) en unités de texture)."""
    x0, y0, z0 = c.origin
    w, h, d = c.size
    x1, y1, z1 = x0 + w, y0 + h, z0 + d
    v = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
         (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
    U, V = c.tex
    f4, f5, f6, f7, f8, f9 = U, U + d, U + d + w, U + d + 2 * w, U + 2 * d + w, U + 2 * d + 2 * w
    f10, f11, f12 = V, V + d, V + d + h
    return {
        "top": ([v[5], v[4], v[0], v[1]], (f5, f10, f6, f11)),
        "bottom": ([v[2], v[3], v[7], v[6]], (f6, f11, f7, f10)),
        "right": ([v[0], v[4], v[7], v[3]], (f4, f11, f5, f12)),
        "front": ([v[1], v[0], v[3], v[2]], (f5, f11, f6, f12)),
        "left": ([v[5], v[1], v[2], v[6]], (f6, f11, f8, f12)),
        "back": ([v[4], v[5], v[6], v[7]], (f8, f11, f9, f12)),
    }


def face_ab(face, P, c):
    x0, y0, z0 = c.origin
    w, h, d = c.size
    x1, z1 = x0 + w, z0 + d
    x, y, z = P
    if face == "front":
        return x - x0, y - y0, w, h
    if face == "back":
        return x1 - x, y - y0, w, h
    if face == "right":
        return z1 - z, y - y0, d, h
    if face == "left":
        return z - z0, y - y0, d, h
    if face == "top":
        return x - x0, z1 - z, w, d
    return x - x0, z - z0, w, d   # bottom


# --------------------------------------------------------------------------- texture

def pack(cubes, tex_w):
    """Place les cubes (texOffs entiers) ; renvoie la hauteur utilisée (unités)."""
    x = y = shelf = 0
    for c in sorted(cubes, key=lambda c: (-(c.size[2] + c.size[1]), -(c.size[0] + c.size[2]))):
        w, h, d = c.size
        rw, rh = math.ceil(2 * (d + w)), math.ceil(d + h)
        if rw > tex_w:
            raise RuntimeError(f"Cube '{c.name}' trop large pour la texture")
        if x + rw > tex_w:
            x, y, shelf = 0, y + shelf, 0
        c.tex = (x, y)
        x += rw
        shelf = max(shelf, rh)
    return y + shelf


def paint_texture(cubes, tex_w, tex_h, ppu):
    arr = np.zeros((tex_h * ppu, tex_w * ppu, 4), dtype=np.float32)
    for c in cubes:
        for face, (verts, (u1, v1, u2, v2)) in face_geometry(c).items():
            V0, V1, V2 = (np.array(verts[k], dtype=np.float64) for k in range(3))
            i0, i1 = round(min(u1, u2) * ppu), round(max(u1, u2) * ppu)
            j0, j1 = round(min(v1, v2) * ppu), round(max(v1, v2) * ppu)
            for j in range(j0, j1):
                for i in range(i0, i1):
                    pu, pv = (i + 0.5) / ppu, (j + 0.5) / ppu
                    s = (pu - u1) / (u2 - u1)
                    t = (pv - v1) / (v2 - v1)
                    P = V1 + s * (V0 - V1) + t * (V2 - V1)
                    a, b, W, H = face_ab(face, P, c)
                    col = c.paint(face, a, b, W, H, P)
                    if col is None:
                        continue
                    if len(col) == 3:
                        col = (col[0], col[1], col[2], 1.0)
                    arr[j, i] = [min(1.0, max(0.0, v)) for v in col]
    return arr


def save_png(arr, path):
    h, w = arr.shape[:2]
    name = os.path.basename(path)
    img = bpy.data.images.get(name) or bpy.data.images.new(name, w, h, alpha=True)
    if tuple(img.size) != (w, h):
        img.scale(w, h)
    img.pixels.foreach_set(np.flipud(arr).ravel())
    img.filepath_raw = path
    img.file_format = "PNG"
    img.save()
    return img


# --------------------------------------------------------------------------- Java

def _f(v):
    s = f"{v:.4f}".rstrip("0").rstrip(".")
    if s in ("-0", ""):
        s = "0"
    if "." not in s:
        s += ".0"
    return s + "F"


def java_mesh_lines(root, indent="\t\t"):
    """Lignes Java qui ajoutent toutes les pièces sous « root » (variable PartDefinition root)."""
    lines = []
    names = {root: "root"}
    for part, parent in root.walk():
        if parent is None:
            continue
        cubes = "CubeListBuilder.create()"
        for c in part.cubes:
            x, y, z = c.origin
            w, h, d = c.size
            cubes += (f"\n{indent}\t\t.texOffs({c.tex[0]}, {c.tex[1]}).addBox({_f(x)}, {_f(y)}, {_f(z)}, "
                      f"{_f(w)}, {_f(h)}, {_f(d)})")
        px, py, pz = part.pivot
        rx, ry, rz = part.rot
        if any(abs(r) > 1e-9 for r in part.rot):
            pose = f"PartPose.offsetAndRotation({_f(px)}, {_f(py)}, {_f(pz)}, {_f(rx)}, {_f(ry)}, {_f(rz)})"
        else:
            pose = f"PartPose.offset({_f(px)}, {_f(py)}, {_f(pz)})"
        call = f'{names[parent]}.addOrReplaceChild("{part.name}", {cubes}, {pose});'
        if part.children:
            var = "p_" + part.name
            names[part] = var
            lines.append(f"{indent}PartDefinition {var} = {call}")
        else:
            lines.append(f"{indent}{call}")
    return lines


# --------------------------------------------------------------------------- aperçu Blender

def _rot(rx, ry, rz):
    return (Matrix.Rotation(rz, 4, "Z") @ Matrix.Rotation(ry, 4, "Y") @ Matrix.Rotation(rx, 4, "X"))


# repère du modèle (unités, y vers le bas, avant vers -z) -> Blender (mètres = blocs, z vers le haut, avant vers -y),
# pieds (y = 24) au sol
MODEL_TO_BL = Matrix(((1 / 16, 0, 0, 0), (0, 0, 1 / 16, 0), (0, -1 / 16, 0, 1.5), (0, 0, 0, 1)))


def build_blender(root, tex_w, tex_h, tex_path, name, pose=None, location=(0, 0, 0), scale=1.0, rot_z=0.0):
    """pose : {nom de pièce: (rx, ry, rz)} qui remplace la rotation de repos (comme setupAnim)."""
    pose = pose or {}
    verts, faces, uvs = [], [], []

    def rec(part, M):
        r = pose.get(part.name, part.rot)
        L = M @ Matrix.Translation(Vector(part.pivot)) @ _rot(*r)
        for c in part.cubes:
            ctr = Vector(c.origin) + Vector(c.size) / 2
            for face, (vs, (u1, v1, u2, v2)) in face_geometry(c).items():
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
        for ch in part.children:
            rec(ch, L)

    base = (Matrix.Translation(Vector(location)) @ Matrix.Rotation(rot_z, 4, "Z")
            @ Matrix.Scale(scale, 4) @ MODEL_TO_BL)
    rec(root, base)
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
