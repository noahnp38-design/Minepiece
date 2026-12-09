"""Les douze Dials de la mise à jour : forme (dial_geo) + peinture (dial_paint), d'après les références officielles.

Références (wiki One Piece, page Dials ; volonte-d.com, Marché aux puces : Dials ; captures rangées dans le dossier de
notes dials-refs) : les Dials de l'anime sont de vrais coquillages (conques, turbans, patelles, cônes, bigorneaux),
couleurs naturelles assez douces (beige, gris, lavande, olive, rose corail), stries dessinées à l'encre.
Silhouettes choisies pour qu'aucun Dial ne ressemble à un autre :
  impact  disque épais à rainures concentriques, ouverture centrale (le Dial rond d'Usopp)
  reject  gros turban massif à deux rangées d'épines (le coquillage hérissé du panier de l'anime)
  axe     cône (Conus) à carènes tranchantes, fente d'ouverture vers l'avant
  flame   buccin fusiforme à long canal, stries irrégulières
  flash   dôme couronné de nodules (le Flash Dial d'Usopp), face avant nacrée qui s'illumine
  breath  conque à lèvre très évasée (trompe)
  jet     tarière allongée, aérodynamique, tuyère marquée
  milky   « balle » côtelée aux renflements de nuage (dessin du manga)
  heat    patelle à ailettes rayonnantes (le dôme olive du panier)
  lamp    haute spire nacrée (la lampe de chevet de Conis)
  tone    ammonite plate dont l'ouverture s'évase en pavillon (propagation du son), lavande tachetée de blanc
  vision  boule rose hérissée, objectif organique (l'appareil d'Amazon)
"""
import math

import numpy as np

import dial_geo as G
from dial_geo import Coil, Shell, Surface, coil_shell, revolve_surface, smooth_profile
from dial_paint import TAU, dashes, hash2, lines, mix, ramp, rgb, vnoise

PI = math.pi


def ntri(x):
    x = x - np.floor(x)
    return 1.0 - np.abs(2.0 * x - 1.0)


def nbump(x, w):
    return np.maximum(0.0, 1.0 - np.abs(x - np.round(x)) / w)


def sharp(x, p=3.0):
    """Crêtes vives (arêtes) : onde triangulaire élevée à une puissance."""
    return ntri(x) ** p


def wrapd(a, b):
    """Écart angulaire signé a - b ramené dans [-pi, pi]."""
    return (a - b + PI) % TAU - PI


def shade(col, k):
    return np.clip(col * np.asarray(k)[..., None], 0, 1)


def nacre(T, PHI, cols, seed):
    """Intérieur nacré : dégradé vers le fond sombre + reflets irisés."""
    deep = np.clip(T, 0, 1)
    c = ramp(cols, deep)
    iri = vnoise(T, PHI, 3.0, 5, seed)
    return shade(c, 0.92 + 0.16 * iri)


def revolve_parts(shell, ctrl, n, sides, relief, parts, phase=0.0):
    prof = smooth_profile(ctrl, n)
    ts = [p[2] for p in prof]
    for (ta, tb, name, group, paint, uv, flip) in parts:
        ia = min(range(len(ts)), key=lambda k: abs(ts[k] - ta))
        ib = min(range(len(ts)), key=lambda k: abs(ts[k] - tb))
        seg = prof[ia:ib + 1]
        shell.surfaces.append(revolve_surface(name, seg, sides, relief, uv, group, flip, paint, phase))
    return prof


def prof_point(prof, t):
    k = min(range(len(prof)), key=lambda i: abs(prof[i][2] - t))
    return prof[k]


# ============================================================================================ IMPACT
def impact():
    """Disque épais, robuste ; face avant à rainures concentriques autour d'une ouverture centrale ; dos bombé à spirale,
    bouton d'activation au centre du dos. Axe de révolution = avant (+Z ici, tourné vers -Y à la fin)."""
    s = Shell("impact")
    ctrl = [(0.0, 0.35), (0.85, 0.45), (1.0, 1.15), (1.45, 1.75), (2.2, 1.62), (3.0, 1.82), (3.7, 1.55), (4.35, 1.5),
            (4.85, 0.85), (5.0, -0.1), (4.7, -1.05), (3.9, -1.7), (2.8, -2.15), (1.6, -2.45), (0.8, -2.62),
            (0.62, -2.95), (0.0, -3.15)]

    def relief(t, phi):
        # rainures concentriques sur la face avant, crans du bord, spirale du dos
        m = 1.0
        dz = 0.0
        if 0.16 < t < 0.42:
            dz -= 0.32 * float(nbump((t - 0.16) / 0.065, 0.28))
        if 0.40 < t < 0.62:
            m += 0.045 * float(sharp(phi / TAU * 16.0, 2.0))
        if 0.62 < t < 0.9:
            m += 0.03 * float(np.sin(phi * 3.0 + t * 40.0))
        return m, dz

    uvA = (0.0, 0.0, 1.0, 0.16)      # ouverture (gorge)
    uvB = (0.0, 0.16, 1.0, 0.86)     # face, bord, dos
    uvC = (0.0, 0.86, 1.0, 1.0)      # bouton
    prof = revolve_parts(s, ctrl, 40, 16, relief, [
        (0.0, 0.16, "hole", "inner", "inner", uvA, False),
        (0.16, 0.9, "body", "shell_body", "outer", uvB, False),
        (0.9, 1.0, "button", "activation_point", "button", uvC, False),
    ])
    # le dos (spirale) est aussi « shell_spiral » : on coupe la surface du corps en deux groupes
    body = s.surfaces[1]
    k = min(range(len(body.ts)), key=lambda i: abs(body.ts[i] - 0.62))
    spiral = Surface("spiral", body.pts[k:], body.ts[k:], (0.0, 0.16 + 0.70 * (k / (len(body.ts) - 1)), 1.0, 0.86),
                     "shell_spiral", paint="outer")
    body.pts, body.ts = body.pts[:k + 1], body.ts[:k + 1]
    body.uv_rect = (0.0, 0.16, 1.0, spiral.uv_rect[1])
    s.surfaces.insert(2, spiral)
    s.sockets["emission_point"] = (0.0, 0.0, 1.9)
    s.dirs["emission_point"] = (0.0, 0.0, 1.0)
    s.sockets["particle_socket"] = (0.0, 0.0, 3.2)
    s.sockets["activation_point"] = (0.0, 0.0, -3.15)
    s.sockets["energy_core"] = (0.0, 0.0, -0.4)
    orient = (G.rot_x(PI / 2), (0, 0, 0))   # avant +Z -> -Y

    def paint(key, T, PHI, info):
        if key == "inner":
            c = nacre(1.0 - T / 0.16, PHI, [0xE2DACB, 0x9AA3A8, 0x3B3E44, 0x1E2024], 3)
            g = np.clip(1.0 - T / 0.16, 0, 1) ** 0.7 * 0.9 + 0.1
            return c, g
        if key == "button":
            c = ramp([0xD8D1BE, 0xEDE8DA, 0xF6F2E6], (T - 0.9) / 0.1)
            ring = lines(T, 0.05, 0.006)
            return shade(c, 1.0 - 0.35 * ring), 0.0 * T
        base = ramp([0xC8C0AA, 0xD3CCB8, 0xC2B9A2, 0xB4AA92, 0xA99F87, 0xBDB49E], (T - 0.16) / 0.74)
        k = np.ones_like(T)
        front = (T > 0.16) & (T < 0.42)
        groove = nbump((T - 0.16) / 0.065, 0.22) * front
        k -= 0.45 * groove
        k += 0.12 * nbump((T - 0.16) / 0.065 + 0.5, 0.2) * front
        rim = (T > 0.40) & (T < 0.62)
        k += rim * (0.16 * sharp(PHI / TAU * 16.0, 2.0) - 0.08)
        back = T > 0.62
        spiral = ntri(PHI / TAU * 1.0 + (T - 0.62) * 9.0)
        k -= back * 0.12 * (spiral > 0.8)
        k *= 0.94 + 0.1 * vnoise(T, PHI, 18, 16, 11)
        c = shade(base, k)
        ink = dashes(T, PHI, 0.035, 16, 0.004, 21, 0.55) * (T > 0.42)
        ink += lines(PHI / TAU * 32.0, 1.0, 0.07) * front * (hash2(np.floor(PHI / TAU * 32), np.floor(T * 30), 4) < 0.5)
        c = mix(c, rgb(0x4F473C), np.clip(ink, 0, 1) * 0.85)
        g = groove * 0.95 + front * 0.15 * (vnoise(T, PHI, 10, 8, 5) > 0.6)
        return c, g

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xC8C0AA, 0xA99F87, 0x5A5145, 0xE8E2D2, 0x3B3E44, 0x9AA3A8],
                glow=0x8FD8FF, snap=0.25)


# ============================================================================================ REJECT
def reject():
    """Turban massif et menaçant : tours anguleux, deux rangées d'épines, cordons profonds."""
    s = Shell("reject")
    turns = 3.0

    def shape(phi):
        # épaule anguleuse en haut de la section
        return (1.0 + 0.12 * max(0.0, math.cos(phi - 0.9)) ** 6, 0.92)

    def relief(t, phi):
        tt = t * turns
        sp1 = float(nbump(tt * 8.0, 0.24)) * max(0.0, 1.0 - abs(float(wrapd(phi, 0.95))) / 0.5)
        sp2 = float(nbump(tt * 8.0 + 0.5, 0.24)) * max(0.0, 1.0 - abs(float(wrapd(phi, -0.35))) / 0.45)
        cords = 0.07 * float(ntri(phi / TAU * 7.0)) - 0.035
        return 1.0 + 0.85 * sp1 * min(1.0, t * 1.6) + 0.6 * sp2 * min(1.0, t * 1.4) + cords

    c = Coil(turns, 2.25, 2.75, 4.6, 2.35, shape=shape, relief=relief, sides=12, rings_per_turn=16, t0=0.0)
    coil_shell(s, c, lip=dict(len=0.035, flare=1.12, rings=1), throat=0.2, thick=0.15)
    tan = np.array(s.dirs["emission_point"])
    ang = math.atan2(tan[1], tan[0])
    R = G.rot_z(-PI / 2 - ang)
    orient = (G.rot_x(-0.35) @ R, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            c = nacre(T, PHI, [0xE9D3C0, 0xC79A86, 0x6A3A2E, 0x2A1612], 7)
            g = np.clip(T * 1.2, 0, 1) ** 1.2
            return c, g
        if key == "button":
            return ramp([0x8A6A4A, 0xB48E62, 0xD9BE92], T), 0.0 * T
        if key == "lip":
            return ramp([0xD8C3A0, 0xB09070], T), 0.2 + 0.0 * T
        base = ramp([0x9C8564, 0xA89470, 0xB39C78, 0xA0875F], np.clip(T, 0, 1))
        band = (np.abs(wrapd(PHI, 0.3)) < 0.42) | (np.abs(wrapd(PHI, -1.2)) < 0.3)
        base = mix(base, rgb(0x5B3E2A), band * 0.75)
        sp1 = nbump(tt * 8.0, 0.24) * np.clip(1.0 - np.abs(wrapd(PHI, 0.95)) / 0.5, 0, 1)
        sp2 = nbump(tt * 8.0 + 0.5, 0.24) * np.clip(1.0 - np.abs(wrapd(PHI, -0.35)) / 0.45, 0, 1)
        cord = ntri(PHI / TAU * 7.0)
        k = 0.82 + 0.3 * cord + 0.25 * (sp1 + sp2)
        k *= 0.9 + 0.16 * vnoise(T, PHI, 30, 12, 9)
        col = shade(base, k)
        groove = (cord < 0.18).astype(float)
        col = mix(col, rgb(0x3A2A1E), groove * 0.85)
        ink = dashes(tt, PHI, 0.125, 12, 0.012, 13, 0.7)
        col = mix(col, rgb(0x2E2016), ink * 0.8)
        g = groove * 0.9 * (T > 0.35) + 0.25 * (sp1 + sp2) * (T > 0.6)
        return col, g

    return dict(shell=s, orient=orient, paint=paint, scale=1.18, view=(-0.95, -0.45, 0.7),
                palette=[0xA89470, 0x5B3E2A, 0x3A2A1E, 0xD9BE92, 0xC79A86, 0x6A3A2E],
                glow=0xFF4A32, snap=0.25)


# ============================================================================================ AXE
def axe():
    """Cône (Conus) : spire basse, épaule à arête vive, corps effilé ; six carènes tranchantes ; longue fente
    d'ouverture tournée vers l'avant (la lame d'air en sort)."""
    s = Shell("axe")
    ctrl = [(0.0, 5.05), (0.55, 4.85), (1.3, 4.45), (2.3, 4.05), (3.35, 3.7), (3.35, 3.15), (3.0, 1.9), (2.45, 0.2),
            (1.8, -1.6), (1.1, -3.4), (0.45, -4.9), (0.0, -5.35)]
    front = -PI / 2      # la fente regarde vers -Y

    def relief(t, phi):
        m = 1.0
        if 0.28 < t < 0.95:
            m += 0.18 * float(sharp(phi / TAU * 6.0 + 0.5, 4.0)) - 0.04
            d = abs(float(wrapd(phi, front)))
            if d < 0.30 and t > 0.33:
                m -= 0.30 * (1.0 - d / 0.30)
        if t < 0.28:
            m += 0.05 * float(ntri(phi / TAU * 12.0))
        return m, 0.0

    uvA = (0.0, 0.0, 1.0, 0.12)
    uvB = (0.0, 0.12, 1.0, 1.0)
    prof = revolve_parts(s, ctrl, 36, 24, relief, [
        (0.0, 0.10, "button", "activation_point", "button", uvA, False),
        (0.10, 0.30, "spiral", "shell_spiral", "outer", (0.0, 0.12, 1.0, 0.32), False),
        (0.30, 1.0, "body", "shell_body", "outer", (0.0, 0.32, 1.0, 1.0), False),
    ], phase=TAU / 48)
    s.sockets["emission_point"] = (0.0, -2.55, 0.6)
    s.dirs["emission_point"] = (0.0, -1.0, 0.0)
    s.sockets["particle_socket"] = (0.0, -4.0, 0.6)
    s.sockets["activation_point"] = (0.0, 0.0, 5.05)
    s.sockets["energy_core"] = (0.0, 0.0, 1.0)
    orient = (G.rot_x(-0.25), (0, 0, 0))

    def paint(key, T, PHI, info):
        if key == "button":
            return ramp([0xC9D2DA, 0xE9EEF2], T / 0.1), 0.0 * T
        base = ramp([0xE3D8BF, 0xE8DEC7, 0xDCCFB2, 0xD2C3A3], T)
        bands = ntri(T * 5.5) > 0.62
        base = mix(base, rgb(0x7D8C9C), bands * (T > 0.3) * 0.8)
        keel = sharp(PHI / TAU * 6.0 + 0.5, 4.0) * (T > 0.28)
        col = shade(base, 0.86 + 0.28 * keel)
        col = mix(col, rgb(0xDDE5EC), (keel > 0.82) * 0.9)
        d = np.abs(wrapd(PHI, front))
        slit = (d < 0.2) & (T > 0.33)
        col = mix(col, rgb(0x2C3440), slit * 0.95)
        col = mix(col, rgb(0x56606C), dashes(T, PHI, 0.045, 24, 0.005, 17, 0.6) * 0.8)
        col = shade(col, 0.95 + 0.08 * vnoise(T, PHI, 20, 24, 3))
        g = slit * 1.0 + (keel > 0.9) * 0.35 * (T > 0.35)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xE3D8BF, 0x7D8C9C, 0xDDE5EC, 0x2C3440, 0x56606C, 0xC9D2DA],
                glow=0xBFE6FF, snap=0.25)


# ============================================================================================ FLAME
def flame():
    """Buccin fusiforme : spire pointue, tours à épaule, stries irrégulières, ouverture ovale prolongée par un canal."""
    s = Shell("flame")
    turns = 2.9

    def shape(phi):
        down = max(0.0, -math.sin(phi)) ** 2.5
        return (1.0, 1.0 + 1.25 * down)

    def relief(t, phi):
        tt = t * turns
        ribs = 0.09 * math.sin(tt * 2 * PI * 9.0 + 0.8 * math.sin(phi * 2.0 + tt))
        cords = 0.045 * float(ntri(phi / TAU * 9.0))
        shoulder = 0.14 * max(0.0, math.cos(phi - 0.7)) ** 8
        return 1.0 + ribs * min(1.0, t * 2.0) + cords + shoulder

    c = Coil(turns, 2.35, 1.55, 4.6, 2.5, shape=shape, relief=relief, sides=10, rings_per_turn=12)
    coil_shell(s, c, lip=dict(len=0.03, flare=1.1, rings=1), throat=0.24, thick=0.16)
    tan = np.array(s.dirs["emission_point"])
    R = G.rot_z(-PI / 2 - math.atan2(tan[1], tan[0]))
    orient = (G.rot_x(-0.55) @ R, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            c = nacre(T, PHI, [0xF6D7B0, 0xF0A060, 0xB8461E, 0x4A1A0C], 5)
            return c, np.clip(0.35 + T, 0, 1)
        if key == "button":
            return ramp([0x9A4A26, 0xC97A40], T), 0.0 * T
        if key == "lip":
            return ramp([0xF2DDB8, 0xE8A860], T), 0.4 + 0.0 * T
        base = ramp([0xD7B88C, 0xE0C49A, 0xE6CBA0, 0xDDBB8A], np.clip(T, 0, 1))
        flames = ntri(PHI / TAU * 3.0 + 0.35 * np.sin(tt * TAU * 2.0)) > 0.66
        base = mix(base, rgb(0xD97A30), flames * 0.85)
        dark = ntri(PHI / TAU * 3.0 + 0.35 * np.sin(tt * TAU * 2.0) + 0.5) > 0.86
        base = mix(base, rgb(0x8A3A22), dark * 0.8)
        ribs = np.sin(tt * TAU * 9.0 + 0.8 * np.sin(PHI * 2.0 + tt))
        k = 0.9 + 0.12 * ribs + 0.06 * ntri(PHI / TAU * 9.0)
        col = shade(base, k * (0.93 + 0.1 * vnoise(T, PHI, 26, 10, 8)))
        stri = (ribs < -0.75) * (hash2(np.floor(tt * 9.0), np.floor(PHI * 2.0), 6) < 0.8)
        col = mix(col, rgb(0x6E2E1A), stri * 0.85)
        g = (flames * 0.55 + dark * 0.2) * (T > 0.55) * (ribs > 0.2)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xE0C49A, 0xD97A30, 0x8A3A22, 0xF6D7B0, 0xB8461E, 0x6E2E1A],
                glow=0xFF9A3C, snap=0.25)


# ============================================================================================ FLASH
def flash():
    """Dôme couronné : face avant nacrée et bombée (la surface qui s'illumine), couronne de dix nodules, dos conique
    gris-beige à stries concentriques, bouton au centre du dos (comme le Flash Dial d'Usopp)."""
    s = Shell("flash")
    ctrl = [(0.0, 2.35), (1.0, 2.25), (2.0, 1.95), (2.9, 1.45), (3.55, 0.85), (4.05, 0.35), (4.25, -0.15), (4.0, -0.7),
            (3.3, -1.3), (2.3, -1.9), (1.3, -2.35), (0.7, -2.6), (0.55, -2.95), (0.0, -3.1)]

    def relief(t, phi):
        m, dz = 1.0, 0.0
        if 0.40 < t < 0.62:
            k = float(nbump(phi / TAU * 10.0, 0.3))
            w = max(0.0, 1.0 - abs(t - 0.5) / 0.11)
            m += 0.22 * k * w
            dz += 0.35 * k * w
        if 0.62 <= t < 0.88:
            dz += 0.12 * float(ntri((t - 0.62) * 22.0))
        return m, dz

    prof = revolve_parts(s, ctrl, 40, 20, relief, [
        (0.0, 0.40, "face", "shell_body", "face", (0.0, 0.0, 1.0, 0.36), False),
        (0.40, 0.64, "crown", "shell_body", "outer", (0.0, 0.36, 1.0, 0.58), False),
        (0.64, 0.9, "spiral", "shell_spiral", "outer", (0.0, 0.58, 1.0, 0.88), False),
        (0.9, 1.0, "button", "activation_point", "button", (0.0, 0.88, 1.0, 1.0), False),
    ])
    s.sockets["emission_point"] = (0.0, 0.0, 2.5)
    s.dirs["emission_point"] = (0.0, 0.0, 1.0)
    s.sockets["particle_socket"] = (0.0, 0.0, 3.6)
    s.sockets["activation_point"] = (0.0, 0.0, -3.1)
    s.sockets["energy_core"] = (0.0, 0.0, 0.3)
    orient = (G.rot_x(PI / 2), (0, 0, 0))

    def paint(key, T, PHI, info):
        if key == "face":
            r = T / 0.4
            c = ramp([0xFFFBF0, 0xF6F1E4, 0xF2EEE6, 0xEDE3C6, 0xE2D6BC], r)
            rays = ntri(PHI / TAU * 10.0 + 0.5) > 0.82
            c = mix(c, rgb(0xF3E7A8), rays * 0.7 * (r > 0.25))
            rings = lines(r, 0.25, 0.02) * (r > 0.2)
            c = mix(c, rgb(0xD6B055), rings * 0.55)
            iri = vnoise(T, PHI, 6, 10, 2)
            c = shade(c, 0.96 + 0.06 * iri)
            g = np.clip(1.0 - r * 0.7, 0, 1) * 0.8 + rays * 0.3
            return c, g
        if key == "button":
            return ramp([0xB9AE95, 0xE6DDC6], (T - 0.9) / 0.1), 0.0 * T
        base = ramp([0xB8AE98, 0xA79D87, 0x9E937C, 0xAFA48C], (T - 0.4) / 0.5)
        knob = nbump(PHI / TAU * 10.0, 0.3) * np.clip(1.0 - np.abs(T - 0.5) / 0.11, 0, 1)
        base = mix(base, rgb(0xD6B055), (knob > 0.55) * 0.55)
        k = 0.9 + 0.22 * knob
        back = T > 0.62
        k -= back * 0.14 * (ntri((T - 0.62) * 22.0) < 0.25)
        col = shade(base, k * (0.94 + 0.1 * vnoise(T, PHI, 20, 20, 4)))
        col = mix(col, rgb(0x5E554A), dashes(T, PHI, 0.04, 20, 0.004, 3, 0.6) * back * 0.85)
        return col, (knob > 0.7) * 0.5

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xF2EEE6, 0xE2D6BC, 0xF3E7A8, 0xD6B055, 0xA79D87, 0x5E554A],
                glow=0xFFF4C8, snap=0.25)


# ============================================================================================ BREATH
def breath():
    """Conque en spirale à lèvre très évasée : l'air sort d'une large ouverture en pavillon."""
    s = Shell("breath")
    turns = 2.4

    def relief(t, phi):
        tt = t * turns
        cords = 0.1 * float(ntri(phi / TAU * 8.0)) - 0.05
        knobs = 0.26 * float(nbump(tt * 7.0, 0.28)) * max(0.0, math.cos(phi - 0.8)) ** 6
        return 1.0 + cords + knobs * min(1.0, t * 1.5)

    c = Coil(turns, 2.7, 1.9, 4.0, 2.05, relief=relief, sides=12, rings_per_turn=12, t0=0.0,
             shape=lambda phi: (1.0, 1.05))
    coil_shell(s, c, lip=dict(len=0.08, flare=1.45, rings=2), throat=0.2, thick=0.18)
    tan = np.array(s.dirs["emission_point"])
    R = G.rot_z(-PI / 2 - math.atan2(tan[1], tan[0]))
    orient = (G.rot_x(-0.25) @ R, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            return nacre(T, PHI, [0xF7FBFF, 0xCFE6F5, 0x8FB7D6, 0x3F5C78], 2), np.clip(T, 0, 1) * 0.6
        if key == "button":
            return ramp([0xBFD6E8, 0xF2F6FA], T), 0.0 * T
        if key == "lip":
            return ramp([0xFBF7EE, 0xD6E8F6], T), 0.0 * T
        base = ramp([0xDCCDB0, 0xE5D7BC, 0xEADFC8, 0xE2D3B6], np.clip(T, 0, 1.0))
        band = ntri(PHI / TAU * 4.0 + 0.15) > 0.62
        base = mix(base, rgb(0x9CCBEB), band * 0.9)
        thin = ntri(PHI / TAU * 4.0 + 0.65) > 0.9
        base = mix(base, rgb(0xF7F3EA), thin * 0.9)
        flare = np.clip((T - 1.0) / 0.08, 0, 1)
        base = mix(base, rgb(0xF7F3EA), flare * 0.5)
        cords = ntri(PHI / TAU * 8.0)
        col = shade(base, (0.9 + 0.14 * cords) * (0.95 + 0.08 * vnoise(T, PHI, 22, 12, 6)))
        col = mix(col, rgb(0x7E9AB0), dashes(tt, PHI, 0.143, 12, 0.012, 9, 0.55) * 0.75)
        g = band * 0.45 * (T > 0.5)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                view=(-1.0, -0.6, 0.6), palette=[0xEADFC8, 0xF7F3EA, 0x9CCBEB, 0x7E9AB0, 0x3F5C78, 0xCFE6F5, 0xDCCDB0],
                glow=0xCFF0FF, snap=0.25)


# ============================================================================================ JET
def jet():
    """Tarière allongée et aérodynamique : nombreux tours serrés, sutures bleu-gris, ouverture en tuyère."""
    s = Shell("jet")
    turns = 6.5

    def relief(t, phi):
        tt = t * turns
        suture = float(nbump(phi / TAU - 0.25, 0.08))
        band = 0.05 * float(ntri(tt * 2.0))
        return 1.0 - 0.16 * suture + band

    c = Coil(turns, 1.33, 0.62, 10.5, 1.75, relief=relief, sides=8, rings_per_turn=7,
             shape=lambda phi: (1.0, 1.15))
    coil_shell(s, c, lip=dict(len=0.05, flare=1.22, rings=2), throat=0.16, thick=0.2)
    # la tarière est couchée : axe d'enroulement vers l'arrière, ouverture devant
    tan = np.array(s.dirs["emission_point"])
    R1 = G.rot_x(-PI / 2 + 0.12)       # axe Z (apex en haut) -> +Y (apex en arrière)
    v = R1 @ tan
    R2 = G.rot_y(0.0)
    ang = math.atan2(v[0], -v[1])
    orient = (G.rot_z(ang * 0.6) @ R1, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            return nacre(T, PHI, [0xF4FAFF, 0xBFE8F2, 0x5AA7C0, 0x1E4050], 1), np.clip(0.3 + T, 0, 1)
        if key == "button":
            return ramp([0x6F8595, 0xC7D3DC], T), 0.0 * T
        if key == "lip":
            return ramp([0xF7F2E2, 0xBFE8F2], T), 0.6 + 0.0 * T
        base = ramp([0xE9DFC6, 0xF3EAD3, 0xF6EEDA], np.clip(T, 0, 1))
        stripe = ntri(PHI / TAU * 2.0 + 0.25) > 0.78
        base = mix(base, rgb(0x6F8595), stripe * 0.85)
        suture = nbump(PHI / TAU - 0.25, 0.08)
        col = shade(base, (1.0 - 0.38 * suture + 0.08 * ntri(tt * 2.0)) * (0.95 + 0.08 * vnoise(T, PHI, 30, 8, 12)))
        col = mix(col, rgb(0x4E5F6C), lines(tt, 1.0, 0.035) * 0.8)
        g = stripe * 0.4 * (T > 0.7)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xF3EAD3, 0x6F8595, 0x4E5F6C, 0xBFE8F2, 0x5AA7C0, 0xC7D3DC],
                glow=0xA8F4FF, snap=0.25)


# ============================================================================================ MILKY
def milky():
    """« Balle » côtelée comme dans le manga, renflements doux en forme de nuages, large bouche en bas."""
    s = Shell("milky")
    ctrl = [(0.0, 5.0), (0.65, 4.85), (1.45, 4.4), (2.25, 3.6), (2.85, 2.6), (3.15, 1.4), (3.2, 0.2), (3.05, -1.0),
            (2.75, -2.0), (2.5, -2.55), (2.15, -2.6), (1.85, -1.9), (1.1, -0.9), (0.0, -0.45)]

    def relief(t, phi):
        m = 1.0
        if 0.08 < t < 0.78:
            m += 0.1 * float(ntri((t - 0.08) * 14.0)) - 0.05
            lobes = float(nbump(phi / TAU * 5.0 + 1.7 * t, 0.42))
            m += 0.24 * lobes * math.sin(min(1.0, (t - 0.08) / 0.7) * PI)
        return m, 0.0

    prof = revolve_parts(s, ctrl, 38, 15, relief, [
        (0.0, 0.08, "button", "activation_point", "button", (0.0, 0.0, 1.0, 0.08), False),
        (0.08, 0.36, "spiral", "shell_spiral", "outer", (0.0, 0.08, 1.0, 0.36), False),
        (0.36, 0.78, "body", "shell_body", "outer", (0.0, 0.36, 1.0, 0.78), False),
        (0.78, 0.82, "lip", "shell_body", "lip", (0.0, 0.78, 1.0, 0.82), False),
        (0.82, 1.0, "mouth", "inner", "inner", (0.0, 0.82, 1.0, 1.0), False),
    ])
    s.sockets["emission_point"] = (0.0, 0.0, -2.7)
    s.dirs["emission_point"] = (0.0, 0.0, -1.0)
    s.sockets["particle_socket"] = (0.0, 0.0, -4.0)
    s.sockets["activation_point"] = (0.0, 0.0, 5.0)
    s.sockets["energy_core"] = (0.0, 0.0, 0.8)
    orient = (G.rot_x(-PI / 2 - 0.35), (0, 0, 0))   # bouche vers l'avant, un peu vers le bas

    def paint(key, T, PHI, info):
        if key == "inner":
            return nacre((T - 0.82) / 0.18, PHI, [0xFFFFFF, 0xE6F0FA, 0xB8C8DA, 0x7C8FA6], 4), 0.5 + 0.4 * (T > 0.9)
        if key == "button":
            return ramp([0xC9CED6, 0xF6F4F0], T / 0.08), 0.0 * T
        if key == "lip":
            return ramp([0xFFFFFF, 0xE6F0FA], (T - 0.78) / 0.04), 0.0 * T
        base = ramp([0xE9ECF0, 0xF6F4F0, 0xF8F7F4, 0xEEF2F7], (T - 0.08) / 0.7)
        lobes = nbump(PHI / TAU * 5.0 + 1.7 * T, 0.45)
        base = mix(base, rgb(0xD6E6F2), (lobes < 0.3) * 0.75)
        base = mix(base, rgb(0xB9CDE0), (lobes < 0.08) * 0.6)
        ribs = ntri((T - 0.08) * 14.0)
        col = shade(base, 0.9 + 0.1 * ribs + 0.06 * lobes)
        col = mix(col, rgb(0xC9CED6), (ribs < 0.15) * 0.8)
        seam = np.abs(wrapd(PHI, PI / 2)) < 0.08
        col = mix(col, rgb(0xAEB6C2), seam * 0.6)
        g = (ribs < 0.15) * 0.4
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                view=(-0.95, -0.55, 0.45), palette=[0xF6F4F0, 0xD6E6F2, 0xC9CED6, 0xAEB6C2, 0x7C8FA6, 0xE6F0FA, 0xB9CDE0],
                glow=0xE8F6FF, snap=0.25)


# ============================================================================================ HEAT
def heat():
    """Patelle à ailettes rayonnantes (la chaleur se diffuse le long des rainures) ; ouverture = dessous concave."""
    s = Shell("heat")
    ctrl = [(0.0, 4.75), (0.5, 4.55), (0.75, 4.15), (1.55, 3.4), (2.55, 2.35), (3.5, 1.3), (4.25, 0.35), (4.45, -0.15),
            (4.1, -0.3), (3.1, 0.2), (1.9, 0.75), (0.8, 1.1), (0.0, 1.2)]

    def relief(t, phi):
        m = 1.0
        if 0.12 < t < 0.6:
            m += 0.16 * float(sharp(phi / TAU * 12.0, 3.0)) * min(1.0, (t - 0.12) / 0.15) - 0.03
        return m, 0.0

    prof = revolve_parts(s, ctrl, 34, 24, relief, [
        (0.0, 0.12, "button", "activation_point", "button", (0.0, 0.0, 1.0, 0.1), False),
        (0.12, 0.32, "spiral", "shell_spiral", "outer", (0.0, 0.1, 1.0, 0.34), False),
        (0.32, 0.62, "body", "shell_body", "outer", (0.0, 0.34, 1.0, 0.7), False),
        (0.62, 1.0, "under", "inner", "inner", (0.0, 0.7, 1.0, 1.0), False),
    ], phase=TAU / 48)
    s.sockets["emission_point"] = (0.0, 0.0, 0.2)
    s.dirs["emission_point"] = (0.0, 0.0, -1.0)
    s.sockets["particle_socket"] = (0.0, 0.0, -1.2)
    s.sockets["activation_point"] = (0.0, 0.0, 4.75)
    s.sockets["energy_core"] = (0.0, 0.0, 1.8)
    orient = (G.rot_x(-PI / 2 + 0.2), (0, 0, 0))   # dessous (ouverture) vers l'avant

    def paint(key, T, PHI, info):
        if key == "inner":
            c = nacre((T - 0.62) / 0.38, PHI, [0xF1E2C4, 0xE7B98A, 0xC87445, 0x6A3420], 8)
            return c, np.clip((T - 0.62) / 0.38, 0, 1) * 0.8
        if key == "button":
            return ramp([0x8C5A35, 0xC49A66], T / 0.12), 0.0 * T
        base = ramp([0xC9B57E, 0xD6C28A, 0xD9C795, 0xCDB984], (T - 0.12) / 0.5)
        fin = sharp(PHI / TAU * 12.0, 3.0)
        col = shade(base, 0.82 + 0.3 * fin)
        groove = fin < 0.08
        col = mix(col, rgb(0x8C5A35), groove * 0.9)
        rings = lines(T, 0.045, 0.006)
        col = mix(col, rgb(0x6E4A2E), rings * (hash2(np.floor(T / 0.045), np.floor(PHI / TAU * 24), 2) < 0.7) * 0.8)
        col = shade(col, 0.95 + 0.08 * vnoise(T, PHI, 22, 24, 7))
        g = groove * 0.8 * (T > 0.2)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                view=(-0.85, -0.3, 1.0), palette=[0xD6C28A, 0x8C5A35, 0x6E4A2E, 0xE7B98A, 0xC87445, 0xF1E2C4],
                glow=0xFFA050, snap=0.25)


# ============================================================================================ LAMP
def lamp():
    """Haute spire nacrée (la lampe de chevet de Conis) ; l'ouverture laisse passer une lumière chaude."""
    s = Shell("lamp")
    turns = 4.1

    def relief(t, phi):
        tt = t * turns
        return 1.0 + 0.05 * float(ntri(tt * 3.0)) - 0.025 + 0.03 * float(ntri(phi / TAU * 6.0))

    c = Coil(turns, 1.7, 1.25, 6.8, 2.35, relief=relief, sides=10, rings_per_turn=9,
             shape=lambda phi: (1.0, 1.08))
    coil_shell(s, c, lip=dict(len=0.04, flare=1.16, rings=1), throat=0.26, thick=0.14)
    tan = np.array(s.dirs["emission_point"])
    R = G.rot_z(-PI / 2 - math.atan2(tan[1], tan[0]))
    orient = (G.rot_x(-0.15) @ R, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            return nacre(T, PHI, [0xFFF8E6, 0xFFE3A6, 0xE9B860, 0x9A6A2A], 6), np.clip(0.5 + T, 0, 1)
        if key == "button":
            return ramp([0xD8C6A6, 0xF4EBDD], T), 0.0 * T
        if key == "lip":
            return ramp([0xFFF6E2, 0xF4DFA8], T), 0.5 + 0.0 * T
        base = ramp([0xE9DCC6, 0xF4EBDD, 0xF7F0E4], np.clip(T, 0, 1))
        band = ntri(PHI / TAU * 2.0 + tt * 0.0 + 0.1) > 0.75
        base = mix(base, rgb(0xD8C6A6), band * 0.75)
        col = shade(base, (0.92 + 0.1 * ntri(tt * 3.0)) * (0.96 + 0.06 * vnoise(T, PHI, 24, 10, 15)))
        col = mix(col, rgb(0xA8906A), dashes(tt, PHI, 0.333, 10, 0.03, 5, 0.6) * 0.7)
        iri = vnoise(T, PHI, 8, 5, 21)
        col = mix(col, rgb(0xEDE6F4), (iri > 0.72) * 0.5)
        g = band * 0.35 * (T > 0.6) + (ntri(tt * 3.0) > 0.85) * 0.25 * (T > 0.7)
        return col, g

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xF4EBDD, 0xD8C6A6, 0xA8906A, 0xFFE3A6, 0xE9B860, 0xEDE6F4],
                glow=0xFFD27A, snap=0.25)


# ============================================================================================ TONE
def tone():
    """Ammonite plate : spirale visible sur les deux faces, côtes rayonnantes ; l'ouverture s'évase en pavillon
    (le son s'y propage) ; lavande tachetée de blanc (coquillage du panier de l'anime)."""
    s = Shell("tone")
    turns = 2.5

    def relief(t, phi):
        tt = t * turns
        return 1.0 + 0.14 * float(ntri(tt * 11.0)) * min(1.0, t * 2.0) - 0.05

    c = Coil(turns, 2.7, 2.5, 0.0, 1.62, relief=relief, sides=10, rings_per_turn=22, t0=0.05,
             shape=lambda phi: (1.0, 0.82))
    coil_shell(s, c, lip=dict(len=0.1, flare=1.6, rings=3), throat=0.18, thick=0.18)
    tan = np.array(s.dirs["emission_point"])
    # disque vertical (axe d'enroulement horizontal, vers X), pavillon vers l'avant
    R1 = G.rot_y(PI / 2)
    v = R1 @ tan
    ang = math.atan2(v[1], v[2]) if abs(v[2]) > 1e-6 else 0.0
    R2 = G.rot_x(-(ang + PI / 2))
    orient = (R2 @ R1, (0, 0, 0))

    def paint(key, T, PHI, info):
        tt = T * turns
        if key == "inner":
            return nacre(T, PHI, [0xF8F2FF, 0xD9C8F2, 0x8E78B8, 0x3A2C58], 10), np.clip(T, 0, 1) * 0.7
        if key == "button":
            return ramp([0x7E68A8, 0xC9B8E6], T), 0.0 * T
        if key == "lip":
            return ramp([0xFBF8FF, 0xE6DAF6], T), 0.3 + 0.0 * T
        base = ramp([0x8C74B8, 0x9C86C6, 0xA892CE, 0xB09CD2], np.clip(T, 0, 1.2))
        band = np.abs(wrapd(PHI, 0.0)) < 0.55
        base = mix(base, rgb(0x7E68A8), band * 0.7)
        ribs = ntri(tt * 11.0)
        col = shade(base, 0.84 + 0.24 * ribs)
        cell_t, cell_p = tt * 5.5, PHI / TAU * 6.0
        spot = (hash2(np.floor(cell_t), np.floor(cell_p), 8) < 0.55) & \
               (np.abs((cell_t % 1.0) - 0.5) < 0.3) & (np.abs((cell_p % 1.0) - 0.5) < 0.26)
        rim = (hash2(np.floor(cell_t), np.floor(cell_p), 8) < 0.55) &               (np.abs((cell_t % 1.0) - 0.5) < 0.4) & (np.abs((cell_p % 1.0) - 0.5) < 0.36)
        col = mix(col, rgb(0x5E4C86), (rim & ~spot) * 0.8)
        col = mix(col, rgb(0xF4F0FA), spot * 1.0)
        col = mix(col, rgb(0x5E4C86), (ribs < 0.12) * 0.85)
        flare = np.clip((T - 1.0) / 0.1, 0, 1)
        col = mix(col, rgb(0xE6DAF6), flare * 0.6)
        g = (ribs < 0.12) * 0.5 * (T > 0.4)
        return col, g

    return dict(shell=s, orient=orient, paint=paint, view=(-1.0, -0.3, 0.35),
                palette=[0xB7A6D9, 0xF4F0FA, 0x5E4C86, 0xD9C8F2, 0x8E78B8, 0x3A2C58],
                glow=0xE6D8FF, snap=0.25)


# ============================================================================================ VISION
def vision():
    """Boule rose hérissée (le coquillage rose du panier) portant un objectif organique : bague en relief, iris
    irisé et pupille sombre (l'appareil photo d'Amazon)."""
    s = Shell("vision")
    ctrl = [(0.0, -3.55), (0.6, -3.45), (1.5, -3.1), (2.5, -2.4), (3.3, -1.4), (3.75, -0.2), (3.65, 1.0), (3.05, 2.05),
            (2.15, 2.6), (1.95, 3.15), (1.85, 3.5), (1.5, 3.45), (1.05, 3.05), (0.5, 2.95), (0.0, 2.92)]

    def relief(t, phi):
        m = 1.0
        for tc, off in ((0.28, 0.0), (0.42, 0.5), (0.56, 0.0)):
            w = max(0.0, 1.0 - abs(t - tc) / 0.045)
            m += 0.34 * w * float(nbump(phi / TAU * 8.0 + off, 0.3))
        return m, 0.0

    prof = revolve_parts(s, ctrl, 42, 16, relief, [
        (0.0, 0.08, "button", "activation_point", "button", (0.0, 0.0, 1.0, 0.08), False),
        (0.08, 0.34, "spiral", "shell_spiral", "outer", (0.0, 0.08, 1.0, 0.34), False),
        (0.34, 0.66, "body", "shell_body", "outer", (0.0, 0.34, 1.0, 0.66), False),
        (0.66, 1.0, "lens", "inner", "lens", (0.0, 0.66, 1.0, 1.0), False),
    ])
    s.sockets["emission_point"] = (0.0, 0.0, 3.1)
    s.dirs["emission_point"] = (0.0, 0.0, 1.0)
    s.sockets["particle_socket"] = (0.0, 0.0, 4.2)
    s.sockets["activation_point"] = (0.0, 0.0, -3.55)
    s.sockets["energy_core"] = (0.0, 0.0, 0.0)
    orient = (G.rot_x(PI / 2), (0, 0, 0))

    def paint(key, T, PHI, info):
        if key == "lens":
            r = (T - 0.66) / 0.34
            c = ramp([0xF5B5BC, 0xE8707E, 0xC8B8D8, 0x7EC8D8, 0x3E6A9A, 0x241C2C, 0x0E0A12], r)
            c = mix(c, rgb(0xFFFFFF), ((r > 0.62) & (r < 0.7) & (np.abs(wrapd(PHI, 2.2)) < 0.5)) * 0.9)
            g = ((r > 0.38) & (r < 0.62)) * 0.9
            return c, g
        if key == "button":
            return ramp([0xC2505E, 0xF5B5BC], T / 0.08), 0.0 * T
        base = ramp([0xD9606F, 0xE8707E, 0xEC8490, 0xE06A78], (T - 0.08) / 0.58)
        star = ntri(PHI / TAU * 8.0) > 0.8
        base = mix(base, rgb(0xF5B5BC), star * 0.7 * (T < 0.34))
        spikes = np.zeros_like(T)
        for tc, off in ((0.28, 0.0), (0.42, 0.5), (0.56, 0.0)):
            w = np.clip(1.0 - np.abs(T - tc) / 0.045, 0, 1)
            spikes = np.maximum(spikes, w * nbump(PHI / TAU * 8.0 + off, 0.3))
        col = shade(base, 0.86 + 0.32 * spikes)
        col = mix(col, rgb(0xFFD9DD), (spikes > 0.75) * 0.6)
        col = mix(col, rgb(0x8E2E3C), dashes(T, PHI, 0.05, 16, 0.006, 19, 0.6) * 0.8)
        col = shade(col, 0.95 + 0.08 * vnoise(T, PHI, 20, 16, 31))
        return col, 0.0 * T

    return dict(shell=s, orient=orient, paint=paint,
                palette=[0xE8707E, 0xF5B5BC, 0x8E2E3C, 0x7EC8D8, 0x3E6A9A, 0x241C2C],
                glow=0xD8F6FF, snap=0.25)


DIALS = {
    "impact": impact, "reject": reject, "axe": axe, "flame": flame, "flash": flash, "breath": breath,
    "jet": jet, "milky": milky, "heat": heat, "lamp": lamp, "tone": tone, "vision": vision,
}
ORDER = ["impact", "reject", "axe", "flame", "flash", "breath", "jet", "milky", "heat", "lamp", "tone", "vision"]
