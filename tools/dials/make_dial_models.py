#!/usr/bin/env python3
"""Modèles 3D des Dials (coquillages de Skypiea) : une forme de coquillage différente par Dial.

Génère pour chaque Dial :
  models/item/dial/<id>_3d.json   modèle en pavés (rotations libres x/y/z de la 26.3)
  textures/item/dial/<id>_3d.png  planche de couleurs 32x32 (cases 8x8)
  items/<id>.json                  icône 2D dans l'inventaire, modèle 3D partout ailleurs

Repère commun : +Y = haut du coquillage, +Z = ouverture (vers l'avant quand on le tient).
Formes :
  dial_vide    coquillage simple à spire (cône)
  breath_dial  enroulé à plat comme un nautile, violet clair à taches crème (comme dans l'anime)
  impact_dial  enroulé bas vu de dessus, pêche à pois noirs, point noir au centre (comme dans l'anime)
  jet_dial     longue spire fine, tuyère à l'ouverture
  reject_dial  murex sombre : épines rouges, long bec
  flame_dial   conque araignée : rebord en aile dont les doigts sont des flammes
  axe_dial     toupie à arête tranchante comme une lame
  lamp_dial    coquillage rond, grande ouverture lumineuse
  tone_dial    spire en trompette
  milky_dial   coquillage en œuf, nuages qui sortent de l'ouverture
  heat_dial    porcelaine bombée, fente brûlante
  eisen_dial   casque lourd cerclé de fer, rivets

Usage : python3 tools/dials/make_dial_models.py [id ...]
Puis : python3 tools/dials/make_dial_icons.py   (icônes 2D de l'inventaire rendues depuis ces modèles)
"""
import json
import math
import os
import random
import sys

import numpy as np
from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
ASSETS = os.path.join(ROOT, 'src', 'client', 'resources', 'assets', 'minepiece')

# --- planche de couleurs ------------------------------------------------------------------
CELLS = ['base', 'plain', 'light', 'inner', 'band', 'button', 'ridge', 'glow',
         'acc1', 'acc2', 'dark', 'shade', 'spots']


def cell_uv(name):
    i = CELLS.index(name)
    cx, cy = i % 4, i // 4
    return [cx * 4 + 0.5, cy * 4 + 0.5, cx * 4 + 3.5, cy * 4 + 3.5]


def hexc(h):
    return np.array([int(h[i:i + 2], 16) for i in (0, 2, 4)], float)


def make_texture(pal, seed):
    rnd = random.Random(seed)
    img = np.zeros((32, 32, 4), np.uint8)
    for i, name in enumerate(CELLS):
        cx, cy = (i % 4) * 8, (i // 4) * 8
        col = hexc(pal[name])
        for y in range(8):
            for x in range(8):
                c = col
                f = 1.0 + rnd.uniform(-0.04, 0.04)
                if name in ('base', 'band', 'acc1') and x % 3 == 1:
                    f -= 0.06          # stries de croissance
                if name == 'inner':
                    f *= 0.78 + 0.32 * math.hypot(x - 3.5, y - 3.5) / 5.0
                if name == 'glow':
                    f = 1.0 + 0.10 * (1 - math.hypot(x - 3.5, y - 3.5) / 5.0) + rnd.uniform(-0.02, 0.02)
                if name == 'button' and (x + y) < 5:
                    f += 0.08
                if name == 'spots' and 'spot' in pal and ((x - 3.5) / 2.1) ** 2 + ((y - 3.5) / 2.7) ** 2 <= 1.0:
                    c = hexc(pal['spot'])
                img[cy + y, cx + x, :3] = np.clip(c * f, 0, 255).astype(np.uint8)
                img[cy + y, cx + x, 3] = 255
    return Image.fromarray(img, 'RGBA')


# --- géométrie ----------------------------------------------------------------------------
def rx(a):
    a = math.radians(a)
    return np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])


def ry(a):
    a = math.radians(a)
    return np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])


def rz(a):
    a = math.radians(a)
    return np.array([[math.cos(a), -math.sin(a), 0], [math.sin(a), math.cos(a), 0], [0, 0, 1]])


def euler_zyx(m):
    """M = Rz(c).Ry(b).Rx(a) (Matrix4f.rotationZYX de la 26.3) -> (a, b, c) en degrés."""
    sb = max(-1.0, min(1.0, -m[2, 0]))
    b = math.asin(sb)
    if abs(math.cos(b)) > 1e-6:
        a = math.atan2(m[2, 1], m[2, 2])
        c = math.atan2(m[1, 0], m[0, 0])
    else:
        a = math.atan2(-m[1, 2], m[1, 1])
        c = 0.0
    return math.degrees(a), math.degrees(b), math.degrees(c)


def unit(v):
    v = np.asarray(v, float)
    return v / np.linalg.norm(v)


def frame(x_axis, up_hint):
    """Repère orthonormé direct : X le long de x_axis, Y au plus près de up_hint."""
    x = unit(x_axis)
    up = np.asarray(up_hint, float)
    y = up - x * np.dot(x, up)
    if np.linalg.norm(y) < 1e-6:
        y = np.cross(x, [0, 0, 1])
    y = unit(y)
    return np.column_stack([x, y, np.cross(x, y)])


FACES = ('north', 'south', 'east', 'west', 'up', 'down')


def r3(v):
    return [round(float(t), 4) for t in v]


def corners(el):
    a, b = np.array(el['from']), np.array(el['to'])
    pts = np.array([[x, y, z] for x in (a[0], b[0]) for y in (a[1], b[1]) for z in (a[2], b[2])])
    r = el.get('rotation')
    if r:
        o = np.array(r['origin'])
        m = rz(r['z']) @ ry(r['y']) @ rx(r['x'])
        pts = (m @ (pts - o).T).T + o
    return pts


class Model:
    def __init__(self):
        self.els = []
        self.centre = np.array([8.0, 8.0, 8.0])

    def box(self, centre, half, rot=None, tex='base', faces=None, skip=(), emit=0):
        """Pavé de demi-tailles `half`, centré en `centre`, orienté par la matrice `rot`."""
        rot = np.eye(3) if rot is None else rot
        c = self.centre + np.asarray(centre, float)
        h = np.abs(np.asarray(half, float))
        el = {'from': r3(c - h), 'to': r3(c + h)}
        if not np.allclose(rot, np.eye(3), atol=1e-7):
            a, b, cz = euler_zyx(rot)
            el['rotation'] = {'origin': r3(c), 'x': round(a, 3), 'y': round(b, 3), 'z': round(cz, 3)}
        if emit:
            el['light_emission'] = int(emit)
        fs = {}
        for f in FACES:
            if f in skip:
                continue
            t = (faces or {}).get(f, tex)
            if t is None:
                continue
            fs[f] = {'uv': cell_uv(t), 'texture': '#0'}
        if fs:
            el['faces'] = fs
            self.els.append(el)

    def disc(self, centre, a, h, rot=None, tex='base', top=True, bottom=True, twist=0.0,
             top_tex=None, bottom_tex=None, emit=0, az=None):
        """Prisme d'axe local Y : octogone régulier (apothème a) ou ovale arrondi (a x az)."""
        rot = np.eye(3) if rot is None else rot
        if az is None or abs(az - a) < 0.06 * a:
            s = a * math.tan(math.pi / 8)
            parts = [(a, s, 0), (s, a, 0), (a, s, 45), (s, a, 45)] if a > 0.9 else [(a, a, 0), (a, a, 45)]
        else:
            parts = [(a, 0.42 * az, 0), (0.42 * a, az, 0), (0.8 * a, 0.8 * az, 0), (0.93 * a, 0.62 * az, 0),
                     (0.62 * a, 0.93 * az, 0)]
        skip = ([] if top else ['up']) + ([] if bottom else ['down'])
        for j, (hx, hz, ang) in enumerate(parts):
            self.box(centre, (hx, h / 2 - j * 0.006, hz), rot @ ry(twist + ang), tex=tex, skip=skip,
                     faces={'up': top_tex or tex, 'down': bottom_tex or tex}, emit=emit)

    def lathe(self, slices, base=(0, 0, 0), rot=None, tex=None, twist=7.0, top_tex='plain', bottom_tex='shade'):
        """Corps de révolution : tranches (y0, y1, r) le long de l'axe local Y."""
        rot = np.eye(3) if rot is None else rot
        base = np.asarray(base, float)
        for i, (y0, y1, r) in enumerate(slices):
            below = slices[i - 1][2] if i > 0 else 0
            above = slices[i + 1][2] if i + 1 < len(slices) else 0
            t = tex(i, (y0 + y1) / 2) if callable(tex) else (tex or 'base')
            self.disc(base + rot @ np.array([0, (y0 + y1) / 2, 0]), r, y1 - y0 + 0.02, rot=rot, tex=t,
                      top=r > above - 0.05, bottom=r > below - 0.05, twist=i * twist, top_tex=top_tex,
                      bottom_tex=bottom_tex)

    def section(self, centre, fr, hl, hy, hz, top='base', side='base', bottom=None, emit=0, ends=False, strip=0.42):
        """Tronçon de tube d'axe local X, section arrondie hy (local Y) x hz (local Z)."""
        skip = () if ends else ('east', 'west')
        bottom = bottom or top
        if max(hy, hz) < 0.42:
            self.box(centre, (hl, hy, hz), fr, tex=side, faces={'up': top, 'down': bottom}, skip=skip, emit=emit)
            return
        parts = [(hl, hy, strip * hz, top, bottom), (hl - 0.01, 0.42 * hy, hz, side, side),
                 (hl - 0.02, 0.8 * hy, 0.8 * hz, side, side)]
        for (l, y, z, t, b) in parts:
            self.box(centre, (l, y, z), fr, tex=side, faces={'up': t, 'down': b}, skip=skip, emit=emit)

    def tube(self, pts, radii, up, tex=None, flat=1.0, wide=1.0, emit=None, ends=False, strip=0.42):
        """Tube le long d'une ligne brisée ; tex(i) -> (dessus, côtés, dessous)."""
        pts = [np.asarray(p, float) for p in pts]
        n = len(pts)
        fr = None
        for i in range(n - 1):
            d = pts[i + 1] - pts[i]
            ln = np.linalg.norm(d)
            rho = (radii[i] + radii[i + 1]) / 2
            bend = 0.0
            for j in (i - 1, i + 1):
                if 0 <= j < n - 1:
                    dj = pts[j + 1] - pts[j]
                    cs = np.dot(d, dj) / (ln * np.linalg.norm(dj))
                    bend = max(bend, math.acos(max(-1.0, min(1.0, cs))))
            ext = rho * max(flat, wide) * math.tan(bend / 2) + 0.03
            fr = frame(d, up(i) if callable(up) else up)
            t, s, b = tex(i) if tex else ('base', 'base', None)
            self.section((pts[i] + pts[i + 1]) / 2, fr, ln / 2 + ext, rho * flat, rho * wide, t, s, b,
                         emit=emit(i) if emit else 0, ends=ends and i == n - 2, strip=strip)
        return fr

    def coil(self, F, r_end, W, c, turns, lift=0.0, seg=1.6, flat=0.9, wide=1.05, sx=1, top='spots', side='base',
             bottom=None):
        """Tube enroulé en spirale logarithmique (plan local XZ, axe local Y) ; se termine en theta = 0.
        W = croissance par tour, c = rayon du tube / rayon de la spirale, lift = hauteur du centre."""
        k = math.log(W) / (2 * math.pi)
        th0 = -turns * 2 * math.pi
        ths = [0.0]
        while ths[-1] > th0:
            r = r_end * math.exp(k * ths[-1])
            ths.append(max(th0, ths[-1] - min(math.radians(50), seg / max(r, 0.05))))
        ths.reverse()
        rs = [r_end * math.exp(k * t) for t in ths]
        pts = [F @ np.array([sx * r * math.cos(t), lift * (1 - r / r_end), r * math.sin(t)]) for t, r in zip(ths, rs)]
        axis = F @ np.array([0.0, 1.0, 0.0])
        self.tube(pts, [c * r for r in rs], axis, tex=lambda i: (top, side, bottom), flat=flat, wide=wide, strip=0.52)
        return pts[-1], unit(pts[-1] - pts[-2]), c * r_end

    def spire(self, base, r, h, n, q_r=0.72, q_h=0.82, tilt=17.0, bands=(), lean=-0.18, step=0.8, first=0.55,
              tex='base', band_tex='band'):
        """Spire de tours inclinés et bombés (sillon sombre entre deux tours). Renvoie (pointe, inclinaison)."""
        base = np.asarray(base, float)
        y, off = 0.0, 0.0
        t = np.eye(3)
        for k in range(n):
            t = rx(-tilt * (first if k == 0 else 1.0))
            c = base + np.array([0.0, y + h / 2, off])
            for dy, fh, rr, tx in ((-0.37, 0.26, r * 0.80, 'ridge'), (-0.05, 0.42, r, band_tex if k in bands else tex),
                                   (0.33, 0.34, r * 0.91, tex)):
                self.disc(c + t @ np.array([0, dy * h, 0]), rr, h * fh + 0.02, rot=t, tex=tx, twist=k * 11.0,
                          top_tex='plain', bottom=False)
            y += h * step
            off += lean
            r *= q_r
            h *= q_h
        return base + np.array([0.0, y + h * 0.15, off]), t

    def button(self, apex, rot, r=0.55, tex='button', emit=0):
        self.disc(apex + rot @ np.array([0, 0.35, 0]), r, 0.75, rot=rot, tex=tex, emit=emit)
        self.disc(apex + rot @ np.array([0, 0.85, 0]), r * 0.6, 0.35, rot=rot, tex=tex, emit=emit)

    def aperture(self, c, F, ax, ay, lip=0.5, lip_d=0.5, inner='inner', emit=0, neck=1.8, rings=(), lip_tex='light',
                 n=14):
        """Ouverture ovale. F : repère (X largeur, Y hauteur, Z normale sortante) ; c : avant du rebord.
        rings : rebords supplémentaires (ex, ey, dz, épaisseur, profondeur, texture)."""
        c = np.asarray(c, float)

        def at(v):
            return c + F @ np.asarray(v, float)

        if neck:
            nf = -lip_d * 0.85
            self.box(at((0, 0, nf - neck / 2)), (ax + lip * 0.55, ay * 0.62 + lip * 0.4, neck / 2), F, tex='base',
                     faces={'up': 'plain', 'down': 'shade'})
            self.box(at((0, 0, nf - neck / 2 - 0.01)), (ax * 0.62 + lip * 0.4, ay + lip * 0.55, neck / 2), F,
                     tex='base', faces={'up': 'plain', 'down': 'shade'})
        for (ex, ey, dz, tw, td, tex) in [(ax, ay, 0.0, lip, lip_d, lip_tex)] + list(rings):
            pts = [np.array([(ex + tw / 2) * math.cos(2 * math.pi * i / n), (ey + tw / 2) * math.sin(2 * math.pi * i / n)])
                   for i in range(n)]
            for i in range(n):
                a0, a1 = pts[i], pts[(i + 1) % n]
                d = a1 - a0
                mid = (a0 + a1) / 2
                self.box(at((mid[0], mid[1], dz - td / 2)), (np.linalg.norm(d) / 2 + tw * 0.22, tw / 2, td / 2),
                         F @ rz(math.degrees(math.atan2(d[1], d[0]))), tex=tex)
        zin = -lip_d * 0.6
        for j, (fx, fy) in enumerate(((1.02, 0.66), (0.66, 1.02), (0.84, 0.84))):
            self.box(at((0, 0, zin - 0.3 - j * 0.012)), (ax * fx, ay * fy, 0.3), F, tex=None, faces={'south': inner},
                     emit=emit)

    def spike(self, p, d, ln, r0, tex='base', tip='acc1', emit=0):
        d = unit(d)
        fr = frame(d, [0, 1, 0] if abs(d[1]) < 0.9 else [0, 0, 1])
        self.box(p + d * ln * 0.3, (ln * 0.34, r0, r0), fr @ rx(45), tex=tex)
        self.box(p + d * ln * 0.75, (ln * 0.27, r0 * 0.55, r0 * 0.55), fr @ rx(45), tex=tip, emit=emit)

    def recentre(self):
        """Centre la boîte englobante du modèle sur (8, 8, 8)."""
        pts = np.concatenate([corners(e) for e in self.els])
        off = 8.0 - (pts.min(0) + pts.max(0)) / 2
        for e in self.els:
            e['from'] = r3(np.array(e['from']) + off)
            e['to'] = r3(np.array(e['to']) + off)
            if 'rotation' in e:
                e['rotation']['origin'] = r3(np.array(e['rotation']['origin']) + off)
            for v in e['from'] + e['to']:
                assert -16 <= v <= 32, e
        return pts.max(0) - pts.min(0)


def front_free(ang, gap):
    """Vrai si l'angle (degrés, 90 = +Z) est loin de l'ouverture."""
    return abs(((ang - 90 + 180) % 360) - 180) >= gap


# --- formes de coquillage --------------------------------------------------------------------
def cone_shell(m, p):
    """Coquillage à spire : corps arrondi, tours inclinés, ouverture sur le côté (+Z)."""
    Rb, yb, top = p['Rb'], p['yb'], p['top']

    def body_r(y):
        if y <= yb:
            return Rb * math.sqrt(max(0.0, 1 - ((yb - y) / yb * 0.9) ** 2))
        t = (y - yb) / (top - yb + 1.6)
        return Rb * math.sqrt(max(0.0, 1 - t * t))

    fr = (0, .07, .16, .265, .377, .5, .622, .745, .867, 1)
    ys = [top * f for f in fr]
    m.lathe([(ys[i], ys[i + 1], body_r((ys[i] + ys[i + 1]) / 2)) for i in range(len(ys) - 1)],
            tex=lambda i, y: 'band' if i == p.get('body_band') else 'base')
    apex, t = m.spire((0, top - 0.5, 0), p['w_r'], p['w_h'], p['whorls'], p['q_r'], p['q_h'], p['tilt'], p['bands'])
    m.button(apex, t, tex=p.get('button_tex', 'button'), emit=p.get('button_emit', 0))
    ax, ay = p['ap']
    rings = []
    if p.get('trumpet'):
        rings += [(ax * 1.25, ay * 1.2, 0.55, 0.42, 0.5, 'light'), (ax * 1.55, ay * 1.45, 1.05, 0.4, 0.45, 'acc1'),
                  (ax * 1.85, ay * 1.7, 1.45, 0.35, 0.35, 'light')]
    if p.get('nozzle'):
        rings += [(ax * 0.92, ay * 0.92, 0.5, 0.5, 0.7, 'acc1'), (ax * 0.80, ay * 0.80, 1.0, 0.4, 0.5, 'acc2'),
                  (ax * 0.70, ay * 0.70, 1.4, 0.3, 0.4, 'acc1')]
    m.aperture((0, p['ap_y'], Rb * 1.085 + 0.6), np.eye(3), ax, ay, p.get('lip', 0.55), p.get('lip_d', 0.55),
               inner=p.get('inner_tex', 'inner'), emit=p.get('inner_emit', 0), rings=rings)
    if p.get('fins'):     # Jet : ailerons de part et d'autre de la tuyère
        for s in (-1, 1):
            m.box((s * (Rb * 0.9 + 0.6), p['ap_y'] - 0.4, Rb * 0.5), (0.9, 1.3, 0.18), ry(s * 70) @ rz(s * 15),
                  tex='acc1', faces={'north': 'acc2'})


def nautilus(m, p):
    """Breath Dial : enroulé à plat, spirale visible sur les côtés (axe X), ouverture en haut vers l'avant."""
    F = rz(90)
    end, t, rho = m.coil(F, r_end=4.3, W=2.6, c=0.5, turns=2.4, seg=1.7, flat=0.95, wide=1.0, top='spots',
                         side='base', bottom='spots')
    radial = unit(end - t * np.dot(end, t))
    Fa = np.column_stack([np.cross(radial, t), radial, t])
    m.aperture(end + t * 0.12, Fa, rho * 0.95 * 0.86, rho * 0.86, lip=0.42, lip_d=0.4, neck=0, inner='inner')
    m.disc((0, 0, 0), 0.8, 1.5, rot=F, tex='button')          # ombilic : le bouton du Dial


def low_coil(m, p):
    """Impact Dial : enroulé bas, spirale vue de dessus, pois noirs, point noir au centre, ouverture vers +Z."""
    lift = 2.3
    end, t, rho = m.coil(np.eye(3), r_end=4.0, W=1.8, c=0.30, turns=3.1, lift=lift, seg=1.45, flat=0.95, wide=1.08,
                         sx=-1, top='spots', side='base', bottom='shade')
    m.lathe([(-0.9, -0.2, 2.7), (-0.2, 0.5, 2.3), (0.5, 1.2, 1.7), (1.2, 1.8, 1.0)], tex='base')
    m.disc((0, 2.05, 0), 0.8, 0.4, tex='dark')                  # le bouton noir au centre
    Fa = np.column_stack([np.cross([0, 1, 0], t), [0, 1, 0], t])
    Fa[:, 1] = unit(np.cross(t, Fa[:, 0]))
    m.aperture(end + t * 0.12, Fa, rho * 1.08 * 0.86, rho * 0.95 * 0.86, lip=0.42, lip_d=0.4, neck=0, inner='inner')


def murex(m, p):
    """Reject Dial : murex sombre, rangées d'épines rouges, long bec."""
    def r_of(y):
        return 2.9 * math.sqrt(max(0.0, 1 - (y / 3.0) ** 2)) + 0.25
    ys = np.linspace(-2.7, 2.6, 9)
    m.lathe([(ys[i], ys[i + 1], r_of((ys[i] + ys[i + 1]) / 2)) for i in range(8)])
    apex, t = m.spire((0, 2.1, 0), 2.1, 1.6, 3, 0.7, 0.85, 10, bands=(1,), lean=-0.1)
    m.button(apex, t, tex='button')
    canal = [(0, -2.4, 0.3), (0, -4.0, 0.55), (0, -5.5, 0.95), (0, -6.8, 1.5)]
    m.tube(canal, [0.9, 0.72, 0.52, 0.32], [0, 0, 1], ends=True)
    for phi in (30, 150, 270):
        v = np.array([math.cos(math.radians(phi)), 0, math.sin(math.radians(phi))])
        m.box(v * (r_of(0) * 0.95), (2.4, 0.42, 0.42), frame([0, 1, 0], v) @ rx(45), tex='ridge')
        for (y, ln) in ((-1.7, 1.6), (-0.3, 2.3), (1.1, 2.0), (2.9, 1.2)):
            rr = r_of(y) if y < 2.6 else 1.6
            m.spike(np.array([0, y, 0]) + v * rr * 0.9, v + np.array([0, 0.45, 0]), ln, 0.42)
        m.spike(np.array([0, -4.3, 0.6]) + v * 0.5, v + np.array([0, 0.2, 0]), 1.2, 0.28)
    m.aperture((0, 0.1, r_of(0) * 1.085 + 0.5), np.eye(3), 1.15, 1.75, inner='inner', emit=6)


def spider_conch(m, p):
    """Flame Dial : conque araignée, rebord en aile dont les doigts recourbés sont des flammes."""
    def r_of(y):
        if y > 1.0:
            return 3.3 * math.sqrt(max(0.0, 1 - ((y - 1.0) / 1.9) ** 2))
        return 1.0 + 2.3 * (y + 3.2) / 4.2
    ys = np.linspace(-3.2, 2.5, 9)
    m.lathe([(ys[i], ys[i + 1], r_of((ys[i] + ys[i + 1]) / 2)) for i in range(8)])
    apex, t = m.spire((0, 2.0, 0), 2.3, 1.7, 3, 0.7, 0.85, 12, bands=(0, 2))
    m.button(apex, t, tex='button')
    zf = 3.3 * 1.085 + 0.5
    m.aperture((0, -0.4, zf), np.eye(3), 0.85, 2.3, inner='glow', emit=11)
    # aile du rebord en éventail, balayée vers l'arrière
    pr = ry(25)
    root = np.array([1.2, -0.5, zf - 0.55])
    fan = [(-55, 2.3), (-28, 2.7), (0, 2.9), (28, 2.7), (55, 2.2)]
    for k, (ang, ln) in enumerate(fan):
        d = pr @ np.array([math.cos(math.radians(ang)), math.sin(math.radians(ang)), 0.0])
        m.box(root + d * ln * 0.5, (ln / 2, 0.85, 0.24 + 0.01 * k), pr @ rz(ang), tex='base', faces={'south': 'light'})
    # doigts de la conque = langues de feu (orange -> jaune, lumineuses au bout)
    for k, (ang, ln) in enumerate(fan):
        d = pr @ np.array([math.cos(math.radians(ang)), math.sin(math.radians(ang)), 0.0])
        cur = root + d * (ln - 0.3)
        pts = [cur]
        for l in (1.5, 1.3, 1.1):
            d = unit(d + np.array([0, 0.55, 0]))
            cur = cur + d * l * (0.85 + 0.1 * (2 - abs(k - 2)))
            pts.append(cur)
        m.tube(pts, [0.72, 0.56, 0.38, 0.16], pr @ np.array([0, 0, 1.0]), ends=True,
               tex=lambda i: [('base', 'base', None), ('acc2', 'acc2', None), ('acc1', 'acc1', None)][i],
               emit=lambda i: (0, 9, 15)[i])
    m.tube([(0.2, -3.0, 1.4), (0.5, -4.4, 2.2), (1.3, -5.3, 2.9)], [0.65, 0.45, 0.16], [0, 0, 1], ends=True,
           tex=lambda i: [('base', 'base', None), ('acc2', 'acc2', None)][i], emit=lambda i: (0, 9)[i])

def top_shell(m, p):
    """Axe Dial : toupie conique, arête tranchante comme une lame autour de la base."""
    y, r = -2.4, 4.3
    for k in range(5):
        h = 1.55 * (0.9 ** k)
        for (f0, f1, rr, tx) in ((0.0, 0.55, r, 'band' if k == 2 else 'base'), (0.55, 0.85, r * 0.93, 'base'),
                                 (0.85, 1.0, r * 0.84, 'ridge')):
            m.disc((0, y + h * (f0 + f1) / 2, 0), rr, h * (f1 - f0) + 0.02, tex=tx, twist=k * 9, bottom=k == 0,
                   top_tex='plain', bottom_tex='shade')
        y += h * 0.98
        r *= 0.76
    m.button(np.array([0, y - 0.2, 0]), np.eye(3), tex='button')
    n = 16
    for i in range(n):                  # arête fine autour de la base
        ang = i * 360 / n + 360 / n / 2
        if not front_free(ang, 30):
            continue
        v = np.array([math.cos(math.radians(ang)), 0, math.sin(math.radians(ang))])
        rm = 4.55
        m.box(v * rm + np.array([0, -2.25, 0]), (0.75, 0.12, math.pi * rm / n + 0.12), ry(-ang), tex='acc1')
    # tranchant de hache dressé sur le flanc (+X) : éventail plat, fil clair
    root = np.array([3.1, -0.6, 0.0])
    fan = [(-58, 2.6), (-30, 3.3), (0, 3.6), (30, 3.3), (58, 2.6)]
    for k, (ang, ln) in enumerate(fan):
        d = np.array([math.cos(math.radians(ang)), math.sin(math.radians(ang)), 0.0])
        m.box(root + d * ln * 0.5, (ln / 2, 0.85, 0.2 + 0.01 * k), rz(ang), tex='acc2')
    for k in range(len(fan) - 1):
        (a0, l0), (a1, l1) = fan[k], fan[k + 1]
        p0 = root + np.array([math.cos(math.radians(a0)), math.sin(math.radians(a0)), 0]) * (l0 + 0.1)
        p1 = root + np.array([math.cos(math.radians(a1)), math.sin(math.radians(a1)), 0]) * (l1 + 0.1)
        d = p1 - p0
        m.box((p0 + p1) / 2, (np.linalg.norm(d) / 2 + 0.25, 0.32, 0.12), rz(math.degrees(math.atan2(d[1], d[0]))),
              tex='acc1')
    m.box(root + np.array([-0.3, 0, 0]), (0.7, 1.4, 0.45), tex='ridge')
    m.aperture((0, -1.4, 4.3 * 1.085 + 0.45), rx(28), 1.7, 1.25, inner='inner')

def moon_snail(m, p):
    """Lamp Dial : coquillage rond et lisse, grande ouverture lumineuse."""
    def r_of(y):
        return 4.3 * math.sqrt(max(0.0, 1 - ((y + 0.2) / 4.1) ** 2)) + 0.1
    ys = np.linspace(-3.9, 3.5, 12)
    m.lathe([(ys[i], ys[i + 1], r_of((ys[i] + ys[i + 1]) / 2)) for i in range(11)],
            tex=lambda i, y: 'band' if i == 9 else 'base')
    apex, t = m.spire((0, 3.0, -0.3), 1.9, 1.1, 2, 0.65, 0.85, 10)
    m.button(apex, t, tex='glow', emit=15)
    m.aperture((0, -0.7, 4.4 * 1.085 + 0.55), np.eye(3), 2.0, 2.5, lip=0.6, lip_d=0.6, inner='glow', emit=15)
    m.disc((-2.6, -1.0, 3.2), 0.9, 0.5, rot=rx(90) @ ry(10), tex='button')


def bubble(m, p):
    """Milky Dial : coquillage en œuf, longue ouverture, nuages qui en sortent."""
    def r_of(y):
        return 3.3 * math.sqrt(max(0.0, 1 - (y / 5.3) ** 2)) * (1 - 0.05 * y / 5)
    ys = np.linspace(-5.0, 5.0, 14)
    m.lathe([(ys[i], ys[i + 1], r_of((ys[i] + ys[i + 1]) / 2)) for i in range(13)],
            tex=lambda i, y: 'band' if i in (4, 9) else 'base')
    m.disc((0, 4.95, 0), 0.75, 0.3, tex='ridge')
    m.aperture((0, -0.6, 3.45 * 1.085 + 0.4), np.eye(3), 0.95, 3.6, lip=0.45, lip_d=0.5, inner='inner')
    rnd = random.Random('milky')
    zf = 3.45 * 1.085 + 0.4
    for (dx, dy, dz, s) in ((0.0, -2.2, 1.1, 1.35), (-1.3, -1.4, 0.7, 1.05), (1.2, -1.6, 0.8, 1.0), (0.3, -0.6, 1.4, 0.95),
                            (-0.8, 0.5, 1.1, 0.8), (0.9, 1.3, 0.9, 0.75), (-0.2, 2.2, 0.7, 0.65), (1.6, -3.0, 0.4, 0.75),
                            (-1.5, -3.2, 0.5, 0.7)):
        m.box((dx, dy, zf + dz), (s, s * 0.82, s * 0.9), ry(rnd.uniform(-25, 25)) @ rx(rnd.uniform(-15, 15)), tex='acc1',
              faces={'down': 'acc2', 'north': 'acc2'})


def cowrie(m, p):
    """Heat Dial : porcelaine bombée (dôme vers l'arrière), fente brûlante dentée vers l'avant."""
    R = rx(90)                          # axe local Y des tranches -> +Z
    n, dz = 12, 0.42
    for i in range(n):
        dm = i * dz + dz / 2
        sc = math.sqrt(max(0.04, 1 - (dm / 5.1) ** 2))
        m.disc((0, 0, 1.4 - dm), 3.4 * sc, dz + 0.02, rot=R, az=5.0 * sc, tex='band' if i in (3, 7) else 'spots',
               top=False, bottom_tex='spots')
    m.disc((0, 0, 1.62), 3.25, 0.44, rot=R, az=4.85, tex='light', top_tex='light', bottom=False)
    m.disc((0, 0, 1.86), 2.5, 0.12, rot=R, az=4.3, tex='light', top_tex='light', bottom=False)
    m.box((0, 0, 1.94), (0.62, 4.0, 0.06), tex=None, faces={'south': 'dark'})
    m.box((0, 0, 1.99), (0.3, 3.8, 0.06), tex=None, faces={'south': 'glow'}, emit=13)
    for y in np.arange(-3.4, 3.5, 0.85):
        for sd in (-1, 1):
            m.box((sd * 0.62, y, 2.0), (0.3, 0.17, 0.12), tex='button')

def helmet(m, p):
    """Eisen Dial : casque lourd, bouclier de fer devant, fente dentée, cerclages rivetés, tubercules."""
    def r_of(y):
        if y > 1.4:
            return 3.9 * math.sqrt(max(0.0, 1 - ((y - 1.4) / 1.6) ** 2)) + 0.2
        return 1.3 + 2.6 * (y + 4.6) / 6.0
    ys = np.linspace(-4.6, 2.9, 12)
    m.lathe([(ys[i], ys[i + 1], r_of((ys[i] + ys[i + 1]) / 2)) for i in range(11)])
    apex, t = m.spire((0, 2.5, 0), 2.2, 0.9, 2, 0.65, 0.85, 6)
    m.disc(apex + np.array([0, -0.05, 0]), 0.95, 0.3, tex='acc1')
    m.button(apex, t, tex='button')
    # bouclier plat et incliné (suit le profil du corps), contour en triangle arrondi
    top_p = np.array([0, 1.6, r_of(1.6) + 0.35])
    bot_p = np.array([0, -4.2, r_of(-4.2) + 0.35])
    u = top_p - bot_p
    pr = rx(math.degrees(math.atan2(u[2], u[1])))
    pc = (top_p + bot_p) / 2
    half = np.linalg.norm(u) / 2
    for j, (s0, s1, w) in enumerate(((0.55, 1.0, 3.6), (0.05, 0.6, 3.3), (-0.5, 0.1, 2.6), (-1.0, -0.45, 1.6))):
        sm = (s0 + s1) / 2 * half
        m.box(pc + pr @ np.array([0, sm, -j * 0.012]), (w, (s1 - s0) / 2 * half, 0.4), pr, tex='base',
              faces={'south': 'light'})
    m.box(pc + pr @ np.array([0.5, -0.15 * half, 0.37]), (0.36, 0.72 * half, 0.06), pr, tex=None, faces={'south': 'inner'})
    for sv in np.linspace(-0.75, 0.6, 6):
        m.box(pc + pr @ np.array([1.25, sv * half, 0.42]), (0.26, 0.22, 0.14), pr, tex='acc2')
        m.box(pc + pr @ np.array([-0.3, sv * half + 0.4, 0.42]), (0.2, 0.18, 0.12), pr, tex='acc2')
    for k in range(9):
        ang = k * 40
        if not front_free(ang, 40):
            continue
        v = np.array([math.cos(math.radians(ang)), 0, math.sin(math.radians(ang))])
        m.box(v * r_of(1.5) * 0.98 + np.array([0, 1.5, 0]), (0.6, 0.55, 0.6), ry(-ang), tex='acc1', faces={'up': 'acc2'})
    for y in (-0.5, -2.8):
        rr = r_of(y) + 0.15
        m.disc((0, y, 0), rr, 0.5, tex='acc1', twist=22.5)
        for k in range(8):
            ang = k * 45 + 22.5
            if not front_free(ang, 35):
                continue
            v = np.array([math.cos(math.radians(ang)), 0, math.sin(math.radians(ang))])
            m.box(np.array([0, y, 0]) + v * (rr * 1.04 + 0.05), (0.22, 0.22, 0.22), ry(-ang), tex='acc2')


CONE = dict(Rb=3.7, yb=2.9, top=4.9, whorls=4, w_r=2.95, w_h=2.5, q_r=0.72, q_h=0.82, tilt=17.0, ap=(1.45, 2.0),
            ap_y=2.75, bands=())

DIALS = {
    'dial_vide': dict(shape=cone_shell, pal=dict(base='e6dbc0', light='f6efdd', ridge='b0a58b', band='c7b38c',
                                                 inner='6e5248', button='f8f3e6', shade='cfc3a6')),
    'breath_dial': dict(shape=nautilus, pal=dict(base='b7acdc', light='d7d0f0', ridge='8c80b8', band='a397d0',
                                                 inner='463a6c', button='f1ecdb', shade='998dc4', spot='f4eed6')),
    'impact_dial': dict(shape=low_coil, pal=dict(base='eaa58a', light='f7c6b0', ridge='b87862', band='d68f74',
                                                 inner='4e2a20', button='2a2224', shade='c98b73', spot='241d1f',
                                                 dark='241d1f')),
    'jet_dial': dict(shape=cone_shell, pal=dict(base='3d7be0', light='8db9f7', ridge='27519e', band='f4f8ff',
                                                inner='142140', button='e2ecf8', acc1='c4ccd6', acc2='8a96a6'),
                     Rb=3.0, yb=2.1, top=3.9, whorls=6, w_r=2.6, w_h=2.1, q_r=0.82, q_h=0.86, tilt=12, ap=(1.15, 1.5),
                     ap_y=1.9, bands=(1, 3, 5), body_band=6, nozzle=True, fins=True),
    'reject_dial': dict(shape=murex, pal=dict(base='3a2a32', light='5d4f57', ridge='1f171b', band='b8213a',
                                              inner='c8283c', button='d22c44', acc1='c42a40', acc2='6e1422')),
    'flame_dial': dict(shape=spider_conch, pal=dict(base='ff7a2a', light='ffb47a', ridge='c4561a', band='ffd23a',
                                                    inner='6e1a08', button='ffd23a', glow='ffc23c', acc1='ffe46a',
                                                    acc2='ff9a1a')),
    'axe_dial': dict(shape=top_shell, pal=dict(base='94e2b4', light='c6f4da', ridge='5f9e7a', band='4fa87a',
                                               inner='173a2b', button='e4fff0', acc1='eafff4', acc2='6fcf9f')),
    'lamp_dial': dict(shape=moon_snail, pal=dict(base='fff09a', light='fffbe0', ridge='cfc27a', band='ffe14d',
                                                 inner='fffbe8', button='fffbd0', glow='fffff0')),
    'tone_dial': dict(shape=cone_shell, pal=dict(base='d39bff', light='eed6ff', ridge='9d6fc8', band='7a3fc0',
                                                 inner='3a1d63', button='f4e8ff', acc1='c18cf0'),
                      whorls=5, w_r=2.75, w_h=2.0, q_r=0.74, q_h=0.84, bands=(1, 3), trumpet=True),
    'milky_dial': dict(shape=bubble, pal=dict(base='a9c3ee', light='d3e2fa', ridge='7790c0', band='8aa6dc',
                                              inner='3e4f7a', button='ffffff', acc1='ffffff', acc2='e4ebf8')),
    'heat_dial': dict(shape=cowrie, pal=dict(base='ff9a7a', light='ffd5c6', ridge='c8705a', band='d9442a',
                                             inner='7a1a0e', button='fff0e8', glow='ff6a30', dark='4a120a',
                                             spot='b8321c')),
    'eisen_dial': dict(shape=helmet, pal=dict(base='b6c2ce', light='d9e1e9', ridge='8b96a2', band='4e5a67',
                                              inner='24262c', button='6e7781', acc1='59636e', acc2='a7b2be')),
}

# Positions d'affichage. 3e personne : repère de la main = X vers l'extérieur, Y vers l'avant, Z vers le haut.
# La main gauche est mise en miroir par le jeu : mêmes valeurs que la main droite.
DISPLAY = {
    'thirdperson_righthand': {'rotation': [-90, 0, 180], 'translation': [0, 1.5, 2.5], 'scale': [0.42, 0.42, 0.42]},
    'firstperson_righthand': {'rotation': [-15, -150, 0], 'translation': [1.5, 4.0, -1.0], 'scale': [0.42, 0.42, 0.42]},
    'ground': {'rotation': [0, 0, 0], 'translation': [0, 2, 0], 'scale': [0.4, 0.4, 0.4]},
    'fixed': {'rotation': [0, 180, -35], 'translation': [0, 0, 0], 'scale': [0.95, 0.95, 0.95]},
    'head': {'rotation': [0, 180, 0], 'translation': [0, 13, 0], 'scale': [0.6, 0.6, 0.6]},
    'gui': {'rotation': [20, 200, -35], 'translation': [0, 0, 0], 'scale': [0.72, 0.72, 0.72]},
}
# Face montrée dans un cadre (et pour l'icône) : la spirale pour les Dials enroulés, le dôme pour la porcelaine.
FIXED = {
    'breath_dial': [0, 90, 15],
    'impact_dial': [-90, 0, 0],
    'heat_dial': [0, 0, -30],
}


# 1re personne : l'Impact Dial est penché vers le joueur pour montrer sa spirale à pois.
FIRST_PERSON = {
    'impact_dial': [45, -150, 0],
}


def display_for(name):
    d = {k: dict(v) for k, v in DISPLAY.items()}
    if name in FIXED:
        d['fixed']['rotation'] = FIXED[name]
    if name in FIRST_PERSON:
        d['firstperson_righthand']['rotation'] = FIRST_PERSON[name]
    d['thirdperson_lefthand'] = dict(d['thirdperson_righthand'])
    d['firstperson_lefthand'] = dict(d['firstperson_righthand'])
    return d


def build(name, spec):
    p = dict(CONE)
    p.update(spec)
    m = Model()
    p['shape'](m, p)
    size = m.recentre()
    return m, size


def write(name, spec):
    m, size = build(name, spec)
    model = {
        'credit': 'Minepiece - tools/dials/make_dial_models.py',
        'textures': {'0': 'minepiece:item/dial/%s_3d' % name, 'particle': 'minepiece:item/%s' % name},
        'elements': m.els,
        'display': display_for(name),
    }
    md = os.path.join(ASSETS, 'models', 'item', 'dial')
    td = os.path.join(ASSETS, 'textures', 'item', 'dial')
    os.makedirs(md, exist_ok=True)
    os.makedirs(td, exist_ok=True)
    with open(os.path.join(md, name + '_3d.json'), 'w') as f:
        json.dump(model, f, separators=(',', ':'))
        f.write('\n')
    item = {'model': {'type': 'minecraft:select', 'property': 'minecraft:display_context',
                      'cases': [{'when': 'gui', 'model': {'type': 'minecraft:model', 'model': 'minepiece:item/%s' % name}}],
                      'fallback': {'type': 'minecraft:model', 'model': 'minepiece:item/dial/%s_3d' % name}}}
    with open(os.path.join(ASSETS, 'items', name + '.json'), 'w') as f:
        json.dump(item, f, indent=1)
        f.write('\n')
    pal = dict(spec['pal'])
    for k in CELLS:
        pal.setdefault(k, pal['base'])
    pal.setdefault('plain', pal['base'])
    make_texture(pal, name).save(os.path.join(td, name + '_3d.png'))
    return len(m.els), size


if __name__ == '__main__':
    only = sys.argv[1:]
    for n, s in DIALS.items():
        if only and n not in only:
            continue
        cnt, size = write(n, s)
        print('%-12s %3d pavés  taille %s' % (n, cnt, ' x '.join('%.1f' % v for v in size)))
