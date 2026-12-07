"""Caméra du Sanzen Sekai : 7 plans posés dans Blender (repère du joueur : la caméra suit l'os root), exportés image par
image vers le jeu (TechCinematics la rejoue autour de la vraie position du joueur, sans pause du monde).

Plans (images à 60 i/s) :
  1. 0-30    préparation : contre-plongée basse de 3/4 face, léger travelling avant
  2. 30-80   début du moulinet : plan moyen de face sur les mains et les lames, lent arc de cercle
  3. 80-112  accélération : gros plan (visage, lames en hélice), poussée vers l'avant puis recul brusque
  4. 112-157 charge : travelling latéral bas qui accompagne la course, grand angle
  5. 157-170 frappe : plan bas devant, sur le passage des lames (angle hollandais), zoom bref
  6. 170-195 pose finale : 3/4 arrière, le dos tourné, la poussière retombe
  7. 195-210 retour : plan d'épaule, rendu au joueur (fondu géré par le jeu)
Repère d'écriture : (droite, haut, avant) en blocs depuis les pieds du perso (os root).
"""
import json
import math
import os

import bpy
import numpy as np
from mathutils import Matrix, Vector

import sz_rig as R

SHOTS = [  # (début, fin, [(image, position (d, h, a), cible (d, h, a), fov vertical °, roulis °)])
    (0, 29, [(0, (-1.7, 0.32, 2.7), (0.0, 1.15, 0.2), 50, 0), (29, (-1.35, 0.30, 2.25), (0.0, 1.22, 0.3), 46, 0)]),
    (30, 79, [(30, (0.45, 1.20, 2.45), (0.0, 1.30, 0.6), 42, 0), (79, (1.05, 1.18, 2.05), (0.0, 1.32, 0.6), 38, -2)]),
    (80, 111, [(80, (-0.65, 1.42, 1.55), (0.0, 1.38, 0.35), 40, 2), (104, (-0.38, 1.40, 1.15), (0.0, 1.38, 0.4), 33, 3),
               (111, (-0.9, 1.25, 2.4), (0.0, 1.2, 0.5), 44, 0)]),
    (112, 156, [(112, (-4.3, 0.85, 0.6), (0.0, 0.95, 1.2), 64, 0), (156, (-3.7, 0.75, 2.6), (0.0, 0.9, 1.8), 62, 0)]),
    (157, 169, [(157, (1.9, 0.45, 3.4), (0.0, 1.1, 0.9), 58, 6), (162, (1.75, 0.45, 3.0), (0.0, 1.05, 0.7), 50, 7),
                (169, (1.8, 0.5, 2.8), (0.0, 1.0, 0.4), 52, 5)]),
    (170, 194, [(170, (1.7, 1.0, -2.7), (0.0, 0.95, 0.3), 45, 0), (194, (1.45, 1.05, -2.35), (0.0, 1.0, 0.4), 42, 0)]),
    (195, 210, [(195, (0.75, 1.95, -2.7), (0.0, 1.45, 4.0), 60, 0), (210, (0.7, 1.95, -2.9), (0.0, 1.45, 4.0), 70, 0)]),
]
CUTS = [30, 80, 112, 157, 170, 195]
SENSOR = 24.0


def char_to_bl(v):
    """(droite, haut, avant) -> Blender (le perso regarde vers -Y, sa droite est -X)."""
    return Vector((-v[0], -v[2], v[1]))


def look_rot(pos, tgt, roll_deg):
    d = (tgt - pos).normalized()
    q = d.to_track_quat("-Z", "Y")
    return q @ Matrix.Rotation(math.radians(roll_deg), 4, "Z").to_quaternion()


def lens_of(fov):
    return SENSOR / 2 / math.tan(math.radians(fov) / 2)


def lerp(a, b, x):
    return tuple(p + (q - p) * x for p, q in zip(a, b))


def build_camera(sc, arm):
    follow = bpy.data.objects.new("CAM_follow_root", None)
    sc.collection.objects.link(follow)
    c = follow.constraints.new("COPY_LOCATION")
    c.target = arm
    c.subtarget = "root"
    cd = bpy.data.cameras.new("SanzenCam")
    cd.sensor_fit = "VERTICAL"
    cd.sensor_height = SENSOR
    cd.clip_start = 0.05
    cam = bpy.data.objects.new("SanzenCam", cd)
    sc.collection.objects.link(cam)
    cam.parent = follow
    cam.rotation_mode = "QUATERNION"
    prev_q = None
    for start, end, keys in SHOTS:
        for f, pos, tgt, fov, roll in keys:
            p, t = char_to_bl(pos), char_to_bl(tgt)
            cam.location = p
            q = look_rot(p, t, roll)
            if prev_q is not None and prev_q.dot(q) < 0:
                q.negate()
            prev_q = q
            cam.rotation_quaternion = q
            cd.lens = lens_of(fov)
            cam.keyframe_insert("location", frame=f)
            cam.keyframe_insert("rotation_quaternion", frame=f)
            cd.keyframe_insert("lens", frame=f)
    # coupes franches : interpolation constante sur la dernière clé de chaque plan
    for idb in (cam, cd):
        act = idb.animation_data.action
        import sz_anim as A
        for fc in A.fcurves(act):
            for kp in fc.keyframe_points:
                f = int(round(kp.co[0]))
                kp.interpolation = "CONSTANT" if (f + 1) in CUTS else "BEZIER"
                kp.handle_left_type = kp.handle_right_type = "AUTO_CLAMPED"
            fc.update()
    sc.camera = cam
    return cam


def export_camera(sc, arm, cam, path):
    frames = []
    for f in range(0, 211):
        sc.frame_set(f)
        root = arm.matrix_world @ arm.pose.bones["root"].head
        M = cam.matrix_world
        p = M.translation - root
        fwd = -(M.to_3x3() @ Vector((0, 0, 1)))
        up = M.to_3x3() @ Vector((0, 1, 0))
        tgt = p + fwd * 4.0
        # roulis : angle entre le haut de la caméra et le haut du monde projeté dans le plan de l'image
        wup = Vector((0, 0, 1))
        right = fwd.cross(wup).normalized()
        ref_up = right.cross(fwd).normalized()
        roll = math.degrees(math.atan2(up.dot(right), up.dot(ref_up)))
        fov = math.degrees(2 * math.atan(SENSOR / 2 / cam.data.lens))
        ch = lambda v: (-v.x, v.z, -v.y)   # Blender -> (droite, haut, avant)
        frames.append([round(x, 4) for x in (*ch(p), *ch(tgt), fov, -roll)])
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        fh.write('{"_doc": "GÉNÉRÉ par tools/blender/sanzen_sekai/make_sanzen_sekai.py depuis sanzen_sekai_camera.blend : une '
                 'ligne par image (60 i/s) : position (droite, haut, avant), cible (droite, haut, avant) en blocs depuis les '
                 'pieds du joueur dans le repère de la technique, fov vertical (degrés), roulis (degrés). cuts : coupes '
                 'franches (images).",\n "fps": 60,\n "cuts": %s,\n "frames": [\n' % json.dumps(CUTS))
        fh.write(",\n".join("  " + json.dumps(r) for r in frames))
        fh.write("\n ]}\n")
    return frames


def save_camera_blend(sc, arm, cam, path):
    """Fichier caméra autonome : caméra + repère qui rejoue la course (clés cuites de l'os root)."""
    follow = cam.parent
    root_track = []
    for f in range(0, 211):
        sc.frame_set(f)
        root_track.append((arm.matrix_world @ arm.pose.bones["root"].head).copy())
    follow.constraints.clear()
    for f, v in enumerate(root_track):
        follow.location = v
        follow.keyframe_insert("location", frame=f)
    keep = {cam.name, follow.name}
    for o in list(bpy.data.objects):
        if o.name not in keep:
            bpy.data.objects.remove(o, do_unlink=True)
    for nm in ("STANCE_READY",):
        pass
    bpy.ops.wm.save_as_mainfile(filepath=path, compress=True)
