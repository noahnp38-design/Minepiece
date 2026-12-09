"""Animation du Sanzen Sekai (60 images/s, images 0 à 210 = 70 ticks du jeu), posée sur le rig de sz_rig.

Clés Bézier sur les contrôles (racine, bassin, torse, tête, cibles IK des pieds et des mains, pôles), moulinet
paramétrique (propriété spin du plan de chaque main : poignet x = spin, courbe Bézier dont les poignées donnent la
vitesse exacte ; axe du disque fixe par rapport au sol ; lames inclinées vers l'avant par l'os main enfant du poignet),
poignets résolus image par image hors du moulinet (lame et tranchant voulus, tranchant toujours en tête du mouvement). Marqueurs : START 0, STANCE_READY 30, WINDMILL_START 30, WINDMILL_MAX_SPEED 112, DASH_START 112,
SLASH_START 157, IMPACT 162, SLASH_END 170, RECOVERY_END 210.

Écriture des points : P(avant, droite, haut) px autour du cou dans le repère du torse au repos (cibles des mains,
pôles des coudes : enfants du torse) ; F(avant, droite, haut) px au sol (pieds, dans l'espace de l'armature : un pied
posé ne glisse pas pendant la course) ; directions D(avant, droite, haut).
"""
import math

import bpy
import numpy as np
from mathutils import Matrix, Quaternion, Vector

import sz_rig as R
import sz_export as X
import sword_tech_rig as rig
import sword_gear_common as sg

P, D, F = rig.P, rig.D, rig.F
FRAMES = 210
MARKERS = [("START", 0), ("STANCE_READY", 30), ("WINDMILL_START", 30), ("WINDMILL_MAX_SPEED", 112), ("DASH_START", 112),
           ("SLASH_START", 157), ("IMPACT", 162), ("SLASH_END", 170), ("RECOVERY_END", 210)]
EA_H = sg.unit(sg.hand_matrix(R.AN[0], False)[:3, :3] @ R.AN[0]["eA"])     # lame dans le repère de la main
EU_H = sg.unit(sg.hand_matrix(R.AN[0], False)[:3, :3] @ R.AN[0]["eU"])     # tranchant
H_FRAME = np.column_stack([EA_H, EU_H, np.cross(EA_H, EU_H)])
TOTAL_PX = 192.0          # course : 12 blocs
STRIKE_INFO = {}


# --------------------------------------------------------------------------- outils de clés

def rest(arm, name):
    return arm.data.bones[name].matrix_local


def basis_rot(arm, name, Rm):
    """Rotation voulue dans le repère du modèle (relative au parent, ou absolue pour la tête) -> rotation de base."""
    Lr = rest(arm, name).to_3x3().normalized()
    Rb = R.SR @ Matrix([list(r) for r in Rm]) @ R.SR.transposed()
    return Lr.inverted() @ Rb @ Lr


def basis_loc(arm, name, delta_px):
    Lr = rest(arm, name).to_3x3().normalized()
    return Lr.inverted() @ (R.SR @ Vector(delta_px)) / 16.0


def key(pb, path, frame, interp="BEZIER"):
    pb.keyframe_insert(path, frame=frame)


_QPREV = {}


def key_rot(arm, name, Rm, frame):
    pb = arm.pose.bones[name]
    q = basis_rot(arm, name, Rm).to_quaternion()
    prev = _QPREV.get(name)
    if prev is not None and prev.dot(q) < 0:
        q.negate()
    _QPREV[name] = q
    pb.rotation_quaternion = q
    pb.keyframe_insert("rotation_quaternion", frame=frame)


def key_loc(arm, name, delta_px, frame):
    pb = arm.pose.bones[name]
    pb.location = basis_loc(arm, name, delta_px)
    pb.keyframe_insert("location", frame=frame)


def head_px(arm, name):
    return R.model_pt(arm.data.bones[name].head_local)


def ryxz(x, y, z):
    return sg.ry(y) @ sg.rx(x) @ sg.rz(z)


def smooth(x):
    x = min(1.0, max(0.0, x))
    return x * x * (3 - 2 * x)


def interp(keys, f):
    """Clés (image, valeur[, 'lin'|'out'|'in']) -> valeur à l'image f (tuples interpolés composante par composante)."""
    if f <= keys[0][0]:
        return np.array(keys[0][1], dtype=np.float64)
    for k0, k1 in zip(keys, keys[1:]):
        if k0[0] <= f <= k1[0]:
            x = (f - k0[0]) / max(1e-9, k1[0] - k0[0])
            e = k1[2] if len(k1) > 2 else "smooth"
            x = x if e == "lin" else (1 - (1 - x) ** 2 if e == "out" else (x * x if e == "in" else smooth(x)))
            return np.array(k0[1], dtype=np.float64) * (1 - x) + np.array(k1[1], dtype=np.float64) * x
    return np.array(keys[-1][1], dtype=np.float64)


def set_bezier(arm, handle="AUTO_CLAMPED"):
    ad = arm.animation_data
    if not ad or not ad.action:
        return
    for fc in fcurves(ad.action):
        for kp in fc.keyframe_points:
            kp.interpolation = "BEZIER"
            if kp.handle_left_type not in ("FREE", "ALIGNED"):
                kp.handle_left_type = kp.handle_right_type = handle
        fc.update()


def fcurves(action):
    """F-curves d'une action (Blender 4.4+ : calques / bandes / sacs de canaux)."""
    if hasattr(action, "fcurves") and len(getattr(action, "fcurves", [])):
        return list(action.fcurves)
    out = []
    for layer in getattr(action, "layers", []):
        for strip in layer.strips:
            for bag in strip.channelbags:
                out.extend(bag.fcurves)
    return out


def drop_after(fc, f0):
    for i in range(len(fc.keyframe_points) - 1, -1, -1):
        if fc.keyframe_points[i].co[0] > f0:
            fc.keyframe_points.remove(fc.keyframe_points[i])
    fc.update()


def find_fc(arm, path, index=0):
    for fc in fcurves(arm.animation_data.action):
        if fc.data_path == path and fc.array_index == index:
            return fc
    return None


# --------------------------------------------------------------------------- course (root motion)

def root_profile():
    """Distance parcourue (px) image par image : départ explosif à 112, plein régime, freinage dans la coupe, glissade."""
    vk = [(112, 0.0), (117, 3.6), (121, 4.9), (150, 4.9), (157, 4.2), (162, 3.0), (168, 1.2), (174, 0.0)]
    fs = np.arange(0, FRAMES + 1, 0.05)
    v = np.array([interp([(a, b) for a, b in vk], f)[()] if 112 <= f <= 174 else 0.0 for f in fs])
    d = np.concatenate([[0.0], np.cumsum(0.5 * (v[1:] + v[:-1]) * 0.05)])
    d *= TOTAL_PX / d[-1]
    return lambda f: float(np.interp(f, fs, d))


# --------------------------------------------------------------------------- chorégraphie

PELVIS = [  # image, (avant, droite, haut) px, (bascule, tour, roulis)
    (0, (0, 0, 0), (0, 0, 0)),
    (12, (0.3, -0.2, -0.8), (0.03, 0.0, 0.0)),
    (22, (-0.3, 0.3, -1.9), (0.07, -0.05, 0.02)),
    (30, (-0.4, 0.3, -2.0), (0.07, -0.04, 0.02)),
    (75, (-0.5, 0.3, -2.1), (0.08, -0.04, 0.02)),
    (104, (-0.7, 0.2, -2.4), (0.09, -0.03, 0.01)),
    (110, (-1.0, 0.1, -2.9), (0.12, -0.02, 0.0)),      # appel : on s'abaisse avant de partir
    (116, (0.8, 0.0, -2.2), (0.21, 0.0, 0.0)),
    (124, (0.5, -0.2, -2.8), (0.22, 0.04, 0.0)),
    (130, (1.0, 0.0, -1.7), (0.22, 0.0, 0.0)),
    (137, (0.5, 0.2, -2.8), (0.22, -0.04, 0.0)),
    (143, (1.0, 0.0, -1.7), (0.22, 0.0, 0.0)),
    (150, (0.5, -0.2, -2.7), (0.22, 0.04, 0.0)),
    (154, (0.9, 0.0, -2.5), (0.22, 0.0, 0.0)),
    (157, (1.1, 0.0, -2.7), (0.23, -0.02, 0.0)),
    (162, (1.4, -0.2, -3.5), (0.26, 0.06, -0.01)),
    (166, (1.2, -0.3, -4.2), (0.29, 0.08, -0.02)),
    (170, (1.0, -0.3, -4.5), (0.30, 0.08, -0.02)),
    (180, (1.0, -0.3, -4.4), (0.29, 0.07, -0.02)),
    (194, (0.4, -0.1, -2.1), (0.12, 0.03, 0.0)),
    (210, (0, 0, 0), (0, 0, 0)),
]
TORSO = [  # image, (penché, tourné, incliné)
    (0, (0, 0, 0)), (12, (0.03, 0, 0)), (22, (0.08, 0.04, 0)), (30, (0.09, 0.04, 0)), (75, (0.10, 0.03, 0)),
    (104, (0.11, 0.0, 0)), (110, (0.13, 0.0, 0)), (116, (0.15, 0.0, 0)), (124, (0.16, 0.03, 0)), (137, (0.16, -0.03, 0)),
    (150, (0.16, 0.02, 0)), (154, (0.15, 0.0, 0)), (157, (0.14, -0.02, 0)), (159, (0.16, 0.0, 0.0)),
    (162, (0.22, 0.06, -0.01)), (166, (0.28, 0.08, -0.02)), (170, (0.30, 0.08, -0.02)), (180, (0.29, 0.07, -0.02)),
    (194, (0.10, 0.03, 0)), (210, (0, 0, 0)),
]
HEAD = [  # image, (x, y, z) absolus (s'ajoutent au regard dans le jeu) ; y : la tête tourne pour la coupe du sabre de bouche
    (0, (0, 0, 0)), (22, (0.05, 0, 0)), (30, (0.06, 0.02, 0)), (104, (0.05, 0.0, 0)), (112, (0.0, 0, 0)), (150, (-0.04, 0, 0)),
    (154, (-0.04, -0.30, 0.03)), (157, (-0.04, -0.42, 0.04)), (159, (-0.04, -0.10, 0.01)), (162, (-0.02, 0.36, -0.03)),
    (166, (0.0, 0.55, -0.04)), (170, (0.02, 0.52, -0.04)), (180, (0.02, 0.48, -0.03)), (194, (0.05, 0.10, 0)), (210, (0, 0, 0)),
]

# mains (point tenu, repère du torse ; portée du bras du jeu : 10,4 px depuis l'épaule P(0, ±5, -2)) et pôles des coudes.
# Moulinet : mains à la même profondeur (les lames inclinées vers l'avant passent devant l'autre main). Freinage (149) :
# main gauche plus haute, la lame gauche passe au-dessus de l'avant-bras droit. Garde croisée : main droite 2,8 px
# devant la gauche, les lames se croisent sans se toucher. Réglages vérifiés par sz_export.collisions (marge 0,3 px).
A_R, A_L = P(9.6, 4.6, -0.4), P(8.6, -4.6, -0.6)
HANDS = {
    "R": [(12, P(4.5, 4.5, -9.5)), (22, P(8.0, 4.6, -3.0)), (30, A_R), (75, P(9.4, 4.6, -0.4)), (104, P(9.4, 4.6, -0.2)),
          (112, P(9.2, 4.6, 0.6)), (146, P(9.2, 4.6, 1.2)), (149, P(9.6, 3.8, -2.0)), (151, P(9.8, 3.5, -1.0)),
          (152, P(9.8, 3.4, -0.2)),
          (157, P(9.8, 3.4, -0.4)), (159, P(9.8, 4.6, -0.6)), (161, P(9.6, 6.2, -0.9)), (162, P(9.3, 7.0, -1.0)),
          (164, P(7.8, 8.4, -1.4)), (167, P(5.0, 9.2, -2.0)), (170, P(3.0, 9.4, -2.4)), (180, P(3.0, 9.5, -2.6)),
          (194, P(6.0, 6.0, -6.0))],
    "L": [(12, P(4.5, -4.5, -9.5)), (22, P(7.6, -4.6, -3.2)), (30, A_L), (75, P(9.4, -4.6, -0.4)), (104, P(9.4, -4.6, -0.2)),
          (112, P(9.2, -4.6, 0.6)), (146, P(9.2, -4.6, 1.0)), (149, P(7.2, -3.8, 1.6)), (152, P(7.0, -3.4, -0.4)),
          (157, P(7.0, -3.4, -0.6)), (159, P(7.6, -4.6, -0.8)), (161, P(8.4, -6.2, -1.1)), (162, P(8.6, -7.0, -1.2)),
          (164, P(7.6, -8.4, -1.6)), (167, P(4.8, -9.2, -2.2)), (170, P(2.8, -9.4, -2.6)), (180, P(2.8, -9.5, -2.8)),
          (194, P(5.5, -6.0, -6.4))],
}
ELBOWS = {
    "R": [(0, P(-6, 9, -6)), (22, P(-2, 10, -7)), (30, P(1, 11, -7)), (147, P(1, 11, -7)), (152, P(2, 10, -7)),
          (157, P(2, 10, -7)), (162, P(2, 11, -5)), (170, P(-6, 10, -5)), (180, P(-6, 10, -5)), (210, P(-6, 9, -6))],
    "L": [(0, P(-6, -9, -6)), (22, P(-2, -10, -7)), (30, P(1, -11, -7)), (147, P(1, -11, -7)), (152, P(2, -10, -7)),
          (157, P(2, -10, -7)), (162, P(2, -11, -5)), (170, P(-6, -10, -5)), (180, P(-6, -10, -5)), (210, P(-6, -9, -6))],
}

# Moulinet. Disques réglés par rapport au SOL (et non au torse qui se penche pendant la course) : normale vers l'avant,
# un peu vers l'intérieur et vers le haut (le bas du disque passe devant les jambes). Les lames sont en plus inclinées
# vers l'avant (RAKE, rotation de la main autour du tranchant) : elles balaient un cône ouvert vers l'avant, ce qui
# relève le bas du cercle (sol) sans ramener le haut vers la tête. Lames de 18,7 px pour des bras de 10,4 px : sans
# cela le bas du cercle touche le sol.
TILT_IN = math.radians(6)
TILT_UP = [(30, math.radians(2)), (60, math.radians(10)), (112, math.radians(10)), (122, math.radians(13)),
           (147, math.radians(13))]
TILT_UP_SIDE = {"R": 0.0, "L": 0.0}                      # écart de chaque disque (rad), atteint à l'image 60
RAKE = {"R": math.radians(22), "L": math.radians(22)}
RAKE_KEYS = [(0, 0.0), (36, 0.0), (62, 1.0), (144, 1.0), (151, 0.0), (210, 0.0)]   # fraction de RAKE


def axis_world(side, f):
    """Axe de rotation du sabre (repère du modèle, course retirée : le sol est horizontal). Main gauche : sens opposé."""
    up = float(interp(TILT_UP, f)) + TILT_UP_SIDE[side] * min(1.0, max(0.0, (f - 30) / 30.0))
    n = D(math.cos(TILT_IN) * math.cos(up), (-1.0 if side == "R" else 1.0) * math.sin(TILT_IN), math.sin(up))
    return n if side == "R" else -n


AX_WM = {s: axis_world(s, 75) for s in ("R", "L")}        # orientation nominale du plan de contrôle (petit cercle)
BLADE_A = {"R": D(0.12, -0.5, 0.86), "L": D(0.12, 0.5, 0.86)}      # « A » : lames levées, croisées au-dessus des mains
# Garde croisée (fin du moulinet, 152-157) : lames en X devant le menton, pointes vers le haut et l'extérieur opposé,
# sous le sabre de bouche côté gauche. Puis ouverture : diagonale de la main droite (haut-gauche -> devant -> arrière
# droite), coupe complémentaire de la main gauche en miroir.
BLADE_COCK = {"R": D(0.05, -0.85, 0.52), "L": D(-0.05, 0.85, 0.52)}
BLADE_FWD = {"R": D(0.88, 0.36, 0.30), "L": D(0.88, -0.34, 0.26)}         # lames devant à l'impact (162) : le corps
                                                                         # penché (27°) les ramène à l'horizontale
SWEEP_AFTER = math.radians(118)                                          # de l'impact à la pose finale (170)
AX_CUT = {s: sg.unit(np.cross(BLADE_COCK[s], BLADE_FWD[s])) for s in ("R", "L")}
BLADE_MID_RECOVER = {"R": (D(0.75, 0.55, -0.2), D(0.3, -0.1, 0.95)), "L": (D(0.75, -0.55, -0.2), D(0.3, 0.1, 0.95))}
STOP, COCK = 152, 157
LAND_R = 1.7          # angle parcouru par le sabre droit pendant le freinage 147-152 (rad)

# vitesse du moulinet (tours par image) et rayon du petit cercle des mains (px)
OMEGA = [(30, 0.0), (50, 0.022), (75, 0.055), (100, 0.10), (112, 0.12), (147, 0.13)]
LAG = [(30, 0.0), (62, 0.6 * math.pi), (158, 0.6 * math.pi)]       # main gauche décalée (réglé : lames jamais en contact)
RAD = [(0, 0.0), (30, 0.0), (50, 0.6), (75, 1.0), (100, 1.2), (112, 1.2), (138, 0.8), (147, 0.0), (210, 0.0)]

def spin_curve():
    fs = np.arange(30, 159, 0.05)
    w = np.array([interp(OMEGA, f)[()] for f in fs]) * 2 * math.pi
    th = np.concatenate([[0.0], np.cumsum(0.5 * (w[1:] + w[:-1]) * 0.05)])
    return (lambda f: float(np.interp(f, fs, th))), (lambda f: float(np.interp(f, fs, w)))


# --------------------------------------------------------------------------- poignets

def wrist_from(R_fore, b, e):
    """Rotation du poignet (repère de l'avant-bras) qui met la lame sur b et le tranchant sur e (repère du modèle)."""
    e = sg.unit(e - b * (e @ b))
    T = np.column_stack([b, e, np.cross(b, e)])
    return R_fore.T @ T @ H_FRAME.T


def unwrap_xyz(br, prev):
    return X.pick(br, prev)


def frame_slerp(fr0, fr1, x):
    """Interpole deux repères (lame, tranchant) par quaternions."""
    def q(fr):
        b, e = fr
        e = sg.unit(e - b * (e @ b))
        return Matrix([list(r) for r in np.column_stack([b, e, np.cross(b, e)])]).to_quaternion()
    q0, q1 = q(fr0), q(fr1)
    if q0.dot(q1) < 0:
        q1.negate()
    M = np.array(q0.slerp(q1, x).to_matrix())
    return M[:, 0], M[:, 1]


def transport(u, a0, a1):
    """Déplace u (perpendiculaire à a0) par la rotation minimale qui amène a0 sur a1."""
    ax = np.cross(a0, a1)
    s = np.linalg.norm(ax)
    if s < 1e-9:
        return sg.unit(u - a1 * (u @ a1))
    ang = math.atan2(s, a0 @ a1)
    Rm = np.array(Matrix.Rotation(ang, 3, Vector(ax / s)))
    v = Rm @ u
    return sg.unit(v - a1 * (v @ a1))


def angle_in(c, u, a):
    w = np.cross(a, u)
    return math.atan2(c @ w, c @ u)


def hermite(t0, p0, m0, t1, p1, m1, t):
    h = t1 - t0
    s = (t - t0) / h
    h00, h10, h01, h11 = 2 * s ** 3 - 3 * s ** 2 + 1, s ** 3 - 2 * s ** 2 + s, -2 * s ** 3 + 3 * s ** 2, s ** 3 - s ** 2
    return h00 * p0 + h10 * h * m0 + h01 * p1 + h11 * h * m1


# --------------------------------------------------------------------------- pose de repos du jeu (sabres sortis)

def idle_targets():
    """Pose « Santoryu sortis » du jeu (ARM_REST, poignets 0) : points tenus et repères des lames."""
    out = {}
    for side, left in (("R", False), ("L", True)):
        p = rig.ARM_REST.copy()
        _A, E, H = rig.arm_chain(np.eye(4), left, p)
        grip = rig.hand_point(E, left)
        Rh = H[:3, :3]
        out[side] = (grip, sg.unit(Rh @ EA_H), sg.unit(Rh @ EU_H))
    return out


# --------------------------------------------------------------------------- pose des clés

def animate(arm, sc):
    """Pose toutes les clés. Retourne les infos utiles (profil de course, marqueurs)."""
    _QPREV.clear()
    sc.frame_start, sc.frame_end = 0, FRAMES
    sc.render.fps = R.FPS
    for nm, f in MARKERS:
        sc.timeline_markers.new(nm, frame=f)
    arm.animation_data_create()
    arm.animation_data.action = bpy.data.actions.new("SanzenSekai")
    dist = root_profile()
    idle = idle_targets()

    # racine (course) : clés toutes les 3 images pendant la course
    for f in [0, 110] + list(range(112, 177, 3)) + [176, 210]:
        key_loc(arm, "root", (0, 0, -dist(f)), f)
    # bassin, torse, tête
    for f, off, rr in PELVIS:
        key_loc(arm, "pelvis", P(off[0], off[1], off[2]) - P(0, 0, 0), f)
        key_rot(arm, "pelvis", ryxz(*rr), f)
    for f, (lean, tw, roll) in TORSO:
        key_rot(arm, "spine", ryxz(lean, tw, roll), f)
    for f, hd in HEAD:
        key_rot(arm, "head", rig.rot_zyx(*hd), f)

    # pieds (espace de l'armature, px du modèle) et genoux
    feet = foot_keys(dist)
    for side, keys in feet.items():
        name = "CTL_foot_" + side
        h = head_px(arm, name)
        for f, p in keys:
            key_loc(arm, name, p - h, f)
    for side in ("R", "L"):
        name = "CTL_knee_" + side
        key_loc(arm, name, np.zeros(3), 0)

    # mains (repère du torse) et coudes
    for side in ("R", "L"):
        plane = "CTL_hand_%s_plane" % side
        h = head_px(arm, plane)
        keys = [(0, idle[side][0])] + HANDS[side] + [(210, idle[side][0])]
        for f, p in keys:
            key_loc(arm, plane, p - h, f)
        # plan du moulinet : Y local = normale du disque (rotation minimale depuis Y)
        n = AX_WM[side] if side == "R" else -AX_WM[side]
        y = np.array([0.0, 1.0, 0.0])
        Rq = Vector(y).rotation_difference(Vector(n))
        pb = arm.pose.bones[plane]
        pb.rotation_euler = Rq.to_euler("XYZ")
        pb.keyframe_insert("rotation_euler", frame=0)
        eb = "CTL_elbow_" + side
        he = head_px(arm, eb)
        for f, p in ELBOWS[side]:
            key_loc(arm, eb, p - he, f)
        for f, r in RAD:
            pb["rad"] = float(r)
            pb.keyframe_insert('["rad"]', frame=f)
    set_bezier(arm)
    return {"dist": dist, "idle": idle, "feet": feet}


def foot_keys(dist):
    """Pieds : garde décalée (gauche devant), trois appuis de course (droite 124, gauche 137, droite 150), fente glissée
    de la coupe (gauche devant de 159 à 174, droite derrière), retour à la garde du jeu."""
    R0, L0 = F(0, 1.9), F(0, -1.9)
    Rs, Ls = F(-3.0, 3.4), F(3.2, -3.0)

    def at(f, rel, r, u=0.0):
        return F(dist(f) + rel, r, u)
    keysR = [(0, R0), (14, R0), (19, F(-1.6, 2.8, 0.8)), (24, Rs), (110, Rs), (112, Rs),
             (114, at(114, -2.5, 3.0, 1.2)), (117, at(117, -4.0, 2.6, 5.5)), (120, at(120, 1.0, 2.4, 6.0)),
             (122, at(122, 5.0, 2.2, 2.2))]
    c1 = dist(124.5)
    keysR += [(123, F(c1, 2.2)), (126, F(c1, 2.2)), (128, at(128, -6.0, 2.4, 3.5)), (132, at(132, -3.0, 2.6, 7.5)),
              (136, at(136, 1.5, 2.4, 6.5)), (140, at(140, -1.0, 2.4, 7.0)), (145, at(145, 3.5, 2.3, 4.5)),
              (148, at(148, 5.5, 2.2, 1.5))]
    c3 = dist(150.5)
    keysR += [(149, F(c3, 2.2)), (152, F(c3, 2.2)), (155, at(155, -4.0, 2.6, 4.0)), (159, at(159, -6.0, 3.0, 3.5)),
              (163, at(163, -10.0, 3.4, 0.8)), (166, at(166, -11.0, 3.6, 0.0)), (174, at(174, -11.0, 3.6, 0.0)),
              (180, at(180, -11.0, 3.6, 0.0))]
    end = dist(210)
    keysR += [(192, at(192, -11.0, 3.6, 0.0)), (198, F(end - 4.0, 2.6, 2.5)), (204, F(end, 1.9, 0.6)), (208, F(end, 1.9))]
    keysL = [(0, L0), (6, L0), (11, F(1.2, -2.4, 1.6)), (16, Ls), (110, Ls), (116, Ls), (118, at(118, -6.0, -2.6, 2.0)),
             (122, at(122, -4.0, -2.6, 7.0)), (127, at(127, 0.0, -2.4, 7.0)), (132, at(132, 4.0, -2.3, 3.5)),
             (135, at(135, 5.5, -2.2, 1.0))]
    c2 = dist(137.5)
    keysL += [(136, F(c2, -2.2)), (139, F(c2, -2.2)), (141, at(141, -6.0, -2.4, 3.5)), (145, at(145, -3.0, -2.6, 7.0)),
              (150, at(150, 1.0, -2.6, 6.5)), (155, at(155, 5.0, -3.0, 4.0)), (158, at(158, 7.5, -3.2, 1.2)),
              (159, at(159, 8.0, -3.2, 0.0)), (166, at(166, 7.0, -3.4, 0.0)), (174, at(174, 6.5, -3.4, 0.0)),
              (180, at(180, 6.5, -3.4, 0.0)), (186, at(186, 6.5, -3.4, 0.0)), (192, F(end + 2.0, -2.4, 1.6)),
              (198, F(end, -1.9, 0.0)), (210, F(end, -1.9))]
    keysR += [(210, F(end, 1.9))]
    return {"R": keysR, "L": keysL}


def evaluate(sc, arm, f):
    sc.frame_set(int(math.floor(f)), subframe=f - math.floor(f))
    return X.deforms(arm)


def wrist_axis_yz(R_fore, a, prev_yz):
    """(y, z) du poignet qui portent l'axe x de la main sur a (repère du modèle), branche la plus proche de prev_yz."""
    n = R_fore.T @ a
    y = math.asin(max(-1.0, min(1.0, -n[2])))
    z = math.atan2(n[1], n[0])
    best, cost = None, 1e9
    for cy, cz in ((y, z), (math.pi - y, z + math.pi)):
        cy, cz = X.near(cy, prev_yz[0]), X.near(cz, prev_yz[1])
        c = (cy - prev_yz[0]) ** 2 + (cz - prev_yz[1]) ** 2
        if c < cost:
            best, cost = (cy, cz), c
    return best


def rake_matrix(side, ang):
    """Inclinaison de la lame vers l'avant du disque : rotation autour du tranchant (repère de la main)."""
    phi = -ang if side == "R" else ang
    return np.array(Matrix.Rotation(phi, 3, Vector(EU_H)))


def key_wrist(wrist, plane, f, x=None, y=None, z=None):
    if x is not None:
        plane["spin"] = float(x)
        plane.keyframe_insert('["spin"]', frame=f)
    if y is not None:
        wrist.rotation_euler[1], wrist.rotation_euler[2] = float(y), float(z)
        wrist.keyframe_insert("rotation_euler", index=1, frame=f)
        wrist.keyframe_insert("rotation_euler", index=2, frame=f)


def solve_wrists(sc, arm, info):
    """Poignets : préparation (0-30) par interpolation de repères ; moulinet (30-147) par la courbe spin (poignées Bézier
    = vitesse exacte) et un axe recalculé à chaque clé pour rester fixe par rapport au sol ; freinage 147-152 jusqu'à la
    garde croisée (la phase du moulinet est corrigée sur 112-147 pour que les lames s'arrêtent pile dessus)."""
    spin_th, spin_w = spin_curve()
    idle = info["idle"]
    sides = (("R", "right"), ("L", "left"))
    res = {}
    # 1. préparation
    for side, bone in sides:
        plane = arm.pose.bones["CTL_hand_%s_plane" % side]
        wrist = arm.pose.bones[bone + "_wrist"]
        Dm30 = evaluate(sc, arm, 30)
        a = sg.unit(Dm30["chest"][:3, :3].T @ axis_world(side, 30))
        b30 = sg.unit(BLADE_A[side] - a * (BLADE_A[side] @ a))
        e30 = np.cross(a, b30)
        mid = (sg.unit(D(0.5, 0.3 if side == "R" else -0.3, 0.8)), sg.unit(D(0.3, 0.8 if side == "R" else -0.8, -0.5)))
        fr0 = (idle[side][1], idle[side][2])
        prev, sol = None, {}
        for f in list(range(0, 30, 2)) + [30]:
            if f <= 20:
                b, e = frame_slerp(fr0, mid, smooth(f / 20.0))
            else:
                b, e = frame_slerp(mid, (b30, e30), smooth((f - 20) / 10.0))
            Dm = evaluate(sc, arm, f)
            Rc, Rf = Dm["chest"][:3, :3], Dm[bone + "_forearm"][:3, :3]
            prev = unwrap_xyz(X.zyx(wrist_from(Rf, Rc @ b, Rc @ e)), prev)
            sol[f] = prev.copy()
        for f in sorted(sol):
            key_wrist(wrist, plane, f, *sol[f])
        res[side] = {"x30": sol[30][0], "y30": sol[30][1], "z30": sol[30][2]}
    # rake (main enfant du poignet)
    for side, bone in sides:
        _QPREV.pop(bone + "_hand", None)
        for f, fr in RAKE_KEYS:
            key_rot(arm, bone + "_hand", rake_matrix(side, RAKE[side] * fr), f)
    # 2. moulinet brut (sans correction de phase)
    frames = list(range(36, 145, 6)) + [147]
    land = {}
    for side, bone in sides:
        x30 = res[side]["x30"]
        if side == "R":
            lag, dlag = (lambda f: 0.0), (lambda f: 0.0)
        else:
            lag = lambda f: float(interp(LAG, f))
            dlag = lambda f: float(interp(LAG, f + 0.5) - interp(LAG, f - 0.5))
        raw = {f: x30 + spin_th(f) - lag(f) for f in frames}
        w = {f: spin_w(f) - dlag(f) for f in frames}
        res[side].update(raw=raw, w=w)
        land[side] = LAND_R + lag(147)                     # la gauche rattrape son quart de tour en freinant
    _key_spin(arm, res, frames, {s: 0.0 for s in ("R", "L")}, land)
    # phase des cercles (plan : X et Z locaux du contrôle)
    for side, bone in sides:
        plane = arm.pose.bones["CTL_hand_%s_plane" % side]
        sc.frame_set(30)
        Mp = np.array(plane.matrix.to_3x3())
        Xp, Zp = R.SR.transposed() @ Vector(Mp[:, 0]), R.SR.transposed() @ Vector(Mp[:, 2])
        k = 0 if side == "R" else 1
        bb = X.blades_blender(X.deforms(arm))[k]
        bd = sg.unit(bb[1] - bb[0])
        plane["ph"] = math.atan2(bd @ np.array(Zp), bd @ np.array(Xp)) - res[side]["x30"]
    # 3. arrêt dans la garde croisée : poignet voulu à STOP, puis correction de phase
    yz147 = {}
    for side, bone in sides:
        yz = (res[side]["y30"], res[side]["z30"])
        for f in frames:
            Rf = evaluate(sc, arm, f)[bone + "_forearm"][:3, :3]
            yz = wrist_axis_yz(Rf, axis_world(side, f), yz)
        yz147[side] = yz
    delta = {}
    for side, bone in sides:
        Dm = evaluate(sc, arm, STOP)
        Rc, Rf = Dm["chest"][:3, :3], Dm[bone + "_forearm"][:3, :3]
        c = sg.unit(BLADE_COCK[side])
        A = Rc.T @ axis_world(side, STOP)
        a = sg.unit(A - c * (A @ c))
        br = X.zyx(wrist_from(Rf, Rc @ c, Rc @ np.cross(a, c)))
        y0, z0 = yz147[side]
        best = None
        for x, y, z in br:
            y, z = X.near(y, y0), X.near(z, z0)
            cost = (y - y0) ** 2 + (z - z0) ** 2
            if best is None or cost < best[0]:
                best = (cost, x, y, z)
        _, x, y, z = best
        natural = res[side]["raw"][147] + land[side]
        x = X.near(x, natural)
        delta[side] = x - natural
        res[side].update(stop=(x, y, z), a_stop=a)
    _key_spin(arm, res, frames, delta, land)
    # 4. axe du moulinet (y, z du poignet) à chaque clé, calculé sur la phase définitive
    for side, bone in sides:
        plane = arm.pose.bones["CTL_hand_%s_plane" % side]
        wrist = arm.pose.bones[bone + "_wrist"]
        yz = (res[side]["y30"], res[side]["z30"])
        for f in frames:
            Rf = evaluate(sc, arm, f)[bone + "_forearm"][:3, :3]
            yz = wrist_axis_yz(Rf, axis_world(side, f), yz)
            key_wrist(wrist, None, f, None, *yz)
        x, y, z = res[side]["stop"]
        key_wrist(wrist, None, STOP, None, X.near(y, yz[0]), X.near(z, yz[1]))
        res[side]["delta"] = delta[side]
    return res


def _key_spin(arm, res, frames, delta, land):
    """Clés de spin du moulinet (correction de phase delta étalée sur 112-147) + arrêt à STOP, poignées = vitesse."""
    for side, bone in (("R", "right"), ("L", "left")):
        plane = arm.pose.bones["CTL_hand_%s_plane" % side]
        d = delta[side]
        corr = lambda f: d * smooth((f - 112) / 35.0)
        dcorr = lambda f: d * (6 * ((f - 112) / 35.0) * (1 - (f - 112) / 35.0) / 35.0) if 112 < f < 147 else 0.0
        vals = {f: (res[side]["raw"][f] + corr(f), res[side]["w"][f] + dcorr(f)) for f in frames}
        vals[STOP] = (vals[147][0] + land[side], 0.0)
        fc = find_fc(arm, 'pose.bones["CTL_hand_%s_plane"]["spin"]' % side)
        if fc is not None:
            drop_after(fc, 30.5)
        for f in sorted(vals):
            plane["spin"] = float(vals[f][0])
            plane.keyframe_insert('["spin"]', frame=f)
        fc = find_fc(arm, 'pose.bones["CTL_hand_%s_plane"]["spin"]' % side)
        kps = sorted(fc.keyframe_points, key=lambda kp: kp.co[0])
        for i, kp in enumerate(kps):
            f = kp.co[0]
            if f < 30:
                continue
            dl = f - kps[i - 1].co[0] if i > 0 else 2.0
            dr = kps[i + 1].co[0] - f if i + 1 < len(kps) else 2.0
            w = vals[int(round(f))][1] if int(round(f)) in vals else 0.0
            kp.handle_left_type = kp.handle_right_type = "FREE"
            kp.handle_left = (f - dl / 3, kp.co[1] - w * dl / 3)
            kp.handle_right = (f + dr / 3, kp.co[1] + w * dr / 3)
        fc.update()


def solve_strike(sc, arm, info, wm):
    """Garde croisée (152-157 : les lames restent, le poignet tourne pour présenter le tranchant), ouverture en diagonale
    (157-170, impact 162), pose tenue (170-180), retour à la garde du jeu (180-210)."""
    idle = info["idle"]
    for side, bone in (("R", "right"), ("L", "left")):
        plane = arm.pose.bones["CTL_hand_%s_plane" % side]
        wrist = arm.pose.bones[bone + "_wrist"]
        c = sg.unit(BLADE_COCK[side])
        a = AX_CUT[side]
        e_stop = np.cross(wm[side]["a_stop"], c)
        e_cock = np.cross(a, c)
        fw = sg.unit(BLADE_FWD[side] - a * (BLADE_FWD[side] @ a))
        th_fwd = angle_in(fw, c, a)
        if th_fwd < 0.3:
            th_fwd += 2 * math.pi
        th_end = th_fwd + SWEEP_AFTER
        w_i = 0.6
        STRIKE_INFO[side] = {"delta_phase": wm[side]["delta"], "fwd_deg": math.degrees(th_fwd),
                             "sweep_deg": math.degrees(th_end)}

        def theta(f):
            if f <= 162:
                return hermite(COCK, 0.0, 0.0, 162, th_fwd, w_i, f)
            if f <= 170:
                return hermite(162, th_fwd, w_i, 170, th_end, 0.0, f)
            return th_end + 0.03 * smooth((f - 170) / 10.0)
        fc = find_fc(arm, 'pose.bones["CTL_hand_%s_plane"]["spin"]' % side)
        drop_after(fc, STOP + 0.5)
        for idx in (1, 2):
            drop_after(find_fc(arm, 'pose.bones["%s_wrist"].rotation_euler' % bone, idx), STOP + 0.5)
        prev = np.array(wm[side]["stop"])
        sol = {}
        b_end = e_end = None
        for f in list(range(STOP + 1, 181)) + list(range(182, 211, 2)):
            if f <= COCK:
                b, e = frame_slerp((c, e_stop), (c, e_cock), smooth((f - STOP) / float(COCK - STOP)))
            elif f <= 180:
                th = theta(f)
                b = math.cos(th) * c + math.sin(th) * np.cross(a, c)
                e = np.cross(a, b)
                if f == 180:
                    b_end, e_end = b, e
            else:
                fr_mid = (sg.unit(BLADE_MID_RECOVER[side][0]), sg.unit(BLADE_MID_RECOVER[side][1]))
                if f <= 194:
                    b, e = frame_slerp((b_end, e_end), fr_mid, smooth((f - 180) / 14.0))
                else:
                    b, e = frame_slerp(fr_mid, (idle[side][1], idle[side][2]), smooth((f - 194) / 16.0))
            Dm = evaluate(sc, arm, f)
            Rc, Rf = Dm["chest"][:3, :3], Dm[bone + "_forearm"][:3, :3]
            prev = unwrap_xyz(X.zyx(wrist_from(Rf, Rc @ b, Rc @ e)), prev)
            sol[f] = prev.copy()
        for f in sorted(sol):
            key_wrist(wrist, plane, f, *sol[f])
        for fcx in (fc, find_fc(arm, 'pose.bones["%s_wrist"].rotation_euler' % bone, 1),
                    find_fc(arm, 'pose.bones["%s_wrist"].rotation_euler' % bone, 2)):
            for kp in fcx.keyframe_points:
                if kp.co[0] > STOP + 0.5:
                    kp.interpolation = "BEZIER"
                    kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
            fcx.update()
