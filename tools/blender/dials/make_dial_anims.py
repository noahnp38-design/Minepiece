"""
Animations du corps pour les Dials (16), faites dans Blender sur le squelette articulé du joueur.

Lancer :
  "C:/Program Files/Blender Foundation/Blender 5.3/blender.exe" -b --factory-startup --python tools/blender/dials/make_dial_anims.py

Produit :
  - tools/blender/dials/blend/dial_animations.blend : squelette (root, torso, head, arm.R, arm.L, leg.R, leg.L), boîtes du
    joueur attachées aux os, Dial dans la main droite (grip_socket / emission_point), une Action par animation, 60 i/s,
    marqueurs (ouverture, coup, tir...) toujours sur une image multiple de 3 (= un tick du serveur, 20 TPS) ;
  - src/client/resources/assets/minepiece/dial/anim/<nom>.json : chaque image échantillonnée (lue par DialAnims).

Repère : le squelette est construit dans le repère du modèle Minecraft tourné pour Blender (X = x du modèle,
Y = z du modèle (vers l'arrière), Z = -y du modèle (vers le haut)), os alignés sur les axes, rotations en mode XZY :
  rotation Blender (ex, ey, ez)  <->  ModelPart (xRot = ex, yRot = -ez, zRot = ey), même ordre que Minecraft (Z puis Y puis X).
Les valeurs des poses ci-dessous sont écrites directement en convention Minecraft (radians) ; main droite = main du Dial
(pour la main gauche, le jeu prend le miroir).
"""
import bpy, json, math, os, sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", "..", ".."))
OUT_JSON = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece", "dial", "anim")
OUT_BLEND = os.path.join(ROOT, "tools", "blender", "dials", "blend", "dial_animations.blend")
FPS = 60

CHANNELS = ["root_y", "torso_x", "torso_y", "torso_z", "head_x", "head_y",
            "arm_r_x", "arm_r_y", "arm_r_z", "arm_l_x", "arm_l_y", "arm_l_z", "leg_r_x", "leg_l_x"]

# --------------------------------------------------------------------------- poses (convention Minecraft)
def P(**kw):
    return kw

HOLD = P(arm_r=(-0.5, -0.12, 0.05))

ANIMS = {
    # tenue au repos (enregistrement / lecture du Tone Dial), en boucle : légère respiration
    "dial_hold": dict(frames=60, loop=(0, 60), mask=dict(arm_l=False, legs=False, torso=False), markers={},
        keys={0: HOLD, 30: P(arm_r=(-0.56, -0.15, 0.06), head=(0.04, 0.0)), 60: HOLD}),
    # activation (Heat Dial) : amener le Dial devant la poitrine, presser l'apex
    "dial_activate": dict(frames=36, mask=dict(arm_l=False, legs=False), markers={"open": 9, "release": 18},
        keys={0: P(), 9: P(arm_r=(-1.15, -0.45, 0.0), torso=(0.05, 0.0, 0.0)),
              18: P(arm_r=(-1.3, -0.52, 0.02), torso=(0.08, -0.05, 0.0), head=(0.12, 0.0)),
              27: P(arm_r=(-1.2, -0.45, 0.0), torso=(0.05, 0.0, 0.0)), 36: P()}),
    # posture d'absorption (Reject, Axe, Flame) : coquille tendue vers l'avant, appuis fléchis ; boucle 9..45
    "dial_absorb": dict(frames=45, loop=(9, 45), markers={"open": 9},
        keys={0: P(), 9: P(arm_r=(-1.4, -0.22, 0.0), arm_l=(-0.65, 0.4, 0.0), torso=(0.15, -0.15, 0.0), root_y=1.0, leg_r=-0.25, leg_l=0.2),
              21: P(arm_r=(-1.44, -0.2, 0.02), arm_l=(-0.68, 0.42, 0.0), torso=(0.17, -0.14, 0.0), root_y=1.1, leg_r=-0.25, leg_l=0.2),
              33: P(arm_r=(-1.37, -0.24, -0.01), arm_l=(-0.63, 0.39, 0.0), torso=(0.14, -0.16, 0.0), root_y=0.95, leg_r=-0.25, leg_l=0.2),
              45: P(arm_r=(-1.4, -0.22, 0.0), arm_l=(-0.65, 0.4, 0.0), torso=(0.15, -0.15, 0.0), root_y=1.0, leg_r=-0.25, leg_l=0.2)}),
    # relâche générique (propulsion du Breath Dial) : petit armé puis poussée
    "dial_release": dict(frames=24, mask=dict(arm_l=False), markers={"release": 9},
        keys={0: P(), 6: P(arm_r=(-0.9, 0.3, 0.2), torso=(0.0, 0.25, 0.0)),
              9: P(arm_r=(-1.6, -0.05, 0.0), torso=(0.15, -0.3, 0.0), leg_r=-0.3, leg_l=0.25, root_y=0.8),
              18: P(arm_r=(-1.5, -0.08, 0.0), torso=(0.1, -0.2, 0.0), root_y=0.5), 24: P()}),
    # Impact Dial : garde, la coquille couvre la poitrine ; boucle 9..45 (tremblement des chocs encaissés)
    "impact_dial_block": dict(frames=45, loop=(9, 45), markers={"open": 9},
        keys={0: P(), 9: P(arm_r=(-1.35, -0.5, 0.0), arm_l=(-1.05, 0.72, 0.0), torso=(0.12, 0.0, 0.0), head=(-0.1, 0.0), root_y=1.2, leg_r=-0.3, leg_l=0.25),
              21: P(arm_r=(-1.38, -0.52, 0.01), arm_l=(-1.07, 0.74, 0.0), torso=(0.14, 0.01, 0.0), head=(-0.1, 0.0), root_y=1.3, leg_r=-0.3, leg_l=0.25),
              33: P(arm_r=(-1.32, -0.48, -0.01), arm_l=(-1.03, 0.7, 0.0), torso=(0.11, -0.01, 0.0), head=(-0.1, 0.0), root_y=1.15, leg_r=-0.3, leg_l=0.25),
              45: P(arm_r=(-1.35, -0.5, 0.0), arm_l=(-1.05, 0.72, 0.0), torso=(0.12, 0.0, 0.0), head=(-0.1, 0.0), root_y=1.2, leg_r=-0.3, leg_l=0.25)}),
    # Impact Dial : armé (épaule droite en arrière), coup de paume au tick 6 (image 18), suivi
    "impact_dial_release": dict(frames=42, markers={"open": 9, "hit": 18},
        keys={0: P(arm_r=(-1.35, -0.5, 0.0), arm_l=(-1.05, 0.72, 0.0), torso=(0.12, 0.0, 0.0), root_y=1.2, leg_r=-0.3, leg_l=0.25),
              9: P(arm_r=(-1.0, 0.45, 0.25), arm_l=(-0.9, 0.5, 0.0), torso=(0.05, 0.38, 0.0), root_y=1.6, leg_r=-0.2, leg_l=0.3),
              18: P(arm_r=(-1.62, -0.05, 0.0), arm_l=(-0.2, 0.0, -0.4), torso=(0.25, -0.42, 0.0), root_y=2.0, leg_r=-0.5, leg_l=0.35),
              27: P(arm_r=(-1.58, -0.08, 0.0), arm_l=(-0.15, 0.0, -0.35), torso=(0.22, -0.38, 0.0), root_y=1.8, leg_r=-0.45, leg_l=0.3),
              42: P()}),
    # Reject Dial : charge (ticks 0..14) — coquille ramenée à la hanche, torse enroulé, appuis profonds
    "reject_dial_charge": dict(frames=42, markers={"open": 6, "charged": 42},
        keys={0: P(), 12: P(arm_r=(0.3, 0.2, 0.25), arm_l=(-1.2, 0.3, 0.0), torso=(0.08, 0.5, 0.0), root_y=2.0, leg_r=0.25, leg_l=-0.35),
              30: P(arm_r=(0.35, 0.22, 0.28), arm_l=(-1.25, 0.32, 0.0), torso=(0.12, 0.6, 0.0), head=(-0.05, -0.2), root_y=2.4, leg_r=0.3, leg_l=-0.4),
              36: P(arm_r=(0.33, 0.21, 0.3), arm_l=(-1.22, 0.3, 0.02), torso=(0.12, 0.62, 0.01), head=(-0.05, -0.22), root_y=2.45, leg_r=0.3, leg_l=-0.4),
              42: P(arm_r=(0.36, 0.22, 0.27), arm_l=(-1.25, 0.32, 0.0), torso=(0.12, 0.6, 0.0), head=(-0.05, -0.2), root_y=2.4, leg_r=0.3, leg_l=-0.4)}),
    # Reject Dial : relâche (ticks 14..18) — le coup part à l'image 0
    "reject_dial_release": dict(frames=12, markers={"hit": 0},
        keys={0: P(arm_r=(0.36, 0.22, 0.27), arm_l=(-1.25, 0.32, 0.0), torso=(0.12, 0.6, 0.0), root_y=2.4, leg_r=0.3, leg_l=-0.4),
              3: P(arm_r=(-1.62, -0.05, 0.0), arm_l=(0.3, 0.0, -0.4), torso=(0.3, -0.5, 0.0), root_y=2.2, leg_r=-0.6, leg_l=0.5),
              12: P(arm_r=(-1.6, -0.06, 0.0), arm_l=(0.28, 0.0, -0.38), torso=(0.28, -0.48, 0.0), root_y=2.1, leg_r=-0.6, leg_l=0.5)}),
    # Reject Dial : contrecoup (ticks 16..28) — le corps est rejeté en arrière, bras projeté
    "reject_dial_recoil": dict(frames=36, markers={"recoil": 0},
        keys={0: P(arm_r=(-1.6, -0.06, 0.0), arm_l=(0.28, 0.0, -0.38), torso=(0.28, -0.48, 0.0), root_y=2.1, leg_r=-0.6, leg_l=0.5),
              4: P(arm_r=(-2.7, 0.3, 0.35), arm_l=(-1.2, 0.3, -0.7), torso=(-0.45, 0.2, 0.1), head=(-0.35, 0.0), root_y=1.0, leg_r=-0.5, leg_l=0.4),
              18: P(arm_r=(-1.0, 0.0, 0.4), arm_l=(-0.4, 0.0, -0.4), torso=(-0.2, 0.1, 0.0), head=(-0.1, 0.0), root_y=1.5, leg_r=-0.2, leg_l=0.2),
              36: P()}),
    # Axe Dial : armé à droite, tranche horizontale au tick 4 (image 12), suivi vers la gauche
    "axe_dial_slash": dict(frames=30, markers={"open": 6, "fire": 12},
        keys={0: P(), 6: P(arm_r=(-1.4, 0.95, 0.3), arm_l=(-0.4, 0.0, -0.2), torso=(0.05, 0.4, 0.0), root_y=0.8),
              12: P(arm_r=(-1.5, -0.8, 0.0), arm_l=(0.2, 0.0, -0.3), torso=(0.12, -0.45, 0.0), root_y=1.0, leg_r=-0.2, leg_l=0.2),
              18: P(arm_r=(-1.3, -1.15, 0.05), arm_l=(0.25, 0.0, -0.3), torso=(0.1, -0.55, 0.0), root_y=0.9, leg_r=-0.2, leg_l=0.2),
              30: P()}),
    # Flame Dial : jet canalisé, main gauche qui tient le poignet ; boucle 6..66 (vibration du jet)
    "flame_dial_channel": dict(frames=66, loop=(6, 66), markers={"open": 6},
        keys={0: P(), 6: P(arm_r=(-1.52, -0.08, 0.0), arm_l=(-1.3, 0.62, 0.0), torso=(0.1, -0.08, 0.0), root_y=0.8, leg_r=-0.25, leg_l=0.2),
              21: P(arm_r=(-1.55, -0.07, 0.01), arm_l=(-1.33, 0.63, 0.0), torso=(0.11, -0.08, 0.0), root_y=0.9, leg_r=-0.25, leg_l=0.2),
              36: P(arm_r=(-1.49, -0.09, -0.01), arm_l=(-1.28, 0.61, 0.0), torso=(0.09, -0.08, 0.0), root_y=0.75, leg_r=-0.25, leg_l=0.2),
              51: P(arm_r=(-1.54, -0.08, 0.01), arm_l=(-1.32, 0.62, 0.0), torso=(0.1, -0.09, 0.0), root_y=0.85, leg_r=-0.25, leg_l=0.2),
              66: P(arm_r=(-1.52, -0.08, 0.0), arm_l=(-1.3, 0.62, 0.0), torso=(0.1, -0.08, 0.0), root_y=0.8, leg_r=-0.25, leg_l=0.2)}),
    # Flash Dial : Dial levé vers l'ennemi, visage détourné, main gauche devant les yeux ; flash au tick 3 (image 9)
    "flash_dial_activate": dict(frames=24, markers={"open": 6, "flash": 9},
        keys={0: P(), 6: P(arm_r=(-2.3, -0.1, 0.1), arm_l=(-1.2, 0.5, 0.0), head=(0.15, 0.45)),
              9: P(arm_r=(-2.4, -0.1, 0.1), arm_l=(-2.0, 0.75, 0.0), head=(0.2, 0.5), torso=(0.0, 0.1, 0.0)),
              18: P(arm_r=(-2.3, -0.1, 0.1), arm_l=(-1.9, 0.7, 0.0), head=(0.15, 0.45)), 24: P()}),
    # Breath Dial : rafale — petit armé, poussée au tick 3 (image 9)
    "breath_dial_push": dict(frames=30, markers={"open": 6, "gust": 9},
        keys={0: P(), 5: P(arm_r=(-0.9, 0.2, 0.1), torso=(0.0, 0.2, 0.0)),
              9: P(arm_r=(-1.6, -0.05, 0.0), arm_l=(0.4, 0.0, -0.2), torso=(0.15, -0.25, 0.0), leg_r=-0.3, leg_l=0.2, root_y=0.6),
              20: P(arm_r=(-1.55, -0.06, 0.0), arm_l=(0.35, 0.0, -0.2), torso=(0.12, -0.2, 0.0), root_y=0.5), 30: P()}),
    # Jet Dial : élan — buste penché, bras en arrière (le jet sort du Dial vers l'arrière), jambes tendues
    "jet_dial_dash": dict(frames=24, markers={"open": 0, "boost": 3},
        keys={0: P(), 3: P(arm_r=(0.9, 0.0, 0.25), arm_l=(0.9, 0.0, -0.25), torso=(0.55, 0.0, 0.0), head=(-0.4, 0.0), root_y=1.5, leg_r=-0.6, leg_l=0.6),
              18: P(arm_r=(0.95, 0.0, 0.28), arm_l=(0.92, 0.0, -0.27), torso=(0.55, 0.0, 0.0), head=(-0.4, 0.0), root_y=1.5, leg_r=-0.55, leg_l=0.55),
              24: P(arm_r=(0.3, 0.0, 0.1), arm_l=(0.3, 0.0, -0.1), torso=(0.2, 0.0, 0.0), head=(-0.15, 0.0), root_y=0.6)}),
    # Milky Dial : vise le sol devant, puis balaie vers le haut (le chemin de nuage se dépose image 6..39)
    "milky_dial_release": dict(frames=42, mask=dict(legs=False), markers={"open": 3, "stream": 6},
        keys={0: P(), 6: P(arm_r=(-0.9, -0.1, 0.0), torso=(0.25, 0.0, 0.0), head=(0.3, 0.0)),
              36: P(arm_r=(-1.55, -0.05, 0.0), torso=(0.05, 0.0, 0.0), head=(0.0, 0.0)), 42: P()}),
    # Vision Dial : Dial porté à l'œil, deux mains ; déclic au tick 6 (image 18)
    "vision_dial_capture": dict(frames=36, mask=dict(legs=False), markers={"open": 9, "shot": 18},
        keys={0: P(), 10: P(arm_r=(-1.9, -0.45, 0.0), arm_l=(-1.85, 0.5, 0.0), head=(0.05, 0.0)),
              18: P(arm_r=(-1.96, -0.47, 0.0), arm_l=(-1.88, 0.5, 0.0), head=(0.07, 0.0)),
              28: P(arm_r=(-1.9, -0.45, 0.0), arm_l=(-1.85, 0.5, 0.0), head=(0.05, 0.0)), 36: P()}),
}

# --------------------------------------------------------------------------- squelette
def mc_to_bl(x, y, z):
    return (x, z, -y)

def build_rig():
    bpy.ops.wm.read_factory_settings(use_empty=True)
    sc = bpy.context.scene
    sc.render.fps = FPS
    arm_data = bpy.data.armatures.new("DialRig")
    rig = bpy.data.objects.new("DialRig", arm_data)
    sc.collection.objects.link(rig)
    bpy.context.view_layer.objects.active = rig
    bpy.ops.object.mode_set(mode='EDIT')
    def bone(name, pivot_mc, parent=None):
        b = arm_data.edit_bones.new(name)
        h = mc_to_bl(*pivot_mc)
        b.head = h
        b.tail = (h[0], h[1] + 2.0, h[2])   # le long de +Y : axes de l'os = axes du squelette
        b.roll = 0.0
        if parent:
            b.parent = arm_data.edit_bones[parent]
        return b
    bone("root", (0, 12, 0))
    bone("torso", (0, 12, 0), "root")
    bone("head", (0, 0, 0), "torso")
    bone("arm.R", (-5, 2, 0), "torso")
    bone("arm.L", (5, 2, 0), "torso")
    bone("leg.R", (-1.9, 12, 0), "root")
    bone("leg.L", (1.9, 12, 0), "root")
    bpy.ops.object.mode_set(mode='POSE')
    for pb in rig.pose.bones:
        pb.rotation_mode = 'XZY'
    bpy.ops.object.mode_set(mode='OBJECT')
    # boîtes du joueur (modèle Minecraft, px) attachées aux os
    boxes = {"torso": ((-4, 0, -2), (4, 12, 2)), "head": ((-4, -8, -4), (4, 0, 4)),
             "arm.R": ((-8, -2, -2), (-4, 10, 2)), "arm.L": ((4, -2, -2), (8, 10, 2)),
             "leg.R": ((-3.9, 12, -2), (0.1, 24, 2)), "leg.L": ((-0.1, 12, -2), (3.9, 24, 2))}
    # les bras : boîte autour du pivot de l'épaule (pivot -5,2 : bras de x -8..-4, y 0..12 du modèle)
    boxes["arm.R"] = ((-8, 0, -2), (-4, 12, 2))
    boxes["arm.L"] = ((4, 0, -2), (8, 12, 2))
    mat = bpy.data.materials.new("skin")
    mat.diffuse_color = (0.86, 0.68, 0.55, 1.0)
    for bname, (lo, hi) in boxes.items():
        me = bpy.data.meshes.new(bname + "_box")
        x0, y0, z0 = lo
        x1, y1, z1 = hi
        corners = [mc_to_bl(x, y, z) for x in (x0, x1) for y in (y0, y1) for z in (z0, z1)]
        faces = [(0, 1, 3, 2), (4, 6, 7, 5), (0, 4, 5, 1), (2, 3, 7, 6), (0, 2, 6, 4), (1, 5, 7, 3)]
        me.from_pydata(corners, [], faces)
        me.materials.append(mat)
        ob = bpy.data.objects.new(bname + "_box", me)
        sc.collection.objects.link(ob)
        ob.parent = rig
        ob.parent_type = 'BONE'
        ob.parent_bone = bname
        # parent_type BONE place l'objet à la queue de l'os : on compense pour garder les coordonnées du modèle
        pb = rig.pose.bones[bname]
        tail = pb.bone.tail_local
        ob.matrix_parent_inverse.identity()
        ob.location = (-tail[0], -tail[1], -tail[2])
    # Dial dans la main droite : grip_socket à (-1, 10, -2) du bras (comme Minecraft tient un objet), ouverture devant
    bpy.ops.mesh.primitive_cone_add(vertices=12, radius1=2.5, radius2=0.6, depth=4.0)
    dial = bpy.context.active_object
    dial.name = "dial_in_hand"
    dial.parent = rig
    dial.parent_type = 'BONE'
    dial.parent_bone = "arm.R"
    tail = rig.pose.bones["arm.R"].bone.tail_local
    grip = mc_to_bl(-6, 12, -2)
    dial.location = (grip[0] - tail[0], grip[1] - tail[1], grip[2] - tail[2])
    for name, off in (("grip_socket", (0, 0, 0)), ("emission_point", (0, 0, -2.5))):
        e = bpy.data.objects.new(name, None)
        sc.collection.objects.link(e)
        e.parent = dial
        e.location = off
        e.empty_display_size = 0.8
    return rig

def apply_pose(rig, pose):
    def rot(bname, v):
        x, y, z = v
        rig.pose.bones[bname].rotation_euler = (x, z, -y)   # (xRot, yRot, zRot) Minecraft -> XZY Blender
    for pb in rig.pose.bones:
        pb.rotation_euler = (0, 0, 0)
        pb.location = (0, 0, 0)
    t = pose.get("torso", (0, 0, 0))
    rot("torso", t)
    h = pose.get("head", (0, 0))
    rot("head", (h[0], h[1], 0))
    rot("arm.R", pose.get("arm_r", (0, 0, 0)))
    rot("arm.L", pose.get("arm_l", (0, 0, 0)))
    rot("leg.R", (pose.get("leg_r", 0), 0, 0))
    rot("leg.L", (pose.get("leg_l", 0), 0, 0))
    # root_y : px vers le bas (Minecraft) -> Z négatif dans Blender ; dans le repère de l'os (Y le long de l'os) : -Z
    rig.pose.bones["root"].location = (0, 0, -pose.get("root_y", 0.0))

def sample(rig):
    pb = rig.pose.bones
    def mc(bname):
        e = pb[bname].rotation_euler
        return (e[0], -e[2], e[1])
    t, h, r, l = mc("torso"), mc("head"), mc("arm.R"), mc("arm.L")
    return [round(-pb["root"].location[2], 4), round(t[0], 4), round(t[1], 4), round(t[2], 4), round(h[0], 4), round(h[1], 4),
            round(r[0], 4), round(r[1], 4), round(r[2], 4), round(l[0], 4), round(l[1], 4), round(l[2], 4),
            round(mc("leg.R")[0], 4), round(mc("leg.L")[0], 4)]

def main():
    os.makedirs(OUT_JSON, exist_ok=True)
    rig = build_rig()
    sc = bpy.context.scene
    rig.animation_data_create()
    for name, a in ANIMS.items():
        act = bpy.data.actions.new(name)
        act.use_fake_user = True
        rig.animation_data.action = act
        for f, pose in sorted(a["keys"].items()):
            apply_pose(rig, pose)
            for b in rig.pose.bones:
                b.keyframe_insert("rotation_euler", frame=f)
            rig.pose.bones["root"].keyframe_insert("location", frame=f)
        for m, f in a.get("markers", {}).items():
            assert f % 3 == 0, (name, m, f)
            try:
                pm = act.pose_markers.new(m)
                pm.frame = f
            except Exception:
                pass
        rows = []
        for f in range(a["frames"] + 1):
            sc.frame_set(f)
            rows.append(sample(rig))
        mask = {"arm_r": True, "arm_l": True, "torso": True, "legs": True}
        mask.update(a.get("mask", {}))
        data = {"name": name, "fps": FPS, "frames": a["frames"], "loop": list(a["loop"]) if a.get("loop") else None,
                "markers": a.get("markers", {}), "mask": mask, "channels": CHANNELS, "data": rows}
        with open(os.path.join(OUT_JSON, name + ".json"), "w", encoding="utf-8") as fh:
            json.dump(data, fh, separators=(",", ":"))
        print("anim", name, a["frames"], "images")
    rig.animation_data.action = bpy.data.actions["impact_dial_release"]
    sc.frame_start, sc.frame_end = 0, 42
    bpy.ops.wm.save_as_mainfile(filepath=OUT_BLEND)
    print("OK", OUT_BLEND)

main()
