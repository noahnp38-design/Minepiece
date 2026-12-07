"""Jambe Noire / Diable Jambe : activation et désactivation du mode Diable (V), Premier Hachis, Extra Hachis et
Flambage Shot, en version normale et améliorée (Diable). 60 images par seconde, repère perso (dj_pose).

Les instants d'impact suivent le cahier des charges (le serveur frappe aux mêmes instants) :
  Premier Hachis  0-150 ms préparation, 150-350 propulsion, 350-500 frappe (impact 400 ms), 500-800 retour
  Extra Hachis    0-250 préparation et saut, 250-2000 rafale, 2000-2200 coup final (impact 2133 ms), 2200-2600 retour
  Flambage Shot   0-300 préparation, 300-700 saut, 700-1200 préparation aérienne, 1200-1450 rotation et frappe
                  (impact 1450 ms), 1450-2000 impact, 2000-2800 descente et retour
Déplacements de la racine (élan, saut) : en jeu c'est le serveur qui déplace vraiment le joueur (collisions) ; la
distance de l'aperçu sert de référence (Premier Hachis : 3 blocs ici, jusqu'à 10 en jeu).

Caméras de cinématique (mode V et Flambage Shot amélioré) : clés (image, œil, cible, focale) dans le repère du joueur
(px : X gauche, Y haut, Z avant), interpolées en douceur (smoothstep), les mêmes en jeu.
"""
import math

from dj_anims import STANCE, smoothstep
from dj_pose import arm, chamber, leg, lerp_pose, pose, reach

F = 60.0


def ms(t):
    return t * F / 1000.0


def with_root(p, x=0.0, y=0.0, z=0.0, pitch=0.0, yaw=0.0, roll=0.0):
    p = pose(p)
    p["root"] = [x, y, z]
    p["root_rot"] = [pitch, yaw, roll]
    return p


# --------------------------------------------------------------------------------------------------- mode Diable (V)

def spin_yaw(u, turns):
    """Vrille : démarre lentement, s'emballe, freine net à la fin (u 0..1 -> angle)."""
    # vitesse : rampe 0 -> 1 sur 40 %, plateau, freinage sur les 8 derniers %
    steps = 400
    tot, acc = 0.0, []
    for i in range(steps + 1):
        x = i / steps
        v = smoothstep(x / 0.4) * (1 - smoothstep((x - 0.92) / 0.08) * 0.85)
        tot += v
        acc.append(tot)
    k = min(steps, max(0, int(round(u * steps))))
    return -360.0 * turns * acc[k] / acc[-1]


def anim_activation():
    n = 210
    S = STANCE
    keys = [(0, S, "smooth")]
    # 0-0,5 s : le pied droit vient se placer sous le corps (pivot), le gauche se lève, les bras s'ouvrent
    gather = pose(S, hips=(1.0, -2.0, -0.6), pelvis=(6, -22, -3), spine=(4, 6, 0), chest=(-2, 8, 0), neck=(0, 4, 0),
                  head=(4, 6, 0),
                  arm_R=arm(dir=(0.55, -0.85, -0.25), elbow=22, twist=12),
                  arm_L=arm(dir=(0.55, -0.85, 0.2), elbow=22, twist=12),
                  leg_R=leg(pos=(1.0, 4.2, -2.2), rot=(25, 30, 0), lock=0.5))
    keys.append((10, gather, "smooth"))
    coil = pose(neutral_spin(), hips=(1.6, -2.6, 0.0), pelvis=(8, 25, -5), spine=(6, 10, 0), chest=(4, 14, 0),
                head=(10, 10, 0),
                arm_R=arm(dir=(0.9, -0.1, -0.5), elbow=18, twist=15),
                arm_L=arm(dir=(0.9, -0.05, 0.5), elbow=18, twist=15),
                leg_L=leg(pos=(2.3, 4.5, 3.0), lock=0.0, toe=20))
    keys.append((24, coil, "smooth"))                      # élan pris dans l'autre sens (anticipation)
    # 0,5-1,7 s : vrille sur le pied droit (6 tours), bras qui se replient (elle s'accélère)
    for f in range(30, 103, 3):
        u = (f - 30) / 72.0
        tuck = smoothstep((u - 0.1) / 0.35)
        p = neutral_spin()
        p["root_rot"] = [0.0, spin_yaw(u, 6), -2.0 * tuck]
        lean = 3 * math.sin(u * 23)
        p["pelvis"] = [4, 0, -4 + 0.5 * lean]
        p["chest"] = [-4, 0, 1]
        p["head"] = [6 - 4 * tuck, 0, 0]
        p["arm.R"] = arm(dir=(0.9 - 0.7 * tuck, -0.1 - 0.9 * tuck, -0.1 + 0.25 * tuck), elbow=18 + 60 * tuck, twist=15)
        p["arm.L"] = arm(dir=(0.9 - 0.7 * tuck, -0.1 - 0.9 * tuck, 0.1 + 0.25 * tuck), elbow=18 + 60 * tuck, twist=15)
        p["leg.L"] = leg(pos=(2.3 - 0.4 * tuck, 4.5 + 3.0 * tuck, 3.0 - 1.0 * tuck), lock=0.0, toe=20 + 15 * tuck)
        keys.append((f, p, "auto" if 30 < f < 102 else "smooth"))
    # arrêt net : le pied gauche se plante devant, le corps est emporté par l'élan, bras jetés
    stop_yaw = spin_yaw(1.0, 6)
    brake = pose(neutral_spin(), hips=(0.8, -2.2, 3.2), pelvis=(10, -18, 2), spine=(6, 4, 0), chest=(2, 6, -2),
                 head=(-6, 8, 0),
                 arm_R=arm(dir=(0.95, 0.25, -0.2), elbow=20, twist=15),
                 arm_L=arm(dir=(0.95, 0.15, 0.3), elbow=20, twist=15),
                 leg_L=leg(pos=(2.5, 2.0, 5.2), rot=(0, -12, 0)),
                 leg_R=leg(pos=(0.6, 2.4, 0.3), rot=(15, 25, 0), lock=0.8))
    brake["root_rot"] = [0.0, stop_yaw, 0.0]
    keys.append((106, brake, "hit"))
    # 1,7-2,3 s : gros plan sur la jambe droite qui chauffe : genou levé, pied qui se tend et se tourne
    show = pose(brake, hips=(0.6, -1.3, 4.0), pelvis=(-2, -20, 1), spine=(0, 4, 0), chest=(-4, 6, 0),
                neck=(6, 2, 0), head=(16, 6, 0),
                arm_R=arm(dir=(0.35, -1.0, -0.1), elbow=18, twist=10),
                arm_L=arm(dir=(0.3, -1.0, 0.1), elbow=22, twist=8),
                leg_R=leg(pos=(1.4, 7.0, 4.6), lock=0.0, toe=10))
    keys.append((118, show, "smooth"))
    heat = pose(show, leg_R=leg(pos=(1.5, 7.6, 5.4), lock=0.0, toe=28), head=(20, 4, 0), pelvis=(-4, -20, 1))
    keys.append((136, heat, "smooth"))
    # 2,3-2,8 s : embrasement jusqu'au genou (sursaut de la jambe), la tête se relève vers l'avant
    ignite = pose(heat, leg_R=leg(pos=(1.6, 9.0, 6.4), lock=0.0, toe=35), pelvis=(-8, -22, 2), chest=(-8, 6, 0),
                  head=(4, 6, 0),
                  arm_R=arm(dir=(0.6, -0.8, -0.2), elbow=20, twist=12),
                  arm_L=arm(dir=(0.55, -0.8, 0.2), elbow=22, twist=12))
    keys.append((142, ignite, "snap"))
    rise = pose(ignite, head=(-6, 8, 0), neck=(-2, 4, 0), chest=(-10, 6, 0), pelvis=(-6, -24, 2),
                leg_R=leg(pos=(1.6, 8.6, 6.2), lock=0.0, toe=38),
                arm_R=arm(dir=(0.3, -1.0, -0.12), elbow=16, twist=10),
                arm_L=arm(dir=(0.25, -1.0, 0.1), elbow=20, twist=8))
    keys.append((166, rise, "smooth"))
    # 2,8-3,5 s : pose finale (la jambe en feu levée, menton haut), puis retour à la garde
    final = pose(rise, hips=(0.5, -1.0, 4.0), pelvis=(-8, -28, 2), chest=(-12, 8, 0), head=(-8, 10, -2),
                 leg_R=leg(pos=(1.5, 9.2, 6.8), lock=0.0, toe=40))
    keys.append((182, final, "smooth"))
    keys.append((192, pose(final, chest=(-11, 8, 0), head=(-7, 10, -2)), "smooth"))
    down = lerp_pose(final, STANCE, 0.55)
    down["leg.R"] = leg(pos=(2.4, 4.2, -1.5), rot=(15, 40, 0), lock=0.5)
    down["leg.L"] = dict(STANCE["leg.L"])
    down["root_rot"] = [0.0, stop_yaw, 0.0]
    keys.append((200, down, "smooth"))
    end = pose(S)
    end["root_rot"] = [0.0, stop_yaw, 0.0]
    keys.append((n, end, "smooth"))
    events = [(30, "spin_start"), (34, "sparks"), (102, "spin_stop"), (106, "brake"), (110, "heat_start"),
              (138, "ignite"), (142, "flare"), (168, "final_pose"), (n, "control")]
    cam = [
        (0, (34, 22, 58), (0, 17, 0), 40),
        (26, (30, 14, 50), (0, 13, 0), 38),
        (40, (40, 8, 36), (0, 9, 0), 32),
        (60, (10, 5, 56), (0, 9, 0), 32),
        (80, (-40, 7, 34), (0, 10, 0), 32),
        (100, (-46, 12, -6), (0, 12, 0), 34),
        (108, (-30, 9, 34), (-1, 8, 4), 30),
        (122, (-21, 8, 28), (-2, 7, 6), 28),
        (138, (-19, 9, 27), (-2, 8, 7), 26),
        (150, (-12, 16, 26), (-1, 16, 6), 26),
        (166, (-8, 28, 34), (0, 27, 4), 28),
        (182, (20, 12, 50), (0, 17, 3), 34),
        (200, (30, 18, 54), (0, 16, 2), 38),
    ]
    return {"name": "diable_activation", "frames": n, "loop": False, "keys": keys, "events": events, "camera": cam}


def neutral_spin():
    """Posture de vrille : pied droit sous l'axe (pivot), bassin carré, jambe gauche repliée."""
    p = pose(STANCE)
    p["hips"] = [1.6, -1.3, 0.0]
    p["pelvis"] = [4, 0, -4]
    p["spine"] = [2, 0, 1]
    p["chest"] = [-4, 0, 1]
    p["neck"] = [0, 0, 0]
    p["head"] = [6, 0, 0]
    p["leg.R"] = leg(pos=(0.0, 2.0, 0.0), rot=(0, 0, 0))
    p["leg.L"] = leg(pos=(2.3, 7.0, 2.0), lock=0.0, toe=30)
    return p


def anim_deactivation():
    S = STANCE
    lift = pose(S, hips=(0.9, -1.5, 0.6), pelvis=(2, -30, 2), chest=(-4, 10, 0), head=(14, 10, 0),
                leg_R=leg(pos=(2.2, 6.4, -1.0), lock=0.0, toe=8))
    stomp = pose(S, hips=(0.6, -2.8, -0.2), pelvis=(10, -34, -1), spine=(6, 8, 0), chest=(4, 10, 0), head=(10, 10, 0),
                 arm_R=arm(dir=(0.45, -0.85, -0.2), elbow=24, twist=12),
                 arm_L=arm(dir=(0.4, -0.85, 0.2), elbow=26, twist=10),
                 leg_R=leg(pos=(2.4, 2.0, -1.6), rot=(0, 40, 0)))
    rebound = pose(S, hips=(0.5, -1.6, -0.6), head=(-2, 8, 0), leg_R=leg(pos=(2.4, 2.0, -1.6), rot=(0, 40, 0)))
    step = pose(S, leg_R=leg(pos=(2.6, 3.4, -3.0), rot=(10, 50, 0), lock=0.6))
    return {"name": "diable_deactivation", "frames": 48, "loop": False,
            "keys": [(0, S, "smooth"), (10, lift, "smooth"), (18, stomp, "snap"), (26, rebound, "smooth"),
                     (36, step, "smooth"), (48, S, "smooth")],
            "events": [(18, "stomp"), (20, "smoke_puff")]}


# --------------------------------------------------------------------------------------------------- Premier Hachis

def anim_premier_hachis(enhanced=False):
    """Élan foudroyant puis coup de pied avant sauté de la jambe droite (Diable : vrille complète avant la frappe,
    élan plus haut, arrêt sur image à l'impact, glissade à la réception)."""
    n = 48
    S = STANCE
    D = 48.0                                     # distance de l'élan dans l'aperçu (px)
    e = 1.0 if not enhanced else 1.35
    keys = [(0, S, "smooth")]
    load = pose(S, hips=(0.6, -3.4 * e, -1.6), pelvis=(12, -50 - 10 * (e - 1) * 3, -4), spine=(8, 10, 0),
                chest=(4, 14, 0), neck=(0, 8, 0), head=(-14, 18, 0),
                arm_R=arm(dir=(0.35, -0.6, -0.75), elbow=30, twist=12),
                arm_L=arm(dir=(0.3, -0.5, 0.8), elbow=55, twist=8),
                leg_L=leg(pos=(2.5, 2.0, 5.0), rot=(0, -14, 0)),
                leg_R=leg(pos=(2.8, 2.8, -4.2), rot=(28, 50, 0)))
    keys.append((ms(150), load, "smooth"))
    # propulsion : le corps part comme une flèche, genou droit armé contre la poitrine, jambe gauche traînée derrière
    fly = pose(S, hips=(0, 0, 1), pelvis=(-4, -18, 0), spine=(8, 4, 0), chest=(8, 6, 0), neck=(-2, 2, 0),
               head=(-14, 6, 0),
               arm_R=arm(dir=(0.35, -0.45, -0.85), elbow=20, twist=10),
               arm_L=arm(dir=(0.25, -0.3, 0.9), elbow=40, twist=8),
               leg_L=leg(pos=(2.0, 4.0, -6.5), lock=0.0, toe=45))
    chamber(fly, "R", up=9.5, fwd=2.5, out=1.8, toe=30)
    fly = with_root(fly, 0, 6 * e, D * 0.4, yaw=-180 if enhanced else 0)
    keys.append((ms(250), fly, "smooth"))
    cocked = pose(fly, pelvis=(-10, -10, 0), spine=(4, 2, 0), chest=(2, 4, 0), head=(-10, 4, 0),
                  leg_L=leg(pos=(2.0, 5.5, -4.0), lock=0.0, toe=40))
    chamber(cocked, "R", up=10.5, fwd=3.6, out=1.6, toe=30)
    cocked = with_root(cocked, 0, 9 * e, D * 0.82, yaw=-330 if enhanced else 0)
    keys.append((ms(350), cocked, "smooth"))
    # frappe : jambe droite qui se détend d'un coup, bassin projeté, buste en contrepoids
    hit = pose(cocked, pelvis=(-18, 6, 0), spine=(-6, 0, 0), chest=(-4, 0, 0), neck=(2, 0, 0), head=(8, 0, 0),
               arm_R=arm(dir=(0.45, -0.25, -0.9), elbow=14, twist=10),
               arm_L=arm(dir=(0.35, 0.05, 0.95), elbow=35, twist=10),
               leg_L=leg(pos=(2.0, 5.0, -3.5), lock=0.0, toe=40))
    reach(hit, "R", 22, -4, ext=0.99, toe=55)
    hit = with_root(hit, 0, 9 * e, D * 0.96, yaw=-360 if enhanced else 0)
    keys.append((ms(400), hit, "snap"))
    follow = pose(hit, pelvis=(-20, 7, 0), head=(9, 0, 0))
    reach(follow, "R", 26, -4, ext=0.99, toe=58)
    follow = with_root(follow, 0, 8.5 * e, D, yaw=-360 if enhanced else 0)
    stop = 4 if enhanced else 0
    if enhanced:
        keys.append((ms(400) + stop, pose(hit), "smooth"))          # arrêt sur image (impact)
    keys.append((ms(470) + stop, follow, "smooth"))
    # retour : la jambe revient armée, réception genoux fléchis, garde
    back = pose(S, hips=(0, 0, 0.5), pelvis=(2, -16, 0), spine=(4, 4, 0), chest=(0, 6, 0), head=(-6, 6, 0),
                arm_R=arm(dir=(0.5, -0.7, -0.3), elbow=24, twist=12),
                arm_L=arm(dir=(0.5, -0.6, 0.4), elbow=30, twist=10),
                leg_L=leg(pos=(2.1, 3.8, 1.5), lock=0.0, toe=25))
    chamber(back, "R", up=8.0, fwd=3.0, out=1.8, toe=25)
    back = with_root(back, 0, 5 * e, D + 3, yaw=-360 if enhanced else 0)
    keys.append((ms(560), back, "smooth"))
    land = pose(S, hips=(0.2, -3.2, -0.4), pelvis=(10, -28, 0), spine=(6, 8, 0), chest=(2, 10, 0), head=(-10, 10, 0),
                arm_R=arm(dir=(0.5, -0.8, -0.25), elbow=24, twist=12),
                arm_L=arm(dir=(0.45, -0.75, 0.4), elbow=30, twist=10),
                leg_L=leg(pos=(2.4, 2.0, 3.2), rot=(0, -10, 0)),
                leg_R=leg(pos=(2.6, 2.0, -2.0), rot=(0, 45, 0)))
    land = with_root(land, 0, 0, D + 6 + (6 if enhanced else 0), yaw=-360 if enhanced else 0)
    keys.append((ms(650), land, "hit"))
    end = with_root(S, 0, 0, D + 6 + (8 if enhanced else 0), yaw=-360 if enhanced else 0)
    keys.append((n, end, "smooth"))
    events = [(ms(150), "dash"), (ms(400), "impact"), (ms(650), "land")]
    if enhanced:
        events.append((ms(160), "spin"))
    return {"name": "premier_hachis" + ("_enhanced" if enhanced else ""), "frames": n, "loop": False, "keys": keys,
            "events": events, "motion": {"dash": D}}


# --------------------------------------------------------------------------------------------------- Extra Hachis

# trajectoires variées : (élévation, azimut vers l'extérieur, rotation du genou, nom)
KICK_PATHS = [(8, 0, 0, "avant"), (34, 6, 10, "montant"), (18, -28, 40, "diagonale"), (14, 62, 85, "côté"),
              (-12, 4, 0, "descendant"), (26, -10, 20, "montant"), (4, 30, 60, "côté"), (-4, -18, 30, "diagonale")]


def anim_extra_hachis(enhanced=False):
    """Saut puis rafale de coups de pied (les deux jambes, trajectoires variées) en l'air, coup final de la jambe
    droite. Le nombre de coups VISIBLES (16 normal, 30 Diable) est indépendant des coups comptés par le serveur."""
    n = 156
    S = STANCE
    kicks = 30 if enhanced else 16
    keys = [(0, S, "smooth")]
    crouch = pose(S, hips=(0.4, -3.4, -1.0), pelvis=(14, -24, 0), spine=(6, 6, 0), chest=(2, 8, 0), head=(-12, 10, 0),
                  arm_R=arm(dir=(0.4, -0.6, -0.7), elbow=30, twist=12),
                  arm_L=arm(dir=(0.4, -0.6, -0.6), elbow=30, twist=12),
                  leg_L=leg(pos=(2.5, 2.0, 4.0), rot=(0, -12, 0)),
                  leg_R=leg(pos=(2.7, 2.6, -3.2), rot=(20, 45, 0)))
    keys.append((8, crouch, "smooth"))
    air = pose(S, hips=(0, 0.5, 0), pelvis=(-22, -6, 0), spine=(-4, 2, 0), chest=(6, 2, 0), neck=(4, 0, 0),
               head=(12, 2, 0),
               arm_R=arm(dir=(0.95, 0.15, -0.15), elbow=24, twist=14),
               arm_L=arm(dir=(0.95, 0.1, 0.1), elbow=24, twist=14))
    chamber(air, "R", up=9.0, fwd=3.0, toe=25)
    chamber(air, "L", up=8.0, fwd=2.0, toe=25)
    keys.append((15, with_root(air, 0, 10, 6), "smooth"))
    t0, t1 = 15.0, 120.0
    dur = (t1 - t0) / kicks
    events = [(4, "crouch"), (14, "jump")]
    for i in range(kicks):
        s = "R" if i % 2 == 0 else "L"
        o = "L" if s == "R" else "R"
        sg = 1 if s == "L" else -1
        elev, az, ks, _ = KICK_PATHS[(i * 3 + (i // 2)) % len(KICK_PATHS)]
        rise = (i / kicks)
        bob = math.sin(i * 1.7) * 1.2
        for phase, frac in (("ext", 0.5), ("ret", 1.0)):
            f = t0 + (i + frac) * dur
            p = pose(air)
            p["pelvis"] = [-22 - 4 * math.sin(i * 0.9), sg * 16 + (-6), sg * 6]
            p["spine"] = [-4, -sg * 4, 0]
            p["chest"] = [6 + 2 * math.sin(i), -sg * 10, -sg * 3]
            p["head"] = [12, sg * 8, 0]
            sw = 0.25 * (1 if phase == "ext" else -1)
            p["arm.R"] = arm(dir=(0.95, 0.15 + sg * sw, -0.15 - sg * sw), elbow=24 + 10 * (phase == "ext"), twist=14)
            p["arm.L"] = arm(dir=(0.95, 0.1 - sg * sw, 0.1 + sg * sw), elbow=24 + 10 * (phase == "ext"), twist=14)
            if phase == "ext":
                reach(p, s, elev, az, ext=0.98, toe=50, kspin=ks)
                chamber(p, o, up=8.5, fwd=2.5, toe=25)
                style = "snap"
            else:
                chamber(p, s, up=9.0, fwd=3.0, toe=25)
                chamber(p, o, up=8.5, fwd=3.5, toe=25)
                style = "smooth"
            keys.append((f, with_root(p, 0, 10 + bob + 2 * rise, 6 + 9 * rise + (0.8 if phase == "ext" else 0)),
                         style))
            if phase == "ext":
                events.append((f, f"kick_{s}"))
    # coup final : armé (torsion vers la gauche), puis circulaire de la jambe droite
    wind = pose(air, pelvis=(-16, 38, -6), spine=(-2, 10, 0), chest=(4, 12, 0), head=(10, -30, 0),
                arm_R=arm(dir=(0.9, 0.3, 0.4), elbow=30, twist=14),
                arm_L=arm(dir=(0.9, 0.2, -0.5), elbow=30, twist=14))
    chamber(wind, "R", up=10.0, fwd=-1.0, out=2.4, toe=30, kspin=60)
    chamber(wind, "L", up=7.5, fwd=2.0, toe=25)
    keys.append((ms(2050), with_root(wind, 0, 13, 16), "smooth"))
    fin = pose(air, pelvis=(-24, -55, 8), spine=(-4, -10, 0), chest=(4, -10, 0), head=(8, 60, 0),
               arm_R=arm(dir=(0.9, 0.3, -0.6), elbow=20, twist=14),
               arm_L=arm(dir=(0.95, 0.25, 0.5), elbow=22, twist=14))
    reach(fin, "R", 16, -10, ext=0.99, toe=55, kspin=85)
    chamber(fin, "L", up=6.5, fwd=1.0, toe=30)
    keys.append((ms(2133), with_root(fin, 0, 13, 18), "snap"))
    if enhanced:
        keys.append((ms(2133) + 3, with_root(fin, 0, 13, 18), "smooth"))      # arrêt sur image
    thru = pose(fin, pelvis=(-20, -80, 6), chest=(2, -16, 0), head=(6, 75, 0))
    reach(thru, "R", 8, -55, ext=0.95, toe=45, kspin=85)
    keys.append((ms(2200), with_root(thru, 0, 12, 19), "smooth"))
    land = pose(S, hips=(0.2, -3.4, -0.4), pelvis=(12, -30, 0), spine=(6, 8, 0), chest=(2, 10, 0), head=(-10, 10, 0),
                arm_R=arm(dir=(0.55, -0.75, -0.25), elbow=26, twist=12),
                arm_L=arm(dir=(0.5, -0.7, 0.4), elbow=30, twist=10),
                leg_L=leg(pos=(2.4, 2.0, 3.0), rot=(0, -10, 0)),
                leg_R=leg(pos=(2.6, 2.0, -2.2), rot=(0, 45, 0)))
    keys.append((ms(2380), with_root(land, 0, 0, 21), "hit"))
    keys.append((n, with_root(S, 0, 0, 21), "smooth"))
    events += [(ms(2133), "final_impact"), (ms(2380), "land")]
    return {"name": "extra_hachis" + ("_enhanced" if enhanced else ""), "frames": n, "loop": False, "keys": keys,
            "events": events}


# --------------------------------------------------------------------------------------------------- Flambage Shot

def anim_flambage_shot(enhanced=False):
    """Bond très haut, préparation aérienne (corps arqué, jambe droite levée au-dessus de la tête), salto avant
    foudroyant : le talon droit s'abat sur la cible en traçant un immense arc, qui l'écrase au sol ; descente et
    réception. Diable : vrille complète pendant la montée, arrêt sur image plus long, mini-cinématique."""
    n = 168
    S = STANCE
    H, Z = 42.0, 30.0                      # hauteur et avance au sommet (px)
    keys = [(0, S, "smooth")]
    crouch = pose(S, hips=(0.3, -4.4, -1.2), pelvis=(18, -12, 0), spine=(10, 2, 0), chest=(2, 4, 0), neck=(-4, 2, 0),
                  head=(-22, 4, 0),
                  arm_R=arm(dir=(0.4, -0.4, -0.85), elbow=24, twist=12),
                  arm_L=arm(dir=(0.4, -0.4, -0.8), elbow=24, twist=12),
                  leg_L=leg(pos=(2.6, 2.0, 3.4), rot=(0, -8, 0)),
                  leg_R=leg(pos=(2.8, 2.9, -3.0), rot=(30, 35, 0)))
    keys.append((ms(300), crouch, "smooth"))
    take = pose(S, hips=(0, 0.6, 0.4), pelvis=(-4, -4, 0), spine=(-2, 0, 0), chest=(-6, 0, 0), head=(-18, 0, 0),
                arm_R=arm(dir=(0.35, 0.85, 0.4), elbow=20, twist=10),
                arm_L=arm(dir=(0.35, 0.85, 0.45), elbow=20, twist=10),
                leg_L=leg(pos=(1.9, 1.4, 0.8), lock=0.0, toe=45),
                leg_R=leg(pos=(1.9, 1.2, -1.0), lock=0.0, toe=48))
    keys.append((ms(370), with_root(take, 0, 5, 3), "snap"))
    # montée : jambes qui se replient, (Diable : vrille complète)
    up = pose(take, pelvis=(-8, -4, 0), chest=(-2, 0, 0), head=(-12, 0, 0),
              arm_R=arm(dir=(0.9, 0.3, 0.1), elbow=26, twist=12),
              arm_L=arm(dir=(0.9, 0.25, 0.2), elbow=26, twist=12))
    chamber(up, "R", up=7.5, fwd=1.0, toe=30)
    chamber(up, "L", up=8.5, fwd=2.5, toe=25)
    keys.append((ms(540), with_root(up, 0, H * 0.75, Z * 0.6, yaw=-200 if enhanced else 0), "smooth"))
    keys.append((ms(700), with_root(up, 0, H * 0.95, Z * 0.85, yaw=-360 if enhanced else 0), "smooth"))
    # préparation aérienne : corps qui s'arque en arrière, jambe droite qui monte au-dessus de la tête
    arch = pose(S, hips=(0, 0.4, 0), pelvis=(-16, -6, 0), spine=(-8, 0, 0), chest=(-6, 0, 0), neck=(4, 0, 0),
                head=(14, 0, 0),
                arm_R=arm(dir=(0.95, 0.45, -0.2), elbow=20, twist=14),
                arm_L=arm(dir=(0.95, 0.4, 0.15), elbow=20, twist=14))
    reach(arch, "R", 78, -6, ext=0.96, toe=50)
    chamber(arch, "L", up=6.0, fwd=1.5, toe=30)
    yaw = -360 if enhanced else 0
    keys.append((ms(950), with_root(arch, 0, H, Z, pitch=-18, yaw=yaw), "smooth"))
    coil = pose(arch, pelvis=(-20, -6, 0), spine=(-9, 0, 0), chest=(-7, 0, 0))
    reach(coil, "R", 92, -6, ext=0.97, toe=55)
    keys.append((ms(1200), with_root(coil, 0, H - 1, Z + 2, pitch=-24, yaw=yaw), "smooth"))
    # rotation et frappe (impact à 1450 ms) : le buste s'enroule vers l'avant (tangage -32 -> +60) pendant que la jambe
    # droite tendue s'abat de l'arrière de la tête vers le bas devant : dans le monde elle balaie ~185° (le grand arc
    # de feu), élévation monde = élévation dans la racine - tangage de la racine (124° -> -60°)
    f0, f1 = ms(1200), ms(1450)
    for k in range(1, 7):
        u = k / 6.0
        w = u ** 1.5                                  # accélération jusqu'à l'impact
        a = -24 + 84 * w
        p = pose(coil, pelvis=(-20 + 26 * w, -6, 0), spine=(-9 + 15 * w, 0, 0), chest=(-7 + 11 * w, 0, 0),
                 head=(14 - 2 * w, 0, 0),
                 arm_R=arm(dir=(0.95, 0.45 - 0.8 * w, -0.2 - 0.5 * w), elbow=20 + 10 * w, twist=14),
                 arm_L=arm(dir=(0.95, 0.4 - 0.8 * w, 0.15 + 0.5 * w), elbow=20 + 10 * w, twist=14))
        reach(p, "R", 92 - 92 * w, -6 + 4 * w, ext=0.99, toe=55 + 15 * w)
        chamber(p, "L", up=6.0 + 2 * w, fwd=1.5 + 1.5 * w, toe=30)
        f = f0 + (f1 - f0) * u
        keys.append((f, with_root(p, 0, H - 1 - 3 * w, Z + 2 + 6 * w, pitch=a, yaw=yaw),
                     "snap" if k == 6 else "auto"))
    hitp = keys[-1][1]
    hold = 6 if enhanced else 2
    keys.append((ms(1450) + hold, pose(hitp), "smooth"))                    # arrêt sur image
    # impact : la cible est écrasée au sol ; le corps, emporté, finit son salto en se regroupant et descend
    after = pose(hitp, pelvis=(8, -6, 0), spine=(8, 0, 0), chest=(6, 0, 0), head=(10, 0, 0),
                 arm_R=arm(dir=(0.9, 0.1, -0.4), elbow=40, twist=14),
                 arm_L=arm(dir=(0.9, 0.1, 0.4), elbow=40, twist=14))
    chamber(after, "R", up=8.5, fwd=3.0, toe=30)
    chamber(after, "L", up=9.0, fwd=2.5, toe=30)
    keys.append((ms(1750), with_root(after, 0, H - 10, Z + 12, pitch=230, yaw=yaw), "smooth"))
    tuck = pose(after)
    keys.append((ms(2000), with_root(tuck, 0, H - 22, Z + 15, pitch=340, yaw=yaw), "smooth"))
    # descente et réception
    fall = pose(S, hips=(0, 0.4, 0), pelvis=(4, -10, 0), chest=(0, 4, 0), head=(-8, 4, 0),
                arm_R=arm(dir=(0.9, 0.2, 0.0), elbow=24, twist=12),
                arm_L=arm(dir=(0.9, 0.15, 0.2), elbow=24, twist=12),
                leg_L=leg(pos=(2.1, 3.4, 2.4), lock=0.0, toe=15),
                leg_R=leg(pos=(2.2, 3.0, -1.6), lock=0.0, toe=20))
    keys.append((ms(2180), with_root(fall, 0, 8, Z + 17, pitch=360, yaw=yaw), "smooth"))
    land = pose(S, hips=(0.2, -4.0, -0.5), pelvis=(16, -30, 0), spine=(8, 8, 0), chest=(4, 10, 0), head=(-14, 10, 0),
                arm_R=arm(dir=(0.6, -0.6, -0.3), elbow=28, twist=12),
                arm_L=arm(dir=(0.55, -0.6, 0.5), elbow=34, twist=10),
                leg_L=leg(pos=(2.5, 2.0, 3.2), rot=(0, -10, 0)),
                leg_R=leg(pos=(2.7, 2.0, -2.4), rot=(0, 45, 0)))
    keys.append((ms(2280), with_root(land, 0, 0, Z + 18, pitch=360, yaw=yaw), "hit"))
    keys.append((n, with_root(S, 0, 0, Z + 18, pitch=360, yaw=yaw), "smooth"))
    events = [(ms(300), "crouch"), (ms(370), "jump"), (ms(1200), "flip"), (ms(1450), "impact"),
              (ms(1450) + 2, "target_slam"), (ms(2280), "land")]
    out = {"name": "flambage_shot" + ("_enhanced" if enhanced else ""), "frames": n, "loop": False, "keys": keys,
           "events": events}
    if enhanced:
        # caméra rattachée au joueur (qui monte et avance) : œil et cible relatifs à sa position
        out["camera"] = [
            (0, (34, 20, 54), (0, 16, 0), 40),
            (16, (40, 8, 40), (0, 12, 2), 36),
            (28, (38, -14, 58), (0, 16, 6), 42),
            (52, (56, 2, 44), (0, 14, 4), 40),
            (72, (46, -10, 38), (0, 18, 4), 38),
            (84, (52, 12, 60), (0, 6, 10), 34),
            (96, (46, 18, 54), (0, 0, 12), 36),
            (124, (52, 24, 56), (0, 8, 6), 40),
            (150, (42, 22, 62), (0, 14, 2), 40),
        ]
    return out


# --------------------------------------------------------------------------------------------------- coup de pied simple

def anim_kick_basic(right=True):
    """Coup de pied simple du clic gauche (style affiché, mains vides), en alternance : jambe arrière droite (coup
    avant fouetté, le bassin pivote face à la cible) ou jambe avant gauche (coup sec et rapide). Sur place, pas de
    déplacement : les dégâts restent ceux d'un coup normal."""
    S = STANCE
    guard_R = arm(dir=(0.45, -0.7, -0.45), elbow=34, twist=12)
    guard_L = arm(dir=(0.35, -0.45, 0.8), elbow=62, twist=8)
    if right:
        n = 27
        load = pose(S, hips=(0.3, -1.4, 0.2), pelvis=(-4, -18, 0), spine=(0, 6, 0), chest=(-4, 8, 0), head=(-6, 14, 0),
                    arm_R=guard_R, arm_L=guard_L)
        chamber(load, "R", up=9.0, fwd=3.0, toe=30)
        hit = pose(load, hips=(0.3, -1.0, 0.6), pelvis=(-16, 2, 0), spine=(-4, 2, 0), chest=(-4, 2, 0), head=(6, 2, 0),
                   arm_R=arm(dir=(0.5, -0.55, -0.7), elbow=26, twist=12))
        reach(hit, "R", 16, -4, ext=0.99, toe=55)
        hold = pose(hit, pelvis=(-17, 3, 0))
        reach(hold, "R", 19, -4, ext=0.99, toe=58)
        back = pose(load)
        chamber(back, "R", up=8.0, fwd=2.5, toe=25)
        keys = [(0, S, "smooth"), (6, load, "smooth"), (10, hit, "snap"), (14, hold, "smooth"), (20, back, "smooth"),
                (n, S, "smooth")]
        events = [(4, "whoosh"), (10, "impact")]
        name = "kick_basic_r"
    else:
        n = 24
        load = pose(S, hips=(0.2, -1.7, -1.4), pelvis=(-2, -30, 0), spine=(2, 8, 0), chest=(-6, 12, 0), head=(-6, 12, 0),
                    arm_R=guard_R, arm_L=guard_L)
        chamber(load, "L", up=8.5, fwd=4.0, toe=30)
        hit = pose(load, pelvis=(-12, -26, 0), spine=(-2, 6, 0), chest=(-4, 10, 0), head=(4, 10, 0))
        reach(hit, "L", 22, 6, ext=0.99, toe=55)
        hold = pose(hit)
        reach(hold, "L", 24, 6, ext=0.99, toe=58)
        back = pose(load)
        chamber(back, "L", up=7.5, fwd=3.5, toe=25)
        keys = [(0, S, "smooth"), (4, load, "smooth"), (8, hit, "snap"), (12, hold, "smooth"), (17, back, "smooth"),
                (n, S, "smooth")]
        events = [(3, "whoosh"), (8, "impact")]
        name = "kick_basic_l"
    return {"name": name, "frames": n, "loop": False, "keys": keys, "events": events}


ATTACKS = [anim_activation, anim_deactivation,
           lambda: anim_premier_hachis(False), lambda: anim_premier_hachis(True),
           lambda: anim_extra_hachis(False), lambda: anim_extra_hachis(True),
           lambda: anim_flambage_shot(False), lambda: anim_flambage_shot(True),
           lambda: anim_kick_basic(True), lambda: anim_kick_basic(False)]
