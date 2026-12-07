"""Jambe Noire : export vers le jeu de ce qui a été construit dans Blender (squelette, maillage du joueur, animations).

Fichiers écrits :
  src/client/resources/assets/minepiece/blackleg/skeleton.json
      bones   : noms des 20 os exportés (ordre des colonnes des animations) et tête de chaque os au repos
      attach  : points d'attache des effets (os porteur, position au repos)
      mesh    : maillage du joueur, bras larges (wide) et fins (slim) : pièces (name, outer), quadrilatères de 4 sommets
                [x, y, z, u, v, os a, os b, poids de b] (x y z : px du modèle Minecraft ; u v : px de la texture 64 x 64)
  src/client/resources/assets/minepiece/blackleg/anim/<nom>.json
      frames  : une ligne par image (60 i/s) : pour chaque os, tête posée (x y z, px du modèle, relative au joueur) et
                rotation depuis le repos (quaternion x y z w, axes du modèle)
      motion  : déplacement du joueur (px, repère perso : x gauche, y haut, z avant) à chaque image
      events, camera (clés de la caméra de cinématique, repère perso, relatives au joueur), loop
  src/main/resources/data/minepiece/blackleg/moves.json
      chronologie serveur (20 ticks / s) des attaques : déplacement du joueur par tick (blocs), position des pieds
      (pointe et talon des deux pieds, blocs, repère perso, relative au joueur) par tick, ticks des événements
Le jeu applique le maillage par « dual quaternion » (comme le modificateur Armature, volume préservé) : v' = os a et os b
mélangés selon le poids.
"""
import json
import math
import os

import bpy
from mathutils import Vector

import dj_pose as P
import dj_rig as R

PIVOT = Vector((0.0, 12.0, 0.0))


def entity_pos(rig):
    """Position du joueur (racine sans la compensation du pivot de rotation), repère perso px."""
    pb = rig.pose.bones["root"]
    loc = Vector(pb.location) / R.PX
    e = pb.rotation_euler
    rot = P.rot_ch(math.degrees(e.x), math.degrees(e.y), math.degrees(e.z))
    return loc - PIVOT + rot @ PIVOT


def bl_to_mc(v):
    return (R.BL_TO_MODEL @ Vector((v.x, v.y, v.z, 1.0))).xyz


def bl_to_ch(v):
    return Vector((v.x * 16.0, v.z * 16.0, -v.y * 16.0))


def r3(v, n=3):
    return [round(float(x), n) for x in v]


def skeleton(rig):
    bones = []
    for name in R.EXPORTED:
        b = rig.data.bones[name]
        bones.append({"name": name, "head": r3(bl_to_mc(b.head_local))})
    attach = []
    for name, bone, pos in R.ATTACH:
        attach.append({"name": name, "bone": R.EXPORTED.index(bone), "pos": r3(pos)})
    idx = {n: i for i, n in enumerate(R.EXPORTED)}
    meshes = {}
    for key, slim in (("wide", False), ("slim", True)):
        parts = []
        for part in R.body_parts(slim):
            rows = part[5]
            for outer in (False, True):
                quads = []
                for pts, uv, ridx in R.part_quads(part, outer):
                    q = []
                    for p, (u, v), r in zip(pts, uv, ridx):
                        _, pa, ch, w = rows[r]
                        q.append(r3(p) + [round(u, 3), round(v, 3), idx[pa], idx[ch], round(w, 3)])
                    quads.append(q)
                parts.append({"name": part[0], "outer": outer, "quads": quads})
        meshes[key] = parts
    return {"bones": bones, "attach": attach, "mesh": meshes}


def sample(rig, anim, act):
    """Échantillonne l'action image par image : lignes des os, déplacement du joueur, pieds (pour le serveur)."""
    P.use_action(rig, act)
    sc = bpy.context.scene
    n = anim["frames"]
    last = n - 1 if anim.get("loop") else n
    frames, motion, feet = [], [], []
    prev = [None] * len(R.EXPORTED)
    pb = rig.pose.bones
    for f in range(0, last + 1):
        sc.frame_set(f)
        ent = entity_pos(rig)
        off = R.ch_to_bl(ent)
        row = []
        for i, name in enumerate(R.EXPORTED):
            m = rig.matrix_world @ pb[name].matrix
            head = bl_to_mc(m.translation - off)
            rd = m.to_3x3().normalized() @ rig.data.bones[name].matrix_local.to_3x3().inverted()
            q = (R.A_MC.transposed() @ rd @ R.A_MC).to_quaternion()
            if prev[i] is not None and prev[i].dot(q) < 0:
                q.negate()
            prev[i] = q.copy()
            row += r3(head) + [round(q.x, 4), round(q.y, 4), round(q.z, 4), round(q.w, 4)]
        frames.append(row)
        motion.append(r3(ent))
        ft = []
        for a in ("fx_toe.R", "fx_heel.R", "fx_toe.L", "fx_heel.L"):
            w = rig.matrix_world @ pb[a].head
            ft += r3(bl_to_ch(w) - ent)
        feet.append(ft)
    return frames, motion, feet


def write_json(path, obj):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "w", encoding="utf-8") as fh:
        json.dump(obj, fh, separators=(",", ":"), ensure_ascii=False)


def export_all(rig, built, root):
    client = os.path.join(root, "src", "client", "resources", "assets", "minepiece", "blackleg")
    server = os.path.join(root, "src", "main", "resources", "data", "minepiece", "blackleg", "moves.json")
    write_json(os.path.join(client, "skeleton.json"), skeleton(rig))
    moves = {}
    for anim, act in built:
        frames, motion, feet = sample(rig, anim, act)
        out = {"name": anim["name"], "fps": 60, "frames": len(frames), "loop": bool(anim.get("loop")),
               "data": frames, "motion": motion,
               "events": [[round(float(f), 2), e] for f, e in anim.get("events", [])]}
        if anim.get("camera"):
            out["camera"] = [[float(f), r3(eye), r3(tgt), float(fov)] for f, eye, tgt, fov in anim["camera"]]
        write_json(os.path.join(client, "anim", anim["name"] + ".json"), out)
        if anim.get("loop"):
            continue
        ticks = (len(frames) - 1 + 2) // 3
        mv, ft = [], []
        for t in range(ticks + 1):
            f = min(len(frames) - 1, t * 3)
            mv += [round(x / 16.0, 4) for x in motion[f]]
            ft += [round(x / 16.0, 4) for x in feet[f]]
        moves[anim["name"]] = {
            "ticks": ticks,
            "motion": mv,
            "feet": ft,
            "events": [[round(float(f) / 3.0, 2), e] for f, e in anim.get("events", [])],
        }
        print("export", anim["name"], len(frames), "images,", ticks, "ticks")
    write_json(server, {"comment": "GÉNÉRÉ par tools/blender/blackleg/make_diable_jambe.py (ne pas modifier à la main)",
                        "moves": moves})
