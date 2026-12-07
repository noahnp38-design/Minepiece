"""Épéistes : calculs partagés par make_sword_gear.py (fourreaux, ceinture) et make_sword_anims.py (dégainer / rengainer).

Repères (les mêmes que dans le jeu, SwordGearMath.java) :
  - « objet » (u) : unités du modèle d'objet du sabre (models/item/<id>.json, comme dans Blockbench) ;
  - « modèle » (px) : pixels du modèle de joueur, cou en (0, 0, 0), y vers le BAS, avant vers -z, gauche du perso vers +x ;
  - repère d'une pièce (torse, bras, tête) : px, autour du pivot de la pièce (ModelPart), rotation Rz * Ry * Rx.

Le fourreau est construit dans le repère de l'objet : la bouche (koiguchi) contre la garde, l'axe de la lame, le
tranchant du côté convexe (-y de l'objet). Porté, le tranchant est vers le haut (comme un katana passé à la ceinture).
"""
import json
import math
import os

import numpy as np

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, "..", ".."))
CLIENT_ASSETS = os.path.join(ROOT, "src", "client", "resources", "assets", "minepiece")
MAIN_ASSETS = os.path.join(ROOT, "src", "main", "resources", "assets", "minepiece")
ITEM_MODELS = os.path.join(CLIENT_ASSETS, "models", "item")
GEAR_DIR = os.path.join(MAIN_ASSETS, "sword_gear")          # fiches des sabres (registre JSON) + _belt.json
BELT_JSON = os.path.join(GEAR_DIR, "_belt.json")
TIMINGS_JAVA = os.path.join(ROOT, "src", "main", "java", "minepiece", "noah", "sword", "SwordTimings.java")

# bras (PlayerModel) : pivots, pose de la main (ItemInHandLayer.submitArmWithItem)
RIGHT_ARM_PIVOT = np.array([-5.0, 2.0, 0.0])
LEFT_ARM_PIVOT = np.array([5.0, 2.0, 0.0])
HEAD_PIVOT = np.array([0.0, 0.0, 0.0])


# --------------------------------------------------------------------------- rotations (radians sauf mention)

def rx(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[1, 0, 0], [0, c, -s], [0, s, c]], dtype=np.float64)


def ry(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, 0, s], [0, 1, 0], [-s, 0, c]], dtype=np.float64)


def rz(a):
    c, s = math.cos(a), math.sin(a)
    return np.array([[c, -s, 0], [s, c, 0], [0, 0, 1]], dtype=np.float64)


def m4(R=None, t=None):
    M = np.eye(4)
    if R is not None:
        M[:3, :3] = R
    if t is not None:
        M[:3, 3] = t
    return M


def scale4(s):
    M = np.eye(4)
    M[0, 0] = M[1, 1] = M[2, 2] = s
    return M


def part_matrix(pivot, rot):
    """ModelPart.translateAndRotate : pivot puis Rz * Ry * Rx (rot = (xRot, yRot, zRot) en radians), en px."""
    return m4(rz(rot[2]) @ ry(rot[1]) @ rx(rot[0]), pivot)


def apply(M, p):
    return (M @ np.array([p[0], p[1], p[2], 1.0]))[:3]


def unit(v):
    v = np.asarray(v, dtype=np.float64)
    return v / np.linalg.norm(v)


# --------------------------------------------------------------------------- fichiers partagés

def load_belt():
    with open(BELT_JSON, encoding="utf-8") as fh:
        return json.load(fh)


def read_timings():
    import re
    with open(TIMINGS_JAVA, encoding="utf-8") as fh:
        src = fh.read()
    return {k: int(v) for k, v in re.findall(r"public static final int (\w+) = (\d+);", src)}


def item_model(sid):
    with open(os.path.join(ITEM_MODELS, sid + ".json"), encoding="utf-8") as fh:
        return json.load(fh)


def element_rotation(el):
    rot = el.get("rotation")
    if not rot:
        return np.eye(3), np.zeros(3)
    o = np.array(rot.get("origin", (8, 8, 8)), dtype=np.float64)
    if "axis" in rot:
        ang = {rot["axis"]: rot.get("angle", 0)}
    else:
        ang = {k: rot.get(k, 0) for k in ("x", "y", "z")}
    R = rz(math.radians(ang.get("z", 0))) @ ry(math.radians(ang.get("y", 0))) @ rx(math.radians(ang.get("x", 0)))
    return R, o


def item_points(model, per_edge=3):
    """Points des éléments (coins et points le long des arêtes) dans le repère de l'objet."""
    pts = []
    for el in model["elements"]:
        f = np.array(el["from"], dtype=np.float64)
        t = np.array(el["to"], dtype=np.float64)
        R, o = element_rotation(el)
        g = np.linspace(0.0, 1.0, per_edge)
        for a in g:
            for b in g:
                for c in g:
                    p = f + (t - f) * np.array([a, b, c])
                    pts.append(R @ (p - o) + o)
    return np.array(pts)


def display(model, ctx):
    d = model.get("display", {}).get(ctx)
    if d is None:
        return np.zeros(3), np.zeros(3), np.ones(3)
    return (np.array(d.get("rotation", (0, 0, 0)), dtype=np.float64),
            np.array(d.get("translation", (0, 0, 0)), dtype=np.float64),
            np.array(d.get("scale", (1, 1, 1)), dtype=np.float64))


def rot_xyz_deg(r):
    """ItemTransform : Quaternionf.rotationXYZ -> Rx * Ry * Rz."""
    return rx(math.radians(r[0])) @ ry(math.radians(r[1])) @ rz(math.radians(r[2]))


# --------------------------------------------------------------------------- analyse d'un sabre

def analyze(sid, geometry_from=None):
    """Repères du sabre tirés de son vrai modèle : bouche du fourreau (face de la garde côté lame), axe et courbure de
    la lame, profil (demi-hauteur / demi-épaisseur) station par station, point tenu en main, point mordu."""
    has_own = os.path.exists(os.path.join(ITEM_MODELS, sid + ".json"))
    model = item_model(sid if has_own else geometry_from)   # sabre forgé : modèle composé de pièces, repères du Wado
    geo = item_model(geometry_from) if geometry_from else model
    pts = item_points(geo)
    z0 = 0.5 * (pts[:, 2].min() + pts[:, 2].max())
    tip = pts[:, 0].max()
    end = pts[:, 0].min()
    hz = np.abs(pts[:, 2] - z0)
    thr = 0.6 * hz.max()
    guard = pts[(hz > thr) & (pts[:, 0] < tip - 8.0)]
    kx = guard[:, 0].max() if len(guard) else end + 0.3 * (tip - end)
    # garde qui déborde sur la lame (coquille, plaques) : la bouche commence là où la section redevient celle de la lame
    def height_at(x):
        sel = pts[(np.abs(pts[:, 0] - x) < 0.4)]
        return sel[:, 1].max() - sel[:, 1].min() if len(sel) else 0.0
    hb = float(np.median([height_at(x) for x in np.arange(kx + 8.0, tip - 4.0, 1.0)]))
    for x in np.arange(kx + 0.3, kx + 3.5, 0.1):
        if height_at(x) <= 1.35 * hb + 0.3:
            if x - 0.3 > kx + 0.2:
                kx = x - 0.3
            break

    xs = np.arange(kx + 0.15, tip, 0.5)
    lo, hi, th = [], [], []
    for x in xs:
        sel = pts[(np.abs(pts[:, 0] - x) < 0.75) & (pts[:, 0] > kx + 0.02)]
        if len(sel) == 0:
            lo.append(np.nan); hi.append(np.nan); th.append(np.nan)
        else:
            lo.append(sel[:, 1].min()); hi.append(sel[:, 1].max()); th.append(np.abs(sel[:, 2] - z0).max())
    lo, hi, th = (np.array(a) for a in (lo, hi, th))
    ok = ~np.isnan(lo)
    lo = np.interp(xs, xs[ok], lo[ok]); hi = np.interp(xs, xs[ok], hi[ok]); th = np.interp(xs, xs[ok], th[ok])
    mid = 0.5 * (lo + hi)
    c2, c1, c0 = np.polyfit(xs - kx, mid, 2)

    def yc(x):
        d = x - kx
        return c0 + c1 * d + c2 * d * d

    slope = c1
    need_h = np.maximum(hi - yc(xs), yc(xs) - lo)
    O = np.array([kx, yc(kx), z0])
    eA = unit([1.0, slope, 0.0])
    eU = unit([slope, -1.0, 0.0])          # côté du tranchant (convexe)
    eW = np.cross(eA, eU)                  # = (0, 0, -1) : face extérieure quand le sabre est porté
    # main : point de l'objet qui tombe sur l'origine de la main (pose « thirdperson_righthand »)
    r, t, s = display(model, "thirdperson_righthand")
    R = rot_xyz_deg(r)
    grip = 8.0 + (R.T @ (-t)) / s[0]
    hilt = pts[(pts[:, 0] < kx - 1.0)]
    hilt_y = float(np.median(hilt[:, 1])) if len(hilt) else O[1]
    mouth_grip = np.array([kx - 0.5 * (kx - end), hilt_y, z0])
    return {
        "id": sid, "model": model, "points": pts, "z0": z0, "tip": tip, "end": end, "kx": kx,
        "xs": xs, "need_h": need_h, "need_t": th, "yc": yc, "coef": (c0, c1, c2), "O": O,
        "eA": eA, "eU": eU, "eW": eW, "scale": float(s[0]), "grip": grip, "mouth_grip": mouth_grip,
        "blade_len": float(tip - kx),
    }


def item_frame(a):
    """Colonnes : axe de la lame, côté tranchant, face extérieure (repère direct)."""
    return np.column_stack([a["eA"], a["eU"], a["eW"]])


# repère « porté sur la hanche » : axe vers l'arrière (+z), tranchant vers le haut (-y), face extérieure vers +x
HIP_BASE = np.column_stack([[0, 0, 1], [0, -1, 0], [1, 0, 0]]).astype(np.float64)


def hip_rotation(pitch, yaw, roll):
    return ry(math.radians(yaw)) @ rx(math.radians(-pitch)) @ rz(math.radians(roll))


def sheath_matrix(a, anchor, pitch, yaw, roll, scale=None):
    """Objet (u) -> torse (px) : fourreau porté, bouche au point anchor."""
    s = a["scale"] if scale is None else scale
    R = hip_rotation(pitch, yaw, roll) @ HIP_BASE @ item_frame(a).T
    return m4(None, anchor) @ m4(R * s) @ m4(None, -a["O"])


def back_matrix(a, anchor, down, edge, scale=None):
    """Objet (u) -> torse (px) : arme portée dans le dos (bouche/garde au point anchor, lame vers down)."""
    s = a["scale"] if scale is None else scale
    d = unit(down)
    e = unit(np.array(edge) - np.dot(edge, d) * d)
    B = np.column_stack([d, e, np.cross(d, e)])
    R = B @ item_frame(a).T
    return m4(None, anchor) @ m4(R * s) @ m4(None, -a["O"])


def hand_matrix(a, left=False):
    """Objet (u) -> repère du bras (px) : exactement ItemInHandLayer + ItemTransform (3e personne)."""
    r, t, s = display(a["model"], "thirdperson_lefthand" if left else "thirdperson_righthand")
    if left:   # ItemTransform.apply(leftHand = true) : x de la translation, y et z de la rotation opposés
        r = np.array([r[0], -r[1], -r[2]])
        t = np.array([-t[0], t[1], t[2]])
    R = rot_xyz_deg(r)
    pre = rx(math.radians(-90)) @ ry(math.radians(180))
    off = np.array([-1.0 if left else 1.0, 2.0, -10.0])
    M = m4(pre) @ m4(None, off) @ m4(None, t) @ m4(R) @ m4(np.diag(s)) @ m4(None, [-8.0, -8.0, -8.0])
    return M


def hand_origin_local(left=False):
    """Origine de la main dans le repère du bras (px)."""
    pre = rx(math.radians(-90)) @ ry(math.radians(180))
    return pre @ np.array([-1.0 if left else 1.0, 2.0, -10.0])


# repère « dans la bouche » : lame vers la gauche du perso (+x), tranchant vers l'avant (-z)
MOUTH_BASE = np.column_stack([[1, 0, 0], [0, 0, -1], [0, 1, 0]]).astype(np.float64)


def mouth_matrix(a, anchor):
    """Objet (u) -> tête (px) : la poignée serrée entre les dents, devant le visage (jamais à travers)."""
    s = a["scale"]
    R = MOUTH_BASE @ item_frame(a).T
    return m4(None, anchor) @ m4(R * s) @ m4(None, -a["mouth_grip"])


def write_quads(path, quads):
    """Format .quads du mod (AceLayer.loadQuads) : int n ; par face normale (3 float) puis 4 x (x, y, z, u, v)."""
    import struct
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path, "wb") as fh:
        fh.write(struct.pack(">i", len(quads)))
        for n, vs in quads:
            fh.write(struct.pack(">3f", *n))
            for (x, y, z), (u, v) in vs:
                fh.write(struct.pack(">5f", x, y, z, u, v))
