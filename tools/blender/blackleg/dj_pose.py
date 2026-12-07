"""Jambe Noire : poses du personnage écrites dans le repère perso, et clés posées sur le squelette (dj_rig).

Une pose est un dict (px et degrés, repère perso de dj_rig : X vers la gauche, Y vers le haut, Z vers l'avant) :
  root      (x, y, z)            déplacement de tout le corps (sauts, élans) ; les cibles des pieds suivent
  root_rot  (tangage, lacet, roulis)  vrilles et saltos (lacet + = tourne vers la gauche, plusieurs tours possibles)
  hips      (x, y, z)            déplacement du bassin seul (les pieds restent posés : les genoux plient)
  pelvis, spine, chest, neck, head   (tangage, lacet, roulis) relatifs au parent ;
                                 tangage + = penche en avant, lacet + = tourne vers la gauche, roulis + = côté gauche monte
  arm.R / arm.L  dict :
     sh     (tangage, lacet, roulis) épaule (haussement), convention « côté » (voir plus bas)
     dir    (dehors, haut, avant)    direction du bras (coude) dans le repère du buste
     twist  rotation du bras sur lui-même (+ = vers l'extérieur) : oriente le pli du coude
     elbow  pli du coude (+ = l'avant-bras vient vers l'avant)
     hand   (tangage, lacet, roulis) poignet
  leg.R / leg.L  dict :
     pos    (dehors, hauteur, avant)  cheville dans le repère de la racine (repos : 1,9 ; 2 ; 0)
     rot    (tangage, lacet, roulis)  orientation du pied (repère de la racine) : tangage + = pointe vers le bas,
                                      lacet + = pointe vers l'extérieur
     lock   1 = le pied garde l'orientation `rot` (posé), 0 = il suit le tibia (coups de pied) et prend `toe`
     toe    tangage du pied par rapport au tibia quand lock < 1 (+ = pointe tendue)
     kspin  rotation du genou autour de l'axe hanche-cheville (+ = genou vers l'extérieur) ; kpole : pôle imposé
Convention « côté » : x = côté * dehors, lacet = côté * lacet, roulis = côté * roulis (côté = -1 à droite, +1 à gauche) ;
une pose se reflète donc en échangeant simplement R et L (mirror).
"""
import copy
import math

import bpy
from mathutils import Euler, Matrix, Quaternion, Vector

import dj_rig as R

SIDES = (("R", -1), ("L", 1))
CENTER = ("pelvis", "spine", "chest", "neck", "head")


def rot_ch(p=0.0, y=0.0, r=0.0):
    """Matrice 3x3 du repère perso : roulis, puis tangage, puis lacet."""
    return (Matrix.Rotation(math.radians(y), 3, "Y") @ Matrix.Rotation(math.radians(p), 3, "X")
            @ Matrix.Rotation(math.radians(r), 3, "Z"))


def arc_ch(a, b):
    a, b = Vector(a).normalized(), Vector(b).normalized()
    return a.rotation_difference(b).to_matrix()


def to_bl_quat(m_ch):
    return (R.C_CH @ m_ch @ R.C_CH.transposed()).to_quaternion()


# --------------------------------------------------------------------------------------------------- poses

def arm(dir=(0.0, -1.0, 0.0), elbow=0.0, twist=0.0, sh=(0, 0, 0), hand=(0, 0, 0)):
    return {"dir": list(dir), "elbow": elbow, "twist": twist, "sh": list(sh), "hand": list(hand)}


def leg(pos=(1.9, 2.0, 0.0), rot=(0, 0, 0), lock=1.0, toe=0.0, kspin=0.0, kpole=None):
    return {"pos": list(pos), "rot": list(rot), "lock": lock, "toe": toe, "kspin": kspin, "kpole": kpole}


def neutral():
    return {
        "root": [0.0, 0.0, 0.0], "root_rot": [0.0, 0.0, 0.0], "root_pivot": [0.0, 12.0, 0.0], "hips": [0.0, 0.0, 0.0],
        "pelvis": [0, 0, 0], "spine": [0, 0, 0], "chest": [0, 0, 0], "neck": [0, 0, 0], "head": [0, 0, 0],
        "arm.R": arm(), "arm.L": arm(), "leg.R": leg(), "leg.L": leg(),
    }


def pose(base=None, **kw):
    """Copie d'une pose avec des changements : pose(STANCE, chest=(..), **{"leg.R": {...}}) ; un dict de membre
    complète celui de la base (on ne change que les clés données)."""
    p = copy.deepcopy(base if base is not None else neutral())
    for k, v in kw.items():
        k = k.replace("_R", ".R").replace("_L", ".L") if k.startswith(("arm_", "leg_")) else k
        if isinstance(v, dict):
            p[k].update(copy.deepcopy(v))
        else:
            p[k] = list(v)
    return p


def mirror(p):
    q = copy.deepcopy(p)
    q["arm.R"], q["arm.L"] = q["arm.L"], q["arm.R"]
    q["leg.R"], q["leg.L"] = q["leg.L"], q["leg.R"]
    for k in ("root", "hips", "root_pivot"):
        q[k][0] = -q[k][0]
    for k in ("root_rot",) + CENTER:
        q[k][1], q[k][2] = -q[k][1], -q[k][2]
    return q


def lerp_pose(a, b, t):
    """Mélange linéaire de deux poses (pour fabriquer des poses intermédiaires)."""
    def mix(x, y):
        if isinstance(x, dict):
            return {k: mix(x[k], y[k]) for k in x}
        if isinstance(x, list):
            return [mix(u, v) for u, v in zip(x, y)]
        if x is None or y is None:
            return x if t < 0.5 else y
        return x + (y - x) * t
    return mix(a, b)


# --------------------------------------------------------------------------------------------------- géométrie

def hip_pos(p, s, side):
    """Hanche dans le repère de la racine (approché : bassin seul, comme le squelette)."""
    pel = Vector((0.0, 12.0, 0.0)) + Vector(p["hips"])
    return pel + rot_ch(*p["pelvis"]) @ Vector((side * 1.9, 0.0, 0.0))


def ankle_pos(p, s, side):
    o, h, f = p[f"leg.{s}"]["pos"]
    return Vector((side * o, h, f))


def side_rot(v, side):
    return (v[0], side * v[1], side * v[2])


def knee_pole(p, s, side):
    lg = p[f"leg.{s}"]
    if lg.get("kpole"):
        o, h, f = lg["kpole"]
        return Vector((side * o, h, f))
    hip, ank = hip_pos(p, s, side), ankle_pos(p, s, side)
    axis = ank - hip
    if axis.length < 1e-4:
        axis = Vector((0, -1, 0))
    axis.normalize()
    # avant de référence : entre l'orientation du pied et celle du bassin
    yaw = 0.5 * side * lg["rot"][1] + 0.5 * p["pelvis"][1] + 0.25 * side * 12.0
    fwd = Matrix.Rotation(math.radians(yaw), 3, "Y") @ Vector((0, 0, 1))
    k = arc_ch((0, -1, 0), axis) @ fwd           # le genou tourne avec la jambe (jambe levée devant -> genou en haut)
    k = Matrix.Rotation(math.radians(side * lg.get("kspin", 0.0)), 3, axis) @ k
    k = k - axis * k.dot(axis)
    if k.length < 1e-4:
        k = Vector((0, 1, 0))
    k.normalize()
    return (hip + ank) / 2 + k * 14.0


def reach(p, s, elev, azim=0.0, ext=0.97, toe=40.0, kspin=0.0):
    """Jambe tendue vers une direction (repère de la racine) : élévation (0 = devant à l'horizontale, + vers le haut),
    azimut (+ vers l'extérieur), ext = fraction de la longueur hanche-cheville (10 px). Pied libre, pointe tendue."""
    side = -1 if s == "R" else 1
    hip = hip_pos(p, s, side)
    e, a = math.radians(elev), math.radians(azim * side)
    d = Vector((math.sin(a) * math.cos(e), math.sin(e), math.cos(a) * math.cos(e)))
    ank = hip + d * 10.0 * ext
    p[f"leg.{s}"] = leg(pos=(ank.x * side, ank.y, ank.z), lock=0.0, toe=toe, kspin=kspin)
    return p


def chamber(p, s, up=7.0, fwd=3.0, out=1.9, toe=25.0, kspin=0.0):
    """Jambe armée (genou monté, pied libre) : `up` = hauteur de la cheville comme si la hanche était à 12 px (elle suit
    donc le bassin quand il monte ou descend), `fwd` = avance de la cheville devant la hanche."""
    side = -1 if s == "R" else 1
    hip = hip_pos(p, s, side)
    p[f"leg.{s}"] = leg(pos=(out, hip.y - 12.0 + up, hip.z + fwd), lock=0.0, toe=toe, kspin=kspin)
    return p


# --------------------------------------------------------------------------------------------------- application

def apply_pose(rig, p):
    pb = rig.pose.bones
    rt = pb["root"]
    rr = p["root_rot"]
    # la racine tourne autour du pivot (bassin par défaut : saltos, vrilles), pas autour des pieds
    piv = Vector(p.get("root_pivot", (0.0, 12.0, 0.0)))
    rt.location = (Vector(p["root"]) + piv - rot_ch(*rr) @ piv) * R.PX
    rt.rotation_euler = Euler((math.radians(rr[0]), math.radians(rr[1]), math.radians(rr[2])), "ZXY")
    R.set_bone_offset(rig, "pelvis", R.ch_to_bl(p["hips"]))
    for b in CENTER:
        R.set_bone_rot(rig, b, to_bl_quat(rot_ch(*p[b])))
    for s, side in SIDES:
        a = p[f"arm.{s}"]
        R.set_bone_rot(rig, f"shoulder.{s}", to_bl_quat(rot_ch(*side_rot(a["sh"], side))))
        o, u, f = a["dir"]
        d = Vector((side * o, u, f))
        m = arc_ch((0, -1, 0), d) @ Matrix.Rotation(math.radians(side * a["twist"]), 3, "Y")
        R.set_bone_rot(rig, f"upper_arm.{s}", to_bl_quat(m))
        R.set_bone_rot(rig, f"forearm.{s}", to_bl_quat(rot_ch(-a["elbow"], 0, 0)))
        R.set_bone_rot(rig, f"hand.{s}", to_bl_quat(rot_ch(*side_rot(a["hand"], side))))
        lg = p[f"leg.{s}"]
        ank = ankle_pos(p, s, side)
        R.set_bone_offset(rig, f"ik_foot.{s}", R.ch_to_bl(ank - Vector((side * 1.9, 2.0, 0.0))))
        R.set_bone_rot(rig, f"ik_foot.{s}", to_bl_quat(rot_ch(*side_rot(lg["rot"], side))))
        R.set_bone_rot(rig, f"foot.{s}", to_bl_quat(rot_ch(lg.get("toe", 0.0), 0, 0)))
        pole = knee_pole(p, s, side)
        R.set_bone_offset(rig, f"pole_knee.{s}", R.ch_to_bl(pole - Vector((side * 2.5, 6.0, 14.0))))
        foot_lock(rig, s).influence = max(0.0, min(1.0, lg["lock"]))


def foot_lock(rig, s):
    return [c for c in rig.pose.bones[f"foot.{s}"].constraints if c.type == "COPY_ROTATION"][0]


KEYED_ROT = list(CENTER) + [f"{b}.{s}" for s, _ in SIDES for b in ("shoulder", "upper_arm", "forearm", "hand", "ik_foot", "foot")]
KEYED_LOC = ["pelvis"] + [f"{b}.{s}" for s, _ in SIDES for b in ("ik_foot", "pole_knee")]


def key_pose(rig, frame, p, prev_quats):
    """Pose et enregistre une clé complète (tous les canaux) ; garde les quaternions dans le même hémisphère que la clé
    précédente (sinon l'interpolation ferait le grand tour)."""
    apply_pose(rig, p)
    pb = rig.pose.bones
    rt = pb["root"]
    rt.keyframe_insert("location", frame=frame)
    rt.keyframe_insert("rotation_euler", frame=frame)
    for b in KEYED_ROT:
        q = pb[b].rotation_quaternion.copy()
        if b in prev_quats and prev_quats[b].dot(q) < 0:
            q.negate()
            pb[b].rotation_quaternion = q
        prev_quats[b] = q.copy()
        pb[b].keyframe_insert("rotation_quaternion", frame=frame)
    for b in KEYED_LOC:
        pb[b].keyframe_insert("location", frame=frame)
    for s, _ in SIDES:
        foot_lock(rig, s).keyframe_insert("influence", frame=frame)


def action_fcurves(action):
    try:
        return list(action.fcurves)
    except Exception:
        pass
    out = []
    for layer in action.layers:
        for strip in layer.strips:
            for cb in strip.channelbags:
                out.extend(cb.fcurves)
    return out


def set_key_style(action, frame, style):
    """Forme de la courbe autour d'une clé : smooth (amorti), auto (lisse, traverse), snap (arrivée franche : coup qui
    touche), hit (cassure nette des deux côtés), hold (figé jusqu'à la clé suivante), lin."""
    for fc in action_fcurves(action):
        for kp in fc.keyframe_points:
            if abs(kp.co.x - frame) > 1e-3:
                continue
            kp.interpolation = "BEZIER"
            if style == "smooth":
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
            elif style == "auto":
                kp.handle_left_type = kp.handle_right_type = "AUTO"
            elif style == "snap":
                kp.handle_left_type = "VECTOR"
                kp.handle_right_type = "AUTO_CLAMPED"
            elif style == "hit":
                kp.handle_left_type = kp.handle_right_type = "VECTOR"
            elif style == "hold":
                kp.interpolation = "CONSTANT"
            elif style == "lin":
                kp.interpolation = "LINEAR"


def build_action(rig, anim):
    """anim : dict name, frames, loop, keys [(image, pose, style)], events [(image, nom)]. Crée l'action (60 i/s)."""
    if rig.animation_data is None:
        rig.animation_data_create()
    act = bpy.data.actions.new(anim["name"])
    act.use_fake_user = True
    rig.animation_data.action = act
    prev = {}
    keys = sorted(anim["keys"], key=lambda k: k[0])
    for frame, p, style in keys:
        key_pose(rig, frame, p, prev)
    act = rig.animation_data.action
    for frame, p, style in keys:
        set_key_style(act, frame, style)
    for fc in action_fcurves(act):
        if anim.get("loop"):
            fc.modifiers.new("CYCLES")
        fc.update()
    act["frames"] = anim["frames"]
    act["loop"] = bool(anim.get("loop", False))
    for i, (frame, name) in enumerate(anim.get("events", [])):
        m = act.pose_markers.new(name)
        m.frame = int(frame)
    try:
        act.frame_range = (0, anim["frames"])
        act.use_frame_range = True
    except Exception:
        pass
    return act


def use_action(rig, act):
    rig.animation_data.action = act
    try:
        if act.slots:
            rig.animation_data.action_slot = act.slots[0]
    except Exception:
        pass
