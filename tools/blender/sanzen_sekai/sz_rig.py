"""Rig Blender du Sanzen Sekai : armature dont les pivots sont exactement ceux du joueur Minecraft du mod.

Repère du modèle (px, celui du jeu et de tools/blender/sword_tech_rig.py) : x vers la gauche du perso, y vers le bas,
z vers l'arrière, origine au cou ; sol à y = 24. Blender : MC_BL (x = x/16, y = z/16, z = 1,5 - y/16), le perso regarde
vers -Y, pieds à z = 0.

Os (pivots du jeu) :
  root (au sol, porte la course : root motion), pelvis (centre du bassin (0,12,0), rotation du bassin du jeu),
  spine (taille (0,12,0), rotation du torse), chest (verrouillé : le torse Minecraft est rigide), neck, head (pivot au
  cou, n'hérite pas de la rotation du torse, comme la tête du jeu),
  right/left_shoulder (clavicule verrouillée), right/left_upper_arm (épaule (-5,2,0) / (5,2,0)), right/left_forearm
  (coude (0,4,0) du bras, charnière X seulement), right/left_wrist (point tenu (-6,12,-2), poignet 3 axes : Euler XYZ
  = rot_zyx du jeu, x piloté par la propriété spin du moulinet), right/left_hand (enfant du poignet : « inclinaison »
  des lames vers l'avant pendant le moulinet, rotation autour du tranchant ; identité hors du moulinet),
  right/left_thigh (hanche (-1.9,12,0)), right/left_shin (genou (0,6,0) de la jambe, charnière X), right/left_foot,
  sword_right/left/mouth_socket (repère de l'objet sabre), right/left/mouth_blade_base (garde côté lame : koiguchi),
  right/left/mouth_blade_tip (pointe), camera_target, pelvis_sheath_socket (fourreaux).
Les os des membres ont leurs axes locaux = axes du modèle : la rotation Euler XYZ d'un poignet dans Blender est
exactement celle du jeu (rot_zyx), et les charnières tournent autour de X comme dans le jeu. L'export lit la main
(poignet + inclinaison) par rapport à l'avant-bras : le jeu reçoit le poignet complet.

Contrôles : CTL_foot_R/L (cibles IK des pieds, dans l'espace de l'armature : un pied posé reste posé pendant la course),
CTL_knee_R/L (pôles), CTL_hand_R/L_plane (plan du moulinet, propriétés spin / rad / ph) et CTL_hand_R/L (cible IK
du point tenu, placée sur un petit cercle du plan par des drivers), CTL_elbow_R/L (pôles).
Chaînes IK : right/left_grip_ik (os rigide coude->point tenu, 3 os : bras, avant-bras, prise) et shin (2 os).
"""
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix, Vector

HERE = os.path.dirname(os.path.abspath(__file__))
BL_TOOLS = os.path.dirname(HERE)
if BL_TOOLS not in sys.path:
    sys.path.insert(0, BL_TOOLS)

import mcentity as me                 # noqa: E402
import sword_gear_common as sg        # noqa: E402
import make_sword_anims as msa        # noqa: E402
import sword_tech_rig as rig          # noqa: E402
import sword_preview as rs            # noqa: E402

S = msa.MC_BL
S_INV = np.linalg.inv(S)
SR = Matrix(((1, 0, 0), (0, 0, 1), (0, -1, 0)))          # rotation de MC_BL (sans l'échelle)
FPS = 60
GROUND = 24.0
MOUTH_ANCHOR = np.array(msa.BELT["mouth"]["anchor"], dtype=np.float64)
REF = rig.REF                                              # Wado (main droite), Sandai Kitetsu (gauche), Shusui (bouche)
AN = rig.AN
PR = rig.PR
ARM = "SZ_Rig"
KNEE_PREBEND = 0.15   # genou avancé de 0,15 px au repos : la jambe tendue n'est plus une position singulière pour l'IK


# --------------------------------------------------------------------------- conversions

def bl(p):
    """Point du modèle (px) -> Blender (m)."""
    p = np.asarray(p, dtype=np.float64)
    return Vector((S @ np.append(p, 1.0))[:3])


def model_pt(v):
    return (S_INV @ np.array([v[0], v[1], v[2], 1.0]))[:3]


def to_bl(M):
    """Matrice de placement (modèle px) -> matrix_world Blender (comme make_sword_anims.to_bl)."""
    return Matrix([list(r) for r in (S @ M)])


def deform_model(Mbl):
    """Déformation Blender (matrice d'armature posée x repos^-1) -> même déformation dans le repère du modèle."""
    A = np.array(Mbl, dtype=np.float64)
    return S_INV @ A @ S


def deform_bl(Dm):
    return Matrix([list(r) for r in (S @ Dm @ S_INV)])


# --------------------------------------------------------------------------- os

def _limb(side):
    s = -1.0 if side == "right" else 1.0
    sh = np.array([5.0 * s, 2.0, 0.0])
    G = sg.hand_origin_local(side == "left")
    grip = sh + G
    return sh, grip


def bone_table():
    """(nom, tête px, queue px, parent, connecté)."""
    t = [
        ("root", (0, 24, 0), (0, 24, -4), None, False),
        ("pelvis", (0, 12, 0), (0, 9, 0), "root", False),
        ("spine", (0, 12, 0), (0, 6, 0), "pelvis", False),
        ("chest", (0, 6, 0), (0, 0, 0), "spine", True),
        ("neck", (0, 0, 0), (0, -1.5, 0), "chest", True),
        ("head", (0, 0, 0), (0, -8, 0), "neck", False),
        ("camera_target", (0, 4, -2.5), (0, 4, -4.5), "chest", False),
        ("pelvis_sheath_socket", (4.5, 11, 0), (4.5, 11, 2.0), "pelvis", False),
    ]
    for side in ("right", "left"):
        s = -1.0 if side == "right" else 1.0
        sh, grip = _limb(side)
        el = sh + np.array([0, 4.0, 0])
        t += [
            (side + "_shoulder", (1.5 * s, 1.0, 0), tuple(sh), "chest", False),
            (side + "_upper_arm", tuple(sh), tuple(el), side + "_shoulder", True),
            (side + "_forearm", tuple(el), tuple(sh + np.array([0, 10.0, 0])), side + "_upper_arm", True),
            (side + "_grip_ik", tuple(sh + np.array([0, 10.0, 0])), tuple(grip), side + "_forearm", True),
            (side + "_wrist", tuple(grip), tuple(grip + np.array([0, 2.0, 0])), side + "_forearm", False),
            (side + "_hand", tuple(grip), tuple(grip + np.array([0, 2.0, 0])), side + "_wrist", False),
        ]
        hip = np.array([1.9 * s, 12.0, 0.0])
        t += [
            (side + "_thigh", tuple(hip), tuple(hip + np.array([0, 6.0, -KNEE_PREBEND])), "pelvis", False),
            (side + "_shin", tuple(hip + np.array([0, 6.0, -KNEE_PREBEND])), tuple(hip + np.array([0, 12.0, 0])), side + "_thigh", True),
            (side + "_foot", tuple(hip + np.array([0, 12.0, 0])), tuple(hip + np.array([0, 12.0, -3.0])), side + "_shin", True),
        ]
    return t


def sword_rest(k):
    """Placement de repos (px) du sabre k : main droite, main gauche, bouche."""
    a = AN[k]
    if k == 0:
        return sg.m4(None, rig.R_SHOULDER) @ sg.hand_matrix(a, False)
    if k == 1:
        return sg.m4(None, rig.L_SHOULDER) @ sg.hand_matrix(a, True)
    return sg.mouth_matrix(a, MOUTH_ANCHOR)


def blade_points(k, M=None):
    """Garde (koiguchi, début de la lame), pointe, point tenu et repère (lame, tranchant) du sabre k posé par M."""
    a = AN[k]
    M = sword_rest(k) if M is None else M
    base = sg.apply(M, a["O"])
    tip = sg.apply(M, a["O"] + a["blade_len"] * a["eA"])
    hold = sg.apply(M, a["mouth_grip"] if k == 2 else a["grip"])
    eA = sg.unit(M[:3, :3] @ a["eA"])
    eU = sg.unit(M[:3, :3] @ a["eU"])
    return base, tip, hold, eA, eU


def socket_table():
    out = []
    for k, (sock, base, tipn, parent) in enumerate((("sword_right_socket", "right_blade_base", "right_blade_tip", "right_hand"),
                                                    ("sword_left_socket", "left_blade_base", "left_blade_tip", "left_hand"),
                                                    ("sword_mouth_socket", "mouth_blade_base", "mouth_blade_tip", "head"))):
        b, t, hold, eA, eU = blade_points(k)
        out.append((sock, tuple(hold), tuple(hold + 3.0 * eA), parent, False, eU))
        out.append((base, tuple(b), tuple(b + 1.5 * eA), sock, False, eU))
        out.append((tipn, tuple(t), tuple(t + 1.5 * eA), sock, False, eU))
    return out


CONTROLS = [  # nom, tête px, parent
    ("CTL_foot_R", (-1.9, 24, 0), None),
    ("CTL_foot_L", (1.9, 24, 0), None),
    ("CTL_knee_R", (-3.0, 18, -12), "root"),
    ("CTL_knee_L", (3.0, 18, -12), "root"),
    ("CTL_hand_R_plane", None, "chest"),
    ("CTL_hand_R", None, "CTL_hand_R_plane"),
    ("CTL_hand_L_plane", None, "chest"),
    ("CTL_hand_L", None, "CTL_hand_L_plane"),
    ("CTL_elbow_R", (-14, 10, 8), "chest"),
    ("CTL_elbow_L", (14, 10, 8), "chest"),
]


def _roll_x(eb):
    """Roulis : axe X local de l'os = +X de Blender (= x du modèle) quand c'est possible."""
    d = (eb.tail - eb.head).normalized()
    ref = Vector((1, 0, 0)).cross(d)
    if ref.length < 1e-6:
        ref = Vector((0, -1, 0))
    eb.align_roll(ref)


def build_armature():
    arm_data = bpy.data.armatures.new(ARM)
    arm = bpy.data.objects.new(ARM, arm_data)
    bpy.context.scene.collection.objects.link(arm)
    bpy.context.view_layer.objects.active = arm
    arm.select_set(True)
    bpy.ops.object.mode_set(mode="EDIT")
    eb = arm_data.edit_bones
    made = {}
    for name, h, tl, parent, conn in bone_table():
        b = eb.new(name)
        b.head, b.tail = bl(h), bl(tl)
        _roll_x(b)
        if parent:
            b.parent = made[parent]
            b.use_connect = conn
        made[name] = b
    for name, h, tl, parent, conn, eU in socket_table():
        b = eb.new(name)
        b.head, b.tail = bl(h), bl(tl)
        b.align_roll(Vector(SR @ Vector(eU)))     # Z local = tranchant
        b.parent = made[parent]
        made[name] = b
    for name, h, parent in CONTROLS:
        if h is None:
            side = name[9]
            h = tuple(_limb("right" if side == "R" else "left")[1])
        b = eb.new(name)
        b.head = bl(h)
        b.tail = bl(np.asarray(h) + np.array([0, 1.5, 0]))
        _roll_x(b)
        b.use_deform = False
        if parent:
            b.parent = made[parent]
        made[name] = b
    for name in ("right_grip_ik", "left_grip_ik"):
        made[name].use_deform = False
    made["head"].use_inherit_rotation = False
    bpy.ops.object.mode_set(mode="POSE")

    pb = arm.pose.bones
    for name in ("chest", "neck", "right_shoulder", "left_shoulder", "right_grip_ik", "left_grip_ik", "right_foot", "left_foot"):
        p = pb[name]
        p.lock_rotation = (True, True, True)
        p.lock_location = (True, True, True)
        p.lock_ik_x = p.lock_ik_y = p.lock_ik_z = True
    for name in pb.keys():
        pb[name].rotation_mode = "QUATERNION"
    for side in ("right", "left"):
        pb[side + "_wrist"].rotation_mode = "XYZ"         # = rot_zyx(x, y, z) du jeu
        fa = pb[side + "_forearm"]
        fa.lock_ik_y = fa.lock_ik_z = True
        fa.use_ik_limit_x = True
        fa.ik_min_x, fa.ik_max_x = -2.5, 0.0              # coude du jeu : Rx(-pli), pli de 0 à 2,5
        sh = pb[side + "_shin"]
        sh.lock_ik_y = sh.lock_ik_z = True
        sh.use_ik_limit_x = True
        sh.ik_min_x, sh.ik_max_x = 0.0, 2.6               # genou : Rx(+pli)
    for name in ("CTL_hand_R_plane", "CTL_hand_L_plane"):
        p = pb[name]
        p.rotation_mode = "XYZ"
        p["spin"] = 0.0
        p["rad"] = 0.0
        p["ph"] = 0.0
        for prop, lo, hi in (("spin", -1e4, 1e4), ("rad", 0.0, 4.0), ("ph", -10.0, 10.0)):
            ui = p.id_properties_ui(prop)
            ui.update(min=lo, max=hi)
    return arm


def _ik(pb, owner, target, pole, chain, pole_angle):
    c = pb[owner].constraints.new("IK")
    c.name = "IK"
    c.target = pb.id_data
    c.subtarget = target
    c.pole_target = pb.id_data
    c.pole_subtarget = pole
    c.pole_angle = pole_angle
    c.chain_count = chain
    c.use_stretch = False
    c.iterations = 800
    return c


def add_ik(arm, pole_arm, pole_leg):
    pb = arm.pose.bones
    _ik(pb, "right_grip_ik", "CTL_hand_R", "CTL_elbow_R", 3, pole_arm)
    _ik(pb, "left_grip_ik", "CTL_hand_L", "CTL_elbow_L", 3, pole_arm)
    _ik(pb, "right_shin", "CTL_foot_R", "CTL_knee_R", 2, pole_leg)
    _ik(pb, "left_shin", "CTL_foot_L", "CTL_knee_L", 2, pole_leg)


def _driver(target_id, path, index, expr, variables):
    fc = target_id.driver_add(path, index)
    d = fc.driver
    d.type = "SCRIPTED"
    for nm, bone, prop in variables:
        v = d.variables.new()
        v.name = nm
        v.type = "SINGLE_PROP"
        v.targets[0].id = target_id.id_data if hasattr(target_id, "id_data") else target_id
        v.targets[0].data_path = 'pose.bones["%s"]["%s"]' % (bone, prop)
    d.expression = expr
    return fc


def add_drivers(arm):
    """Moulinet : poignet (os wrist) x = spin ; cible IK de la main sur un cercle de rayon rad (px) du plan, à l'angle spin + ph.
    Le plan CTL_hand_*_plane est tourné pour que son axe local Y soit la normale du disque balayé par la lame."""
    pb = arm.pose.bones
    for side, ctl in (("right", "R"), ("left", "L")):
        plane = "CTL_hand_%s_plane" % ctl
        wrist = pb[side + "_wrist"]
        _driver(wrist, "rotation_euler", 0, "spin", [("spin", plane, "spin")])
        tgt = pb["CTL_hand_%s" % ctl]
        vs = [("spin", plane, "spin"), ("rad", plane, "rad"), ("ph", plane, "ph")]
        _driver(tgt, "location", 0, "rad/16*cos(spin+ph)", vs)
        _driver(tgt, "location", 2, "rad/16*sin(spin+ph)", vs)


# --------------------------------------------------------------------------- maillages (peau du joueur, sabres, fourreaux)

def _parent_keep(obj, arm, bone):
    mw = obj.matrix_world.copy()
    obj.parent = arm
    obj.parent_type = "BONE"
    obj.parent_bone = bone
    bpy.context.view_layer.update()
    obj.matrix_world = mw


def build_meshes(arm):
    arm.data.pose_position = "REST"
    bpy.context.view_layer.update()
    objs = {}
    for pname, _pivot, origin, size, uv, uv2 in msa.PLAYER[:2]:
        o = msa.part_object(pname, origin, size, uv, uv2)
        o.matrix_world = to_bl(np.eye(4))
        _parent_keep(o, arm, "head" if pname == "head" else "chest")
        objs[pname] = o
    for lname, (o0, s0, uv0, uv20, o1, s1, uv1, uv21) in rig.LIMBS.items():
        side = "right" if lname.startswith("right") else "left"
        if lname.endswith("arm"):
            pivot = rig.R_SHOULDER if side == "right" else rig.L_SHOULDER
            up_b, lo_b, knee = side + "_upper_arm", side + "_forearm", 4.0
        else:
            pivot = rig.R_HIP if side == "right" else rig.L_HIP
            up_b, lo_b, knee = side + "_thigh", side + "_shin", 6.0
        up = msa.part_object(lname + "_up", o0, s0, uv0, uv20)
        up.matrix_world = to_bl(sg.m4(None, pivot))
        _parent_keep(up, arm, up_b)
        lo = msa.part_object(lname + "_lo", o1, s1, uv1, uv21)
        lo.matrix_world = to_bl(sg.m4(None, pivot + np.array([0, knee, 0])))
        _parent_keep(lo, arm, lo_b)
        objs[lname + "_up"], objs[lname + "_lo"] = up, lo
    import make_sword_gear as gear
    belt_tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", "sword_belt.png")
    root, cubes = gear.belt_parts(msa.BELT["belt"])
    me.pack(cubes, 64)
    belt = me.build_blender(root, 64, 16, belt_tex, "belt")
    _parent_keep(belt, arm, "pelvis")
    objs["belt"] = belt
    for k in range(3):
        sid = REF[k]
        q = os.path.join(sg.CLIENT_ASSETS, "models", "sword", sid + "_scabbard.quads")
        tex = os.path.join(sg.CLIENT_ASSETS, "textures", "entity", "sword", sid + "_scabbard.png")
        saya = msa.faces_object("saya_%s" % sid, msa.read_quads(q), tex)
        S0 = msa.sheath_of("katana", k, AN[k], PR[k])
        saya.matrix_world = to_bl(S0)
        _parent_keep(saya, arm, "pelvis_sheath_socket")
        objs["saya_%d" % k] = saya
        sw = msa.item_object(sid)
        sw.name = "sword_" + sid
        sw.matrix_world = to_bl(sword_rest(k))
        _parent_keep(sw, arm, ("sword_right_socket", "sword_left_socket", "sword_mouth_socket")[k])
        objs["sword_%d" % k] = sw
    arm.data.pose_position = "POSE"
    return objs


def build_rig(pole_arm=None, pole_leg=None):
    sc = rs.setup_scene()
    sc.render.fps = FPS
    arm = build_armature()
    bpy.ops.object.mode_set(mode="OBJECT")
    objs = build_meshes(arm)
    add_drivers(arm)
    if pole_arm is not None:
        add_ik(arm, pole_arm, pole_leg)
    return sc, arm, objs
