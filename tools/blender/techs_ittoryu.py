"""Ittoryu (un sabre) : clés des 10 techniques. Repères : voir sword_tech_rig.py (P point du bassin, D direction,
F point du sol ; avant, droite, haut, en px). Le sabre 0 est le premier sabre équipé (main droite).

Mouvements de référence (pages du wiki One Piece, résumés dans les notes de conception) :
  shishi_sonson      Iai : accroupi main sur la poignée, dégaine en passant devant l'ennemi, rengaine ; la coupe
                     apparaît au claquement.
  pound_36           sabre à l'horizontale au-dessus de l'épaule, swing circulaire qui lance l'air comprimé.
  yakkodori          coupe montante très rapide qui lance un croissant d'air fin.
  baki               sabre levé à deux mains, coupe verticale en biais qui fend la pierre.
  contre_samourai    garde Iai les yeux baissés ; coup reçu : riposte Iai derrière l'agresseur (création).
  daishinkan         course sabre tendu derrière, saut, coupe à deux mains par-dessus la tête dans le sol.
  hiryu_kaen         main gauche serrée sur le poignet droit, grand saut, coupe descendante qui enflamme.
  pound_360          36 Pound Ho décuplé : tour complet sur soi, tunnel d'air en spirale.
  homurasaki         coupes qui tranchent les flammes : diagonale descendante puis retour horizontal.
  shi_shishi_sonson  ULTIME : corps de profil très bas, longue concentration, dégainage éclair sur une longue
                     distance, pause, rengainage lent.
"""
import math

from sword_tech_rig import Anim, key, P, D, F, SLIDE, RHAND

G0, K0, H0 = ("grip", 0), ("koiguchi", 0), ("hilt", 0, 2.6)
STANCE = dict(ang=(-0.3142, 0.0, 0.0), bend=0.1, wrist=(0.0, 0.0, 0.0))
REST_L = dict(ang=(0.0, 0.0, 0.0), bend=0.1, wrist=(0.0, 0.0, 0.0))
REST = dict(ang=(0.0, 0.0, 0.0), bend=0.1)
HELD = (SLIDE, RHAND, 1.0, 1.0, 0.0)
STAND = ((0, 1.9), (0, -1.9))


def legs(*stances):
    """Appuis : (t, (avant, droite) pied D, (avant, droite) pied G[, levée du pas]) ou ("fk", t, hanche D, genou D,
    hanche G, genou G)."""
    r, l = [], []
    for s in stances:
        if s[0] == "fk":
            _, t, hr, kr, hl, kl = s
            r.append(key(t, ang=hr, bend=kr))
            l.append(key(t, ang=hl, bend=kl))
        else:
            t, fr, fl = s[0], s[1], s[2]
            extra = {"step": s[3]} if len(s) > 3 else {}
            r.append(key(t, foot=F(*fr), **extra))
            l.append(key(t, foot=F(*fl), **extra))
    return r, l


def iai_sheathe(t0=0):
    """Sabre en main -> au fourreau en 6 ticks (technique Iai lancée sabre sorti), main droite sur la poignée."""
    return [(t0, SLIDE, RHAND, 1.0, 1.0, 0.0), (t0 + 3, SLIDE, RHAND, 0.0, 0.6, -1.5), (t0 + 6, SLIDE, RHAND, 0.0, 0.0, -3.0)]


# --------------------------------------------------------------------------- 1. Shishi Sonson

def shishi_sonson():
    rl, ll = legs((0,) + STAND, (5, (3, 2.6), (-3, -2.8), 1.5), (11, (3.5, 2.8), (-3.5, -3.0)),
                  ("fk", 13, (-1.0, 0.0, 0.12), 0.45, (0.7, 0.0, -0.1), 1.3),
                  ("fk", 15, (-1.15, 0.1, 0.15), 0.3, (0.85, 0.0, -0.1), 0.9),
                  (17, (6.0, 3.2), (-5.0, -3.4)), (23, (6.0, 3.2), (-5.0, -3.4)),
                  (30, (3.0, 2.6), (-2.5, -2.4), 1.5), (34, (1.0, 2.0), (-1.0, -2.0), 1.0))
    return Anim("shishi_sonson", 34, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -1.6, 0.05, -0.2, 0)), (11, (0, 0, -3.4, 0.14, -0.32, 0)),
                 (13, (1.5, 0, -3.8, 0.3, 0.0, 0), "fast"), (15, (1.0, 0, -4.4, 0.26, 0.35, 0.05), "out"),
                 (23, (0, 0, -4.2, 0.22, 0.32, 0.04)), (29, (0, 0, -2.6, 0.1, 0.12, 0)), (34, (0, 0, -0.4, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (3, (0.3, -0.35, 0.02)), (11, (0.44, -0.5, 0.03)), (13, (0.42, 0.0, 0), "fast"),
                  (15, (0.3, 0.55, -0.05), "out"), (23, (0.28, 0.5, -0.05)), (27, (0.34, -0.2, 0)), (32, (0.22, -0.32, 0)),
                  (34, (0.05, -0.1, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.05, 0.1, 0)), (11, (0.0, 0.1, 0)), (14, (-0.05, 0, 0)), (17, (0.3, -0.1, 0)),
                 (23, (0.32, -0.12, 0)), (30, (0.35, 0.15, 0)), (34, (0.1, 0, 0))],
        "rarm": [key(0, **STANCE), key(3, hand=G0, ang=(-0.9, 0.3, 0.3), bend=0.8), key(6, hand=G0), key(10, hand=G0),
                 key(12, hand=G0),
                 key(14, "fast", hand=P(8, 8, -7), blade=D(0.25, 1, 0.05)),
                 key(16, "out", hand=P(5, 11, -7), blade=D(-0.35, 1, 0.1)),
                 key(23, hand=P(5, 11, -7.5), blade=D(-0.4, 1, 0.08)),
                 key(25, hand=P(7, 3, -7), blade=D(0.5, -0.7, 0.3)),
                 key(27, hand=G0), key(32, "out", hand=G0), key(34, **REST)],
        "larm": [key(0, **REST_L), key(3, hand=K0, ang=(-0.3, 0, -0.3), bend=1.2), key(12, hand=K0),
                 key(15, "out", ang=(0.45, 0.0, -0.35), bend=0.35), key(23, ang=(0.4, 0.0, -0.3), bend=0.4),
                 key(26, hand=K0), key(32, hand=K0), key(34, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: iai_sheathe() + [(10, SLIDE, RHAND, 0.0, 0.0, -3.0), (12, SLIDE, RHAND, 0.0, 0.6, 3.0),
                                       (14, SLIDE, RHAND, 1.0, 1.0, 2.0), (24, SLIDE, RHAND, 1.0, 1.0, 0.0),
                                       (27, SLIDE, RHAND, 0.0, 0.55, 0.0), (32, SLIDE, RHAND, 0.0, 0.0, -3.0),
                                       (34, SLIDE, RHAND, 0.0, 0.0, 0.0)]},
    }, iai_from=6, notes="Shishi Sonson : Iai, dash 12-15, coupe 13-14, rengaine (claquement) au tick 32")


# --------------------------------------------------------------------------- 2. 36 Pound Ho

def pound_36():
    rl, ll = legs((0,) + STAND, (6, (-3.0, 2.8), (3.0, -2.6), 1.5), (11, (-3.0, 2.8), (3.0, -2.6)),
                  (13, (-2.6, 2.6), (3.4, -2.8)), (20, (-2.6, 2.6), (3.4, -2.8)), (24, (0, 1.9), (0, -1.9), 1.0))
    return Anim("pound_36", 24, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -2.0, 0.08, 0.45, 0)), (10, (0, 0, -2.4, 0.1, 0.55, 0)),
                 (12, (0.6, 0, -2.6, 0.12, -0.1, 0), "fast"), (14, (0.6, 0, -2.6, 0.1, -0.45, 0), "out"),
                 (20, (0.4, 0, -2.4, 0.08, -0.4, 0)), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.12, 0.45, -0.08)), (10, (0.15, 0.55, -0.1)), (12, (0.25, -0.15, 0.05), "fast"),
                  (14, (0.3, -0.6, 0.1), "out"), (20, (0.25, -0.55, 0.08)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.05, -0.2, 0)), (12, (0, 0, 0)), (20, (0.05, 0.1, 0)), (24, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(-1, 5, 2), blade=D(-1, -0.35, 0.05), ang=(-2.6, 0.2, 0.6), bend=1.4),
                 key(10, hand=P(-2, 5.5, 2.5), blade=D(-1, -0.4, 0.0)),
                 key(11, "lin", hand=P(5, 7, 0), blade=D(-0.2, 1, 0.0)),
                 key(12, "lin", hand=P(10, 2, -3), blade=D(1, 0.1, 0.05)),
                 key(14, "out", hand=P(6, -6, -3), blade=D(0.1, -1, 0.0)),
                 key(20, hand=P(6, -6, -3.5), blade=D(0.05, -1, -0.05)), key(24, **STANCE)],
        "larm": [key(0, **REST_L), key(6, hand=H0, ang=(-2.4, -0.3, -0.4), bend=1.4),
                 key(14, hand=H0), key(20, hand=H0), key(24, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="36 Pound Ho : sabre au-dessus de l'épaule droite, swing circulaire, tir au tick 12")


# --------------------------------------------------------------------------- 3. Yakkodori

def yakkodori():
    rl, ll = legs((0,) + STAND, (5, (-3.0, 3.0), (2.5, -2.6), 1.2), (8, (-3.0, 3.0), (2.5, -2.6)),
                  (10, (-2.0, 2.8), (5.5, -2.8), 2.0), (14, (-2.0, 2.8), (5.5, -2.8)), (18, (0, 1.9), (0, -1.9), 1.0))
    return Anim("yakkodori", 18, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -2.2, 0.1, 0.45, -0.05)), (8, (0, 0, -2.4, 0.12, 0.5, -0.05)),
                 (10, (1.5, 0, -1.5, 0.0, -0.3, 0.06), "fast"), (12, (1.5, 0, -1.2, -0.05, -0.45, 0.08), "out"),
                 (14, (1.2, 0, -1.4, 0, -0.4, 0.05)), (18, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (5, (0.3, 0.45, -0.1)), (8, (0.32, 0.5, -0.1)), (10, (0.0, -0.35, 0.1), "fast"),
                  (12, (-0.12, -0.55, 0.15), "out"), (14, (-0.08, -0.5, 0.12)), (18, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (5, (0.1, -0.1, 0)), (9, (0, 0, 0)), (12, (-0.2, 0.05, 0)), (18, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(5, hand=P(-3, 7, -12), blade=D(-0.7, 0.35, -0.6), ang=(0.6, 0.3, 0.4), bend=0.4),
                 key(8, hand=P(-3.5, 7.5, -12.5), blade=D(-0.75, 0.3, -0.6)),
                 key(9, "lin", hand=P(6, 5, -7), blade=D(0.9, 0.2, -0.3)),
                 key(10, "lin", hand=P(9, 0, -1), blade=D(0.55, -0.45, 0.7)),
                 key(12, "out", hand=P(4, -6, 4), blade=D(-0.2, -0.7, 0.7)),
                 key(14, hand=P(4, -6, 4.5), blade=D(-0.25, -0.65, 0.72)), key(18, **STANCE)],
        "larm": [key(0, **REST_L), key(5, ang=(-1.3, 0.0, -0.25), bend=0.3), key(8, ang=(-1.35, 0, -0.3), bend=0.3),
                 key(10, "fast", ang=(0.5, 0.0, -0.5), bend=0.5), key(14, ang=(0.45, 0, -0.45), bend=0.5), key(18, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="Yakkodori : armé bas derrière la hanche droite, coupe montante en diagonale, tir au tick 10")


# --------------------------------------------------------------------------- 4. Baki

def baki():
    rl, ll = legs((0,) + STAND, (6, (-1.5, 2.4), (2.0, -2.2), 1.2), (10, (-1.5, 2.4), (2.0, -2.2)),
                  (13, (6.0, 2.8), (-3.0, -2.6), 2.5), (19, (6.0, 2.8), (-3.0, -2.6)), (22, (0, 1.9), (0, -1.9), 1.0))
    return Anim("baki", 22, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, 0.5, -0.08, 0.2, 0)), (10, (0, 0, 0.6, -0.1, 0.25, 0)),
                 (12, (2.0, 0, -1.5, 0.15, -0.05, 0), "fast"), (13, (3.0, 0, -3.8, 0.28, -0.2, 0.05), "out"),
                 (19, (2.6, 0, -3.6, 0.25, -0.2, 0.05)), (22, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (-0.18, 0.25, 0.05)), (10, (-0.22, 0.3, 0.06)), (12, (0.35, -0.15, -0.05), "fast"),
                  (13, (0.55, -0.35, -0.08), "out"), (19, (0.5, -0.3, -0.06)), (22, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (-0.25, 0, 0)), (10, (-0.25, 0, 0)), (13, (0.2, 0, 0)), (19, (0.25, 0, 0)), (22, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(1, 2, 7), blade=D(-0.6, 0.35, 0.72), ang=(-2.9, 0.2, 0.2), bend=0.6),
                 key(10, hand=P(0.5, 2.2, 7.5), blade=D(-0.7, 0.35, 0.62)),
                 key(12, "lin", hand=P(10, 1, -1), blade=D(0.85, -0.35, -0.2)),
                 key(13, "out", hand=P(7, -4, -10), blade=D(0.45, -0.55, -0.7)),
                 key(19, hand=P(7, -4, -10.5), blade=D(0.42, -0.55, -0.72)), key(22, **STANCE)],
        "larm": [key(0, **REST_L), key(6, hand=H0, ang=(-2.9, -0.2, -0.2), bend=0.6), key(19, hand=H0), key(22, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="Baki : sabre levé à deux mains, coupe en biais jusqu'au sol, impact au tick 13")


# --------------------------------------------------------------------------- 5. Contre du samouraï

def contre_samourai():
    rl, ll = legs((0,) + STAND, (6, (2.0, 2.6), (-2.5, -2.6), 1.2), (26, (2.0, 2.6), (-2.5, -2.6)),
                  (28, (2.0, 2.6), (-2.5, -2.6)), (31, (4.5, 3.0), (-3.5, -2.8), 1.5), (36, (4.5, 3.0), (-3.5, -2.8)),
                  (44, (1.0, 2.0), (-1.0, -2.0), 1.0), (46,) + STAND)
    return Anim("contre_samourai", 46, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -2.2, 0.1, -0.35, 0)), (26, (0, 0, -2.5, 0.12, -0.35, 0)),
                 (28, (0, 0, -2.5, 0.12, -0.35, 0)), (30, (1.0, 0, -2.8, 0.1, 0.2, 0), "fast"),
                 (32, (1.0, 0, -2.4, -0.05, 0.5, 0.05), "out"), (36, (0.8, 0, -2.4, -0.03, 0.45, 0.04)),
                 (44, (0, 0, -0.6, 0, 0, 0)), (46, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (3, (0.3, -0.4, 0)), (6, (0.35, -0.45, 0)), (26, (0.38, -0.45, 0)), (28, (0.38, -0.45, 0)),
                  (30, (0.15, 0.2, 0), "fast"), (32, (-0.12, 0.55, -0.08), "out"), (36, (-0.1, 0.5, -0.06)),
                  (40, (0.3, -0.25, 0)), (44, (0.15, -0.2, 0)), (46, (0, 0, 0))],
        # garde : tête baissée (yeux fermés) ; riposte : tête relevée
        "head": [(0, (0, 0, 0)), (6, (0.45, 0.25, 0)), (26, (0.5, 0.25, 0)), (28, (0.5, 0.25, 0)), (30, (0.0, 0, 0)),
                 (36, (-0.1, -0.1, 0)), (44, (0.15, 0, 0)), (46, (0, 0, 0))],
        "rarm": [key(0, **STANCE), key(3, hand=G0, ang=(-0.9, 0.3, 0.3), bend=0.8), key(6, hand=G0), key(28, hand=G0),
                 key(29, hand=G0),
                 key(31, "fast", hand=P(9, 4, -4), blade=D(0.6, 0.55, 0.55)),
                 key(33, "out", hand=P(4, 8, 4), blade=D(-0.3, 0.55, 0.8)),
                 key(36, hand=P(4, 8, 4.5), blade=D(-0.35, 0.55, 0.78)),
                 key(38, hand=P(7, 3, -6), blade=D(0.5, -0.7, 0.3)), key(40, hand=G0), key(44, "out", hand=G0),
                 key(46, **REST)],
        "larm": [key(0, **REST_L), key(3, hand=K0, ang=(-0.3, 0, -0.3), bend=1.2), key(29, hand=K0),
                 key(32, "out", ang=(0.3, 0.0, -0.4), bend=0.4), key(36, ang=(0.3, 0, -0.4), bend=0.4),
                 key(39, hand=K0), key(44, hand=K0), key(46, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: iai_sheathe() + [(28, SLIDE, RHAND, 0.0, 0.0, -3.0), (29, SLIDE, RHAND, 0.0, 0.6, 3.0),
                                       (31, SLIDE, RHAND, 1.0, 1.0, 2.0), (37, SLIDE, RHAND, 1.0, 1.0, 0.0),
                                       (40, SLIDE, RHAND, 0.0, 0.55, 0.0), (44, SLIDE, RHAND, 0.0, 0.0, -3.0),
                                       (46, SLIDE, RHAND, 0.0, 0.0, 0.0)]},
    }, iai_from=6, notes="Contre du samouraï : garde Iai 6-26 ; riposte (saut au tick 28) coupe montante 29-31, rengaine au tick 44")


# --------------------------------------------------------------------------- 6. Daishinkan

def daishinkan():
    run = [("fk", 2, (-0.9, 0, 0.05), 0.5, (0.6, 0, -0.05), 1.2), ("fk", 5, (0.6, 0, 0.05), 1.2, (-0.9, 0, -0.05), 0.5),
           ("fk", 8, (-0.9, 0, 0.05), 0.5, (0.6, 0, -0.05), 1.2)]
    rl, ll = legs((0,) + STAND, *run, ("fk", 11, (-0.6, 0, 0.1), 1.4, (-0.2, 0, -0.1), 1.6),
                  (14, (5.0, 2.8), (-4.0, -2.6)), (22, (5.0, 2.8), (-4.0, -2.6)), (30, (0, 1.9), (0, -1.9), 1.5))
    return Anim("daishinkan", 30, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (2, (0, 0, -1.0, 0.3, 0.1, 0)), (5, (0, 0, -0.5, 0.3, -0.1, 0)),
                 (8, (0, 0, -1.0, 0.3, 0.1, 0)), (11, (0, 0, 2.0, -0.05, 0.0, 0)), (13, (2.0, 0, -2.0, 0.2, 0, 0), "fast"),
                 (14, (3.0, 0, -4.5, 0.35, 0, 0), "out"), (22, (2.6, 0, -4.2, 0.32, 0, 0)), (30, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (2, (0.3, 0.15, 0)), (8, (0.3, 0.15, 0)), (11, (-0.3, 0, 0)), (13, (0.3, 0, 0), "fast"),
                  (14, (0.55, 0, 0), "out"), (22, (0.5, 0, 0)), (30, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (2, (-0.2, 0, 0)), (11, (-0.3, 0, 0)), (14, (0.15, 0, 0)), (22, (0.2, 0, 0)), (30, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(2, hand=P(-4, 7, -9), blade=D(-0.8, 0.45, -0.35), ang=(0.7, 0.2, 0.35), bend=0.2),
                 key(8, hand=P(-4.5, 7, -9), blade=D(-0.8, 0.45, -0.3)),
                 key(11, hand=P(1, 2, 6), blade=D(-0.7, 0, 0.7), ang=(-2.8, 0, 0.1), bend=0.6),
                 key(13, "lin", hand=P(10, 0.5, -2), blade=D(1, 0, 0.0)),
                 key(14, "out", hand=P(9, 0.5, -9), blade=D(0.78, 0, -0.62)),
                 key(22, hand=P(9, 0.5, -9.5), blade=D(0.75, 0, -0.66)), key(30, **STANCE)],
        "larm": [key(0, **REST_L), key(2, ang=(-0.7, 0, -0.1), bend=0.6), key(5, ang=(0.6, 0, -0.1), bend=0.3),
                 key(8, ang=(-0.7, 0, -0.1), bend=0.6), key(11, hand=H0, ang=(-2.9, 0, -0.1), bend=0.5),
                 key(22, hand=H0), key(30, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="Daishinkan : course 2-9 (sabre tendu derrière), saut 11, coupe à deux mains dans le sol au tick 14")


# --------------------------------------------------------------------------- 7. Hiryu Kaen

def hiryu_kaen():
    rl, ll = legs((0,) + STAND, (6, (1.0, 2.8), (-2.0, -2.8), 1.0), (8, (1.0, 2.8), (-2.0, -2.8)),
                  ("fk", 10, (-1.4, 0, 0.15), 2.2, (-0.6, 0, -0.15), 2.3), ("fk", 13, (-1.6, 0, 0.2), 2.3, (-0.9, 0, -0.2), 2.4),
                  ("fk", 15, (-0.7, 0, 0.1), 0.9, (0.2, 0, -0.1), 1.2), (18, (3.0, 2.8), (-3.0, -2.8)),
                  (24, (3.0, 2.8), (-3.0, -2.8)), (28, (0, 1.9), (0, -1.9), 1.0))
    return Anim("hiryu_kaen", 28, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -3.5, 0.2, 0.2, 0)), (8, (0, 0, -3.8, 0.22, 0.2, 0)),
                 (10, (0, 0, 1.0, -0.2, 0, 0), "fast"), (13, (0, 0, 2.0, -0.3, 0, 0)), (15, (1.0, 0, 0.5, 0.35, 0, 0), "fast"),
                 (18, (1.5, 0, -4.0, 0.3, 0, 0), "out"), (24, (1.2, 0, -3.8, 0.28, 0, 0)), (28, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.45, 0.35, 0)), (8, (0.48, 0.38, 0)), (10, (0.0, 0.1, 0)), (13, (-0.1, 0, 0)),
                  (15, (0.4, 0, 0), "fast"), (18, (0.5, -0.1, 0), "out"), (24, (0.45, -0.1, 0)), (28, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (-0.1, -0.2, 0)), (10, (-0.3, 0, 0)), (13, (-0.2, 0, 0)), (15, (0.3, 0, 0)),
                 (24, (0.25, 0, 0)), (28, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(2, 6, -11), blade=D(-0.6, 0.45, -0.66), ang=(0.2, 0.3, 0.3), bend=0.8),
                 key(8, hand=P(2, 6, -11.5), blade=D(-0.6, 0.45, -0.66)),
                 key(10, "fast", hand=P(5, 2, 1), blade=D(0.2, 0.2, 1.0)),
                 key(13, hand=P(3, 1, 4), blade=D(-0.8, 0.1, 0.6)),
                 key(14, "lin", hand=P(10, 1, 0), blade=D(1, 0, 0.1)),
                 key(15, "out", hand=P(9, 0, -8), blade=D(0.6, -0.1, -0.8)),
                 key(18, hand=P(8, 0, -10), blade=D(0.4, -0.15, -0.9)),
                 key(24, hand=P(8, 0, -10.5), blade=D(0.38, -0.15, -0.9)), key(28, **STANCE)],
        # main gauche serrée sur le poignet droit pendant toute la technique
        "larm": [key(0, **REST_L), key(5, hand=("rwrist", 0), ang=(-0.8, -0.3, -0.2), bend=1.2), key(24, hand=("rwrist", 0)),
                 key(28, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="Hiryu Kaen : main gauche sur le poignet droit, saut au tick 10, coupe descendante 14-15, réception 18")


# --------------------------------------------------------------------------- 8. 360 Pound Ho

def pound_360():
    T2 = 2 * math.pi
    rl, ll = legs((0,) + STAND, (6, (-3.5, 3.2), (3.5, -3.2), 1.5), (14, (-3.5, 3.2), (3.5, -3.2)),
                  ("fk", 15, (-0.4, 0, 0.4), 0.8, (0.3, 0, -0.5), 0.6), ("fk", 17, (0.3, 0, 0.5), 0.6, (-0.4, 0, -0.4), 0.8),
                  (20, (-3.0, 3.4), (3.8, -3.2)), (26, (-3.0, 3.4), (3.8, -3.2)), (30, (0, 1.9), (0, -1.9), 1.5))
    return Anim("pound_360", 30, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -3.0, 0.1, 0.9, 0)), (14, (0, 0, -3.4, 0.12, 1.0, 0)),
                 (16, (0, 0, -2.0, 0.05, 1.0 - 0.5 * T2 - 0.3, 0), "in"), (18, (0.5, 0, -2.4, 0.08, -T2 - 0.1, 0), "lin"),
                 (20, (0.8, 0, -3.0, 0.1, -T2 - 0.5, 0), "out"), (26, (0.6, 0, -2.8, 0.1, -T2 - 0.45, 0)),
                 (30, (0, 0, 0, 0, -T2, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.2, 0.55, -0.1)), (14, (0.22, 0.6, -0.12)), (16, (0.1, 0.0, 0)),
                  (18, (0.25, -0.3, 0.05)), (20, (0.3, -0.6, 0.1), "out"), (26, (0.28, -0.55, 0.08)), (30, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.1, -0.3, 0)), (14, (0.15, -0.3, 0)), (18, (0, 0, 0)), (26, (0.05, 0.1, 0)), (30, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(-2, 5.5, 2.5), blade=D(-1, -0.4, 0.05), ang=(-2.6, 0.2, 0.6), bend=1.4),
                 key(14, hand=P(-2.5, 6, 2.8), blade=D(-1, -0.45, 0.05)),
                 key(16, hand=P(6, 9, -3), blade=D(0.1, 1, 0.0)),
                 key(18, "lin", hand=P(10, 1, -3), blade=D(1, 0.1, 0.0)),
                 key(20, "out", hand=P(6, -7, -3), blade=D(0.1, -1, 0.0)),
                 key(26, hand=P(6, -7, -3.5), blade=D(0.05, -1, -0.05)), key(30, **STANCE)],
        "larm": [key(0, **REST_L), key(6, hand=H0, ang=(-2.4, -0.3, -0.4), bend=1.4), key(26, hand=H0), key(30, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="360 Pound Ho : charge 6-14 (sabre au-dessus de l'épaule), tour complet 14-18, tir au tick 18")


# --------------------------------------------------------------------------- 9. Homurasaki

def homurasaki():
    rl, ll = legs((0,) + STAND, (4, (1.5, 2.4), (-1.5, -2.4), 1.0), (8, (4.5, 2.8), (-2.0, -2.6), 2.0),
                  (12, (4.5, 2.8), (-2.0, -2.6)), (13, (4.0, 3.2), (-2.6, -2.4)), (18, (4.0, 3.2), (-2.6, -2.4)),
                  (22, (0, 1.9), (0, -1.9), 1.0))
    return Anim("homurasaki", 22, 1, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (4, (0, 0, -0.8, 0.0, -0.35, 0.05)), (8, (1.5, 0, -2.6, 0.18, 0.3, -0.05), "fast"),
                 (10, (1.5, 0, -2.4, 0.15, 0.35, -0.04)), (12, (1.8, 0, -2.6, 0.15, -0.35, 0.05), "fast"),
                 (18, (1.5, 0, -2.4, 0.12, -0.3, 0.04)), (22, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (4, (-0.05, -0.45, 0.1)), (8, (0.35, 0.4, -0.1), "fast"), (10, (0.3, 0.45, -0.08)),
                  (12, (0.25, -0.5, 0.1), "fast"), (18, (0.22, -0.45, 0.08)), (22, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (4, (-0.15, 0.2, 0)), (8, (0.15, -0.1, 0)), (12, (0.05, 0.15, 0)), (18, (0.05, 0.1, 0)),
                 (22, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(4, hand=P(3, -3, 3), blade=D(-0.3, -0.65, 0.7), ang=(-2.4, -0.2, -0.3), bend=1.2),
                 key(6, "lin", hand=P(9, 1, -1), blade=D(0.8, 0.3, 0.1)),
                 key(8, "out", hand=P(7, 8, -9), blade=D(0.45, 0.6, -0.65)),
                 key(10, hand=P(7, 8, -6), blade=D(0.1, 1, 0.05)),
                 key(12, "fast", hand=P(8, -5, -4), blade=D(0.35, -1, 0.0)),
                 key(18, hand=P(8, -5, -4.5), blade=D(0.3, -1, -0.03)), key(22, **STANCE)],
        "larm": [key(0, **REST_L), key(4, ang=(-0.6, 0, -0.3), bend=0.8), key(8, "fast", ang=(0.4, 0, -0.5), bend=0.4),
                 key(12, ang=(-0.9, 0, -0.2), bend=0.9), key(18, ang=(-0.85, 0, -0.2), bend=0.9), key(22, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: [(0,) + HELD]},
    }, notes="Homurasaki : armé au-dessus de l'épaule gauche, diagonale descendante au tick 8, retour horizontal au tick 12")


# --------------------------------------------------------------------------- 10. Shi Shishi Sonson (ultime)

def shi_shishi_sonson():
    rl, ll = legs((0,) + STAND, (6, (1.0, 3.6), (-1.0, -3.6), 1.5), (12, (1.5, 4.2), (-1.5, -4.2), 1.0),
                  (26, (1.5, 4.4), (-1.5, -4.4)), ("fk", 28, (-1.2, 0, 0.2), 0.5, (0.9, 0, -0.1), 1.4),
                  ("fk", 30, (-1.25, 0.1, 0.2), 0.35, (1.0, 0, -0.1), 1.0), (33, (7.0, 3.6), (-6.0, -3.6)),
                  (46, (7.0, 3.6), (-6.0, -3.6)), (56, (3.0, 2.6), (-2.5, -2.4), 1.5), (60, (1.0, 2.0), (-1.0, -2.0), 1.0))
    return Anim("shi_shishi_sonson", 60, 1, {
        # corps de profil (épaule gauche vers l'ennemi), très bas ; concentration ; dégainage éclair ; longue pause
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -2.5, 0.08, -0.7, 0)), (12, (0, 0, -5.0, 0.15, -0.95, 0)),
                 (26, (0, 0, -5.4, 0.16, -0.98, 0)), (28, (1.5, 0, -4.8, 0.35, -0.4, 0), "fast"),
                 (30, (1.5, 0, -5.0, 0.3, 0.4, 0.05), "fast"), (33, (1.0, 0, -5.4, 0.28, 0.55, 0.06), "out"),
                 (46, (0.8, 0, -5.2, 0.26, 0.5, 0.05)), (54, (0, 0, -2.8, 0.1, 0.1, 0)), (60, (0, 0, -0.4, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (3, (0.3, -0.35, 0.03)), (6, (0.34, -0.38, 0.05)), (12, (0.42, -0.4, 0.06)), (26, (0.44, -0.42, 0.06)),
                  (28, (0.4, 0.1, 0), "fast"), (30, (0.3, 0.6, -0.05), "fast"), (33, (0.25, 0.65, -0.06), "out"),
                  (46, (0.22, 0.6, -0.05)), (50, (0.34, -0.2, 0)), (56, (0.22, -0.32, 0)), (60, (0.05, -0.1, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.1, 0.5, 0)), (12, (0.35, 0.8, 0)), (24, (0.4, 0.85, 0)), (26, (0.0, 0.8, 0)),
                 (29, (0.0, 0.2, 0)), (33, (0.35, -0.3, 0)), (46, (0.4, -0.35, 0)), (56, (0.3, 0.1, 0)), (60, (0.1, 0, 0))],
        "rarm": [key(0, **STANCE), key(3, hand=G0, ang=(-0.9, 0.3, 0.3), bend=0.8), key(6, hand=G0), key(26, hand=G0),
                 key(27, hand=G0),
                 key(29, "fast", hand=P(9, 5, -6), blade=D(0.7, 0.75, 0.05)),
                 key(31, "fast", hand=P(4, 11, -6), blade=D(-0.4, 1, 0.08)),
                 key(33, "out", hand=P(1, 11, -7), blade=D(-0.9, 0.5, 0.0)),
                 key(46, hand=P(1, 11, -7.5), blade=D(-0.92, 0.45, -0.02)),
                 key(49, hand=P(7, 3, -7), blade=D(0.5, -0.7, 0.3)),
                 key(51, hand=G0), key(58, "out", hand=G0), key(60, **REST)],
        "larm": [key(0, **REST_L), key(3, hand=K0, ang=(-0.3, 0, -0.3), bend=1.2), key(27, hand=K0),
                 key(30, "out", ang=(0.55, 0.0, -0.45), bend=0.3), key(46, ang=(0.5, 0.0, -0.4), bend=0.35),
                 key(50, hand=K0), key(58, hand=K0), key(60, **REST_L)],
        "rleg": rl, "lleg": ll,
        "swords": {0: iai_sheathe() + [(25, SLIDE, RHAND, 0.0, 0.0, -3.0), (27, SLIDE, RHAND, 0.0, 0.65, 4.0),
                                       (29, SLIDE, RHAND, 1.0, 1.0, 3.0), (47, SLIDE, RHAND, 1.0, 1.0, 0.0),
                                       (51, SLIDE, RHAND, 0.0, 0.55, 0.0), (58, SLIDE, RHAND, 0.0, 0.0, -3.0),
                                       (60, SLIDE, RHAND, 0.0, 0.0, 0.0)]},
    }, iai_from=6, notes="Shi Shishi Sonson : concentration 12-26, dash et coupe 27-31, pause, rengaine (claquement) au tick 58")


def ANIMS():
    return [shishi_sonson(), pound_36(), yakkodori(), baki(), contre_samourai(), daishinkan(), hiryu_kaen(), pound_360(),
            homurasaki(), shi_shishi_sonson()]
