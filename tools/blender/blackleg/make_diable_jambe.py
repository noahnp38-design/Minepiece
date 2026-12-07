"""Jambe Noire / Diable Jambe : construit le personnage, son squelette et ses animations dans Blender, enregistre les
fichiers .blend modifiables et rend les aperçus (planches d'images clés, vidéos).

Lancer depuis la racine du projet :
  "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/blackleg/make_diable_jambe.py -- [options]
Options : --no-render (pas d'aperçus), --no-export (pas d'export vers le jeu, voir dj_export), --video (vidéos MP4 en plus des planches), --only nom1,nom2 (aperçus de ces
animations seulement), --skin chemin.png, --slim (bras fins).

Produit :
  tools/blender/blackleg/blend/minecraft_combat_player.blend   personnage générique (skin du joueur) + squelette, sans animation
  tools/blender/blackleg/blend/diable_jambe_rig.blend          squelette + toutes les animations (une action par animation,
                                                               marqueurs = événements, caméra de cinématique clé par clé)
  tools/blender/out/blackleg/preview/<anim>_planche.png       images clés (3/4 avant, profil, et caméra de cinématique)
  tools/blender/out/blackleg/preview/<anim>.mp4               (--video) l'animation à 60 i/s (caméra qui suit)
Les .blend sont REFAITS à chaque lancement : reporter d'abord les retouches dans dj_anims.py / dj_attacks.py.
"""
import math
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)

import bpy  # noqa: E402
from mathutils import Vector  # noqa: E402

import dj_anims  # noqa: E402
import dj_attacks  # noqa: E402
import dj_export  # noqa: E402
import dj_pose as P  # noqa: E402
import dj_preview as V  # noqa: E402
import dj_rig as R  # noqa: E402

ROOT = os.path.abspath(os.path.join(HERE, "..", "..", ".."))
ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS
VIDEO = "--video" in ARGS
SLIM = "--slim" in ARGS
ONLY = None
DETAIL = None
SKIN = os.path.join(ROOT, "tools", "blender", "out", "blackleg", "alex.png" if SLIM else "steve.png")
for i, a in enumerate(ARGS):
    if a == "--only":
        ONLY = set(ARGS[i + 1].split(","))
    if a == "--skin":
        SKIN = ARGS[i + 1]
    if a == "--frames":
        DETAIL = [float(x) for x in ARGS[i + 1].split(",")]
BLEND = os.path.join(HERE, "blend")
PREVIEW = os.path.join(ROOT, "tools", "blender", "out", "blackleg", "preview")
os.makedirs(BLEND, exist_ok=True)
os.makedirs(PREVIEW, exist_ok=True)

ANIMS = list(dj_anims.LOCOMOTION) + list(dj_attacks.ATTACKS)
W, H = 360, 460


def sheet_frames(anim):
    """Images montrées sur la planche : 8 instants (boucles), les clés (courtes), ou 16 instants + les événements."""
    n = anim["frames"]
    if anim.get("loop"):
        return [round(n * i / 8) for i in range(8)]
    fr = sorted({round(k[0]) for k in anim["keys"]})
    if len(fr) <= 8:
        while len(fr) < 6:
            g, i = max((fr[i + 1] - fr[i], i) for i in range(len(fr) - 1))
            if g < 2:
                break
            fr.insert(i + 1, fr[i] + g // 2)
        return fr
    ev = {round(e[0]) for e in anim.get("events", [])}
    fr = sorted(ev | {round(n * k / 15) for k in range(16)})
    while len(fr) > 16:                       # retire l'image la plus proche de sa voisine (événements gardés d'abord)
        d, i = min((fr[i + 1] - fr[i], i) for i in range(len(fr) - 1))
        fr.pop(i + 1 if fr[i + 1] not in ev or fr[i] in ev else i)
    return fr


def body_center(rig):
    """Centre suivi par les caméras d'aperçu : le bassin (monde Blender), sans la hauteur de repos."""
    pel = rig.matrix_world @ rig.pose.bones["pelvis"].head
    return Vector((pel.x, pel.y, pel.z - 0.75))


def follow(cams, rig, lens):
    c = body_center(rig)
    for k, cam in cams.items():
        loc, tgt = V.VIEWS[k]
        cam.location = Vector(loc) * (1.15 if lens < 40 else 1.0) + Vector((c.x, c.y, c.z * 0.8))
        V.look_at(cam, Vector(tgt) + Vector((c.x, c.y, c.z * 0.8)))
        cam.data.lens = lens


def cut_cam(track, f):
    """Caméra de cinématique à l'image f : (œil, cible) en Blender, focale (mm) ; interpolation smoothstep."""
    if f <= track[0][0]:
        a = b = track[0]
        u = 0.0
    elif f >= track[-1][0]:
        a = b = track[-1]
        u = 0.0
    else:
        i = max(j for j in range(len(track)) if track[j][0] <= f)
        a, b = track[i], track[i + 1]
        u = dj_anims.smoothstep((f - a[0]) / (b[0] - a[0]))
    eye = [x + (y - x) * u for x, y in zip(a[1], b[1])]
    tgt = [x + (y - x) * u for x, y in zip(a[2], b[2])]
    fov = a[3] + (b[3] - a[3]) * u
    lens = 12.0 / math.tan(math.radians(fov) / 2)
    return R.ch_to_bl(eye), R.ch_to_bl(tgt), lens


entity_pos = dj_export.entity_pos


def place_cut_cam(cam, anim, f, rig):
    eye, tgt, lens = cut_cam(anim["camera"], f)
    off = R.ch_to_bl(entity_pos(rig))
    cam.location = eye + off
    V.look_at(cam, tgt + off)
    cam.data.lens = lens


def render_anim(sc, rig, anim, act, cams, cut):
    P.use_action(rig, act)
    frames = sheet_frames(anim)
    lens = 40 if anim.get("loop") or anim["frames"] < 40 else 36
    cols = min(8, len(frames))
    paths = []
    rows = [("34", None), ("profil", None)] + ([("cine", cut)] if anim.get("camera") else [])
    for view, _ in rows:
        for f in frames:
            sc.frame_set(f)
            if view == "cine":
                place_cut_cam(cut, anim, f, rig)
                cam = cut
            else:
                follow(cams, rig, lens)
                cam = cams[view]
            V.frame_label(sc, cam, f"{anim['name']}  {f}  ({f / 60:.2f} s)", W, H)
            pth = os.path.join(PREVIEW, "_tmp", f"{anim['name']}_{view}_{f:03d}.png")
            V.render_png(sc, cam, pth, W, H)
            paths.append(pth)
    V.grid(paths, cols, os.path.join(PREVIEW, f"{anim['name']}_planche.png"))
    if not VIDEO:
        return
    for o in sc.objects:
        if o.name.startswith("dj_label_"):
            o.hide_render = True
    end = anim["frames"] * (2 if anim.get("loop") else 1)
    vids = [("34", cams["34"])] + ([("cine", cut)] if anim.get("camera") else [])
    for view, cam in vids:
        cam.animation_data_clear()
        cam.data.animation_data_clear()
        for f in range(0, end + 1):
            sc.frame_set(f)
            if view == "cine":
                place_cut_cam(cam, anim, f, rig)
            else:
                follow(cams, rig, lens)
            cam.keyframe_insert("location", frame=f)
            cam.keyframe_insert("rotation_euler", frame=f)
            cam.data.keyframe_insert("lens", frame=f)
        name = anim["name"] + ("_cinematique" if view == "cine" else "")
        V.render_video(sc, cam, os.path.join(PREVIEW, name + ".mp4"), 0, end, 540, 600)
        cam.animation_data_clear()
        cam.data.animation_data_clear()


def render_detail(sc, rig, anim, act, cams, cut):
    """--frames : quelques images en grand (3/4 et profil), pour juger une pose de près."""
    P.use_action(rig, act)
    paths = []
    for view in ("34", "profil"):
        for f in DETAIL:
            sc.frame_set(int(f), subframe=f - int(f))
            follow(cams, rig, 50)
            V.frame_label(sc, cams[view], f"{anim['name']}  {f:g}", 520, 600)
            pth = os.path.join(PREVIEW, "_tmp", f"detail_{view}_{f:g}.png")
            V.render_png(sc, cams[view], pth, 520, 600)
            paths.append(pth)
    V.grid(paths, len(DETAIL), os.path.join(PREVIEW, f"{anim['name']}_detail.png"))


def main():
    V.clear_scene()
    sc = V.setup_scene(60)
    rig = R.build_armature()
    R.build_body(rig, SKIN, slim=SLIM)
    rig.data.pose_position = "REST"
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(BLEND, "minecraft_combat_player.blend"), copy=True,
                                relative_remap=True)
    rig.data.pose_position = "POSE"
    built = []
    for fn in ANIMS:
        anim = fn()
        act = P.build_action(rig, anim)
        built.append((anim, act))
        print("animation", anim["name"], anim["frames"], "images", len(anim["keys"]), "clés")
    P.use_action(rig, built[0][1])
    sc.frame_start, sc.frame_end = 0, built[0][0]["frames"]
    cams = V.make_cameras()
    cut = V.camera("cam_cinematique", (0, -4, 1), (0, 0, 1))
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(BLEND, "diable_jambe_rig.blend"), copy=True, relative_remap=True)
    if "--no-export" not in ARGS and not ONLY:
        dj_export.export_all(rig, built, ROOT)
    if not RENDER:
        return
    for anim, act in built:
        if ONLY and anim["name"] not in ONLY:
            continue
        if DETAIL:
            render_detail(sc, rig, anim, act, cams, cut)
        else:
            render_anim(sc, rig, anim, act, cams, cut)
    if ONLY and "garde" not in ONLY:
        return
    P.use_action(rig, built[0][1])
    sc.frame_set(0)
    follow(cams, rig, 40)
    paths = []
    for view in ("face", "34", "profil", "dos34"):
        V.frame_label(sc, cams[view], f"garde  ({view})", 480, 600)
        pth = os.path.join(PREVIEW, "_tmp", f"garde_{view}.png")
        V.render_png(sc, cams[view], pth, 480, 600)
        paths.append(pth)
    V.grid(paths, 4, os.path.join(PREVIEW, "garde_planche.png"))


main()
