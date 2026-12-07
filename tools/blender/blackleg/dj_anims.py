"""Jambe Noire : garde et animations de déplacement (60 images par seconde), écrites avec dj_pose.

Chaque animation : dict name, frames, loop, keys [(image, pose, style)], events [(image, nom)].
Les boucles de marche et de course sont NORMALISÉES (une foulée complète) : en jeu leur vitesse suit la distance
parcourue (comme la marche de Minecraft), pas l'horloge.
"""
import math

from dj_pose import arm, leg, lerp_pose, mirror, neutral, pose

TAU = 2 * math.pi


def smoothstep(x):
    x = max(0.0, min(1.0, x))
    return x * x * (3 - 2 * x)


# --------------------------------------------------------------------------------------------------- garde

# Garde de trois quarts : jambe gauche devant, poids sur la jambe arrière (droite, la jambe qui s'embrase), genoux
# légèrement pliés, buste droit, mains basses et relâchées, regard droit devant.
STANCE = pose(
    hips=(0.45, -1.9, -0.9),
    pelvis=(5, -40, -3),
    spine=(2, 10, 1.5),
    chest=(-7, 12, 1.5),
    neck=(-1, 8, 0),
    head=(-4, 10, -1),
    arm_R=arm(dir=(0.26, -1.0, -0.2), elbow=16, twist=10, sh=(0, 0, -1)),
    arm_L=arm(dir=(0.2, -1.0, 0.1), elbow=22, twist=6),
    leg_L=leg(pos=(2.5, 2.35, 5.6), rot=(9, -14, 0)),
    leg_R=leg(pos=(2.7, 2.0, -3.9), rot=(0, 58, 0)),
)


def stance_breath(b, sway):
    """Garde respirante : b = inspiration (0..1), sway = balancement du poids (-1..1)."""
    S = STANCE

    def add(k, d):
        return [a + x for a, x in zip(S[k], d)]

    ar, al = S["arm.R"], S["arm.L"]
    return pose(
        S,
        hips=add("hips", (0.15 * sway, 0.18 * b, -0.1 * sway)),
        pelvis=add("pelvis", (-0.5 * b, 0.8 * sway, -0.7 * sway)),
        spine=add("spine", (-0.4 * b, 0, 0.3 * sway)),
        chest=add("chest", (-1.6 * b, -0.6 * sway, 0)),
        neck=add("neck", (0.5 * b, 0, 0)),
        head=add("head", (0.6 * b, -0.8 * sway, 0.6 * sway)),
        arm_R={"dir": [ar["dir"][0] + 0.02 * b, -1.0, ar["dir"][2] - 0.03 * b], "elbow": ar["elbow"] + 2 * b,
               "sh": [0, 0, ar["sh"][2] + 1.4 * b]},
        arm_L={"dir": [al["dir"][0] + 0.02 * b, -1.0, al["dir"][2] + 0.02 * sway], "elbow": al["elbow"] + 2 * b,
               "sh": [0, 0, al["sh"][2] + 1.4 * b]},
    )


def anim_idle():
    n = 150
    keys = []
    for f in range(0, n + 1, 10):
        t = f / n
        b = 0.5 - 0.5 * math.cos(TAU * t)
        sway = math.sin(TAU * t - 0.6)
        keys.append((f, stance_breath(b, sway), "auto"))
    return {"name": "diable_idle", "frames": n, "loop": True, "keys": keys}


def anim_combat_stance():
    """Entrée en garde (depuis la pose debout de Minecraft) : 0,35 s."""
    n = 21
    mid = lerp_pose(neutral(), STANCE, 0.55)
    mid["leg.L"]["pos"] = [2.2, 3.6, 2.6]          # le pied avant se lève puis se pose devant
    mid["leg.R"]["rot"] = [0, 35, 0]
    return {"name": "diable_stance_in", "frames": n, "loop": False,
            "keys": [(0, neutral(), "smooth"), (9, mid, "smooth"), (n, STANCE, "smooth")]}


# --------------------------------------------------------------------------------------------------- marche, course

def foot_cycle(ph, stride, stance, lift, toe_off, heel, tuck=0.0):
    """Pied pendant une foulée (ph 0..1, posé à ph = 0) : (avant, hauteur cheville, tangage du pied)."""
    if ph < stance:
        u = ph / stance
        z = stride - 2 * stride * u
        pitch = heel * (1 - smoothstep(u / 0.18)) + toe_off * smoothstep((u - 0.62) / 0.38)
        h = 2.0 + 0.9 * (toe_off / 30.0) * smoothstep((u - 0.62) / 0.38)
        return z, h, pitch
    u = (ph - stance) / (1 - stance)
    z = -stride + 2 * stride * smoothstep(u)
    # talon qui remonte derrière (course) puis genou qui part devant
    z -= tuck * math.sin(math.pi * min(1.0, u / 0.6)) * (1 - u)
    h = 2.0 + 0.9 * (toe_off / 30.0) * (1 - smoothstep(u / 0.3)) + lift * math.sin(math.pi * u) ** 0.9
    pitch = toe_off * (1 - smoothstep(u / 0.55)) + heel * smoothstep((u - 0.7) / 0.3)
    return z, h, pitch


def walk_pose(t):
    """Marche décontractée et sûre d'elle : bassin qui roule, épaules qui contre-tournent, mains basses."""
    p = neutral()
    st, stride = 0.6, 5.2
    for s, side, off in (("L", 1, 0.0), ("R", -1, 0.5)):
        ph = (t + off) % 1.0
        z, h, pitch = foot_cycle(ph, stride, st, 3.0, 28.0, -14.0)
        p[f"leg.{s}"] = leg(pos=(1.75, h, z), rot=(pitch, 6, 0))
    c = math.cos(TAU * t)
    sn = math.sin(TAU * t)
    p["hips"] = [0.45 * sn, -0.95 + 0.5 * math.cos(2 * TAU * (t - 0.28)), 0.0]
    p["pelvis"] = [3, -7 * c, 3 * sn]
    p["spine"] = [2, 2.5 * c, -1.2 * sn]
    p["chest"] = [-3, 8 * c, -1.0 * sn]
    p["neck"] = [0, -1.5 * c, 0]
    p["head"] = [-2 + 0.8 * math.cos(2 * TAU * (t - 0.32)), -2 * c, 0.8 * sn]
    lag = math.cos(TAU * (t - 0.07))
    for s, sgn in (("L", -1), ("R", 1)):
        fwd = sgn * 0.26 * lag
        p[f"arm.{s}"] = arm(dir=(0.17, -1.0, fwd), elbow=13 + 9 * max(0.0, fwd / 0.26), twist=6,
                             sh=(0, 0, 1.2 * sgn * lag))
    return p


def sprint_pose(t):
    """Course : buste penché, genoux qui montent, talons qui remontent derrière, phase en l'air, bras qui battent."""
    p = neutral()
    st, stride = 0.38, 7.6
    for s, side, off in (("L", 1, 0.0), ("R", -1, 0.5)):
        ph = (t + off) % 1.0
        z, h, pitch = foot_cycle(ph, stride, st, 5.6, 40.0, -8.0, tuck=4.5)
        p[f"leg.{s}"] = leg(pos=(1.7, h, z), rot=(pitch, 4, 0))
    c = math.cos(TAU * t)
    sn = math.sin(TAU * t)
    p["hips"] = [0.3 * sn, -1.3 + 0.9 * math.cos(2 * TAU * (t - 0.44)), 0.6]
    p["pelvis"] = [10, -9 * c, 2.5 * sn]
    p["spine"] = [6, 3 * c, -1 * sn]
    p["chest"] = [2, 10 * c, -1 * sn]
    p["neck"] = [-6, -2 * c, 0]
    p["head"] = [-10 + 1.2 * math.cos(2 * TAU * (t - 0.47)), -2 * c, 0]
    lag = math.cos(TAU * (t - 0.05))
    for s, sgn in (("L", -1), ("R", 1)):
        a = math.radians(sgn * 48 * lag + 8)
        p[f"arm.{s}"] = arm(dir=(0.14, -math.cos(a), math.sin(a)), elbow=82 + 14 * sgn * lag, twist=4)
    return p


def cycle(name, fn, n, step=2):
    keys = [(f, fn(f / n), "auto") for f in range(0, n + 1, step)]
    return {"name": name, "frames": n, "loop": True, "keys": keys}


def anim_walk():
    return cycle("diable_walk", walk_pose, 40)


def anim_sprint():
    return cycle("diable_sprint", sprint_pose, 32)


# --------------------------------------------------------------------------------------------------- saut, chute, atterrissage

AIR = pose(
    hips=(0, 0.6, 0),
    pelvis=(-3, -6, 0),
    spine=(2, 2, 0),
    chest=(3, 3, 0),
    head=(-8, 1, 0),
    arm_R=arm(dir=(0.85, 0.05, 0.35), elbow=32, twist=10),
    arm_L=arm(dir=(0.8, -0.05, 0.45), elbow=28, twist=10),
    leg_L=leg(pos=(2.0, 7.2, 2.8), rot=(0, 0, 0), lock=0.0, toe=22),
    leg_R=leg(pos=(2.0, 5.2, -3.0), rot=(0, 0, 0), lock=0.0, toe=30),
)

FALL = pose(
    AIR,
    hips=(0, 0.2, 0),
    pelvis=(2, -4, 0),
    chest=(1, 2, 0),
    head=(-6, 1, 0),
    arm_R=arm(dir=(0.9, 0.18, 0.2), elbow=24, twist=12),
    arm_L=arm(dir=(0.9, 0.12, 0.3), elbow=22, twist=12),
    leg_L=leg(pos=(2.1, 3.6, 2.2), lock=0.0, toe=14),
    leg_R=leg(pos=(2.1, 3.1, -1.4), lock=0.0, toe=20),
)


def anim_jump():
    """Départ du saut (le joueur quitte déjà le sol) : poussée, jambes qui se replient, bras en balancier."""
    push = pose(
        hips=(0, -0.4, 0.3),
        pelvis=(8, -8, 0), spine=(5, 3, 0), chest=(-4, 3, 0), head=(-6, 2, 0),
        arm_R=arm(dir=(0.3, -0.35, 0.9), elbow=30, twist=6),
        arm_L=arm(dir=(0.25, -0.45, 0.85), elbow=34, twist=6),
        leg_L=leg(pos=(1.8, 1.6, 1.0), lock=0.0, toe=38),
        leg_R=leg(pos=(1.8, 1.5, -0.8), lock=0.0, toe=42),
    )
    extend = pose(
        push,
        hips=(0, 0.4, 0),
        pelvis=(2, -7, 0), spine=(1, 2, 0), chest=(-2, 3, 0), head=(-10, 2, 0),
        arm_R=arm(dir=(0.45, 0.55, 0.75), elbow=26, twist=8),
        arm_L=arm(dir=(0.4, 0.5, 0.8), elbow=24, twist=8),
        leg_L=leg(pos=(1.9, 1.2, 0.6), lock=0.0, toe=45),
        leg_R=leg(pos=(1.9, 1.4, -1.2), lock=0.0, toe=45),
    )
    tuck = pose(
        AIR,
        hips=(0, 0.9, 0),
        leg_L=leg(pos=(2.0, 8.0, 3.2), lock=0.0, toe=18),
        leg_R=leg(pos=(2.0, 5.8, -3.4), lock=0.0, toe=32),
        arm_R=arm(dir=(0.9, 0.2, 0.3), elbow=30, twist=10),
        arm_L=arm(dir=(0.85, 0.1, 0.4), elbow=26, twist=10),
    )
    return {"name": "diable_jump", "frames": 30, "loop": False,
            "keys": [(0, push, "smooth"), (5, extend, "smooth"), (15, tuck, "smooth"), (30, AIR, "smooth")]}


def anim_fall():
    n = 60
    keys = []
    for f in range(0, n + 1, 10):
        t = f / n
        w = math.sin(TAU * t)
        p = pose(
            FALL,
            arm_R={"dir": [0.9, 0.18 + 0.12 * w, 0.2]},
            arm_L={"dir": [0.9, 0.12 - 0.1 * w, 0.3]},
            leg_L={"pos": [2.1, 3.6 + 0.5 * w, 2.2 - 0.3 * w]},
            leg_R={"pos": [2.1, 3.1 - 0.4 * w, -1.4 + 0.3 * w]},
            head=(-6 + 1.0 * w, 1, 0),
        )
        keys.append((f, p, "auto"))
    return {"name": "diable_fall", "frames": n, "loop": True, "keys": keys}


def anim_landing():
    """Réception : contact, écrasement (genoux qui encaissent), puis deux petits pas pour reprendre la garde."""
    contact = pose(
        hips=(0, -2.6, -0.4),
        pelvis=(10, -14, 0), spine=(6, 4, 0), chest=(2, 5, 0), neck=(-2, 2, 0), head=(-12, 3, 0),
        arm_R=arm(dir=(0.55, -0.6, 0.55), elbow=36, twist=10),
        arm_L=arm(dir=(0.5, -0.65, 0.6), elbow=34, twist=10),
        leg_L=leg(pos=(2.3, 2.0, 2.6), rot=(0, -4, 0)),
        leg_R=leg(pos=(2.5, 2.0, -1.9), rot=(0, 30, 0)),
    )
    squash = pose(
        contact,
        hips=(0, -4.0, -0.7),
        pelvis=(15, -16, 0), spine=(8, 5, 0), chest=(3, 6, 0), head=(-17, 3, 0),
        arm_R=arm(dir=(0.6, -0.55, 0.62), elbow=40, twist=12),
        arm_L=arm(dir=(0.55, -0.6, 0.66), elbow=38, twist=12),
    )
    rise = lerp_pose(squash, STANCE, 0.55)
    rise["leg.L"] = leg(pos=(2.35, 3.4, 3.8), rot=(-6, -8, 0))      # le pied avant se replace
    rise["leg.R"] = dict(contact["leg.R"])
    step_r = lerp_pose(rise, STANCE, 0.6)
    step_r["leg.L"] = dict(STANCE["leg.L"])
    step_r["leg.R"] = leg(pos=(2.55, 3.0, -3.0), rot=(0, 45, 0))      # puis le pied arrière
    return {"name": "diable_landing", "frames": 26, "loop": False,
            "keys": [(0, contact, "hit"), (5, squash, "smooth"), (13, rise, "smooth"), (19, step_r, "smooth"),
                     (26, STANCE, "smooth")],
            "events": [(0, "land")]}


LOCOMOTION = [anim_idle, anim_combat_stance, anim_walk, anim_sprint, anim_jump, anim_fall, anim_landing]
