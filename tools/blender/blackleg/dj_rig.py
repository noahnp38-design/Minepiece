"""Jambe Noire / Diable Jambe : personnage Minecraft générique et son squelette d'animation (Blender).

Repères :
  - « modèle » (MC) : pixels du modèle de joueur Minecraft, cou en (0, 0, 0), pieds à y = 24, y vers le BAS,
    avant du personnage vers -z, sa gauche vers +x (sa droite vers -x) ;
  - « perso » (CH) : pixels, origine au sol entre les pieds, X vers la GAUCHE du personnage, Y vers le haut, Z vers
    l'avant (repère direct) ; c'est le repère dans lequel les poses sont écrites (dj_anims) ;
  - Blender (BL) : 1 unité = 1 bloc, Z vers le haut, le personnage regarde vers -Y (vue de face de Blender), sa gauche
    vers +X. bl = (X, -Z, Y) / 16 et bl = MODEL_TO_BL * mc (comme tools/blender/mcentity.py).

Squelette (20 os qui déforment ou portent le corps) : root, pelvis, spine, chest, neck, head, shoulder.R/L,
upper_arm.R/L, forearm.R/L, hand.R/L, thigh.R/L, shin.R/L, foot.R/L ; plus les contrôles (ik_foot.R/L, pole_knee.R/L :
IK des jambes, pied posé au sol de façon cohérente) et les points d'attache des effets (fx_*).

Le corps : la VRAIE disposition d'un skin 64 x 64 (Steve / Alex, ou n'importe quel skin), chaque membre découpé en anneaux
(rangées de pixels) pesés sur deux os aux articulations : le genou, la cheville, le coude, le poignet et la taille se
plient vraiment (pas de bloc rigide qui tourne). La même découpe (ROWS) est reproduite en jeu (BlackLegBody.java).
"""
import math

import bpy
from mathutils import Matrix, Quaternion, Vector

PX = 1.0 / 16.0
MODEL_TO_BL = Matrix(((PX, 0, 0, 0), (0, 0, PX, 0), (0, -PX, 0, 1.5), (0, 0, 0, 1)))
BL_TO_MODEL = MODEL_TO_BL.inverted()
# directions : bl = A * mc ; bl = C * ch
A_MC = Matrix(((1, 0, 0), (0, 0, 1), (0, -1, 0)))
C_CH = Matrix(((1, 0, 0), (0, 0, -1), (0, 1, 0)))


def mc_to_bl(p):
    return (MODEL_TO_BL @ Vector((p[0], p[1], p[2], 1.0))).xyz


def ch_to_bl(p):
    """Point du repère perso (px) -> Blender (blocs)."""
    return Vector((p[0] * PX, -p[2] * PX, p[1] * PX))


def ch_dir_to_bl(v):
    return C_CH @ Vector(v)


def ch_quat(pitch=0.0, yaw=0.0, roll=0.0):
    """Rotation écrite dans le repère perso (degrés) : yaw autour de Y (vers la gauche +), puis pitch autour de X (vers
    l'avant + pour un os qui monte), puis roll autour de Z (côté gauche qui monte +). Renvoyée dans les axes Blender."""
    q = (Quaternion((0, 1, 0), math.radians(yaw)) @ Quaternion((1, 0, 0), math.radians(pitch))
         @ Quaternion((0, 0, 1), math.radians(roll)))
    m = C_CH @ q.to_matrix() @ C_CH.transposed()
    return m.to_quaternion()


# --------------------------------------------------------------------------------------------------- os

# nom, parent, tête (MC px), queue (MC px), déforme
BONES = [
    ("root", None, (0, 24, 0), (0, 20, 0), False),
    ("pelvis", "root", (0, 12, 0), (0, 9, 0), True),
    ("spine", "pelvis", (0, 12, 0), (0, 6, 0), True),
    ("chest", "spine", (0, 6, 0), (0, 0, 0), True),
    ("neck", "chest", (0, 0, 0), (0, -1, 0), True),
    ("head", "neck", (0, -1, 0), (0, -8, 0), True),
]
for s, side in (("R", -1), ("L", 1)):
    BONES += [
        (f"shoulder.{s}", "chest", (side * 1, 1, 0), (side * 5, 2, 0), True),
        (f"upper_arm.{s}", f"shoulder.{s}", (side * 5, 2, 0), (side * 5, 6, 0), True),
        (f"forearm.{s}", f"upper_arm.{s}", (side * 5, 6, 0), (side * 5, 10, 0), True),
        (f"hand.{s}", f"forearm.{s}", (side * 5, 10, 0), (side * 5, 12, 0), True),
        # genou très légèrement en avant au repos : l'IK sait de quel côté plier (une jambe droite ne plie pas)
        (f"thigh.{s}", "pelvis", (side * 1.9, 12, 0), (side * 1.9, 18, -0.5), True),
        (f"shin.{s}", f"thigh.{s}", (side * 1.9, 18, -0.5), (side * 1.9, 22, 0), True),
        (f"foot.{s}", f"shin.{s}", (side * 1.9, 22, 0), (side * 1.9, 24, 0), True),
        # contrôles : cible de l'IK (cheville, orientation du pied) et pôle du genou (devant le genou)
        (f"ik_foot.{s}", "root", (side * 1.9, 22, 0), (side * 1.9, 24, 0), False),
        (f"pole_knee.{s}", "root", (side * 2.5, 18, -14), (side * 2.5, 17, -14), False),
    ]
DEFORM = [b[0] for b in BONES if b[4]]
EXPORTED = ["root"] + DEFORM          # 20 os exportés vers le jeu (ordre du fichier d'animation)

# points d'attache des effets : nom, os porteur, position au repos (MC px)
ATTACH = []
for s, side in (("R", -1), ("L", 1)):
    x = side * 1.9
    ATTACH += [
        (f"fx_toe.{s}", f"foot.{s}", (x, 24, -2.3)),     # bout du pied
        (f"fx_heel.{s}", f"foot.{s}", (x, 24, 2.3)),     # talon
        (f"fx_foot.{s}", f"foot.{s}", (x, 23, 0)),       # centre du pied
        (f"fx_ankle.{s}", f"shin.{s}", (x, 22, 0)),      # cheville
        (f"fx_shin.{s}", f"shin.{s}", (x, 20, -2.1)),    # devant du tibia
        (f"fx_knee.{s}", f"thigh.{s}", (x, 18, -2.2)),   # genou
    ]
ATTACH += [("fx_pelvis", "pelvis", (0, 12, 0))]

# --------------------------------------------------------------------------------------------------- corps

# Anneaux de chaque pièce : (y en MC px, os parent, os enfant, poids de l'enfant). Les mêmes tables sont en jeu.
ROWS_TORSO = [(0, "chest", "chest", 0.0), (3, "chest", "chest", 0.0), (5, "spine", "chest", 0.8), (6, "spine", "chest", 0.5),
              (7, "spine", "chest", 0.2), (9, "spine", "spine", 0.0), (12, "pelvis", "pelvis", 0.0)]


def rows_arm(s, y0):
    u, f, h = f"upper_arm.{s}", f"forearm.{s}", f"hand.{s}"
    return [(y0 + 0, u, u, 0.0), (y0 + 3, u, u, 0.0), (y0 + 5, u, f, 0.2), (y0 + 6, u, f, 0.5), (y0 + 7, u, f, 0.8),
            (y0 + 9, f, f, 0.0), (y0 + 10, f, h, 0.5), (y0 + 12, h, h, 0.0)]


def rows_leg(s):
    t, sh, f = f"thigh.{s}", f"shin.{s}", f"foot.{s}"
    return [(12, t, t, 0.0), (15, t, t, 0.0), (17, t, sh, 0.2), (18, t, sh, 0.5), (19, t, sh, 0.8),
            (21, sh, sh, 0.0), (22, sh, f, 0.5), (24, f, f, 0.0)]


def body_parts(slim):
    """Pièces du corps : nom, x0, x1, z0, z1, anneaux, texOffs (U, V) de la couche de base et de la couche extérieure."""
    aw = 3 if slim else 4
    ay = 0.5 if slim else 0.0
    return [
        ("head", -4, 4, -4, 4, [(-8, "head", "head", 0.0), (0, "head", "head", 0.0)], (0, 0), (32, 0), 0.5),
        ("torso", -4, 4, -2, 2, ROWS_TORSO, (16, 16), (16, 32), 0.25),
        ("arm.R", -4 - aw, -4, -2, 2, rows_arm("R", ay), (40, 16), (40, 32), 0.25),
        ("arm.L", 4, 4 + aw, -2, 2, rows_arm("L", ay), (32, 48), (48, 48), 0.25),
        ("leg.R", -3.9, 0.1, -2, 2, rows_leg("R"), (0, 16), (0, 32), 0.25),
        ("leg.L", -0.1, 3.9, -2, 2, rows_leg("L"), (16, 48), (0, 48), 0.25),
    ]


def face_geometry(x0, y0, z0, w, h, d, U, V):
    """Comme mcentity.face_geometry : face -> (4 sommets, (u1, v1, u2, v2))."""
    x1, y1, z1 = x0 + w, y0 + h, z0 + d
    v = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
         (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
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


def part_quads(part, outer):
    """Quadrilatères d'une pièce découpée en anneaux : (4 sommets MC, 4 UV en pixels de texture, rangée de chaque sommet).
    outer : couche extérieure (gonflée de `infl`, autre emplacement de la texture)."""
    name, x0, x1, z0, z1, rows, tex, tex2, infl = part
    U, V = tex2 if outer else tex
    g = infl if outer else 0.0
    w, d = x1 - x0, z1 - z0
    ytop, ybot = rows[0][0], rows[-1][0]
    out = []
    for i in range(len(rows) - 1):
        ya, yb = rows[i][0], rows[i + 1][0]
        geo = face_geometry(x0, ya, z0, w, yb - ya, d, U, V + (ya - ytop))
        faces = ["right", "front", "left", "back"]
        if i == 0:
            faces.append("top")
        if i == len(rows) - 2:
            faces.append("bottom")
        for f in faces:
            if f == "top":
                vs, (u1, v1, u2, v2) = face_geometry(x0, ytop, z0, w, ybot - ytop, d, U, V)["top"]
            elif f == "bottom":
                vs, (u1, v1, u2, v2) = face_geometry(x0, ytop, z0, w, ybot - ytop, d, U, V)["bottom"]
            else:
                vs, (u1, v1, u2, v2) = geo[f]
            uv = [(u2, v1), (u1, v1), (u1, v2), (u2, v2)]
            pts = []
            ridx = []
            for p in vs:
                # gonflement (couche extérieure) : chaque sommet s'écarte du centre de la boîte
                cx, cz = (x0 + x1) / 2, (z0 + z1) / 2
                px = p[0] + (g if p[0] > cx else -g)
                pz = p[2] + (g if p[2] > cz else -g)
                py = p[1]
                if f in ("top",) or p[1] == ytop:
                    py = p[1] - g
                if p[1] == ybot:
                    py = p[1] + g
                pts.append((px, py, pz))
                ridx.append(min(range(len(rows)), key=lambda k: abs(rows[k][0] - p[1])))
            # sens : normale vers l'extérieur de la boîte (règle utilisée aussi en jeu)
            c = ((x0 + x1) / 2, (ytop + ybot) / 2, (z0 + z1) / 2)
            a, b, e = Vector(pts[0]), Vector(pts[1]), Vector(pts[2])
            n = (b - a).cross(e - a)
            mid = sum((Vector(p) for p in pts), Vector()) / 4
            if n.dot(mid - Vector(c)) < 0:
                pts.reverse()
                uv.reverse()
                ridx.reverse()
            out.append((pts, uv, ridx))
    return out


# --------------------------------------------------------------------------------------------------- construction

def build_armature(name="DiableJambe_Rig"):
    arm = bpy.data.armatures.new(name)
    arm.display_type = "OCTAHEDRAL"
    ob = bpy.data.objects.new(name, arm)
    bpy.context.scene.collection.objects.link(ob)
    bpy.context.view_layer.objects.active = ob
    ob.select_set(True)
    bpy.ops.object.mode_set(mode="EDIT")
    eb = {}
    for bname, parent, head, tail, deform in BONES:
        b = arm.edit_bones.new(bname)
        b.head = mc_to_bl(head)
        b.tail = mc_to_bl(tail)
        if bname == "root":
            b.head, b.tail = Vector((0, 0, 0)), Vector((0, 0, 0.25))
        b.roll = 0.0
        b.use_deform = deform
        if parent:
            b.parent = eb[parent]
            b.use_connect = False
        eb[bname] = b
    for aname, parent, pos in ATTACH:
        b = arm.edit_bones.new(aname)
        b.head = mc_to_bl(pos)
        b.tail = b.head + Vector((0, 0, 0.04))
        b.parent = eb[parent]
        b.use_deform = False
    bpy.ops.object.mode_set(mode="POSE")
    pb = ob.pose.bones
    for s in ("R", "L"):
        ik = pb[f"shin.{s}"].constraints.new("IK")
        ik.target = ob
        ik.subtarget = f"ik_foot.{s}"
        ik.pole_target = ob
        ik.pole_subtarget = f"pole_knee.{s}"
        ik.pole_angle = math.radians(-90)
        ik.chain_count = 2
        ik.use_tail = True
        cr = pb[f"foot.{s}"].constraints.new("COPY_ROTATION")
        cr.target = ob
        cr.subtarget = f"ik_foot.{s}"
        cr.target_space = "WORLD"
        cr.owner_space = "WORLD"
    for p in pb:
        p.rotation_mode = "QUATERNION"
    # racine en Euler (les vrilles font plusieurs tours) ; axes locaux = axes du perso (X gauche, Y haut, Z avant) :
    # rotation_euler = (tangage, lacet, roulis), roulis appliqué d'abord, puis tangage, puis lacet
    pb["root"].rotation_mode = "ZXY"
    # couleurs des groupes d'os (lisibilité dans Blender)
    for p in pb:
        if p.name.startswith(("ik_", "pole_")):
            p.color.palette = "THEME01"
        elif p.name.startswith("fx_"):
            p.color.palette = "THEME04"
        elif p.name.endswith(".R"):
            p.color.palette = "THEME03"
        elif p.name.endswith(".L"):
            p.color.palette = "THEME06"
    bpy.ops.object.mode_set(mode="OBJECT")
    fix_pole_angles(ob)
    return ob


def fix_pole_angles(rig):
    """Angle du pôle de l'IK : celui qui plie le genou VERS le pôle (devant), choisi en essayant les quatre."""
    pb = rig.pose.bones
    for s in ("R", "L"):
        best, best_score = 0.0, -1e9
        ik = [c for c in pb[f"shin.{s}"].constraints if c.type == "IK"][0]
        tgt = pb[f"ik_foot.{s}"]
        tgt.location = Vector((0, 0, 0))
        set_bone_offset(rig, tgt.name, ch_to_bl((0, 3, 0)))   # cheville remontée de 3 px : le genou doit plier
        for ang in (-90, 90, 0, 180):
            ik.pole_angle = math.radians(ang)
            bpy.context.view_layer.update()
            knee = rig.matrix_world @ pb[f"shin.{s}"].head
            hip = rig.matrix_world @ pb[f"thigh.{s}"].head
            ankle = rig.matrix_world @ pb[f"shin.{s}"].tail
            mid = (hip + ankle) / 2
            fwd = -(knee - mid).y          # avant = -Y
            side = abs((knee - mid).x)
            score = fwd - 2 * side
            if score > best_score:
                best, best_score = ang, score
        ik.pole_angle = math.radians(best)
        tgt.location = Vector((0, 0, 0))
    bpy.context.view_layer.update()


def rest_rot(rig, bone):
    return rig.data.bones[bone].matrix_local.to_quaternion()


def set_bone_offset(rig, bone, offset_bl):
    """Déplace un os (contrôle, bassin, racine) d'un décalage exprimé dans le repère de son parent au repos (axes Blender)."""
    q = rest_rot(rig, bone)
    rig.pose.bones[bone].location = q.inverted() @ Vector(offset_bl)


def set_bone_rot(rig, bone, q_bl):
    """Rotation relative au parent, exprimée dans les axes Blender (conjuguée dans le repère local de l'os)."""
    q = rest_rot(rig, bone)
    rig.pose.bones[bone].rotation_quaternion = q.inverted() @ q_bl @ q


def build_body(rig, skin_path, slim=False, name="DiableJambe_Body"):
    """Corps du joueur, pesé sur le squelette (modificateur Armature), avec la texture du skin (pixels nets)."""
    img = bpy.data.images.load(skin_path, check_existing=True)
    mat = bpy.data.materials.new(name + "_skin")
    mat.use_nodes = True
    nt = mat.node_tree
    tex = nt.nodes.new("ShaderNodeTexImage")
    tex.image = img
    tex.interpolation = "Closest"
    bsdf = nt.nodes.get("Principled BSDF")
    nt.links.new(tex.outputs["Color"], bsdf.inputs["Base Color"])
    nt.links.new(tex.outputs["Alpha"], bsdf.inputs["Alpha"])
    bsdf.inputs["Roughness"].default_value = 0.85
    try:
        mat.surface_render_method = "DITHERED"
    except Exception:
        pass
    verts, faces, uvs, groups = [], [], [], []
    for part in body_parts(slim):
        rows = part[5]
        for outer in (False, True):
            for pts, uv, ridx in part_quads(part, outer):
                idx = []
                for p, (u, v), r in zip(pts, uv, ridx):
                    verts.append(mc_to_bl(p))
                    uvs.append((u / 64.0, 1.0 - v / 64.0))
                    _, pa, ch, w = rows[r]
                    groups.append(((pa, 1.0 - w), (ch, w)))
                    idx.append(len(verts) - 1)
                # sens des faces : normale vers l'extérieur de la boîte
                faces.append(idx)
    mesh = bpy.data.meshes.new(name)
    mesh.from_pydata([tuple(v) for v in verts], [], faces)
    uvl = mesh.uv_layers.new(name="UV")
    for poly in mesh.polygons:
        for li in poly.loop_indices:
            uvl.data[li].uv = uvs[mesh.loops[li].vertex_index]
    mesh.materials.append(mat)
    ob = bpy.data.objects.new(name, mesh)
    bpy.context.scene.collection.objects.link(ob)
    for bname in DEFORM:
        ob.vertex_groups.new(name=bname)
    for i, gs in enumerate(groups):
        for g, w in gs:
            if w > 0:
                ob.vertex_groups[g].add([i], w, "ADD")
    mod = ob.modifiers.new("Armature", "ARMATURE")
    mod.object = rig
    mod.use_deform_preserve_volume = True
    ob.parent = rig
    return ob
