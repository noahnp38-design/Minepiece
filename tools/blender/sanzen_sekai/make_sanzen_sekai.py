"""Santoryu Ogi : Sanzen Sekai — rig, animation, caméra, export vers le jeu, contrôles et rendus de validation.

Lancement (Blender 5.3, sans interface) :
  blender -b --factory-startup --python tools/blender/sanzen_sekai/make_sanzen_sekai.py -- [--no-render] [--playblast]

Écrit :
  tools/blender/sanzen_sekai/blend/sanzen_sekai_player_rig.blend   rig seul (pose de repos), modifiable
  tools/blender/sanzen_sekai/blend/sanzen_sekai_animation.blend    rig + clés (contrôles) + action cuite « SanzenSekai_baked »
  tools/blender/sanzen_sekai/blend/sanzen_sekai_camera.blend       caméra animée (7 plans) + repère de la course
  src/client/resources/assets/minepiece/sword_tech/anim/sanzen_sekai.json      lignes du jeu (3 par tick = 60 i/s)
  src/client/resources/assets/minepiece/sword_tech/camera/sanzen_sekai.json    caméra (repère du joueur)
  src/main/resources/assets/minepiece/sword_tech/sanzen_sekai_motion.json      course (root motion) pour le serveur
  tools/blender/out/sanzen_sekai/   rendus (images 30, 60, 100, 130, 162, 180), planche, film, rapport de contrôle

Ensuite, dans le même dossier (chacun se lance seul, même commande) :
  sz_textures.py    les 11 textures PNG des effets (textures/fx/sword/sanzen/)
  sz_sounds.py      les 11 sons OGG superposés (sounds/sword_tech/sanzen/)
  sz_fx_blends.py   les 5 fichiers .blend des effets (traînées, entailles, anneau, impact, débris), calculés sur
                    sanzen_sekai_animation.blend, et leurs aperçus dans tools/blender/out/sanzen_sekai/fx/
"""
import json
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
sys.path.insert(0, os.path.dirname(HERE))

import bpy                    # noqa: E402
import numpy as np            # noqa: E402
from mathutils import Vector  # noqa: E402

import sz_rig as R            # noqa: E402
import sz_export as X         # noqa: E402
import sz_anim as A           # noqa: E402
import sz_camera as C         # noqa: E402
import sword_gear_common as sg  # noqa: E402
import sword_preview as rs    # noqa: E402
import make_sword_anims as msa  # noqa: E402

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
BLEND = os.path.join(HERE, "blend")
OUT = os.path.join(os.path.dirname(HERE), "out", "sanzen_sekai")
ANIM_JSON = os.path.join(sg.CLIENT_ASSETS, "sword_tech", "anim", "sanzen_sekai.json")
CAM_JSON = os.path.join(sg.CLIENT_ASSETS, "sword_tech", "camera", "sanzen_sekai.json")
MOTION_JSON = os.path.join(sg.MAIN_ASSETS, "sword_tech", "sanzen_sekai_motion.json")
POLE_ARM, POLE_LEG = math.pi / 2, -math.pi / 2
RATE = 3


def save(path):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    bpy.ops.wm.save_as_mainfile(filepath=path, compress=True)


def export(sc, arm, info):
    ex = X.Extractor()
    rows, blades, fkb, roots, checks = [], [], [], [], []
    fk_err, grip_err = 0.0, 0.0
    hits_by = {}
    feet_err = 0.0
    for f in range(0, A.FRAMES + 1):
        sc.frame_set(f)
        D = X.deforms(arm)
        row = ex.row(D)
        rows.append(row)
        bb = X.blades_blender(D)
        F = X.fk(row)
        fb = X.fk_blades(F)
        fk_err = max(fk_err, max(np.linalg.norm(a - b) for P_, Q_ in zip(bb, fb) for a, b in zip(P_, Q_)))
        blades.append(bb)
        roots.append(-D["root"][2, 3])
        # sabres dans les mains : point tenu du sabre (socket) = point tenu de la main
        inv = np.linalg.inv(D["root"])
        for side, sock in (("right", "sword_right_socket"), ("left", "sword_left_socket")):
            hand = sg.apply(inv @ D[side + "_hand"], R.model_pt(arm.data.bones[side + "_hand"].head_local))
            s_ = sg.apply(inv @ D[sock], R.model_pt(arm.data.bones[sock].head_local))
            grip_err = max(grip_err, float(np.linalg.norm(hand - s_)))
        for h in X.collisions(row, F, bb):
            hits_by.setdefault(h, []).append(f)
    # vitesse des pointes (px par image)
    tipv = []
    for f in range(1, len(blades)):
        tipv.append([float(np.linalg.norm(blades[f][k][1] - blades[f - 1][k][1])) for k in range(3)])
    report = {
        "fk_vs_blender_px": fk_err, "grip_px": grip_err, "hinge_err": ex.hinge_err, "gimbal_max_sin": ex.gimbal,
        "collisions": {"%s/%s" % ("droite gauche bouche".split()[k], what): spans(fr) for (k, what), fr in sorted(hits_by.items())},
        "tip_speed_max_px_per_frame": [max(v[k] for v in tipv) for k in range(3)],
        "strike": A.STRIKE_INFO,
        "root_motion_px": roots[-1],
    }
    os.makedirs(os.path.dirname(ANIM_JSON), exist_ok=True)
    with open(ANIM_JSON, "w", encoding="utf-8") as fh:
        fh.write('{"_doc": "GÉNÉRÉ par tools/blender/sanzen_sekai/make_sanzen_sekai.py depuis sanzen_sekai_animation.blend '
                 '(rig du joueur, 60 images/s) : 3 lignes par tick (rate), colonnes de TechAnim. La course est retirée '
                 '(root motion : sanzen_sekai_motion.json, rejouée par le serveur). markers : images (60 i/s).",\n')
        fh.write(' "iai_from": 0,\n "rate": %d,\n' % RATE)
        fh.write(' "markers": {%s},\n' % ", ".join('"%s": %d' % (n, f) for n, f in A.MARKERS))
        fh.write(' "rows": [\n')
        fh.write(",\n".join("  [" + ",".join(msa.fmt(v)[:-1] for v in r) + "]" for r in rows))
        fh.write("\n ]}\n")
    ticks = A.FRAMES // RATE
    per_tick = [roots[t * RATE] / 16.0 for t in range(ticks + 1)]
    os.makedirs(os.path.dirname(MOTION_JSON), exist_ok=True)
    with open(MOTION_JSON, "w", encoding="utf-8") as fh:
        json.dump({"_doc": "GÉNÉRÉ par tools/blender/sanzen_sekai/make_sanzen_sekai.py : avance de l'os root (blocs) à chaque "
                           "tick, vers l'avant de la technique. Le serveur rejoue ce profil (TechDef move « profile »), "
                           "mis à l'échelle de la distance réelle (cible proche, obstacles).",
                   "ticks": ticks, "distance": round(per_tick[-1], 4),
                   "profile": [round(v / per_tick[-1], 5) for v in per_tick],
                   "markers_ticks": {n: f / RATE for n, f in A.MARKERS}}, fh, ensure_ascii=False, indent=1)
    os.makedirs(OUT, exist_ok=True)
    np.save(os.path.join(OUT, "blades.npy"), np.array([[np.concatenate(p) for p in bf] for bf in blades]))
    with open(os.path.join(OUT, "controle.json"), "w", encoding="utf-8") as fh:
        json.dump(report, fh, ensure_ascii=False, indent=1)
    return report, blades, roots


def spans(frames):
    out, start, last = [], None, None
    for f in frames:
        if start is None:
            start = last = f
        elif f == last + 1:
            last = f
        else:
            out.append("%d-%d" % (start, last) if last > start else str(start))
            start = last = f
    if start is not None:
        out.append("%d-%d" % (start, last) if last > start else str(start))
    return ", ".join(out)


def bake_copy(sc, arm):
    """Action cuite (pose visuelle image par image, IK et drivers compris) gardée à côté de l'action des contrôles."""
    src = arm.animation_data.action
    bpy.context.view_layer.objects.active = arm
    arm.select_set(True)
    bpy.ops.object.mode_set(mode="POSE")
    bpy.ops.pose.select_all(action="SELECT")
    bpy.ops.nla.bake(frame_start=0, frame_end=A.FRAMES, only_selected=False, visual_keying=True,
                     clear_constraints=False, use_current_action=False, bake_types={"POSE"})
    baked = arm.animation_data.action
    baked.name = "SanzenSekai_baked"
    baked.use_fake_user = True
    src.use_fake_user = True
    arm.animation_data.action = src
    bpy.ops.object.mode_set(mode="OBJECT")
    return baked


def main():
    os.makedirs(BLEND, exist_ok=True)
    sc, arm, objs = R.build_rig(POLE_ARM, POLE_LEG)
    save(os.path.join(BLEND, "sanzen_sekai_player_rig.blend"))
    info = A.animate(arm, sc)
    wm = A.solve_wrists(sc, arm, info)
    A.solve_strike(sc, arm, info, wm)
    cam = C.build_camera(sc, arm)
    report, blades, roots = export(sc, arm, info)
    C.export_camera(sc, arm, cam, CAM_JSON)
    print("CONTROLE", json.dumps(report, ensure_ascii=False, indent=1))
    save(os.path.join(BLEND, "sanzen_sekai_animation.blend"))
    if "--bake" in ARGS:
        bake_copy(sc, arm)
        save(os.path.join(BLEND, "sanzen_sekai_animation.blend"))
    if "--no-render" not in ARGS:
        import sz_render
        sz_render.validation(sc, arm, cam, blades, OUT)
        if "--playblast" in ARGS:
            sz_render.playblast(sc, cam, OUT)
    C.save_camera_blend(sc, arm, cam, os.path.join(BLEND, "sanzen_sekai_camera.blend"))


main()
