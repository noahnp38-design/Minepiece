#!/usr/bin/env python3
"""Icônes 2D (32x32) des Dials, dessinées à partir de leurs modèles 3D.

Chaque modèle models/item/dial/<id>_3d.json est rendu de trois quarts en grand (z-buffer),
réduit à 32x32 en gardant les pixels couverts à moitié, puis cerné d'un contour sombre
de la couleur voisine, comme une icône dessinée à la main.

Usage : python3 tools/dials/make_dial_icons.py [id ...]
        PREVIEW=planche.png python3 tools/dials/make_dial_icons.py   (planche agrandie, rien n'est écrit)
"""
import json
import math
import os
import sys

import numpy as np
from PIL import Image

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), '..', '..'))
ASSETS = os.path.join(ROOT, 'src', 'client', 'resources', 'assets', 'minepiece')

IDS = ['dial_vide', 'breath_dial', 'jet_dial', 'impact_dial', 'reject_dial', 'flame_dial', 'axe_dial', 'lamp_dial',
       'tone_dial', 'milky_dial', 'heat_dial', 'eisen_dial']

# Vue de chaque icône : (lacet, tangage, roulis) en degrés. Le roulis négatif penche la pointe vers la droite.
VIEW = {
    'dial_vide': (-30, 12, -35),
    'breath_dial': (-90, 8, 10),
    'jet_dial': (-30, 12, -40),
    'impact_dial': (0, 62, -20),
    'reject_dial': (-30, 10, -35),
    'flame_dial': (-20, 10, -20),
    'axe_dial': (-25, 18, -25),
    'lamp_dial': (-25, 12, -25),
    'tone_dial': (-30, 12, -35),
    'milky_dial': (20, 15, -20),
    'heat_dial': (-20, 55, -35),
    'eisen_dial': (15, 5, -15),
}

SS = 10          # sur-échantillonnage
SIZE = 32
FILL = 28        # taille max de l'objet dans l'icône, en pixels
COLORS = {"milky_dial": 11, "eisen_dial": 10}      # nombre de couleurs par icône (8 par défaut)


def rx(a):
    a = math.radians(a)
    return np.array([[1, 0, 0], [0, math.cos(a), -math.sin(a)], [0, math.sin(a), math.cos(a)]])


def ry(a):
    a = math.radians(a)
    return np.array([[math.cos(a), 0, math.sin(a)], [0, 1, 0], [-math.sin(a), 0, math.cos(a)]])


def rz(a):
    a = math.radians(a)
    return np.array([[math.cos(a), -math.sin(a), 0], [math.sin(a), math.cos(a), 0], [0, 0, 1]])


FACES = {
    'north': ((0, 0, -1), lambda a, b: [(b[0], b[1], a[2]), (a[0], b[1], a[2]), (b[0], a[1], a[2]), (a[0], a[1], a[2])]),
    'south': ((0, 0, 1), lambda a, b: [(a[0], b[1], b[2]), (b[0], b[1], b[2]), (a[0], a[1], b[2]), (b[0], a[1], b[2])]),
    'east': ((1, 0, 0), lambda a, b: [(b[0], b[1], b[2]), (b[0], b[1], a[2]), (b[0], a[1], b[2]), (b[0], a[1], a[2])]),
    'west': ((-1, 0, 0), lambda a, b: [(a[0], b[1], a[2]), (a[0], b[1], b[2]), (a[0], a[1], a[2]), (a[0], a[1], b[2])]),
    'up': ((0, 1, 0), lambda a, b: [(a[0], b[1], a[2]), (b[0], b[1], a[2]), (a[0], b[1], b[2]), (b[0], b[1], b[2])]),
    'down': ((0, -1, 0), lambda a, b: [(a[0], a[1], b[2]), (b[0], a[1], b[2]), (a[0], a[1], a[2]), (b[0], a[1], a[2])]),
}


def element_rotation(el):
    r = el.get('rotation')
    if not r:
        return np.eye(3), np.zeros(3)
    if 'axis' in r:
        m = {'x': rx, 'y': ry, 'z': rz}[r['axis']](r['angle'])
    else:
        m = rz(r.get('z', 0)) @ ry(r.get('y', 0)) @ rx(r.get('x', 0))
    return m, np.array(r['origin'], float)


def samples(model, view):
    """Points échantillonnés sur toutes les faces visibles : (position vue, couleur RGB éclairée)."""
    tex = np.array(Image.open(os.path.join(ASSETS, 'textures', model['textures']['0'].split(':')[1] + '.png'))
                   .convert('RGBA')).astype(float)
    th, tw = tex.shape[:2]
    light = np.array([-0.45, 0.75, 0.5])
    light /= np.linalg.norm(light)
    pts, cols = [], []
    for el in model['elements']:
        a, b = np.array(el['from'], float), np.array(el['to'], float)
        m, o = element_rotation(el)
        emit = el.get('light_emission', 0)
        for f, fc in el['faces'].items():
            nrm, corners = FACES[f]
            n = view @ m @ np.array(nrm, float)
            if n[2] <= 0.02:
                continue
            shade = 1.05 if emit >= 10 else 0.5 + 0.55 * max(0.0, float(n @ light)) + 0.08 * n[2]
            c = np.array(corners(a, b), float)
            span = max(np.linalg.norm(c[1] - c[0]), np.linalg.norm(c[2] - c[0]))
            st = int(max(6, span * 26))
            u, v = np.meshgrid(np.linspace(0, 1, st), np.linspace(0, 1, st))
            u, v = u.ravel(), v.ravel()
            top = c[0] + (c[1] - c[0]) * u[:, None]
            bot = c[2] + (c[3] - c[2]) * u[:, None]
            p = top + (bot - top) * v[:, None]
            p = (m @ (p - o).T).T + o
            u0, v0, u1, v1 = fc['uv']
            tu = np.clip(((u0 + (u1 - u0) * np.minimum(u, 0.999)) * tw / 16).astype(int), 0, tw - 1)
            tv = np.clip(((v0 + (v1 - v0) * np.minimum(v, 0.999)) * th / 16).astype(int), 0, th - 1)
            pts.append((view @ (p - 8).T).T)
            cols.append(np.minimum(tex[tv, tu, :3] * shade, 255))
    return np.concatenate(pts), np.concatenate(cols)


def despeckle(col, solid):
    """Retire les pixels isolés : un pixel entouré d'au moins 3 voisins d'une même autre couleur la prend."""
    out = col.copy()
    for y in range(1, SIZE - 1):
        for x in range(1, SIZE - 1):
            if not solid[y, x]:
                continue
            nb = [tuple(col[y + dy, x + dx]) for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0)) if solid[y + dy, x + dx]]
            for c in set(nb):
                if c != tuple(col[y, x]) and nb.count(c) >= 3:
                    out[y, x] = c
    return out


def render(name):
    model = json.load(open(os.path.join(ASSETS, 'models', 'item', 'dial', name + '_3d.json')))
    yaw, pitch, roll = VIEW[name]
    view = rz(roll) @ rx(pitch) @ ry(yaw)
    p, c = samples(model, view)
    lo, hi = p[:, :2].min(0), p[:, :2].max(0)
    big = SIZE * SS
    sc = FILL * SS / max(hi - lo)
    mid = (lo + hi) / 2
    sx = ((p[:, 0] - mid[0]) * sc + big / 2).astype(int)
    sy = (big / 2 - (p[:, 1] - mid[1]) * sc).astype(int)
    k = (sx >= 0) & (sx < big) & (sy >= 0) & (sy < big)
    sx, sy, z, c = sx[k], sy[k], p[k, 2], c[k]
    order = np.argsort(z)                       # le plus proche (z grand) écrit en dernier
    img = np.zeros((big, big, 3))
    cov = np.zeros((big, big), bool)
    img[sy[order], sx[order]] = c[order]
    cov[sy[order], sx[order]] = True
    # réduction : un pixel est plein si au moins 45 % de ses sous-pixels sont couverts
    blk = cov.reshape(SIZE, SS, SIZE, SS)
    frac = blk.mean(axis=(1, 3))
    acc = (img * cov[..., None]).reshape(SIZE, SS, SIZE, SS, 3).sum(axis=(1, 3))
    n = blk.sum(axis=(1, 3))[..., None]
    col = acc / np.maximum(n, 1)
    # un peu de la couleur du centre du pixel : garde les taches et les ouvertures sombres nettes
    cy = np.arange(SIZE) * SS + SS // 2
    col = np.where(cov[cy][:, cy][..., None], img[cy][:, cy] * 0.35 + col * 0.65, col)
    solid = frac >= 0.45
    # couleurs franches : palette réduite sans tramage (le bruit de la planche 3D devient des aplats)
    rgb = Image.fromarray(np.where(solid[..., None], col, 0).clip(0, 255).astype(np.uint8), 'RGB')
    q = np.array(rgb.quantize(colors=COLORS.get(name, 8) + 1, method=Image.Quantize.MEDIANCUT,
                              dither=Image.Dither.NONE).convert('RGB')).astype(float)
    col = np.where(solid[..., None], q, col)
    col = despeckle(col, solid)
    # modelé : bord haut-gauche éclairci, bord bas-droit assombri
    lit = col.copy()
    for y in range(SIZE):
        for x in range(SIZE):
            if not solid[y, x]:
                continue
            def empty(dy, dx):
                yy, xx = y + dy, x + dx
                return not (0 <= yy < SIZE and 0 <= xx < SIZE and solid[yy, xx])
            if empty(1, 0) or empty(0, 1) or empty(1, 1):
                lit[y, x] = col[y, x] * 0.78
            elif empty(-1, 0) or empty(0, -1):
                lit[y, x] = col[y, x] + (255 - col[y, x]) * 0.22
    out = np.zeros((SIZE, SIZE, 4))
    out[solid, :3] = lit[solid]
    out[solid, 3] = 255
    # contour : pixels vides voisins d'un pixel plein, couleur voisine très assombrie (teinte froide)
    edge = np.zeros_like(out)
    for y in range(SIZE):
        for x in range(SIZE):
            if solid[y, x]:
                continue
            nb = [(y + dy, x + dx) for dy, dx in ((0, 1), (0, -1), (1, 0), (-1, 0))
                  if 0 <= y + dy < SIZE and 0 <= x + dx < SIZE and solid[y + dy, x + dx]]
            if nb:
                base = np.mean([col[q] for q in nb], axis=0)
                edge[y, x, :3] = base * 0.3 + np.array([20, 14, 34]) * 0.7
                edge[y, x, 3] = 255
    out = np.where(out[..., 3:] > 0, out, edge)
    return Image.fromarray(out.clip(0, 255).astype(np.uint8), 'RGBA')


def main():
    only = sys.argv[1:] or IDS
    icons = {n: render(n) for n in only}
    preview = os.environ.get('PREVIEW')
    if preview:
        z = 6
        sheet = Image.new('RGBA', (len(icons) * (SIZE * z + 8), SIZE * z + 8), (58, 58, 64, 255))
        for i, im in enumerate(icons.values()):
            sheet.alpha_composite(im.resize((SIZE * z, SIZE * z), Image.NEAREST), (i * (SIZE * z + 8) + 4, 4))
        sheet.save(preview)
        return
    for n, im in icons.items():
        im.save(os.path.join(ASSETS, 'textures', 'item', n + '.png'))
        print('icône', n)


if __name__ == '__main__':
    main()
