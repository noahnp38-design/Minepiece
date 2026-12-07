"""Neko Neko no Mi, modèle Léopard (Rob Lucci), forme LÉOPARD (quadrupède) : V « Sai Dai Rin : Rokuōgan », cinématique
faite dans Blender, comme celle de l'hybride (tools/blender/make_neko_rokuogan.py, dont on reprend les outils et les instants).

Le léopard enroule sa queue autour de la taille de la cible, la tire devant lui et la soulève pendant qu'il se cabre sur ses
pattes arrière ; ses deux pattes avant se plaquent sur le torse de la cible ; il la domine de toute sa hauteur, gueule
ouverte ; puis les deux pattes libèrent le Rokuōgan. Déroulé (ticks, 20 par seconde, les mêmes que l'hybride) :
   0- 6  il se ramasse, la queue s'allonge et file au ras du sol le long de son flanc droit, vers l'ennemi
      6  la queue saisit la cible ; jusqu'au tick 10 elle la tire à 2,75 blocs devant lui
   6-17  la queue s'enroule deux fois autour de sa taille
  18-34  il se cabre sur ses pattes arrière et la soulève jusque devant son poitrail
  34-42  ses deux pattes avant se plaquent sur son torse (contact au tick 42)
  42-50  tension (gros plan de sa gueule au-dessus de la cible), puis l'élan (plan large)
     50  Rokuōgan : l'onde part des deux pattes, la cible est projetée
  51-80  la queue relâche et se rétracte ; il retombe sur ses quatre pattes

Le modèle n'est pas touché (neko_leopard.bbmodel, fait par tools/neko/MakeNekoLeopard.java) : on l'anime ici (cinématique
inverse des quatre pattes, pieds arrière à plat, pattes avant plaquées, clés du corps, du cou, de la tête, de la mâchoire et
des oreilles), puis on écrit les valeurs Blockbench de chaque os, tick par tick. La queue du modèle (12 segments) est cachée
pendant la technique et remplacée par la longue queue que le jeu redessine autour de la VRAIE cible (NekoTail.java, même
chemin que celui écrit dans le JSON).

Lancer :  blender -b --factory-startup --python tools/blender/make_neko_rokuogan_leopard.py [-- --no-render]
Produit :
  tools/neko/blender/rokuogan_leopard.txt    valeurs Blockbench des os par tick (lues par tools/neko/NekoAttackAnims.java,
                                             qui en fait l'animation « rokuogan » du .bbmodel du léopard)
  src/client/resources/assets/minepiece/neko/rokuogan_leopard.json   queue du modèle par tick, chemin de la longue queue et
                                             caméra de la cinématique
  src/main/java/minepiece/noah/ability/neko/NekoRokuoganLeopard.java   (GÉNÉRÉ) instants, centre de la cible tenue, point
                                             des pattes à l'onde
  tools/blender/out/neko/                    images l_cine_*.png, l_profil_*.png, rokuogan_leopard.blend
Repère des données : pixels du modèle (Blockbench : +X à droite du léopard, +Y en haut, -Z devant), pieds en 0.
"""
import json
import math
import os
import sys

import bpy
import numpy as np
from mathutils import Matrix

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import neko_rig as nr  # noqa: E402
import make_neko_rokuogan as hy  # noqa: E402  (outils et instants communs)

ROOT, OUT = hy.ROOT, hy.OUT
BBMODEL = os.path.join(ROOT, "tools", "neko", "models", "neko_leopard.bbmodel")
ANIM_TXT = os.path.join(ROOT, "tools", "neko", "blender", "rokuogan_leopard.txt")
CLIENT_JSON = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "neko", "rokuogan_leopard.json")
SERVER_JAVA = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "ability", "neko", "NekoRokuoganLeopard.java")

ARGS = sys.argv[sys.argv.index("--") + 1:] if "--" in sys.argv else []
RENDER = "--no-render" not in ARGS

FPS, LEN = hy.FPS, hy.LEN
GRAB, PULLED, WRAPPED, LIFTED, CONTACT, BLAST, FREE = hy.GRAB, hy.PULLED, hy.WRAPPED, hy.LIFTED, hy.CONTACT, hy.BLAST, hy.FREE
TUBE_ON, TUBE_OFF = hy.TUBE_ON, hy.TUBE_OFF
bl, bb, smooth, keys_at, mirror = hy.bl, hy.bb, hy.smooth, hy.keys_at, hy.mirror

# ------------------------------------------------------------------ chorégraphie (pixels Blockbench, ticks)

# centre de la cible (zombie de 0,6 x 1,95 bloc : centre à 15,6 px au-dessus de ses pieds), démonstration à 4 blocs ; tenue
# basse devant son poitrail : sa tête arrive sous la gueule du léopard cabré
TARGET = [
    (0, (0, 15.6, -64)), (GRAB, (0, 15.6, -64)), (PULLED, (0, 15.6, -44)), (WRAPPED, (0, 16.4, -44)), (26, (0, 22, -30)),
    (LIFTED, (0, 28, -17.5)), (CONTACT, (0, 28, -17)), (46, (0, 28.6, -17)), (BLAST, (0, 28, -17.7)),
]
# hanches (milieu des deux pivots des cuisses) : il se ramasse, puis se cabre (corps relevé de 60° autour d'elles)
HIP = [(0, (0, 19.6, 12.1)), (3, (0, 17.4, 12.6)), (WRAPPED, (0, 17.4, 12.6)), (30, (0, 16.4, 11.2)), (CONTACT, (0, 16.2, 10.6)),
       (BLAST, (0, 15.8, 10.0)), (56, (0, 16.2, 10.8)), (66, (0, 17.6, 12.4)), (74, (0, 19.6, 12.1))]
BODY_RX = [(0, 0.0), (3, -5.0), (WRAPPED, -3.0), (22, 20.0), (30, 64.0), (LIFTED, 72.0), (CONTACT, 75.0), (46, 77.0), (BLAST, 70.0),
           (56, 70.0), (62, 40.0), (67, -3.0), (72, 0.0)]
# pivots des pattes avant (poignets) : au sol, puis levés avec le corps, puis plaqués sur le torse de la cible
REST_WRIST = (6.75, 4.3, -12.4)
WRIST_R = [(0, REST_WRIST), (WRAPPED, REST_WRIST), (22, (7.0, 10.0, -15.0)), (26, (7.0, 18.0, -13.0)), (30, (6.5, 25.0, -10.0)),
           (LIFTED, (5.5, 30.0, -8.0)), (38, (4.5, 32.0, -9.0)), (CONTACT, (4.0, 32.0, -11.4)), (46, (4.0, 32.5, -9.8)),
           (BLAST, (4.0, 32.0, -12.4)), (54, (4.5, 31.5, -11.6)), (58, (6.0, 26.0, -10.0)), (62, (7.0, 16.0, -12.0)),
           (66, (6.9, 6.0, -13.5)), (68, REST_WRIST)]
ELBOW_R = (14, 6, 8)        # pôle des coudes (en arrière, en dehors)
REST_HOCK = (6.0, 4.2, 11.3)
KNEE_R = (8, 12, -30)       # pôle des genoux (devant)
PRESS = [(0, 0.0), (30, 0.0), (38, 1.0), (56, 1.0), (62, 0.0)]   # pattes avant plaquées (paume vers la cible)
PRESS_ANGLE = 78.0

# clés (valeurs Blockbench ajoutées au repos) : rx > 0 relève l'avant ; rx < 0 baisse l'avant
BODY = {
    "chest": {"rot": [(0, (0, 0, 0)), (3, (-3, 0, 0)), (WRAPPED, (-2, 0, 0)), (30, (-6, 0, 0)), (CONTACT, (-8, 0, 0)),
                      (46, (-6, 0, 0)), (BLAST, (-12, 0, 0)), (56, (-8, 0, 0)), (66, (0, 0, 0))]},
    "pelvis": {"rot": [(0, (0, 0, 0)), (3, (2, 0, 0)), (WRAPPED, (2, 0, 0)), (30, (-18, 0, 0)), (CONTACT, (-20, 0, 0)),
                       (56, (-20, 0, 0)), (64, (-4, 0, 0)), (72, (0, 0, 0))]},
    "neck": {"rot": [(0, (0, 0, 0)), (3, (-6, 0, 0)), (WRAPPED, (-5, 0, 0)), (30, (-24, 0, 0)), (CONTACT, (-30, 0, 0)), (46, (-32, 0, 0)),
                     (BLAST, (-24, 0, 0)), (56, (-24, 0, 0)), (66, (-8, 0, 0)), (74, (0, 0, 0))]},
    "head": {"rot": [(0, (0, 0, 0)), (3, (10, 0, 0)), (WRAPPED, (8, 0, 0)), (30, (-28, 0, 0)), (CONTACT, (-36, 0, 0)), (46, (-34, 0, 0)),
                     (BLAST, (-22, 0, 0)), (56, (-24, 0, 0)), (66, (2, 0, 0)), (74, (0, 0, 0))]},
    "jaw": {"rot": [(0, (0, 0, 0)), (3, (-22, 0, 0)), (9, (-8, 0, 0)), (CONTACT, (-10, 0, 0)), (46, (-16, 0, 0)), (BLAST, (-42, 0, 0)),
                    (56, (-36, 0, 0)), (64, (-8, 0, 0)), (74, (0, 0, 0))]},
}
EARS = [(0, 0.0), (3, 24.0), (CONTACT, 20.0), (46, 28.0), (BLAST, 34.0), (62, 18.0), (76, 0.0)]

# chemin de la longue queue : de sa base, descend derrière lui, longe son flanc droit (à côté de la patte arrière, puis de
# la patte avant), file vers la cible, puis deux tours autour de sa taille (écrit dans le JSON, relu par NekoTail.java)
PATH = {"via_rel": [[2.0, -7.0, 5.0]], "via": [[11.0, 4.0, 16.0], [12.0, 3.5, -2.0]], "approach": [10.0, -8.0, 9.0], "waist": 3.6,
        "coil": {"r": 6.0, "turns": 2.0, "rise": 4.0, "phi0": 50.0, "n": 28}, "half": [1.75, 1.0], "n": hy.N_TAIL, "per": hy.PER}

# caméra : plans (coupes franches entre eux) ; dans un plan, de (position, point visé, champ de vision) au début à la fin
SHOTS = [
    # la queue part, saisit la cible et la tire (de derrière lui, trois quarts droit)
    (0, 9.99, ((60, 34, 60), (0, 14, -20), 58), ((50, 28, 44), (0, 14, -36), 54)),
    # gros plan de côté : la queue l'enroule
    (10, 17.99, ((-40, 22, -36), (0, 18, -44), 44), ((-34, 20, -36), (0, 18, -44), 40)),
    # contre-plongée de face, trois quarts droit : il se cabre et la soulève
    (18, 33.99, ((44, 4, -50), (0, 22, -28), 62), ((40, 6, -44), (0, 38, -12), 60)),
    # de profil, à hauteur des pattes : elles se plaquent sur son torse
    (34, 41.99, ((54, 32, -6), (0, 31, -14), 44), ((48, 32, -8), (0, 31, -14), 40)),
    # gros plan de sa gueule au-dessus de la cible (tension)
    (42, 47.99, ((-18, 56, -36), (0, 51, -12), 46), ((-16, 55, -34), (0, 51, -12), 42)),
    # l'onde : plan large de côté (élan puis coup), la cible part
    (48, 61.99, ((84, 32, -6), (0, 30, -12), 60), ((90, 36, -24), (0, 30, -48), 64)),
    # retour derrière lui (le jeu reprend ensuite la vue du joueur)
    (62, 80, ((40, 44, 44), (0, 24, -14), 66), ((0, 46, 60), (0, 30, -40), 70)),
]


def target_center(t):
    if t >= BLAST:
        d = (t - BLAST) / FPS
        return np.array(TARGET[-1][1], dtype=float) + np.array([0, 90 * d - 160 * d * d, -260 * d])
    return keys_at(TARGET, t)


def body_values(t, m):
    vals = {}
    for name, ch in BODY.items():
        r = keys_at(ch["rot"], t) if "rot" in ch else np.zeros(3)
        p = keys_at(ch["pos"], t) if "pos" in ch else np.zeros(3)
        vals[name] = [r[0], r[1], r[2], p[0], p[1], p[2], 1.0]
    e = float(keys_at(EARS, t))
    for sd in ("right_", "left_"):
        vals[sd + "ear"] = [e, 0, 0, 0, 0, 0, 1]
    # corps : relevé de rx, placé pour que ses hanches suivent HIP
    rx = float(keys_at(BODY_RX, t))
    body, pelvis = m.groups["body"], m.groups["pelvis"]
    hip = np.array([0.0, m.groups["right_thigh"].origin[1], m.groups["right_thigh"].origin[2], 1.0])
    l0 = nr.local(body, [rx, 0, 0, 0, 0, 0, 1]) @ nr.local(pelvis, vals["pelvis"])
    if body.parent is not None:
        l0 = body.parent.w_rest @ l0
    p = keys_at(HIP, t) - (l0 @ hip)[:3]
    vals["body"] = [rx, 0, 0, p[0], p[1], p[2], 1.0]
    return vals


# ------------------------------------------------------------------ cinématique inverse des quatre pattes

def add_ik(rig, m):
    """Pattes avant (avant-bras, chaîne de 2 : bras + avant-bras) et arrière (jarret, chaîne de 2 : cuisse + jambe), pôles
    calés sur la pose de repos ; pieds arrière à plat ; pattes avant plaquées (paume vers l'avant) quand PRESS vaut 1."""
    coll = bpy.context.scene.collection
    tg = {}
    for s, side in ((1, "d"), (-1, "g")):
        sd = "right_" if s > 0 else "left_"
        for ik_bone, chain, tname, pname in ((sd + "forearm", [sd + "upper_arm", sd + "forearm"], "poignet_" + side, "coude_" + side),
                                             (sd + "shin", [sd + "thigh", sd + "shin"], "jarret_" + side, "genou_" + side)):
            t_e, p_e = hy.empty(tname, coll), hy.empty(pname, coll)
            tg[tname], tg[pname] = t_e, p_e
            b = rig.data.bones[ik_bone]
            root_b = rig.data.bones[chain[0]]
            t_e.location = b.tail_local
            mid = (root_b.head_local + b.tail_local) / 2
            out = b.head_local - mid
            if out.length < 1e-4:
                out = root_b.matrix_local.to_3x3().col[2]
            p_e.location = b.head_local + out.normalized() * 1.0
            k = rig.pose.bones[ik_bone].constraints.new("IK")
            k.name = "ik"
            k.target, k.pole_target, k.chain_count = t_e, p_e, 2
            bpy.context.view_layer.update()
            best = (1e9, 0.0)
            for deg in range(-180, 180, 5):
                k.pole_angle = math.radians(deg)
                bpy.context.view_layer.update()
                best = min(best, (hy.chain_error(rig, chain), deg))
            d0 = best[1]
            for k10 in range(-50, 51):
                deg = d0 + k10 * 0.1
                k.pole_angle = math.radians(deg)
                bpy.context.view_layer.update()
                best = min(best, (hy.chain_error(rig, chain), deg))
            k.pole_angle = math.radians(best[1])
            bpy.context.view_layer.update()
            print("  pôle %-16s %7.1f°  écart au repos %.4f  (pôle en %s)" % (ik_bone, best[1], best[0], tuple(round(x * 16, 1) for x in p_e.location)))
            tg[pname + "_cale"] = p_e.location.copy()
        rest = hy.empty("pied_" + side, coll)
        rest.matrix_world = rig.data.bones[sd + "hind_foot"].matrix_local.copy()
        k = rig.pose.bones[sd + "hind_foot"].constraints.new("COPY_ROTATION")
        k.target = rest
        k.name = "pied_plat"
        pl = hy.empty("paume_" + side, coll)
        pl.matrix_world = Matrix.Rotation(math.radians(PRESS_ANGLE), 4, "X") @ rig.data.bones[sd + "front_paw"].matrix_local
        k = rig.pose.bones[sd + "front_paw"].constraints.new("COPY_ROTATION")
        k.target = pl
        k.name = "plaquee"
        k.influence = 0.0
    return tg


def key_all(rig, m, tg, target, legs, arms, cam, aim):
    fk = ["body", "chest", "pelvis", "neck", "head", "jaw", "right_ear", "left_ear"]
    for pb in rig.pose.bones:
        pb.rotation_mode = "QUATERNION"
    for t in range(0, LEN + 1):
        vals = body_values(t, m)
        for name in fk:
            pb = rig.pose.bones[name]
            pb.matrix_basis = hy.basis(rig, m, name, vals.get(name))
            pb.keyframe_insert("location", frame=t)
            pb.keyframe_insert("rotation_quaternion", frame=t)
        tg["poignet_d"].location = bl(keys_at(WRIST_R, t))
        tg["poignet_g"].location = bl(keys_at(mirror(WRIST_R), t))
        tg["coude_d"].location = bl(ELBOW_R)
        tg["coude_g"].location = bl((-ELBOW_R[0], ELBOW_R[1], ELBOW_R[2]))
        tg["jarret_d"].location = bl(REST_HOCK)
        tg["jarret_g"].location = bl((-REST_HOCK[0], REST_HOCK[1], REST_HOCK[2]))
        tg["genou_d"].location = bl(KNEE_R)
        tg["genou_g"].location = bl((-KNEE_R[0], KNEE_R[1], KNEE_R[2]))
        for n in ("poignet_d", "poignet_g", "coude_d", "coude_g", "jarret_d", "jarret_g", "genou_d", "genou_g"):
            tg[n].keyframe_insert("location", frame=t)
        pr = max(0.0, min(1.0, float(keys_at(PRESS, t))))
        for sd in ("right_", "left_"):
            k = rig.pose.bones[sd + "front_paw"].constraints["plaquee"]
            k.influence = pr
            k.keyframe_insert("influence", frame=t)
        c = target_center(t)
        target.location = bl(c)
        target.rotation_euler = (0, 0, math.pi)
        target.keyframe_insert("location", frame=t)
        target.keyframe_insert("rotation_euler", frame=t)
        for i, sh in enumerate(arms):
            # bras de zombie agressif (comme le husk du jeu) : droits devant, levés à 30° au-dessus de l'horizontale
            sh.rotation_euler = (math.radians(120 + 5 * math.sin(t * 0.3 + 2 * i)), 0, 0)
            sh.keyframe_insert("rotation_euler", frame=t)
        p, a, fov = hy.cam_at(t, SHOTS)
        cam.location = bl(p)
        aim.location = bl(a)
        cam.data.angle_y = math.radians(fov)
        cam.keyframe_insert("location", frame=t)
        aim.keyframe_insert("location", frame=t)
        cam.data.keyframe_insert("lens", frame=t)


# ------------------------------------------------------------------ cuisson et exports

def paw_pad(ev, m, sd):
    """Milieu de la plante d'une patte avant (dessous du cube « paw »), pixels du modèle."""
    pb = ev.pose.bones[sd + "front_paw"]
    rest = ev.data.bones[sd + "front_paw"].matrix_local
    s = 1 if sd == "right_" else -1
    pad = nr.bl_point((m.groups[sd + "front_paw"].w_rest @ np.array([s * 7.0, 0.0, -13.5, 1.0]))[:3])
    return bb(ev.matrix_world @ pb.matrix @ rest.inverted() @ pad)


def bake(rig, m):
    sc = bpy.context.scene
    frames, rests = [], []
    prev = None
    for t in range(0, LEN + 1):
        sc.frame_set(t)
        vals = nr.bb_from_pose(rig, m, prev)
        prev = {k: list(v) for k, v in vals.items()}
        rests.append(hy.model_tail(vals, m))
        if TUBE_ON <= t <= TUBE_OFF:
            vals["tail_01"] = vals["tail_01"][:6] + [0.001]
        frames.append(vals)
    report = {}
    for t in (LIFTED, CONTACT, 46, BLAST):
        sc.frame_set(t)
        ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
        c = target_center(t)
        for sd in ("right_", "left_"):
            pad = paw_pad(ev, m, sd)
            wrist = bb(ev.matrix_world @ ev.pose.bones[sd + "front_paw"].head)
            want = keys_at(WRIST_R if sd == "right_" else mirror(WRIST_R), t)
            report["%s%d" % (sd, t)] = "plante en (%.1f, %.1f, %.1f) (torse de la cible : z=%.1f, y de %.1f à %.1f), poignet à %.1f px de sa cible" % (
                pad[0], pad[1], pad[2], c[2] + 2.1, c[1] - 3.6, c[1] + 8.4, np.linalg.norm(wrist - want))
        head = bb(ev.matrix_world @ ev.pose.bones["head"].head)
        jaw = bb(ev.matrix_world @ ev.pose.bones["jaw"].head)
        report["tête %d" % t] = "tête (%.1f, %.1f, %.1f), mâchoire (%.1f, %.1f, %.1f) ; haut de la cible y=%.1f" % (
            head[0], head[1], head[2], jaw[0], jaw[1], jaw[2], c[1] + 15.6)
    sc.frame_set(BLAST)
    ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
    paws = (paw_pad(ev, m, "right_") + paw_pad(ev, m, "left_")) / 2
    for t in (0, 6, 30, CONTACT, BLAST, 60, 72):
        sc.frame_set(t)
        ev = rig.evaluated_get(bpy.context.evaluated_depsgraph_get())
        hk = bb(ev.matrix_world @ ev.pose.bones["right_hind_foot"].head)
        toes = bb(ev.matrix_world @ ev.pose.bones["right_hind_toes"].head)
        hip = bb(ev.matrix_world @ ev.pose.bones["right_thigh"].head)
        report["arrière %d" % t] = "jarret à %.2f px de sa cible, orteils y=%.2f, hanche (%.1f, %.1f, %.1f)" % (
            np.linalg.norm(hk - np.array(REST_HOCK)), toes[1], hip[0], hip[1], hip[2])
    for k, v in report.items():
        print("  ", k, ":", v)
    return frames, rests, paws


def write_outputs(frames, rests, paws):
    bones = [b for b in frames[0] if any(any(abs(f[b][k]) > 1e-3 for k in range(6)) or abs(f[b][6] - 1) > 1e-4 for f in frames)]
    with open(ANIM_TXT, "w", encoding="utf-8", newline="\n") as f:
        f.write("# Rokuogan du léopard : valeurs Blockbench par tick (rx ry rz px py pz s), tools/blender/make_neko_rokuogan_leopard.py\n")
        f.write("length %.2f frames %d\n" % (LEN / FPS, len(frames)))
        for b in bones:
            f.write("bone %s\n" % b)
            for fr in frames:
                f.write(" ".join("%.3f" % x for x in fr[b]) + "\n")
    cams = []
    for t in hy.cam_times(SHOTS):
        p, a, fov = hy.cam_at(t, SHOTS)
        cams.append([round(float(t), 2)] + [round(float(x), 2) for x in list(p) + list(a)] + [round(float(fov), 2)])
    cj = {
        "comment": "Rokuogan du léopard (GÉNÉRÉ par tools/blender/make_neko_rokuogan_leopard.py) : queue du modèle par tick (raccord "
                   "de la longue queue, pixels du modèle), caméra [tick, position, point visé, champ de vision vertical] et "
                   "chemin de la longue queue",
        "ticks": LEN, "tail_on": TUBE_ON, "tail_off": TUBE_OFF,
        "rest": [[round(float(x), 2) for x in rests[t].flatten()] for t in range(TUBE_ON, TUBE_OFF + 1)],
        "camera": cams,
        "path": PATH,
    }
    with open(CLIENT_JSON, "w", encoding="utf-8", newline="\n") as f:
        json.dump(cj, f, separators=(",", ":"), ensure_ascii=False)
    rows = ",\n\t\t\t".join("{%s}" % ", ".join("%.2fF" % x for x in target_center(t)) for t in range(0, BLAST + 1))
    java = f"""package minepiece.noah.ability.neko;

/**
 * GÉNÉRÉ par tools/blender/make_neko_rokuogan_leopard.py (ne pas modifier à la main) : Sai Dai Rin : Rokuōgan du léopard,
 * cinématique faite dans Blender (mêmes instants que celle de l'hybride, NekoRokuogan). Centre de la cible tenue par la
 * queue, tick par tick, et point des deux pattes à l'onde, en pixels du modèle (Blockbench : +X à droite, +Y en haut,
 * -Z devant ; pieds du lanceur en 0).
 */
public final class NekoRokuoganLeopard {{
	/** Durée et instants (les mêmes que NekoRokuogan). */
	public static final int TICKS = {LEN};
	public static final int GRAB = {GRAB}, PULLED = {PULLED}, WRAPPED = {WRAPPED}, LIFTED = {LIFTED}, CONTACT = {CONTACT}, BLAST = {BLAST}, FREE = {FREE};
	public static final int TAIL_ON = {TUBE_ON}, TAIL_OFF = {TUBE_OFF};
	/** Milieu des plantes des deux pattes avant au moment de l'onde (pixels du modèle). */
	public static final float PAWS_X = {paws[0]:.2f}F, PAWS_Y = {paws[1]:.2f}F, PAWS_Z = {paws[2]:.2f}F;

	/** Centre de la cible tenue, du tick 0 au tick de l'onde (avant PULLED : position de démonstration, à 4 blocs). */
	private static final float[][] HOLD = {{
			{rows}}};

	private NekoRokuoganLeopard() {{}}

	/** Centre de la cible tenue au tick t (fractions comprises, borné à [0, BLAST]), pixels du modèle. */
	public static float[] hold(float t) {{
		t = Math.max(0.0F, Math.min(BLAST, t));
		int i = (int) Math.floor(t);
		int j = Math.min(BLAST, i + 1);
		float f = t - i;
		float[] a = HOLD[i], b = HOLD[j];
		return new float[] {{a[0] + (b[0] - a[0]) * f, a[1] + (b[1] - a[1]) * f, a[2] + (b[2] - a[2]) * f}};
	}}
}}
"""
    with open(SERVER_JAVA, "w", encoding="utf-8", newline="\n") as f:
        f.write(java)
    print("écrit :", ANIM_TXT, CLIENT_JSON, SERVER_JAVA)
    print("os animés :", len(bones), "; pattes à l'onde", [round(float(x), 2) for x in paws])


def main():
    assert (hy.LEN, hy.BLAST) == (LEN, BLAST)
    sc = hy.setup()
    coll = sc.collection
    m = nr.load(BBMODEL)
    rig = nr.build(m, coll, os.path.join(OUT, "leopard.png"))
    print("cinématique inverse :")
    tg = add_ik(rig, m)
    target, legs, arms = hy.make_target(coll)
    hy.box("sol", coll, (-400, -1, -400), (400, 0, 400), (0.36, 0.55, 0.28, 1))
    cd = bpy.data.cameras.new("cine")
    cd.sensor_fit = "VERTICAL"
    cam = bpy.data.objects.new("cine", cd)
    coll.objects.link(cam)
    aim = hy.empty("cine_vise", coll)
    tr = cam.constraints.new("TRACK_TO")
    tr.target = aim
    tr.track_axis = "TRACK_NEGATIVE_Z"
    tr.up_axis = "UP_Y"
    sd = bpy.data.cameras.new("profil")
    sd.sensor_fit = "VERTICAL"
    sd.angle_y = math.radians(50)
    side_cam = bpy.data.objects.new("profil", sd)
    coll.objects.link(side_cam)
    side_cam.location = bl((96, 26, -8))
    side_cam.rotation_euler = (bl((0, 24, -8)) - side_cam.location).to_track_quat("-Z", "Y").to_euler()
    key_all(rig, m, tg, target, legs, arms, cam, aim)
    for ob in list(bpy.data.objects) + list(bpy.data.cameras):
        ad = getattr(ob, "animation_data", None)
        act = ad.action if ad else None
        if act is not None and hasattr(act, "fcurves"):
            for fc in act.fcurves:
                for kp in fc.keyframe_points:
                    kp.interpolation = "LINEAR"
    frames, rests, paws = bake(rig, m)
    write_outputs(frames, rests, paws)
    bpy.ops.wm.save_as_mainfile(filepath=os.path.join(OUT, "rokuogan_leopard.blend"))
    if RENDER:
        paths = hy.render_frames(sc, m, frames, rests, cam, side_cam, target_fn=target_center, P=PATH, rig_name=rig.name, prefix="l_")
        with open(os.path.join(OUT, "images_leopard.txt"), "w", encoding="utf-8") as f:
            for name, ps in paths.items():
                f.write(name + " " + " ".join(ps) + "\n")
    print("fini")


if __name__ == "__main__":
    main()
