"""Modèle hybride de Rob Lucci (neko_hybrid.bbmodel, généré par tools/neko/MakeNekoHybrid.java) dans Blender, et retour.

Le modèle n'est PAS refait ici : on lit le .bbmodel tel quel pour l'animer dans Blender, puis on réécrit les valeurs
Blockbench de chaque os, image par image (lues par tools/neko/NekoAttackAnims.java, qui les remet dans le .bbmodel).

  load(path)                 groupes (pivot, rotation de repos, parent), cubes (from / to, origine, rotation, UV), texture
  build(model, coll, png)    squelette (un os par groupe, tête au pivot, queue vers le pivot de l'enfant de la chaîne) et
                             maillage texturé (cubes rigides : chaque sommet pèse 1 sur l'os de son groupe)
  pose_from_bb(rig, model, values)   pose le squelette depuis des valeurs Blockbench
  bb_from_pose(rig, model, prev)     valeurs Blockbench de la pose évaluée (contraintes comprises) : inverse exact

Repères : Blockbench en pixels (+X à droite du personnage, +Y en haut, -Z devant) ; Blender en blocs, personnage tourné
vers +Y :  (x, y, z) Blockbench -> (x, -z, y) / 16 Blender.
Rotation Blockbench : R = Rz Ry Rx (degrés) ; os : local = T(o + pos) R(repos + anim) S T(-o) ; cube : T(o) R T(-o)
(même calcul que le jeu, NekoModel, et que les aperçus Java, Render). Valeurs « vraies » (le .bbmodel, lui, stocke les
rotations animées avec x et y inversés et les positions avec x inversé : load_anim les remet à l'endroit).
"""
import base64
import json
import math

import bpy
import numpy as np
from mathutils import Matrix, Vector

FACES = ("north", "east", "south", "west", "up", "down")
A0 = np.array([[1.0, 0, 0], [0, 0, -1.0], [0, 1.0, 0]])
K = np.eye(4)
K[:3, :3] = A0 / 16.0
K_INV = np.linalg.inv(K)


# ------------------------------------------------------------------ maths Blockbench

def _rx(d):
    a = math.radians(d)
    c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]])


def _ry(d):
    a = math.radians(d)
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]])


def _rz(d):
    a = math.radians(d)
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]])


def rzyx(x, y, z):
    return _rz(z) @ _ry(y) @ _rx(x)


def T(v):
    m = np.eye(4)
    m[:3, 3] = v
    return m


def R4(r, s=1.0):
    m = np.eye(4)
    m[:3, :3] = r * s
    return m


def euler_zyx(r):
    """(x, y, z) en degrés tels que r = Rz Ry Rx."""
    sy = -r[2, 0]
    sy = max(-1.0, min(1.0, sy))
    b = math.asin(sy)
    if abs(sy) < 0.99999:
        a = math.atan2(r[2, 1], r[2, 2])
        c = math.atan2(r[1, 0], r[0, 0])
    else:
        a = math.atan2(-r[1, 2], r[1, 1])
        c = 0.0
    return [math.degrees(a), math.degrees(b), math.degrees(c)]


def near(v, ref):
    """Angle équivalent à v le plus proche de ref (degrés)."""
    return v + 360.0 * round((ref - v) / 360.0)


def to_bl(m):
    return K @ m @ K_INV


def to_bb(m):
    return K_INV @ m @ K


def mat(m):
    return Matrix([list(r) for r in m])


def arr(m):
    return np.array([list(r) for r in m])


# ------------------------------------------------------------------ lecture

class Group:
    def __init__(self, name, origin, rot, parent):
        self.name = name
        self.origin = np.array(origin, dtype=float)
        self.rot = np.array(rot or [0, 0, 0], dtype=float)
        self.parent = parent
        self.children = []
        self.cubes = []
        self.w_rest = None


class Model:
    def __init__(self):
        self.groups = {}
        self.order = []          # parents d'abord
        self.png = None
        self.tex_w = self.tex_h = 16
        self.anims = {}


def load(path):
    with open(path, encoding="utf-8") as f:
        js = json.load(f)
    m = Model()
    elems = {e["uuid"]: e for e in js["elements"]}
    m.tex_w = js["resolution"]["width"]
    m.tex_h = js["resolution"]["height"]
    src = js["textures"][0]["source"]
    m.png = base64.b64decode(src.split(",", 1)[1])

    def walk(node, parent):
        g = Group(node["name"], node["origin"], node.get("rotation"), parent)
        m.groups[g.name] = g
        m.order.append(g)
        if parent:
            parent.children.append(g)
        for ch in node.get("children", []):
            if isinstance(ch, str):
                if ch in elems:
                    g.cubes.append(elems[ch])
            else:
                walk(ch, g)

    for node in js["outliner"]:
        if isinstance(node, dict):
            walk(node, None)
    for g in m.order:
        par = g.parent.w_rest if g.parent else np.eye(4)
        g.w_rest = par @ local(g, None)
    m.anims = {a["name"]: a for a in js.get("animations", [])}
    return m


def local(g, v):
    """Matrice locale Blockbench du groupe : v = (rx, ry, rz, px, py, pz, s) ajoutés au repos, ou None (repos)."""
    if v is None:
        v = (0, 0, 0, 0, 0, 0, 1)
    rot = g.rot + np.array(v[:3])
    return T(g.origin + np.array(v[3:6])) @ R4(rzyx(*rot), v[6]) @ T(-g.origin)


def anim_values(m, name, t):
    """Valeurs Blockbench de l'animation name à l'instant t (images clés exactes ; sinon la plus proche)."""
    a = m.anims[name]
    out = {}
    for an in a["animators"].values():
        g = an["name"]
        v = [0.0, 0.0, 0.0, 0.0, 0.0, 0.0, 1.0]
        for ch, off in (("rotation", 0), ("position", 3), ("scale", 6)):
            ks = [k for k in an["keyframes"] if k["channel"] == ch]
            if not ks:
                continue
            k = min(ks, key=lambda k: abs(k["time"] - t))
            d = k["data_points"][0]
            x, y, z = float(d["x"]), float(d["y"]), float(d["z"])
            if ch == "rotation":
                v[0], v[1], v[2] = -x, -y, z
            elif ch == "position":
                v[3], v[4], v[5] = -x, y, z
            else:
                v[6] = x
        out[g] = v
    return out


# ------------------------------------------------------------------ construction

# enfant qui donne la direction de l'os (chaînes) ; plusieurs noms possibles (hybride, léopard)
CHAIN = {"pelvis": "torso", "torso": "chest", "chest": "neck", "neck": "head", "upper_arm": "forearm", "forearm": ("hand", "front_paw"),
         "thigh": "shin", "shin": ("foot", "hind_foot"), "foot": "toes", "hind_foot": "hind_toes"}


def chain_child(g):
    base = g.name[len("right_"):] if g.name.startswith("right_") else g.name[len("left_"):] if g.name.startswith("left_") else g.name
    if base.startswith("tail_"):
        i = int(base[5:])
        nxt = "tail_%02d" % (i + 1)
        return next((c for c in g.children if c.name == nxt), None)
    want = CHAIN.get(base)
    if want:
        side = g.name[: len(g.name) - len(base)]
        names = [side + w for w in (want if isinstance(want, tuple) else (want,))]
        return next((c for c in g.children if c.name in names), None)
    return None


def pivot_world(g):
    return (g.w_rest @ np.append(g.origin, 1.0))[:3]


def tail_tip(g):
    """Bout d'un segment de queue sans suivant : bout de son cube."""
    if g.cubes:
        c = g.cubes[0]
        return (g.w_rest @ np.array([g.origin[0], g.origin[1], c["to"][2], 1.0]))[:3]
    return pivot_world(g) + g.w_rest[:3, :3] @ np.array([0, 0, 2.5])


def bl_point(p):
    return Vector((K @ np.append(p, 1.0))[:3])


def build(m, coll, png_path):
    """Squelette « lucci » et maillage texturé ; renvoie l'objet armature."""
    with open(png_path, "wb") as f:
        f.write(m.png)
    arm_data = bpy.data.armatures.new("lucci")
    rig = bpy.data.objects.new("lucci", arm_data)
    coll.objects.link(rig)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode="EDIT")
    eb = arm_data.edit_bones
    for g in m.order:
        b = eb.new(g.name)
        head = bl_point(pivot_world(g))
        ch = chain_child(g)
        if ch is not None:
            tail = bl_point(pivot_world(ch))
        elif g.name.startswith("tail_"):
            tail = bl_point(tail_tip(g))
        else:
            up = g.w_rest[:3, :3] @ np.array([0, 2.0, 0])
            tail = bl_point(pivot_world(g) + up)
        if (tail - head).length < 1e-3:
            tail = head + Vector((0, 0, 0.1))
        b.head, b.tail = head, tail
        b.roll = 0.0
        if g.parent:
            b.parent = eb[g.parent.name]
        b.use_connect = False
        b.use_deform = True
    bpy.ops.object.mode_set(mode="OBJECT")

    # maillage : 8 sommets et jusqu'à 6 faces par cube, UV par face
    verts, faces, uvs, vgroups = [], [], [], []
    for g in m.order:
        for c in g.cubes:
            co = np.array(c.get("origin", [0, 0, 0]), dtype=float)
            cr = c.get("rotation", [0, 0, 0])
            cm = g.w_rest @ T(co) @ R4(rzyx(*cr)) @ T(-co)
            inf = c.get("inflate", 0.0)
            a = np.array(c["from"], dtype=float) - inf
            b = np.array(c["to"], dtype=float) + inf
            for fi, fname in enumerate(FACES):
                fo = c["faces"].get(fname)
                if not fo or fo.get("texture") is None:
                    continue
                cs = corners(fi, a, b)
                base = len(verts)
                for p in cs:
                    verts.append(bl_point((cm @ np.append(p, 1.0))[:3]))
                    vgroups.append(g.name)
                u1, v1, u2, v2 = fo["uv"]
                quv = [(u1, v1), (u2, v1), (u2, v2), (u1, v2)]
                rot = (fo.get("rotation", 0) // 90) % 4
                quv = quv[rot:] + quv[:rot] if rot else quv
                faces.append((base, base + 1, base + 2, base + 3))
                uvs.append([(u / m.tex_w, 1.0 - v / m.tex_h) for u, v in quv])
    me = bpy.data.meshes.new("lucci_mesh")
    me.from_pydata([tuple(v) for v in verts], [], faces)
    me.update()
    uvl = me.uv_layers.new(name="uv")
    for fi, poly in enumerate(me.polygons):
        for k, li in enumerate(poly.loop_indices):
            uvl.data[li].uv = uvs[fi][k]
    ob = bpy.data.objects.new("lucci_body", me)
    coll.objects.link(ob)
    for name in m.groups:
        ob.vertex_groups.new(name=name)
    for vi, gname in enumerate(vgroups):
        ob.vertex_groups[gname].add([vi], 1.0, "REPLACE")
    mod = ob.modifiers.new("rig", "ARMATURE")
    mod.object = rig
    ob.parent = rig
    img = bpy.data.images.load(png_path)
    mat_ = bpy.data.materials.new("lucci_mat")
    mat_.use_nodes = True
    nt = mat_.node_tree
    bsdf = nt.nodes.get("Principled BSDF")
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = img
    tex.interpolation = "Closest"
    if bsdf:
        nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
        nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    nt.nodes.active = tex
    me.materials.append(mat_)
    return rig


def corners(f, a, b):
    x1, y1, z1 = a
    x2, y2, z2 = b
    return [
        [[x2, y2, z1], [x1, y2, z1], [x1, y1, z1], [x2, y1, z1]],  # nord (-Z)
        [[x2, y2, z2], [x2, y2, z1], [x2, y1, z1], [x2, y1, z2]],  # est (+X)
        [[x1, y2, z2], [x2, y2, z2], [x2, y1, z2], [x1, y1, z2]],  # sud (+Z)
        [[x1, y2, z1], [x1, y2, z2], [x1, y1, z2], [x1, y1, z1]],  # ouest (-X)
        [[x1, y2, z1], [x2, y2, z1], [x2, y2, z2], [x1, y2, z2]],  # haut
        [[x1, y1, z2], [x2, y1, z2], [x2, y1, z1], [x1, y1, z1]],  # bas
    ][f]


# ------------------------------------------------------------------ poses

def pose_from_bb(rig, m, values):
    """Pose le squelette (sans contraintes) depuis des valeurs Blockbench {os: (rx, ry, rz, px, py, pz, s)}."""
    w = {}
    for g in m.order:
        par = w[g.parent.name] if g.parent else np.eye(4)
        w[g.name] = par @ local(g, values.get(g.name))
    for g in m.order:
        d_bl = to_bl(w[g.name] @ np.linalg.inv(g.w_rest))
        rest = arr(rig.data.bones[g.name].matrix_local)
        rig.pose.bones[g.name].matrix = mat(d_bl @ rest)
        bpy.context.view_layer.update()


def bb_from_pose(rig, m, prev=None):
    """Valeurs Blockbench de la pose évaluée {os: [rx, ry, rz, px, py, pz, s]} (angles rapprochés de prev)."""
    w = {}
    ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
    for g in m.order:
        pb = ev.pose.bones[g.name]
        d_bl = arr(pb.matrix) @ np.linalg.inv(arr(rig.data.bones[g.name].matrix_local))
        w[g.name] = to_bb(d_bl) @ g.w_rest
    out = {}
    for g in m.order:
        par = w[g.parent.name] if g.parent else np.eye(4)
        loc = np.linalg.inv(par) @ w[g.name] @ T(g.origin)
        lin = loc[:3, :3]
        s = np.cbrt(np.linalg.det(lin))
        e = euler_zyx(lin / s)
        v = [e[0] - g.rot[0], e[1] - g.rot[1], e[2] - g.rot[2]]
        ref = prev[g.name][:3] if prev and g.name in prev else [0, 0, 0]
        v = [near(v[k], ref[k]) for k in range(3)]
        p = loc[:3, 3] - g.origin
        out[g.name] = [v[0], v[1], v[2], p[0], p[1], p[2], float(s)]
    return out
