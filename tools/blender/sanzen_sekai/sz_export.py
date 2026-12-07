"""Lecture de la pose évaluée du rig Blender et conversion exacte vers les lignes du jeu (TechAnim, 49 colonnes).

Pour chaque os : D = (matrice d'armature posée) x (matrice de repos)^-1, ramenée dans le repère du modèle (MC_BL), puis la
course (os root) est retirée : elle est exportée à part (root motion) et rejouée par le serveur. Les angles sont tirés
des matrices avec les ordres du jeu (bassin et torse : Ry Rx Rz ; tête, épaules, poignets, hanches : Rz Ry Rx ; coude
et genou : charnière X), en gardant la continuité d'une image à l'autre (pas de saut de 2 pi, branche la plus proche).
check_fk() rejoue les angles avec les formules du jeu (sword_tech_rig) et compare les lames à celles de Blender.
"""
import math

import numpy as np

import sz_rig as R
import sword_tech_rig as rig
import sword_gear_common as sg
import make_sword_anims as msa

SLIDE, RHAND, LHAND, MOUTH = rig.SLIDE, rig.RHAND, rig.LHAND, rig.MOUTH
BONES = ("root", "pelvis", "spine", "chest", "head", "right_upper_arm", "right_forearm", "right_hand", "left_upper_arm",
         "left_forearm", "left_hand", "right_thigh", "right_shin", "left_thigh", "left_shin",
         "right_blade_base", "right_blade_tip", "left_blade_base", "left_blade_tip", "mouth_blade_base", "mouth_blade_tip",
         "sword_right_socket", "sword_left_socket", "sword_mouth_socket")


def deforms(arm):
    """Déformations (repère du modèle, px) de tous les os utiles, course comprise."""
    out = {}
    for name in BONES:
        pb = arm.pose.bones[name]
        Dbl = pb.matrix @ arm.data.bones[name].matrix_local.inverted()
        out[name] = R.deform_model(Dbl)
    return out


def rot(M):
    return M[:3, :3]


def zyx(Rm):
    """R = Rz(z) Ry(y) Rx(x) -> (x, y, z), et l'autre branche."""
    y = math.asin(max(-1.0, min(1.0, -Rm[2, 0])))
    x = math.atan2(Rm[2, 1], Rm[2, 2])
    z = math.atan2(Rm[1, 0], Rm[0, 0])
    return (x, y, z), (x + math.pi, math.pi - y, z + math.pi)


def yxz(Rm):
    """R = Ry(b) Rx(a) Rz(c) -> (a, b, c) (ordre des colonnes du jeu : x, y, z), et l'autre branche."""
    a = math.asin(max(-1.0, min(1.0, -Rm[1, 2])))
    b = math.atan2(Rm[0, 2], Rm[2, 2])
    c = math.atan2(Rm[1, 0], Rm[1, 1])
    return (a, b, c), (math.pi - a, b + math.pi, c + math.pi)


def near(v, ref):
    return v + 2 * math.pi * round((ref - v) / (2 * math.pi))


def pick(branches, prev):
    if prev is None:
        return np.array(branches[0])
    best, cost = None, 1e9
    for br in branches:
        c = np.array([near(v, p) for v, p in zip(br, prev)])
        d = float(np.sum((c - prev) ** 2))
        if d < cost:
            best, cost = c, d
    return best


def hinge(Rm):
    """Charnière X : angle et défaut (composantes hors de X, 0 si l'os est bien une charnière)."""
    a = math.atan2(Rm[2, 1], Rm[2, 2])
    err = abs(Rm[0, 1]) + abs(Rm[0, 2]) + abs(Rm[1, 0]) + abs(Rm[2, 0])
    return a, err


class Extractor:
    def __init__(self):
        self.prev = {}
        self.hinge_err = 0.0
        self.gimbal = 0.0

    def _p(self, key, branches):
        v = pick(branches, self.prev.get(key))
        self.prev[key] = v
        return v

    def row(self, D):
        Dr = D["root"]
        inv = np.linalg.inv(Dr)
        L = {k: inv @ v for k, v in D.items()}
        HIP = rig.HIP
        P = L["pelvis"]
        off = sg.apply(P, HIP) - HIP
        root_rot = self._p("root", yxz(rot(P)))
        B = L["spine"]
        tor = self._p("torso", yxz(rot(np.linalg.inv(P) @ B)))
        hd = self._p("head", zyx(rot(L["head"])))
        row = list(off) + list(root_rot) + list(tor) + list(hd)
        for side in ("right", "left"):
            up, fo, ha = L[side + "_upper_arm"], L[side + "_forearm"], L[side + "_hand"]
            sh = self._p(side + "_sh", zyx(rot(np.linalg.inv(B) @ up)))
            el, e1 = hinge(rot(np.linalg.inv(up) @ fo))
            wr = self._p(side + "_wr", zyx(rot(np.linalg.inv(fo) @ ha)))
            self.hinge_err = max(self.hinge_err, e1)
            self.gimbal = max(self.gimbal, abs(math.sin(sh[1])), abs(math.sin(wr[1])))
            row += list(sh) + [-el] + list(wr)
        for side in ("right", "left"):
            th, sn = L[side + "_thigh"], L[side + "_shin"]
            hp = self._p(side + "_hip", zyx(rot(np.linalg.inv(P) @ th)))
            kn, e2 = hinge(rot(np.linalg.inv(th) @ sn))
            self.hinge_err = max(self.hinge_err, e2)
            row += list(hp) + [kn]
        row += [RHAND, RHAND, 1.0, 1.0, 0.0, LHAND, LHAND, 1.0, 1.0, 0.0, MOUTH, MOUTH, 1.0, 1.0, 0.0]
        assert len(row) == rig.ROW
        return row


def blades_blender(D):
    """Garde et pointe des trois lames lues sur les os du rig (repère du modèle, course retirée)."""
    inv = np.linalg.inv(D["root"])
    out = []
    for nm in ("right", "left", "mouth"):
        pts = []
        for part in ("_blade_base", "_blade_tip"):
            Dm = inv @ D[nm + part]
            rest = R.model_pt(R.bpy.data.objects[R.ARM].data.bones[nm + part].head_local)
            pts.append(sg.apply(Dm, rest))
        out.append(pts)
    return out


def fk(row):
    """Formules du jeu (SwordPose / TechLimbsModel / SwordGearLayer, reprises par sword_tech_rig)."""
    c = np.array(row, dtype=np.float64)
    Rm = rig.root_matrix(c[0:6])
    B = Rm @ msa.torso_matrix(*c[6:9])
    head = sg.m4(rig.rot_zyx(*c[9:12]), sg.apply(B, (0, 0, 0)))
    _A, Er, Hr = rig.arm_chain(B, False, c[12:19])
    _A, El, Hl = rig.arm_chain(B, True, c[19:26])
    Lr, Kr = rig.leg_chain(Rm, False, c[26:30])
    Ll, Kl = rig.leg_chain(Rm, True, c[30:34])
    swords = [Hr @ sg.hand_matrix(R.AN[0], False), Hl @ sg.hand_matrix(R.AN[1], True),
              head @ sg.mouth_matrix(R.AN[2], R.MOUTH_ANCHOR)]
    return {"root": Rm, "torso": B, "head": head, "rarm": (_A, Er, Hr), "larm": (None, El, Hl),
            "legs": (Lr, Kr, Ll, Kl), "swords": swords, "feet": (rig.foot_point(Kr), rig.foot_point(Kl))}


def fk_blades(F):
    out = []
    for k, M in enumerate(F["swords"]):
        b, t, _h, _a, _u = R.blade_points(k, M)
        out.append([b, t])
    return out


# --------------------------------------------------------------------------- contrôles (corps, sol, autre lame)

BOXES = {  # cube (origine, taille) dans le repère de la pièce
    "torso": ((-4, 0, -2), (8, 12, 4)),
    "head": ((-4, -8, -4), (8, 8, 8)),
}


def _inside(Minv, p, org, size, pad):
    q = sg.apply(Minv, p)
    o = np.array(org, dtype=np.float64) - pad
    s = np.array(size, dtype=np.float64) + 2 * pad
    return bool(np.all(q >= o) and np.all(q <= o + s))


def body_boxes(row, F):
    """Boîtes du corps du jeu : (nom, matrice, origine, taille)."""
    c = np.array(row, dtype=np.float64)
    B, head = F["torso"], F["head"]
    out = [("torse", B, (-4, 0, -2), (8, 12, 4)), ("tête", head, (-4, -8, -4), (8, 8, 8))]
    for side, A, piv, p in (("bras D", None, rig.R_SHOULDER, c[12:19]), ("bras G", None, rig.L_SHOULDER, c[19:26])):
        left = side.endswith("G")
        A_, E_, _H = rig.arm_chain(B, left, p)
        lim = rig.LIMBS["left_arm" if left else "right_arm"]
        out.append((side + " (haut)", A_, lim[0], lim[1]))
        out.append((side + " (bas)", A_ @ sg.m4(None, (0, 4, 0)) @ sg.m4(sg.rx(-p[3])), lim[4], lim[5]))
    Lr, Kr, Ll, Kl = F["legs"]
    for side, Lm, p, left in (("jambe D", Lr, c[26:30], False), ("jambe G", Ll, c[30:34], True)):
        lim = rig.LIMBS["left_leg" if left else "right_leg"]
        out.append((side + " (haut)", Lm, lim[0], lim[1]))
        out.append((side + " (bas)", Lm @ sg.m4(None, (0, 6, 0)) @ sg.m4(sg.rx(p[3])), lim[4], lim[5]))
    return out


def seg_dist(p1, q1, p2, q2):
    """Distance entre deux segments."""
    d1, d2, r = q1 - p1, q2 - p2, p1 - p2
    a, e, f = d1 @ d1, d2 @ d2, d2 @ r
    c, b = d1 @ r, d1 @ d2
    den = a * e - b * b
    s = np.clip((b * f - c * e) / den, 0, 1) if den > 1e-9 else 0.0
    t = (b * s + f) / e
    if t < 0:
        t, s = 0.0, np.clip(-c / a, 0, 1)
    elif t > 1:
        t, s = 1.0, np.clip((b - c) / a, 0, 1)
    return float(np.linalg.norm((p1 + d1 * s) - (p2 + d2 * t)))


def collisions(row, F, blades, pad=0.0):
    """Liste des contacts (lame k, pièce) : points de la lame (hors poignée) dans une boîte du corps ; sol ; autre lame."""
    hits = []
    boxes = body_boxes(row, F)
    own = {0: "bras D (bas)", 1: "bras G (bas)", 2: "tête"}
    for k, (b, t) in enumerate(blades):
        pts = [b + (t - b) * u for u in np.linspace(0.08, 1.0, 14)]
        for name, M, org, size in boxes:
            if name == own[k]:
                continue
            Minv = np.linalg.inv(M)
            if any(_inside(Minv, p, org, size, pad) for p in pts):
                hits.append((k, name))
        if max(p[1] for p in pts) > R.GROUND - 0.2:
            hits.append((k, "sol"))
    for i in range(3):
        for j in range(i + 1, 3):
            if seg_dist(blades[i][0], blades[i][1], blades[j][0], blades[j][1]) < 0.35:
                hits.append((i, "lame %d" % j))
    return hits
