"""Nitoryu (deux sabres) : clés des 10 techniques. Repères : voir sword_tech_rig.py (P point du bassin, D direction,
F point du sol ; avant, droite, haut, en px). Sabre 0 : main droite ; sabre 1 : main gauche. Les deux fourreaux sont à
la hanche gauche (ceinture du mod).

Mouvements de référence (pages du wiki One Piece, résumés dans les notes de conception) :
  taka_nami         sabres croisés devant, puis ouverts d'un coup comme des ailes : rafale de vent qui renverse un groupe.
  sai_kuru          sabres devant, pointes vers le haut (cornes de rhinocéros), puis coupe circulaire instantanée (tour
                    complet sur soi).
  pound_72          deux sabres à l'horizontale au-dessus de l'épaule droite, swing circulaire : deux spirales d'air.
  nigiri_toro       garde Nigiri (sabres parallèles à l'horizontale devant le ventre, pointes à droite) ; saut et coupe
                    montante : deux lames vers le haut.
  nigiri_otoro      bond, puis en retombant coupe descendante des deux sabres : deux lames vers le bas.
  nigiri_hirameki   garde Nigiri armée à droite, swing latéral : deux lames parallèles droit devant.
  nigiri_samon      swing latéral plus bas : deux lames en diagonale vers le sol (ondulations du sol).
  nigiri_maguma     deux sabres levés au-dessus de la tête puis abattus ensemble (ours démon) : onde de choc.
  pound_720         72 Pound Ho décuplé : tour complet sur soi, deux sabres, deux grandes spirales.
  rashomon          ULTIME : Iai à deux sabres ; posture très basse, les deux mains sur les poignées, dégainage éclair
                    en traversant, deux grandes coupes verticales (porte géante), rengainage rapide des deux sabres.
"""
import math

from sword_tech_rig import Anim, key, P, D, SLIDE, RHAND, LHAND
from techs_ittoryu import legs, STAND, STANCE, REST

STANCE_L = dict(ang=(-0.3142, 0.0, 0.0), bend=0.1, wrist=(0.0, 0.0, 0.0))
HELD0 = (SLIDE, RHAND, 1.0, 1.0, 0.0)
HELD1 = (SLIDE, LHAND, 1.0, 1.0, 0.0)
G0, G1, K0, K1 = ("grip", 0), ("grip", 1), ("koiguchi", 0), ("koiguchi", 1)


def held():
    return {0: [(0,) + HELD0], 1: [(0,) + HELD1]}


# --------------------------------------------------------------------------- 1. Taka Nami

def taka_nami():
    rl, ll = legs((0,) + STAND, (5, (0.5, 2.6), (-0.5, -2.6), 1.0), (9, (0.5, 2.8), (-0.5, -2.8)),
                  (12, (3.0, 3.4), (-2.5, -3.2), 1.5), (18, (3.0, 3.4), (-2.5, -3.2)), (22,) + STAND)
    return Anim("taka_nami", 22, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -2.0, 0.15, 0, 0)), (9, (0, 0, -2.6, 0.2, 0, 0)),
                 (11, (1.0, 0, -1.6, -0.05, 0, 0), "fast"), (13, (1.2, 0, -2.2, -0.1, 0, 0), "out"),
                 (18, (1.0, 0, -2.0, -0.08, 0, 0)), (22, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (5, (0.35, 0, 0)), (9, (0.4, 0, 0)), (11, (-0.1, 0, 0), "fast"), (13, (-0.2, 0, 0), "out"),
                  (18, (-0.15, 0, 0)), (22, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (5, (-0.2, 0, 0)), (9, (-0.25, 0, 0)), (13, (0.05, 0, 0)), (22, (0, 0, 0))],
        # sabres croisés devant le visage (X), puis grand coup d'ailes vers l'extérieur
        "rarm": [key(0, **STANCE),
                 key(5, hand=P(7, -1, -3), blade=D(0.35, -0.6, 0.72), ang=(-1.6, -0.3, -0.2), bend=1.2),
                 key(9, hand=P(7, -1.5, -3.5), blade=D(0.3, -0.62, 0.72)),
                 key(10, "lin", hand=P(8, 4, -2), blade=D(0.7, 0.3, 0.65)),
                 key(12, "out", hand=P(3, 10, -3), blade=D(0.15, 1, 0.05)),
                 key(18, hand=P(3, 10, -3.5), blade=D(0.1, 1, 0.0)), key(22, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(5, hand=P(7, 1, -4.5), blade=D(0.35, 0.6, 0.72), ang=(-1.6, 0.3, 0.2), bend=1.2),
                 key(9, hand=P(7, 1.5, -5), blade=D(0.3, 0.62, 0.72)),
                 key(10, "lin", hand=P(8, -4, -3), blade=D(0.7, -0.3, 0.65)),
                 key(12, "out", hand=P(3, -10, -3), blade=D(0.15, -1, 0.05)),
                 key(18, hand=P(3, -10, -3.5), blade=D(0.1, -1, 0.0)), key(22, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Taka Nami : sabres croisés devant 5-9, ouverture en ailes 10-12 (rafale au tick 11)")


# --------------------------------------------------------------------------- 2. Sai Kuru

def sai_kuru():
    T2 = 2 * math.pi
    rl, ll = legs((0,) + STAND, (4, (1.5, 2.8), (-1.5, -2.8), 1.2), (8, (1.5, 3.0), (-1.5, -3.0)),
                  ("fk", 10, (-0.3, 0, 0.35), 0.6, (0.2, 0, -0.4), 0.5), ("fk", 12, (0.2, 0, 0.4), 0.5, (-0.3, 0, -0.35), 0.6),
                  (14, (1.5, 3.2), (-1.5, -3.2)), (17, (1.5, 3.2), (-1.5, -3.2)), (20,) + STAND)
    return Anim("sai_kuru", 20, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (4, (0, 0, -2.2, 0.1, 0, 0)), (8, (0, 0, -2.6, 0.12, 0.25, 0)),
                 (10, (0, 0, -2.2, 0.05, -0.5 * T2, 0), "in"), (12, (0, 0, -2.4, 0.05, -T2 + 0.1, 0), "lin"),
                 (14, (0, 0, -2.8, 0.1, -T2, 0), "out"), (17, (0, 0, -2.6, 0.08, -T2, 0)), (20, (0, 0, 0, 0, -T2, 0))],
        "torso": [(0, (0, 0, 0)), (4, (0.2, 0, 0)), (8, (0.22, 0.3, 0)), (10, (0.1, -0.3, 0)), (12, (0.1, -0.2, 0)),
                  (14, (0.15, 0, 0)), (20, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (4, (-0.1, 0, 0)), (8, (-0.15, -0.2, 0)), (10, (0, 0.3, 0)), (14, (0, 0, 0)), (20, (0, 0, 0))],
        # cornes : deux sabres devant, pointes vers le haut ; puis bras ouverts pendant le tour
        "rarm": [key(0, **STANCE),
                 key(4, hand=P(7, 2.5, -3), blade=D(0.45, 0.12, 0.88), ang=(-1.4, 0.1, 0.1), bend=1.0),
                 key(8, hand=P(7, 2.5, -3.5), blade=D(0.45, 0.12, 0.88)),
                 key(10, "fast", hand=P(3, 10, -3), blade=D(0.2, 1, 0.0)),
                 key(14, hand=P(3, 10, -3.5), blade=D(0.15, 1, -0.05)),
                 key(17, hand=P(6, 6, -5), blade=D(0.7, 0.3, 0.3)), key(20, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(4, hand=P(7, -2.5, -3), blade=D(0.45, -0.12, 0.88), ang=(-1.4, -0.1, -0.1), bend=1.0),
                 key(8, hand=P(7, -2.5, -3.5), blade=D(0.45, -0.12, 0.88)),
                 key(10, "fast", hand=P(3, -10, -3), blade=D(0.2, -1, 0.0)),
                 key(14, hand=P(3, -10, -3.5), blade=D(0.15, -1, -0.05)),
                 key(17, hand=P(6, -6, -5), blade=D(0.7, -0.3, 0.3)), key(20, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Sai Kuru : cornes 4-8, tour complet 8-14 bras ouverts (coupe circulaire au tick 11)")


# --------------------------------------------------------------------------- 3. 72 Pound Ho

def pound_72():
    rl, ll = legs((0,) + STAND, (6, (-3.0, 2.8), (3.0, -2.6), 1.5), (11, (-3.0, 2.8), (3.0, -2.6)),
                  (13, (-2.6, 2.6), (3.4, -2.8)), (20, (-2.6, 2.6), (3.4, -2.8)), (24,) + STAND)
    return Anim("pound_72", 24, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -2.0, 0.08, 0.55, 0)), (10, (0, 0, -2.4, 0.1, 0.65, 0)),
                 (12, (0.6, 0, -2.6, 0.12, -0.1, 0), "fast"), (14, (0.6, 0, -2.6, 0.1, -0.5, 0), "out"),
                 (20, (0.4, 0, -2.4, 0.08, -0.45, 0)), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.1, 0.5, -0.08)), (10, (0.12, 0.6, -0.1)), (12, (0.25, -0.15, 0.05), "fast"),
                  (14, (0.3, -0.6, 0.1), "out"), (20, (0.25, -0.55, 0.08)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.05, -0.3, 0)), (12, (0, 0, 0)), (20, (0.05, 0.1, 0)), (24, (0, 0, 0))],
        # deux sabres parallèles à l'horizontale au-dessus de l'épaule droite (pointes derrière), swing circulaire
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(-1, 5, 2.5), blade=D(-1, -0.3, 0.1), ang=(-2.6, 0.2, 0.6), bend=1.4),
                 key(10, hand=P(-2, 5.5, 3), blade=D(-1, -0.35, 0.08)),
                 key(11, "lin", hand=P(5, 7, 0.5), blade=D(-0.2, 1, 0.05)),
                 key(12, "lin", hand=P(10, 2, -2.5), blade=D(1, 0.1, 0.05)),
                 key(14, "out", hand=P(6, -6, -2.5), blade=D(0.1, -1, 0.0)),
                 key(20, hand=P(6, -6, -3), blade=D(0.05, -1, -0.05)), key(24, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(6, hand=P(0, 3, 0), blade=D(-1, -0.3, 0.0), ang=(-2.2, -0.6, 0.3), bend=1.5),
                 key(10, hand=P(-1, 3.5, 0.5), blade=D(-1, -0.35, -0.02)),
                 key(11, "lin", hand=P(5, 5, -2), blade=D(-0.2, 1, -0.05)),
                 key(12, "lin", hand=P(9, -1, -4.5), blade=D(1, 0.1, -0.05)),
                 key(14, "out", hand=P(4, -9, -4.5), blade=D(0.1, -1, -0.1)),
                 key(20, hand=P(4, -9, -5), blade=D(0.05, -1, -0.12)), key(24, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="72 Pound Ho : deux sabres au-dessus de l'épaule droite 6-10, swing circulaire, deux tirs au tick 12")


# --------------------------------------------------------------------------- garde Nigiri

# garde Nigiri : les deux sabres parallèles à l'horizontale devant le ventre, pointes vers la droite, l'un au-dessus de
# l'autre (main droite en haut, main gauche en bas, poings collés)
NIGIRI_R = dict(hand=P(7, -1, -4), blade=D(0.1, 1, 0.02))
NIGIRI_L = dict(hand=P(7, -2, -7.5), blade=D(0.1, 1, -0.02))


# --------------------------------------------------------------------------- 4. Nigiri Toro

def nigiri_toro():
    rl, ll = legs((0,) + STAND, (5, (0.5, 3.0), (-1.5, -2.8), 1.0), (9, (0.5, 3.0), (-1.5, -2.8)),
                  ("fk", 11, (-0.5, 0, 0.1), 1.2, (-0.2, 0, -0.1), 1.4), ("fk", 14, (-0.8, 0, 0.1), 1.6, (-0.4, 0, -0.1), 1.8),
                  ("fk", 17, (-0.4, 0, 0.1), 0.9, (-0.1, 0, -0.1), 1.0), (20, (1.0, 2.8), (-1.5, -2.6)), (24,) + STAND)
    return Anim("nigiri_toro", 24, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -3.0, 0.15, -0.2, 0)), (9, (0, 0, -3.6, 0.18, -0.25, 0)),
                 (11, (0.5, 0, 1.5, -0.1, 0, 0), "fast"), (14, (0.5, 0, 3.0, -0.2, 0.1, 0), "out"), (17, (0.5, 0, 1.0, 0, 0, 0)),
                 (20, (0.5, 0, -2.0, 0.1, 0, 0), "in"), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (5, (0.3, -0.25, 0)), (9, (0.35, -0.3, 0)), (11, (0.0, 0.1, 0), "fast"),
                  (14, (-0.25, 0.15, 0), "out"), (17, (-0.1, 0.05, 0)), (20, (0.15, 0, 0)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (5, (0.1, 0.2, 0)), (9, (0.1, 0.25, 0)), (12, (-0.35, 0, 0)), (17, (-0.2, 0, 0)), (24, (0, 0, 0))],
        "rarm": [key(0, **STANCE), key(5, ang=(-1.4, -0.3, -0.3), bend=1.3, **NIGIRI_R), key(9, **NIGIRI_R),
                 key(11, "fast", hand=P(8, 2, 0), blade=D(0.75, 0.3, 0.6)),
                 key(13, "out", hand=P(3, 3, 6), blade=D(-0.2, 0.2, 1.0)),
                 key(17, hand=P(3, 3.5, 6), blade=D(-0.3, 0.2, 0.95)),
                 key(20, hand=P(7, 4, -3), blade=D(0.8, 0.2, 0.5)), key(24, **STANCE)],
        "larm": [key(0, **STANCE_L), key(5, ang=(-1.3, 0.3, 0.2), bend=1.4, **NIGIRI_L), key(9, **NIGIRI_L),
                 key(11, "fast", hand=P(8, 0, -2.5), blade=D(0.75, 0.3, 0.6)),
                 key(13, "out", hand=P(3, -1, 4), blade=D(-0.2, 0.2, 1.0)),
                 key(17, hand=P(3, -1, 4), blade=D(-0.3, 0.2, 0.95)),
                 key(20, hand=P(7, -4, -4), blade=D(0.8, -0.2, 0.5)), key(24, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Nigiri Toro : garde Nigiri 5-9, saut et coupe montante 10-13 (deux lames vers le haut au tick 12)")


# --------------------------------------------------------------------------- 5. Nigiri Otoro

def nigiri_otoro():
    rl, ll = legs((0,) + STAND, (4, (0.5, 2.8), (-1.0, -2.8), 1.0), ("fk", 7, (-0.6, 0, 0.1), 1.6, (-0.3, 0, -0.1), 1.8),
                  ("fk", 11, (-0.9, 0, 0.1), 2.0, (-0.6, 0, -0.1), 2.0), ("fk", 14, (-0.5, 0, 0.1), 1.0, (0.1, 0, -0.1), 1.2),
                  (17, (3.0, 3.0), (-2.5, -2.8)), (22, (3.0, 3.0), (-2.5, -2.8)), (26,) + STAND)
    return Anim("nigiri_otoro", 26, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (4, (0, 0, -2.6, 0.12, 0, 0)), (7, (0.5, 0, 2.5, -0.15, 0, 0), "fast"),
                 (11, (1.0, 0, 3.5, -0.2, 0, 0), "out"), (13, (1.5, 0, 1.0, 0.3, 0, 0), "fast"),
                 (17, (2.0, 0, -4.0, 0.35, 0, 0), "out"), (22, (1.8, 0, -3.8, 0.3, 0, 0)), (26, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (4, (0.2, 0, 0)), (7, (-0.25, 0, 0)), (11, (-0.35, 0, 0)), (13, (0.35, 0, 0), "fast"),
                  (17, (0.55, 0, 0), "out"), (22, (0.5, 0, 0)), (26, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (7, (-0.3, 0, 0)), (11, (-0.2, 0, 0)), (13, (0.25, 0, 0)), (22, (0.3, 0, 0)), (26, (0, 0, 0))],
        # en l'air : les deux sabres parallèles levés au-dessus de la tête, puis abattus vers le bas en retombant
        "rarm": [key(0, **STANCE), key(4, ang=(-1.2, 0.1, 0.1), bend=1.0, hand=P(7, 2, -4), blade=D(0.8, 0.0, 0.6)),
                 key(8, hand=P(1, 3, 6), blade=D(-0.55, 0.1, 0.8), ang=(-2.8, 0.1, 0.2), bend=0.6),
                 key(11, hand=P(0.5, 3, 6.5), blade=D(-0.65, 0.1, 0.75)),
                 key(12, "lin", hand=P(9, 2, 1), blade=D(1, 0.0, 0.15)),
                 key(14, "out", hand=P(8, 2, -7), blade=D(0.5, 0.0, -0.85)),
                 key(22, hand=P(8, 2, -7.5), blade=D(0.48, 0.0, -0.87)), key(26, **STANCE)],
        "larm": [key(0, **STANCE_L), key(4, ang=(-1.2, -0.1, -0.1), bend=1.0, hand=P(7, -2, -4), blade=D(0.8, 0.0, 0.6)),
                 key(8, hand=P(1, -1, 5), blade=D(-0.55, 0.1, 0.8), ang=(-2.8, -0.1, -0.2), bend=0.6),
                 key(11, hand=P(0.5, -1, 5.5), blade=D(-0.65, 0.1, 0.75)),
                 key(12, "lin", hand=P(9, -1, -1), blade=D(1, 0.0, 0.15)),
                 key(14, "out", hand=P(8, -1.5, -8), blade=D(0.5, 0.0, -0.85)),
                 key(22, hand=P(8, -1.5, -8.5), blade=D(0.48, 0.0, -0.87)), key(26, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Nigiri Otoro : bond 6-11 sabres levés, coupe descendante en retombant 12-14 (deux lames vers le bas au tick 13)")


# --------------------------------------------------------------------------- 6. Nigiri Hirameki

def nigiri_hirameki():
    rl, ll = legs((0,) + STAND, (5, (-1.0, 3.0), (2.0, -2.8), 1.2), (9, (-1.0, 3.0), (2.0, -2.8)),
                  (12, (2.5, 3.2), (-1.0, -3.0), 1.5), (18, (2.5, 3.2), (-1.0, -3.0)), (22,) + STAND)
    return Anim("nigiri_hirameki", 22, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -2.4, 0.08, 0.6, 0)), (9, (0, 0, -2.8, 0.1, 0.7, 0)),
                 (11, (1.0, 0, -2.6, 0.1, -0.1, 0), "fast"), (13, (1.2, 0, -2.6, 0.1, -0.6, 0), "out"),
                 (18, (1.0, 0, -2.4, 0.08, -0.55, 0)), (22, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (5, (0.15, 0.4, 0)), (9, (0.18, 0.5, 0)), (11, (0.2, -0.1, 0), "fast"), (13, (0.25, -0.55, 0), "out"),
                  (18, (0.2, -0.5, 0)), (22, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (5, (0, -0.45, 0)), (9, (0, -0.55, 0)), (11, (0, 0, 0)), (13, (0, 0.4, 0)), (18, (0, 0.35, 0)),
                 (22, (0, 0, 0))],
        # garde Nigiri armée sur la droite (pointes derrière), swing horizontal vers la gauche : deux lames droit devant
        "rarm": [key(0, **STANCE),
                 key(5, hand=P(3, 8, -4), blade=D(-0.75, 0.6, 0.05), ang=(-1.0, 0.4, 0.5), bend=1.2),
                 key(9, hand=P(2.5, 8.5, -4), blade=D(-0.8, 0.55, 0.05)),
                 key(10, "lin", hand=P(9, 4, -3), blade=D(0.35, 0.95, 0.0)),
                 key(11, "lin", hand=P(10, -1, -3), blade=D(1, -0.1, 0.0)),
                 key(13, "out", hand=P(6, -7, -3), blade=D(0.3, -0.95, 0.0)),
                 key(18, hand=P(6, -7, -3.5), blade=D(0.25, -0.97, -0.03)), key(22, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(5, hand=P(4, 6, -7), blade=D(-0.75, 0.6, 0.05), ang=(-1.4, 0.5, 0.4), bend=1.4),
                 key(9, hand=P(3.5, 6.5, -7), blade=D(-0.8, 0.55, 0.05)),
                 key(10, "lin", hand=P(9, 2.5, -6), blade=D(0.35, 0.95, 0.0)),
                 key(11, "lin", hand=P(9.5, -2.5, -6), blade=D(1, -0.1, 0.0)),
                 key(13, "out", hand=P(5, -9, -6), blade=D(0.3, -0.95, 0.0)),
                 key(18, hand=P(5, -9, -6.5), blade=D(0.25, -0.97, -0.03)), key(22, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Nigiri Hirameki : garde armée à droite 5-9, swing horizontal 10-13 (deux lames droit devant au tick 11)")


# --------------------------------------------------------------------------- 7. Nigiri Samon

def nigiri_samon():
    rl, ll = legs((0,) + STAND, (5, (-1.5, 3.2), (2.0, -3.0), 1.2), (9, (-1.5, 3.2), (2.0, -3.0)),
                  (12, (4.0, 3.4), (-2.0, -3.0), 1.5), (19, (4.0, 3.4), (-2.0, -3.0)), (24,) + STAND)
    return Anim("nigiri_samon", 24, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (5, (0, 0, -3.0, 0.1, 0.6, -0.08)), (9, (0, 0, -3.4, 0.12, 0.7, -0.1)),
                 (11, (1.2, 0, -4.0, 0.25, -0.1, 0.05), "fast"), (13, (1.6, 0, -4.4, 0.3, -0.55, 0.1), "out"),
                 (19, (1.4, 0, -4.2, 0.28, -0.5, 0.08)), (24, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (5, (0.0, 0.45, -0.15)), (9, (0.0, 0.5, -0.15)), (11, (0.35, -0.1, 0.1), "fast"),
                  (13, (0.5, -0.5, 0.15), "out"), (19, (0.45, -0.45, 0.12)), (24, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (5, (-0.1, -0.4, 0)), (9, (-0.1, -0.5, 0)), (11, (0.2, 0, 0)), (13, (0.35, 0.3, 0)),
                 (19, (0.35, 0.3, 0)), (24, (0, 0, 0))],
        # garde Nigiri armée en haut à droite, swing en diagonale descendante vers la gauche : deux lames qui plongent au sol
        "rarm": [key(0, **STANCE),
                 key(5, hand=P(2, 8, 0), blade=D(-0.7, 0.55, 0.45), ang=(-1.8, 0.4, 0.6), bend=1.0),
                 key(9, hand=P(1.5, 8.5, 0.5), blade=D(-0.72, 0.52, 0.45)),
                 key(10, "lin", hand=P(9, 4, -2), blade=D(0.45, 0.8, 0.3)),
                 key(11, "lin", hand=P(10, -1, -5), blade=D(0.9, -0.2, -0.4)),
                 key(13, "out", hand=P(7, -6, -8), blade=D(0.35, -0.7, -0.62)),
                 key(19, hand=P(7, -6, -8.5), blade=D(0.32, -0.7, -0.64)), key(24, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(5, hand=P(3, 6.5, -3), blade=D(-0.7, 0.55, 0.45), ang=(-1.6, 0.6, 0.5), bend=1.4),
                 key(9, hand=P(2.5, 7, -2.5), blade=D(-0.72, 0.52, 0.45)),
                 key(10, "lin", hand=P(9, 2.5, -5), blade=D(0.45, 0.8, 0.3)),
                 key(11, "lin", hand=P(9.5, -2.5, -7.5), blade=D(0.9, -0.2, -0.4)),
                 key(13, "out", hand=P(6, -8.5, -9.5), blade=D(0.35, -0.7, -0.62)),
                 key(19, hand=P(6, -8.5, -10), blade=D(0.32, -0.7, -0.64)), key(24, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Nigiri Samon : garde haute à droite 5-9, swing diagonal descendant 10-13 (deux lames vers le sol au tick 11)")


# --------------------------------------------------------------------------- 8. Nigiri Maguma

def nigiri_maguma():
    rl, ll = legs((0,) + STAND, (6, (-0.5, 3.0), (1.0, -2.8), 1.0), (11, (-0.5, 3.0), (1.0, -2.8)),
                  (14, (5.0, 3.4), (-3.0, -3.2), 2.5), (21, (5.0, 3.4), (-3.0, -3.2)), (26,) + STAND)
    return Anim("nigiri_maguma", 26, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, 0.1, -0.12, 0, 0)), (11, (0, 0, 0.2, -0.15, 0, 0)),
                 (13, (2.0, 0, -2.0, 0.2, 0, 0), "fast"), (14, (3.0, 0, -4.6, 0.38, 0, 0), "out"),
                 (21, (2.6, 0, -4.4, 0.35, 0, 0)), (26, (0, 0, 0, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (6, (-0.3, 0, 0)), (11, (-0.35, 0, 0)), (13, (0.35, 0, 0), "fast"), (14, (0.6, 0, 0), "out"),
                  (21, (0.55, 0, 0)), (26, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (-0.35, 0, 0)), (11, (-0.35, 0, 0)), (14, (0.2, 0, 0)), (21, (0.25, 0, 0)), (26, (0, 0, 0))],
        # les deux sabres levés au-dessus de la tête (pointes derrière), puis abattus ensemble jusqu'au sol
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(0, 3.5, 6.5), blade=D(-0.7, 0.25, 0.65), ang=(-3.0, 0.1, 0.3), bend=0.5),
                 key(11, hand=P(-0.5, 3.5, 7), blade=D(-0.8, 0.25, 0.55)),
                 key(13, "lin", hand=P(10, 2.5, 0), blade=D(1, 0.1, 0.1)),
                 key(14, "out", hand=P(9, 2.5, -8), blade=D(0.7, 0.1, -0.7)),
                 key(21, hand=P(9, 2.5, -8.5), blade=D(0.68, 0.1, -0.72)), key(26, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(6, hand=P(0, -3.5, 6.5), blade=D(-0.7, -0.25, 0.65), ang=(-3.0, -0.1, -0.3), bend=0.5),
                 key(11, hand=P(-0.5, -3.5, 7), blade=D(-0.8, -0.25, 0.55)),
                 key(13, "lin", hand=P(10, -2.5, 0), blade=D(1, -0.1, 0.1)),
                 key(14, "out", hand=P(9, -2.5, -8), blade=D(0.7, -0.1, -0.7)),
                 key(21, hand=P(9, -2.5, -8.5), blade=D(0.68, -0.1, -0.72)), key(26, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="Nigiri Maguma : sabres levés 6-11, abattus ensemble 12-14 (impact au tick 14)")


# --------------------------------------------------------------------------- 9. 720 Pound Ho

def pound_720():
    T2 = 2 * math.pi
    rl, ll = legs((0,) + STAND, (6, (-3.5, 3.2), (3.5, -3.2), 1.5), (16, (-3.5, 3.2), (3.5, -3.2)),
                  ("fk", 17, (-0.4, 0, 0.4), 0.8, (0.3, 0, -0.5), 0.6), ("fk", 19, (0.3, 0, 0.5), 0.6, (-0.4, 0, -0.4), 0.8),
                  (22, (-3.0, 3.4), (3.8, -3.2)), (30, (-3.0, 3.4), (3.8, -3.2)), (34,) + STAND)
    return Anim("pound_720", 34, 2, {
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -3.0, 0.1, 0.9, 0)), (16, (0, 0, -3.6, 0.12, 1.05, 0)),
                 (18, (0, 0, -2.0, 0.05, 1.0 - 0.5 * T2 - 0.3, 0), "in"), (20, (0.5, 0, -2.4, 0.08, -T2 - 0.1, 0), "lin"),
                 (22, (0.8, 0, -3.2, 0.12, -T2 - 0.5, 0), "out"), (30, (0.6, 0, -3.0, 0.1, -T2 - 0.45, 0)),
                 (34, (0, 0, 0, 0, -T2, 0))],
        "torso": [(0, (0, 0, 0)), (6, (0.2, 0.55, -0.1)), (16, (0.22, 0.62, -0.12)), (18, (0.1, 0.0, 0)),
                  (20, (0.25, -0.3, 0.05)), (22, (0.3, -0.6, 0.1), "out"), (30, (0.28, -0.55, 0.08)), (34, (0, 0, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.1, -0.35, 0)), (16, (0.15, -0.35, 0)), (20, (0, 0, 0)), (30, (0.05, 0.1, 0)), (34, (0, 0, 0))],
        "rarm": [key(0, **STANCE),
                 key(6, hand=P(-1, 5, 2.5), blade=D(-1, -0.3, 0.1), ang=(-2.6, 0.2, 0.6), bend=1.4),
                 key(16, hand=P(-2, 5.5, 3), blade=D(-1, -0.35, 0.08)),
                 key(18, hand=P(6, 9, -2.5), blade=D(0.1, 1, 0.0)),
                 key(20, "lin", hand=P(10, 1, -2.5), blade=D(1, 0.1, 0.0)),
                 key(22, "out", hand=P(6, -7, -2.5), blade=D(0.1, -1, 0.0)),
                 key(30, hand=P(6, -7, -3), blade=D(0.05, -1, -0.05)), key(34, **STANCE)],
        "larm": [key(0, **STANCE_L),
                 key(6, hand=P(0, 3, 0), blade=D(-1, -0.3, 0.0), ang=(-2.2, -0.6, 0.3), bend=1.5),
                 key(16, hand=P(-1, 3.5, 0.5), blade=D(-1, -0.35, -0.02)),
                 key(18, hand=P(5, 5, -3), blade=D(-0.1, 1, -0.05)),
                 key(20, "lin", hand=P(9, -1, -4.5), blade=D(1, 0.1, -0.05)),
                 key(22, "out", hand=P(4, -9, -4.5), blade=D(0.1, -1, -0.1)),
                 key(30, hand=P(4, -9, -5), blade=D(0.05, -1, -0.12)), key(34, **STANCE_L)],
        "rleg": rl, "lleg": ll,
        "swords": held(),
    }, notes="720 Pound Ho : longue charge 6-16 (deux sabres au-dessus de l'épaule), tour complet 16-20, tirs au tick 20")


# --------------------------------------------------------------------------- 10. Rashomon (ultime)

def iai2_sheathe(t0=0):
    """Deux sabres en main -> au fourreau en 6 ticks (technique Iai lancée sabres sortis)."""
    return ({0: [(t0, SLIDE, RHAND, 1.0, 1.0, 0.0), (t0 + 3, SLIDE, RHAND, 0.0, 0.6, -1.0), (t0 + 6, SLIDE, RHAND, 0.0, 0.0, -2.0)],
             1: [(t0, SLIDE, LHAND, 1.0, 1.0, 0.0), (t0 + 3, SLIDE, LHAND, 0.0, 0.6, 0.0), (t0 + 6, SLIDE, LHAND, 0.0, 0.0, 0.0)]})


def rashomon():
    rl, ll = legs((0,) + STAND, (6, (1.5, 3.4), (-1.5, -3.4), 1.2), (12, (2.0, 4.2), (-2.0, -4.2), 1.0),
                  (26, (2.0, 4.4), (-2.0, -4.4)), ("fk", 28, (-1.2, 0, 0.2), 0.5, (0.9, 0, -0.1), 1.4),
                  ("fk", 30, (-1.25, 0.1, 0.2), 0.35, (1.0, 0, -0.1), 1.0), (33, (7.0, 3.6), (-6.0, -3.6)),
                  (44, (7.0, 3.6), (-6.0, -3.6)), (54, (3.0, 2.6), (-2.5, -2.4), 1.5), (60, (1.0, 2.0), (-1.0, -2.0), 1.0))
    sw = iai2_sheathe()
    sw[0] += [(26, SLIDE, RHAND, 0.0, 0.0, -2.0), (28, SLIDE, RHAND, 0.0, 0.65, 3.0), (30, SLIDE, RHAND, 1.0, 1.0, 2.0),
              (45, SLIDE, RHAND, 1.0, 1.0, 0.0), (48, SLIDE, RHAND, 0.0, 0.55, 0.0), (51, SLIDE, RHAND, 0.0, 0.0, -2.0),
              (60, SLIDE, RHAND, 0.0, 0.0, 0.0)]
    sw[1] += [(26, SLIDE, LHAND, 0.0, 0.0, 0.0), (28, SLIDE, LHAND, 0.0, 0.65, 0.0), (30, SLIDE, LHAND, 1.0, 1.0, 0.0),
              (51, SLIDE, LHAND, 1.0, 1.0, 0.0), (54, SLIDE, LHAND, 0.0, 0.55, 0.0), (57, SLIDE, LHAND, 0.0, 0.0, 0.0),
              (60, SLIDE, LHAND, 0.0, 0.0, 0.0)]
    return Anim("rashomon", 60, 2, {
        # posture très basse, épaule gauche vers l'ennemi, les deux mains sur les poignées ; dégainage éclair en
        # traversant : deux coupes verticales (porte) ; pause dos tourné ; rengainage des deux sabres
        "root": [(0, (0, 0, 0, 0, 0, 0)), (6, (0, 0, -3.0, 0.1, -0.6, 0)), (12, (0, 0, -5.4, 0.18, -0.85, 0)),
                 (26, (0, 0, -5.6, 0.2, -0.88, 0)), (28, (1.5, 0, -4.8, 0.35, -0.3, 0), "fast"),
                 (30, (1.5, 0, -4.2, 0.1, 0.0, 0), "fast"), (33, (1.0, 0, -5.4, 0.3, 0.1, 0), "out"),
                 (44, (0.8, 0, -5.2, 0.28, 0.1, 0)), (54, (0, 0, -2.8, 0.1, -0.1, 0)), (60, (0, 0, -0.4, 0, 0, 0))],
        "torso": [(0, (0, 0, 0)), (3, (0.35, -0.4, 0.03)), (6, (0.38, -0.42, 0.05)), (12, (0.45, -0.45, 0.06)),
                  (26, (0.46, -0.46, 0.06)), (28, (0.2, 0.0, 0), "fast"), (30, (-0.1, 0.0, 0), "fast"), (33, (0.45, 0.0, 0), "out"),
                  (44, (0.42, 0.0, 0)), (48, (0.35, -0.3, 0)), (54, (0.25, -0.3, 0)), (60, (0.05, -0.1, 0))],
        "head": [(0, (0, 0, 0)), (6, (0.15, 0.5, 0)), (12, (0.4, 0.75, 0)), (26, (0.0, 0.75, 0)), (29, (-0.3, 0.1, 0)),
                 (33, (0.4, 0, 0)), (44, (0.45, 0, 0)), (54, (0.3, 0.1, 0)), (60, (0.1, 0, 0))],
        "rarm": [key(0, **STANCE), key(3, hand=G0, ang=(-0.9, 0.3, 0.3), bend=0.8), key(6, hand=G0), key(26, hand=G0),
                 key(27, hand=G0),
                 key(29, "fast", hand=P(5, 3, 6), blade=D(-0.3, 0.2, 0.95)),
                 key(31, "fast", hand=P(9, 3, -2), blade=D(0.75, 0.05, -0.65)),
                 key(33, "out", hand=P(9, 4, -5.5), blade=D(0.85, 0.25, 0.1)),
                 key(44, hand=P(9, 4, -6), blade=D(0.84, 0.25, 0.06)),
                 key(46, hand=P(8, 2, -5), blade=D(0.6, -0.3, 0.7)),
                 key(47, hand=P(7, 3, -6), blade=D(0.5, -0.7, 0.3)),
                 key(48, hand=G0), key(51, "out", hand=G0), key(54, **REST), key(60, **REST)],
        "larm": [key(0, **STANCE_L), key(3, hand=G1, ang=(-0.6, 0.2, 0.2), bend=1.0), key(6, hand=G1), key(26, hand=G1),
                 key(27, hand=G1),
                 key(29, "fast", hand=P(5, -3, 6), blade=D(-0.3, -0.2, 0.95)),
                 key(31, "fast", hand=P(9, -3, -2), blade=D(0.75, -0.05, -0.65)),
                 key(33, "out", hand=P(9, -4, -5.5), blade=D(0.85, -0.25, 0.1)),
                 key(50, hand=P(9, -4, -6), blade=D(0.84, -0.25, 0.06)),
                 key(54, hand=G1), key(57, "out", hand=G1), key(60, ang=(0.0, 0.0, 0.0), bend=0.1)],
        "rleg": rl, "lleg": ll,
        "swords": sw,
    }, iai_from=6, notes="Rashomon : Iai à deux sabres ; concentration 12-26, dash et double coupe verticale 27-31, "
                         "rengaine du sabre droit (claquement) au tick 51, du gauche au tick 57")


def ANIMS():
    return [taka_nami(), sai_kuru(), pound_72(), nigiri_toro(), nigiri_otoro(), nigiri_hirameki(), nigiri_samon(),
            nigiri_maguma(), pound_720(), rashomon()]
