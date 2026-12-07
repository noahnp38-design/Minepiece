"""Santoryu (trois sabres) : clés des 10 techniques. Repères : voir sword_tech_rig.py (P point du bassin, D direction,
F point du sol ; avant, droite, haut, en px). Sabre 0 : main droite ; sabre 1 : main gauche ; sabre 2 : serré dans la
bouche (il suit la tête : les mouvements de tête l'orientent). Les trois fourreaux sont à la hanche gauche.

Mouvements de référence (pages du wiki One Piece, résumés dans les notes de conception) :
  oni_giri             bras croisés devant la poitrine (lames vers l'arrière par-dessus les épaules), sabre de bouche à
                       l'horizontale ; charge et traverse en ouvrant les bras : X des deux mains + horizontale de la bouche.
  tora_gari            sabres des mains levés au-dessus de la tête (au-dessus du sabre de bouche), bond, coupe
                       descendante vers l'avant ; tigre.
  tatsu_maki           bras écartés, lames vers l'extérieur, rotation rapide sur soi : tornade tranchante (dragon).
  ushi_bari            course, deux sabres tendus devant comme des cornes de taureau, poussée finale.
  gazami_dori          sabres des mains à l'horizontale écartés devant, puis refermés comme une pince de crabe.
  pound_108            sabres des mains au-dessus de l'épaule droite (comme 72 Pound Ho), la tête tournée ; swing
                       circulaire des trois sabres : trois spirales qui fusionnent.
  yaki_oni_giri        Oni Giri aux sabres enflammés : préparation plus longue (les lames prennent feu), même traversée.
  rengoku_oni_giri     Oni Giri au Haki : posture plus basse, blitz, réception lourde qui brise le sol.
  kokujo_o_tatsu_maki  Tatsu Maki plus grand : bras levés en diagonale, trois tours, tornade qui avance.
  sanzen_sekai         ULTIME : sabres des mains tournés en hélice devant soi (moulinets) pendant la concentration, puis
                       traversée éclair et triple coupe énorme ; longue pause dos tourné.
"""
import math

from sword_tech_rig import Anim, key, P, D, SLIDE, RHAND, LHAND, MOUTH
from techs_ittoryu import legs, STAND, STANCE
from techs_nitoryu import STANCE_L

T2 = 2 * math.pi


def held3():
    return {0: [(0, SLIDE, RHAND, 1.0, 1.0, 0.0)], 1: [(0, SLIDE, LHAND, 1.0, 1.0, 0.0)], 2: [(0, SLIDE, MOUTH, 1.0, 1.0, 0.0)]}


# bras croisés d'Oni Giri : main droite devant la poitrine à gauche (lame par-dessus l'épaule gauche), main gauche à
# droite (lame par-dessus l'épaule droite)
CROSS_R = dict(hand=P(5, -2.5, -3.5), blade=D(-0.55, -0.55, 0.62))
CROSS_L = dict(hand=P(5.5, 2.5, -4.5), blade=D(-0.55, 0.55, 0.62))
SPREAD_R = dict(hand=P(3, 9, -3.5), blade=D(0.25, 0.9, 0.45))
SPREAD_L = dict(hand=P(3, -9, -3.5), blade=D(0.25, -0.9, 0.45))


def oni_like(tid, dur, t_cross, t_dash, t_cut, depth, slam, notes):
    """Famille Oni Giri : bras croisés (t_cross..t_dash), traversée et coupe en X en ouvrant les bras (t_dash..t_cut),
    réception en fente basse (slam : bassin plus bas, choc au sol), pause, retour."""
    land = t_cut + 3
    rl, ll = legs((0,) + STAND, (t_cross, (2.0, 3.0), (-2.0, -3.0), 1.2), (t_dash, (2.0, 3.3), (-2.0, -3.3)),
                  ("fk", t_dash + 1, (-1.1, 0, 0.15), 0.5, (0.8, 0, -0.1), 1.2),
                  ("fk", t_cut, (-1.2, 0.1, 0.15), 0.35, (0.9, 0, -0.1), 0.9),
                  (land, (6.0, 3.4), (-5.0, -3.4)), (dur - 5, (6.0, 3.4), (-5.0, -3.4)), (dur,) + STAND)
    low = depth + slam
    return Anim(tid, dur, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (t_cross, (0, 0, -depth, 0.15, 0, 0)), (t_dash, (0, 0, -depth - 0.6, 0.22, 0, 0)),
                 (t_dash + 1, (1.5, 0, -depth + 0.6, 0.35, 0, 0), "fast"), (t_cut, (1.5, 0, -depth, 0.25, 0, 0), "fast"),
                 (land, (1.0, 0, -low - 1.5, 0.3, 0, 0), "out"), (dur - 5, (0.9, 0, -low - 1.3, 0.28, 0, 0)), (dur, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (t_cross, (0.3, 0, 0)), (t_dash, (0.35, 0, 0)), (t_dash + 1, (0.2, 0, 0), "fast"),
                  (t_cut, (0.1, 0, 0), "fast"), (land, (0.4, 0, 0), "out"), (dur - 5, (0.38, 0, 0)), (dur, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (t_cross, (-0.3, 0, 0)), (t_dash, (-0.35, 0, 0)), (t_cut, (-0.2, 0, 0)), (land, (-0.3, 0, 0)),
                 (dur - 5, (-0.25, 0, 0)), (dur, (0, 0, 0))],
        "rarm": [key(0, **STANCE), key(t_cross, ang=(-1.5, -0.5, -0.6), bend=1.6, **CROSS_R), key(t_dash, **CROSS_R),
                 key(t_dash + 1, "lin", hand=P(9, 1, -2), blade=D(0.85, 0.3, 0.4)),
                 key(t_cut, "fast", **SPREAD_R), key(dur - 5, **SPREAD_R), key(dur, **STANCE)],
        "larm": [key(0, **STANCE_L), key(t_cross, ang=(-1.5, 0.5, 0.6), bend=1.6, **CROSS_L), key(t_dash, **CROSS_L),
                 key(t_dash + 1, "lin", hand=P(9, -1, -3), blade=D(0.85, -0.3, 0.4)),
                 key(t_cut, "fast", **SPREAD_L), key(dur - 5, **SPREAD_L), key(dur, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes=notes)


# --------------------------------------------------------------------------- 1. Oni Giri

def oni_giri():
    return oni_like("oni_giri", 24, 3, 9, 11, 2.4, 0.0,
                    "Oni Giri : bras croisés 3-9, traversée et coupe en X 9-11 (coupe au tick 11)")


# --------------------------------------------------------------------------- 2. Tora Gari

def tora_gari():
    rl, ll = legs((0,) + STAND, (4, (0.5, 3.0), (-1.5, -2.8), 1.0), (9, (0.5, 3.0), (-1.5, -2.8)),
                  ("fk", 10, (-0.6, 0, 0.1), 1.4, (-0.2, 0, -0.1), 1.6), ("fk", 12, (-0.4, 0, 0.1), 1.0, (0.1, 0, -0.1), 1.2),
                  (14, (5.0, 3.4), (-3.0, -3.2), 2.0), (20, (5.0, 3.4), (-3.0, -3.2)), (24,) + STAND)
    return Anim("tora_gari", 24, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (4, (0, 0, -1.0, -0.1, 0, 0)), (9, (0, 0, -2.2, -0.12, 0, 0)),
                 (10, (1.0, 0, 1.5, -0.15, 0, 0), "fast"), (12, (2.5, 0, 1.0, 0.2, 0, 0), "out"),
                 (14, (3.0, 0, -4.4, 0.36, 0, 0), "fast"), (20, (2.6, 0, -4.2, 0.34, 0, 0)), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (4, (-0.3, 0, 0)), (9, (-0.35, 0, 0)), (12, (0.1, 0, 0), "fast"), (14, (0.55, 0, 0), "out"),
                  (20, (0.5, 0, 0)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (4, (-0.25, 0, 0)), (9, (-0.3, 0, 0)), (12, (0.0, 0, 0)), (14, (0.15, 0, 0)), (20, (0.2, 0, 0)),
                 (24, (0, 0, 0))],
        # sabres des mains levés au-dessus de la tête, pointes vers l'arrière, puis abattus vers l'avant (griffe de tigre)
        "rarm": [key(0, **STANCE),
                 key(4, hand=P(0.5, 3.0, 7), blade=D(-0.6, 0.35, 0.7), ang=(-3.0, 0.1, 0.3), bend=0.6),
                 key(9, hand=P(0, 3.0, 7.5), blade=D(-0.7, 0.35, 0.6)),
                 key(12, "lin", hand=P(9, 3.0, 1), blade=D(1, 0.15, 0.2)),
                 key(14, "out", hand=P(9, 3.5, -4), blade=D(0.93, 0.15, 0.3)),
                 key(20, hand=P(9, 3.5, -4.5), blade=D(0.92, 0.15, 0.28)), key(24, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(4, hand=P(0.5, -3.0, 7), blade=D(-0.6, -0.35, 0.7), ang=(-3.0, -0.1, -0.3), bend=0.6),
                 key(9, hand=P(0, -3.0, 7.5), blade=D(-0.7, -0.35, 0.6)),
                 key(12, "lin", hand=P(9, -3.0, 1), blade=D(1, -0.15, 0.2)),
                 key(14, "out", hand=P(9, -3.5, -4), blade=D(0.93, -0.15, 0.3)),
                 key(20, hand=P(9, -3.5, -4.5), blade=D(0.92, -0.15, 0.28)), key(24, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes="Tora Gari : sabres levés 4-9, bond 10, coupe descendante 12-14 (impact au tick 13)")


# --------------------------------------------------------------------------- 3 / 9. Tatsu Maki

def tatsu_like(tid, dur, t_arms, t0, t1, turns, raise_, lift, notes):
    """Famille Tatsu Maki : bras écartés (lames vers l'extérieur, relevées de raise_), rotation de turns tours entre t0
    et t1 (bassin soulevé de lift), réception, retour."""
    end = t1 + 3
    fks = []
    n = max(2, int((t1 - t0) / 3))
    for i in range(1, n):
        t = t0 + (t1 - t0) * i / n
        a = 0.35 if i % 2 else -0.35
        fks.append(("fk", t, (a, 0, 0.35), 0.6 + lift * 0.1, (-a, 0, -0.35), 0.6 + lift * 0.1))
    rl, ll = legs((0,) + STAND, (t_arms, (0.5, 3.4), (-0.5, -3.4), 1.0), (t0, (0.5, 3.4), (-0.5, -3.4)), *fks,
                  (end, (0.8, 3.6), (-0.8, -3.6)), (dur - 4, (0.8, 3.6), (-0.8, -3.6)), (dur,) + STAND)
    yaw_end = -turns * T2
    root = [(0, (0, 0, 0, 0, 0, 0)), (t_arms, (0, 0, -2.4, 0.1, 0.25, 0)), (t0, (0, 0, -2.8, 0.12, 0.35, 0))]
    steps = 6
    for i in range(1, steps + 1):
        x = i / steps
        t = t0 + (t1 - t0) * x
        up = lift * math.sin(math.pi * x)
        root.append((t, (0, 0, -1.0 + up, 0.02, 0.35 + (yaw_end - 0.35) * x, 0), "lin"))
    root += [(end, (0, 0, -2.6, 0.1, yaw_end, 0), "out"), (dur - 4, (0, 0, -2.4, 0.08, yaw_end, 0)), (dur, (0, 0, 0, 0, yaw_end, 0))]
    ra = dict(hand=P(1.5, 9.5, -1 + raise_ * 4), blade=D(0.15, 1, 0.1 + raise_))
    la = dict(hand=P(1.5, -9.5, -1 + raise_ * 4), blade=D(0.15, -1, 0.1 + raise_))
    return Anim(tid, dur, 3, {
        "root": root,
        "torso": [(0, (0, 0, 0)), (t_arms, (0.1, 0.3, 0)), (t0, (0.1, 0.35, 0)), (t0 + 2, (0.0, -0.1, 0)), (t1, (0.0, -0.1, 0)),
                  (end, (0.2, 0, 0)), (dur, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (t_arms, (0.0, -0.3, 0)), (t0 + 2, (-0.1, 0.1, 0)), (t1, (-0.1, 0.1, 0)), (end, (0, 0, 0)),
                 (dur, (0, 0, 0))],
        "rarm": [key(0, **STANCE), key(t_arms, ang=(-0.4, 0.0, 1.3), bend=0.3, **ra), key(t1, **ra), key(end, **ra),
                 key(dur - 4, hand=P(6, 5, -5), blade=D(0.7, 0.4, -0.5)), key(dur, **STANCE)],
        "larm": [key(0, **STANCE_L), key(t_arms, ang=(-0.4, 0.0, -1.3), bend=0.3, **la), key(t1, **la), key(end, **la),
                 key(dur - 4, hand=P(6, -5, -6), blade=D(0.7, -0.4, -0.5)), key(dur, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes=notes)


def tatsu_maki():
    return tatsu_like("tatsu_maki", 28, 4, 8, 20, 2, 0.15, 2.5,
                      "Tatsu Maki : bras écartés 4-8, deux tours sur soi 8-20 (tornade au tick 10)")


# --------------------------------------------------------------------------- 4. Ushi Bari

def ushi_bari():
    rl, ll = legs((0,) + STAND, (3, (2.0, 3.0), (-2.5, -3.0), 1.2), (7, (2.0, 3.2), (-2.5, -3.2)),
                  ("fk", 8, (-0.9, 0, 0.1), 0.6, (0.6, 0, -0.1), 1.2), ("fk", 10, (0.6, 0, 0.1), 1.2, (-0.9, 0, -0.1), 0.6),
                  ("fk", 12, (-0.9, 0, 0.1), 0.6, (0.6, 0, -0.1), 1.2),
                  (14, (5.5, 3.4), (-4.5, -3.4), 1.5), (20, (5.5, 3.4), (-4.5, -3.4)), (24,) + STAND)
    horn_r = dict(hand=P(6, 3, -1), blade=D(0.64, 0.15, 0.75))
    horn_l = dict(hand=P(6, -3, -1), blade=D(0.64, -0.15, 0.75))
    return Anim("ushi_bari", 24, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (3, (0, 0, -2.0, 0.3, 0, 0)), (7, (0, 0, -2.4, 0.32, 0, 0)),
                 (9, (1.0, 0, -1.4, 0.35, 0, 0)), (11, (1.0, 0, -1.8, 0.35, 0, 0)), (12, (1.2, 0, -1.6, 0.35, 0, 0)),
                 (14, (2.5, 0, -3.2, 0.3, 0, 0), "fast"), (20, (2.2, 0, -3.0, 0.28, 0, 0)), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (3, (0.3, 0, 0)), (12, (0.3, 0, 0)), (14, (0.2, 0, 0), "fast"), (20, (0.2, 0, 0)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (3, (-0.5, 0, 0)), (12, (-0.5, 0, 0)), (14, (-0.4, 0, 0)), (20, (-0.35, 0, 0)), (24, (0, 0, 0))],
        # cornes de taureau : deux sabres tendus devant, pointes relevées ; poussée finale bras tendus
        "rarm": [key(0, **STANCE), key(3, ang=(-1.7, 0, 0), bend=1.0, **horn_r), key(12, **horn_r),
                 key(14, "fast", hand=P(10.5, 2.5, -1.5), blade=D(0.82, 0.05, 0.56)),
                 key(20, hand=P(10.5, 2.5, -2), blade=D(0.82, 0.05, 0.54)), key(24, **STANCE)],
        "larm": [key(0, **STANCE_L), key(3, ang=(-1.7, 0, 0), bend=1.0, **horn_l), key(12, **horn_l),
                 key(14, "fast", hand=P(10.5, -2.5, -1.5), blade=D(0.82, -0.05, 0.56)),
                 key(20, hand=P(10.5, -2.5, -2), blade=D(0.82, -0.05, 0.54)), key(24, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes="Ushi Bari : cornes 3-7, course 7-12, poussée 12-14 (coups aux ticks 10, 12 et 14)")


# --------------------------------------------------------------------------- 5. Gazami Dori

def gazami_dori():
    rl, ll = legs((0,) + STAND, (4, (1.0, 3.6), (-1.0, -3.6), 1.0), (10, (1.0, 3.8), (-1.0, -3.8)),
                  (13, (2.5, 3.8), (-1.5, -3.8), 1.0), (22, (2.5, 3.8), (-1.5, -3.8)), (26,) + STAND)
    open_r = dict(hand=P(5, 8, -2), blade=D(0.85, 0.5, 0.05))
    open_l = dict(hand=P(5, -8, -3), blade=D(0.85, -0.5, 0.05))
    shut_r = dict(hand=P(8, 2.5, -2.5), blade=D(0.35, -0.94, 0.0))
    shut_l = dict(hand=P(8, -2.5, -4), blade=D(0.35, 0.94, 0.0))
    return Anim("gazami_dori", 26, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (4, (0, 0, -2.6, 0.12, 0, 0)), (10, (0, 0, -3.0, 0.15, 0, 0)),
                 (12, (0.8, 0, -3.2, 0.2, 0, 0), "fast"), (13, (1.0, 0, -3.4, 0.22, 0, 0), "out"),
                 (22, (0.8, 0, -3.2, 0.2, 0, 0)), (26, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (4, (0.1, 0, 0)), (10, (0.12, 0, 0)), (13, (0.22, 0, 0), "fast"), (22, (0.2, 0, 0)), (26, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (4, (-0.1, 0, 0)), (13, (-0.15, 0, 0)), (22, (-0.12, 0, 0)), (26, (0, 0, 0))],
        # pince de crabe : sabres des mains à l'horizontale, écartés devant, puis refermés en ciseaux
        "rarm": [key(0, **STANCE), key(4, ang=(-1.4, 0, 0.6), bend=0.6, **open_r), key(10, **open_r),
                 key(12, "fast", hand=P(8, 4.5, -2.2), blade=D(0.6, -0.8, 0.0)), key(13, "out", **shut_r), key(22, **shut_r),
                 key(26, **STANCE)],
        "larm": [key(0, **STANCE_L), key(4, ang=(-1.4, 0, -0.6), bend=0.6, **open_l), key(10, **open_l),
                 key(12, "fast", hand=P(8, -4.5, -3.6), blade=D(0.6, 0.8, 0.0)), key(13, "out", **shut_l), key(22, **shut_l),
                 key(26, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes="Gazami Dori : pince ouverte 4-10, refermée 12-13 (coupe au tick 13)")


# --------------------------------------------------------------------------- 6. 108 Pound Ho

def pound_108():
    rl, ll = legs((0,) + STAND, (6, (-3.0, 2.8), (3.0, -2.6), 1.5), (11, (-3.0, 2.8), (3.0, -2.6)),
                  (14, (-2.6, 2.6), (3.4, -2.8)), (21, (-2.6, 2.6), (3.4, -2.8)), (26,) + STAND)
    return Anim("pound_108", 26, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -2.0, 0.08, 0.55, 0)), (11, (0, 0, -2.4, 0.1, 0.65, 0)),
                 (13, (0.6, 0, -2.6, 0.12, -0.1, 0), "fast"), (15, (0.6, 0, -2.6, 0.1, -0.5, 0), "out"),
                 (21, (0.4, 0, -2.4, 0.08, -0.45, 0)), (26, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.1, 0.5, -0.08)), (11, (0.12, 0.6, -0.1)), (13, (0.25, -0.15, 0.05), "fast"),
                  (15, (0.3, -0.6, 0.1), "out"), (21, (0.25, -0.55, 0.08)), (26, (0, 0, 0))],
        # la tête suit le swing : le sabre de bouche balaie avec les deux autres
        "head": [(0, (0, 0, 0)), (6, (0.05, -0.3, 0)), (11, (0.05, -0.35, 0)), (13, (0, 0.25, 0), "fast"), (15, (0, 0.3, 0), "out"),
                 (21, (0.05, 0.2, 0)), (26, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(-1, 5, 2.5), blade=D(-1, -0.3, 0.1), ang=(-2.6, 0.2, 0.6), bend=1.4),
                 key(11, hand=P(-2, 5.5, 3), blade=D(-1, -0.35, 0.08)),
                 key(12, "lin", hand=P(5, 7, 0.5), blade=D(-0.2, 1, 0.05)),
                 key(13, "lin", hand=P(10, 2, -2.5), blade=D(1, 0.1, 0.05)),
                 key(15, "out", hand=P(6, -6, -2.5), blade=D(0.1, -1, 0.0)),
                 key(21, hand=P(6, -6, -3), blade=D(0.05, -1, -0.05)), key(26, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(6, hand=P(0, 3, 0), blade=D(-1, -0.3, 0.0), ang=(-2.2, -0.6, 0.3), bend=1.5),
                 key(11, hand=P(-1, 3.5, 0.5), blade=D(-1, -0.35, -0.02)),
                 key(12, "lin", hand=P(5, 5, -2), blade=D(-0.2, 1, -0.05)),
                 key(13, "lin", hand=P(9, -1, -4.5), blade=D(1, 0.1, -0.05)),
                 key(15, "out", hand=P(4, -9, -4.5), blade=D(0.1, -1, -0.1)),
                 key(21, hand=P(4, -9, -5), blade=D(0.05, -1, -0.12)), key(26, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes="108 Pound Ho : sabres au-dessus de l'épaule droite 6-11, swing circulaire des trois sabres, tirs au tick 13")


# --------------------------------------------------------------------------- 7 / 8. Yaki Oni Giri, Rengoku Oni Giri

def yaki_oni_giri():
    return oni_like("yaki_oni_giri", 28, 4, 12, 14, 2.8, 0.0,
                    "Yaki Oni Giri : bras croisés, les lames prennent feu 4-12, traversée et coupe en X 12-14 (coupe au tick 14)")


def rengoku_oni_giri():
    return oni_like("rengoku_oni_giri", 32, 4, 13, 15, 3.4, 1.4,
                    "Rengoku Oni Giri : posture basse 4-13 (Haki), blitz et coupe en X 13-15 (coupe au tick 15), réception lourde au tick 17")


def kokujo_o_tatsu_maki():
    return tatsu_like("kokujo_o_tatsu_maki", 36, 4, 10, 26, 3, 0.55, 3.5,
                      "Kokujo O Tatsu Maki : bras levés en diagonale 4-10, trois tours 10-26 (tornade au tick 12)")


# --------------------------------------------------------------------------- 10. Sanzen Sekai (ultime)

def sanzen_sekai():
    rl, ll = legs((0,) + STAND, (8, (2.0, 3.2), (-2.0, -3.2), 1.0), (26, (2.0, 3.4), (-2.0, -3.4)),
                  ("fk", 28, (-1.2, 0, 0.2), 0.5, (0.9, 0, -0.1), 1.4), ("fk", 30, (-1.25, 0.1, 0.2), 0.35, (1.0, 0, -0.1), 1.0),
                  (33, (7.0, 3.6), (-6.0, -3.6)), (48, (7.0, 3.6), (-6.0, -3.6)), (56, (2.5, 2.6), (-2.0, -2.4), 1.5),
                  (60,) + STAND)
    # moulinets : les deux sabres des mains tournent en hélice devant soi, en opposition de phase
    rk = [key(0, **STANCE), key(8, hand=P(7, 2.5, -2), blade=D(0.9, -0.2, 0.35), ang=(-1.5, 0, 0), bend=1.0)]
    lk = [key(0, **STANCE_L), key(8, hand=P(7, -2.5, -3), blade=D(0.9, 0.2, 0.35), ang=(-1.5, 0, 0), bend=1.0)]
    for t in range(10, 27, 2):
        th = (t - 10) * 0.95
        rk.append(key(t, "lin", hand=P(7.5 + 0.6 * math.sin(th), 2.6, -2 + 0.6 * math.cos(th)),
                      blade=D(0.6, 0.8 * math.cos(th), 0.8 * math.sin(th))))
        lk.append(key(t, "lin", hand=P(7.5 + 0.6 * math.sin(th + math.pi), -2.6, -3 + 0.6 * math.cos(th + math.pi)),
                      blade=D(0.6, -0.8 * math.cos(th), -0.8 * math.sin(th))))
    rk += [key(28, "lin", hand=P(9, 2, -1), blade=D(1, 0.2, 0.1)), key(30, "fast", **SPREAD_R), key(48, **SPREAD_R),
           key(56, hand=P(5, 5, -6), blade=D(0.6, 0.3, -0.7)), key(60, **STANCE)]
    lk += [key(28, "lin", hand=P(9, -2, -2), blade=D(1, -0.2, 0.1)), key(30, "fast", **SPREAD_L), key(48, **SPREAD_L),
           key(56, hand=P(5, -5, -7), blade=D(0.6, -0.3, -0.7)), key(60, **STANCE_L)]
    return Anim("sanzen_sekai", 60, 3, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (8, (0, 0, -2.2, 0.15, 0, 0)), (26, (0, 0, -3.0, 0.2, 0, 0)),
                 (28, (1.5, 0, -2.2, 0.35, 0, 0), "fast"), (30, (1.5, 0, -2.6, 0.25, 0, 0), "fast"),
                 (33, (1.0, 0, -5.4, 0.3, 0, 0), "out"), (48, (0.8, 0, -5.2, 0.28, 0, 0)), (56, (0, 0, -2.0, 0.1, 0, 0)),
                 (60, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (8, (0.25, 0, 0)), (26, (0.3, 0, 0)), (28, (0.2, 0, 0), "fast"), (30, (0.0, 0, 0), "fast"),
                  (33, (0.45, 0, 0), "out"), (48, (0.42, 0, 0)), (56, (0.2, 0, 0)), (60, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (8, (0.3, 0, 0)), (24, (0.1, 0, 0)), (28, (-0.3, 0, 0)), (33, (-0.2, 0, 0)), (48, (-0.15, 0, 0)),
                 (60, (0, 0, 0))],
        "rarm": rk, "larm": lk,
        "rleg": rl, "lleg": ll,
        "swords": held3(),
    }, notes="Sanzen Sekai : moulinets des sabres 10-26, traversée éclair et triple coupe 27-30 (coupe au tick 29), pause dos tourné 33-48")


def ANIMS():
    return [oni_giri(), tora_gari(), tatsu_maki(), ushi_bari(), gazami_dori(), pound_108(), yaki_oni_giri(),
            rengoku_oni_giri(), kokujo_o_tatsu_maki(), sanzen_sekai()]
